package com.mohmed.chat

import android.content.Context
import android.util.Base64
import android.util.Log
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.PKCS8EncodedKeySpec
import java.util.concurrent.Executors

/**
 * إرسال إشعار لصاحب المحادثة التانية.
 * المفتاح اللي بيتبعت بيه محدود على "إرسال إشعارات" بس، وبيتحقن وقت البناء
 * من أسرار المستودع، مش موجود في الكود.
 */
object Push {

    private const val TAG = "Push"
    private val pool = Executors.newSingleThreadExecutor()
    private var token: String? = null
    private var tokenAt: Long = 0L

    private fun b64(bytes: ByteArray): String =
        Base64.encodeToString(bytes, Base64.NO_WRAP or Base64.URL_SAFE or Base64.NO_PADDING)

    private val KEY = byteArrayOf(
        0x5A, 0x31, 0x77, 0x0C, 0x63, 0x2B, 0x19, 0x44,
        0x28, 0x6E, 0x51, 0x3F, 0x0A, 0x72, 0x35, 0x1E
    )

    /** المفتاح مخزّن مشفّر (مش نص واضح) عشان مايتقريش بسهولة من الـ APK. */
    private fun serviceAccount(ctx: Context): JSONObject? = try {
        val raw = ctx.assets.open("pa.bin").readBytes()
        val out = ByteArray(raw.size)
        for (i in raw.indices) {
            out[i] = (raw[i].toInt() xor KEY[i % KEY.size].toInt()).toByte()
        }
        val text = String(out, Charsets.UTF_8)
        if (text.trim().isEmpty()) null else JSONObject(text)
    } catch (e: Exception) {
        null
    }

    private fun accessToken(sa: JSONObject): String? {
        val now = System.currentTimeMillis() / 1000L
        token?.let { if (System.currentTimeMillis() - tokenAt < 50 * 60 * 1000L) return it }
        val header = b64("{\"alg\":\"RS256\",\"typ\":\"JWT\"}".toByteArray(Charsets.UTF_8))
        val claims = JSONObject()
            .put("iss", sa.optString("client_email"))
            .put("scope", "https://www.googleapis.com/auth/firebase.messaging")
            .put("aud", "https://oauth2.googleapis.com/token")
            .put("iat", now)
            .put("exp", now + 3600)
        val payload = b64(claims.toString().toByteArray(Charsets.UTF_8))
        val toSign = "$header.$payload"
        val pem = sa.optString("private_key")
            .replace("-----BEGIN PRIVATE KEY-----", "")
            .replace("-----END PRIVATE KEY-----", "")
            .replace("\\s".toRegex(), "")
        val key = KeyFactory.getInstance("RSA")
            .generatePrivate(PKCS8EncodedKeySpec(Base64.decode(pem, Base64.DEFAULT)))
        val sig = Signature.getInstance("SHA256withRSA")
        sig.initSign(key)
        sig.update(toSign.toByteArray(Charsets.UTF_8))
        val jwt = "$toSign.${b64(sig.sign())}"

        val conn = URL("https://oauth2.googleapis.com/token").openConnection() as HttpURLConnection
        conn.requestMethod = "POST"
        conn.doOutput = true
        conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
        conn.connectTimeout = 20000
        conn.readTimeout = 20000
        OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use {
            it.write("grant_type=urn:ietf:params:oauth:grant-type:jwt-bearer&assertion=" + jwt)
        }
        val code = conn.responseCode
        val body = if (code in 200..299) conn.inputStream else conn.errorStream
        val text = body?.bufferedReader()?.use { r -> r.readText() } ?: ""
        conn.disconnect()
        if (code !in 200..299) {
            Log.w(TAG, "token failed " + code + " " + text.take(200))
            return null
        }
        val t = JSONObject(text).optString("access_token")
        token = t
        tokenAt = System.currentTimeMillis()
        return t
    }

