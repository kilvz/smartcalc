package com.smarcalc.not.net

import android.os.Handler
import android.os.Looper
import io.socket.client.IO
import io.socket.client.Socket
import com.smarcalc.not.data.Store
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URI
import java.util.concurrent.TimeUnit

/**
 * Klien untuk server Sichat (Express + Socket.io).
 * Kalau server tidak terjangkau, aplikasi tetap berjalan dalam mode lokal.
 */
object ChatClient {

    private val JSON = "application/json; charset=utf-8".toMediaType()
    private val http = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()
    private val main = Handler(Looper.getMainLooper())

    private var socket: Socket? = null
    private var baseUrl = ""
    private var account = ""

    @Volatile
    var connected: Boolean = false
        private set

    var listener: ((String, JSONObject) -> Unit)? = null

    fun connect(serverUrl: String, phone: String, name: String) {
        val url = serverUrl.trim().trimEnd('/')
        if (url.isBlank() || phone.isBlank()) return
        if (socket?.connected() == true && url == baseUrl && phone == account) return

        disconnect()
        baseUrl = url
        account = phone

        postJson("$url/api/register", JSONObject().put("phone", phone).put("name", name.ifBlank { phone })) { }

        try {
            val opts = IO.Options()
            opts.reconnection = true
            opts.reconnectionAttempts = Int.MAX_VALUE
            opts.transports = arrayOf("websocket", "polling")
            val s = IO.socket(URI.create(url), opts)

            s.on(Socket.EVENT_CONNECT) {
                s.emit("register", phone)
                s.emit("presence-fetch", JSONObject())
                s.emit("profile-fetch", JSONObject())
                s.emit("group-fetch", JSONObject())
                connected = true
                emitToUi("connect", JSONObject())
            }
            s.on(Socket.EVENT_DISCONNECT) {
                connected = false
                emitToUi("disconnect", JSONObject())
            }
            for (event in listOf(
                "message", "typing", "online", "message-deleted", "message-viewed", "message-edited", "poll-updated",
                "message-reacted", "message-delivered", "message-read",
                "status-viewed", "profile-updated", "profile-list",
                "group-created", "group-updated", "group-removed", "group-list",
                "status-updated", "status-list", "status-deleted",
                "call-offer", "call-answer", "ice-candidate", "call-end",
                "call-declined", "call-unavailable", "call-join"
            )) {
                s.on(event) { args ->
                    val obj = args.firstOrNull() as? JSONObject ?: JSONObject()
                    emitToUi(event, obj)
                }
            }
            s.connect()
            socket = s
        } catch (_: Exception) {
            connected = false
        }
    }

    fun disconnect() {
        try {
            socket?.off()
            socket?.disconnect()
        } catch (_: Exception) {
        }
        socket = null
        connected = false
    }

    fun send(
        to: String,
        text: String,
        ttlMs: Long = 0L,
        viewLimit: Int = 0,
        clientId: String = "",
        type: String = "text",
        data: String = "",
        replyId: String = "",
        replyFrom: String = "",
        replyText: String = "",
        replyType: String = "text"
    ) {
        if (to.isBlank()) return
        val s = socket ?: return
        if (!s.connected()) return
        val payload = JSONObject()
            .put("to", to)
            .put("text", text)
            .put("type", type)
            .put("data", data)
            .put("ttl", ttlMs)
            .put("viewLimit", viewLimit)
            .put("clientId", clientId)
            .put("replyId", replyId)
            .put("replyFrom", replyFrom)
            .put("replyText", replyText)
            .put("replyType", replyType)
        s.emit("message", payload)
    }

    /** Kirim status (teks/gambar/suara) ke server; server meneruskannya ke teman. */
    fun postStatus(
        type: String, text: String, bg: Int, data: String = "",
        fontStyle: Int = 0, overlay: String = "", audioData: String = "",
        excluded: List<String> = emptyList(), startMs: Long = 0L, endMs: Long = 0L
    ) {
        val s = socket ?: return
        if (!s.connected()) return
        val exc = JSONArray()
        for (p in excluded) exc.put(p)
        val item = JSONObject()
            .put("type", type)
            .put("text", text)
            .put("bg", bg)
            .put("data", data)
            .put("font", fontStyle)
            .put("overlay", overlay)
            .put("audioData", audioData)
            .put("excluded", exc)
            .put("startMs", startMs)
            .put("endMs", endMs)
        s.emit("status-post", JSONObject().put("item", item))
    }

    fun fetchStatuses() {
        val s = socket ?: return
        if (s.connected()) s.emit("status-fetch", JSONObject())
    }

    fun deleteStatus(id: String) {
        val s = socket ?: return
        if (s.connected()) s.emit("status-delete", JSONObject().put("id", id))
    }

    fun react(id: String, emoji: String) {
        val sc = socket ?: return
        if (sc.connected()) sc.emit("message-react", JSONObject().put("id", id).put("emoji", emoji))
    }

