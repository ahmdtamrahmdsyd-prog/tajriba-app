package com.mohmed.chat

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.google.firebase.messaging.FirebaseMessaging

class MainActivity : Activity() {

    private lateinit var me: UserRow
    private lateinit var chatsBox: LinearLayout
    private lateinit var searchResult: LinearLayout
    private lateinit var searchField: EditText
    private lateinit var banner: TextView
    private lateinit var emptyView: TextView
    private lateinit var meView: TextView
    private var loadedProfile = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.loadFonts(this)
        val uid = Store.uid()
        if (uid == null) {
            startActivity(Intent(this, AuthActivity::class.java))
            finish()
            return
        }
        buildUi()
        Store.myProfile { row ->
            if (row == null) return@myProfile
            me = row
            loadedProfile = true
            applyHeader()
            listenChats()
        }
        Store.listenConfig { cfg ->
            Store.cacheIcon(this, cfg["iconKey"])
            Store.saveWebUrl(this, cfg["webUrl"])
            Store.saveUi(this, cfg["ui"])
            if (Ui.applyConfig(cfg)) { recreate(); return@listenConfig }
            applyConfig(cfg)
        }
        askNotifications()
        syncToken()
    }

    private fun syncToken() {
        val uid = Store.uid() ?: return
        FirebaseMessaging.getInstance().token.addOnSuccessListener { t ->
            if (!t.isNullOrBlank()) Store.saveToken(uid, t)
        }
    }

    private fun askNotifications() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 100)
        }
    }

    private fun buildUi() {
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(Ui.bg)

        val header = LinearLayout(this)
        header.orientation = LinearLayout.HORIZONTAL
        header.gravity = Gravity.CENTER_VERTICAL
        header.setPadding(Ui.dp(this, 16), Ui.dp(this, 18), Ui.dp(this, 16), Ui.dp(this, 10))
        root.addView(header)

        val titles = LinearLayout(this)
        titles.orientation = LinearLayout.VERTICAL
        titles.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        header.addView(titles)

        val appName = Ui.tv(this, Ui.text("appName", "دردشة"), 22f, Ui.text, true)
        titles.addView(appName)
        meView = Ui.tv(this, "…", 12f, Ui.muted)
        titles.addView(meView)

        val out = Ui.ghostButton(this, "خروج")
        header.addView(out)
        out.setOnClickListener {
            Store.signOut()
            startActivity(Intent(this, AuthActivity::class.java))
            finish()
        }

        banner = Ui.tv(this, "", 12f, Color.WHITE, true)
        banner.visibility = View.GONE
        banner.gravity = Gravity.CENTER
        banner.background = Ui.gradient(Color.parseColor("#E11D48"), Color.parseColor("#9F1239"), 14, this)
        banner.setPadding(Ui.dp(this, 14), Ui.dp(this, 10), Ui.dp(this, 14), Ui.dp(this, 10))
        val blp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        )
        blp.setMargins(Ui.dp(this, 16), 0, Ui.dp(this, 16), Ui.dp(this, 8))
        banner.layoutParams = blp
        root.addView(banner)

        val searchRow = LinearLayout(this)
        searchRow.orientation = LinearLayout.HORIZONTAL
        searchRow.gravity = Gravity.CENTER_VERTICAL
        searchRow.setPadding(Ui.dp(this, 16), Ui.dp(this, 6), Ui.dp(this, 16), Ui.dp(this, 6))
        root.addView(searchRow)

        searchField = Ui.field(this, "دوّر باسم المستخدم")
        searchField.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        searchRow.addView(searchField)

        val find = Ui.primaryButton(this, "بحث")
        val flp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        flp.setMargins(Ui.dp(this, 8), 0, 0, 0)
        find.layoutParams = flp
        searchRow.addView(find)

        searchResult = LinearLayout(this)
        searchResult.orientation = LinearLayout.VERTICAL
        searchResult.setPadding(Ui.dp(this, 16), 0, Ui.dp(this, 16), Ui.dp(this, 6))
        root.addView(searchResult)

        val scroll = ScrollView(this)
        scroll.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
        )
        chatsBox = LinearLayout(this)
        chatsBox.orientation = LinearLayout.VERTICAL
        chatsBox.setPadding(Ui.dp(this, 12), Ui.dp(this, 6), Ui.dp(this, 12), Ui.dp(this, 24))
        scroll.addView(chatsBox)
        root.addView(scroll)

        emptyView = Ui.tv(this, Ui.text("emptyChats", "لسه مفيش محادثات، دوّر على صاحبك وابدأ"), 13f, Ui.muted)
        emptyView.gravity = Gravity.CENTER
        emptyView.setPadding(0, Ui.dp(this, 40), 0, 0)
        chatsBox.addView(emptyView)

        find.setOnClickListener { doSearch() }
        setContentView(root)
    }

    private fun applyHeader() {
        meView.text = me.name
    }

    private fun applyConfig(cfg: Map<String, Any?>) {
        val notice = cfg["notice"]?.toString()
        if (!notice.isNullOrBlank()) {
            banner.text = notice
            banner.visibility = View.VISIBLE
        } else {
            banner.visibility = View.GONE
        }

        val latest = (cfg["latestVersionCode"] as? Number)?.toInt() ?: 0
        val url = cfg["apkUrl"]?.toString()
        val myCode = try {
            val info = packageManager.getPackageInfo(packageName, 0)
            if (Build.VERSION.SDK_INT >= 28) info.longVersionCode.toInt() else info.versionCode
        } catch (e: Exception) {
            0
        }
        if (latest > 0 && myCode > 0 && latest > myCode && !url.isNullOrBlank()) {
            banner.text = "فيه تحديث جديد — دوس هنا"
            banner.visibility = View.VISIBLE
            banner.setOnClickListener {
                try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } catch (ignored: Exception) {}
            }
        }
    }

    private fun listenChats() {
        Store.listenChats(me.uid) { rows ->
            runOnUiThread {
                chatsBox.removeAllViews()
                if (rows.isEmpty()) {
                    chatsBox.addView(emptyView)
                    return@runOnUiThread
                }
                for (row in rows) chatsBox.addView(chatItem(row))
            }
        }
    }

    private fun chatItem(row: ChatRow): View {
        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.background = Ui.round(Color.parseColor("#0B1220"), 18, this, Ui.cardStroke, 1)
        card.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12))
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        )
        lp.setMargins(0, Ui.dp(this, 5), 0, Ui.dp(this, 5))
        card.layoutParams = lp

        card.addView(Ui.tv(this, row.peerName, 15f, Ui.text, true))
        card.addView(Ui.tv(this, row.lastText.ifBlank { "ابدأ الكلام" }, 12f, Ui.muted))
        card.setOnClickListener { openChat(row.id, row.peerUid, row.peerName) }
        return card
    }

    private fun doSearch() {
        val q = searchField.text.toString()
        searchResult.removeAllViews()
        Store.searchUser(q) { row, err ->
            runOnUiThread {
                if (err != null || row == null) {
                    val t = Ui.tv(this, err ?: "مفيش نتيجة", 12f, Ui.muted)
                    t.setPadding(0, Ui.dp(this, 8), 0, 0)
                    searchResult.addView(t)
                    return@runOnUiThread
                }
                val card = Ui.glassCard(this)
                card.addView(Ui.tv(this, row.name, 15f, Ui.text, true))
                card.addView(Ui.tv(this, "اضغط لبدء محادثة", 11f, Ui.muted))
                card.setOnClickListener {
                    if (!loadedProfile) return@setOnClickListener
                    Store.ensureChat(me, row) { chatId ->
                        runOnUiThread {
                            searchResult.removeAllViews()
                            openChat(chatId, row.uid, row.name)
                        }
                    }
                }
                searchResult.addView(card)
            }
        }
    }

    private fun openChat(chatId: String, peerUid: String, peerName: String) {
        val i = Intent(this, ChatActivity::class.java)
        i.putExtra("chat_id", chatId)
        i.putExtra("peer_uid", peerUid)
        i.putExtra("peer_name", peerName)
        startActivity(i)
    }
}
