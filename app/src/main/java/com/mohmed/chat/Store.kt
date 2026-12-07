package com.mohmed.chat

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import java.security.MessageDigest

data class UserRow(val uid: String, val username: String, val name: String, val avatar: String)

data class ChatRow(
    val id: String,
    val peerUid: String,
    val peerName: String,
    val lastText: String,
    val lastTs: Long,
    val lastFrom: String
)

/** كل التعامل مع Firebase: الحساب، الأسماء، المحادثات، الإعدادات. */
object Store {

    const val DOMAIN = "chat.mohmed.app"

    val auth: FirebaseAuth get() = FirebaseAuth.getInstance()
    val db: FirebaseFirestore get() = FirebaseFirestore.getInstance()

    fun normalize(raw: String): String = raw.trim().removePrefix("@").trim().lowercase()

    fun pretty(raw: String): String = "@" + normalize(raw)

    fun sha1(s: String): String {
        val md = MessageDigest.getInstance("SHA-1")
        val bytes = md.digest(s.toByteArray(Charsets.UTF_8))
        val sb = StringBuilder()
        for (b in bytes) sb.append(String.format("%02x", b))
        return sb.toString()
    }

    fun emailFor(raw: String): String = sha1(normalize(raw)) + "@" + DOMAIN

    fun uid(): String? = auth.currentUser?.uid

    fun signOut() {
        try { auth.signOut() } catch (ignored: Exception) {}
    }

    private fun arabicError(e: Throwable): String {
        if (e is FirebaseAuthException) {
            return when (e.errorCode) {
                "ERROR_EMAIL_ALREADY_IN_USE" -> "الاسم ده محجوز، جرّب اسم تاني"
                "ERROR_INVALID_CREDENTIALS", "ERROR_INVALID_CREDENTIAL", "ERROR_WRONG_PASSWORD" -> "الاسم أو كلمة المرور غلط"
                "ERROR_USER_NOT_FOUND" -> "مفيش حساب بالاسم ده"
                "ERROR_WEAK_PASSWORD" -> "كلمة المرور ضعيفة، ٦ حروف على الأقل"
                "ERROR_NETWORK_REQUEST_FAILED" -> "النت واقع، جرّب تاني"
                "ERROR_TOO_MANY_REQUESTS" -> "محاولات كتير، استنى شوية وجرّب تاني"
                "ERROR_INVALID_EMAIL", "ERROR_MALFORMED_CREDENTIAL" -> "الاسم مش مقبول، استخدم حروف إنجليزي أو أرقام"
                else -> "حصلت مشكلة: " + (e.message ?: e.errorCode)
            }
        }
        return e.message ?: "حصلت مشكلة غير متوقعة"
    }


    /** رسالة مفهومة لأخطاء السيرفر بدل ما نلوم النت على طول. */
    fun serverError(e: Throwable?): String {
        if (e is FirebaseFirestoreException) {
            return when (e.code) {
                FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                    "السيرفر رفض العملية (صلاحيات). لو بتتكرر كلّم الأدمن"
                FirebaseFirestoreException.Code.UNAVAILABLE ->
                    "النت واقع أو السيرفر مش متاح، جرّب تاني"
                FirebaseFirestoreException.Code.UNAUTHENTICATED ->
                    "لازم تسجل دخول تاني"
                FirebaseFirestoreException.Code.NOT_FOUND ->
                    "الحاجة المطلوبة مش موجودة"
                else -> "مشكلة في السيرفر: " + e.code.name
            }
        }
        val m = e?.message ?: ""
        if (m.contains("PERMISSION_DENIED")) return "السيرفر رفض العملية (صلاحيات). لو بتتكرر كلّم الأدمن"
        if (m.contains("UNAVAILABLE") || m.contains("network", true) || m.contains("timeout", true))
            return "النت واقع أو السيرفر مش متاح، جرّب تاني"
        return "حصلت مشكلة: " + (if (m.isBlank()) "غير معروفة" else m)
    }

