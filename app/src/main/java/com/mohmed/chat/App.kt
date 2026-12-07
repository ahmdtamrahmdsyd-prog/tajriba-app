package com.mohmed.chat

import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.os.Handler
import android.os.Looper

/**
 * بيقيس التطبيق واقف قدام المستخدم ولا لأ، وبيغيّر الأيقونة بس والتطبيق في الخلفية.
 *
 * السبب: أندرويد بيقفل المهمة اللي بقت شغالة على activity-alias في نفس اللحظة اللي
 * بنعطّله فيها، فلو غيّرنا الأيقونة والتطبيق مفتوح، التطبيق بيقفل قدام المستخدم.
 * الحل: بنأجّل التغيير لحد ما كل الشاشات تقف (التطبيق بقى في الخلفية)، فمفيش حاجة
 * ظاهرة بتتقفل، والأيقونة بتكون الجديدة أول ما يرجع للشاشة الرئيسية.
 */
class App : Application() {

    private var started = 0
    private val main = Handler(Looper.getMainLooper())

    override fun onCreate() {
        super.onCreate()
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: Activity) {
                started++
            }

            override fun onActivityStopped(activity: Activity) {
                if (started > 0) started--
                if (started == 0) scheduleIconApply()
            }

            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
            override fun onActivityResumed(activity: Activity) {}
            override fun onActivityPaused(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
        })
    }

    /** بنستنى شوية عشان نقلب الشاشات جوه التطبيق ما يتحسبش "خروج". */
    private fun scheduleIconApply() {
        main.postDelayed({
            if (started > 0) return@postDelayed
            val want = Store.cachedIcon(this)
            if (IconSwitch.wanted(want) == IconSwitch.current(this)) return@postDelayed
            Thread {
                try {
                    IconSwitch.apply(this, want)
                } catch (ignored: Exception) {
                }
            }.start()
        }, 900L)
    }
}
