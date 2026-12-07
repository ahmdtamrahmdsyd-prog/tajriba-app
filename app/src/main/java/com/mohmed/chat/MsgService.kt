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
        return initialBitmap(name)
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

    private fun initialBitmap(name: String): Bitmap {
        val size = 192
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = Color.parseColor("#2563EB")
        canvas.drawCircle(size / 2f, size / 2f, size / 2f, paint)
        paint.color = Color.WHITE
        paint.textSize = 96f
        paint.textAlign = Paint.Align.CENTER
        paint.typeface = Typeface.DEFAULT_BOLD
        val letter = name.trim().removePrefix("@").take(1).uppercase().ifEmpty { "؟" }
        val fm = paint.fontMetrics
        canvas.drawText(letter, size / 2f, size / 2f - (fm.ascent + fm.descent) / 2f, paint)
        return out
    }

    private fun show(chatId: String, fromUid: String, fromName: String, text: String, large: Bitmap) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel("messages", "الرسائل", NotificationManager.IMPORTANCE_HIGH)
            ch.enableVibration(true)
            nm.createNotificationChannel(ch)
        }

        val intent = Intent(this, ChatActivity::class.java).apply {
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
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setContentIntent(pi)

        try {
            nm.notify(chatId.hashCode(), builder.build())
        } catch (ignored: Exception) {
        }
    }
}