    fun sendDelivered(id: String) {
        val sc = socket ?: return
        if (sc.connected()) sc.emit("message-delivered", JSONObject().put("id", id))
    }

    fun sendRead(id: String) {
        val sc = socket ?: return
        if (sc.connected()) sc.emit("message-read", JSONObject().put("id", id))
    }

    fun sendTyping(to: String) {
        val sc = socket ?: return
        if (sc.connected()) sc.emit("typing", JSONObject().put("to", to))
    }

    fun updateProfile(photoB64: String, about: String) {
        val sc = socket ?: return
        if (sc.connected()) sc.emit("profile-update", JSONObject().put("photo", photoB64).put("about", about))
    }

    fun fetchProfiles() {
        val sc = socket ?: return
        if (sc.connected()) sc.emit("profile-fetch", JSONObject())
    }

    fun sendStatusView(statusId: String, emoji: String = "") {
        val sc = socket ?: return
        if (sc.connected()) sc.emit("status-view", JSONObject().put("statusId", statusId).put("emoji", emoji))
    }

    fun fetchPresence() {
        val sc = socket ?: return
        if (sc.connected()) sc.emit("presence-fetch", JSONObject())
    }

    fun fetchGroups() {
        val sc = socket ?: return
        if (sc.connected()) sc.emit("group-fetch", JSONObject())
    }

    fun createGroup(name: String, members: List<String>) {
        val sc = socket ?: return
        if (!sc.connected()) return
        val arr = JSONArray()
        for (m in members) arr.put(m)
        sc.emit("group-create", JSONObject().put("name", name).put("members", arr))
    }

    fun groupAdd(groupId: String, phone: String) {
        val sc = socket ?: return
        if (sc.connected()) sc.emit("group-add", JSONObject().put("groupId", groupId).put("phone", phone))
    }

    fun groupRemove(groupId: String, phone: String) {
        val sc = socket ?: return
        if (sc.connected()) sc.emit("group-remove", JSONObject().put("groupId", groupId).put("phone", phone))
    }

    fun groupLeave(groupId: String) {
        val sc = socket ?: return
        if (sc.connected()) sc.emit("group-leave", JSONObject().put("groupId", groupId))
    }

    fun groupRename(groupId: String, name: String) {
        val sc = socket ?: return
        if (sc.connected()) sc.emit("group-rename", JSONObject().put("groupId", groupId).put("name", name))
    }

    fun sendViewed(id: String) {
        val s = socket ?: return
        if (s.connected()) s.emit("message-viewed", JSONObject().put("id", id))
    }

    fun emitCall(event: String, payload: JSONObject) {
        val s = socket ?: return
        if (s.connected()) s.emit(event, payload)
    }

    fun accountRegister(phone: String, pinHash: String, passHash: String, name: String, cb: (Int, JSONObject?) -> Unit) {
        val url = (baseUrl.ifBlank { Store.serverUrl }).trimEnd('/') + "/api/account/register"
        postJsonCode(
            url,
            JSONObject().put("phone", phone).put("pinHash", pinHash).put("passHash", passHash).put("name", name)
        ) { code, obj -> main.post { cb(code, obj) } }
    }

    fun accountLogin(phone: String, pinHash: String, cb: (Int, JSONObject?) -> Unit) {
        val url = (baseUrl.ifBlank { Store.serverUrl }).trimEnd('/') + "/api/account/login"
        postJsonCode(url, JSONObject().put("phone", phone).put("pinHash", pinHash)) { code, obj ->
            main.post { cb(code, obj) }
        }
    }

    fun accountReset(phone: String, pinHash: String, passHash: String, name: String, cb: (Int, JSONObject?) -> Unit) {
        val url = (baseUrl.ifBlank { Store.serverUrl }).trimEnd('/') + "/api/account/reset"
        postJsonCode(
            url,
            JSONObject().put("phone", phone).put("pinHash", pinHash).put("passHash", passHash).put("name", name)
        ) { code, obj -> main.post { cb(code, obj) } }
    }

    fun accountChangePin(phone: String, oldHash: String, newHash: String, cb: (Int, JSONObject?) -> Unit) {
        val url = (baseUrl.ifBlank { Store.serverUrl }).trimEnd('/') + "/api/account/pin"
        postJsonCode(url, JSONObject().put("phone", phone).put("oldPinHash", oldHash).put("newPinHash", newHash)) { code, obj ->
            main.post { cb(code, obj) }
        }
    }

    fun accountPassword(phone: String, oldHash: String, newHash: String, cb: (Int, JSONObject?) -> Unit) {
        val url = (baseUrl.ifBlank { Store.serverUrl }).trimEnd('/') + "/api/account/password"
        postJsonCode(url, JSONObject().put("phone", phone).put("oldPassHash", oldHash).put("newPassHash", newHash)) { code, obj ->
            main.post { cb(code, obj) }
        }
    }

