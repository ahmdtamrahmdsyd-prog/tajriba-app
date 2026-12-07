package com.mohmed.chat

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.os.Build
import androidx.core.app.NotificationCompat
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/** الإشعار اللي بيوصل والتطبيق مقفول: صورة اللي بعت + اسمه + نص الرسالة. */
class MsgService : FirebaseMessagingService() {

    private val pool = Executors.newSingleThreadExecutor()

    override fun onNewToken(token: String) {
        val uid = Store.uid() ?: return
        Store.saveToken(uid, token)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val d = message.data
        // مكالمة داخلة: إشعار ملء الشاشة مع رنة، زي واتساب.
        if (d["type"] == "call") {
            val callId = d["callId"] ?: return
            val fromName = d["fromName"] ?: "مكالمة"
            val avatar = d["avatar"] ?: ""
            pool.execute {
                val large = loadAvatar(avatar, fromName)
                showCall(callId, fromName, large)
            }
            return
        }
        if (d["type"] != "msg") return
        val chatId = d["chatId"] ?: return
        val fromName = d["fromName"] ?: "رسالة جديدة"
        val body = d["text"] ?: ""
        val avatar = d["avatar"] ?: ""
        val fromUid = d["fromUid"] ?: ""

        pool.execute {
            val large = loadAvatar(avatar, fromName)
            show(chatId, fromUid, fromName, body, large)
        }
    }

    private fun loadAvatar(url: String, name: String): Bitmap {
        if (url.isNotBlank()) {
            try {
                val conn = URL(url).openConnection() as HttpURLConnection
                conn.connectTimeout = 8000
                conn.readTimeout = 8000
                conn.doInput = true
                val bmp = conn.inputStream.use { BitmapFactory.decodeStream(it) }
                conn.disconnect()
                if (bmp != null) return circle(bmp)
            } catch (ignored: Exception) {
            }
        }
        return logoBitmap()
    }

