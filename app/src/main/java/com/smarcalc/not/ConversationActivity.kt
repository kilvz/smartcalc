package com.smarcalc.not

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.EditText
import android.app.AlertDialog
import android.content.pm.PackageManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.smarcalc.not.data.Contact
import com.smarcalc.not.data.Message
import com.smarcalc.not.data.Store
import com.smarcalc.not.databinding.ActivityConversationBinding
import com.smarcalc.not.net.ChatClient
import com.smarcalc.not.util.Fmt
import com.smarcalc.not.util.Nav
import com.smarcalc.not.util.StickerStore
import com.smarcalc.not.util.Ui
import org.json.JSONObject
import java.io.File

class ConversationActivity : BaseActivity() {

    companion object {
        const val EXTRA_CONTACT_ID = "contact_id"
        private const val TYPE_MSG = 0
        private const val TYPE_DATE = 1

        private val EMOJIS = listOf(
            "😀", "😁", "😂", "🤣", "😃", "😄", "😅", "😆", "😉", "😊", "😋", "😎", "😍", "🥰",
            "😘", "😗", "🙂", "🤗", "🤩", "🤔", "🤨", "😐", "😑", "😶", "🙄", "😏", "😣", "😥",
            "😮", "🤐", "😯", "😪", "😫", "🥱", "😴", "😌", "😛", "😜", "😝", "🤤", "😒", "😓",
            "😔", "😕", "🙃", "🤑", "😲", "☹️", "🙁", "😖", "😞", "😟", "😤", "😢", "😭", "😦",
            "😧", "😨", "😩", "🤯", "😬", "😰", "😱", "🥵", "🥶", "😳", "🤪", "😵", "🥴", "😠",
            "😡", "🤬", "😷", "🤒", "🤕", "🤢", "🤮", "🤧", "😇", "🥳", "🥺", "🤠", "🤡", "🤥",
            "🤫", "🤭", "🧐", "🤓", "😈", "👻", "💀", "👽", "🤖", "🎃", "😺", "😸", "😹", "😻",
            "❤️", "🧡", "💛", "💚", "💙", "💜", "🖤", "🤍", "💔", "💕", "💞", "💓", "💗", "💖",
            "👍", "👎", "👌", "✌️", "🤞", "🤟", "🤘", "🤙", "👈", "👉", "👆", "👇", "☝️", "✋",
            "🖐", "🖖", "👋", "🤝", "🙏", "💪", "✍️", "💅", "👀", "🔥", "✨", "⭐", "🌟", "💫",
            "💥", "💯", "🎉", "🎊", "🎁", "🎈", "🎂", "🍰", "☕", "🍕", "🍔", "🍟", "🌮", "🍿",
            "🍺", "🍻", "🥂", "🏆", "⚽", "🏀", "🎮", "🎧", "🎵", "🎶", "📱", "💻", "📷", "🚀",
            "🌍", "🌈", "☀️", "🌙", "⛅", "🌧️", "❄️", "⚡", "💧", "🌊"
        )

        private val EMOJI_NAMES = mapOf(
            "😀" to "senyum grin senang", "😁" to "senyum lebar grin", "😂" to "ketawa tertawa nangis laugh cry",
            "🤣" to "ngakak tertawa keras rofl", "😃" to "senang happy", "😄" to "senang happy",
            "😅" to "keringat senyum sweat", "😆" to "tertawa laugh", "😉" to "kedip wink",
            "😊" to "tersipu blush senyum", "😋" to "enak yummy lidah", "😎" to "keren cool kacamata",
            "😍" to "cinta love mata hati", "🥰" to "sayang cinta love", "😘" to "cium kiss",
            "😗" to "cium kiss", "🙂" to "senyum tipis", "🤗" to "peluk hug",
            "🤩" to "bintang kagum star", "🤔" to "mikir bingung think", "🤨" to "curiga alis",
            "😐" to "datar netral", "😑" to "tanpa ekspresi", "😶" to "diam bisu",
            "🙄" to "mata bosan roll", "😏" to "menyeringai smirk", "😣" to "berjuang kesal",
            "😥" to "sedih keringat", "😮" to "kaget wow", "🤐" to "mulut tertutup diam",
            "😯" to "kaget takjub", "😪" to "ngantuk mengantuk", "😫" to "lelah frustasi",
            "🥱" to "ngantuk menguap", "😴" to "tidur ngantuk", "😌" to "lega tenang",
            "😛" to "lidah julur", "😜" to "lidah kedip", "😝" to "lidah", "🤤" to "ngiler",
            "😒" to "bosan sebal", "😓" to "sedih keringat cemas", "😔" to "sedih kecewa",
            "😕" to "bingung ragu", "🙃" to "terbalik", "🤑" to "uang kaya money",
            "😲" to "kaget terkejut", "☹️" to "sedih", "🙁" to "sedih", "😖" to "frustasi bingung",
            "😞" to "kecewa sedih", "😟" to "khawatir cemas", "😤" to "marah kesal",
            "😢" to "menangis sedih cry", "😭" to "nangis keras cry", "😦" to "sedih kaget",
            "😧" to "kaget takut", "😨" to "takut cemas", "😩" to "lelah frustasi",
            "🤯" to "pikiran meledak mind blown", "😬" to "meringis ngilu", "😰" to "cemas keringat",
            "😱" to "teriak takut scream", "🥵" to "panas gerah", "🥶" to "dingin beku",
            "😳" to "malu merah", "🤪" to "gila konyol crazy", "😵" to "pusing mabuk",
            "🥴" to "mabuk pusing", "😠" to "marah angry", "😡" to "marah merah",
            "🤬" to "marah sumpah serapah", "😷" to "masker sakit", "🤒" to "demam sakit",
            "🤕" to "sakit kepala", "🤢" to "mual jijik", "🤮" to "muntah", "🤧" to "bersin pilek",
            "😇" to "malaikat innocent", "🥳" to "pesta party rayakan", "🥺" to "memelas mengemis",
            "🤠" to "koboi cowboy", "🤡" to "badut clown", "🤥" to "bohong", "🤫" to "diam shh rahasia",
            "🤭" to "tutup mulut malu", "🧐" to "monokel selidik", "🤓" to "kutu buku nerd",
            "😈" to "iblis devil jahat", "👻" to "hantu ghost", "💀" to "tengkorak skull mati",
            "👽" to "alien", "🤖" to "robot", "🎃" to "labu halloween",
            "❤️" to "hati cinta love merah", "🧡" to "hati oranye", "💛" to "hati kuning",
            "💚" to "hati hijau", "💙" to "hati biru", "💜" to "hati ungu", "🖤" to "hati hitam",
            "🤍" to "hati putih", "💔" to "hati retak patah hati", "💕" to "hati cinta love",
            "💓" to "hati berdetak", "💗" to "hati tumbuh", "💖" to "hati berkilau cinta",
            "👍" to "jempol like bagus oke", "👎" to "tidak suka jelek", "👌" to "oke sempurna ok",
            "✌️" to "damai victory dua", "🤞" to "beruntung semoga luck", "🤟" to "metal rock cinta",
            "🤘" to "rock metal", "🤙" to "santai telepon call me", "👈" to "kiri", "👉" to "kanan",
            "👆" to "atas", "👇" to "bawah", "☝️" to "satu tunjuk", "✋" to "berhenti tangan",
            "🖐" to "tangan lima", "🖖" to "spock vulkan", "👋" to "lambaikan halo hai",
            "🤝" to "jabat tangan salaman setuju", "🙏" to "terima kasih doa tolong maaf",
            "💪" to "kuat otot semangat", "✍️" to "menulis tangan", "💅" to "kuku manicure",
            "👀" to "mata lihat", "🔥" to "api panas menyala hot", "✨" to "berkilau bintang sparkles",
            "⭐" to "bintang star", "🌟" to "bersinar bintang", "💫" to "pusing bintang",
            "💥" to "ledakan boom tabrakan", "💯" to "seratus sempurna 100", "🎉" to "pesta party selebrasi",
            "🎊" to "pesta confetti rayakan", "🎁" to "hadiah kado gift", "🎈" to "balon ulang tahun",
            "🎂" to "kue ulang tahun birthday cake", "🍰" to "kue dessert manis", "☕" to "kopi coffee teh",
            "🍕" to "pizza", "🍔" to "burger", "🍟" to "kentang fries", "🌮" to "taco makanan",
            "🍿" to "popcorn film", "🍺" to "bir beer minum", "🍻" to "bersulang bir cheers",
            "🥂" to "bersulang sampanye", "🏆" to "trofi juara piala menang", "⚽" to "bola sepak soccer",
            "🏀" to "basket bola", "🎮" to "game permainan controller", "🎧" to "headphone musik dengar",
            "🎵" to "musik nada lagu", "🎶" to "musik nada lagu", "📱" to "ponsel hp telepon smartphone",
            "💻" to "laptop komputer", "📷" to "kamera foto", "🚀" to "roket luar angkasa",
            "🌍" to "bumi dunia globe", "🌈" to "pelangi rainbow", "☀️" to "matahari cerah sunny",
            "🌙" to "bulan malam", "⛅" to "cuaca cerah berawan", "🌧️" to "hujan",
            "❄️" to "salju dingin snow", "⚡" to "petir listrik kilat", "💧" to "air tetes drop",
            "🌊" to "ombak laut gelombang"
        )
    }

