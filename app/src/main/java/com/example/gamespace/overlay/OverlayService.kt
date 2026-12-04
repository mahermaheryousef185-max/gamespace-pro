package com.example.gamespace.overlay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.IBinder
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.example.gamespace.boost.GameBooster
import com.example.gamespace.monitor.SystemMonitor
import com.example.gamespace.monitor.SystemStats
import com.example.gamespace.state.OverlayState
import com.example.gamespace.state.PowerMode
import com.example.gamespace.ui.CrosshairView
import com.example.gamespace.ui.FloatingBubble
import com.example.gamespace.ui.GameSpaceTheme
import com.example.gamespace.ui.SidePanel
import com.example.gamespace.tweaks.Tweaks
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * خدمة العرض فوق التطبيقات: الزر العائم + اللوحة الجانبية + نقطة التصويب.
 * تنفّذ LifecycleOwner يدويًا لأن Compose يحتاجه داخل Service.
 */
class OverlayService : Service(), LifecycleOwner, SavedStateRegistryOwner, ViewModelStoreOwner {

    companion object {
        const val EXTRA_BOOST = "boost"
        private const val CHANNEL = "gamespace"
        private const val TEMP_BAT_LIMIT = 45f

        fun start(ctx: Context, boost: Boolean = false) {
            ContextCompat.startForegroundService(
                ctx, Intent(ctx, OverlayService::class.java).putExtra(EXTRA_BOOST, boost)
            )
        }

        fun stop(ctx: Context) { ctx.stopService(Intent(ctx, OverlayService::class.java)) }
    }

    private val registry = LifecycleRegistry(this)
    private val ssc = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = ssc.savedStateRegistry
    override val viewModelStore = ViewModelStore()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val panelOpen = MutableStateFlow(false)

    private lateinit var wm: WindowManager
    private lateinit var monitor: SystemMonitor
    private lateinit var panelLp: WindowManager.LayoutParams
    private var panel: ComposeView? = null
    private var cross: ComposeView? = null
    private var cleanJob: Job? = null
    private var started = false
    private var bubbleX = 8
    private var bubbleY = 240

    override fun onCreate() {
        super.onCreate()
        OverlayState.init(this)
        ssc.performAttach()
        ssc.performRestore(null)
        registry.currentState = Lifecycle.State.CREATED
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        monitor = SystemMonitor(applicationContext)
        OverlayState.serviceRunning.value = true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        createChannel()
        ServiceCompat.startForeground(
            this, 1, buildNotification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        )
        if (!started) {
            started = true
            registry.currentState = Lifecycle.State.RESUMED
            addPanel()
            scope.launch { OverlayState.mode.collect { applyMode(it) } }
            scope.launch { OverlayState.crosshairOn.collect { if (it) showCrosshair() else hideCrosshair() } }
            scope.launch {
                while (isActive) {
                    val s = monitor.sample()
                    OverlayState.stats.value = s
                    thermalGuard(s)
                    delay(1500)
                }
            }
        }
        if (intent?.getBooleanExtra(EXTRA_BOOST, false) == true) {
            scope.launch { GameBooster.cleanAndReport(applicationContext) }
        }
        return START_NOT_STICKY
    }

    // ---------- تأثيرات الأوضاع (بدون روت) ----------
    private fun applyMode(m: PowerMode) {
        val active = m != PowerMode.BALANCED
        setKeepScreenOn(active)
        Tweaks.applyMode(applicationContext, m)
        cleanJob?.cancel()
        cleanJob = null
        if (m == PowerMode.DIABLO) {
            cleanJob = scope.launch {
                while (isActive) {
                    delay(120_000)
                    GameBooster.cleanAndReport(applicationContext, askRoot = false)
                }
            }
        }
    }

    private fun thermalGuard(s: SystemStats) {
        if (OverlayState.mode.value != PowerMode.BALANCED && (s.batteryTemp >= TEMP_BAT_LIMIT || s.thermalStatus >= 3)) {
            OverlayState.setMode(PowerMode.BALANCED)
            OverlayState.cleanMsg.value = "ارتفعت الحرارة: عاد الوضع تلقائيًا إلى متوازن"
        }
    }

