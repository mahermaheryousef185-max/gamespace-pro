package com.example.gamespace.boost

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.provider.Settings
import android.provider.Telephony
import android.telecom.TelecomManager
import com.example.gamespace.root.RootAccess
import com.example.gamespace.state.OverlayState
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

data class KnownGame(val pkg: String, val label: String)

val KNOWN_GAMES = listOf(
    KnownGame("com.tencent.ig", "PUBG (عالمية)"),
    KnownGame("com.pubg.krmobile", "PUBG (كورية)"),
    KnownGame("com.vng.pubgmobile", "PUBG (فيتنامية)"),
    KnownGame("com.rekoo.pubgm", "PUBG (تايوانية)"),
    KnownGame("com.pubg.imobile", "BGMI (الهند)"),
    KnownGame("com.tencent.iglite", "PUBG Lite")
)

/** تنظيف الرام، معدل التحديث، تشغيل اللعبة. يستخدم الروت إن توفر وإلا يكتفي بما يسمح به النظام. */
object GameBooster {

    data class CleanResult(val cleaned: Int, val freedMb: Long)

    private const val PEAK = "peak_refresh_rate"
    private const val MIN = "min_refresh_rate"

    private fun prefs(ctx: Context) =
        ctx.applicationContext.getSharedPreferences("gamespace", Context.MODE_PRIVATE)

    // ---------- الألعاب ----------
    fun isInstalled(ctx: Context, pkg: String) =
        runCatching { ctx.packageManager.getApplicationInfo(pkg, 0); true }.getOrDefault(false)

    fun appLabel(ctx: Context, pkg: String): String = runCatching {
        val pm = ctx.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    }.getOrDefault(pkg)

    fun detectGames(ctx: Context): List<KnownGame> {
        val known = KNOWN_GAMES.filter { isInstalled(ctx, it.pkg) }
        val custom = OverlayState.customGames.value
            .filter { p -> known.none { it.pkg == p } && isInstalled(ctx, p) }
            .map { KnownGame(it, appLabel(ctx, it)) }
        return known + custom
    }

    fun launch(ctx: Context, pkg: String): Boolean {
        val i = ctx.packageManager.getLaunchIntentForPackage(pkg) ?: return false
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(i)
        return true
    }

    // ---------- تنظيف الرام ----------
    fun protectedPackages(ctx: Context): Set<String> {
        val set = mutableSetOf(
            ctx.packageName, "com.android.systemui", "com.android.phone", "com.google.android.gms"
        )
        set += KNOWN_GAMES.map { it.pkg }
        set += OverlayState.customGames.value
        OverlayState.game.value?.let { set += it }
        ctx.packageManager
            .resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)
            ?.activityInfo?.packageName?.let { set += it }
        Settings.Secure.getString(ctx.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
            ?.substringBefore('/')?.let { set += it }
        ctx.getSystemService(TelecomManager::class.java)?.defaultDialerPackage?.let { set += it }
        Telephony.Sms.getDefaultSmsPackage(ctx)?.let { set += it }
        return set
    }

    /**
     * مع الروت: am force-stop لتطبيقات المستخدم + تفريغ الكاش (drop_caches).
     * بدون روت: killBackgroundProcesses لعمليات الخلفية فقط.
     */
    suspend fun cleanRam(ctx: Context): CleanResult = withContext(Dispatchers.IO) {
        val app = ctx.applicationContext
        val am = app.getSystemService(ActivityManager::class.java)
        fun avail(): Long {
            val mi = ActivityManager.MemoryInfo(); am.getMemoryInfo(mi); return mi.availMem
        }
        val before = avail()
        val keep = protectedPackages(app)
        val sysFlags = ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP
        val targets = app.packageManager.getInstalledApplications(0)
            .filter { (it.flags and sysFlags) == 0 }
            .map { it.packageName }
            .filter { it !in keep }
        if (RootAccess.isGranted()) {
            if (targets.isNotEmpty()) Shell.cmd(*targets.map { "am force-stop $it" }.toTypedArray()).exec()
            Shell.cmd("sync", "echo 3 > /proc/sys/vm/drop_caches").exec()
        } else {
            targets.forEach { am.killBackgroundProcesses(it) }
        }
        delay(1500)
        CleanResult(targets.size, ((avail() - before) / (1024 * 1024)).coerceAtLeast(0))
    }

    /** askRoot: يطلب الروت مرة واحدة إن لم يُحسم بعد (لا يتكرر بعد الرفض). */
    suspend fun cleanAndReport(ctx: Context, askRoot: Boolean = true) {
        if (OverlayState.cleaning.value) return
        OverlayState.cleaning.value = true
        try {
            if (askRoot) RootAccess.ensure()
            val r = cleanRam(ctx)
            val how = if (RootAccess.isGranted()) "إغلاق كامل + تفريغ الكاش" else "إغلاق عمليات الخلفية"
            OverlayState.cleanMsg.value = "$how: ${r.cleaned} تطبيق • الرام الحرة +${r.freedMb} MB"
        } finally {
            OverlayState.cleaning.value = false
        }
    }

    // ---------- كتابة إعدادات النظام: بصلاحية WRITE_SETTINGS أو بالروت ----------
    fun canWriteSettings(ctx: Context) = Settings.System.canWrite(ctx)

    fun putSystemFloat(ctx: Context, key: String, v: Float): Boolean {
        if (Settings.System.canWrite(ctx))
            return runCatching { Settings.System.putFloat(ctx.contentResolver, key, v); true }.getOrDefault(false)
        if (RootAccess.isGranted()) return Shell.cmd("settings put system $key $v").exec().isSuccess
        return false
    }

    fun putSystemInt(ctx: Context, key: String, v: Int): Boolean {
        if (Settings.System.canWrite(ctx))
            return runCatching { Settings.System.putInt(ctx.contentResolver, key, v); true }.getOrDefault(false)
        if (RootAccess.isGranted()) return Shell.cmd("settings put system $key $v").exec().isSuccess
        return false
    }

    // ---------- معدل التحديث ----------
    fun forceRefreshRate(ctx: Context, hz: Float): Boolean {
        if (!Settings.System.canWrite(ctx) && !RootAccess.isGranted()) return false
        val p = prefs(ctx)
        val cr = ctx.contentResolver
        if (!p.getBoolean("rr_forced", false)) {
            p.edit()
                .putFloat("rr_peak", Settings.System.getFloat(cr, PEAK, 0f))
                .putFloat("rr_min", Settings.System.getFloat(cr, MIN, 0f))
                .putBoolean("rr_forced", true).apply()
        }
        val a = putSystemFloat(ctx, PEAK, hz)
        val b = putSystemFloat(ctx, MIN, hz)
        return a && b
    }

    fun restoreRefreshRate(ctx: Context) {
        val p = prefs(ctx)
        if (!p.getBoolean("rr_forced", false)) return
        putSystemFloat(ctx, PEAK, p.getFloat("rr_peak", 0f))
        putSystemFloat(ctx, MIN, p.getFloat("rr_min", 0f))
        p.edit().putBoolean("rr_forced", false).apply()
    }
}
