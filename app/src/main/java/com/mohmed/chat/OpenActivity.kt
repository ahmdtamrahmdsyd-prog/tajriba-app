package com.mohmed.chat

import android.app.Activity
import android.content.Intent
import android.os.Bundle

/** بوابة الضغط على الإشعار: بتفتح المحادثة في الواجهة اللي شغالة (ويب أو أصلية). */
class OpenActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // المستخدم دوس على إشعار المكالمه: الرنه تقف.
        Ring.stop(this)
        val web = Store.cachedUi(this) == "web" && Store.cachedWebUrl(this).isNotBlank()
        val target = if (web) WebUiActivity::class.java else ChatActivity::class.java
        val next = Intent(this, target)
        intent?.extras?.let { next.putExtras(it) }
        next.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or
            Intent.FLAG_ACTIVITY_SINGLE_TOP
        try {
            startActivity(next)
        } catch (ignored: Exception) {
        }
        finish()
    }
}
