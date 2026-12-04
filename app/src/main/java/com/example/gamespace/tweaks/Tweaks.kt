package com.example.gamespace.tweaks

import android.content.Context
import android.provider.Settings
import com.example.gamespace.boost.GameBooster
import com.example.gamespace.root.RootAccess
import com.example.gamespace.state.OverlayState
import com.example.gamespace.state.PowerMode
import com.example.gamespace.state.ResLevel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * منسّق كل خيارات العرض والأداء. يعمل في نطاق خاص به حتى لا تُلغى العملية
 * إذا أُعيد إنشاء الشاشة أثناء تغيير الدقة.
 */
object Tweaks {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var failsafePid: String? = null
    private var countdown: Job? = null

    private fun prefs(ctx: Context) =
        ctx.applicationContext.getSharedPreferences("gamespace", Context.MODE_PRIVATE)

    private fun msg(t: String?) { OverlayState.tweakMsg.value = t }

    fun requestRoot() {
        scope.launch {
            val ok = RootAccess.request()
            msg(if (ok) "تم منح الروت ✓ — الميزات المتقدمة متاحة الآن"
            else "لم يُمنح الروت. اسمح لـ Game Space من Magisk أو KernelSU ثم اضغط «طلب الروت» مجددًا.")
        }
    }

    // ---------- الأوضاع ----------
    fun applyMode(ctx: Context, m: PowerMode) {
        val app = ctx.applicationContext
        scope.launch {
            syncRefresh(app)
            if (m != PowerMode.BALANCED) {
                if (RootAccess.ensure()) SystemTweaks.applyRootMode(m)
            } else if (RootAccess.isGranted()) {
                SystemTweaks.restoreHardware()
            }
        }
    }

    fun onServiceStopped(ctx: Context) {
        val app = ctx.applicationContext
        scope.launch {
            GameBooster.restoreRefreshRate(app)
            if (RootAccess.isGranted()) SystemTweaks.restoreHardware()
        }
    }

    // ---------- معدل التحديث ----------
    private fun desiredHz(): Int {
        val t = OverlayState.refreshTarget.value
        return if (t != 0) t else if (OverlayState.mode.value != PowerMode.BALANCED) 120 else 0
    }

    private suspend fun syncRefresh(ctx: Context) {
        val hz = desiredHz()
        if (hz == 0) { GameBooster.restoreRefreshRate(ctx); return }
        if (!GameBooster.canWriteSettings(ctx)) RootAccess.ensure()
        val ok = GameBooster.forceRefreshRate(ctx, hz.toFloat())
        if (!ok) msg("تثبيت معدل التحديث يتطلب صلاحية «تعديل إعدادات النظام» أو الروت")
    }

    fun setRefresh(ctx: Context, hz: Int) {
        val app = ctx.applicationContext
        OverlayState.refreshTarget.value = hz
        scope.launch { syncRefresh(app) }
    }

    // ---------- MSAA ----------
    fun setMsaa(on: Boolean) {
        scope.launch {
            if (!RootAccess.ensure()) { msg("MSAA يتطلب روت"); return@launch }
            val ok = SystemTweaks.setMsaa(on)
            OverlayState.msaaOn.value = ok && on
            msg(if (ok) "Force MSAA ${if (on) "مفعّل" else "متوقف"} — أعد تشغيل اللعبة ليظهر الأثر (قد لا يؤثر على ألعاب Vulkan/GLES3)"
            else "تعذّر تطبيق MSAA")
        }
    }

