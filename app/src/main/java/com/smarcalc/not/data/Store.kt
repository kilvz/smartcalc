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
    val replyType: String = "text",
    val deliveredAt: Long = 0L,
    val readAt: Long = 0L,
    val senderPhone: String = ""
)

data class Profile(val photo: String = "", val about: String = "")

data class StatusView(val phone: String, val ts: Long, val emoji: String = "")

data class StatusItem(
    val id: String,
    val type: String,
    val text: String = "",
    val path: String = "",
    val bgColor: Int = 0xFF375623.toInt(),
    val ts: Long = System.currentTimeMillis(),
    val fontStyle: Int = 0,
    val overlayText: String = "",
    val audioPath: String = "",
    val excluded: List<String> = emptyList(),
    val startMs: Long = 0L,
    val endMs: Long = 0L
)

data class CustomList(
    val id: String,
    val name: String,
    val ids: List<String>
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
    var readReceipts: Boolean = true
    var keepArchived: Boolean = true
    var fontSizeMode: Int = 1
    var enterSend: Boolean = false
    var wallpaperPath: String = ""
    var highContrast: Boolean = false
    var reduceAnim: Boolean = false
    var appIcon: String = "default"
    var appLanguage: String = "" // "" = ikuti perangkat, "id" | "en" = pilihan eksplisit

    fun resolvedLanguage(): String {
        if (appLanguage == "en" || appLanguage == "id") return appLanguage
        val tag = try { androidx.appcompat.app.AppCompatDelegate.getApplicationLocales().get(0)?.language } catch (_: Exception) { null }
        if (tag == "en") return "en"
        if (tag == "id" || tag == "in") return "id"
        return if (java.util.Locale.getDefault().language == "en") "en" else "id"
    }
    /** Chat yang sudah dibuka kuncinya pada sesi aplikasi berjalan (tidak disimpan). */
    val unlockedSession = mutableSetOf<String>()

    private val contacts = mutableListOf<Contact>()
    private val messages = mutableMapOf<String, MutableList<Message>>()
    private val unread = mutableMapOf<String, Int>()
    private val chatTtl = mutableMapOf<String, Long>()
    private val chatView = mutableMapOf<String, Int>()
    private val callLogs = mutableListOf<CallLog>()
    private val pinned = mutableSetOf<String>()
    private val favorites = mutableSetOf<String>()
    private val archived = mutableSetOf<String>()
    private val muted = mutableSetOf<String>()
    private val blocked = mutableSetOf<String>()
    private val myStatuses = mutableListOf<StatusItem>()
    private val otherStatuses = mutableMapOf<String, MutableList<StatusItem>>()
    private val customLists = mutableListOf<CustomList>()
    private val starred = mutableSetOf<String>()
    private val reactions = mutableMapOf<String, MutableMap<String, String>>()
    private val pinnedMsg = mutableMapOf<String, String>()
    private val lockedChats = mutableSetOf<String>()
    private val mediaVis = mutableMapOf<String, Boolean>()
    private val profiles = mutableMapOf<String, Profile>()
    private val lastSeen = mutableMapOf<String, Long>()
    private val onlineNow = mutableSetOf<String>()
    private val statusViews = mutableMapOf<String, MutableList<StatusView>>()
    private val callFavorites = mutableListOf<String>()
    private val groupMembers = mutableMapOf<String, List<String>>()
    private val groupCreators = mutableMapOf<String, String>()
    private val advancedPrivacy = mutableSetOf<String>()

    fun init(ctx: Context) {
        if (loaded) return
        prefs = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        load()
        loaded = true
        if (contacts.isEmpty()) seed()
    }

    val theme: ChatTheme
        get() {
            val base = Themes.byId(themeId)
            return if (highContrast) base.copy(
                textPrimary = 0xFFFFFFFF.toInt(),
                textSecondary = 0xFFC9D4DC.toInt()
            ) else base
        }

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
            fun loadSet(key: String): MutableSet<String> {
                val arr = root.optJSONArray(key) ?: JSONArray()
                val set = mutableSetOf<String>()
                for (i in 0 until arr.length()) set.add(arr.optString(i))
                return set
            }
            pinned.addAll(loadSet("pinned"))
            favorites.addAll(loadSet("favorites"))
            archived.addAll(loadSet("archived"))
            muted.addAll(loadSet("muted"))
            blocked.addAll(loadSet("blocked"))
            starred.addAll(loadSet("starred"))
            lockedChats.addAll(loadSet("lockedChats"))
            advancedPrivacy.addAll(loadSet("advancedPrivacy"))
            val callFavArr = root.optJSONArray("callFavorites") ?: JSONArray()
            for (i in 0 until callFavArr.length()) callFavArr.optString(i).takeIf { it.isNotBlank() }?.let { callFavorites.add(it) }
            val reactObj = root.optJSONObject("reactions") ?: JSONObject()
            for (mid in reactObj.keys()) {
                val inner = reactObj.optJSONObject(mid) ?: continue
                val map = mutableMapOf<String, String>()
                val ks = inner.keys()
                while (ks.hasNext()) { val ph = ks.next(); map[ph] = inner.optString(ph) }
                if (map.isNotEmpty()) reactions[mid] = map
            }
            val pinObj = root.optJSONObject("pinnedMsg") ?: JSONObject()
            for (cid in pinObj.keys()) pinnedMsg[cid] = pinObj.optString(cid)
            val mvObj = root.optJSONObject("mediaVis") ?: JSONObject()
            for (cid in mvObj.keys()) mediaVis[cid] = mvObj.optBoolean(cid, false)
            val profObj = root.optJSONObject("profiles") ?: JSONObject()
            for (ph in profObj.keys()) {
                val o = profObj.optJSONObject(ph) ?: continue
                profiles[ph] = Profile(o.optString("photo", ""), o.optString("about", ""))
            }
            val lsObj = root.optJSONObject("lastSeen") ?: JSONObject()
            for (ph in lsObj.keys()) lastSeen[ph] = lsObj.optLong(ph, 0L)
            val svObj = root.optJSONObject("statusViews") ?: JSONObject()
            for (sid in svObj.keys()) {
                val arr = svObj.optJSONArray(sid) ?: continue
                val list = mutableListOf<StatusView>()
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    list.add(StatusView(o.optString("p", ""), o.optLong("ts", 0L), o.optString("e", "")))
                }
                if (list.isNotEmpty()) statusViews[sid] = list
            }
            val gcObj = root.optJSONObject("groupCreators") ?: JSONObject()
            for (gid in gcObj.keys()) groupCreators[gid] = gcObj.optString(gid)
            val gmObj = root.optJSONObject("groupMembers") ?: JSONObject()
            for (gid in gmObj.keys()) {
                val arr = gmObj.optJSONArray(gid) ?: continue
                val list = mutableListOf<String>()
                for (i in 0 until arr.length()) arr.optString(i).takeIf { it.isNotBlank() }?.let { list.add(it) }
                groupMembers[gid] = list
            }
            val sts = root.optJSONArray("statuses") ?: JSONArray()
            for (i in 0 until sts.length()) {
                val o = sts.optJSONObject(i) ?: continue
                myStatuses.add(
                    StatusItem(
                        o.optString("id"),
                        o.optString("type", "text"),
                        o.optString("text", ""),
                        o.optString("path", ""),
                        o.optInt("bg", 0xFF375623.toInt()),
                                                o.optLong("ts", 0L),
                        fontStyle = o.optInt("font", 0),
                        overlayText = o.optString("overlay", ""),
                        audioPath = o.optString("audioPath", ""),
                        excluded = parseStringArray(o.optJSONArray("excluded")),
                        startMs = o.optLong("startMs", 0L),
                        endMs = o.optLong("endMs", 0L)
                    )
                )
            }
            val osts = root.optJSONObject("otherStatuses") ?: JSONObject()
            for (key in osts.keys()) {
                val arr = osts.optJSONArray(key) ?: continue
                val list = mutableListOf<StatusItem>()
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    list.add(
                        StatusItem(
                            o.optString("id"),
                            o.optString("type", "text"),
                            o.optString("text", ""),
                            o.optString("path", ""),
                            o.optInt("bg", 0xFF375623.toInt()),
                                                        o.optLong("ts", 0L),
                            fontStyle = o.optInt("font", 0),
                            overlayText = o.optString("overlay", ""),
                            audioPath = o.optString("audioPath", ""),
                            excluded = parseStringArray(o.optJSONArray("excluded")),
                            startMs = o.optLong("startMs", 0L),
                            endMs = o.optLong("endMs", 0L)
                        )
                    )
                }
                if (list.isNotEmpty()) otherStatuses[key] = list
            }
            val cls2 = root.optJSONArray("customLists") ?: JSONArray()
            for (i in 0 until cls2.length()) {
                val o = cls2.optJSONObject(i) ?: continue
                val idsArr = o.optJSONArray("ids") ?: JSONArray()
                val ids = mutableListOf<String>()
                for (j in 0 until idsArr.length()) ids.add(idsArr.optString(j))
                customLists.add(CustomList(o.optString("id"), o.optString("name", "List"), ids))
            }
            readReceipts = root.optBoolean("readReceipts", true)
            keepArchived = root.optBoolean("keepArchived", true)
            fontSizeMode = root.optInt("fontSizeMode", 1)
            wallpaperPath = root.optString("wallpaperPath", "")
            highContrast = root.optBoolean("highContrast", false)
            reduceAnim = root.optBoolean("reduceAnim", false)
            appIcon = root.optString("appIcon", "default")
            appLanguage = root.optString("appLanguage", "").takeIf { it == "en" || it == "id" } ?: ""
            enterSend = root.optBoolean("enterSend", false)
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

    private fun parseStringArray(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        val out = mutableListOf<String>()
        for (i in 0 until arr.length()) out.add(arr.optString(i))
        return out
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
            .ifBlank { o.optString("replyType", "text") },
        deliveredAt = o.optLong("deliveredAt", 0L),
        readAt = o.optLong("readAt", 0L),
        senderPhone = o.optString("senderPhone", "")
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
                        .put("deliveredAt", m.deliveredAt)
                        .put("readAt", m.readAt)
                        .put("senderPhone", m.senderPhone)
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
        root.put("pinned", JSONArray(pinned.toList()))
        root.put("favorites", JSONArray(favorites.toList()))
        root.put("archived", JSONArray(archived.toList()))
        root.put("muted", JSONArray(muted.toList()))
        root.put("blocked", JSONArray(blocked.toList()))
        root.put("starred", JSONArray(starred.toList()))
        root.put("lockedChats", JSONArray(lockedChats.toList()))
        root.put("advancedPrivacy", JSONArray(advancedPrivacy.toList()))
        root.put("callFavorites", JSONArray(callFavorites.toList()))
        val reactObj = JSONObject()
        for ((mid, map) in reactions) {
            val inner = JSONObject()
            for ((ph, em) in map) inner.put(ph, em)
            reactObj.put(mid, inner)
        }
        root.put("reactions", reactObj)
        val pinObj = JSONObject()
        for ((cid, mid) in pinnedMsg) pinObj.put(cid, mid)
        root.put("pinnedMsg", pinObj)
        val mvObj = JSONObject()
        for ((cid, v) in mediaVis) mvObj.put(cid, v)
        root.put("mediaVis", mvObj)
        val profObj = JSONObject()
        for ((ph, pr) in profiles) profObj.put(ph, JSONObject().put("photo", pr.photo).put("about", pr.about))
        root.put("profiles", profObj)
        val lsObj = JSONObject()
        for ((ph, ts) in lastSeen) lsObj.put(ph, ts)
        root.put("lastSeen", lsObj)
        val svObj = JSONObject()
        for ((sid, list) in statusViews) {
            val arr = JSONArray()
            for (v in list) arr.put(JSONObject().put("p", v.phone).put("ts", v.ts).put("e", v.emoji))
            svObj.put(sid, arr)
        }
        root.put("statusViews", svObj)
        val gmObj = JSONObject()
        for ((gid, members) in groupMembers) gmObj.put(gid, JSONArray(members))
        root.put("groupMembers", gmObj)
        val gcObj = JSONObject()
        for ((gid, ph) in groupCreators) gcObj.put(gid, ph)
        root.put("groupCreators", gcObj)
        root.put("readReceipts", readReceipts)
        root.put("keepArchived", keepArchived)
        root.put("fontSizeMode", fontSizeMode)
        root.put("wallpaperPath", wallpaperPath)
        root.put("highContrast", highContrast)
        root.put("reduceAnim", reduceAnim)
        root.put("appIcon", appIcon)
        root.put("appLanguage", appLanguage)
        root.put("enterSend", enterSend)
        val sts = JSONArray()
        for (st in myStatuses) {
            sts.put(
                JSONObject()
                    .put("id", st.id)
                    .put("type", st.type)
                    .put("text", st.text)
                    .put("path", st.path)
                    .put("bg", st.bgColor)
                    .put("ts", st.ts)
                    .put("font", st.fontStyle)
                    .put("overlay", st.overlayText)
                    .put("audioPath", st.audioPath)
                    .put("excluded", JSONArray(st.excluded))
                    .put("startMs", st.startMs)
                    .put("endMs", st.endMs)
            )
        }
        root.put("statuses", sts)
        val osts = JSONObject()
        for ((phone, list) in otherStatuses) {
            val arr = JSONArray()
            for (st in list) {
                arr.put(
                    JSONObject()
                        .put("id", st.id)
                        .put("type", st.type)
                        .put("text", st.text)
                        .put("path", st.path)
                        .put("bg", st.bgColor)
                        .put("ts", st.ts)
                    .put("font", st.fontStyle)
                    .put("overlay", st.overlayText)
                    .put("audioPath", st.audioPath)
                    .put("excluded", JSONArray(st.excluded))
                    .put("startMs", st.startMs)
                    .put("endMs", st.endMs)
                )
            }
            osts.put(phone, arr)
        }
        root.put("otherStatuses", osts)
        val cls2 = JSONArray()
        for (cl in customLists) {
            cls2.put(JSONObject().put("id", cl.id).put("name", cl.name).put("ids", JSONArray(cl.ids)))
        }
        root.put("customLists", cls2)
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
        contacts.sortedWith(
            compareByDescending<Contact> { pinned.contains(it.id) }
                .thenByDescending { lastMessage(it.id)?.ts ?: 0L }
        )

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
        replyType: String = "text",
        deliveredAt: Long = 0L,
        readAt: Long = 0L,
        senderPhone: String = ""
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
            replyType = replyType,
            deliveredAt = deliveredAt,
            readAt = readAt,
            senderPhone = senderPhone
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

    fun isPinned(id: String): Boolean = pinned.contains(id)
    fun isFavorite(id: String): Boolean = favorites.contains(id)
    fun isArchived(id: String): Boolean = archived.contains(id)
    fun togglePin(id: String) { if (!pinned.add(id)) pinned.remove(id); save() }
    fun toggleFavorite(id: String) { if (!favorites.add(id)) favorites.remove(id); save() }
    fun toggleArchive(id: String) { if (!archived.add(id)) archived.remove(id); save() }
    fun isMuted(id: String): Boolean = muted.contains(id)
    fun isMutedFor(key: String): Boolean =
        muted.contains(key) || contactByPhone(key)?.let { muted.contains(it.id) } == true
    fun setPinned(id: String, value: Boolean) { if (value) pinned.add(id) else pinned.remove(id); save() }
    fun setFavorite(id: String, value: Boolean) { if (value) favorites.add(id) else favorites.remove(id); save() }
    fun setArchived(id: String, value: Boolean) { if (value) archived.add(id) else archived.remove(id); save() }
    fun setMuted(id: String, value: Boolean) { if (value) muted.add(id) else muted.remove(id); save() }
    fun setUnread(id: String, n: Int) { unread[id] = n; save() }
    fun deleteConversation(id: String) {
        messages.remove(id)
        unread.remove(id)
        pinned.remove(id)
        favorites.remove(id)
        archived.remove(id)
        muted.remove(id)
        save()
    }

    fun isBlocked(id: String): Boolean = blocked.contains(id)
    fun isBlockedFor(key: String): Boolean =
        blocked.contains(key) || contactByPhone(key)?.let { blocked.contains(it.id) } == true
    fun setBlocked(id: String, value: Boolean) { if (value) blocked.add(id) else blocked.remove(id); save() }
    fun myStatuses(): List<StatusItem> = myStatuses.toList()
    fun addStatus(item: StatusItem) { myStatuses.add(0, item); save() }
    fun deleteStatus(id: String) { myStatuses.removeAll { it.id == id }; save() }
    fun statusesFor(phone: String): List<StatusItem> = otherStatuses[phone]?.toList() ?: emptyList()
    fun addOtherStatus(phone: String, item: StatusItem) {
        if (phone.isBlank()) return
        val list = otherStatuses.getOrPut(phone) { mutableListOf() }
        list.removeAll { it.id == item.id }
        list.add(0, item)
        save()
    }
    fun removeOtherStatus(phone: String, id: String) {
        val list = otherStatuses[phone] ?: return
        list.removeAll { it.id == id }
        if (list.isEmpty()) otherStatuses.remove(phone)
        save()
    }
    fun replaceOtherStatuses(map: Map<String, List<StatusItem>>) {
        otherStatuses.clear()
        for ((phone, list) in map) if (list.isNotEmpty()) otherStatuses[phone] = list.toMutableList()
        save()
    }
    fun updateMessageData(id: String, data: String): Boolean {
        for ((_, list) in messages) {
            val idx = list.indexOfFirst { it.id == id }
            if (idx >= 0) {
                list[idx] = list[idx].copy(mediaPath = data)
                save()
                return true
            }
        }
        return false
    }
    fun clearConversation(id: String) {
        messages[id] = mutableListOf()
        unread[id] = 0
        save()
    }
    fun customLists(): List<CustomList> = customLists.toList()
    fun addCustomList(name: String, ids: List<String>): CustomList {
        val cl = CustomList(java.util.UUID.randomUUID().toString(), name, ids)
        customLists.add(cl)
        save()
        return cl
    }
    fun renameCustomList(listId: String, newName: String) {
        val idx = customLists.indexOfFirst { it.id == listId }
        if (idx >= 0) {
            customLists[idx] = customLists[idx].copy(name = newName)
            save()
        }
    }
    fun deleteCustomList(listId: String) {
        customLists.removeAll { it.id == listId }
        save()
    }
    fun addToCustomList(listId: String, contactId: String): Boolean {
        val idx = customLists.indexOfFirst { it.id == listId }
        if (idx < 0) return false
        val cl = customLists[idx]
        if (contactId in cl.ids) return false
        customLists[idx] = cl.copy(ids = cl.ids + contactId)
        save()
        return true
    }

    // ---------- Fitur lanjutan (reactions/star/pin/lock/profil/grup) ----------

    fun messageById(id: String): Message? =
        messages.values.firstOrNull { list -> list.any { it.id == id } }?.firstOrNull { it.id == id }

    fun isStarred(id: String): Boolean = starred.contains(id)
    fun toggleStar(id: String) { if (!starred.add(id)) starred.remove(id); save() }
    fun starredMessages(): List<Message> {
        val out = mutableListOf<Message>()
        for ((_, list) in messages) for (m in list) if (starred.contains(m.id)) out.add(m)
        return out.sortedByDescending { it.ts }
    }

    fun reactionsFor(id: String): Map<String, String> = reactions[id]?.toMap() ?: emptyMap()
    /** Toggle reaksi dari phone; emoji kosong = hapus. Return map terbaru. */
    fun setReaction(id: String, phone: String, emoji: String): Map<String, String> {
        val map = reactions.getOrPut(id) { mutableMapOf() }
        if (emoji.isBlank() || map[phone] == emoji) map.remove(phone) else map[phone] = emoji
        if (map.isEmpty()) reactions.remove(id)
        save()
        return reactionsFor(id)
    }
    fun replaceReactions(id: String, map: Map<String, String>) {
        if (map.isEmpty()) reactions.remove(id) else reactions[id] = map.toMutableMap()
        save()
    }

    fun pinnedMsgFor(contactId: String): String = pinnedMsg[contactId] ?: ""
    fun setPinnedMsg(contactId: String, msgId: String) {
        if (msgId.isBlank()) pinnedMsg.remove(contactId) else pinnedMsg[contactId] = msgId
        save()
    }

    fun isLocked(id: String): Boolean = lockedChats.contains(id)
    fun setLocked(id: String, v: Boolean) { if (v) lockedChats.add(id) else lockedChats.remove(id); save() }

    fun isMediaVisOn(id: String): Boolean = mediaVis[id] == true
    fun setMediaVis(id: String, v: Boolean) { mediaVis[id] = v; save() }

    fun isAdvancedPrivacy(id: String): Boolean = advancedPrivacy.contains(id)
    fun setAdvancedPrivacy(id: String, v: Boolean) { if (v) advancedPrivacy.add(id) else advancedPrivacy.remove(id); save() }

    fun profileFor(phone: String): Profile = profiles[phone] ?: Profile()
    fun setProfile(phone: String, photo: String, about: String) {
        profiles[phone] = Profile(photo, about)
        save()
    }

    fun setLastSeen(phone: String, ts: Long) { lastSeen[phone] = ts; save() }
    fun lastSeenFor(phone: String): Long = lastSeen[phone] ?: 0L
    fun setOnline(phone: String, online: Boolean) { if (online) onlineNow.add(phone) else onlineNow.remove(phone) }
    fun isOnline(phone: String): Boolean = onlineNow.contains(phone)

    fun addStatusView(statusId: String, phone: String, emoji: String = "") {
        val list = statusViews.getOrPut(statusId) { mutableListOf() }
        list.removeAll { it.phone == phone }
        list.add(StatusView(phone, System.currentTimeMillis(), emoji))
        save()
    }
    fun viewsFor(statusId: String): List<StatusView> = statusViews[statusId]?.toList() ?: emptyList()
    fun replaceStatusViews(map: Map<String, List<StatusView>>) {
        statusViews.clear()
        for ((k, v) in map) if (v.isNotEmpty()) statusViews[k] = v.toMutableList()
        save()
    }

    fun callFavorites(): List<String> = callFavorites.toList()
    fun isCallFavorite(phone: String): Boolean = callFavorites.contains(phone)
    fun setCallFavorite(phone: String, v: Boolean) {
        if (v) { if (!callFavorites.contains(phone)) callFavorites.add(phone) } else callFavorites.remove(phone)
        save()
    }

    fun groupMembersFor(groupId: String): List<String> = groupMembers[groupId] ?: emptyList()
    fun setGroupMembers(groupId: String, members: List<String>) {
        groupMembers[groupId] = members
        save()
    }
    fun isGroup(id: String): Boolean = id.startsWith("g_")
    fun addGroupContact(id: String, name: String): Contact {
        contactById(id)?.let { return it }
        val c = Contact(id, name.ifBlank { "Grup" }, "")
        contacts.add(c)
        save()
        return c
    }
    fun renameContact(id: String, newName: String) {
        val idx = contacts.indexOfFirst { it.id == id }
        if (idx >= 0 && newName.isNotBlank()) {
            contacts[idx] = contacts[idx].copy(name = newName)
            save()
        }
    }
    fun removeContact(id: String) {
        contacts.removeAll { it.id == id }
        save()
    }
    fun groupCreatorFor(groupId: String): String = groupCreators[groupId] ?: ""
    fun setGroupCreator(groupId: String, phone: String) {
        groupCreators[groupId] = phone
        save()
    }

    /** Update status pesan (sent/delivered/read) dengan timestamp pertama kali tercapai. */
    fun applyMessageStatus(id: String, newStatus: String, ts: Long) {
        val rank = mapOf("sent" to 0, "delivered" to 1, "read" to 2)
        for ((_, list) in messages) {
            val idx = list.indexOfFirst { it.id == id }
            if (idx >= 0) {
                val m = list[idx]
                val cur = m.status
                if ((rank[newStatus] ?: 0) <= (rank[cur] ?: 0)) return
                list[idx] = m.copy(
                    status = newStatus,
                    deliveredAt = if (newStatus == "delivered" || newStatus == "read") (m.deliveredAt.takeIf { it > 0 } ?: ts) else m.deliveredAt,
                    readAt = if (newStatus == "read") (m.readAt.takeIf { it > 0 } ?: ts) else m.readAt
                )
                save()
                return
            }
        }
    }

    fun clearCallLogs() { callLogs.clear(); save() }

    fun ttlFor(contactId: String): Long = chatTtl[contactId] ?: secretTtlMs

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