    fun register(rawUser: String, password: String, onDone: (String?) -> Unit) {
        val key = normalize(rawUser)
        if (key.length < 3) { onDone("الاسم قصير، ٣ حروف على الأقل"); return }
        if (!key.matches(Regex("[a-z0-9._]{3,20}"))) {
            onDone("الاسم يبقى حروف إنجليزي صغيرة أو أرقام أو . أو _ (من ٣ لـ ٢٠)")
            return
        }
        if (password.length < 6) { onDone("كلمة المرور ٦ حروف على الأقل"); return }

        db.collection("usernames").document(key).get()
            .addOnSuccessListener { snap ->
                if (snap.exists()) {
                    onDone("الاسم ده محجوز، جرّب اسم تاني")
                    return@addOnSuccessListener
                }
                auth.createUserWithEmailAndPassword(emailFor(key), password)
                    .addOnCompleteListener { task ->
                        if (!task.isSuccessful) {
                            onDone(arabicError(task.exception ?: Exception("خطأ")))
                            return@addOnCompleteListener
                        }
                        val u = auth.currentUser
                        if (u == null) { onDone("مشكلة في إنشاء الحساب"); return@addOnCompleteListener }
                        val profile = hashMapOf<String, Any>(
                            "username" to key,
                            "name" to pretty(key),
                            "avatar" to "",
                            "createdAt" to System.currentTimeMillis()
                        )
                        db.collection("users").document(u.uid).set(profile)
                            .addOnSuccessListener {
                                db.collection("usernames").document(key)
                                    .set(hashMapOf("uid" to u.uid, "createdAt" to System.currentTimeMillis()))
                                    .addOnSuccessListener { onDone(null) }
                                    .addOnFailureListener { e -> onDone(serverError(e)) }
                            }
                            .addOnFailureListener { e -> onDone(serverError(e)) }
                    }
            }
            .addOnFailureListener { e -> onDone(serverError(e)) }
    }

    fun login(rawUser: String, password: String, onDone: (String?) -> Unit) {
        val key = normalize(rawUser)
        if (key.isEmpty() || password.isEmpty()) { onDone("اكتب الاسم وكلمة المرور"); return }
        auth.signInWithEmailAndPassword(emailFor(key), password)
            .addOnCompleteListener { task ->
                if (task.isSuccessful) onDone(null)
                else onDone(arabicError(task.exception ?: Exception("خطأ")))
            }
    }

    fun myProfile(onResult: (UserRow?) -> Unit) {
        val u = auth.currentUser ?: run { onResult(null); return }
        db.collection("users").document(u.uid).get()
            .addOnSuccessListener { d -> onResult(readUser(d)) }
            .addOnFailureListener { onResult(null) }
    }

    private fun readUser(d: DocumentSnapshot?): UserRow? {
        if (d == null || !d.exists()) return null
        return UserRow(
            d.id,
            d.getString("username") ?: "",
            d.getString("name") ?: "",
            d.getString("avatar") ?: ""
        )
    }

    fun searchUser(raw: String, onResult: (UserRow?, String?) -> Unit) {
        val key = normalize(raw)
        if (key.isEmpty()) { onResult(null, "اكتب اسم المستخدم"); return }
        db.collection("usernames").document(key).get()
            .addOnSuccessListener { snap ->
                val owner = snap.getString("uid")
                if (owner == null) { onResult(null, "مفيش حد بالاسم ده"); return@addOnSuccessListener }
                db.collection("users").document(owner).get()
                    .addOnSuccessListener { d -> onResult(readUser(d), null) }
                    .addOnFailureListener { e -> onResult(null, serverError(e)) }
            }
            .addOnFailureListener { e -> onResult(null, serverError(e)) }
    }

    fun chatIdFor(a: String, b: String): String = if (a < b) a + "_" + b else b + "_" + a

