package com.smarcalc.not

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.EditText
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.smarcalc.not.data.Contact
import com.smarcalc.not.data.CallLog
import com.smarcalc.not.data.Store
import com.smarcalc.not.databinding.ActivityChatListBinding
import com.smarcalc.not.net.ChatClient
import com.smarcalc.not.net.UpdateManager
import com.smarcalc.not.util.Dialogs
import com.smarcalc.not.util.Fmt
import com.smarcalc.not.util.Notifier
import com.smarcalc.not.util.Nav
import com.smarcalc.not.util.StickerStore
import com.smarcalc.not.util.Ui
import org.json.JSONObject

class ChatListActivity : BaseActivity() {

    private lateinit var b: ActivityChatListBinding
    private val adapter = ConversationAdapter { openChat(it) }
    private val statusAdapter = StatusAdapter()
    private val callAdapter = CallAdapter { log ->
        Nav.open(
            this,
            Intent(this, CallActivity::class.java)
                .putExtra(CallActivity.EXTRA_MODE, "outgoing")
                .putExtra(CallActivity.EXTRA_PHONE, log.phone)
                .putExtra(CallActivity.EXTRA_NAME, log.name.ifBlank { log.phone })
                .putExtra(CallActivity.EXTRA_AUDIO_ONLY, !log.video)
        )
    }
    private var tab = 0
    private var query = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityChatListBinding.inflate(layoutInflater)
        setContentView(b.root)
        Store.init(this)
        Ui.applyChat(this, b.root)

        b.recycler.layoutManager = LinearLayoutManager(this)
        b.recycler.adapter = adapter
        b.recycler.addItemDecoration(SimpleDivider(this))
        b.updatesRecycler.layoutManager = LinearLayoutManager(this)
        b.updatesRecycler.adapter = statusAdapter
        b.callsRecycler.layoutManager = LinearLayoutManager(this)
        b.callsRecycler.adapter = callAdapter
        b.rowCallLink.setOnClickListener {
            Toast.makeText(this, "Link panggilan segera hadir", Toast.LENGTH_SHORT).show()
        }
        b.avatarHeader.text = Fmt.initial(Store.userName.ifBlank { Store.phone.ifBlank { "S" } })

        b.fab.setOnClickListener { Nav.open(this, Intent(this, NewChatActivity::class.java)) }
        b.avatarHeader.setOnClickListener { Nav.open(this, Intent(this, SettingsActivity::class.java)) }
        b.btnSearch.setOnClickListener { Nav.open(this, Intent(this, SearchActivity::class.java)) }
        b.btnCamera.setOnClickListener {
            Toast.makeText(this, "Kamera cepat segera hadir", Toast.LENGTH_SHORT).show()
        }
        b.statusRow.setOnClickListener {
            Toast.makeText(this, "Status segera hadir", Toast.LENGTH_SHORT).show()
        }

