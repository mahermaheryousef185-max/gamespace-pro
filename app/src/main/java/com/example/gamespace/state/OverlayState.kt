package com.example.gamespace.state

import android.content.Context
import android.content.SharedPreferences
import com.example.gamespace.monitor.SystemStats
import kotlinx.coroutines.flow.MutableStateFlow

enum class PowerMode { BALANCED, PERFORMANCE, DIABLO }

/** مستويات الدقة: القيمة = طول الضلع الأطول بالبكسل (تحافظ على نسبة الشاشة). */
enum class ResLevel(val label: String, val longSide: Int) {
    NATIVE("أصلية", 0), UHD4K("4K", 3840), UHD6K("6K", 5760), UHD8K("8K", 7680)
}

/** حالة مشتركة بين الشاشة الرئيسية والخدمة العائمة (نفس العملية). */
object OverlayState {
    val mode = MutableStateFlow(PowerMode.BALANCED)
    val game = MutableStateFlow<String?>(null)
    val customGames = MutableStateFlow<Set<String>>(emptySet())

    val crosshairOn = MutableStateFlow(false)
    val crosshairColor = MutableStateFlow(0xFFFF1744.toInt())
    val crosshairSize = MutableStateFlow(28)

    // العرض والأداء
    val refreshTarget = MutableStateFlow(0)          // 0 = تلقائي، أو 60/90/120
    val resLevel = MutableStateFlow(ResLevel.NATIVE)
    val pendingRevert = MutableStateFlow<Int?>(null) // ثوانٍ متبقية للتراجع عن الدقة
    val msaaOn = MutableStateFlow(false)
    val touchOn = MutableStateFlow(false)
    val tweakMsg = MutableStateFlow<String?>(null)

    val stats = MutableStateFlow(SystemStats())
    val cleaning = MutableStateFlow(false)
    val cleanMsg = MutableStateFlow<String?>(null)
    val serviceRunning = MutableStateFlow(false)

    private var prefs: SharedPreferences? = null

    fun init(ctx: Context) {
        if (prefs != null) return
        val p = ctx.applicationContext.getSharedPreferences("gamespace", Context.MODE_PRIVATE)
        prefs = p
        game.value = p.getString("game", null)
        crosshairColor.value = p.getInt("ch_color", crosshairColor.value)
        crosshairSize.value = p.getInt("ch_size", crosshairSize.value)
        customGames.value = HashSet(p.getStringSet("custom_games", emptySet()) ?: emptySet())
    }

    fun overlayEnabled(): Boolean = prefs?.getBoolean("overlay_enabled", true) ?: true
    fun setOverlayEnabled(v: Boolean) { prefs?.edit()?.putBoolean("overlay_enabled", v)?.apply() }
    fun setMode(m: PowerMode) { mode.value = m }

    fun setGame(pkg: String?) {
        game.value = pkg
        prefs?.edit()?.putString("game", pkg)?.apply()
    }

    fun setCrosshairColor(c: Int) {
        crosshairColor.value = c
        prefs?.edit()?.putInt("ch_color", c)?.apply()
    }

    fun setCrosshairSize(s: Int) {
        crosshairSize.value = s
        prefs?.edit()?.putInt("ch_size", s)?.apply()
    }

    fun toggleCustom(pkg: String) {
        val n = customGames.value.toMutableSet()
        if (!n.add(pkg)) n.remove(pkg)
        customGames.value = n
        prefs?.edit()?.putStringSet("custom_games", HashSet(n))?.apply()
    }
}
