package com.mohmed.chat

import android.app.Activity
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper

/**
 * تبديل أيقونة التطبيق من غير تحديث: ٩ أيقونات مربوطة بـ ٩ activity-alias.
 *
 * أندرويد نفسه بيقفل المهمة اللي بقت شغالة على activity-alias في نفس اللحظة اللي
 * بنعطّله فيها، ومفيش طريقة نمنع ده. عشان كده بنغيّر الأيقونة في وقتين بس:
 *  ١) أول ما التطبيق يفتح بعد تثبيت جديد، لو الأيقونة المحفوظة على حسابه مختلفة عن
 *     اللي جوه النسخة — بنغيّرها في أول ثانية وبنعيد فتح التطبيق على طول، فالمستخدم
 *     ما بيشوفش الأيقونة القديمة ومش بيحس إنه اتقفل.
 *  ٢) وهو في الخلفية (App.kt) لو الأيقونة اتغيّرت وهو جوه التطبيق.
 */
object IconSwitch {

    private fun component(ctx: Context, i: Int) =
        ComponentName(ctx.packageName, ctx.packageName + ".Launcher" + i)

    /** رقم الأيقونة الشغالة دلوقتي (0 لو مفيش). */
    fun current(ctx: Context): Int {
        val pm = ctx.packageManager
        for (i in 1..9) {
            val c = component(ctx, i)
            val st = try {
                pm.getComponentEnabledSetting(c)
            } catch (e: Exception) {
                PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
            }
            val on = when (st) {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER,
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED_UNTIL_USED -> false
                // لمسّناش الأيقونة دي قبل كده: الحكم للمانيفست (أول تثبيت)
                else -> try {
                    pm.getActivityInfo(c, 0).enabled
                } catch (e: Exception) {
                    false
                }
            }
            if (on) return i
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

    private fun relaunchPending(ctx: Context): PendingIntent {
        val i = Intent(ctx, AuthActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        var flags = PendingIntent.FLAG_UPDATE_CURRENT
        if (android.os.Build.VERSION.SDK_INT >= 23) flags = flags or PendingIntent.FLAG_IMMUTABLE
        return PendingIntent.getActivity(ctx, 4321, i, flags)
    }

    /**
     * أول فتحة بعد تثبيت جديد: لو الأيقونة المختارة مختلفة عن اللي جوه النسخة،
     * بنغيّرها فورًا وبنجهّز إعادة فتح تلقائية لو أندرويد قفل الشاشة.
     * محاولة واحدة بس لكل أيقونة (عشان ما يحصلش لوب).
     */
    fun startupCatchUp(activity: Activity) {
        val ctx = activity.applicationContext
        val want = Store.cachedIcon(ctx)
        if (wanted(want) == current(ctx)) return
        val prefs = ctx.getSharedPreferences("app", Context.MODE_PRIVATE)
        if (prefs.getString("iconStartupTried", "") == want) return
        prefs.edit().putString("iconStartupTried", want).apply()

        val pi = relaunchPending(ctx)
        try {
            val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            // احتياطي: لو أندرويد قفل العملية، البث ده بيرجّع التطبيق لوحده
            am.setWindow(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + 1300L, 900L, pi)
        } catch (ignored: Exception) {
        }

        Thread {
            try {
                apply(ctx, want)
            } catch (ignored: Exception) {
            }
            Handler(Looper.getMainLooper()).postDelayed({
                // التطبيق لسه عايش؟ نلغي الاحتياطي، مفيش داعي نعيد فتحه
                val alive = !activity.isFinishing && !activity.isDestroyed
                if (alive) {
                    try {
                        (ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(pi)
                    } catch (ignored: Exception) {
                    }
                }
            }, 800L)
        }.start()
    }
}