    fun accountRename(phone: String, pinHash: String, name: String, cb: (Int, JSONObject?) -> Unit) {
        val url = (baseUrl.ifBlank { Store.serverUrl }).trimEnd('/') + "/api/account/rename"
        postJsonCode(url, JSONObject().put("phone", phone).put("pinHash", pinHash).put("name", name)) { code, obj ->
            main.post { cb(code, obj) }
        }
    }

    fun accountChangePhone(
        oldPhone: String, newPhone: String, pinHash: String,
        newPinHash: String = "", newPassHash: String = "",
        cb: (Int, JSONObject?) -> Unit
    ) {
        val url = (baseUrl.ifBlank { Store.serverUrl }).trimEnd('/') + "/api/account/change-phone"
        postJsonCode(
            url,
            JSONObject().put("oldPhone", oldPhone).put("newPhone", newPhone).put("pinHash", pinHash)
                .put("newPinHash", newPinHash).put("newPassHash", newPassHash)
        ) { code, obj ->
            main.post { cb(code, obj) }
        }
    }

    fun accountDelete(phone: String, pinHash: String, cb: (Int, JSONObject?) -> Unit) {
        val url = (baseUrl.ifBlank { Store.serverUrl }).trimEnd('/') + "/api/account/delete"
        postJsonCode(url, JSONObject().put("phone", phone).put("pinHash", pinHash)) { code, obj ->
            main.post { cb(code, obj) }
        }
    }

    fun fetchMessages(phone: String, withPhone: String, cb: (JSONArray) -> Unit) {
        val url = (baseUrl.ifBlank { Store.serverUrl }).trimEnd('/') + "/api/messages"
        postJson(url, JSONObject().put("phone", phone).put("withPhone", withPhone)) { res ->
            cb(res?.optJSONArray("messages") ?: JSONArray())
        }
    }

    fun addFriend(phone: String, friendPhone: String, cb: (Boolean, String) -> Unit) {
        if (baseUrl.isBlank() || phone.isBlank() || friendPhone.isBlank()) {
            cb(false, "Mode lokal")
            return
        }
        postJson("$baseUrl/api/add-friend", JSONObject().put("phone", phone).put("friendPhone", friendPhone)) { res ->
            if (res != null && res.optBoolean("ok")) cb(true, "Kontak ditambahkan di server")
            else cb(false, res?.optString("error") ?: "Server tidak terjangkau")
        }
    }

    fun fetchFriends(phone: String, cb: (List<JSONObject>) -> Unit) {
        if (baseUrl.isBlank() || phone.isBlank()) {
            cb(emptyList())
            return
        }
        postJson("$baseUrl/api/friends", JSONObject().put("phone", phone)) { res ->
            val arr = res?.optJSONArray("friends") ?: JSONArray()
            val list = mutableListOf<JSONObject>()
            for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { list.add(it) }
            cb(list)
        }
    }

    fun fetchIceServers(cb: (JSONArray) -> Unit) {
        if (baseUrl.isBlank()) {
            cb(JSONArray())
            return
        }
        val req = Request.Builder().url("$baseUrl/api/config").get().build()
        http.newCall(req).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                main.post { cb(JSONArray()) }
            }

            override fun onResponse(call: Call, response: Response) {
                response.use {
                    val arr = try {
                        JSONObject(it.body?.string() ?: "{}").optJSONArray("iceServers")
                    } catch (_: Exception) {
                        null
                    } ?: JSONArray()
                    main.post { cb(arr) }
                }
            }
        })
    }

    private fun postJsonCode(url: String, body: JSONObject, cb: (Int, JSONObject?) -> Unit) {
        val req = Request.Builder()
            .url(url)
            .post(body.toString().toRequestBody(JSON))
            .build()
        http.newCall(req).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                main.post { cb(-1, null) }
            }

            override fun onResponse(call: Call, response: Response) {
                response.use {
                    val code = it.code
                    val text = try {
                        it.body?.string() ?: ""
                    } catch (_: Exception) {
                        ""
                    }
                    val obj = try {
                        JSONObject(text)
                    } catch (_: Exception) {
                        null
                    }
                    cb(code, obj)
                }
            }
        })
    }

    private fun postJson(url: String, body: JSONObject, cb: (JSONObject?) -> Unit) {
        val req = Request.Builder()
            .url(url)
            .post(body.toString().toRequestBody(JSON))
            .build()
        http.newCall(req).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                main.post { cb(null) }
            }

            override fun onResponse(call: Call, response: Response) {
                response.use {
                    val text = try {
                        it.body?.string() ?: ""
                    } catch (_: Exception) {
                        ""
                    }
                    val obj = try {
                        JSONObject(text)
                    } catch (_: Exception) {
                        null
                    }
                    main.post { cb(obj) }
                }
            }
        })
    }

    private fun emitToUi(type: String, data: JSONObject) {
        main.post { listener?.invoke(type, data) }
    }
}