    fun ensureChat(me: UserRow, other: UserRow, onReady: (String) -> Unit) {
        val id = chatIdFor(me.uid, other.uid)
        val ref = db.collection("chats").document(id)
        ref.get().addOnSuccessListener { snap ->
            if (snap.exists()) {
                onReady(id)
            } else {
                val doc = hashMapOf<String, Any>(
                    "members" to listOf(me.uid, other.uid),
                    "memberNames" to mapOf(me.uid to me.name, other.uid to other.name),
                    "lastText" to "",
                    "lastTs" to System.currentTimeMillis(),
                    "lastFrom" to ""
                )
                ref.set(doc)
                    .addOnSuccessListener { onReady(id) }
                    .addOnFailureListener { onReady(id) }
            }
        }.addOnFailureListener { onReady(id) }
    }

    fun send(chatId: String, fromUid: String, text: String, onDone: (String?) -> Unit) {
        val now = System.currentTimeMillis()
        val msg = hashMapOf<String, Any>(
            "from" to fromUid,
            "text" to text,
            "ts" to now
        )
        val chatRef = db.collection("chats").document(chatId)
        chatRef.collection("messages").add(msg)
            .addOnSuccessListener {
                chatRef.update(
                    mapOf(
                        "lastText" to text,
                        "lastTs" to now,
                        "lastFrom" to fromUid
                    )
                )
                onDone(null)
            }
            .addOnFailureListener { e -> onDone(serverError(e)) }
    }

    fun listenMessages(chatId: String, onData: (List<Map<String, Any?>>) -> Unit) {
        db.collection("chats").document(chatId).collection("messages")
            .orderBy("ts", Query.Direction.ASCENDING)
            .limitToLast(200)
            .addSnapshotListener { snap, _ ->
                if (snap == null) return@addSnapshotListener
                val list = ArrayList<Map<String, Any?>>()
                for (d in snap.documents) {
                    val m = hashMapOf<String, Any?>(
                        "id" to d.id,
                        "from" to d.getString("from"),
                        "text" to d.getString("text"),
                        "ts" to (d.getLong("ts") ?: 0L)
                    )
                    list.add(m)
                }
                onData(list)
            }
    }

    fun listenChats(uid: String, onData: (List<ChatRow>) -> Unit) {
        db.collection("chats")
            .whereArrayContains("members", uid)
            .addSnapshotListener { snap, _ ->
                if (snap == null) return@addSnapshotListener
                val rows = ArrayList<ChatRow>()
                for (d in snap.documents) {
                    val members = d.get("members") as? List<*> ?: continue
                    val peer = members.firstOrNull { it != null && it.toString() != uid }?.toString() ?: continue
                    @Suppress("UNCHECKED_CAST")
                    val names = d.get("memberNames") as? Map<String, Any?> ?: emptyMap()
                    rows.add(
                        ChatRow(
                            d.id,
                            peer,
                            names[peer]?.toString() ?: "مستخدم",
                            d.getString("lastText") ?: "",
                            d.getLong("lastTs") ?: 0L,
                            d.getString("lastFrom") ?: ""
                        )
                    )
                }
                rows.sortByDescending { it.lastTs }
                onData(rows)
            }
    }

    fun saveToken(uid: String, token: String) {
        db.collection("tokens").document(uid)
            .set(hashMapOf("token" to token, "updatedAt" to System.currentTimeMillis()))
    }

    fun peerToken(peerUid: String, onToken: (String?) -> Unit) {
        db.collection("tokens").document(peerUid).get()
            .addOnSuccessListener { d -> onToken(d.getString("token")) }
            .addOnFailureListener { onToken(null) }
    }

    /** إعدادات السيرفر: الشاشات والأزرار والألوان. */
    fun listenConfig(onData: (Map<String, Any?>) -> Unit) {
        db.collection("config").document("app")
            .addSnapshotListener { snap, _ ->
                if (snap != null && snap.exists()) onData(snap.data ?: emptyMap())
                else onData(emptyMap())
            }
    }

