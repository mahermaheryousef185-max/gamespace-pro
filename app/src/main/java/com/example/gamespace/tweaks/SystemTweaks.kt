package com.example.gamespace.tweaks

import com.example.gamespace.state.PowerMode
import com.topjohnwu.superuser.Shell

/** أوامر تتطلب روت. تُستدعى فقط بعد التأكد من منح الصلاحية. */
object SystemTweaks {
    private const val CPU_GOV_GLOB = "/sys/devices/system/cpu/cpu[0-9]*/cpufreq/scaling_governor"
    private const val KGSL = "/sys/class/kgsl/kgsl-3d0"                          // Qualcomm فقط
    private const val THERMAL_SCONFIG = "/sys/class/thermal/thermal_message/sconfig" // Xiaomi
    // عقد محتملة لوضع اللمس للألعاب؛ تختلف بين الأجهزة وقد لا تتوفر على جهازك.
    private val TOUCH_NODES = listOf(
        "/proc/touchpanel/game_switch_enable",
        "/sys/devices/virtual/touch/touch_dev/game_mode"
    )

    private val hw = LinkedHashMap<String, String>()
    private val touch = LinkedHashMap<String, String>()

    private fun sh(vararg c: String): Shell.Result = Shell.cmd(*c).exec()

    private fun read(path: String): String? {
        val r = sh("cat $path 2>/dev/null")
        return if (r.isSuccess) r.out.joinToString("\n").trim().ifEmpty { null } else null
    }

    private fun write(path: String, value: String, store: MutableMap<String, String>) {
        if (path !in store) read(path)?.let { store[path] = it }
        sh("echo $value > $path")
    }

    private fun restore(store: MutableMap<String, String>) {
        store.entries.toList().asReversed().forEach { (p, v) -> sh("echo $v > $p") }
        store.clear()
    }

    // ---------- CPU / GPU / Thermal حسب وضع الأداء ----------
    @Synchronized
    fun applyRootMode(mode: PowerMode) {
        restore(hw)                                   // ابدأ دائمًا من القيم الأصلية
        when (mode) {
            PowerMode.BALANCED -> Unit
            PowerMode.PERFORMANCE -> { cpuGovernor("performance"); gpuMax(false) }
            PowerMode.DIABLO -> { cpuGovernor("performance"); gpuMax(true); thermalGameProfile() }
        }
    }

    @Synchronized fun restoreHardware() = restore(hw)

    private fun cpuGovernor(gov: String) {
        sh("ls -d $CPU_GOV_GLOB").out.filter { it.isNotBlank() }.forEach { write(it.trim(), gov, hw) }
    }

    private fun gpuMax(extreme: Boolean) {
        val freqs = read("$KGSL/devfreq/available_frequencies")
            ?.split(" ")?.mapNotNull { it.toLongOrNull() } ?: return
        if (freqs.isEmpty()) return
        val max = freqs.max()
        write("$KGSL/devfreq/governor", "performance", hw)
        write("$KGSL/devfreq/max_freq", max.toString(), hw)
        write("$KGSL/devfreq/min_freq", max.toString(), hw)
        if (extreme) listOf("force_clk_on", "force_bus_on", "force_rail_on", "force_no_nap")
            .forEach { write("$KGSL/$it", "1", hw) }
    }

    private fun thermalGameProfile() {
        if (read(THERMAL_SCONFIG) != null) write(THERMAL_SCONFIG, "10", hw)
    }

    // ---------- MSAA (خيار المطورين: Force 4x MSAA) ----------
    fun setMsaa(on: Boolean): Boolean =
        sh("setprop debug.egl.force_msaa ${if (on) "true" else "false"}").isSuccess

    // ---------- لوحة اللمس ----------
    @Synchronized
    fun applyTouchNodes(on: Boolean): Int {
        if (!on) { restore(touch); return 0 }
        var n = 0
        TOUCH_NODES.forEach { p -> if (sh("[ -e $p ]").isSuccess) { write(p, "1", touch); n++ } }
        return n
    }
}