    private lateinit var b: ActivityConversationBinding
    private lateinit var contact: Contact
    private val messages = mutableListOf<Message>()
    private val rows = mutableListOf<Any>()
    private val adapter = MessageAdapter()
    private val handler = Handler(Looper.getMainLooper())
    private var mode = "emoji"
    private var animateFrom = -1
    private var replyingTo: Message? = null
    private var emojiQuery = ""
    private val emojiShown = mutableListOf<String>()
    private var stickers: List<File> = emptyList()
    private val pickAdapter = PickerAdapter()

    private val pickSticker = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode != RESULT_OK) return@registerForActivityResult
        val data = result.data ?: return@registerForActivityResult
        val uris = mutableListOf<Uri>()
        data.clipData?.let { clip ->
            for (i in 0 until clip.itemCount) uris.add(clip.getItemAt(i).uri)
        }
        data.data?.let { uris.add(it) }
        var imported = 0
        for (u in uris) {
            if (StickerStore.importUri(this, u) != null) imported++
        }
        if (imported > 0) {
            stickers = StickerStore.list(this)
            Toast.makeText(this, "$imported stiker diimpor", Toast.LENGTH_SHORT).show()
            showPicker("sticker")
        }
    }

    private val stickerPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) autoImportStickers() else openFolderPicker()
    }

    private val folderPicker = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        try {
            contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: Exception) {
        }
        Toast.makeText(this, "Mengimpor stiker dari folder…", Toast.LENGTH_SHORT).show()
        Thread {
            val n = StickerStore.importTree(this, uri)
            runOnUiThread {
                stickers = StickerStore.list(this)
                if (n > 0) {
                    showPicker("sticker")
                    Toast.makeText(this, "$n stiker diimpor", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(this, "Tidak ada gambar stiker di folder itu", Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    private val purgeTick = object : Runnable {
        override fun run() {
            if (Store.purgeExpired()) reload()
            handler.postDelayed(this, 2000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityConversationBinding.inflate(layoutInflater)
        setContentView(b.root)
        Store.init(this)

        val id = intent.getStringExtra(EXTRA_CONTACT_ID) ?: run { finish(); return }
        contact = Store.contactById(id) ?: run { finish(); return }

        b.tvName.text = contact.name
        b.avatar.text = Fmt.initial(contact.name)
        stickers = StickerStore.list(this)

        val layout = LinearLayoutManager(this)
        layout.stackFromEnd = true
        b.recycler.layoutManager = layout
        b.recycler.adapter = adapter

        b.pickerRecycler.layoutManager = GridLayoutManager(this, 7)
        b.pickerRecycler.adapter = pickAdapter

        Ui.applyChat(this, b.root)

        b.btnBack.setOnClickListener { Nav.close(this) }
        b.btnSend.setOnClickListener {
            if (b.etMessage.text.isNullOrBlank()) {
                Toast.makeText(this, "Voice note segera hadir", Toast.LENGTH_SHORT).show()
            } else {
                sendText()
            }
        }
        b.btnEmoji.setOnClickListener {
            if (b.pickerPanel.visibility == View.VISIBLE) hidePicker() else showPicker("emoji")
        }
        b.btnTabEmoji.setOnClickListener { showPicker("emoji") }
        b.btnTabSticker.setOnClickListener { showPicker("sticker") }
        b.btnImport.setOnClickListener { startStickerImport() }
        b.btnAttach.setOnClickListener {
            if (b.pickerPanel.visibility == View.VISIBLE && mode == "sticker") hidePicker()
            else showPicker("sticker")
        }
        b.btnCamera.setOnClickListener {
            Toast.makeText(this, "Kamera cepat segera hadir", Toast.LENGTH_SHORT).show()
        }
        b.btnMore.setOnClickListener { showMoreMenu() }
        b.etMessage.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                b.btnSend.setImageResource(
                    if (s.isNullOrBlank()) R.drawable.ic_mic else R.drawable.ic_send
                )
            }
            override fun afterTextChanged(s: android.text.Editable?) {}
        })
        b.btnCall.setOnClickListener { startCall(audioOnly = false) }
        b.btnVoice.setOnClickListener { startCall(audioOnly = true) }
        b.btnTtl.setOnClickListener { showTtlDialog() }
        b.btnView.setOnClickListener { showViewDialog() }
        updateChatIcons()
        b.btnReplyClose.setOnClickListener { clearReply() }
        b.etEmojiSearch.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                emojiQuery = s?.toString()?.trim().orEmpty()
                applyEmojiFilter()
            }
            override fun afterTextChanged(s: android.text.Editable?) {}
        })

        reload()
    }

    override fun onResume() {
        super.onResume()
        Store.markRead(contact.id)
        b.tvStatus.text = if (ChatClient.connected) getString(R.string.online) else getString(R.string.offline)
        ChatClient.listener = ::onEvent
        ChatClient.connect(Store.serverUrl, Store.phone, Store.userName)
        handler.post(purgeTick)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(purgeTick)
        ChatClient.listener = null
    }

    private fun reload(animateLast: Boolean = false) {
        messages.clear()
        messages.addAll(Store.messagesFor(contact.id))
        rows.clear()
        var lastDay = ""
        for (m in messages) {
            val day = Fmt.dayKey(m.ts)
            if (day != lastDay) {
                rows.add(Fmt.dayLabel(m.ts))
                lastDay = day
            }
            rows.add(m)
        }
        animateFrom = if (animateLast && rows.isNotEmpty()) rows.size - 1 else -1
        adapter.notifyDataSetChanged()
        if (rows.isNotEmpty()) b.recycler.scrollToPosition(rows.size - 1)
        if (animateLast) b.recycler.post { animateFrom = -1 }
    }

    private fun showPicker(which: String) {
        mode = which
        val wasHidden = b.pickerPanel.visibility != View.VISIBLE
        b.pickerPanel.visibility = View.VISIBLE
        b.emojiSearchRow.visibility = if (which == "emoji") View.VISIBLE else View.GONE
        b.btnEmoji.setImageResource(R.drawable.ic_emoji)
        if (wasHidden) {
            b.pickerPanel.post {
                b.pickerPanel.translationY = b.pickerPanel.height.toFloat()
                b.pickerPanel.animate().translationY(0f).setDuration(190)
                    .setInterpolator(android.view.animation.DecelerateInterpolator()).start()
            }
        }
        hideKeyboard()
        val grid = if (which == "emoji") 7 else 4
        (b.pickerRecycler.layoutManager as? GridLayoutManager)?.spanCount = grid
        b.btnTabEmoji.setTextColor(if (which == "emoji") Store.theme.textPrimary else Store.theme.textSecondary)
        b.btnTabSticker.setTextColor(if (which == "sticker") Store.theme.textPrimary else Store.theme.textSecondary)
        if (which == "emoji") {
            applyEmojiFilter()
        } else {
            stickers = StickerStore.list(this)
            pickAdapter.submitStickers(stickers)
        }
    }

    private fun hidePicker() {
        b.pickerPanel.animate().translationY(b.pickerPanel.height.toFloat()).setDuration(150)
            .setInterpolator(android.view.animation.AccelerateInterpolator())
            .withEndAction {
                b.pickerPanel.visibility = View.GONE
                b.btnEmoji.setImageResource(R.drawable.ic_keyboard)
            }
            .start()
    }

    private fun hideKeyboard() {
        try {
            val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
            imm.hideSoftInputFromWindow(b.etMessage.windowToken, 0)
        } catch (_: Exception) {
        }
    }

    override fun onBackPressed() {
        if (b.pickerPanel.visibility == View.VISIBLE) {
            hidePicker()
            return
        }
        Nav.close(this)
    }

    private fun startStickerImport() {
        val perm = if (android.os.Build.VERSION.SDK_INT >= 33) {
            Manifest.permission.READ_MEDIA_IMAGES
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        if (ContextCompat.checkSelfPermission(this, perm) == PackageManager.PERMISSION_GRANTED) {
            autoImportStickers()
        } else {
            stickerPermission.launch(perm)
        }
    }

    private fun autoImportStickers() {
        Toast.makeText(this, "Mencari stiker WhatsApp…", Toast.LENGTH_SHORT).show()
        Thread {
            val n = StickerStore.scanWhatsApp(this)
            runOnUiThread {
                stickers = StickerStore.list(this)
                if (n > 0) {
                    showPicker("sticker")
                    Toast.makeText(this, "$n stiker diimpor otomatis", Toast.LENGTH_SHORT).show()
                } else {
                    showImportFallback()
                }
            }
        }.start()
    }

    private fun showImportFallback() {
        com.smarcalc.not.util.Dialogs.builder(this)
            .setTitle("Stiker tidak ditemukan")
            .setMessage("Folder stiker WhatsApp tidak bisa dibaca otomatis di perangkat ini. Pilih foldernya sekali, atau pilih file stiker manual.")
            .setPositiveButton("Pilih folder") { _, _ -> openFolderPicker() }
            .setNeutralButton("Pilih file") { _, _ -> openStickerImport() }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun openFolderPicker() {
        try {
            folderPicker.launch(null)
        } catch (_: Exception) {
            openStickerImport()
        }
    }

    private fun openStickerImport() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "image/*"
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("image/webp", "image/png", "image/jpeg"))
        }
        pickSticker.launch(intent)
    }

    private fun sendText() {
        val text = b.etMessage.text?.toString()?.trim().orEmpty()
        if (text.isEmpty()) return
        b.etMessage.setText("")
        val ttl = Store.ttlFor(contact.id)
        val view = Store.viewFor(contact.id)
        val reply = replyingTo
        val m = Store.addMessage(
            contact.id, text, fromMe = true, ttlMs = ttl, viewLimit = view,
            replyId = reply?.id ?: "",
            replyFrom = if (reply != null) (if (reply.fromMe) Store.phone else contact.phone) else "",
            replyText = if (reply != null) replyPreviewText(reply) else "",
            replyType = reply?.type ?: "text"
        )
        reload(animateLast = true)
        clearReply()
        if (contact.phone.isNotBlank()) {
            ChatClient.send(
                contact.phone, text, ttl, view, m.id, "text", "",
                reply?.id ?: "",
                if (reply != null) (if (reply.fromMe) Store.phone else contact.phone) else "",
                if (reply != null) replyPreviewText(reply) else "",
                reply?.type ?: "text"
            )
        }
    }

    private fun sendSticker(file: File) {
        val ttl = Store.ttlFor(contact.id)
        val view = Store.viewFor(contact.id)
        val reply = replyingTo
        val m = Store.addMessage(
            contact.id, "", fromMe = true, type = "sticker",
            mediaPath = file.absolutePath, ttlMs = ttl, viewLimit = view,
            replyId = reply?.id ?: "",
            replyFrom = if (reply != null) (if (reply.fromMe) Store.phone else contact.phone) else "",
            replyText = if (reply != null) replyPreviewText(reply) else "",
            replyType = reply?.type ?: "text"
        )
        reload(animateLast = true)
        hidePicker()
        clearReply()
        if (contact.phone.isNotBlank()) {
            ChatClient.send(
                contact.phone, "", ttl, view, m.id, "sticker",
                StickerStore.base64(file),
                reply?.id ?: "",
                if (reply != null) (if (reply.fromMe) Store.phone else contact.phone) else "",
                if (reply != null) replyPreviewText(reply) else "",
                reply?.type ?: "text"
            )
        }
    }

    private val ttlLabels = listOf(
        "Nonaktif", "30 detik", "1 menit", "3 menit", "5 menit",
        "10 menit", "30 menit", "1 jam", "24 jam", "Custom…"
    )
    private val ttlValues = listOf(
        0L, 30_000L, 60_000L, 180_000L, 300_000L,
        600_000L, 1_800_000L, 3_600_000L, 86_400_000L, -1L
    )
    private val viewLabels = listOf("Tanpa batas", "1× dilihat", "2× dilihat", "Custom…")
    private val viewValues = listOf(0, 1, 2, -1)

    private fun updateChatIcons() {
        val ttlOn = Store.ttlFor(contact.id) > 0
        val viewOn = Store.viewFor(contact.id) > 0
        b.btnTtl.setColorFilter(if (ttlOn) 0xFF25D366.toInt() else 0xFFFFFFFF.toInt())
        b.btnView.setColorFilter(if (viewOn) 0xFF25D366.toInt() else 0xFFFFFFFF.toInt())
        b.replyBar.backgroundTintList = android.content.res.ColorStateList.valueOf(Store.theme.header)
    }

    private fun showTtlDialog() {
        val current = Store.ttlFor(contact.id)
        val idx = ttlValues.indexOf(current).let { if (it < 0) 0 else it }
        com.smarcalc.not.util.Dialogs.builder(this)
            .setTitle("Hapus pesan otomatis")
            .setSingleChoiceItems(ttlLabels.toTypedArray(), idx) { d, which ->
                val v = ttlValues[which]
                if (v == -1L) {
                    d.dismiss()
                    askCustomTtl()
                } else {
                    Store.setChatTtl(contact.id, v)
                    updateChatIcons()
                    d.dismiss()
                    Toast.makeText(
                        this,
                        if (v == 0L) "Hapus otomatis dimatikan" else "Pesan dihapus setelah " + ttlLabels[which],
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
            .setNegativeButton("Tutup", null)
            .show()
    }

    private fun askCustomTtl() {
        val input = android.widget.EditText(this).apply {
            hint = "Detik (mis. 45)"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
        }
        com.smarcalc.not.util.Dialogs.builder(this)
            .setTitle("Hapus pesan setelah (detik)")
            .setView(input)
            .setPositiveButton("OK") { _, _ ->
                val sec = input.text.toString().toLongOrNull() ?: 0L
                if (sec < 5L) {
                    Toast.makeText(this, "Minimal 5 detik", Toast.LENGTH_SHORT).show()
                } else {
                    Store.setChatTtl(contact.id, sec * 1000L)
                    updateChatIcons()
                }
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun showViewDialog() {
        val current = Store.viewFor(contact.id)
        val idx = viewValues.indexOf(current).let { if (it < 0) 0 else it }
        com.smarcalc.not.util.Dialogs.builder(this)
            .setTitle("Batas kali dilihat")
            .setSingleChoiceItems(viewLabels.toTypedArray(), idx) { d, which ->
                val v = viewValues[which]
                if (v == -1) {
                    d.dismiss()
                    askCustomView()
                } else {
                    Store.setChatView(contact.id, v)
                    updateChatIcons()
                    d.dismiss()
                }
            }
            .setNegativeButton("Tutup", null)
            .show()
    }

    private fun askCustomView() {
        val input = android.widget.EditText(this).apply {
            hint = "Jumlah lihat (mis. 3)"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
        }
        com.smarcalc.not.util.Dialogs.builder(this)
            .setTitle("Batas kali dilihat")
            .setView(input)
            .setPositiveButton("OK") { _, _ ->
                val n = input.text.toString().toIntOrNull() ?: 0
                if (n < 1) {
                    Toast.makeText(this, "Minimal 1×", Toast.LENGTH_SHORT).show()
                } else {
                    Store.setChatView(contact.id, n)
                    updateChatIcons()
                }
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun showMoreMenu() {
        val popup = android.widget.PopupMenu(this, b.btnMore)
        popup.menu.add(0, 1, 0, "Hapus pesan otomatis")
        popup.menu.add(0, 2, 1, "Batas kali dilihat")
        popup.menu.add(0, 3, 2, "Kunci chat")
        popup.setOnMenuItemClickListener {
            when (it.itemId) {
                1 -> { showTtlDialog(); true }
                2 -> { showViewDialog(); true }
                3 -> { Nav.close(this); true }
                else -> false
            }
        }
        popup.show()
    }

    private fun replyPreviewText(m: Message): String =
        if (m.type == "sticker") "Stiker" else m.text.replace("\n", " ").take(120)

    private fun senderLabel(phone: String): String = when (phone) {
        Store.phone -> "Anda"
        contact.phone -> contact.name
        else -> phone.ifBlank { contact.name }
    }

    private fun startReply(m: Message) {
        replyingTo = m
        b.tvReplyName.text = senderLabel(if (m.fromMe) Store.phone else contact.phone)
        b.tvReplyText.text = replyPreviewText(m)
        b.replyBar.visibility = View.VISIBLE
        b.replyBar.alpha = 0f
        b.replyBar.animate().alpha(1f).setDuration(160).start()
        b.etMessage.requestFocus()
    }

    private fun clearReply() {
        replyingTo = null
        b.replyBar.visibility = View.GONE
    }

    private fun applyEmojiFilter() {
        emojiShown.clear()
        if (emojiQuery.isEmpty()) {
            emojiShown.addAll(recentEmojis())
            for (e in EMOJIS) {
                if (e !in emojiShown) emojiShown.add(e)
            }
        } else {
            val q = emojiQuery.lowercase()
            emojiShown.addAll(EMOJIS.filter { EMOJI_NAMES[it]?.contains(q) == true || it == emojiQuery })
        }
        pickAdapter.submitEmojis(emojiShown.toList())
    }

    private fun recentEmojis(): List<String> {
        val raw = getSharedPreferences("smartcalc_recent", MODE_PRIVATE).getString("list", "") ?: ""
        return raw.split(",").filter { it.isNotBlank() }
    }

    private fun pushRecentEmoji(e: String) {
        val list = recentEmojis().toMutableList()
        list.remove(e)
        list.add(0, e)
        getSharedPreferences("smartcalc_recent", MODE_PRIVATE).edit()
            .putString("list", list.take(21).joinToString(","))
            .apply()
    }

    private fun showMessageMenu(m: Message) {
        val items = mutableListOf("Balas")
        if (m.type == "text" && m.text.isNotBlank()) items.add("Salin teks")
        if (m.fromMe && m.type == "text") items.add("Edit")
        items.add("Hapus")
        com.smarcalc.not.util.Dialogs.builder(this)
            .setItems(items.toTypedArray()) { _, which ->
                when (items[which]) {
                    "Balas" -> startReply(m)
                    "Salin teks" -> {
                        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("pesan", m.text))
                        Toast.makeText(this, "Tersalin", Toast.LENGTH_SHORT).show()
                    }
                    "Edit" -> showEditMessage(m)
                    "Hapus" -> confirmDelete(m)
                }
            }
            .show()
    }

    private fun showEditMessage(m: Message) {
        val input = EditText(this).apply {
            setText(m.text)
            setSelection(m.text.length)
        }
        com.smarcalc.not.util.Dialogs.builder(this)
            .setTitle("Edit pesan")
            .setView(input)
            .setPositiveButton("Simpan") { _, _ ->
                val t = input.text.toString().trim()
                if (t.isNotEmpty() && Store.editMessage(m.id, t)) {
                    ChatClient.emitCall("message-edit", JSONObject().put("id", m.id).put("text", t))
                    reload()
                }
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun confirmDelete(m: Message) {
        if (!m.fromMe) {
            if (Store.deleteMessage(m.id)) reload()
            return
        }
        com.smarcalc.not.util.Dialogs.builder(this)
            .setTitle("Hapus pesan")
            .setMessage("Pesan akan dihapus untuk semua orang.")
            .setPositiveButton("Hapus") { _, _ ->
                ChatClient.emitCall("message-delete", JSONObject().put("id", m.id))
                if (Store.deleteMessage(m.id)) reload()
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun startCall(audioOnly: Boolean = false) {
        if (contact.phone.isBlank()) {
            Toast.makeText(this, "Kontak ini belum punya nomor HP", Toast.LENGTH_SHORT).show()
            return
        }
        if (!ChatClient.connected) {
            Toast.makeText(this, "Belum terhubung ke server chat", Toast.LENGTH_SHORT).show()
            return
        }
        Nav.open(
            this,
            Intent(this, CallActivity::class.java)
                .putExtra(CallActivity.EXTRA_MODE, "outgoing")
                .putExtra(CallActivity.EXTRA_PHONE, contact.phone)
                .putExtra(CallActivity.EXTRA_NAME, contact.name)
                .putExtra(CallActivity.EXTRA_AUDIO_ONLY, audioOnly)
        )
    }

    private fun onEvent(type: String, data: JSONObject) {
        when (type) {
            "connect" -> b.tvStatus.text = getString(R.string.online)
            "disconnect" -> b.tvStatus.text = getString(R.string.offline)
            "message" -> {
                val m = data.optJSONObject("message") ?: return
                handleIncoming(m)
            }
            "message-deleted" -> {
                if (Store.deleteMessage(data.optString("id"))) reload()
            }
            "message-viewed" -> {
                if (Store.setViewsLeft(data.optString("id"), data.optInt("viewsLeft", 0))) reload()
            }
            "message-edited" -> {
                val cid = Store.applyEdit(
                    data.optString("id"),
                    data.optString("text"),
                    data.optLong("editedAt")
                )
                if (cid == contact.id) reload()
            }
            "call-offer" -> {
                val from = data.optString("from")
                if (from.isBlank() || from != contact.phone) return
                com.smarcalc.not.util.Notifier.postCallCover(this, from)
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

    private fun handleIncoming(m: JSONObject) {
        val from = m.optString("from")
        val sid = m.optString("id")
        val clientId = m.optString("clientId")
        if (from == Store.phone) {
            if (clientId.isNotEmpty() && sid.isNotEmpty()) {
                Store.applyServerId(clientId, sid)
                reload()
            }
            return
        }
        if (from.isBlank()) return

        if (from != contact.phone) {
            val other = Store.contactByPhone(from) ?: Store.addContact(from, from)
            if (m.optString("type") == "sticker") {
                val p = StickerStore.saveBase64(this, m.optString("data"))?.absolutePath
                if (p == null) return
                Store.addMessage(
                    other.id, "", false, m.optLong("ts", System.currentTimeMillis()),
                    markUnread = true, type = "sticker", mediaPath = p,
                    ttlMs = m.optLong("ttl"), viewLimit = m.optInt("viewLimit"), id = sid,
                    edited = m.optBoolean("edited"), editedAt = m.optLong("editedAt"),
                    replyId = m.optString("replyId"), replyFrom = m.optString("replyFrom"),
                    replyText = m.optString("replyText"), replyType = m.optString("replyType", "text")
                )
            } else {
                Store.addMessage(
                    other.id, m.optString("text"), false,
                    m.optLong("ts", System.currentTimeMillis()), markUnread = true,
                    ttlMs = m.optLong("ttl"), viewLimit = m.optInt("viewLimit"), id = sid,
                    edited = m.optBoolean("edited"), editedAt = m.optLong("editedAt"),
                    replyId = m.optString("replyId"), replyFrom = m.optString("replyFrom"),
                    replyText = m.optString("replyText"), replyType = m.optString("replyType", "text")
                )
            }
            com.smarcalc.not.util.Notifier.postCoded(
                this,
                "P. ${Fmt.initialsOf(other.name)} = ${Store.unreadCount(other.id)}",
                other.id
            )
            return
        }

        val type = m.optString("type", "text")
        var path = ""
        if (type == "sticker") {
            path = StickerStore.saveBase64(this, m.optString("data"))?.absolutePath ?: return
        }
        Store.addMessage(
            contact.id, m.optString("text"), false,
            m.optLong("ts", System.currentTimeMillis()), markUnread = false,
            type = type, mediaPath = path,
            ttlMs = m.optLong("ttl"), viewLimit = m.optInt("viewLimit"), id = sid,
            edited = m.optBoolean("edited"), editedAt = m.optLong("editedAt"),
            replyId = m.optString("replyId"), replyFrom = m.optString("replyFrom"),
            replyText = m.optString("replyText"), replyType = m.optString("replyType", "text")
        )
        reload(animateLast = true)
        Store.markRead(contact.id)
    }

    private fun showViewOnce(m: Message) {
        val builder = com.smarcalc.not.util.Dialogs.builder(this)
            .setTitle("Sekali lihat · sisa ${m.viewsLeft}×")
            .setPositiveButton("Tutup", null)
        if (m.type == "sticker") {
            val iv = ImageView(this)
            val pad = (24 * resources.displayMetrics.density).toInt()
            iv.setPadding(pad, pad, pad, pad)
            Ui.loadSticker(iv, m.mediaPath)
            builder.setView(iv)
        } else {
            builder.setMessage(m.text)
        }
        val dialog = builder.create()
        dialog.setOnDismissListener {
            Store.consumeView(m.id)
            ChatClient.sendViewed(m.id)
            reload()
        }
        dialog.show()
    }

    private inner class MessageAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            return if (viewType == TYPE_DATE) {
                DateVH(layoutInflater.inflate(R.layout.item_date_chip, parent, false))
            } else {
                VH(layoutInflater.inflate(R.layout.item_message, parent, false))
            }
        }

        override fun getItemViewType(position: Int): Int =
            if (rows[position] is String) TYPE_DATE else TYPE_MSG

        override fun getItemCount(): Int = rows.size

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            if (holder is DateVH) {
                holder.tv.text = rows[position] as String
                return
            }
            holder as VH
            val m = rows[position] as Message
            val t = Store.theme
            val item = holder.itemView
            if (animateFrom >= 0 && position >= animateFrom) {
                item.alpha = 0f
                item.translationY = 24f * item.resources.displayMetrics.density
                item.animate().alpha(1f).translationY(0f).setDuration(180).start()
            } else {
                item.alpha = 1f
                item.translationY = 0f
            }
            val mine = m.fromMe
            holder.root.gravity = if (mine) Gravity.END else Gravity.START
            holder.bubble.background = Ui.bubble(t, mine)
            holder.time.setTextColor(Ui.bubbleTime(t))
            val longClick = View.OnLongClickListener {
                showMessageMenu(m)
                true
            }
            holder.bubble.setOnLongClickListener(longClick)
            holder.text.setOnLongClickListener(longClick)
            holder.sticker.setOnLongClickListener(longClick)
            holder.root.setOnLongClickListener(longClick)

            if (m.replyId.isNotBlank()) {
                holder.quoteBox.visibility = View.VISIBLE
                holder.quoteName.text = senderLabel(m.replyFrom)
                holder.quoteName.setTextColor(t.accent)
                holder.quoteText.text = if (m.replyType == "sticker") "Stiker" else m.replyText
            } else {
                holder.quoteBox.visibility = View.GONE
            }

            val locked = !mine && m.viewLimit > 0 && m.viewsLeft > 0
            val sticker = m.type == "sticker"

            if (sticker && !locked) {
                holder.text.visibility = View.GONE
                holder.sticker.visibility = View.VISIBLE
                Ui.loadSticker(holder.sticker, m.mediaPath)
            } else {
                holder.sticker.visibility = View.GONE
                holder.sticker.setImageDrawable(null)
                holder.text.visibility = View.VISIBLE
                holder.text.setTextColor(Ui.bubbleText(t))
                holder.text.text = when {
                    locked -> "🔒 Ketuk untuk lihat (${m.viewsLeft}×)"
                    else -> m.text
                }
                holder.text.setOnClickListener(
                    if (locked) View.OnClickListener { showViewOnce(m) } else null
                )
            }

            val suffix = when {
                m.viewLimit > 0 && !mine -> " · ${m.viewsLeft}×"
                m.viewLimit > 0 -> " · ${m.viewLimit}×"
                else -> ""
            }
            val editedSuffix = if (m.edited) " · Diedit " + Fmt.chatTime(m.editedAt) else ""
            holder.time.text = if (mine) {
                Fmt.chatTime(m.ts) + " ✓✓" + suffix + editedSuffix
            } else {
                Fmt.chatTime(m.ts) + suffix + editedSuffix
            }
        }

        inner class VH(v: View) : RecyclerView.ViewHolder(v) {
            val root: LinearLayout = v as LinearLayout
            val bubble: LinearLayout = v.findViewById(R.id.bubble)
            val text: TextView = v.findViewById(R.id.tvText)
            val sticker: ImageView = v.findViewById(R.id.ivSticker)
            val time: TextView = v.findViewById(R.id.tvTime)
            val quoteBox: LinearLayout = v.findViewById(R.id.quoteBox)
            val quoteName: TextView = v.findViewById(R.id.tvQuoteName)
            val quoteText: TextView = v.findViewById(R.id.tvQuoteText)
        }

        inner class DateVH(v: View) : RecyclerView.ViewHolder(v) {
            val tv: TextView = v.findViewById(R.id.tvDate)
        }
    }

    private inner class PickerAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

        private var emojis: List<String> = emptyList()
        private var files: List<File> = emptyList()
        private var stickerMode = false

        fun submitEmojis(list: List<String>) {
            emojis = list
            stickerMode = false
            notifyDataSetChanged()
        }

        fun submitStickers(list: List<File>) {
            files = list
            stickerMode = true
            notifyDataSetChanged()
        }

        override fun getItemCount(): Int = if (stickerMode) files.size else emojis.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            return if (viewType == 0) {
                val v = layoutInflater.inflate(R.layout.item_emoji, parent, false)
                EmojiVH(v)
            } else {
                val v = layoutInflater.inflate(R.layout.item_sticker_pick, parent, false)
                StickerVH(v)
            }
        }

        override fun getItemViewType(position: Int): Int = if (stickerMode) 1 else 0

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            if (holder is EmojiVH) {
                val e = emojis[position]
                holder.tv.text = e
                holder.tv.setOnClickListener { insertEmoji(e) }
            } else if (holder is StickerVH) {
                val f = files[position]
                Ui.loadSticker(holder.iv, f.absolutePath)
                holder.iv.setOnClickListener { sendSticker(f) }
                holder.iv.setOnLongClickListener {
                    com.smarcalc.not.util.Dialogs.builder(this@ConversationActivity)
                        .setMessage("Hapus stiker ini?")
                        .setPositiveButton("Hapus") { _, _ ->
                            StickerStore.delete(this@ConversationActivity, f.absolutePath)
                            stickers = StickerStore.list(this@ConversationActivity)
                            submitStickers(stickers)
                        }
                        .setNegativeButton("Batal", null)
                        .show()
                    true
                }
            }
        }

        inner class EmojiVH(v: View) : RecyclerView.ViewHolder(v) {
            val tv: TextView = v.findViewById(R.id.tvEmoji)
        }

        inner class StickerVH(v: View) : RecyclerView.ViewHolder(v) {
            val iv: ImageView = v.findViewById(R.id.ivSticker)
        }
    }

    private fun insertEmoji(emoji: String) {
        pushRecentEmoji(emoji)
        if (emojiQuery.isEmpty()) applyEmojiFilter()
        val et = b.etMessage
        val start = et.selectionStart.coerceAtLeast(0)
        val end = et.selectionEnd.coerceAtLeast(0)
        val text = et.text?.toString().orEmpty()
        val sb = StringBuilder(text)
        sb.replace(minOf(start, end), maxOf(start, end), emoji)
        et.setText(sb.toString())
        et.setSelection(minOf(start, end) + emoji.length)
    }
}
