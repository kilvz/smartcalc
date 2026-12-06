package com.smarcalc.not

import android.content.Intent
import android.os.Bundle
import android.view.HapticFeedbackConstants
import android.view.View
import android.os.Handler
import android.os.Looper
import com.smarcalc.not.util.Trivia
import com.smarcalc.not.util.Fmt
import com.smarcalc.not.util.Notifier
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.smarcalc.not.data.Store
import com.smarcalc.not.databinding.ActivityCalculatorBinding
import com.smarcalc.not.net.ChatClient
import com.smarcalc.not.net.UpdateManager
import com.smarcalc.not.util.CalcEngine
import com.smarcalc.not.util.Crypto
import com.smarcalc.not.util.StickerStore
import org.json.JSONObject

class CalculatorActivity : BaseActivity() {

    private lateinit var b: ActivityCalculatorBinding
    private var expr = ""
    private var justEvaluated = false
    private var sciOpen = false
    private var mem: Double = 0.0
    private var readyUpdate: UpdateManager.ReadyUpdate? = null
    private val triviaFacts = Trivia.BUILTIN.toMutableList()
    private var triviaIdx = 0
    private var lastTriviaFetch = 0L
    private val handler = Handler(Looper.getMainLooper())
    private val triviaTick = object : Runnable {
        override fun run() {
            if (expr.isEmpty() && !sciOpen && triviaFacts.isNotEmpty()) {
                triviaIdx = (triviaIdx + 1) % triviaFacts.size
                showTrivia()
                refreshTriviaVis()
            }
            handler.postDelayed(this, 15000)
        }
    }

    private val notifPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            Notifier.ensureChannel(this)
            Notifier.schedulePeriodic(this)
            Notifier.runNow(this)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityCalculatorBinding.inflate(layoutInflater)
        setContentView(b.root)
        Store.init(this)
        val prefs = getSharedPreferences("smartcalc_calc", MODE_PRIVATE)
        mem = java.lang.Double.longBitsToDouble(prefs.getLong("memBits", 0L))

        val keys = listOf(
            b.btnAc to "AC",
            b.btnBack to "⌫",
            b.btnPercent to "%",
            b.btnDiv to "÷",
            b.btn7 to "7",
            b.btn8 to "8",
            b.btn9 to "9",
            b.btnMul to "×",
            b.btn4 to "4",
            b.btn5 to "5",
            b.btn6 to "6",
            b.btnSub to "−",
            b.btn1 to "1",
            b.btn2 to "2",
            b.btn3 to "3",
            b.btnAdd to "+",
            b.btnSign to "±",
            b.btn0 to "0",
            b.btnDot to ".",
            b.btnEq to "=",
            b.btnLParen to "(",
            b.btnRParen to ")",
            b.btnSin to "sin(",
            b.btnCos to "cos(",
            b.btnTan to "tan(",
            b.btnLn to "ln(",
            b.btnLog to "log(",
            b.btnAbs to "abs(",
            b.btnSqrt to "√(",
            b.btnSquare to "²",
            b.btnPow to "^",
            b.btnPi to "π",
            b.btnE to "e",
            b.btnFact to "!",
            b.btnCube to "³"
        )
        for ((view, token) in keys) {
            view.setOnClickListener {
                it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                press(token)
            }
        }

