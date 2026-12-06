package com.smarcalc.not.data

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class Contact(
    val id: String,
    val name: String,
    val phone: String
)

data class Message(
    val id: String,
    val contactId: String,
    val text: String,
    val fromMe: Boolean,
    val ts: Long,
    val status: String = "sent",
    val type: String = "text",
    val mediaPath: String = "",
    val ttlMs: Long = 0L,
    val viewLimit: Int = 0,
    val viewsLeft: Int = 0,
    val edited: Boolean = false,
    val editedAt: Long = 0,
    val replyId: String = "",
    val replyFrom: String = "",
    val replyText: String = "",
    val replyType: String = "text"
)

data class CallLog(
    val phone: String,
    val name: String,
    val ts: Long,
    val direction: String, // out | in | missed
    val durSec: Long,
    val video: Boolean = true
)

data class ChatTheme(
    val id: String,
    val label: String,
    val header: Int,
    val accent: Int,
    val chatBg: Int,
    val bubbleIn: Int,
    val bubbleOut: Int,
    val textPrimary: Int,
    val textSecondary: Int,
    val inputBar: Int,
    val inputBg: Int,
    val inputText: Int,
    val dark: Boolean
)

object Themes {
    val ALL = listOf(
        ChatTheme(
            "green", "Hijau (WhatsApp)",
            0xFF075E54.toInt(), 0xFF128C7E.toInt(), 0xFFECE5DD.toInt(),
            0xFFFFFFFF.toInt(), 0xFFDCF8C6.toInt(),
            0xFF111B21.toInt(), 0xFF667781.toInt(),
            0xFFF0F0F0.toInt(), 0xFFFFFFFF.toInt(), 0xFF111B21.toInt(), false
        ),
        ChatTheme(
            "dark", "Gelap",
            0xFF1F2C34.toInt(), 0xFF25D366.toInt(), 0xFF0B141A.toInt(),
            0xFF202C33.toInt(), 0xFF005C4B.toInt(),
            0xFFE9EDEF.toInt(), 0xFF8696A0.toInt(),
            0xFF1F2C34.toInt(), 0xFF2A3942.toInt(), 0xFFE9EDEF.toInt(), true
        ),
        ChatTheme(
            "blue", "Biru",
            0xFF0B3D5C.toInt(), 0xFF1479A8.toInt(), 0xFFDCEBF7.toInt(),
            0xFFFFFFFF.toInt(), 0xFFCDE7FF.toInt(),
            0xFF102A3A.toInt(), 0xFF5C7180.toInt(),
            0xFFE3F0FA.toInt(), 0xFFFFFFFF.toInt(), 0xFF102A3A.toInt(), false
        ),
        ChatTheme(
            "purple", "Ungu",
            0xFF3E1F5C.toInt(), 0xFF7B3FA0.toInt(), 0xFFEFE6F7.toInt(),
            0xFFFFFFFF.toInt(), 0xFFE4D1F5.toInt(),
            0xFF2A1838.toInt(), 0xFF6E5C80.toInt(),
            0xFFE9DFF3.toInt(), 0xFFFFFFFF.toInt(), 0xFF2A1838.toInt(), false
        ),
        ChatTheme(
            "sunset", "Senja",
            0xFF6D2E1E.toInt(), 0xFFC25B3A.toInt(), 0xFFFFF1E5.toInt(),
            0xFFFFFFFF.toInt(), 0xFFFFDCC7.toInt(),
            0xFF3A1F16.toInt(), 0xFF87675C.toInt(),
            0xFFFDE7D8.toInt(), 0xFFFFFFFF.toInt(), 0xFF3A1F16.toInt(), false
        )
    )

    fun byId(id: String): ChatTheme = ALL.firstOrNull { it.id == id } ?: ALL[0]
}

object Store {

    const val DEFAULT_SERVER = "https://samrtcalc.alwaysdata.net"

    private const val PREFS = "smartcalc_state"
    private lateinit var prefs: SharedPreferences
    private var loaded = false

    var pin: String = "1234"
    var userName: String = ""
    var phone: String = ""
    var serverUrl: String = DEFAULT_SERVER
    var onboarded: Boolean = false
    var pinHash: String = ""
    var passHash: String = ""
    var accountToken: String = ""
    var pendingSync: Boolean = false
    var lastCallSeenTs: Long = 0L
    var themeId: String = "dark"
    var secretTtlMs: Long = 0L
    var viewLimit: Int = 0

