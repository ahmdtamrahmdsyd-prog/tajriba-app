package com.mohmed.tajriba

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * تطبيق تجربة — شاشة واحدة native بالكامل (من غير WebView).
 * كل حاجة بتتعرض هنا بتيجي من Firebase Realtime Database وقت فتح التطبيق.
 */
class MainActivity : Activity() {

    companion object {
        private const val CONFIG_URL =
            "https://mohmed-e9bc6-default-rtdb.firebaseio.com/testapp/config.json"
    }

    private val ui = Handler(Looper.getMainLooper())
    private val pool = Executors.newSingleThreadExecutor()

    private lateinit var header: LinearLayout
    private lateinit var brandView: TextView
    private lateinit var titleView: TextView
    private lateinit var messageView: TextView
    private lateinit var sectionView: LinearLayout
    private lateinit var actionButton: Button
    private lateinit var statusView: TextView
    private lateinit var rawView: TextView

    private var accentColor: Int = Color.parseColor("#0B7A5B")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildUi()
        loadConfig()
    }

    override fun onDestroy() {
        super.onDestroy()
        pool.shutdownNow()
    }

    private fun dp(value: Int): Int = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics
    ).toInt()

    private fun rounded(fill: Int, radius: Int): GradientDrawable {
        val shape = GradientDrawable()
        shape.setColor(fill)
        shape.cornerRadius = dp(radius).toFloat()
        return shape
    }

    private fun buildUi() {
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.layoutDirection = View.LAYOUT_DIRECTION_RTL
        root.setBackgroundColor(Color.parseColor("#F3F4F7"))

        header = LinearLayout(this)
        header.orientation = LinearLayout.VERTICAL
        header.setPadding(dp(22), dp(30), dp(22), dp(24))
        header.setBackgroundColor(accentColor)

        brandView = TextView(this)
        brandView.text = "تطبيق تجربة · شاشة native"
        brandView.setTextColor(Color.parseColor("#D9FFFFFF"))
        brandView.textSize = 12f
        header.addView(brandView)

        titleView = TextView(this)
        titleView.text = "بنقرا من السيرفر…"
        titleView.setTextColor(Color.WHITE)
        titleView.textSize = 28f
        titleView.setTypeface(Typeface.DEFAULT_BOLD)
        titleView.setPadding(0, dp(8), 0, 0)
        header.addView(titleView)

        root.addView(
            header,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )

        val scroll = ScrollView(this)
        val content = LinearLayout(this)
        content.orientation = LinearLayout.VERTICAL
        content.setPadding(dp(20), dp(20), dp(20), dp(24))
        scroll.addView(content)

        messageView = TextView(this)
        messageView.setTextColor(Color.parseColor("#1F2430"))
        messageView.textSize = 18f
        messageView.setLineSpacing(dp(5).toFloat(), 1f)
        content.addView(messageView)

        sectionView = LinearLayout(this)
        sectionView.orientation = LinearLayout.VERTICAL
        sectionView.setPadding(dp(16), dp(16), dp(16), dp(16))
        sectionView.background = rounded(Color.WHITE, 14)

        val sectionTitle = TextView(this)
        sectionTitle.text = "قسم إضافي"
        sectionTitle.setTextColor(Color.parseColor("#1F2430"))
        sectionTitle.textSize = 16f
        sectionTitle.setTypeface(Typeface.DEFAULT_BOLD)
        sectionView.addView(sectionTitle)

        val sectionBody = TextView(this)
        sectionBody.text =
            "القسم ده ظاهر لأن showSection = true في السيرفر. لو خليتها false وفتحت التطبيق تاني، هيختفي."
        sectionBody.setTextColor(Color.parseColor("#4A5160"))
        sectionBody.textSize = 14f
        sectionBody.setPadding(0, dp(6), 0, 0)
        sectionView.addView(sectionBody)

        val sectionParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        sectionParams.topMargin = dp(18)
        content.addView(sectionView, sectionParams)

        actionButton = Button(this)
        actionButton.text = "زر بلون السيرفر"
        actionButton.isAllCaps = false
        actionButton.setTextColor(Color.WHITE)
        actionButton.textSize = 16f
        actionButton.background = rounded(accentColor, 12)
        actionButton.setOnClickListener {
            statusView.text = "الزر ده شكله جاي من اللون اللي في السيرفر"
        }
        val buttonParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(54)
        )
        buttonParams.topMargin = dp(20)
        content.addView(actionButton, buttonParams)

        val refresh = Button(this)
        refresh.text = "تحديث من السيرفر"
        refresh.isAllCaps = false
        refresh.setTextColor(Color.parseColor("#1F2430"))
        refresh.textSize = 15f
        refresh.background = rounded(Color.parseColor("#E4E7EE"), 12)
        refresh.setOnClickListener { loadConfig() }
        val refreshParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(50)
        )
        refreshParams.topMargin = dp(12)
        content.addView(refresh, refreshParams)

        statusView = TextView(this)
        statusView.setTextColor(Color.parseColor("#6B7280"))
        statusView.textSize = 12f
        statusView.setPadding(0, dp(18), 0, 0)
        statusView.text = "جاري القراءة من السيرفر…"
        content.addView(statusView)

        rawView = TextView(this)
        rawView.setTextColor(Color.parseColor("#9AA0AC"))
        rawView.textSize = 10f
        rawView.setTypeface(Typeface.MONOSPACE)
        rawView.setPadding(0, dp(8), 0, 0)
        content.addView(rawView)

        root.addView(
            scroll,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
            )
        )

        setContentView(root)
    }

    private fun loadConfig() {
        statusView.text = "جاري القراءة من السيرفر…"
        pool.execute {
            var body: String? = null
            var failure: String? = null
            try {
                val connection = URL(CONFIG_URL).openConnection() as HttpURLConnection
                connection.connectTimeout = 15000
                connection.readTimeout = 15000
                connection.requestMethod = "GET"
                connection.setRequestProperty("Cache-Control", "no-cache")
                connection.setRequestProperty("Accept", "application/json")
                val code = connection.responseCode
                val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                val text = if (stream == null) "" else BufferedReader(
                    InputStreamReader(stream, Charsets.UTF_8)
                ).use { it.readText() }
                connection.disconnect()
                if (code in 200..299) body = text else failure = "HTTP $code $text"
            } catch (error: Exception) {
                failure = error.message ?: error.toString()
            }
            ui.post { applyConfig(body, failure) }
        }
    }

    private fun applyConfig(body: String?, failure: String?) {
        if (body == null) {
            statusView.text = "فشل الاتصال بالسيرفر: ${failure ?: "خطأ غير معروف"}"
            return
        }
        if (body.trim() == "null" || body.isBlank()) {
            statusView.text = "مفيش بيانات في /testapp/config — احفظ من لوحة التحكم الأول"
            rawView.text = body
            return
        }
        try {
            val config = JSONObject(body)
            val title = config.optString("title", "بدون عنوان")
            val message = config.optString("message", "")
            val showSection = config.optBoolean("showSection", false)
            val hex = config.optString("color", "#0B7A5B")

            accentColor = parseColor(hex) ?: accentColor

            titleView.text = title
            messageView.text = message
            header.setBackgroundColor(accentColor)
            actionButton.background = rounded(accentColor, 12)

            // الكلام فوق اللون يتظبط لوحده: أبيض على الغامق، غامق على الفاتح (زي الأصفر)
            val onAccent = if (isLight(accentColor)) Color.parseColor("#1B1B1B") else Color.WHITE
            titleView.setTextColor(onAccent)
            actionButton.setTextColor(onAccent)
            brandView.setTextColor(if (isLight(accentColor)) Color.parseColor("#661B1B1B") else Color.parseColor("#D9FFFFFF"))
            sectionView.visibility = if (showSection) View.VISIBLE else View.GONE

            val stamp = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
            statusView.text = "اتقرأ من السيرفر الساعة $stamp · اقفل التطبيق وافتحه تشوف أي تغيير"
            rawView.text = body
        } catch (error: Exception) {
            statusView.text = "وصلت بيانات بس مش مفهومة: ${error.message}"
            rawView.text = body
        }
    }

    private fun isLight(color: Int): Boolean {
        val r = Color.red(color) / 255.0
        val g = Color.green(color) / 255.0
        val b = Color.blue(color) / 255.0
        return (0.2126 * r + 0.7152 * g + 0.0722 * b) > 0.6
    }

    private fun parseColor(hex: String): Int? {
        val cleaned = hex.trim().let { if (it.startsWith("#")) it else "#$it" }
        return try {
            Color.parseColor(cleaned)
        } catch (error: Exception) {
            null
        }
    }
}
