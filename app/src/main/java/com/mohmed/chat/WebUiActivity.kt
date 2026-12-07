package com.mohmed.chat

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.ViewGroup
import android.webkit.WebView
import android.webkit.WebViewClient
import java.io.File

/**
 * شاشة الويب: بتفتح صفحة الدردشة من السيرفر، ولو النت واقع بتفتح النسخة المحفوظة،
 * ولو مفيش نسخة محفوظة بتفتح الشاشة الأصلية.
 */
class WebUiActivity : Activity() {

    private var web: WebView? = null
    private var fellBack = false

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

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
        w.layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        )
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

    private fun fallBack() {
        startActivity(Intent(this, AuthActivity::class.java))
        finish()
    }

    override fun onBackPressed() {
        val w = web
        if (w != null && w.canGoBack()) w.goBack() else super.onBackPressed()
    }
}
