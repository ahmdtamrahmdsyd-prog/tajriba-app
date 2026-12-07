package com.mohmed.chat

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.google.firebase.messaging.FirebaseMessaging
import org.json.JSONObject
import java.io.File

/**
 * شاشة الويب: بتفتح صفحة التصميم من السيرفر، ولو النت واقع أو الصفحة رجعتش HTML
 * بتفتح النسخة اللي جوه التطبيق نفسها (assets/web/index.html).
 * وبتربط الصفحة بالإشعارات عن طريق NativeChat.
 */
class WebUiActivity : Activity() {

    private var web: WebView? = null
    private var pendingChat = ""
    private var usedAsset = false

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        pendingChat = intentToChat(intent)
        IconSwitch.apply(this, Store.cachedIcon(this))

        // نمسح أي نسخة قديمة اتخزنت من إصدار سابق عشان ما تتفتحش بالغلط.
        try { File(filesDir, "web").deleteRecursively() } catch (ignored: Exception) {}

        val online = Store.cachedWebUrl(this).trim()
        val hasAsset = assetExists()

        if (online.isEmpty() && !hasAsset) { fallBack(); return }

        val w = WebView(this)
        web = w
        w.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            loadWithOverviewMode = true
            useWideViewPort = true
            allowFileAccess = true
            allowContentAccess = true
            loadsImagesAutomatically = true
            defaultTextEncodingName = "UTF-8"
            cacheMode = WebSettings.LOAD_DEFAULT
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
        }
        w.layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        )
        w.addJavascriptInterface(Bridge(), "NativeChat")
        w.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                // لو الصفحة اتفتحت كنص مش HTML، نرجع للنسخة اللي جوه التطبيق فورًا.
                view?.evaluateJavascript("document.contentType") { ct ->
                    val type = ct ?: ""
                    if (!type.contains("text/html")) loadAsset(view)
                }
            }

            override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                error: WebResourceError?
            ) {
                if (request?.isForMainFrame == true) loadAsset(view)
            }

            @Deprecated("Deprecated in Java")
            override fun onReceivedError(
                view: WebView?,
                errorCode: Int,
                description: String?,
                failingUrl: String?
            ) {
                loadAsset(view)
            }
        }
        setContentView(w)

        if (online.isNotEmpty()) w.loadUrl(online) else loadAsset(w)
    }

    private fun assetExists(): Boolean = try {
        assets.open("web/index.html").use { it.read() != -1 }
    } catch (e: Exception) {
        false
    }

    private fun loadAsset(view: WebView?) {
        if (view == null || usedAsset) return
        if (!assetExists()) { fallBack(); return }
        usedAsset = true
        view.loadUrl("file:///android_asset/web/index.html")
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
        return JSONObject()
            .put("chatId", chatId)
            .put("peerUid", i.getStringExtra("peer_uid") ?: "")
            .put("peerName", i.getStringExtra("peer_name") ?: "")
            .toString()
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

        @JavascriptInterface
        fun token(): String = prefs().getString("fcmToken", "") ?: ""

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
