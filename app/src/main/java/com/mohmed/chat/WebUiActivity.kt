package com.mohmed.chat

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.google.firebase.messaging.FirebaseMessaging
import org.json.JSONObject
import java.io.File
import android.app.KeyguardManager
import android.content.Context
import android.hardware.biometrics.BiometricPrompt
import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper

/** اختيار الصور والملفات من داخل صفحة الويب. */
private const val REQ_FILE = 1001
private const val REQ_MEDIA_PERM = 1002
private const val REQ_AUDIO_PERM = 1003
private const val REQ_NOTIF_PERM = 1004
private const val REQ_PERM = 1005

/**
 * شاشة الويب: بتفتح صفحة التصميم من السيرفر، ولو النت واقع أو الصفحة رجعتش HTML
 * بتفتح النسخة اللي جوه التطبيق نفسها (assets/web/index.html).
 * وبتربط الصفحة بالإشعارات عن طريق NativeChat.
 */
class WebUiActivity : Activity() {

    private var web: WebView? = null
    private var pendingChat = ""
    private var usedAsset = false
    private var fileCallback: ValueCallback<Array<Uri>>? = null
    private var pendingChooser: WebChromeClient.FileChooserParams? = null
    private var pendingAudio: PermissionRequest? = null
    private var pendingPerm = ""
    private var ringtone: android.media.Ringtone? = null
    private var splashView: android.view.View? = null
    private var splashHidden = false
    private var rootView: android.widget.FrameLayout? = null
    private var lockView: android.view.View? = null
    private var unlocked = true
    private var prompting = false