    fun configOnce(onData: (Map<String, Any?>) -> Unit) {
        db.collection("config").document("app").get()
            .addOnSuccessListener { d -> onData(if (d.exists()) d.data ?: emptyMap() else emptyMap()) }
            .addOnFailureListener { onData(emptyMap()) }
    }

    /** آخر أيقونة مختارة من السيرفر، محفوظة على الجهاز. */
    /** يحفظ الأيقونة المطلوبة من السيرفر من غير ما يغيّرها في نفس اللحظة. */
    fun saveIcon(ctx: android.content.Context, key: Any?) {
        val k = key?.toString()?.trim() ?: "1"
        ctx.getSharedPreferences("app", android.content.Context.MODE_PRIVATE)
            .edit().putString("iconKey", k).apply()
    }

    fun cacheIcon(ctx: android.content.Context, key: Any?) {
        // بنحفظ بس. التطبيق الفعلي للأيقونة بيحصل في App.kt وقت الخلفية،
        // عشان ما يقفلش التطبيق قدام المستخدم.
        saveIcon(ctx, key)
    }

    /** الاختيار المحفوظ على الجهاز بالحرف، أو null لو لسه مفيش (تثبيت جديد). */
    fun cachedIconRaw(ctx: android.content.Context): String? =
        ctx.getSharedPreferences("app", android.content.Context.MODE_PRIVATE)
            .getString("iconKey", null)

    fun cachedIcon(ctx: android.content.Context): String {
        val saved = cachedIconRaw(ctx)
        if (saved != null && saved.isNotBlank()) return saved
        // مفيش اختيار محفوظ (تثبيت جديد): الافتراضي هو اللي جوه النسخة نفسها،
        // فمفيش أي تبديل ولا قفلة أول ما يفتح.
        val cur = IconSwitch.current(ctx)
        return if (cur in 1..9) cur.toString() else "1"
    }

    /** لينك صفحة الويب اللي التطبيق بيعرضها (من إعدادات السيرفر). */
    fun saveWebUrl(ctx: android.content.Context, url: Any?) {
        val u = url?.toString()?.trim() ?: ""
        ctx.getSharedPreferences("app", android.content.Context.MODE_PRIVATE)
            .edit().putString("webUrl", u).apply()
    }

    fun cachedWebUrl(ctx: android.content.Context): String =
        ctx.getSharedPreferences("app", android.content.Context.MODE_PRIVATE)
            .getString("webUrl", "") ?: ""

    /** وضع الواجهة: "native" أو "web". */
    fun saveUi(ctx: android.content.Context, mode: Any?) {
        val m = mode?.toString()?.trim()?.lowercase() ?: ""
        ctx.getSharedPreferences("app", android.content.Context.MODE_PRIVATE)
            .edit().putString("ui", m).apply()
    }

    fun cachedUi(ctx: android.content.Context): String =
        ctx.getSharedPreferences("app", android.content.Context.MODE_PRIVATE)
            .getString("ui", "") ?: ""

    /** رد سريع من الإشعار: بنحفظه لحد ما الصفحه تفتح وتبعتة. */
    fun savePendingReply(ctx: android.content.Context, peer: String, name: String, text: String) {
        ctx.getSharedPreferences("app", android.content.Context.MODE_PRIVATE)
            .edit().putString("pending_reply", peer + "\u0001" + name + "\u0001" + text).apply()
    }

    fun takePendingReply(ctx: android.content.Context): String {
        val sp = ctx.getSharedPreferences("app", android.content.Context.MODE_PRIVATE)
        val v = sp.getString("pending_reply", "") ?: ""
        if (v.isNotEmpty()) sp.edit().remove("pending_reply").apply()
        return v
    }
}
