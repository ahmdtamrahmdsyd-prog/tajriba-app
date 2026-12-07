package com.mohmed.chat

import android.app.Activity
import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process

/**
 * بيقيس التطبيق واقف قدام المستخدم ولا لأ، وبيغيّر الأيقونة بس والتطبيق في الخلفية فعلاً.
 *
 * السبب: أندرويد بيقفل المهمة اللي بقت شغالة على activity-alias في نفس اللحظة اللي
 * بنعطّله فيها، فلو غيّرنا الأيقونة والتطبيق مفتوح، التطبيق بيقفل قدام المستخدم.
 *
 * القواعد اللي ماشيين عليها:
 *  ١) مفيش أي لمس للأيقونة لو المختارة = الشغالة (مفيش تغيير = مفيش أي حاجة تحصل).
 *  ٢) التغيير بيحصل مرة واحدة بس، ولما التطبيق يبقى في الخلفية بجد
 *     (مش وقت ما بننقل بين الشاشات، ومش والتطبيق ظاهر).
 *  ٣) قبل التغيير الصفحة بتكون سجّلت آخر شاشة وموضع التمرير، فأول ما يفتح تاني
 *     بيرجع لنفس المحادثة ونفس المكان.
 */
class App : Application() {

    private var started = 0
    private var resumed = 0
    private var tries = 0
    private val main = Handler(Looper.getMainLooper())
    private var pending: Runnable? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: Activity) {
                started++
                cancelPending()
            }

            override fun onActivityResumed(activity: Activity) {
                resumed++
                cancelPending()
            }

            override fun onActivityPaused(activity: Activity) {
                if (resumed > 0) resumed--
            }

            override fun onActivityStopped(activity: Activity) {
                if (started > 0) started--
                if (started == 0) scheduleIconApply()
            }

            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
        })
    }

    private fun cancelPending() {
        pending?.let { main.removeCallbacks(it) }
        pending = null
    }

    /** بنستنى شوية عشان نقلب الشاشات جوه التطبيق ما يتحسبش "خروج". */
    private fun scheduleIconApply() {
        // مفيش تغيير؟ مفيش أي حاجة تحصل خالص.
        val want = Store.cachedIcon(this)
        if (IconSwitch.wanted(want) == IconSwitch.current(this)) {
            cancelPending()
            return
        }
        cancelPending()
        tries = 0
        val r = Runnable { checkAndApply(want) }
        pending = r
        main.postDelayed(r, 1200L)
    }

    private fun checkAndApply(want: String) {
        pending = null
        // لسه فيه شاشة شغالة أو ظاهرة؟ نستنى تاني (بحد أقصى ~١٠ ثواني)
        if (started > 0 || resumed > 0 || !isReallyBackground()) {
            if (tries++ < 8) {
                val r = Runnable { checkAndApply(want) }
                pending = r
                main.postDelayed(r, 1200L)
            }
            return
        }
        if (IconSwitch.wanted(want) == IconSwitch.current(this)) return
        Thread {
            try {
                IconSwitch.apply(this, want)
            } catch (ignored: Exception) {
            }
        }.start()
    }

    /** التطبيق في الخلفية بجد (مش مجرد إن مفيش شاشة started). */
    private fun isReallyBackground(): Boolean {
        return try {
            val am = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val me = am.runningAppProcesses?.firstOrNull { it.pid == Process.myPid() }
                ?: return true
            me.importance >= ActivityManager.RunningAppProcessInfo.IMPORTANCE_BACKGROUND
        } catch (e: Exception) {
            true
        }
    }

    companion object {
        lateinit var instance: App
            private set
    }
}
