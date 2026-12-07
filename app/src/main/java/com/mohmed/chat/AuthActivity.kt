package com.mohmed.chat

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class AuthActivity : Activity() {

    private lateinit var userField: EditText
    private lateinit var passField: EditText
    private lateinit var errorView: TextView
    private lateinit var submit: TextView
    private lateinit var tabLogin: TextView
    private lateinit var tabRegister: TextView
    private var registerMode = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.loadFonts(this)
        // تبديل الأيقونة بيحصل هنا بس، عند فتح التطبيق. لو الأيقونة اتغيّرت،
        // أندرويد بيقفل المهمة القديمة، فبنفتح نفسنا فورًا على الأيقونة الجديدة
        // عشان المستخدم ما يحسّش إن التطبيق قفل.
        if (IconSwitch.apply(this, Store.cachedIcon(this))) {
            val want = IconSwitch.wanted(Store.cachedIcon(this))
            val next = android.content.Intent(Intent.ACTION_MAIN)
            next.setComponent(android.content.ComponentName(packageName, packageName + ".Launcher" + want))
            next.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            try { startActivity(next) } catch (ignored: Exception) {}
            finish()
            return
        }
        // الواجهة الافتراضية هي صفحة التصميم، من غير أي إعداد من السيرفر.
        val uiMode = Store.cachedUi(this).ifBlank { DEFAULT_UI }
        val pageUrl = Store.cachedWebUrl(this).ifBlank { DEFAULT_WEB_URL }
        if (uiMode == "web" && pageUrl.isNotBlank()) {
            Store.saveUi(this, uiMode)
            Store.saveWebUrl(this, pageUrl)
            // الأيقونة من إعدادات السيرفر حتى في وضع الصفحة.
            Store.configOnce { cfg -> if (cfg["iconKey"] != null) Store.saveIcon(this, cfg["iconKey"]) }
            val webIntent = Intent(this, WebUiActivity::class.java)
            // لو التطبيق اتفتح من إشعار، بنمرر بيانات المحادثة معاه.
            intent?.extras?.let { webIntent.putExtras(it) }
            startActivity(webIntent)
            finish()
            return
        }
        if (Store.uid() != null) {
            goMain()
            return
        }
        buildUi()
        Store.configOnce { cfg ->
            if (cfg["iconKey"] != null) Store.cacheIcon(this, cfg["iconKey"])
            if (cfg["ui"] != null) Store.saveUi(this, cfg["ui"])
            if (cfg["webUrl"] != null) Store.saveWebUrl(this, cfg["webUrl"])
            if (Store.cachedUi(this).ifBlank { DEFAULT_UI } == "web" &&
                Store.cachedWebUrl(this).ifBlank { DEFAULT_WEB_URL }.isNotBlank()) {
                startActivity(Intent(this, WebUiActivity::class.java))
                finish()
                return@configOnce
            }
            if (Ui.applyConfig(cfg)) recreate()
        }
    }

    private fun goMain() {
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }

    private fun buildUi() {
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(Ui.bg)
        root.gravity = Gravity.CENTER_HORIZONTAL
        val pad = Ui.dp(this, 18)

        val scroll = ScrollView(this)
        val wrap = LinearLayout(this)
        wrap.orientation = LinearLayout.VERTICAL
        wrap.setPadding(pad, Ui.dp(this, 48), pad, pad)
        scroll.addView(wrap)

        val logo = TextView(this)
        logo.text = "💬"
        logo.textSize = 44f
        logo.gravity = Gravity.CENTER
        logo.background = Ui.gradient(Color.parseColor("#3B82F6"), Color.parseColor("#1D4ED8"), 26, this)
        val lp = LinearLayout.LayoutParams(Ui.dp(this, 84), Ui.dp(this, 84))
        lp.gravity = Gravity.CENTER_HORIZONTAL
        logo.layoutParams = lp
        wrap.addView(logo)

        val title = Ui.tv(this, Ui.text("appName", "دردشة"), 28f, Ui.text, true)
        title.gravity = Gravity.CENTER
        title.setPadding(0, Ui.dp(this, 16), 0, 0)
        wrap.addView(title)

        val sub = Ui.tv(this, "اسم المستخدم وكلمة المرور وبس", 12f, Ui.muted)
        sub.gravity = Gravity.CENTER
        sub.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 18))
        wrap.addView(sub)

        val card = Ui.glassCard(this)
        wrap.addView(card)

        val tabs = LinearLayout(this)
        tabs.orientation = LinearLayout.HORIZONTAL
        tabs.background = Ui.round(Color.parseColor("#0A0F1C"), 14, this, Ui.cardStroke, 1)
        tabs.setPadding(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4))
        card.addView(tabs)

        tabLogin = Ui.tv(this, Ui.text("loginTitle", "تسجيل الدخول"), 12f, Color.WHITE, true)
        tabLogin.gravity = Gravity.CENTER
        tabLogin.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 10))
        tabLogin.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        tabs.addView(tabLogin)

        tabRegister = Ui.tv(this, Ui.text("signupTitle", "إنشاء حساب"), 12f, Ui.muted, true)
        tabRegister.gravity = Gravity.CENTER
        tabRegister.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 10))
        tabRegister.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        tabs.addView(tabRegister)

        tabLogin.setOnClickListener { setMode(false) }
        tabRegister.setOnClickListener { setMode(true) }

        card.addView(Ui.space(this, 14))

        userField = Ui.field(this, "اسم المستخدم (مثال: @mohamed)")
        card.addView(userField)
        card.addView(Ui.space(this, 10))

        passField = Ui.field(this, "كلمة المرور", true)
        card.addView(passField)
        card.addView(Ui.space(this, 6))

        errorView = Ui.tv(this, "", 11f, Color.parseColor("#FB7185"))
        errorView.visibility = View.GONE
        card.addView(errorView)

        card.addView(Ui.space(this, 10))

        submit = Ui.primaryButton(this, "دخول")
        card.addView(submit)
        submit.setOnClickListener { doSubmit() }

        setMode(false)
        setContentView(scroll)
    }

    private fun setMode(register: Boolean) {
        registerMode = register
        if (register) {
            tabRegister.setTextColor(Color.WHITE)
            tabRegister.background = Ui.round(Color.parseColor("#1E293B"), 12, this)
            tabLogin.setTextColor(Ui.muted)
            tabLogin.background = null
            submit.text = "إنشاء الحساب"
        } else {
            tabLogin.setTextColor(Color.WHITE)
            tabLogin.background = Ui.round(Color.parseColor("#1E293B"), 12, this)
            tabRegister.setTextColor(Ui.muted)
            tabRegister.background = null
            submit.text = "دخول"
        }
        errorView.visibility = View.GONE
    }

    private fun showError(msg: String) {
        errorView.text = msg
        errorView.visibility = View.VISIBLE
    }

    private fun doSubmit() {
        val user = userField.text.toString()
        val pass = passField.text.toString()
        submit.isEnabled = false
        submit.alpha = 0.6f
        errorView.visibility = View.GONE
        val done: (String?) -> Unit = { err ->
            submit.isEnabled = true
            submit.alpha = 1f
            if (err == null) goMain() else showError(err)
        }
        if (registerMode) Store.register(user, pass, done) else Store.login(user, pass, done)
    }

    companion object {
        const val DEFAULT_UI = "web"
        const val DEFAULT_WEB_URL = "https://ahmdtamrahmdsyd-prog.github.io/tajriba-app/web/index.html"
    }
}
