package com.mohmed.chat

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager

/** تبديل أيقونة التطبيق من غير تحديث: ٩ أيقونات مربوطة بـ ٩ activity-alias. */
object IconSwitch {

    fun apply(ctx: Context, key: Any?) {
        val n = key?.toString()?.trim()?.toIntOrNull() ?: 1
        val want = if (n in 1..9) n else 1
        val pm = ctx.packageManager
        for (i in 1..9) {
            val comp = ComponentName(ctx.packageName, ctx.packageName + ".Launcher" + i)
            val state = if (i == want) PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                        else PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            try {
                pm.setComponentEnabledSetting(comp, state, PackageManager.DONT_KILL_APP)
            } catch (ignored: Exception) {
            }
        }
    }
}
