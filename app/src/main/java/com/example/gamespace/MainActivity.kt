package com.example.gamespace

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.example.gamespace.boost.GameBooster
import com.example.gamespace.boost.KnownGame
import com.example.gamespace.monitor.SystemMonitor
import com.example.gamespace.monitor.thermalLabel
import com.example.gamespace.overlay.OverlayService
import com.example.gamespace.root.RootAccess
import com.example.gamespace.root.RootState
import com.example.gamespace.state.OverlayState
import com.example.gamespace.state.PowerMode
import com.example.gamespace.ui.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        OverlayState.init(this)
        setContent {
            GameSpaceTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { Home(this) }
            }
        }
    }
}

@Composable
private fun Home(activity: ComponentActivity) {
    val ctx: Context = activity
    val monitor = remember { SystemMonitor(ctx.applicationContext) }
    val scope = rememberCoroutineScope()

    val stats by OverlayState.stats.collectAsState()
    val mode by OverlayState.mode.collectAsState()
    val selected by OverlayState.game.collectAsState()
    val crossOn by OverlayState.crosshairOn.collectAsState()
    val cleaning by OverlayState.cleaning.collectAsState()
    val cleanMsg by OverlayState.cleanMsg.collectAsState()
    val running by OverlayState.serviceRunning.collectAsState()
    val customGames by OverlayState.customGames.collectAsState()
    val root by RootAccess.state.collectAsState()

    var overlayOk by remember { mutableStateOf(Settings.canDrawOverlays(ctx)) }
    var writeOk by remember { mutableStateOf(GameBooster.canWriteSettings(ctx)) }
    var games by remember { mutableStateOf(listOf<KnownGame>()) }
    var showPicker by remember { mutableStateOf(false) }

    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) {
        RootAccess.peek()   // فحص هادئ بدون طلب الروت
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    // تحديث حي أثناء ظهور التطبيق فقط (يمنع بدء الخدمة من الخلفية)
    LaunchedEffect(customGames) {
        activity.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                overlayOk = Settings.canDrawOverlays(ctx)
                writeOk = GameBooster.canWriteSettings(ctx)
                games = GameBooster.detectGames(ctx)
                if (!OverlayState.serviceRunning.value) OverlayState.stats.value = monitor.sample()
                // الزر العائم يظهر تلقائيًا بمجرد تفعيل صلاحية العرض فوق التطبيقات
                if (overlayOk && OverlayState.overlayEnabled() && !OverlayState.serviceRunning.value)
                    runCatching { OverlayService.start(ctx) }
                delay(2000)
            }
        }
    }

    LaunchedEffect(games) {
        if (games.isNotEmpty() && games.none { it.pkg == selected }) OverlayState.setGame(games.first().pkg)
    }

    fun askOverlayPermission() {
        Toast.makeText(ctx, "فعّل «العرض فوق التطبيقات» ثم ارجع للتطبيق", Toast.LENGTH_LONG).show()
        ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}")))
    }

    fun launchGame() {
        val g = selected
        if (g == null) { Toast.makeText(ctx, "اختر لعبة أولًا أو أضف لعبتك بزر +", Toast.LENGTH_SHORT).show(); return }
        if (!overlayOk) { askOverlayPermission(); return }
        OverlayState.setOverlayEnabled(true)
        OverlayService.start(ctx, boost = true)
        if (!GameBooster.launch(ctx, g)) Toast.makeText(ctx, "تعذّر تشغيل اللعبة", Toast.LENGTH_SHORT).show()
    }

    if (showPicker) GamePickerDialog { showPicker = false }

    val gb = 1024f
    val thermalCol = when {
        stats.thermalStatus >= 3 -> NeonRed
        stats.thermalStatus >= 1 -> NeonAmber
        else -> NeonCyan
    }
    val ramFrac = (stats.ramUsedMb.toFloat() / stats.ramTotalMb).coerceIn(0f, 1f)
    val fps = stats.fps?.takeIf { it > 0 }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp).padding(top = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // ---- الترويسة ----
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column {
                Text("GAME SPACE", color = NeonRed, fontSize = 26.sp, fontWeight = FontWeight.Black, letterSpacing = 3.sp)
                Text("مركز تحسين الأداء", color = TextDim, fontSize = 13.sp)
            }
            val col = if (running) NeonGreen else NeonAmber
            Text(if (running) "الزر العائم: يعمل" else "الزر العائم: متوقف", color = col, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.border(1.dp, col, RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 5.dp))
        }

        RevertBanner()

        if (!overlayOk) {
            GameCard(accent = NeonAmber) {
                Text("لإظهار الزر العائم فعّل صلاحية «العرض فوق التطبيقات».", color = Color.White, fontSize = 13.sp)
                Spacer(Modifier.height(8.dp))
                Button(onClick = { askOverlayPermission() },
                    colors = ButtonDefaults.buttonColors(containerColor = NeonAmber, contentColor = Color.Black)) { Text("فتح الإعدادات") }
            }
        }

        // ---- بطاقات الحالة ----
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatCard(Modifier.weight(1f), "الحالة الحرارية", thermalLabel(stats.thermalStatus),
                "الشاشة ${stats.refreshHz}Hz" + (stats.cpuTemp?.let { " • CPU ${"%.0f".format(it)}°C" } ?: ""),
                (stats.thermalStatus + 1) / 7f, thermalCol)
            StatCard(Modifier.weight(1f), "الذاكرة RAM", "${"%.1f".format(stats.ramUsedMb / gb)} GB",
                "من ${"%.1f".format(stats.ramTotalMb / gb)} GB", ramFrac, if (ramFrac > 0.85f) NeonRed else NeonCyan)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatCard(Modifier.weight(1f), "البطارية", "${stats.batteryLevel}%",
                "الحرارة ${"%.1f".format(stats.batteryTemp)}°C", stats.batteryLevel / 100f, tempColor(stats.batteryTemp, 40f, 45f))
            StatCard(Modifier.weight(1f), "FPS", fps?.toString() ?: "—",
                if (root == RootState.GRANTED) "شغّل اللعبة لقياسه" else "يتطلب روت", ((fps ?: 0) / 120f), NeonGreen)
        }

        // ---- الألعاب ----
        SectionTitle("اللعبة")
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            games.forEach { g ->
                ModeChip(Modifier.width(124.dp), g.label, "مثبّتة", selected == g.pkg, NeonCyan) { OverlayState.setGame(g.pkg) }
            }
            AddGameChip { showPicker = true }
        }
        if (games.isEmpty()) {
            Text("لم يُعثر على ببجي تلقائيًا. اضغط «+ إضافة لعبة» واختر لعبتك. وإن لم تظهر التطبيقات، فعّل صلاحية «قائمة التطبيقات» من إعدادات التطبيق.",
                color = TextDim, fontSize = 12.sp)
        }

        // ---- وضع الأداء ----
        SectionTitle("وضع الأداء")
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ModeChip(Modifier.weight(1f), "متوازن", "مراقبة فقط", mode == PowerMode.BALANCED, NeonCyan) { OverlayState.setMode(PowerMode.BALANCED) }
            ModeChip(Modifier.weight(1f), "أداء عالٍ", "رام + 120Hz", mode == PowerMode.PERFORMANCE, NeonAmber) { OverlayState.setMode(PowerMode.PERFORMANCE) }
            ModeChip(Modifier.weight(1f), "الوحش", "Diablo", mode == PowerMode.DIABLO, NeonRed) { OverlayState.setMode(PowerMode.DIABLO) }
        }
        Text(
            when (mode) {
                PowerMode.BALANCED -> "مراقبة فقط بدون أي تدخل."
                PowerMode.PERFORMANCE -> "تثبيت 120Hz وإبقاء الشاشة مضاءة"
                PowerMode.DIABLO -> "كل ما سبق + تنظيف دوري للرام كل دقيقتين"
            } + if (mode == PowerMode.BALANCED) "" else
                if (root == RootState.GRANTED) "، + CPU/GPU على أقصى أداء (روت)."
                else "؛ وبالروت يُضبط CPU/GPU أيضًا (اختياري).",
            color = TextDim, fontSize = 12.sp
        )
        if (!writeOk) {
            GameCard(accent = NeonAmber) {
                Text("لتثبيت معدل التحديث بدون روت فعّل صلاحية «تعديل إعدادات النظام».", color = Color.White, fontSize = 13.sp)
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { ctx.startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${ctx.packageName}"))) },
                    border = BorderStroke(1.5.dp, NeonAmber),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = NeonAmber)
                ) { Text("السماح") }
            }
        }

        // ---- العرض والأداء ----
        SectionTitle("العرض والأداء")
        GameCard(accent = NeonAmber) { DisplayControls() }
        GameCard(accent = CardBorder) {
            Text("جودة الجرافيك (Smooth ← HDR) وإطارات الـ 120 داخل ببجي", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text("تُضبط من إعدادات اللعبة نفسها (الرسوميات ← الإطارات)، ولا يمكن لأي تطبيق خارجي تغييرها بأمان. تعديل ملفات اللعبة قد يعرّض الحساب للحظر، لذلك لم أضفه. المتاح من هنا: معدل تحديث الشاشة، الدقة، MSAA، واللمس.",
                color = TextDim, fontSize = 11.sp)
        }

        // ---- نقطة التصويب ----
        SectionTitle("نقطة التصويب")
        GameCard(accent = NeonRed) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Column {
                    Text(if (crossOn) "مفعّلة" else "متوقفة", color = if (crossOn) NeonGreen else TextDim, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Text("تظهر في منتصف الشاشة فوق اللعبة", color = TextDim, fontSize = 11.sp)
                }
                Switch(checked = crossOn, onCheckedChange = { want ->
                    if (want && !overlayOk) askOverlayPermission()
                    else {
                        if (want) { OverlayState.setOverlayEnabled(true); OverlayService.start(ctx) }
                        OverlayState.crosshairOn.value = want
                    }
                })
            }
            Spacer(Modifier.height(10.dp))
            val color by OverlayState.crosshairColor.collectAsState()
            val size by OverlayState.crosshairSize.collectAsState()
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(72.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFF2B3A2B)), contentAlignment = Alignment.Center) {
                    CrosshairView(Color(color), size.coerceAtMost(64))
                }
                CrosshairControls(Modifier.weight(1f))
            }
        }

        // ---- الأزرار ----
        Button(
            onClick = { launchGame() },
            modifier = Modifier.fillMaxWidth().height(56.dp), shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = NeonRed, contentColor = Color.White)
        ) { Text("تشغيل اللعبة + تنظيف الرام", fontSize = 16.sp, fontWeight = FontWeight.Bold) }

        OutlinedButton(
            onClick = { scope.launch { GameBooster.cleanAndReport(ctx) } }, enabled = !cleaning,
            modifier = Modifier.fillMaxWidth().height(50.dp), shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.5.dp, if (cleaning) CardBorder else NeonCyan),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = NeonCyan, disabledContentColor = TextDim)
        ) { Text(if (cleaning) "جارٍ التنظيف..." else "تنظيف الرام الآن", fontSize = 15.sp) }
        cleanMsg?.let { Text(it, color = NeonCyan, fontSize = 12.sp, modifier = Modifier.align(Alignment.CenterHorizontally)) }

        TextButton(
            onClick = {
                if (running) { OverlayState.setOverlayEnabled(false); OverlayService.stop(ctx) }
                else if (overlayOk) { OverlayState.setOverlayEnabled(true); OverlayService.start(ctx) }
                else askOverlayPermission()
            },
            modifier = Modifier.align(Alignment.CenterHorizontally)
        ) { Text(if (running) "إيقاف الزر العائم" else "تشغيل الزر العائم", color = if (running) NeonRed else NeonCyan) }

        Spacer(Modifier.height(16.dp))
    }
}

// ================== مكونات مساعدة ==================

@Composable
private fun GameCard(modifier: Modifier = Modifier, accent: Color = NeonCyan, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier.fillMaxWidth().clip(shape).background(CardBg)
            .border(1.dp, accent.copy(alpha = 0.45f), shape).padding(14.dp),
        content = content
    )
}

@Composable
private fun StatCard(modifier: Modifier, title: String, value: String, sub: String, progress: Float, accent: Color) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier.clip(shape).background(CardBg).border(1.dp, accent.copy(alpha = 0.45f), shape).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(title, color = TextDim, fontSize = 12.sp)
        Text(value, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        LinearProgressIndicator(
            progress = { progress.coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
            color = accent, trackColor = Color(0xFF2A2A33)
        )
        Text(sub, color = accent, fontSize = 12.sp)
    }
}

@Composable
private fun AddGameChip(onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Box(
        Modifier.width(124.dp).height(56.dp).clip(shape).border(1.5.dp, NeonCyan, shape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Text("+ إضافة لعبة", color = NeonCyan, fontSize = 13.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center) }
}

@Composable
private fun SectionTitle(text: String) =
    Text(text, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
