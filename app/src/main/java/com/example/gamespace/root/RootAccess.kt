package com.example.gamespace.root

import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext

enum class RootState { UNKNOWN, GRANTED, DENIED }

/** الروت اختياري: لا يُطلب إلا عند استخدام ميزة تحتاجه، ولا يُعاد طلبه تلقائيًا بعد الرفض. */
object RootAccess {
    val state = MutableStateFlow(RootState.UNKNOWN)

    fun isGranted() = state.value == RootState.GRANTED

    /** فحص هادئ بدون إظهار أي نافذة طلب. */
    fun peek() {
        Shell.getCachedShell()?.let { state.value = if (it.isRoot) RootState.GRANTED else RootState.DENIED }
    }

    /** يطلب الروت صراحةً (يظهر طلب Magisk/KernelSU). */
    suspend fun request(): Boolean = withContext(Dispatchers.IO) {
        if (state.value == RootState.DENIED) runCatching { Shell.getCachedShell()?.close() }
        val ok = runCatching { Shell.getShell().isRoot }.getOrDefault(false)
        state.value = if (ok) RootState.GRANTED else RootState.DENIED
        ok
    }

    /** يطلب الروت مرة واحدة فقط إذا لم يُحسم بعد. يعيد هل الروت متاح. */
    suspend fun ensure(): Boolean = when (state.value) {
        RootState.GRANTED -> true
        RootState.DENIED -> false
        RootState.UNKNOWN -> request()
    }

    fun sh(vararg cmds: String): Shell.Result = Shell.cmd(*cmds).exec()
}
