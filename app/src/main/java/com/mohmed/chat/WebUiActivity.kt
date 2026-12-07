package com.mohmed.chat

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import com.google.firebase.messaging.FirebaseMessaging
import org.json.JSONObject
import java.io.File

/**
 * شاشة الويب: بتفتح صفحة الدردشة من السيرفر، ولو النت واقع بتفتح النسخة المحفوظة،
 * ولو مفيش نسخة محفوظة بتفتح الشاشة الأصلية.
 * وبتربط الصفحة بالإشعارات والأيقونات الأصلية عن طريق NativeChat.
 */
class WebUiActivity : Activity() {

    private var web: WebView? = null
    private var fellBack = false
    private var pendingChat = ""

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        pendingChat = intentToChat(intent)
        IconSwitch.apply(this, Store.cachedIcon(this))

        val online = Store.cachedWebUrl(this)
        val cached = File(filesDir, "web/index.html")

        if (online.isBlank() && !cached.exists()) { fallBack(); return }

        val w = WebView(this)
        web = w
        w.settings.javaScriptEnabled = true
        w.settings.domStorageEnabled = true
        w.settings.databaseEnabled = true
        w.settings.loadWithOverviewMode = true
        w.settings.useWideViewPort = true
        w.settings.allowFileAccess = true
        w.settings.mediaPlaybackRequiresUserGesture = false
        w.layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        )
        w.addJavascriptInterface(Bridge(), "NativeChat")
        w.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                if (url != null && url.startsWith("http")) {
                    view?.evaluateJavascript("document.documentElement.outerHTML") { html ->
                        if (!html.isNullOrBlank() && html.length > 2000) {
                            try {
                                File(filesDir, "web").mkdirs()
                                File(filesDir, "web/index.html").writeText(html)
                            } catch (ignored: Exception) {}
                        }
                    }
                }
            }

            override fun onReceivedError(
                view: WebView?,
                request: android.webkit.WebResourceRequest?,
                error: android.webkit.WebResourceError?
            ) {
                if (cached.exists() && !fellBack) {
                    fellBack = true
                    view?.loadUrl("file://" + cached.absolutePath)
                } else {
                    fallBack()
                }
            }
        }
        setContentView(w)

        if (online.isNotBlank()) {
            w.loadUrl(online)
        } else {
            w.loadUrl("file://" + cached.absolutePath)
        }
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingChat = intentToChat(intent)
        val p = pendingChat
        if (p.isNotEmpty()) {
            web?.evaluateJavascript(
                "(function(){try{if(window.onNativeChat)window.onNativeChat('" + p.replace("'", "") + "')}catch(e){}})()",
                null
            )
        }
    }

    private fun intentToChat(i: Intent?): String {
        if (i == null) return ""
        val chatId = i.getStringExtra("chat_id") ?: return ""
        if (chatId.isBlank()) return ""
        val o = JSONObject()
            .put("chatId", chatId)
            .put("peerUid", i.getStringExtra("peer_uid") ?: "")
            .put("peerName", i.getStringExtra("peer_name") ?: "")
        return o.toString()
    }

    private fun prefs() = getSharedPreferences("app", MODE_PRIVATE)

    /** الجسر بين الصفحة والحاجات الأصلية: التوكن، الإشعارات، المحادثة المطلوبة. */
    inner class Bridge {

        @JavascriptInterface
        fun platform(): String = "android"

        @JavascriptInterface
        fun bind(uid: String) {
            if (uid.isBlank()) return
            prefs().edit().putString("webUid", uid).apply()
            refreshToken()
        }

        @JavascriptInterface
        fun unbind() {
            prefs().edit().remove("webUid").remove("fcmToken").apply()
            Store.signOut()
        }

        /** التوكن الحالي (ممكن يكون فاضي أول مرة، وبعدها بيتبعت لـ onNativeToken). */
        @JavascriptInterface
        fun token(): String = prefs().getString("fcmToken", "") ?: ""

        /** المحادثة اللي اتفتحت من الإشعار، مرة واحدة بس. */
        @JavascriptInterface
        fun consumePendingChat(): String {
            val p = pendingChat
            pendingChat = ""
            return p
        }

        @JavascriptInterface
        fun sendPush(
            targetToken: String,
            chatId: String,
            fromUid: String,
            fromName: String,
            avatar: String,
            text: String
        ) {
            if (targetToken.isBlank() || chatId.isBlank()) return
            Push.sendToToken(
                applicationContext, targetToken, chatId, fromUid, fromName, avatar, text
            )
        }
    }

    private fun refreshToken() {
        try {
            FirebaseMessaging.getInstance().token.addOnCompleteListener { t ->
                if (!t.isSuccessful) return@addOnCompleteListener
                val tok = t.result ?: return@addOnCompleteListener
                prefs().edit().putString("fcmToken", tok).apply()
                runOnUiThread {
                    web?.evaluateJavascript(
                        "(function(){try{if(window.onNativeToken)window.onNativeToken('" + tok + "')}catch(e){}})()",
                        null
                    )
                }
            }
        } catch (ignored: Exception) {
        }
    }

    private fun fallBack() {
        startActivity(Intent(this, AuthActivity::class.java))
        finish()
    }

    override fun onBackPressed() {
        val w = web
        if (w != null && w.canGoBack()) w.goBack() else super.onBackPressed()
    }
}