    private fun circle(src: Bitmap): Bitmap {
        val size = minOf(src.width, src.height)
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        canvas.drawARGB(0, 0, 0, 0)
        paint.color = Color.WHITE
        canvas.drawCircle(size / 2f, size / 2f, size / 2f, paint)
        paint.xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.SRC_IN)
        val left = (size - src.width) / 2
        val top = (size - src.height) / 2
        canvas.drawBitmap(src, Rect(0, 0, src.width, src.height), Rect(left, top, left + src.width, top + src.height), paint)
        return out
    }

    /** شعار التطبيق نفسه بدل دايره بحرف، زي ما واتساب بتحط شعارها. */
    private fun logoBitmap(): Bitmap {
        try {
            val bmp = BitmapFactory.decodeResource(resources, R.drawable.icon_a1)
            if (bmp != null) return bmp
        } catch (ignored: Exception) {
        }
        return initialBitmap("دردشة")
    }

    private fun initialBitmap(name: String): Bitmap {
        val size = 192
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = Color.parseColor("#E11D48")
        canvas.drawCircle(size / 2f, size / 2f, size / 2f, paint)
        paint.color = Color.WHITE
        paint.textSize = 84f
        paint.textAlign = Paint.Align.CENTER
        paint.typeface = Typeface.DEFAULT_BOLD
        canvas.drawText("دردشة", size / 2f, size / 2f - (paint.fontMetrics.ascent + paint.fontMetrics.descent) / 2f, paint)
        return out
    }

    private fun show(chatId: String, fromUid: String, fromName: String, text: String, large: Bitmap) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel("messages", "الرسائل", NotificationManager.IMPORTANCE_HIGH)
            ch.enableVibration(true)
            nm.createNotificationChannel(ch)
        }

        val intent = Intent(this, OpenActivity::class.java).apply {
            action = "com.mohmed.chat.OPEN_CHAT"
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra("chat_id", chatId)
            putExtra("peer_uid", fromUid)
            putExtra("peer_name", fromName)
        }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val pi = PendingIntent.getActivity(this, chatId.hashCode(), intent, flags)

        val builder = NotificationCompat.Builder(this, "messages")
            .setSmallIcon(R.drawable.ic_notif)
            .setLargeIcon(large)
            .setContentTitle(fromName)
            .setContentText(text)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setColor(androidx.core.content.ContextCompat.getColor(this, R.color.notif_color))
            .setContentIntent(pi)

        // ستايل المحادثة: صورة اللي بعت + اسمه + الرسالة، وزي واتساب في الإشعار المنسدل.
        try {
            val person = androidx.core.app.Person.Builder()
                .setName(fromName)
                .setIcon(androidx.core.graphics.drawable.IconCompat.createWithBitmap(large))
                .build()
            val ms = NotificationCompat.MessagingStyle(person)
                .addMessage(text, System.currentTimeMillis(), person)
            builder.setStyle(ms)
            // زرار الرد السريع من غير ما يفتح التطبيق.
            val reply = androidx.core.app.RemoteInput.Builder("reply_text")
                .setLabel("اكتب رد...")
                .build()
            val replyIntent = Intent(this, ReplyReceiver::class.java).apply {
                putExtra("chat_id", chatId)
                putExtra("peer_uid", fromUid)
                putExtra("peer_name", fromName)
                putExtra("notif_id", chatId.hashCode())
            }
            val replyPi = PendingIntent.getBroadcast(
                this, chatId.hashCode() + 7, replyIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            )
            builder.addAction(
                NotificationCompat.Action.Builder(R.drawable.ic_notif, "رد", replyPi)
                    .addRemoteInput(reply)
                    .setAllowGeneratedReplies(true)
                    .build()
            )
        } catch (ignored: Exception) {
        }

        try {
            nm.notify(chatId.hashCode(), builder.build())
        } catch (ignored: Exception) {
        }
    }

    /** إشعار مكالمة داخلة: ملء الشاشة + رنة، زي واتساب. */
    private fun showCall(callId: String, fromName: String, large: Bitmap) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        // قناة من غير صوت: الرنه بتشغّلها Ring على التكرار (زي واتساب) عشان مايتضاعفش الصوت.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel("calls2", "المكالمات", NotificationManager.IMPORTANCE_HIGH)
            ch.setSound(null, null)
            ch.enableVibration(false)
            ch.lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            nm.createNotificationChannel(ch)
        }
        val intent = Intent(this, OpenActivity::class.java).apply {
            action = "com.mohmed.chat.OPEN_CALL"
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra("call_id", callId)
        }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val pi = PendingIntent.getActivity(this, callId.hashCode(), intent, flags)
        val full = PendingIntent.getActivity(this, callId.hashCode() + 3, intent, flags)
        val stopPi = PendingIntent.getBroadcast(
            this, callId.hashCode() + 11,
            Intent(this, RingStopReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val b = NotificationCompat.Builder(this, "calls2")
            .setSmallIcon(R.drawable.ic_notif)
            .setLargeIcon(large)
            .setContentTitle(fromName)
            .setContentText("مكالمة واردة")
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setOngoing(true)
            .setAutoCancel(true)
            .setFullScreenIntent(full, true)
            .setContentIntent(pi)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setDeleteIntent(stopPi)
            .setSound(null)
        Ring.start(this)
        try {
            nm.notify(callId.hashCode(), b.build())
        } catch (ignored: Exception) {
        }
    }
}

/** زر الرد في الإشعار: بيسجل النص ويبدأ المحادثة، والصفحه بتبعت الرد على طول. */
class ReplyReceiver : android.content.BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        try {
            val text = androidx.core.app.RemoteInput.getResultsFromIntent(intent)
                ?.getCharSequence("reply_text")?.toString()?.trim() ?: ""
            val peer = intent.getStringExtra("peer_uid") ?: ""
            val name = intent.getStringExtra("peer_name") ?: ""
            val chatId = intent.getStringExtra("chat_id") ?: ""
            if (text.isEmpty()) return
            Store.savePendingReply(context, peer, name, text)
            try {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                nm.cancel(intent.getIntExtra("notif_id", chatId.hashCode()))
            } catch (ignored: Exception) {
            }
            val next = Intent(context, OpenActivity::class.java).apply {
                action = "com.mohmed.chat.REPLY"
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra("peer_uid", peer)
                putExtra("peer_name", name)
                putExtra("reply_text", text)
            }
            context.startActivity(next)
        } catch (ignored: Exception) {
        }
    }
}