    private fun setKeepScreenOn(on: Boolean) {
        panelLp.flags = if (on) panelLp.flags or WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        else panelLp.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON.inv()
        updatePanel()
    }

    // ---------- النوافذ ----------
    private fun newComposeView() = ComposeView(this).apply {
        setViewTreeLifecycleOwner(this@OverlayService)
        setViewTreeSavedStateRegistryOwner(this@OverlayService)
        setViewTreeViewModelStoreOwner(this@OverlayService)
    }

    private fun params(w: Int, h: Int, touchable: Boolean) = WindowManager.LayoutParams(
        w, h, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            (if (touchable) 0 else WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE),
        PixelFormat.TRANSLUCENT
    )

    private fun updatePanel() {
        panel?.let { runCatching { wm.updateViewLayout(it, panelLp) } }
    }

    private fun addPanel() {
        panelLp = params(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, true)
            .apply { gravity = Gravity.TOP or Gravity.START; x = bubbleX; y = bubbleY }

        val view = newComposeView()
        view.setContent {
            GameSpaceTheme {
                val open by panelOpen.collectAsState()
                val s by OverlayState.stats.collectAsState()
                if (open) {
                    SidePanel(
                        onClose = { setPanelOpen(false) },
                        onClean = { scope.launch { GameBooster.cleanAndReport(applicationContext) } }
                    )
                } else {
                    FloatingBubble(
                        s = s,
                        onTap = { setPanelOpen(true) },
                        onDrag = { dx, dy ->
                            panelLp.x += dx.toInt(); panelLp.y += dy.toInt(); updatePanel()
                        }
                    )
                }
            }
        }
        panel = view
        wm.addView(view, panelLp)
    }

    /** يفتح اللوحة كدرج جانبي بكامل الارتفاع، أو يعيدها زرًا عائمًا في مكانه السابق. */
    private fun setPanelOpen(open: Boolean) {
        if (open) {
            bubbleX = panelLp.x; bubbleY = panelLp.y
            panelLp.width = (300 * resources.displayMetrics.density).toInt()
            panelLp.height = WindowManager.LayoutParams.MATCH_PARENT
            panelLp.x = 0; panelLp.y = 0
        } else {
            panelLp.width = WindowManager.LayoutParams.WRAP_CONTENT
            panelLp.height = WindowManager.LayoutParams.WRAP_CONTENT
            panelLp.x = bubbleX; panelLp.y = bubbleY
        }
        updatePanel()
        panelOpen.value = open
    }

    private fun showCrosshair() {
        if (cross != null) return
        val v = newComposeView()
        v.setContent {
            val c by OverlayState.crosshairColor.collectAsState()
            val sz by OverlayState.crosshairSize.collectAsState()
            CrosshairView(Color(c), sz)
        }
        wm.addView(v, params(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, false)
            .apply { gravity = Gravity.CENTER })
        cross = v
    }

    private fun hideCrosshair() {
        cross?.let { runCatching { wm.removeView(it) } }
        cross = null
    }

    // ---------- الإشعار ----------
    private fun createChannel() {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Game Space", NotificationManager.IMPORTANCE_LOW)
        )
    }

    private fun buildNotification(): Notification =
        NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle("Game Space")
            .setContentText("الزر العائم يعمل")
            .build()

    override fun onDestroy() {
        scope.cancel()
        panel?.let { runCatching { wm.removeView(it) } }
        hideCrosshair()
        Tweaks.onServiceStopped(applicationContext)
        OverlayState.crosshairOn.value = false
        OverlayState.refreshTarget.value = 0
        OverlayState.mode.value = PowerMode.BALANCED
        OverlayState.serviceRunning.value = false
        registry.currentState = Lifecycle.State.DESTROYED
        viewModelStore.clear()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
