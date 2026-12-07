package com.mohmed.chat

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView

/** أدوات الشكل: الألوان، الخط (Cairo)، الكروت الزجاجية، الفقاعات. */
object Ui {

    var bg: Int = Color.parseColor("#030712")
    var card: Int = Color.parseColor("#0B1220")
    var cardStroke: Int = Color.parseColor("#1E293B")
    var text: Int = Color.parseColor("#F3F4F6")
    var muted: Int = Color.parseColor("#94A3B8")
    var blue: Int = Color.parseColor("#2563EB")
    var blueDark: Int = Color.parseColor("#1D4ED8")
    var danger: Int = Color.parseColor("#E11D48")
    var peerBubble: Int = Color.parseColor("#0F172A")

    /** نصوص الواجهة اللي بتيجي من السيرفر. */
    var texts: Map<String, String> = emptyMap()

    fun text(key: String, fallback: String): String = texts[key] ?: fallback

    /** بياخد الألوان والنصوص من إعدادات السيرفر. بيرجع true لو فيه حاجة اتغيرت. */
    fun applyConfig(cfg: Map<String, Any?>): Boolean {
        val colors = cfg["colors"] as? Map<*, *> ?: emptyMap<Any?, Any?>()
        fun parse(key: String, cur: Int): Int {
            val v = colors[key]?.toString() ?: return cur
            return try { Color.parseColor(v) } catch (e: Exception) { cur }
        }
        val nb = parse("bg", bg)
        val nc = parse("card", card)
        val nt = parse("text", text)
        val nm = parse("muted", muted)
        val nbl = parse("me", blue)
        val nbd = parse("meEnd", blueDark)
        val np = parse("other", peerBubble)
        val rawTexts = cfg["texts"] as? Map<*, *> ?: emptyMap<Any?, Any?>()
        val ntx = rawTexts.entries.associate { it.key.toString() to (it.value?.toString() ?: "") }
        val changed = nb != bg || nc != card || nt != text || nm != muted ||
                nbl != blue || nbd != blueDark || np != peerBubble || ntx != texts
        bg = nb; card = nc; text = nt; muted = nm
        blue = nbl; blueDark = nbd; peerBubble = np; texts = ntx
        return changed
    }

    private var regular: Typeface? = null
    private var boldFace: Typeface? = null

    fun loadFonts(c: Context) {
        if (regular == null) {
            regular = try {
                Typeface.createFromAsset(c.assets, "fonts/Cairo-Regular.ttf")
            } catch (e: Exception) {
                Typeface.SANS_SERIF
            }
            boldFace = try {
                Typeface.createFromAsset(c.assets, "fonts/Cairo-Bold.ttf")
            } catch (e: Exception) {
                Typeface.DEFAULT_BOLD
            }
        }
    }

    fun dp(c: Context, v: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), c.resources.displayMetrics).toInt()

    fun tv(c: Context, s: CharSequence, size: Float = 14f, color: Int = text, bold: Boolean = false): TextView {
        loadFonts(c)
        val t = TextView(c)
        t.text = s
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
        t.setTextColor(color)
        t.typeface = if (bold) boldFace else regular
        t.setLineSpacing(dp(c, 2).toFloat(), 1f)
        return t
    }

    fun round(color: Int, radiusDp: Int, c: Context, strokeColor: Int = 0, strokeDp: Int = 0): GradientDrawable {
        val d = GradientDrawable()
        d.shape = GradientDrawable.RECTANGLE
        d.cornerRadius = dp(c, radiusDp).toFloat()
        d.setColor(color)
        if (strokeColor != 0 && strokeDp > 0) d.setStroke(dp(c, strokeDp), strokeColor)
        return d
    }

    fun gradient(c1: Int, c2: Int, radiusDp: Int, c: Context): GradientDrawable {
        val d = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(c1, c2))
        d.cornerRadius = dp(c, radiusDp).toFloat()
        return d
    }

    fun bubble(own: Boolean, c: Context): GradientDrawable {
        val d = if (own) gradient(Color.parseColor("#3B82F6"), Color.parseColor("#1D4ED8"), 18, c)
        else round(peerBubble, 18, c, Color.parseColor("#233044"), 1)
        d.cornerRadii = if (own)
            floatArrayOf(dp(c, 18).toFloat(), dp(c, 18).toFloat(), dp(c, 18).toFloat(), dp(c, 18).toFloat(),
                dp(c, 4).toFloat(), dp(c, 4).toFloat(), dp(c, 18).toFloat(), dp(c, 18).toFloat())
        else
            floatArrayOf(dp(c, 18).toFloat(), dp(c, 18).toFloat(), dp(c, 18).toFloat(), dp(c, 18).toFloat(),
                dp(c, 18).toFloat(), dp(c, 18).toFloat(), dp(c, 4).toFloat(), dp(c, 4).toFloat())
        return d
    }

    fun field(c: Context, hint: String, password: Boolean = false): EditText {
        loadFonts(c)
        val e = EditText(c)
        e.hint = hint
        e.setTextColor(text)
        e.setHintTextColor(muted)
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        e.typeface = regular
        e.background = round(Color.parseColor("#0B1220"), 16, c, cardStroke, 1)
        e.setPadding(dp(c, 16), dp(c, 14), dp(c, 16), dp(c, 14))
        e.inputType = if (password)
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        else InputType.TYPE_CLASS_TEXT
        return e
    }

    fun primaryButton(c: Context, label: String): TextView {
        loadFonts(c)
        val b = TextView(c)
        b.text = label
        b.gravity = Gravity.CENTER
        b.setTextColor(Color.WHITE)
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        b.typeface = boldFace
        b.background = gradient(Color.parseColor("#3B82F6"), blueDark, 16, c)
        b.setPadding(dp(c, 18), dp(c, 15), dp(c, 18), dp(c, 15))
        b.isClickable = true
        return b
    }

    fun ghostButton(c: Context, label: String): TextView {
        loadFonts(c)
        val b = TextView(c)
        b.text = label
        b.gravity = Gravity.CENTER
        b.setTextColor(text)
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        b.typeface = boldFace
        b.background = round(Color.parseColor("#0B1220"), 14, c, cardStroke, 1)
        b.setPadding(dp(c, 14), dp(c, 12), dp(c, 14), dp(c, 12))
        b.isClickable = true
        return b
    }

    fun glassCard(c: Context): LinearLayout {
        val l = LinearLayout(c)
        l.orientation = LinearLayout.VERTICAL
        l.background = round(Color.parseColor("#0B1220"), 24, c, cardStroke, 1)
        l.setPadding(dp(c, 20), dp(c, 20), dp(c, 20), dp(c, 20))
        return l
    }

    fun space(c: Context, h: Int): View {
        val v = View(c)
        v.layoutParams = LinearLayout.LayoutParams(1, dp(c, h))
        return v
    }
}