    // ---------- اللمس ----------
    fun setTouch(ctx: Context, on: Boolean) {
        val app = ctx.applicationContext
        scope.launch {
            RootAccess.ensure()                      // يظهر طلب الروت مرة واحدة فقط إن لم يُحسم
            val p = prefs(app)
            if (on) {
                val applied = mutableListOf<String>()
                if (!p.getBoolean("touch_saved", false)) {
                    val ptr = runCatching { Settings.System.getInt(app.contentResolver, "pointer_speed", 0) }.getOrDefault(0)
                    val lp = RootAccess.sh("settings get secure long_press_timeout").out
                        .firstOrNull()?.trim()?.toIntOrNull() ?: -1
                    p.edit().putBoolean("touch_saved", true).putInt("t_ptr", ptr).putInt("t_lp", lp).apply()
                }
                if (GameBooster.putSystemInt(app, "pointer_speed", 7)) applied += "سرعة المؤشر"
                if (RootAccess.isGranted()) {
                    RootAccess.sh("settings put secure long_press_timeout 250")
                    applied += "مهلة الضغط المطوّل"
                    if (SystemTweaks.applyTouchNodes(true) > 0) applied += "إعدادات لوحة اللمس"
                }
                OverlayState.touchOn.value = applied.isNotEmpty()
                msg(if (applied.isEmpty()) "لم يتوفر أي تعديل: فعّل «تعديل إعدادات النظام» أو الروت"
                else "طُبّق: ${applied.joinToString("، ")}" +
                    if (RootAccess.isGranted()) "" else " (بدون روت: تحسين محدود)")
            } else {
                if (p.getBoolean("touch_saved", false)) {
                    GameBooster.putSystemInt(app, "pointer_speed", p.getInt("t_ptr", 0))
                    if (RootAccess.isGranted()) {
                        val lp = p.getInt("t_lp", -1)
                        RootAccess.sh(
                            if (lp > 0) "settings put secure long_press_timeout $lp"
                            else "settings delete secure long_press_timeout"
                        )
                        SystemTweaks.applyTouchNodes(false)
                    }
                    p.edit().putBoolean("touch_saved", false).apply()
                }
                OverlayState.touchOn.value = false
                msg("تم إيقاف تحسين اللمس واستعادة القيم السابقة")
            }
        }
    }

    // ---------- دقة العرض (روت) مع تراجع تلقائي ----------
    fun setResolution(ctx: Context, level: ResLevel) {
        val app = ctx.applicationContext
        scope.launch {
            if (!RootAccess.ensure()) { msg("تغيير الدقة يتطلب روت"); return@launch }
            countdown?.cancel()
            if (level == ResLevel.NATIVE) { revertNow(); return@launch }

            val phys = readPhysical() ?: run { msg("تعذّر قراءة أبعاد الشاشة"); return@launch }
            val (pw, ph, pd) = phys
            val factor = level.longSide.toFloat() / max(pw, ph)
            val w = (pw * factor).roundToInt() and 1.inv()
            val h = (ph * factor).roundToInt() and 1.inv()
            val dens = (pd * factor).roundToInt()

            // شبكة أمان تعمل داخل الروت حتى لو أُغلق التطبيق: تتراجع بعد 25 ثانية
            killFailsafe()
            failsafePid = RootAccess.sh(
                "nohup sh -c 'sleep 25; wm size reset; wm density reset' >/dev/null 2>&1 & echo \$!"
            ).out.lastOrNull()?.trim()

            RootAccess.sh("wm density $dens", "wm size ${w}x$h")
            OverlayState.resLevel.value = level
            msg("الدقة الآن ${w}x$h — ثبّتها خلال 20 ثانية وإلا سيتم التراجع تلقائيًا")
            countdown = scope.launch {
                for (s in 20 downTo 1) { OverlayState.pendingRevert.value = s; delay(1000) }
                revertNow()
            }
        }
    }

    fun confirmResolution() {
        scope.launch {
            countdown?.cancel()
            killFailsafe()
            OverlayState.pendingRevert.value = null
            msg("تم تثبيت الدقة. للرجوع اختر «أصلية».")
        }
    }

    fun revertResolution() {
        scope.launch { countdown?.cancel(); revertNow() }
    }

    private fun revertNow() {
        killFailsafe()
        RootAccess.sh("wm size reset", "wm density reset")
        OverlayState.resLevel.value = ResLevel.NATIVE
        OverlayState.pendingRevert.value = null
        msg("تم الرجوع إلى الدقة الأصلية")
    }

    private fun killFailsafe() {
        failsafePid?.let { RootAccess.sh("kill $it") }
        failsafePid = null
    }

    private fun readPhysical(): Triple<Int, Int, Int>? {
        val size = RootAccess.sh("wm size").out.joinToString(" ")
        val dens = RootAccess.sh("wm density").out.joinToString(" ")
        val m = Regex("Physical size:\\s*(\\d+)x(\\d+)").find(size) ?: return null
        val d = Regex("Physical density:\\s*(\\d+)").find(dens) ?: return null
        return Triple(m.groupValues[1].toInt(), m.groupValues[2].toInt(), d.groupValues[1].toInt())
    }
}
