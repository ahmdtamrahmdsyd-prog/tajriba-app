package com.mohmed.chat

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.FrameLayout
import com.mohmed.chat.nativeui.ChatListScreen
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * الهيكل النيتف: بيفتح على قايمة المحادثات النيتف بنفس تصميمها المعتمد،
 * من غير أي إضافات في الشكل. البيانات من فايربيز نفسه (نفس الحساب ونفس المحادثات).
 *
 * اللى لسه على الصفحه: المحادثه نفسها، الحالات، البروفايل، والمكالمات —
 * كلهم بيفتحوا الصفحة زي دلوقتي لحد ما يتنقلوا واحد واحد.
 */
class NativeShellActivity : Activity() {

    private lateinit var content: FrameLayout
    private var alive = true
    private var me: UserRow? = null
    private var chats: List<ChatRow> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.loadFonts(this)
        if (Store.uid() == null) {
            startActivity(Intent(this, AuthActivity::class.java))
            finish()
            return
        }
        content = FrameLayout(this)
        content.setBackgroundColor(0xFF030712.toInt())
        setContentView(content)
        Store.myProfile { row ->
            if (!alive) return@myProfile
            me = row
            render()
        }
        Store.listenChats(Store.uid() ?: "") { list ->
            if (!alive) return@listenChats
            chats = list
            render()
        }
    }

    override fun onDestroy() {
        alive = false
        super.onDestroy()
    }

    private fun render() {
        if (!alive) return
        content.removeAllViews()
        content.addView(chatsView())
    }

    private fun chatsView(): View {
        val rows = chats.map { c ->
            ChatListScreen.Row(
                name = c.peerName.ifBlank { "@" + c.peerUid.take(6) },
                last = c.lastText,
                time = clock(c.lastTs),
                unread = 0,
                online = false,
                avatar = null
            )
        }
        val m = ChatListScreen.Model(
            meName = me?.name?.ifBlank { me?.username ?: "" } ?: "",
            meInitial = (me?.name?.firstOrNull() ?: 'U').toString(),
            status = "متصل الآن",
            rows = rows
        )
        return ChatListScreen.build(this, m, ChatListScreen.Handlers(
            onRow = { i -> openChat(chats.getOrNull(i)) },
            onNewChat = { openPage() },
            onProfile = { openPage() },
            onSearch = { openPage() },
            onMyStory = { openPage() }
        ))
    }

    /** لحد ما شاشة المحادثه النيتف تخلص: بنفتح الصفحة على نفس المحادثه. */
    private fun openChat(c: ChatRow?) {
        if (c == null) return
        val i = Intent(this, WebUiActivity::class.java)
        i.putExtra("chat_id", c.id)
        i.putExtra("peer_uid", c.peerUid)
        i.putExtra("peer_name", c.peerName)
        startActivity(i)
    }

    private fun openPage() {
        startActivity(Intent(this, WebUiActivity::class.java))
    }

    private fun clock(ts: Long): String {
        if (ts <= 0L) return ""
        val sameDay = System.currentTimeMillis() - ts < 24 * 60 * 60 * 1000L
        val f = if (sameDay) SimpleDateFormat("HH:mm", Locale.US) else SimpleDateFormat("dd/MM", Locale.US)
        return f.format(Date(ts))
    }
}