        b.btnMc.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            mem = 0.0
            saveMem()
            refreshMemUi()
        }
        b.btnMr.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            insertMem()
        }
        b.btnMplus.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            memAdd(1.0)
        }
        b.btnMminus.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            memAdd(-1.0)
        }
        b.btnFx.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            sciOpen = !sciOpen
            b.sciPanel.visibility = if (sciOpen) View.VISIBLE else View.GONE
            b.btnFx.setTextColor(if (sciOpen) 0xFFFFB340.toInt() else 0xFFA5A5A5.toInt())
            if (sciOpen) {
                b.sciPanel.alpha = 0f
                b.sciPanel.animate().alpha(1f).setDuration(160).start()
            }
        }

        b.btnUpdateCalc.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            val ready = readyUpdate ?: UpdateManager.readyUpdate(this)
            if (ready != null) {
                UpdateManager.installReady(this, ready)
            } else {
                UpdateManager.check(this, manual = true)
            }
        }
        refreshMemUi()
        render()
    }

    override fun onResume() {
        super.onResume()
        // Selalu kembali dalam keadaan kalkulator kosong setelah keluar dari chat.
        expr = ""
        b.tvHistory.text = ""
        justEvaluated = false
        render()
        ChatClient.listener = ::onSocketEvent
        if (Store.onboarded) {
            ChatClient.connect(Store.serverUrl, Store.phone, Store.userName)
        }
        handler.removeCallbacks(triviaTick)
        handler.postDelayed(triviaTick, 15000)
        fetchTriviaIfStale()
        refreshUpdateUi()
        UpdateManager.autoCheck(this) { ready ->
            readyUpdate = ready
            b.btnUpdateCalc.text = "⬆ ${ready.info.name} siap"
            b.btnUpdateCalc.visibility = View.VISIBLE
        }
        Notifier.ensureChannel(this)
        Notifier.schedulePeriodic(this)
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            val prefs = getSharedPreferences("smartcalc_calc", MODE_PRIVATE)
            if (!prefs.getBoolean("notifAsked", false)) {
                prefs.edit().putBoolean("notifAsked", true).apply()
                notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    override fun onPause() {
        super.onPause()
        ChatClient.listener = null
        handler.removeCallbacks(triviaTick)
    }

    private fun press(token: String) {
        // Setelah "=", angka baru memulai perhitungan baru (perilaku kalkulator standar).
        if (justEvaluated && (token == "." || token.first().isDigit())) {
            expr = ""
            b.tvHistory.text = ""
            justEvaluated = false
        }
        when (token) {
            "AC" -> {
                expr = ""
                b.tvHistory.text = ""
                justEvaluated = false
            }
            "⌫" -> if (expr.isNotEmpty()) expr = expr.dropLast(1)
            "=" -> {
                equals()
                return
            }
            "%" -> if (expr.isNotEmpty() && (expr.last().isDigit() || expr.last() == ')')) expr += "%"
            "±" -> toggleSign()
            "+", "−", "×", "÷", "^" -> appendOperator(token)
            "." -> appendDot()
            "(" -> if (expr.length < 40) expr += "("
            ")" -> if (expr.count { it == '(' } > expr.count { it == ')' } && expr.length < 40) expr += ")"
            else -> if (expr.length < 40) expr += token
        }
        render()
    }

    private fun appendOperator(op: String) {
        if (expr.isEmpty()) {
            if (op == "−") expr = "−"
            return
        }
        val last = expr.last()
        if (last in "+−×÷^") {
            expr = expr.dropLast(1) + op
        } else {
            expr += op
        }
    }

    private fun appendDot() {
        val start = expr.indexOfLast { it in "+−×÷^()" } + 1
        val segment = expr.substring(start)
        if (segment.contains(".")) return
        if (segment.isEmpty()) expr += "0."
        else expr += "."
    }

    private fun toggleSign() {
        if (expr.isEmpty()) return
        val start = expr.indexOfLast { it in "+−×÷^()" }
        val segStart = start + 1
        if (segStart >= expr.length) return
        if (segStart > 0 && expr[segStart - 1] == '−') {
            expr = expr.removeRange(segStart - 1, segStart)
        } else {
            expr = expr.substring(0, segStart) + "−" + expr.substring(segStart)
        }
    }

    private fun equals() {
        val e = expr.trim()
        if (e.isEmpty()) return

        // Pintu rahasia: PIN pengguna + "=" membuka chat.
        if (!Store.onboarded) {
            if (e.matches(Regex("^[0-9]{4,8}$"))) {
                expr = ""
                b.tvHistory.text = ""
                render()
                startActivity(Intent(this, OnboardingActivity::class.java))
                return
            }
        } else if (Store.pinHash.isNotEmpty() && e.matches(Regex("^[0-9]{4,8}$"))) {
            if (Crypto.pinHash(Store.phone, e) == Store.pinHash) {
                expr = ""
                b.tvHistory.text = ""
                render()
                startActivity(Intent(this, ChatListActivity::class.java))
                return
            }
        }

        val value = CalcEngine.evaluate(e)
        if (value == null) {
            b.tvDisplay.text = "Error"
            expr = ""
            return
        }
        val out = CalcEngine.format(value)
        b.tvHistory.text = "$e ="
        expr = out
        justEvaluated = true
        b.tvDisplay.text = out
    }

    private fun render() {
        b.tvDisplay.text = if (expr.isEmpty()) "0" else expr
        refreshNotifs()
        refreshTriviaVis()
    }

    private fun showTrivia() {
        if (triviaFacts.isEmpty()) return
        b.tvTrivia.text = triviaFacts[triviaIdx % triviaFacts.size]
    }

    private fun refreshTriviaVis() {
        if (expr.isEmpty() && triviaFacts.isNotEmpty()) {
            showTrivia()
            b.tvTrivia.visibility = View.VISIBLE
        } else {
            b.tvTrivia.visibility = View.GONE
        }
    }

    private fun fetchTriviaIfStale() {
        val now = System.currentTimeMillis()
        if (now - lastTriviaFetch < 10 * 60 * 1000L) return
        lastTriviaFetch = now
        Trivia.fetch { facts ->
            if (facts.isNotEmpty()) {
                triviaFacts.addAll(0, facts)
                triviaIdx = 0
                showTrivia()
                refreshTriviaVis()
            }
        }
    }

    // ---------- Notifikasi samar di layar kalkulator ----------
    // Pesan belum dibaca: "P. R. = 1" (Pesan Reivert = 1). Miscall: "M. C. = 1".

    private fun initials(name: String): String = Fmt.initialsOf(name)

    private fun refreshNotifs() {
        if (expr.isNotEmpty() || !Store.onboarded) {
            b.tvNotifs.visibility = View.GONE
            return
        }
        val lines = mutableListOf<String>()
        val unread = Store.allContacts()
            .map { it to Store.unreadCount(it.id) }
            .filter { it.second > 0 }
            .sortedByDescending { it.second }
        for ((c, n) in unread) {
            lines.add("P. ${initials(c.name)} = $n")
        }
        for ((phone, n) in Store.missedByPhone()) {
            val name = Store.contactByPhone(phone)?.name ?: phone
            lines.add("M. C. ${initials(name)} = $n")
        }
        if (lines.isEmpty()) {
            b.tvNotifs.visibility = View.GONE
            b.tvNotifs.text = ""
            return
        }
        val shown = lines.take(5)
        val extra = lines.size - shown.size
        val text = buildString {
            shown.forEach { append(it).append("\n") }
            if (extra > 0) append("+").append(extra).append(" lagi")
        }.trimEnd('\n')
        b.tvNotifs.text = text
        b.tvNotifs.visibility = View.VISIBLE
    }

    private fun onSocketEvent(type: String, data: JSONObject) {
        when (type) {
            "message" -> {
                val m = data.optJSONObject("message") ?: return
                val from = m.optString("from")
                val sid = m.optString("id")
                val cid = m.optString("clientId")
                if (from == Store.phone) {
                    if (cid.isNotEmpty() && sid.isNotEmpty()) Store.applyServerId(cid, sid)
                    return
                }
                if (from.isBlank()) return
                if (sid.isNotBlank() && Store.messageExists(sid)) return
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
                render()
            }
            "message-deleted" -> {
                if (Store.deleteMessage(data.optString("id"))) render()
            }
            "message-edited" -> {
                Store.applyEdit(
                    data.optString("id"),
                    data.optString("text"),
                    data.optLong("editedAt")
                )
                render()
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
                        .putExtra(CallActivity.EXTRA_GROUP_ID, data.optString("groupId"))
                        .putExtra(CallActivity.EXTRA_GROUP_NAME, Store.contactById(data.optString("groupId"))?.name ?: "")
                        .putExtra(CallActivity.EXTRA_MEMBERS, ArrayList(data.optJSONArray("members")?.let { a -> (0 until a.length()).map { a.optString(it) } } ?: emptyList<String>()))
                )
            }
        }
    }

    private fun refreshUpdateUi() {
        readyUpdate = UpdateManager.readyUpdate(this)
        val ready = readyUpdate
        if (ready != null) {
            b.btnUpdateCalc.text = "⬆ ${ready.info.name} siap"
            b.btnUpdateCalc.visibility = View.VISIBLE
        } else {
            b.btnUpdateCalc.visibility = View.GONE
        }
    }

    // ---------- Memori ----------

    private fun saveMem() {
        getSharedPreferences("smartcalc_calc", MODE_PRIVATE).edit()
            .putLong("memBits", java.lang.Double.doubleToRawLongBits(mem))
            .apply()
    }

    private fun refreshMemUi() {
        val c = if (mem != 0.0) 0xFFFFB340.toInt() else 0xFFA5A5A5.toInt()
        b.btnMr.setTextColor(c)
        b.btnMplus.setTextColor(c)
        b.btnMminus.setTextColor(c)
    }

    private fun memAdd(sign: Double) {
        val v = CalcEngine.evaluate(expr) ?: return
        mem += sign * v
        saveMem()
        refreshMemUi()
    }

    private fun insertMem() {
        if (mem == 0.0) return
        if (justEvaluated) {
            expr = ""
            b.tvHistory.text = ""
            justEvaluated = false
        }
        expr += CalcEngine.format(mem)
        render()
    }
}