        b.navChats.setOnClickListener { selectTab(0) }
        b.navUpdates.setOnClickListener { selectTab(1) }
        b.navCommunities.setOnClickListener { selectTab(2) }
        b.navCalls.setOnClickListener { selectTab(3) }
        selectTab(0)
    }

    override fun onResume() {
        super.onResume()
        Store.purgeExpired()
        Ui.applyChat(this, b.root)
        b.avatarHeader.text = Fmt.initial(Store.userName.ifBlank { Store.phone.ifBlank { "S" } })
        refresh()
        ChatClient.listener = ::onEvent
        ChatClient.connect(Store.serverUrl, Store.phone, Store.userName)
        syncAccount()
        UpdateManager.autoCheck(this)
    }

    override fun onPause() {
        super.onPause()
        ChatClient.listener = null
    }

    private fun selectTab(index: Int) {
        tab = index
        b.chatsPage.visibility = if (index == 0) View.VISIBLE else View.GONE
        b.updatesPage.visibility = if (index == 1) View.VISIBLE else View.GONE
        b.callsPage.visibility = if (index == 3) View.VISIBLE else View.GONE
        b.tvPlaceholder.visibility = if (index == 2) View.VISIBLE else View.GONE
        b.fab.visibility = if (index == 0) View.VISIBLE else View.GONE
        b.tvPlaceholder.text = "Belum ada komunitas"
        refresh()
        if (index == 3) Store.markCallsSeen()
        val icons = listOf(b.navChatsIcon, b.navUpdatesIcon, b.navCommunitiesIcon, b.navCallsIcon)
        val labels = listOf(b.navChatsLabel, b.navUpdatesLabel, b.navCommunitiesLabel, b.navCallsLabel)
        val on = 0xFF25D366.toInt()
        val off = 0xFF8696A0.toInt()
        icons.forEachIndexed { i, icon ->
            val c = if (i == index) on else off
            icon.setColorFilter(c)
            labels[i].setTextColor(c)
        }
    }

    private fun refresh() {
        val all = Store.sortedContacts()
        val items = if (query.isBlank()) all else all.filter {
            it.name.contains(query, true) || it.phone.contains(query)
        }
        adapter.submit(items)
        b.tvEmpty.visibility = if (items.isEmpty() && tab == 0) View.VISIBLE else View.GONE
        statusAdapter.submit(all)
        val logs = Store.callLogs()
        callAdapter.submit(logs)
        b.tvNoCalls.visibility = if (logs.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun openChat(c: Contact) {
        Store.markRead(c.id)
        Nav.open(
            this,
            Intent(this, ConversationActivity::class.java)
                .putExtra(ConversationActivity.EXTRA_CONTACT_ID, c.id)
        )
    }

    /** Setelah login ulang / instal ulang: ambil daftar teman & pesan dari server. */
    private fun syncAccount() {
        if (!Store.pendingSync || Store.phone.isBlank()) return
        Store.pendingSync = false
        Store.save()
        ChatClient.fetchFriends(Store.phone) { friends ->
            for (f in friends) {
                val phone = f.optString("phone")
                if (phone.isNotBlank()) Store.addContact(f.optString("name", phone), phone)
            }
            runOnUiThread { refresh() }
            for (f in friends) {
                val phone = f.optString("phone")
                if (phone.isBlank()) continue
                ChatClient.fetchMessages(Store.phone, phone) { arr ->
                    val contact = Store.contactByPhone(phone) ?: return@fetchMessages
                    for (i in 0 until arr.length()) {
                        val m = arr.optJSONObject(i) ?: continue
                        val id = m.optString("id")
                        if (id.isBlank() || Store.messageExists(id)) continue
                        val fromMe = m.optString("from") == Store.phone
                        val type = m.optString("type", "text")
                        var path = ""
                        if (type == "sticker") {
                            path = StickerStore.saveBase64(this, m.optString("data"))?.absolutePath ?: continue
                        }
                        Store.addMessage(
                            contact.id,
                            if (type == "sticker") "" else m.optString("text"),
                            fromMe,
                            m.optLong("ts", System.currentTimeMillis()),
                            markUnread = false,
                            type = type,
                            mediaPath = path,
                            ttlMs = m.optLong("ttl"),
                            viewLimit = m.optInt("viewLimit"),
                            id = id,
                            edited = m.optBoolean("edited"),
                            editedAt = m.optLong("editedAt"),
                            replyId = m.optString("replyId"),
                            replyFrom = m.optString("replyFrom"),
                            replyText = m.optString("replyText"),
                            replyType = m.optString("replyType", "text")
                        )
                    }
                    runOnUiThread { refresh() }
                }
            }
        }
    }

    private fun onEvent(type: String, data: JSONObject) {
        when (type) {
            "message" -> {
                val m = data.optJSONObject("message") ?: return
                val from = m.optString("from")
                val sid = m.optString("id")
                val clientId = m.optString("clientId")
                if (from == Store.phone) {
                    if (clientId.isNotEmpty() && sid.isNotEmpty()) {
                        Store.applyServerId(clientId, sid)
                        refresh()
                    }
                    return
                }
                if (from.isBlank()) return
                val contact = Store.contactByPhone(from) ?: Store.addContact(from, from)
                val sticker = m.optString("type") == "sticker"
                var path = ""
                if (sticker) {
                    path = StickerStore.saveBase64(this, m.optString("data"))?.absolutePath ?: return
                }
                Store.addMessage(
                    contact.id,
                    if (sticker) "" else m.optString("text"),
                    fromMe = false,
                    ts = m.optLong("ts", System.currentTimeMillis()),
                    markUnread = true,
                    type = if (sticker) "sticker" else "text",
                    mediaPath = path,
                    ttlMs = m.optLong("ttl"),
                    viewLimit = m.optInt("viewLimit"),
                    id = sid,
                    edited = m.optBoolean("edited"),
                    editedAt = m.optLong("editedAt"),
                    replyId = m.optString("replyId"),
                    replyFrom = m.optString("replyFrom"),
                    replyText = m.optString("replyText"),
                    replyType = m.optString("replyType", "text")
                )
                Notifier.postCoded(
                    this,
                    "P. ${Fmt.initialsOf(contact.name)} = ${Store.unreadCount(contact.id)}",
                    contact.id
                )
                refresh()
            }
            "message-deleted" -> {
                if (Store.deleteMessage(data.optString("id"))) refresh()
            }
            "message-viewed" -> {
                if (Store.setViewsLeft(data.optString("id"), data.optInt("viewsLeft", 0))) refresh()
            }
            "call-offer" -> {
                val from = data.optString("from")
                if (from.isBlank()) return
                val contact = Store.contactByPhone(from) ?: Store.addContact(from, from)
                Notifier.postCallCover(this, from)
                startActivity(
                    Intent(this, CallActivity::class.java)
                        .putExtra(CallActivity.EXTRA_MODE, "incoming")
                        .putExtra(CallActivity.EXTRA_PHONE, from)
                        .putExtra(CallActivity.EXTRA_NAME, contact.name)
                        .putExtra(CallActivity.EXTRA_AUDIO_ONLY, !data.optBoolean("video", true))
                        .putExtra(CallActivity.EXTRA_OFFER, data.optJSONObject("offer")?.toString() ?: "")
                )
            }
        }
    }

    private inner class StatusAdapter : RecyclerView.Adapter<StatusAdapter.VH>() {

        private var items: List<Contact> = emptyList()

        fun submit(list: List<Contact>) {
            items = list
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: android.view.ViewGroup, viewType: Int): VH =
            VH(layoutInflater.inflate(R.layout.item_status, parent, false))

        override fun getItemCount(): Int = items.size

        override fun onBindViewHolder(holder: VH, position: Int) {
            val c = items[position]
            holder.avatar.text = Fmt.initial(c.name)
            holder.name.text = c.name
            val last = Store.lastMessage(c.id)
            holder.sub.text = last?.let { Fmt.time(it.ts) } ?: "Baru saja"
            holder.itemView.setOnClickListener {
                Toast.makeText(this@ChatListActivity, "Status segera hadir", Toast.LENGTH_SHORT).show()
            }
        }

        inner class VH(v: View) : RecyclerView.ViewHolder(v) {
            val avatar: TextView = v.findViewById(R.id.avatar)
            val name: TextView = v.findViewById(R.id.tvName)
            val sub: TextView = v.findViewById(R.id.tvSub)
        }
    }

    private inner class CallAdapter(
        private val onClick: (CallLog) -> Unit
    ) : RecyclerView.Adapter<CallAdapter.VH>() {

        private var items: List<CallLog> = emptyList()

        fun submit(list: List<CallLog>) {
            items = list
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: android.view.ViewGroup, viewType: Int): VH =
            VH(layoutInflater.inflate(R.layout.item_call, parent, false))

        override fun getItemCount(): Int = items.size

        override fun onBindViewHolder(holder: VH, position: Int) {
            val log = items[position]
            val missed = log.direction == "missed"
            holder.avatar.text = Fmt.initial(log.name.ifBlank { log.phone })
            holder.name.text = log.name.ifBlank { log.phone }
            holder.name.setTextColor(if (missed) 0xFFE53935.toInt() else 0xFFE9EDEF.toInt())
            holder.arrow.text = if (log.direction == "out") "↗" else "↙"
            holder.arrow.setTextColor(if (missed) 0xFFE53935.toInt() else 0xFF25D366.toInt())
            val dur = if (log.durSec > 0) {
                " · " + (log.durSec / 60) + ":" + String.format("%02d", log.durSec % 60)
            } else {
                ""
            }
            holder.sub.text = Fmt.callTime(log.ts) + dur
            holder.sub.setTextColor(if (missed) 0xFFE53935.toInt() else 0xFF8696A0.toInt())
            holder.video.setColorFilter(0xFF25D366.toInt())
            holder.itemView.setOnClickListener { onClick(log) }
        }

        inner class VH(v: View) : RecyclerView.ViewHolder(v) {
            val avatar: TextView = v.findViewById(R.id.avatar)
            val name: TextView = v.findViewById(R.id.tvName)
            val arrow: TextView = v.findViewById(R.id.tvArrow)
            val sub: TextView = v.findViewById(R.id.tvSub)
            val video: android.widget.ImageView = v.findViewById(R.id.ivVideo)
        }
    }

    private class SimpleDivider(ctx: android.content.Context) : RecyclerView.ItemDecoration() {
        private val density = ctx.resources.displayMetrics.density
        private val paint = android.graphics.Paint().apply { strokeWidth = 1f }

        override fun onDrawOver(c: android.graphics.Canvas, parent: RecyclerView, state: RecyclerView.State) {
            paint.color = if (Store.theme.dark) 0x1FFFFFFF else 0x1F000000
            val left = 84f * density
            for (i in 0 until parent.childCount) {
                val child = parent.getChildAt(i)
                c.drawLine(left, child.bottom.toFloat(), parent.width.toFloat(), child.bottom.toFloat(), paint)
            }
        }
    }

    private inner class ConversationAdapter(
        private val onClick: (Contact) -> Unit
    ) : RecyclerView.Adapter<ConversationAdapter.VH>() {

        private var items: List<Contact> = emptyList()

        fun submit(list: List<Contact>) {
            items = list
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: android.view.ViewGroup, viewType: Int): VH {
            val v = layoutInflater.inflate(R.layout.item_conversation, parent, false)
            return VH(v)
        }

        override fun getItemCount(): Int = items.size

        override fun onBindViewHolder(holder: VH, position: Int) {
            val t = Store.theme
            val c = items[position]
            val last = Store.lastMessage(c.id)
            holder.root.setBackgroundColor(t.chatBg)
            holder.avatar.background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setColor(t.accent)
            }
            holder.avatar.setTextColor(0xFFFFFFFF.toInt())
            holder.name.setTextColor(t.textPrimary)
            holder.last.setTextColor(t.textSecondary)
            holder.avatar.text = Fmt.initial(c.name)
            holder.name.text = c.name
            holder.last.text = when {
                last == null -> if (c.phone.isBlank()) "Chat pribadi" else c.phone
                last.type == "sticker" -> (if (last.fromMe) "Anda: " else "") + "🖼 Stiker"
                last.fromMe -> "Anda: ${last.text}"
                else -> last.text
            }
            val unread = Store.unreadCount(c.id)
            holder.time.text = last?.let { Fmt.time(it.ts) } ?: ""
            holder.time.setTextColor(if (unread > 0) 0xFF25D366.toInt() else t.textSecondary)
            holder.unread.visibility = if (unread > 0) View.VISIBLE else View.GONE
            holder.unread.text = if (unread > 9) "9+" else unread.toString()
            holder.root.setOnClickListener { onClick(c) }
        }

        inner class VH(v: View) : RecyclerView.ViewHolder(v) {
            val root: View = v
            val avatar: TextView = v.findViewById(R.id.avatar)
            val name: TextView = v.findViewById(R.id.tvName)
            val last: TextView = v.findViewById(R.id.tvLast)
            val time: TextView = v.findViewById(R.id.tvTime)
            val unread: TextView = v.findViewById(R.id.tvUnread)
        }
    }
}