    companion object {
        private const val ASSET_BASE = "https://ahmdtamrahmdsyd-prog.github.io/tajriba-app/"
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        pendingChat = intentToChat(intent)
        // بنحفظ الأيقونة المختارة من السيرفر، ولو محتاجة تغيير بنغيّرها في أول ثانية.
        Store.configOnce { cfg ->
            if (cfg["iconKey"] != null) {
                // أول فتحة بعد تثبيت جديد؟ (مفيش اختيار محفوظ على الجهاز قبل كده)
                val firstRun = Store.cachedIconRaw(this) == null
                Store.saveIcon(this, cfg["iconKey"])
                // تغيير الأيقونة والتطبيق شغال بيحصل في الخلفية (App.kt) عشان مفيش خروج.
                // الاستثناء الوحيد: أول فتحة بعد التثبيت، لو الاختيار المحفوظ على حسابه
                // مختلف عن اللي جوه النسخة — بتتغيّر في أول ثانية والتطبيق بيرجع لوحده.
                if (firstRun) IconSwitch.startupCatchUp(this)
            }
        }
        askNotifPermission()

        // نمسح أي نسخة قديمة اتخزنت من إصدار سابق عشان ما تتفتحش بالغلط.
        try { File(filesDir, "web").deleteRecursively() } catch (ignored: Exception) {}

        val online = Store.cachedWebUrl(this).trim()
        val hasAsset = assetExists()

        if (online.isEmpty() && !hasAsset) { fallBack(); return }

        val w = WebView(this)
        web = w
        // منع مدير كلمات المرور (Google Autofill) من عرض نافذة حفظ كلمة المرور جوه التطبيق
        try {
            if (android.os.Build.VERSION.SDK_INT >= 26) {
                w.importantForAutofill = android.view.View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
            }
        } catch (ignored: Exception) {}
        // نخلي محرّك الويب شغّال وهو في الخلفية، فالعودة للتطبيق تبقى فورية.
        try {
            if (android.os.Build.VERSION.SDK_INT >= 26) {
                w.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false)
            }
        } catch (ignored: Exception) {}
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
            try { saveFormData = false } catch (ignored: Exception) {}
        }
        w.layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        )
        w.addJavascriptInterface(Bridge(), "NativeChat")
        w.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(
                view: WebView?,
                callback: ValueCallback<Array<Uri>>?,
                params: FileChooserParams?
            ): Boolean {
                fileCallback?.onReceiveValue(null)
                fileCallback = callback
                pendingChooser = params
                // مفيش أي إذن هنا: منتقي صور النظام بيفتح لوحده من غير صلاحيات،
                // وطلب الصلاحية الأول كان بيخلي أول محاولة تفشل وتطلع رسالة خطأ.
                return openChooser(params)
            }

            override fun onPermissionRequest(request: PermissionRequest?) {
                if (request == null) return
                val wantsAudio = request.resources.any {
                    it == PermissionRequest.RESOURCE_AUDIO_CAPTURE
                }
                if (wantsAudio && !hasAudioPermission()) {
                    pendingAudio = request
                    requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQ_AUDIO_PERM)
                } else {
                    try { request.grant(request.resources) } catch (ignored: Exception) {}
                }
            }
        }
        w.webViewClient = object : WebViewClient() {
            override fun onPageCommitVisible(view: WebView?, url: String?) {
                super.onPageCommitVisible(view, url)
                // الأصل إن الصفحة تقول pageReady بعد ما القايمه تترسم.
                // ولو نسخة صفحه قديمه ما نادتش، نشيل الشاشة بعد أول رسم بشويه.
                try { rootView?.postDelayed({ hideSplash() }, 3500) } catch (ignored: Exception) {}
            }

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
        // شاشة البداية: خلفية التطبيق الغامقه + أيقونته الحاليه في النص.
        // بتترسم كصوره عاديه (fitCenter) مش أيقونه تكيّفيه، فبتظهر كامله
        // من غير قص ولا تكبير، وحواليها هامش.
        val root = android.widget.FrameLayout(this)
        root.setBackgroundColor(android.graphics.Color.parseColor("#030712"))
        val splash = android.widget.FrameLayout(this)
        splash.setBackgroundColor(android.graphics.Color.parseColor("#030712"))
        try {
            val iconView = android.widget.ImageView(this)
            iconView.setImageResource(currentIconRes())
            iconView.scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
            // المربع الأبيض المستدير اللي حوالين الأيقونة (نفس شكل شاشة أندرويد الأصلية).
            val box = android.widget.FrameLayout(this)
            val bg = android.graphics.drawable.GradientDrawable()
            bg.setColor(android.graphics.Color.WHITE)
            bg.cornerRadius = 36f * resources.displayMetrics.density
            box.background = bg
            val pad = (18 * resources.displayMetrics.density).toInt()
            box.setPadding(pad, pad, pad, pad)
            box.addView(iconView, android.widget.FrameLayout.LayoutParams(-1, -1))
            val side = (128 * resources.displayMetrics.density).toInt()
            val lp = android.widget.FrameLayout.LayoutParams(side, side)
            lp.gravity = android.view.Gravity.CENTER
            splash.addView(box, lp)
        } catch (ignored: Exception) {}

        // خلفية الويب فيو نفس اللون، والبِطانه الغامقه فوقها —
        // فالمده اللي بين أول إطار وبين رسم الصفحه بتبقى غامقه مش بيضا.
        try { w.setBackgroundColor(android.graphics.Color.parseColor("#030712")) } catch (ignored: Exception) {}
        root.addView(w, android.widget.FrameLayout.LayoutParams(-1, -1))
        root.addView(splash, android.widget.FrameLayout.LayoutParams(-1, -1))
        rootView = root
        splashView = splash
        setContentView(root)

        // شاشة قفل التطبيق (لو مفعّل): بتتحط فوق كل حاجه، والشات ما يبانش قبل الفتح.
        AppLock.ensureInitialized(this)
        lockView = buildLockView()
        root.addView(lockView, android.widget.FrameLayout.LayoutParams(-1, -1))
        if (AppLock.isOn(this)) {
            unlocked = false
            showLock()
        } else {
            unlocked = true
            hideLock()
        }

        // شاشة البداية بتترسم الأول، وبعد أول إطار بنبدأ نحمّل الصفحة —
        // عشان ما نأخرش أول رسم بحملة ٢ ميجا.
        root.post { loadBestPage(w, hasAsset, online) }
        // لو الصفحة ما قالتش جاهزه لأي سبب، نشيل الشاشة بعد ٩ ثواني بالكتير.
        root.postDelayed({ hideSplash() }, 9000)

        // وبعد الرسم، نشوف في نسخة صفحة أحدث على النت ونحفظها للفتحة الجاية.
        refreshPageInBackground()
    }

    /** النسخة اللي جوه التطبيق (بتتكتب وقت البناء) — بنقارن بيها اللي على النت. */
    private fun stopRingNow() {
        try { ringtone?.stop() } catch (ignored: Exception) {}
        ringtone = null
    }

    /** أيقونة التطبيق الشغالة دلوقتي كصوره عاديه (للشاشة البداية). */
    private fun currentIconRes(): Int {
        // الأيقونة المختاره في الإعدادات (المحفوظه على الجهاز)، مش الأيقونه القديمه
        val n = IconSwitch.wanted(Store.cachedIcon(this))
        val id = try {
            resources.getIdentifier("icon_a" + (if (n in 1..9) n else 3), "drawable", packageName)
        } catch (e: Exception) {
            0
        }
        return if (id != 0) id else R.drawable.icon_a3
    }

    /**
     * بيفتح الصفحة: بيسأل السيرفر الأول (بسرعه وقبل أي رسم) هل فيه نسخه أحدث،
     * ولو فيه بينزلها ويعرضها فورًا — فمايحتاجش يقفل ويفتح التطبيق مرتين.
     * لو النت واقف أو السيرفر اتأخر، بيفتح النسخه المحفوظه على طول.
     */
    private fun loadBestPage(view: WebView?, hasAsset: Boolean, online: String) {
        if (view == null) return
        Thread {
            val fresh = fetchNewerPage()
            runOnUiThread {
                try {
                    if (!fresh.isNullOrEmpty()) {
                        try { view.clearCache(true) } catch (ignored: Exception) {}
                        usedAsset = true
                        view.loadDataWithBaseURL(ASSET_BASE, fresh, "text/html", "UTF-8", null)
                    } else {
                        loadCachedPage(view, hasAsset, online)
                    }
                } catch (ignored: Exception) {}
            }
        }.start()
    }

    private fun loadCachedPage(view: WebView, hasAsset: Boolean, online: String) {
        try {
            val cachedPage = File(filesDir, "page/index.html")
            if (cachedPage.exists() && cachedPage.length() > 50000L) {
                val html = try { cachedPage.readText() } catch (e: Exception) { "" }
                if (html.length > 50000) {
                    usedAsset = true
                    view.loadDataWithBaseURL(ASSET_BASE, html, "text/html", "UTF-8", null)
                    return
                }
            }
            if (hasAsset) loadAsset(view) else if (online.isNotEmpty()) view.loadUrl(online) else fallBack()
        } catch (ignored: Exception) {}
    }

    /**
     * بيجيب نسخة الصفحة الأحدث من السيرفر (بدون كاش) ويحفظها، وبيرجّع HTML بتاعها
     * عشان تتعرض في نفس الفتحة. بيرجّع null لو مفيش جديد أو حصلت مشكلة.
     */
    private fun fetchNewerPage(): String? {
        try {
            val vConn = java.net.URL(ASSET_BASE + "web/v.json").openConnection() as java.net.HttpURLConnection
            vConn.connectTimeout = 3000
            vConn.readTimeout = 3000
            vConn.useCaches = false
            vConn.setRequestProperty("Cache-Control", "no-cache, no-store")
            val vText = vConn.inputStream.bufferedReader().use { it.readText() }
            vConn.disconnect()
            val remoteV = org.json.JSONObject(vText).optString("v").trim()
            if (remoteV.isEmpty()) return null
            val currentV = prefs().getString("pageV", bundledVersion()) ?: bundledVersion()
            if (remoteV == currentV) return null

            val hConn = java.net.URL(ASSET_BASE + "web/offline.html").openConnection() as java.net.HttpURLConnection
            hConn.connectTimeout = 5000
            hConn.readTimeout = 12000
            hConn.useCaches = false
            hConn.setRequestProperty("Cache-Control", "no-cache, no-store")
            val html = hConn.inputStream.bufferedReader().use { it.readText() }
            hConn.disconnect()
            if (!looksLikePage(html)) return null

            val dir = File(filesDir, "page")
            dir.mkdirs()
            val tmp = File(dir, "index.tmp")
            tmp.writeText(html)
            val dst = File(dir, "index.html")
            if (dst.exists()) dst.delete()
            if (tmp.renameTo(dst)) prefs().edit().putString("pageV", remoteV).apply()
            return html
        } catch (ignored: Exception) {
            return null
        }
    }

    private fun hideSplash() {
        if (splashHidden) return
        splashHidden = true
        try {
            val sp = splashView ?: return
            val rt = rootView ?: return
            sp.animate().alpha(0f).setDuration(300).withEndAction {
                try { rt.removeView(sp) } catch (ignored: Exception) {}
            }.start()
        } catch (ignored: Exception) {}
    }

    private fun bundledVersion(): String = try {
        assets.open("web/v.txt").bufferedReader().use { it.readText() }.trim()
    } catch (e: Exception) {
        ""
    }

    private fun looksLikePage(html: String): Boolean =
        html.length > 50000 &&
            html.contains("<html") && html.contains("</html>") &&
            html.contains("id=\"main-chat-app\"")

    /**
     * ينزّل نسخة الصفحة المنشورة في الخلفية ويحفظها، وتُستخدم من الفتحة اللي بعدها.
     * ما بيمنعش أي رسم، ولو النزول فشل أو الملف ناقص بيسيب النسخة القديمة زي ما هي.
     */
    private fun refreshPageInBackground() {
        Thread {
            try {
                val vConn = java.net.URL(ASSET_BASE + "web/v.json").openConnection() as java.net.HttpURLConnection
                vConn.connectTimeout = 8000
                vConn.readTimeout = 8000
                val vText = vConn.inputStream.bufferedReader().use { it.readText() }
                vConn.disconnect()
                val remoteV = org.json.JSONObject(vText).optString("v").trim()
                if (remoteV.isEmpty()) return@Thread
                val currentV = prefs().getString("pageV", bundledVersion()) ?: bundledVersion()
                if (remoteV == currentV) return@Thread

                val hConn = java.net.URL(ASSET_BASE + "web/offline.html").openConnection() as java.net.HttpURLConnection
                hConn.connectTimeout = 15000
                hConn.readTimeout = 40000
                val html = hConn.inputStream.bufferedReader().use { it.readText() }
                hConn.disconnect()
                if (!looksLikePage(html)) return@Thread

                val dir = File(filesDir, "page")
                dir.mkdirs()
                val tmp = File(dir, "index.tmp")
                tmp.writeText(html)
                val dst = File(dir, "index.html")
                if (dst.exists()) dst.delete()
                if (tmp.renameTo(dst)) {
                    prefs().edit().putString("pageV", remoteV).apply()
                }
            } catch (ignored: Exception) {
            }
        }.start()
    }

    private fun assetExists(): Boolean = try {
        assets.open("web/index.html").use { it.read() != -1 }
    } catch (e: Exception) {
        false
    }

    /**
     * النسخة اللي جوه التطبيق بتتحمّل كنص HTML صريح (مش ملف) مع قاعدة https،
     * عشان تترسم صفحة دايمًا، وتفضل تسجيل الدخول والتخزين شغالين على نفس النطاق.
     */
    private fun loadAsset(view: WebView?) {
        if (view == null || usedAsset) return
        val html = try {
            assets.open("web/index.html").bufferedReader(Charsets.UTF_8).use { it.readText() }
        } catch (e: Exception) {
            fallBack(); return
        }
        usedAsset = true
        view.loadDataWithBaseURL(ASSET_BASE, html, "text/html", "UTF-8", null)
    }

    override fun onResume() {
        super.onResume()
        // القفل: أول فتحة أو رجوع من الخلفية بعد المده المحدده -> بصمة تاني.
        if (AppLock.isOn(this)) {
            val need = !unlocked || AppLock.backgroundAgoMs(this) > AppLock.delayMs(this)
            if (need && !prompting) requestUnlock()
        } else {
            unlocked = true
            hideLock()
        }
        // بنحفظ أي أيقونة جديدة من السيرفر، والتطبيق بيطبّقها عند الفتحة الجاية.
        Store.configOnce { cfg ->
            if (cfg["iconKey"] != null) {
                // أول فتحة بعد تثبيت جديد؟ (مفيش اختيار محفوظ على الجهاز قبل كده)
                val firstRun = Store.cachedIconRaw(this) == null
                Store.saveIcon(this, cfg["iconKey"])
                // تغيير الأيقونة والتطبيق شغال بيحصل في الخلفية (App.kt) عشان مفيش خروج.
                // الاستثناء الوحيد: أول فتحة بعد التثبيت، لو الاختيار المحفوظ على حسابه
                // مختلف عن اللي جوه النسخة — بتتغيّر في أول ثانية والتطبيق بيرجع لوحده.
                if (firstRun) IconSwitch.startupCatchUp(this)
            }
        }
    }

    override fun onPause() {
        super.onPause()
        if (AppLock.isOn(this) && !prompting) {
            AppLock.markBackground(this)
            if (AppLock.delayMs(this) <= 0L) unlocked = false
        }
    }

    /** شاشة القفل بستايل التطبيق: خلفية غامقه + الأيقونة + كلمة البصمه. */
    private fun buildLockView(): android.view.View {
        val v = android.widget.LinearLayout(this)
        v.orientation = android.widget.LinearLayout.VERTICAL
        v.gravity = android.view.Gravity.CENTER
        v.setBackgroundColor(android.graphics.Color.parseColor("#030712"))
        v.isClickable = true
        try {
            val icon = android.widget.ImageView(this)
            icon.setImageResource(currentIconRes())
            icon.scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
            val side = (88 * resources.displayMetrics.density).toInt()
            v.addView(icon, android.widget.LinearLayout.LayoutParams(side, side))
        } catch (ignored: Exception) {}
        val fp = android.widget.TextView(this)
        fp.text = "\uD83D\uDD12"
        fp.textSize = 38f
        val fpLp = android.widget.LinearLayout.LayoutParams(-2, -2)
        fpLp.topMargin = (16 * resources.displayMetrics.density).toInt()
        v.addView(fp, fpLp)
        val t = android.widget.TextView(this)
        t.text = "التطبيق مقفول\nالمس البصمة عشان تفتح"
        t.setTextColor(android.graphics.Color.parseColor("#E5E7EB"))
        t.gravity = android.view.Gravity.CENTER
        t.textSize = 16f
        t.setLineSpacing(0f, 1.3f)
        val tLp = android.widget.LinearLayout.LayoutParams(-2, -2)
        tLp.topMargin = (12 * resources.displayMetrics.density).toInt()
        v.addView(t, tLp)
        v.setOnClickListener { if (!prompting) requestUnlock() }
        return v
    }

    private fun showLock() {
        try { lockView?.visibility = android.view.View.VISIBLE } catch (ignored: Exception) {}
    }

    private fun hideLock() {
        try { lockView?.visibility = android.view.View.GONE } catch (ignored: Exception) {}
    }

    /** يطلب بصمة (أو PIN الجهاز) ويوري/يشيل شاشة القفل حسب النتيجة. */
    private fun requestUnlock() {
        if (!AppLock.isOn(this) || !AppLock.canLock(this)) {
            unlocked = true
            hideLock()
            return
        }
        showLock()
        prompting = true
        AppLock.request(this) { ok ->
            prompting = false
            if (ok) {
                unlocked = true
                AppLock.clearBackground(this)
                hideLock()
            } else {
                unlocked = false
                showLock()
            }
        }
    }

    private fun askNotifPermission() {
        try {
            if (Build.VERSION.SDK_INT >= 33 &&
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIF_PERM)
            }
        } catch (ignored: Exception) {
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
            // "معاودة الاتصال" من إشعار المكالمه الفائته: نفتح الشات ونبدأ المكالمه.
            if (intent?.getStringExtra("redial") == "1") {
                val peer = (intent?.getStringExtra("peer_uid") ?: "").replace("'", "")
                if (peer.isNotBlank()) web?.evaluateJavascript(
                    "setTimeout(function(){try{startCall('" + peer + "')}catch(e){}},1600)", null
                )
            }
        }
    }

    private fun intentToChat(i: Intent?): String {
        if (i == null) return ""
        var chatId = i.getStringExtra("chat_id") ?: ""
        if (chatId.isBlank()) chatId = i.getStringExtra("peer_uid") ?: ""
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

        /** الصفحة بتنادي دي أول ما القايمة تترسم — ساعتها بس نشيل شاشة البداية. */
        @JavascriptInterface
        fun pageReady() {
            runOnUiThread { hideSplash() }
        }

        /** القفل بالبصمة: هل مفعّل على الجهاز ده؟ */
        @JavascriptInterface
        fun appLockOn(): String = if (AppLock.isOn(this@WebUiActivity)) "1" else "0"

        /** هل الجهاز عنده قفل شاشة (بصمة أو PIN) نقدر نستخدمه؟ */
        @JavascriptInterface
        fun appLockAvailable(): String = if (AppLock.canLock(this@WebUiActivity)) "1" else "0"

        /** تفعيل/إلغاء القفل من الإعدادات جوه الصفحه. بيرجع الحالة النهائيه. */
        @JavascriptInterface
        fun setAppLock(on: Boolean): String {
            if (on && !AppLock.canLock(this@WebUiActivity)) return "0"
            AppLock.setOn(this@WebUiActivity, on)
            runOnUiThread {
                if (on) {
                    unlocked = false
                    requestUnlock()
                } else {
                    unlocked = true
                    hideLock()
                }
            }
            return if (on) "1" else "0"
        }

        /** الرد السريع اللي اتكتب من الإشعار (peer\u0001name\u0001text). */
        @JavascriptInterface
        fun takePendingReply(): String = try {
            Store.takePendingReply(this@WebUiActivity)
        } catch (e: Exception) {
            ""
        }

        /** نبعت إشعار مكالمة للطرف التاني عشان تيجيه شاشة كاملة ورنة وهو بره التطبيق. */
        @JavascriptInterface
        fun sendMissedPush(token: String, callId: String, from: String, fromName: String) {
            try {
                Push.sendMissedToken(this@WebUiActivity, token, callId, fromName, from)
            } catch (ignored: Exception) {
            }
        }

        fun sendCallPush(token: String, callId: String, from: String) {
            try {
                Push.sendCallToken(this@WebUiActivity, token, callId, from)
            } catch (ignored: Exception) {
            }
        }

        @JavascriptInterface
        fun platform(): String = "android"

        /** رنة المكالمه الوارده: رنة الموبايل نفسها. */
        @JavascriptInterface
        fun startRing() {
            runOnUiThread {
                try {
                    stopRingNow()
                    val uri = android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_RINGTONE)
                    val r = android.media.RingtoneManager.getRingtone(applicationContext, uri)
                    if (r != null) {
                        r.audioAttributes = android.media.AudioAttributes.Builder()
                            .setUsage(android.media.AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                            .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                        if (android.os.Build.VERSION.SDK_INT >= 28) r.isLooping = true
                        r.play()
                        ringtone = r
                    }
                } catch (ignored: Exception) {
                }
            }
        }

        @JavascriptInterface
        fun stopRing() {
            runOnUiThread { stopRingNow() }
        }

        /** حالة مكالمة الموبايل: idle / ringing / offhook (عشان "مشغول"). */
        @JavascriptInterface
        fun callState(): String = try {
            val tm = getSystemService(TELEPHONY_SERVICE) as android.telephony.TelephonyManager
            when (tm.callState) {
                android.telephony.TelephonyManager.CALL_STATE_RINGING -> "ringing"
                android.telephony.TelephonyManager.CALL_STATE_OFFHOOK -> "offhook"
                else -> "idle"
            }
        } catch (e: Exception) {
            "idle"
        }

        /** السماعه / الأذن وقت المكالمه. */
        @JavascriptInterface
        fun speakerOn(on: Boolean) {
            runOnUiThread {
                try {
                    val am = getSystemService(AUDIO_SERVICE) as android.media.AudioManager
                    am.mode = if (on) android.media.AudioManager.MODE_NORMAL
                              else android.media.AudioManager.MODE_IN_COMMUNICATION
                    @Suppress("DEPRECATION")
                    am.isSpeakerphoneOn = on
                } catch (ignored: Exception) {
                }
            }
        }

        /** هل الإذن ده متاح دلوقتي؟ (اسم الإذن زي android.permission.CAMERA) */
        @JavascriptInterface
        fun hasPermission(name: String): Boolean = try {
            checkSelfPermission(name) == PackageManager.PERMISSION_GRANTED
        } catch (e: Exception) {
            false
        }

        /** بيطلب الإذن وقت الحاجه، والنتيجه بترجع للصفحه في onNativePermission */
        @JavascriptInterface
        fun requestPermission(name: String) {
            if (name.isBlank()) return
            runOnUiThread {
                try {
                    if (checkSelfPermission(name) == PackageManager.PERMISSION_GRANTED) {
                        val js = "try{if(window.onNativePermission)window.onNativePermission('" +
                            name.replace("'", "") + "',true)}catch(e){}"
                        web?.evaluateJavascript(js, null)
                        return@runOnUiThread
                    }
                    pendingPerm = name
                    requestPermissions(arrayOf(name), REQ_PERM)
                } catch (ignored: Exception) {
                }
            }
        }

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
        fun notifGranted(): Boolean = try {
            if (android.os.Build.VERSION.SDK_INT >= 33)
                checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED
            else true
        } catch (ignored: Exception) { true }

        @JavascriptInterface
        fun askNotif() {
            runOnUiThread { askNotifPermission() }
        }

        @JavascriptInterface
        fun openNotifSettings() {
            runOnUiThread {
                try {
                    val i = android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    i.putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, packageName)
                    startActivity(i)
                } catch (ignored: Exception) {
                }
            }
        }

        @JavascriptInterface
        fun consumePendingChat(): String {
            val p = pendingChat
            pendingChat = ""
            return p
        }

        /**
         * الصفحة بتحفظ هنا آخر شاشة وموضع التمرير، عشان ترجع لها لو التطبيق اتقفل
         * (زي وقت تغيير الأيقونة) وتفتح تاني على نفس المكان.
         */
        @JavascriptInterface
        fun saveUiState(peer: String, scroll: Int) {
            try {
                prefs().edit()
                    .putString("uiPeer", peer ?: "")
                    .putInt("uiScroll", if (scroll < 0) 0 else scroll)
                    .putLong("uiTs", System.currentTimeMillis())
                    .apply()
            } catch (ignored: Exception) {
            }
        }

        /** نسخة احتياطية من آخر شاشة، بتتقرأ لو كاش الصفحة ضاع. */
        @JavascriptInterface
        fun savedUiState(): String {
            val peer = prefs().getString("uiPeer", "") ?: ""
            val scroll = prefs().getInt("uiScroll", 0)
            val ts = prefs().getLong("uiTs", 0L)
            return try {
                JSONObject().put("peer", peer).put("scroll", scroll).put("t", ts).toString()
            } catch (e: Exception) {
                ""
            }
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

    private fun mediaPermissions(): Array<String> =
        if (Build.VERSION.SDK_INT >= 33) arrayOf(Manifest.permission.READ_MEDIA_IMAGES)
        else arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)

    private fun hasMediaPermission(): Boolean =
        if (Build.VERSION.SDK_INT >= 33)
            checkSelfPermission(Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED
        else
            checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

    private fun hasAudioPermission(): Boolean =
        checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    /** بيفتح مدير الملفات/الصور ويحدد الأنواع اللي الصفحة طلبتها. */
    private fun openChooser(params: WebChromeClient.FileChooserParams?): Boolean {
        val accept = params?.acceptTypes?.filter { it.isNotBlank() } ?: emptyList()
        val multiple = params?.mode == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE
        val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = when {
                accept.isEmpty() -> "*/*"
                accept.first().startsWith(".") -> "*/*"
                else -> accept.first()
            }
            if (accept.size > 1) putExtra(Intent.EXTRA_MIME_TYPES, accept.toTypedArray())
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, multiple)
        }
        return try {
            startActivityForResult(Intent.createChooser(intent, "اختار من الصور"), REQ_FILE)
            true
        } catch (e: Exception) {
            fileCallback = null
            pendingChooser = null
            android.widget.Toast.makeText(this, "مفيش تطبيق بيفتح الصور على الموبايل", android.widget.Toast.LENGTH_LONG).show()
            false
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        val granted = grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED
        when (requestCode) {
            REQ_PERM -> {
                // الصفحه طلبت إذن معيّن — بنقولها النتيجه
                val js = "try{if(window.onNativePermission)window.onNativePermission('" +
                    pendingPerm.replace("'", "") + "'," + granted + ")}catch(e){}"
                try { web?.evaluateJavascript(js, null) } catch (ignored: Exception) {}
            }
            REQ_MEDIA_PERM -> {
                // مفيش رسالة خطأ هنا خلاص: بنفتح المنتقي على طول.
                openChooser(pendingChooser)
            }
            REQ_AUDIO_PERM -> {
                val req = pendingAudio
                pendingAudio = null
                if (req != null) {
                    try {
                        if (granted) req.grant(req.resources)
                        else {
                            req.deny()
                            android.widget.Toast.makeText(
                                this, "لازم تسمح بالميكروفون عشان تبعت رسالة صوتية",
                                android.widget.Toast.LENGTH_LONG
                            ).show()
                        }
                    } catch (ignored: Exception) {}
                }
            }
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode == AppLock.REQ_CREDENTIAL) {
            AppLock.onActivityResult(requestCode, resultCode)
            return
        }
        if (requestCode == REQ_FILE) {
            val cb = fileCallback
            fileCallback = null
            pendingChooser = null
            if (cb == null) return
            if (resultCode != RESULT_OK || data == null) {
                cb.onReceiveValue(null)
                return
            }
            val uris = ArrayList<Uri>()
            val clip = data.clipData
            if (clip != null) {
                for (i in 0 until clip.itemCount) uris.add(clip.getItemAt(i).uri)
            }
            data.data?.let { uris.add(it) }
            cb.onReceiveValue(if (uris.isEmpty()) null else uris.toTypedArray())
            return
        }
        super.onActivityResult(requestCode, resultCode, data)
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

object AppLock {

    private const val PREFS = "applock"
    private const val KEY_ON = "on"
    private const val KEY_DELAY = "delayMs"
    private const val KEY_BG = "lastBackground"
    private const val KEY_INIT = "initialized"

    const val REQ_CREDENTIAL = 2101

    private fun p(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /**
     * أول مرة التطبيق يفتح بعد التحديث: لو الجهاز فيه بصمه، القفل يتفعّل تلقائي
     * (هو اللي طلبه). بعد كده الإعداد بيفضل زي ما المستخدم سيبه.
     */
    fun ensureInitialized(c: Context) {
        val sp = p(c)
        if (sp.getBoolean(KEY_INIT, false)) return
        val on = canLock(c) && hasFingerprint(c)
        sp.edit().putBoolean(KEY_INIT, true).putBoolean(KEY_ON, on).apply()
    }

    fun isOn(c: Context): Boolean = p(c).getBoolean(KEY_ON, false)

    fun setOn(c: Context, on: Boolean) {
        p(c).edit().putBoolean(KEY_ON, on).apply()
    }

    /** 0 = يقفل كل مرة التطبيق يرجع من الخلفية. */
    fun delayMs(c: Context): Long = p(c).getLong(KEY_DELAY, 2000L)

    fun setDelayMs(c: Context, ms: Long) {
        p(c).edit().putLong(KEY_DELAY, ms).apply()
    }

    fun markBackground(c: Context) {
        p(c).edit().putLong(KEY_BG, System.currentTimeMillis()).apply()
    }

    fun clearBackground(c: Context) {
        p(c).edit().putLong(KEY_BG, 0L).apply()
    }

    /** كام مللي ثانيه عدت من آخر مرة التطبيق راح للخلفيه (0 لو لسه ما راحش). */
    fun backgroundAgoMs(c: Context): Long {
        val t = p(c).getLong(KEY_BG, 0L)
        if (t <= 0L) return 0L
        return System.currentTimeMillis() - t
    }

    private fun keyguard(c: Context) =
        c.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager

    /** هل الجهاز عنده قفل شاشة (بصمة أو PIN/نمط) نقدر نستخدمه؟ */
    fun canLock(c: Context): Boolean = try {
        if (Build.VERSION.SDK_INT >= 23) keyguard(c).isDeviceSecure else false
    } catch (e: Exception) {
        false
    }

    /** هل فيه بصمة متسجلة فعلًا؟ */
    fun hasFingerprint(c: Context): Boolean = try {
        when {
            Build.VERSION.SDK_INT >= 29 -> Biometric29.available(c)
            Build.VERSION.SDK_INT >= 23 -> keyguard(c).isDeviceSecure
            else -> false
        }
    } catch (e: Exception) {
        false
    }

    /**
     * يطلب الفتح. onResult(true) يعني اتفتح، false يعني المستخدم لغى أو فشل.
     * لازم يتنادى من الـ UI thread.
     */
    fun request(activity: Activity, onResult: (Boolean) -> Unit) {
        if (!canLock(activity)) {
            onResult(true) // مفيش قفل شاشة أصلاً — ما نعلّقش المستخدم بره التطبيق
            return
        }
        if (Build.VERSION.SDK_INT >= 30) {
            // بصمة أو PIN الجهاز في نفس الشاشة.
            if (!Biometric30.prompt(activity, onResult)) promptCredential(activity, onResult)
        } else if (Build.VERSION.SDK_INT >= 28 && hasFingerprint(activity)) {
            if (!Biometric28.prompt(activity, onResult)) promptCredential(activity, onResult)
        } else {
            promptCredential(activity, onResult)
        }
    }

    @Volatile
    private var pending: ((Boolean) -> Unit)? = null

    /** نتيجة شاشة قفل الجهاز (PIN/نمط) بترجع هنا. */
    fun onActivityResult(requestCode: Int, resultCode: Int) {
        if (requestCode != REQ_CREDENTIAL) return
        val cb = pending ?: return
        pending = null
        cb(resultCode == Activity.RESULT_OK)
    }

    private fun promptCredential(activity: Activity, onResult: (Boolean) -> Unit) {
        try {
            val km = keyguard(activity)
            @Suppress("DEPRECATION")
            val i: Intent? = km.createConfirmDeviceCredentialIntent(
                "فتح دردشة",
                "أكد إنك صاحب الجهاز عشان تفتح التطبيق"
            )
            if (i == null) {
                onResult(true)
                return
            }
            pending = onResult
            activity.startActivityForResult(i, REQ_CREDENTIAL)
        } catch (e: Exception) {
            pending = null
            onResult(true)
        }
    }

    /** بصمة أندرويد 9 و10 (API 28-29). بيرجع false لو ما قدرش يفتح الشاشة. */
    private object Biometric28 {
        fun prompt(activity: Activity, onResult: (Boolean) -> Unit): Boolean = try {
            val builder = BiometricPrompt.Builder(activity)
                .setTitle("فتح دردشة")
                .setSubtitle("المس البصمة عشان تفتح التطبيق")
                .setNegativeButton("إلغاء", activity.mainExecutor) { _, _ ->
                    onResult(false)
                }
            val prompt = builder.build()
            val signal = CancellationSignal()
            prompt.authenticate(
                signal,
                activity.mainExecutor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                        Handler(Looper.getMainLooper()).post { onResult(true) }
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                        Handler(Looper.getMainLooper()).post { onResult(false) }
                    }
                }
            )
            true
        } catch (e: Exception) {
            false
        }
    }

    /** بصمة أو PIN الجهاز مع بعض — من أندرويد 11 (API 30). */
    private object Biometric30 {
        fun prompt(activity: Activity, onResult: (Boolean) -> Unit): Boolean = try {
            val builder = BiometricPrompt.Builder(activity)
                .setTitle("فتح دردشة")
                .setSubtitle("المس البصمة عشان تفتح التطبيق")
                .setAllowedAuthenticators(
                    android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_WEAK or
                        android.hardware.biometrics.BiometricManager.Authenticators.DEVICE_CREDENTIAL
                )
            val prompt = builder.build()
            val signal = CancellationSignal()
            prompt.authenticate(
                signal,
                activity.mainExecutor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                        Handler(Looper.getMainLooper()).post { onResult(true) }
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                        Handler(Looper.getMainLooper()).post { onResult(false) }
                    }
                }
            )
            true
        } catch (e: Exception) {
            false
        }
    }

    /** فحص وجود بصمه متسجله — أندرويد 10+ (API 29). */
    private object Biometric29 {
        fun available(c: Context): Boolean = try {
            val bm = c.getSystemService(android.hardware.biometrics.BiometricManager::class.java)
            bm != null &&
                bm.canAuthenticate(android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_WEAK) ==
                android.hardware.biometrics.BiometricManager.BIOMETRIC_SUCCESS
        } catch (e: Exception) {
            false
        }
    }
}
