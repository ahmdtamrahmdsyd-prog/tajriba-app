package com.mohmed.tajriba

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** بيشتغل حتى لو التطبيق مقفول، ويقرا آخر إعدادات اتقرأت من السيرفر. */
class NotificationReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val prefs = context.getSharedPreferences("tajriba", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("notifOn", false)) return
        val text = prefs.getString("notifText", null)
        if (text.isNullOrBlank()) return
        Notifier.show(context, text)
    }
}
