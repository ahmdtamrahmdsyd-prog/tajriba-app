package com.mohmed.tajriba

import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

class TajribaMessagingService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        TokenSync.save(this, token)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val title = message.notification?.title ?: message.data["title"] ?: "تجربة"
        val body = message.notification?.body ?: message.data["body"] ?: "فيه جديد في تجربة"
        Notifier.showWithTitle(this, title, body)
    }
}
