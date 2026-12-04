package com.example.gamespace

import android.app.Application
import com.topjohnwu.superuser.Shell

class GameSpaceApp : Application() {
    companion object {
        init {
            // لا يُطلب الروت عند التشغيل؛ يُطلب فقط عند أول ميزة تحتاجه.
            Shell.enableVerboseLogging = false
            Shell.setDefaultBuilder(
                Shell.Builder.create().setFlags(Shell.FLAG_REDIRECT_STDERR).setTimeout(10)
            )
        }
    }
}
