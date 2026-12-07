package com.mohmed.chat

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager

/**
 * تبديل أيقونة التطبيق من غير تحديث: ٩ أيقونات مربوطة بـ ٩ activity-alias.
 * بيرجّع true لو الأيقونة الشغالة اتغيّرت فعلاً (وقتها لازم نعيد فتح التطبيق،
 * لأن أندرويد نفسه بيقفل المهمة اللي كانت شغالة على الأيقونة القديمة).
 */
object IconSwitch {

    private fun component(ctx: Context, i: Int) =
        ComponentName(ctx.packageName, ctx.packageName + ".Launcher" + i)

    /** رقم الأيقونة الشغالة دلوقتي (0 لو مفيش). */
    fun current(ctx: Context): Int {
        val pm = ctx.packageManager
        for (i in 1..9) {
            val st = try {
                pm.getComponentEnabledSetting(component(ctx, i))
            } catch (e: Exception) {
                PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
            }
            if (st == PackageManager.COMPONENT_ENABLED_STATE_ENABLED) return i
        }
        return 0
    }

    fun wanted(key: Any?): Int {
        val n = key?.toString()?.trim()?.toIntOrNull() ?: 1
        return if (n in 1..9) n else 1
    }

    /**
     * يغيّر الأيقونة لو محتاجة تغيير بس، وبيتأكد بعدها إن الأيقونة الجديدة هي الشغالة.
     * بيرجّع true بس لو الأيقونة اتغيّرت فعلاً.
     */
    fun apply(ctx: Context, key: Any?): Boolean {
        val want = wanted(key)
        if (current(ctx) == want) return false
        val pm = ctx.packageManager
        for (attempt in 0 until 3) {
            for (i in 1..9) {
                val state = if (i == want) PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                            else PackageManager.COMPONENT_ENABLED_STATE_DISABLED
                try {
                    pm.setComponentEnabledSetting(component(ctx, i), state, PackageManager.DONT_KILL_APP)
                } catch (ignored: Exception) {
                }
            }
            if (current(ctx) == want) return true
            try {
                Thread.sleep(150)
            } catch (ignored: Exception) {
            }
        }
        return false
    }
}
