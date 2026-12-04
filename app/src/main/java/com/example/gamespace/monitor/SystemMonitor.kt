package com.example.gamespace.monitor

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.display.DisplayManager
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.view.Display
import com.example.gamespace.root.RootAccess
import com.example.gamespace.state.OverlayState
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

data class SystemStats(
    val fps: Int? = null,                // null = غير متاح (يتطلب روت)
    val refreshHz: Int = 0,
    val batteryTemp: Float = 0f,
    val batteryLevel: Int = 0,
    val thermalStatus: Int = 0,
    val cpuTemp: Float? = null,
    val gpuTemp: Float? = null,
    val maxFreqMhz: Int? = null,
    val ramUsedMb: Long = 0,
    val ramTotalMb: Long = 1
)

fun thermalLabel(s: Int) = when {
    s <= 0 -> "طبيعي"
    s == 1 -> "دافئ"
    s == 2 -> "متوسط"
    s == 3 -> "مرتفع"
    else -> "حرج"
}

/** بدون روت: بطارية/رام/حالة حرارية/معدل الشاشة. مع الروت: FPS وحرارة CPU/GPU والترددات. */
class SystemMonitor(private val ctx: Context) {

    private var layer: String? = null
    private var layerPkg: String? = null

    private val script = """
        for c in /sys/devices/system/cpu/cpu[0-9]*; do echo "F ${'$'}(cat ${'$'}c/cpufreq/scaling_cur_freq 2>/dev/null || echo 0)"; done
        for z in /sys/class/thermal/thermal_zone*; do echo "T ${'$'}(cat ${'$'}z/type 2>/dev/null) ${'$'}(cat ${'$'}z/temp 2>/dev/null)"; done
    """.trimIndent()

    suspend fun sample(): SystemStats = withContext(Dispatchers.IO) {
        val b = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val scale = (b?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100).coerceAtLeast(1)
        val level = (b?.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) ?: 0) * 100 / scale
        val bTemp = (b?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10f

        val mi = ActivityManager.MemoryInfo()
        ctx.getSystemService(ActivityManager::class.java).getMemoryInfo(mi)
        val hz = ctx.getSystemService(DisplayManager::class.java)
            .getDisplay(Display.DEFAULT_DISPLAY)?.refreshRate?.roundToInt() ?: 0
        val thermal = if (Build.VERSION.SDK_INT >= 29)
            ctx.getSystemService(PowerManager::class.java).currentThermalStatus else 0

        var cpuT: Float? = null
        var gpuT: Float? = null
        var freq: Int? = null
        var fps: Int? = null

        if (RootAccess.isGranted()) {
            var maxF = 0
            var c = 0f
            var g = 0f
            for (l in Shell.cmd(script).exec().out) {
                if (l.startsWith("F ")) {
                    maxF = maxOf(maxF, ((l.removePrefix("F ").trim().toLongOrNull() ?: 0L) / 1000).toInt())
                } else if (l.startsWith("T ")) {
                    val p = l.removePrefix("T ").trim().split(" ")
                    val type = p.firstOrNull() ?: continue
                    val raw = p.lastOrNull()?.toFloatOrNull() ?: continue
                    val t = if (raw > 1000f) raw / 1000f else raw
                    if (t in 1f..150f) {
                        if (type.contains("gpu")) g = maxOf(g, t)
                        else if (type.contains("cpu")) c = maxOf(c, t)
                    }
                }
            }
            cpuT = c.takeIf { it > 0f }; gpuT = g.takeIf { it > 0f }; freq = maxF.takeIf { it > 0 }
            OverlayState.game.value?.let { fps = readFps(it) }
        } else {
            cpuT = readCpuTemp(); freq = readMaxFreq()
        }

        SystemStats(
            fps = fps, refreshHz = hz, batteryTemp = bTemp, batteryLevel = level,
            thermalStatus = thermal, cpuTemp = cpuT, gpuTemp = gpuT, maxFreqMhz = freq,
            ramUsedMb = (mi.totalMem - mi.availMem) / (1024 * 1024),
            ramTotalMb = (mi.totalMem / (1024 * 1024)).coerceAtLeast(1)
        )
    }

    /** يعدّ الإطارات المعروضة في آخر ثانية من طبقة اللعبة في SurfaceFlinger (روت). */
    private fun readFps(pkg: String): Int? {
        if (layer == null || layerPkg != pkg) {
            layerPkg = pkg
            layer = Shell.cmd("dumpsys SurfaceFlinger --list").exec().out
                .filter { it.contains(pkg) }
                .let { l -> l.firstOrNull { it.startsWith("SurfaceView") } ?: l.firstOrNull() }
        }
        val name = layer ?: return null
        val out = Shell.cmd("dumpsys SurfaceFlinger --latency '$name'").exec().out
        val ts = out.drop(1).mapNotNull {
            it.trim().split(Regex("\\s+")).getOrNull(1)?.toLongOrNull()
        }.filter { it > 0 && it != Long.MAX_VALUE }
        if (ts.size < 2) { layer = null; return null }
        val last = ts.max()
        return ts.count { it > last - 1_000_000_000L }
    }

    private fun readCpuTemp(): Float? = runCatching {
        File("/sys/class/thermal").listFiles { f -> f.name.startsWith("thermal_zone") }
            ?.mapNotNull { z ->
                runCatching {
                    if (!File(z, "type").readText().contains("cpu")) return@runCatching null
                    val raw = File(z, "temp").readText().trim().toFloat()
                    (if (raw > 1000f) raw / 1000f else raw).takeIf { it in 1f..150f }
                }.getOrNull()
            }?.maxOrNull()
    }.getOrNull()

    private fun readMaxFreq(): Int? = runCatching {
        (0 until Runtime.getRuntime().availableProcessors()).mapNotNull { i ->
            runCatching {
                File("/sys/devices/system/cpu/cpu$i/cpufreq/scaling_cur_freq")
                    .readText().trim().toLong().div(1000).toInt()
            }.getOrNull()
        }.maxOrNull()
    }.getOrNull()
}