    private val contacts = mutableListOf<Contact>()
    private val messages = mutableMapOf<String, MutableList<Message>>()
    private val unread = mutableMapOf<String, Int>()
    private val chatTtl = mutableMapOf<String, Long>()
    private val chatView = mutableMapOf<String, Int>()
    private val callLogs = mutableListOf<CallLog>()

    fun init(ctx: Context) {
        if (loaded) return
        prefs = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        load()
        loaded = true
        if (contacts.isEmpty()) seed()
    }

    val theme: ChatTheme get() = Themes.byId(themeId)

    private fun load() {
        val raw = prefs.getString("state", null) ?: return
        try {
            val root = JSONObject(raw)
            pin = root.optString("pin", "1234")
            userName = root.optString("userName", "")
            phone = root.optString("phone", "")
            serverUrl = root.optString("serverUrl", serverUrl)
            onboarded = root.optBoolean("onboarded", false)
            pinHash = root.optString("pinHash", "")
            passHash = root.optString("passHash", "")
            accountToken = root.optString("accountToken", "")
            pendingSync = root.optBoolean("pendingSync", false)
            lastCallSeenTs = root.optLong("callSeen", 0L)
            // Migrasi dari server lama (kilvrelay:3010 -> domain publik baru).
            if (serverUrl.startsWith("http://kilvrelay")) {
                serverUrl = DEFAULT_SERVER
            }
            themeId = root.optString("theme", "dark")
            secretTtlMs = root.optLong("ttl", 0L)
            viewLimit = root.optInt("viewLimit", 0)
            val cs = root.optJSONArray("contacts") ?: JSONArray()
            for (i in 0 until cs.length()) {
                val o = cs.getJSONObject(i)
                contacts.add(Contact(o.getString("id"), o.getString("name"), o.optString("phone", "")))
            }
            val ms = root.optJSONObject("messages") ?: JSONObject()
            for (key in ms.keys()) {
                val arr = ms.optJSONArray(key) ?: continue
                val list = mutableListOf<Message>()
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    list.add(messageFromJson(key, o))
                }
                messages[key] = list
            }
            val us = root.optJSONObject("unread") ?: JSONObject()
            for (key in us.keys()) unread[key] = us.optInt(key, 0)
            val ts = root.optJSONObject("chatTtl") ?: JSONObject()
            for (key in ts.keys()) chatTtl[key] = ts.optLong(key, 0L)
            val vs = root.optJSONObject("chatView") ?: JSONObject()
            for (key in vs.keys()) chatView[key] = vs.optInt(key, 0)
            val cls = root.optJSONArray("callLogs") ?: JSONArray()
            for (i in 0 until cls.length()) {
                val o = cls.optJSONObject(i) ?: continue
                callLogs.add(
                    CallLog(
                        o.optString("p", ""),
                        o.optString("n", ""),
                        o.optLong("ts", 0L),
                        o.optString("d", "out"),
                        o.optLong("dur", 0L),
                        o.optBoolean("v", true)
                    )
                )
            }
        } catch (_: Exception) {
            // data rusak -> mulai bersih
        }
    }

    private fun messageFromJson(contactId: String, o: JSONObject) = Message(
        id = o.optString("id", UUID.randomUUID().toString()),
        contactId = contactId,
        text = o.optString("text", ""),
        fromMe = o.optBoolean("fromMe", false),
        ts = o.optLong("ts", 0L),
        status = o.optString("status", "sent"),
        type = o.optString("type", "text"),
        mediaPath = o.optString("mediaPath", ""),
        ttlMs = o.optLong("ttlMs", 0L),
        viewLimit = o.optInt("viewLimit", 0),
        viewsLeft = o.optInt("viewsLeft", 0),
        edited = o.optBoolean("edited", false),
        editedAt = o.optLong("editedAt", 0L),
        replyId = o.optString("replyId", ""),
        replyFrom = o.optString("replyFrom", ""),
        replyText = o.optString("replyText", ""),
        replyType = o.optString("type2", "")
            .ifBlank { o.optString("replyType", "text") }
    )

    fun save() {
        if (!loaded) return
        val root = JSONObject()
        root.put("pin", pin)
        root.put("userName", userName)
        root.put("phone", phone)
        root.put("serverUrl", serverUrl)
        root.put("onboarded", onboarded)
        root.put("pinHash", pinHash)
        root.put("passHash", passHash)
        root.put("accountToken", accountToken)
        root.put("pendingSync", pendingSync)
        root.put("callSeen", lastCallSeenTs)
        root.put("theme", themeId)
        root.put("ttl", secretTtlMs)
        root.put("viewLimit", viewLimit)
        val cs = JSONArray()
        for (c in contacts) {
            cs.put(JSONObject().put("id", c.id).put("name", c.name).put("phone", c.phone))
        }
        root.put("contacts", cs)
        val ms = JSONObject()
        for ((key, list) in messages) {
            val arr = JSONArray()
            for (m in list) {
                arr.put(
                    JSONObject()
                        .put("id", m.id)
                        .put("text", m.text)
                        .put("fromMe", m.fromMe)
                        .put("ts", m.ts)
                        .put("status", m.status)
                        .put("type", m.type)
                        .put("mediaPath", m.mediaPath)
                        .put("ttlMs", m.ttlMs)
                        .put("viewLimit", m.viewLimit)
                        .put("viewsLeft", m.viewsLeft)
                        .put("edited", m.edited)
                        .put("editedAt", m.editedAt)
                        .put("replyId", m.replyId)
                        .put("replyFrom", m.replyFrom)
                        .put("replyText", m.replyText)
                        .put("replyType", m.replyType)
                )
            }
            ms.put(key, arr)
        }
        root.put("messages", ms)
        val us = JSONObject()
        for ((key, value) in unread) us.put(key, value)
        root.put("unread", us)
        val ts = JSONObject()
        for ((key, value) in chatTtl) ts.put(key, value)
        root.put("chatTtl", ts)
        val vs = JSONObject()
        for ((key, value) in chatView) vs.put(key, value)
        root.put("chatView", vs)
        val cls = JSONArray()
        for (c in callLogs) {
            cls.put(
                JSONObject()
                    .put("p", c.phone)
                    .put("n", c.name)
                    .put("ts", c.ts)
                    .put("d", c.direction)
                    .put("dur", c.durSec)
                    .put("v", c.video)
            )
        }
        root.put("callLogs", cls)
        prefs.edit().putString("state", root.toString()).apply()
    }

    private fun seed() {
        val c = Contact("sichat", "Sichat", "")
        contacts.add(c)
        val list = mutableListOf(
            Message(
                UUID.randomUUID().toString(),
                c.id,
                "Selamat datang di Sichat 👋\nPesan di sini bersifat pribadi dan tidak bisa di-screenshot.",
                false,
                System.currentTimeMillis(),
                "read"
            )
        )
        messages[c.id] = list
        save()
    }

    fun sortedContacts(): List<Contact> =
        contacts.sortedByDescending { lastMessage(it.id)?.ts ?: 0L }

    fun allContacts(): List<Contact> = contacts.toList()

    fun contactById(id: String): Contact? = contacts.firstOrNull { it.id == id }

    fun contactByPhone(p: String): Contact? {
        if (p.isBlank()) return null
        return contacts.firstOrNull { it.phone == p }
    }

    fun addContact(name: String, phone: String): Contact {
        val existing = contactByPhone(phone)
        if (existing != null) return existing
        val c = Contact(
            if (phone.isNotBlank()) phone else UUID.randomUUID().toString(),
            name.ifBlank { phone.ifBlank { "Kontak" } },
            phone
        )
        contacts.add(c)
        save()
        return c
    }

    fun messagesFor(contactId: String): List<Message> = messages[contactId]?.toList() ?: emptyList()

    fun lastMessage(contactId: String): Message? = messages[contactId]?.lastOrNull()

    fun addMessage(
        contactId: String,
        text: String,
        fromMe: Boolean,
        ts: Long = System.currentTimeMillis(),
        markUnread: Boolean = false,
        status: String = "sent",
        type: String = "text",
        mediaPath: String = "",
ttlMs: Long = 0L,
        viewLimit: Int = 0,
        id: String = UUID.randomUUID().toString(),
        edited: Boolean = false,
        editedAt: Long = 0L,
        replyId: String = "",
        replyFrom: String = "",
        replyText: String = "",
        replyType: String = "text"
    ): Message {
        val limit = if (viewLimit > 0) viewLimit else 0
        val m = Message(
            id = id,
            contactId = contactId,
            text = text,
            fromMe = fromMe,
            ts = ts,
            status = status,
            type = type,
            mediaPath = mediaPath,
            ttlMs = ttlMs,
            viewLimit = limit,
            viewsLeft = if (fromMe) 0 else limit,
            edited = edited,
            editedAt = editedAt,
            replyId = replyId,
            replyFrom = replyFrom,
            replyText = replyText,
            replyType = replyType
        )
        messages.getOrPut(contactId) { mutableListOf() }.add(m)
        if (markUnread) unread[contactId] = (unread[contactId] ?: 0) + 1
        save()
        return m
    }

    fun missedByPhone(): Map<String, Int> {
        val m = LinkedHashMap<String, Int>()
        for (log in callLogs) {
            if (log.direction == "missed" && log.ts > lastCallSeenTs) {
                m[log.phone] = (m[log.phone] ?: 0) + 1
            }
        }
        return m
    }

    fun markCallsSeen() {
        lastCallSeenTs = System.currentTimeMillis()
        save()
    }

    fun ttlFor(contactId: String): Long = chatTtl[contactId] ?: 0L

    fun viewFor(contactId: String): Int = chatView[contactId] ?: 0

    fun setChatTtl(contactId: String, ms: Long) {
        chatTtl[contactId] = ms
        save()
    }

    fun setChatView(contactId: String, n: Int) {
        chatView[contactId] = n
        save()
    }

    fun unreadCount(contactId: String): Int = unread[contactId] ?: 0

    fun markRead(contactId: String) {
        if (unread[contactId] != 0) {
            unread[contactId] = 0
            save()
        }
    }

    /** Hapus pesan yang sudah kedaluwarsa (TTL). */
    fun purgeExpired(now: Long = System.currentTimeMillis()): Boolean {
        var changed = false
        for ((cid, list) in messages) {
            val before = list.size
            list.removeAll { it.ttlMs > 0 && now - it.ts >= it.ttlMs }
            if (list.size != before) {
                changed = true
                if (list.isEmpty()) unread[cid] = 0
            }
        }
        if (changed) save()
        return changed
    }

    fun messageExists(id: String): Boolean =
        messages.values.any { list -> list.any { it.id == id } }

    fun editMessage(id: String, newText: String): Boolean {
        for ((_, list) in messages) {
            val idx = list.indexOfFirst { it.id == id }
            if (idx >= 0) {
                list[idx] = list[idx].copy(text = newText, edited = true, editedAt = System.currentTimeMillis())
                save()
                return true
            }
        }
        return false
    }

    fun applyEdit(id: String, newText: String, editedAt: Long): String? {
        for ((cid, list) in messages) {
            val idx = list.indexOfFirst { it.id == id }
            if (idx >= 0) {
                list[idx] = list[idx].copy(text = newText, edited = true, editedAt = editedAt)
                save()
                return cid
            }
        }
        return null
    }

    fun addCallLog(phone: String, name: String, direction: String, ts: Long, durSec: Long, video: Boolean = true) {
        callLogs.add(0, CallLog(phone, name, ts, direction, durSec, video))
        save()
    }

    fun callLogs(): List<CallLog> = callLogs.toList()

    fun deleteMessage(id: String): Boolean {
        for ((_, list) in messages) {
            val m = list.firstOrNull { it.id == id } ?: continue
            list.remove(m)
            save()
            return true
        }
        return false
    }

    fun deleteMessagesOlderThan(contactId: String, ts: Long): Boolean {
        val list = messages[contactId] ?: return false
        val before = list.size
        list.removeAll { it.ts <= ts }
        if (list.size != before) {
            save()
            return true
        }
        return false
    }

    /** Update sisa jumlah lihat dari server. Return true kalau pesan dihapus. */
    fun setViewsLeft(id: String, left: Int): Boolean {
        for ((_, list) in messages) {
            val idx = list.indexOfFirst { it.id == id }
            if (idx < 0) continue
            if (left <= 0) {
                list.removeAt(idx)
                save()
                return true
            }
            list[idx] = list[idx].copy(viewsLeft = left)
            save()
            return false
        }
        return false
    }

    fun applyServerId(clientId: String, serverId: String) {        for ((_, list) in messages) {
            val idx = list.indexOfFirst { it.id == clientId }
            if (idx >= 0) {
                val m = list[idx]
                list[idx] = m.copy(id = serverId, status = "sent")
                save()
                return
            }
        }
    }

    /** Tandai pesan "sekali lihat" sudah dibuka. Return true kalau pesan jadi terhapus. */
    fun consumeView(id: String): Boolean {
        for ((_, list) in messages) {
            val idx = list.indexOfFirst { it.id == id }
            if (idx < 0) continue
            val m = list[idx]
            if (m.viewLimit <= 0) return false
            val left = (m.viewsLeft - 1).coerceAtLeast(0)
            return if (left <= 0) {
                list.removeAt(idx)
                save()
                true
            } else {
                list[idx] = m.copy(viewsLeft = left)
                save()
                false
            }
        }
        return false
    }
}
