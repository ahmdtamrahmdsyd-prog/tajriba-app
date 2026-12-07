package com.mohmed.chat

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class ChatActivity : Activity() {

    private var chatId: String = ""
    private var peerUid: String = ""
    private var peerName: String = ""

    private lateinit var listBox: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var input: EditText
    private var me: UserRow? = null
    private var lastCount = -1

    private val toolbarButtons = ArrayList<String>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.loadFonts(this)
        readIntent(intent)
        if (chatId.isEmpty()) { finish(); return }
        buildUi()
        Store.myProfile { row -> me = row }
        listen()
        Store.listenConfig { cfg ->
            val list = cfg["chatToolbar"] as? List<*>
            if (list != null) {
                toolbarButtons.clear()
                for (x in list) if (x != null) toolbarButtons.add(x.toString())
                runOnUiThread { rebuildToolbar() }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readIntent(intent)
        if (chatId.isNotEmpty()) {
            titleView.text = peerName
            listen()
        }
    }

    private fun readIntent(i: Intent?) {
        if (i == null) return
        val c = i.getStringExtra("chat_id")
        if (!c.isNullOrBlank()) {
            chatId = c
            peerUid = i.getStringExtra("peer_uid") ?: ""
            peerName = i.getStringExtra("peer_name") ?: "محادثة"
        }
    }

    private lateinit var titleView: TextView
    private lateinit var toolbar: LinearLayout
    private lateinit var toolbarHolder: LinearLayout

    private fun buildUi() {
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(Ui.bg)

        val header = LinearLayout(this)
        header.orientation = LinearLayout.HORIZONTAL
        header.gravity = Gravity.CENTER_VERTICAL
        header.setPadding(Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 10))
        root.addView(header)

        val back = Ui.ghostButton(this, "رجوع")
        header.addView(back)
        back.setOnClickListener { finish() }

        titleView = Ui.tv(this, peerName, 17f, Ui.text, true)
        titleView.gravity = Gravity.CENTER
        titleView.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        header.addView(titleView)

        scroll = ScrollView(this)
        scroll.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        listBox = LinearLayout(this)
        listBox.orientation = LinearLayout.VERTICAL
        listBox.setPadding(Ui.dp(this, 12), Ui.dp(this, 6), Ui.dp(this, 12), Ui.dp(this, 12))
        scroll.addView(listBox)
        root.addView(scroll)

        toolbarHolder = LinearLayout(this)
        toolbarHolder.orientation = LinearLayout.VERTICAL
        root.addView(toolbarHolder)

        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 14))
        root.addView(row)

        input = Ui.field(this, Ui.text("sendHint", "اكتب رسالة"))
        input.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        row.addView(input)

        val send = Ui.primaryButton(this, "إرسال")
        val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        lp.setMargins(Ui.dp(this, 8), 0, 0, 0)
        send.layoutParams = lp
        row.addView(send)
        send.setOnClickListener { doSend() }

        rebuildToolbar()
        setContentView(root)
    }

    private fun rebuildToolbar() {
        toolbarHolder.removeAllViews()
        val ids = if (toolbarButtons.isEmpty()) listOf("camera", "mic", "location") else toolbarButtons
        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.gravity = Gravity.CENTER_VERTICAL
        bar.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 12), Ui.dp(this, 4))
        for (id in ids) {
            val label = when (id) {
                "camera" -> "📷 كاميرا"
                "mic" -> "🎤 صوت"
                "location" -> "📍 مكان"
                "gallery" -> "🖼 صور"
                else -> id
            }
            val b = Ui.ghostButton(this, label)
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
            )
            lp.setMargins(0, 0, Ui.dp(this, 8), 0)
            b.layoutParams = lp
            b.setOnClickListener { onToolbar(id) }
            bar.addView(b)
        }
        toolbarHolder.addView(bar)
    }

    private fun onToolbar(id: String) {
        val perm = when (id) {
            "camera" -> Manifest.permission.CAMERA
            "mic" -> Manifest.permission.RECORD_AUDIO
            "location" -> Manifest.permission.ACCESS_FINE_LOCATION
            "gallery" -> if (android.os.Build.VERSION.SDK_INT >= 33)
                Manifest.permission.READ_MEDIA_IMAGES else Manifest.permission.READ_EXTERNAL_STORAGE
            else -> null
        }
        if (perm == null) return
        if (checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, "الإذن تمام — الإرسال نفسه في التحديث الجاي", Toast.LENGTH_SHORT).show()
        } else {
            requestPermissions(arrayOf(perm), 200)
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 200) {
            val ok = grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED
            Toast.makeText(
                this,
                if (ok) "تمام، الإرسال هيشتغل في التحديث الجاي" else "من غير الإذن مش هقدر أستخدمها",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    private fun listen() {
        Store.listenMessages(chatId) { list ->
            runOnUiThread { render(list) }
        }
    }

    private fun render(list: List<Map<String, Any?>>) {
        listBox.removeAllViews()
        val myUid = Store.uid()
        for (m in list) {
            val from = m["from"]?.toString() ?: ""
            val text = m["text"]?.toString() ?: ""
            val own = from == myUid
            val bubble = TextView(this)
            bubble.text = text
            bubble.setTextColor(Color.WHITE)
            bubble.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 14f)
            bubble.setPadding(Ui.dp(this, 14), Ui.dp(this, 10), Ui.dp(this, 14), Ui.dp(this, 10))
            bubble.background = Ui.bubble(own, this)
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
            )
            lp.gravity = if (own) Gravity.END else Gravity.START
            lp.setMargins(0, Ui.dp(this, 3), 0, Ui.dp(this, 3))
            lp.leftMargin = if (own) Ui.dp(this, 48) else 0
            lp.rightMargin = if (own) 0 else Ui.dp(this, 48)
            bubble.layoutParams = lp
            listBox.addView(bubble)
        }
        if (list.size != lastCount) {
            lastCount = list.size
            scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
        }
    }

    private fun doSend() {
        val text = input.text.toString().trim()
        if (text.isEmpty()) return
        val myUid = Store.uid() ?: return
        input.setText("")
        Store.send(chatId, myUid, text) { err ->
            if (err != null) runOnUiThread { Toast.makeText(this, err, Toast.LENGTH_SHORT).show() }
        }
        val profile = me
        if (profile != null && peerUid.isNotEmpty()) {
            Push.notifyPeer(this, peerUid, chatId, myUid, profile.name, profile.avatar, text)
        }
    }
}