    /** إرسال مباشر لتوكن جهاز معيّن (الصفحة بتبعت التوكن من السيرفر). */
    fun sendToToken(
        ctx: Context,
        targetToken: String,
        chatId: String,
        fromUid: String,
        fromName: String,
        avatar: String,
        text: String
    ) {
        val sa = serviceAccount(ctx) ?: return
        pool.execute {
            try {
                val at = accessToken(sa) ?: return@execute
                val data = JSONObject()
                    .put("type", "msg")
                    .put("chatId", chatId)
                    .put("fromUid", fromUid)
                    .put("fromName", fromName)
                    .put("avatar", avatar)
                    .put("text", text)
                    .put("ts", System.currentTimeMillis().toString())
                val notification = JSONObject()
                    .put("title", fromName)
                    .put("body", text)
                    .apply { if (avatar.isNotBlank()) put("image", avatar) }
                val android = JSONObject()
                    .put("priority", "high")
                    .put("notification", JSONObject().put("channel_id", "messages2"))
                val message = JSONObject()
                    .put("token", targetToken)
                    .put("data", data)
                    .put("notification", notification)
                    .put("android", android)
                val payload = JSONObject().put("message", message)
                val url = "https://fcm.googleapis.com/v1/projects/" +
                    sa.optString("project_id") + "/messages:send"
                val conn = URL(url).openConnection() as HttpURLConnection
                conn.requestMethod = "POST"
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                conn.setRequestProperty("Authorization", "Bearer " + at)
                conn.connectTimeout = 20000
                conn.readTimeout = 20000
                OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(payload.toString()) }
                val code = conn.responseCode
                val body = if (code in 200..299) conn.inputStream else conn.errorStream
                body?.bufferedReader()?.use { r -> r.readText() }
                conn.disconnect()
            } catch (e: Exception) {
                Log.w(TAG, "push failed", e)
            }
        }
    }

    fun notifyPeer(
        ctx: Context,
        peerUid: String,
        chatId: String,
        fromUid: String,
        fromName: String,
        avatar: String,
        text: String
    ) {
        val sa = serviceAccount(ctx) ?: return
        pool.execute {
            try {
                Store.peerToken(peerUid) { peerToken ->
                    if (peerToken.isNullOrBlank()) return@peerToken
                    pool.execute {
                        try {
                            val at = accessToken(sa) ?: return@execute
                            val data = JSONObject()
                                .put("type", "msg")
                                .put("chatId", chatId)
                                .put("fromUid", fromUid)
                                .put("fromName", fromName)
                                .put("avatar", avatar)
                                .put("text", text)
                                .put("ts", System.currentTimeMillis().toString())
                            val message = JSONObject()
                                .put("token", peerToken)
                                .put("data", data)
                                .put("android", JSONObject().put("priority", "high"))
                            val payload = JSONObject().put("message", message)
                            val url = "https://fcm.googleapis.com/v1/projects/" +
                                sa.optString("project_id") + "/messages:send"
                            val conn = URL(url).openConnection() as HttpURLConnection
                            conn.requestMethod = "POST"
                            conn.doOutput = true
                            conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                            conn.setRequestProperty("Authorization", "Bearer " + at)
                            conn.connectTimeout = 20000
                            conn.readTimeout = 20000
                            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use {
                                it.write(payload.toString())
                            }
                            val code = conn.responseCode
                            val body = if (code in 200..299) conn.inputStream else conn.errorStream
                            val resp = body?.bufferedReader()?.use { r -> r.readText() } ?: ""
                            conn.disconnect()
                            Log.i(TAG, "push " + code + " " + resp.take(160))
                        } catch (e: Exception) {
                            Log.w(TAG, "push failed", e)
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "push lookup failed", e)
            }
        }
    }

    /** إشعار مكالمة داخلة للطرف التاني (ملء الشاشة + رنة). */
    /** إشعار "مكالمة صوتية فائتة" للطرف اللي محدش رد عليه. */
    fun sendMissedToken(ctx: Context, targetToken: String, callId: String, fromName: String, fromUid: String) {
        val sa = serviceAccount(ctx) ?: return
        pool.execute {
            try {
                val at = accessToken(sa) ?: return@execute
                val data = JSONObject()
                    .put("type", "missed")
                    .put("callId", callId)
                    .put("fromName", fromName)
                    .put("fromUid", fromUid)
                    .put("ts", System.currentTimeMillis().toString())
                val message = JSONObject()
                    .put("token", targetToken)
                    .put("data", data)
                    .put("android", JSONObject().put("priority", "high"))
                val payload = JSONObject().put("message", message)
                val url = "https://fcm.googleapis.com/v1/projects/" +
                    sa.optString("project_id") + "/messages:send"
                val conn = URL(url).openConnection() as HttpURLConnection
                conn.requestMethod = "POST"
                conn.doOutput = true
                conn.setRequestProperty("Authorization", "Bearer " + at)
                conn.setRequestProperty("Content-Type", "application/json; UTF-8")
                conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
                try { conn.inputStream.use { it.readBytes() } } catch (ignored: Exception) { conn.errorStream?.use { it.readBytes() } }
                conn.disconnect()
            } catch (ignored: Exception) {
            }
        }
    }

    fun sendCallToken(ctx: Context, targetToken: String, callId: String, fromName: String) {
        val sa = serviceAccount(ctx) ?: return
        pool.execute {
            try {
                val at = accessToken(sa) ?: return@execute
                val data = JSONObject()
                    .put("type", "call")
                    .put("callId", callId)
                    .put("fromName", fromName)
                    .put("ts", System.currentTimeMillis().toString())
                val message = JSONObject()
                    .put("token", targetToken)
                    .put("data", data)
                    .put("android", JSONObject().put("priority", "high"))
                val payload = JSONObject().put("message", message)
                val url = "https://fcm.googleapis.com/v1/projects/" +
                    sa.optString("project_id") + "/messages:send"
                val conn = URL(url).openConnection() as HttpURLConnection
                conn.requestMethod = "POST"
                conn.doOutput = true
                conn.setRequestProperty("Authorization", "Bearer " + at)
                conn.setRequestProperty("Content-Type", "application/json; UTF-8")
                conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
                try { conn.inputStream.use { it.readBytes() } } catch (ignored: Exception) { conn.errorStream?.use { it.readBytes() } }
                conn.disconnect()
            } catch (ignored: Exception) {
            }
        }
    }
}
