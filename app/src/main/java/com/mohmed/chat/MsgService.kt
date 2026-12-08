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
        // مكالمه فائته: إشعار زي واتساب فيه "معاودة الاتصال" و"مراسلة".
        if (d["type"] == "missed") {
            val mName = d["fromName"] ?: "مكالمة فائتة"
            val mAvatar = d["avatar"] ?: ""
            val mUid = d["fromUid"] ?: ""
            val mCall = d["callId"] ?: ""
            pool.execute {
                val large = loadAvatar(mAvatar, mName)
                showMissed(mCall, mUid, mName, large)
            }
            return
        }
        if (d["type"] != "msg") return
        val chatId = d["chatId"] ?: return
        // محادثة مكتومة: مفيش إشعار خالص.
        if (Mute.isMuted(this, chatId)) return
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

    /** صورة المرسل مدوّرة + أيقونة التطبيق صغيره على طرفها زي واتساب. */
    private fun withBadge(src: Bitmap): Bitmap = try {
        val size = src.width
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(out)
        c.drawBitmap(src, 0f, 0f, null)
        val bd = packageManager.getApplicationIcon(packageName)
        val bs = (size * 0.38f).toInt()
        val left = size - bs
        val ring = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        ring.color = android.graphics.Color.parseColor("#030712")
        c.drawCircle(left + bs / 2f, left + bs / 2f, bs / 2f + size * 0.03f, ring)
        bd.setBounds(left, left, size, size)
        bd.draw(c)
        out
    } catch (e: Exception) {
        src
    }

    private fun show(chatId: String, fromUid: String, fromName: String, text: String, large: Bitmap) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel("messages2", "الرسائل", NotificationManager.IMPORTANCE_HIGH)
            ch.enableVibration(true)
            ch.lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            nm.createNotificationChannel(ch)
            // القناة القديمة "messages" ممكن تكون أهميتها اتخفضت على الجهاز، فبنشيلها.
            try { nm.deleteNotificationChannel("messages") } catch (ignored: Exception) {}
        }

        val intent = Intent(this, OpenActivity::class.java).apply {
            action = "com.mohmed.chat.OPEN_CHAT"
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra("chat_id", chatId)
            putExtra("peer_uid", fromUid)
            putExtra("peer_name", fromName)
        }
        val piFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val pi = PendingIntent.getActivity(this, chatId.hashCode(), intent, piFlags)

        val builder = NotificationCompat.Builder(this, "messages2")
            .setSmallIcon(R.drawable.ic_notif)
            .setLargeIcon(withBadge(large))
            .setContentTitle(fromName)
            .setContentText(text)
            .setWhen(System.currentTimeMillis())
            .setShowWhen(true)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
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
            // تمييز كمقروءة: بيعلم الرسايل مقروءة (الشرطتين عند الطرف التاني) ويشيل الإشعار.
            val readIntent = Intent(this, ReplyReceiver::class.java).apply {
                putExtra("do", "read")
                putExtra("chat_id", chatId)
                putExtra("peer_uid", fromUid)
                putExtra("notif_id", chatId.hashCode())
            }
            val readPi = PendingIntent.getBroadcast(
                this, chatId.hashCode() + 11, readIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(
                NotificationCompat.Action.Builder(R.drawable.ic_notif, "تمييز كمقروءة", readPi).build()
            )
            // كتم: بيوقف إشعارات المحادثة دي.
            val muteIntent = Intent(this, ReplyReceiver::class.java).apply {
                putExtra("do", "mute")
                putExtra("chat_id", chatId)
                putExtra("notif_id", chatId.hashCode())
            }
            val mutePi = PendingIntent.getBroadcast(
                this, chatId.hashCode() + 13, muteIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(
                NotificationCompat.Action.Builder(R.drawable.ic_notif, "كتم", mutePi).build()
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
        val ring = android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_RINGTONE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel("calls", "المكالمات", NotificationManager.IMPORTANCE_HIGH)
            ch.setSound(
                ring,
                android.media.AudioAttributes.Builder()
                    .setUsage(android.media.AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            ch.enableVibration(true)
            ch.lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            nm.createNotificationChannel(ch)
        }
        val intent = Intent(this, OpenActivity::class.java).apply {
            action = "com.mohmed.chat.OPEN_CALL"
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra("call_id", callId)
        }
        // الضغط على إشعار المكالمه بيفتح شات اللي رن على طول، زي واتساب.
        val chatIntent = Intent(this, OpenActivity::class.java).apply {
            action = "com.mohmed.chat.OPEN_CHAT"
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra("call_id", callId)
            putExtra("peer_uid", fromName)
            putExtra("peer_name", fromName)
        }
        val piFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val pi = PendingIntent.getActivity(this, callId.hashCode(), chatIntent, piFlags)
        val full = PendingIntent.getActivity(this, callId.hashCode() + 3, intent, piFlags)
        val b = NotificationCompat.Builder(this, "calls")
            .setSmallIcon(R.drawable.ic_notif)
            .setLargeIcon(withBadge(large))
            .setContentTitle(fromName)
            .setContentText("مكالمة صوتية واردة")
            .setWhen(System.currentTimeMillis())
            .setShowWhen(true)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setOngoing(true)
            .setAutoCancel(true)
            .setFullScreenIntent(full, true)
            .setContentIntent(pi)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
        try {
            val rejectIntent = Intent(this, ReplyReceiver::class.java).apply {
                putExtra("do", "reject")
                putExtra("call_id", callId)
                putExtra("notif_id", callId.hashCode())
            }
            val rejectPi = PendingIntent.getBroadcast(
                this, callId.hashCode() + 21, rejectIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            b.addAction(NotificationCompat.Action.Builder(R.drawable.ic_notif, "رفض", rejectPi).build())
            val ansIntent = Intent(this, OpenActivity::class.java).apply {
                action = "com.mohmed.chat.OPEN_CALL"
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra("call_id", callId)
                putExtra("answer", "1")
            }
            val ansPi = PendingIntent.getActivity(
                this, callId.hashCode() + 23, ansIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            b.addAction(NotificationCompat.Action.Builder(R.drawable.ic_notif, "الإجابة", ansPi).build())
        } catch (ignored: Exception) {
        }
        try {
            nm.notify(callId.hashCode(), b.build())
        } catch (ignored: Exception) {
        }
    }

    /** إشعار مكالمه فائته: صورة + اسم + "مكالمة صوتية فائتة" + معاودة الاتصال / مراسلة. */
    private fun showMissed(callId: String, fromUid: String, fromName: String, large: Bitmap) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel("missed", "مكالمات فائتة", NotificationManager.IMPORTANCE_HIGH)
            ch.enableVibration(true)
            nm.createNotificationChannel(ch)
        }
        val peerForChat = if (fromUid.isBlank()) fromName else fromUid
        val openChat = Intent(this, OpenActivity::class.java).apply {
            action = "com.mohmed.chat.OPEN_CHAT"
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra("peer_uid", peerForChat)
            putExtra("peer_name", fromName)
        }
        val piFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val chatPi = PendingIntent.getActivity(this, callId.hashCode() + 31, openChat, piFlags)
        val b = NotificationCompat.Builder(this, "missed")
            .setSmallIcon(R.drawable.ic_notif)
            .setLargeIcon(withBadge(large))
            .setContentTitle(fromName)
            .setContentText("مكالمة صوتية فائتة")
            .setWhen(System.currentTimeMillis())
            .setShowWhen(true)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MISSED_CALL)
            .setContentIntent(chatPi)
        try {
            val redial = Intent(this, OpenActivity::class.java).apply {
                action = "com.mohmed.chat.OPEN_CHAT"
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra("peer_uid", fromUid)
                putExtra("peer_name", fromName)
                putExtra("redial", "1")
            }
            val redialPi = PendingIntent.getActivity(this, callId.hashCode() + 33, redial, piFlags)
            b.addAction(NotificationCompat.Action.Builder(R.drawable.ic_notif, "معاودة الاتصال", redialPi).build())
            b.addAction(NotificationCompat.Action.Builder(R.drawable.ic_notif, "مراسلة", chatPi).build())
        } catch (ignored: Exception) {
        }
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
            val what = intent.getStringExtra("do") ?: ""
            if (what == "read") {
                val peer = intent.getStringExtra("peer_uid") ?: ""
                val cid = intent.getStringExtra("chat_id") ?: ""
                cancelNotif(context, intent.getIntExtra("notif_id", cid.hashCode()))
                markChatRead(cid, peer)
                return
            }
            if (what == "reject") {
                val cid = intent.getStringExtra("call_id") ?: ""
                cancelNotif(context, intent.getIntExtra("notif_id", cid.hashCode()))
                val open = Intent(context, OpenActivity::class.java).apply {
                    action = "com.mohmed.chat.OPEN_CALL"
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                    putExtra("call_id", cid)
                    putExtra("reject", "1")
                }
                context.startActivity(open)
                return
            }
            if (what == "mute") {
                val cid = intent.getStringExtra("chat_id") ?: ""
                Mute.set(context, cid, true)
                cancelNotif(context, intent.getIntExtra("notif_id", cid.hashCode()))
                return
            }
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

/** المحادثات المكتومة — محفوظة على الجهاز. */
object Mute {
    private const val P = "muted_chats"
    private fun prefs(c: Context) = c.getSharedPreferences(P, Context.MODE_PRIVATE)
    fun isMuted(c: Context, chatId: String): Boolean =
        prefs(c).getStringSet("ids", emptySet())?.contains(chatId) ?: false
    fun set(c: Context, chatId: String, on: Boolean) {
        val cur = (prefs(c).getStringSet("ids", emptySet()) ?: emptySet()).toMutableSet()
        if (on) cur.add(chatId) else cur.remove(chatId)
        prefs(c).edit().putStringSet("ids", cur).apply()
    }
}

private fun cancelNotif(context: Context, id: Int) {
    try {
        (context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(id)
    } catch (ignored: Exception) {
    }
}

/** بيعلم رسايل الطرف التاني مقروءة (seen = true) عشان الشرطتين تظهر عنده. */
private fun markChatRead(chatId: String, fromUid: String) {
    if (chatId.isEmpty() || fromUid.isEmpty()) return
    Thread {
        try {
            val base = "https://mohmed-e9bc6-default-rtdb.firebaseio.com/chat_messages/" +
                android.net.Uri.encode(chatId) + "/msgs"
            val con = java.net.URL("$base.json").openConnection() as java.net.HttpURLConnection
            con.requestMethod = "GET"
            con.connectTimeout = 8000
            con.readTimeout = 8000
            val body = con.inputStream.bufferedReader().use { it.readText() }
            if (body.isBlank() || body == "null") return@Thread
            val obj = org.json.JSONObject(body)
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val m = obj.optJSONObject(k) ?: continue
                if (m.optString("sender") != fromUid) continue
                if (m.optBoolean("seen", false)) continue
                val u = java.net.URL("$base/$k/seen.json")
                val c2 = u.openConnection() as java.net.HttpURLConnection
                c2.requestMethod = "PUT"
                c2.doOutput = true
                c2.connectTimeout = 8000
                c2.readTimeout = 8000
                c2.setRequestProperty("Content-Type", "application/json")
                c2.outputStream.use { it.write("true".toByteArray()) }
                c2.responseCode
                c2.disconnect()
            }
        } catch (ignored: Exception) {
        }
    }.start()
}
