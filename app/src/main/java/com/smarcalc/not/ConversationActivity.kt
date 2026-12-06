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
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.provider.ContactsContract
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.core.content.FileProvider
import com.smarcalc.not.data.Contact
import com.smarcalc.not.data.Message
import com.smarcalc.not.data.Store
import com.smarcalc.not.data.Themes
import com.smarcalc.not.databinding.ActivityConversationBinding
import com.smarcalc.not.net.ChatClient
import com.smarcalc.not.util.Fmt
import com.smarcalc.not.util.MessageCodec
import com.smarcalc.not.util.Nav
import com.smarcalc.not.util.StickerStore
import com.smarcalc.not.util.Ui
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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

    // ---------- Lampiran: galeri, kamera, dokumen, kontak, polling, acara, lokasi, files ----------

    private var pendingCamFile: File? = null

    private val pickMedia = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        for (u in uris) {
            val mime = contentResolver.getType(u) ?: ""
            sendFromUri(u, if (mime.startsWith("video")) "doc" else "image")
        }
    }
    private val pickDoc = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) sendFromUri(uri, "doc")
    }
    private val takePicture = registerForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        if (ok) {
            val f = pendingCamFile
            if (f != null && f.exists() && f.length() > 0) {
                sendRich("image", "", MessageCodec.base64File(f), f.absolutePath)
            } else {
                Toast.makeText(this, "Foto tidak tersimpan", Toast.LENGTH_SHORT).show()
            }
        }
    }
    private val camPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) launchCameraCapture() else Toast.makeText(this, "Izin kamera ditolak", Toast.LENGTH_SHORT).show()
    }
    private val pickContact = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode != RESULT_OK) return@registerForActivityResult
        val uri = result.data?.data ?: return@registerForActivityResult
        var name = ""
        var number = ""
        try {
            contentResolver.query(
                uri,
                arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER),
                null, null, null
            )?.use { c ->
                if (c.moveToFirst()) {
                    name = c.getString(0) ?: ""
                    number = c.getString(1) ?: ""
                }
            }
        } catch (_: Exception) {}
        if (number.isBlank()) {
            Toast.makeText(this, "Kontak ini tidak punya nomor", Toast.LENGTH_SHORT).show()
            return@registerForActivityResult
        }
        val displayName = name.ifBlank { number }
        val data = JSONObject().put("name", displayName).put("phone", number).toString()
        sendRich("contact", displayName, data, data)
    }
    private val contactPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) launchContactPicker() else Toast.makeText(this, "Izin kontak ditolak", Toast.LENGTH_SHORT).show()
    }
    private val pollResult = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode != RESULT_OK) return@registerForActivityResult
        val dataIntent = result.data ?: return@registerForActivityResult
        val q = dataIntent.getStringExtra(PollComposerActivity.EXTRA_QUESTION) ?: return@registerForActivityResult
        val opts = dataIntent.getStringArrayListExtra(PollComposerActivity.EXTRA_OPTIONS) ?: arrayListOf()
        val multi = dataIntent.getBooleanExtra(PollComposerActivity.EXTRA_MULTI, true)
        val arr = JSONArray()
        for (o in opts) arr.put(o)
        val payload = JSONObject()
            .put("q", q)
            .put("opts", arr)
            .put("multi", multi)
            .put("votes", JSONObject())
            .toString()
        sendRich("poll", q, payload, payload)
    }
    private val eventResult = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode != RESULT_OK) return@registerForActivityResult
        val dataIntent = result.data ?: return@registerForActivityResult
        val name = dataIntent.getStringExtra(EventComposerActivity.EXTRA_NAME) ?: return@registerForActivityResult
        val payload = JSONObject()
            .put("name", name)
            .put("desc", dataIntent.getStringExtra(EventComposerActivity.EXTRA_DESC) ?: "")
            .put("ts", dataIntent.getLongExtra(EventComposerActivity.EXTRA_TS, 0L))
            .put("endTs", dataIntent.getLongExtra(EventComposerActivity.EXTRA_END_TS, 0L))
            .put("location", dataIntent.getStringExtra(EventComposerActivity.EXTRA_LOCATION) ?: "")
            .put("callLink", dataIntent.getBooleanExtra(EventComposerActivity.EXTRA_CALL_LINK, false))
            .put("reminderMin", dataIntent.getIntExtra(EventComposerActivity.EXTRA_REMINDER_MIN, 60))
            .put("guestPlus", dataIntent.getBooleanExtra(EventComposerActivity.EXTRA_GUEST_PLUS, false))
            .put("emoji", dataIntent.getStringExtra(EventComposerActivity.EXTRA_EMOJI) ?: "✉️")
            .put("host", Store.userName.ifBlank { Store.phone })
            .toString()
        sendRich("event", name, payload, payload)
    }
    private val locationResult = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode != RESULT_OK) return@registerForActivityResult
        val dataIntent = result.data ?: return@registerForActivityResult
        val lat = dataIntent.getDoubleExtra(LocationActivity.EXTRA_LAT, 0.0)
        val lng = dataIntent.getDoubleExtra(LocationActivity.EXTRA_LNG, 0.0)
        val label = dataIntent.getStringExtra(LocationActivity.EXTRA_LABEL) ?: "Lokasi"
        val address = dataIntent.getStringExtra(LocationActivity.EXTRA_ADDRESS) ?: ""
        val payload = JSONObject()
            .put("lat", lat)
            .put("lng", lng)
            .put("label", label)
            .put("address", address)
            .toString()
        sendRich("location", label, payload, payload)
    }
    private val filesResult = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode != RESULT_OK) return@registerForActivityResult
        val dataIntent = result.data ?: return@registerForActivityResult
        val uriStr = dataIntent.getStringExtra(FilesActivity.EXTRA_URI) ?: return@registerForActivityResult
        val kind = dataIntent.getStringExtra(FilesActivity.EXTRA_KIND) ?: "doc"
        sendFromUri(Uri.parse(uriStr), kind)
    }

    private fun sendRich(type: String, text: String, data: String, localPath: String) {
        val ttl = Store.ttlFor(contact.id)
        val view = Store.viewFor(contact.id)
        val reply = replyingTo
        val m = Store.addMessage(
            contact.id, text, fromMe = true, type = type, mediaPath = localPath,
            ttlMs = ttl, viewLimit = view,
            replyId = reply?.id ?: "",
            replyFrom = if (reply != null) (if (reply.fromMe) Store.phone else contact.phone) else "",
            replyText = if (reply != null) replyPreviewText(reply) else "",
            replyType = reply?.type ?: "text"
        )
        reload(animateLast = true)
        clearReply()
        if (contact.phone.isNotBlank()) {
            ChatClient.send(
                contact.phone, text, ttl, view, m.id, type, data,
                reply?.id ?: "",
                if (reply != null) (if (reply.fromMe) Store.phone else contact.phone) else "",
                if (reply != null) replyPreviewText(reply) else "",
                reply?.type ?: "text"
            )
        }
    }

    private fun sendFromUri(uri: Uri, kind: String) {
        Toast.makeText(this, "Menyiapkan lampiran…", Toast.LENGTH_SHORT).show()
        Thread {
            val f = MessageCodec.copyUriToFile(this, uri)
            if (f == null) {
                runOnUiThread { Toast.makeText(this, "Gagal membaca file", Toast.LENGTH_SHORT).show() }
                return@Thread
            }
            if (f.length() > 2_600_000) {
                runOnUiThread { Toast.makeText(this, "File terlalu besar (maks ±2,6 MB)", Toast.LENGTH_LONG).show() }
                return@Thread
            }
            val name = MessageCodec.displayName(this, uri)
            val type = when (kind) {
                "image" -> "image"
                "audio" -> "audio"
                else -> "doc"
            }
            val text = if (type == "image") "" else name
            val b64 = MessageCodec.base64File(f)
            runOnUiThread { sendRich(type, text, b64, f.absolutePath) }
        }.start()
    }

    private fun launchCameraCapture() {
        try {
            val f = File(MessageCodec.mediaDir(this), "cam_${System.currentTimeMillis()}.jpg")
            pendingCamFile = f
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", f)
            takePicture.launch(uri)
        } catch (_: Exception) {
            Toast.makeText(this, "Kamera tidak tersedia", Toast.LENGTH_SHORT).show()
        }
    }

    private fun launchContactPicker() {
        try {
            val intent = Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI)
            pickContact.launch(intent)
        } catch (_: Exception) {
            Toast.makeText(this, "Pemilih kontak tidak tersedia", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showAttachSheet() {
        val dp = resources.displayMetrics.density
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((16 * dp).toInt(), (8 * dp).toInt(), (16 * dp).toInt(), (20 * dp).toInt())
        }
        val dialog = com.smarcalc.not.util.Dialogs.builder(this)
            .setTitle("Lampiran")
            .setView(root)
            .create()
        fun cell(icon: String, label: String, action: () -> Unit): LinearLayout {
            return LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                setPadding((4 * dp).toInt(), (10 * dp).toInt(), (4 * dp).toInt(), (10 * dp).toInt())
                setBackgroundResource(android.R.drawable.list_selector_background)
                val iv = TextView(context).apply {
                    text = icon
                    textSize = 26f
                    gravity = Gravity.CENTER
                    layoutParams = android.widget.LinearLayout.LayoutParams((56 * dp).toInt(), (56 * dp).toInt()).apply {
                        gravity = Gravity.CENTER_HORIZONTAL
                    }
                    background = android.graphics.drawable.GradientDrawable().apply {
                        shape = android.graphics.drawable.GradientDrawable.OVAL
                        setColor(0xFF202C33.toInt())
                    }
                }
                val tv = TextView(context).apply {
                    text = label
                    textSize = 12f
                    setTextColor(0xFFE9EDEF.toInt())
                    gravity = Gravity.CENTER
                    setPadding(0, (6 * dp).toInt(), 0, 0)
                }
                addView(iv)
                addView(tv)
                setOnClickListener {
                    dialog.dismiss()
                    action()
                }
            }
        }
        val rows = listOf(
            listOf(
                Triple("🖼", "Galeri") { pickMedia.launch(arrayOf("image/*", "video/*")) },
                Triple("📷", "Kamera") {
                    if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                        launchCameraCapture()
                    } else camPermission.launch(Manifest.permission.CAMERA)
                },
                Triple("📍", "Lokasi") {
                    locationResult.launch(
                        Intent(this, LocationActivity::class.java).putExtra(LocationActivity.EXTRA_PHONE, contact.phone)
                    )
                },
                Triple("👤", "Kontak") {
                    if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED) {
                        launchContactPicker()
                    } else contactPermission.launch(Manifest.permission.READ_CONTACTS)
                }
            ),
            listOf(
                Triple("📄", "Dokumen") { pickDoc.launch(arrayOf("*/*")) },
                Triple("📊", "Polling") { pollResult.launch(Intent(this, PollComposerActivity::class.java)) },
                Triple("📅", "Acara") { eventResult.launch(Intent(this, EventComposerActivity::class.java)) },
                Triple("✨", "Gambar AI") { showAiImageDialog() }
            ),
            listOf(
                Triple("🗂", "Files") { filesResult.launch(Intent(this, FilesActivity::class.java)) },
                Triple("😊", "Stiker") { showPicker("sticker") }
            )
        )
        for (rowItems in rows) {
            val rowLayout = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
                )
            }
            for ((icon, label, action) in rowItems) rowLayout.addView(cell(icon, label, action))
            // Isi sisa baris terakhir agar rata
            repeat(4 - rowItems.size) {
                rowLayout.addView(LinearLayout(this).apply {
                    layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
                })
            }
            root.addView(rowLayout)
        }
        dialog.show()
    }

    private fun showAiImageDialog() {
        val input = EditText(this).apply {
            hint = "Jelaskan gambar… (mis. kucing oranye di taman)"
            setSingleLine(false)
            minHeight = (90 * resources.displayMetrics.density).toInt()
        }
        com.smarcalc.not.util.Dialogs.builder(this)
            .setTitle("Gambar AI")
            .setMessage("Gambar dibuat lokal dari teks Anda (gradiens + tipografi), lalu dikirim sebagai foto.")
            .setView(input)
            .setPositiveButton("Buat & kirim") { _, _ ->
                val prompt = input.text.toString().trim()
                if (prompt.isEmpty()) {
                    Toast.makeText(this, "Tulis deskripsi gambar dulu", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                Thread {
                    val f = makeAiImage(prompt)
                    if (f == null) {
                        runOnUiThread { Toast.makeText(this, "Gagal membuat gambar", Toast.LENGTH_SHORT).show() }
                    } else {
                        val b64 = MessageCodec.base64File(f)
                        runOnUiThread { sendRich("image", prompt.take(80), b64, f.absolutePath) }
                    }
                }.start()
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun makeAiImage(prompt: String): File? {
        return try {
            val seed = prompt.hashCode().toLong()
            val rnd = java.util.Random(seed)
            val w = 720; val h = 720
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            val top = android.graphics.Color.HSVToColor(floatArrayOf(rnd.nextFloat() * 360f, 0.55f, 0.45f))
            val bottom = android.graphics.Color.HSVToColor(floatArrayOf(rnd.nextFloat() * 360f, 0.65f, 0.75f))
            val grad = android.graphics.LinearGradient(
                0f, 0f, w.toFloat(), h.toFloat(), top, bottom, android.graphics.Shader.TileMode.CLAMP
            )
            val bgPaint = Paint().apply { shader = grad }
            canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bgPaint)
            val circlePaint = Paint().apply { color = 0x33FFFFFF }
            repeat(14) {
                val r = 30f + rnd.nextFloat() * 130f
                canvas.drawCircle(rnd.nextFloat() * w, rnd.nextFloat() * h, r, circlePaint)
            }
            val emojiPaint = Paint().apply {
                textSize = 180f
                textAlign = Paint.Align.CENTER
                color = android.graphics.Color.WHITE
            }
            val emojis = listOf("✨", "🎨", "🖼️", "🌈", "🎆", "💫")
            canvas.drawText(emojis[kotlin.math.abs(seed.toInt()) % emojis.size], w / 2f, h * 0.42f, emojiPaint)
            val textPaint = Paint().apply {
                textSize = 40f
                textAlign = Paint.Align.CENTER
                isAntiAlias = true
                setShadowLayer(6f, 0f, 2f, android.graphics.Color.BLACK)
                color = android.graphics.Color.WHITE
                typeface = android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD)
            }
            // Bungkus teks per baris
            val words = prompt.split(" ")
            val lines = mutableListOf<String>()
            var line = ""
            for (word in words) {
                val trial = if (line.isEmpty()) word else "$line $word"
                if (textPaint.measureText(trial) > w - 120 && line.isNotEmpty()) {
                    lines.add(line); line = word
                } else line = trial
            }
            if (line.isNotEmpty()) lines.add(line)
            var y = h * 0.62f
            for (l in lines.take(5)) {
                canvas.drawText(l, w / 2f, y, textPaint)
                y += 52f
            }
            val f = File(MessageCodec.mediaDir(this), "ai_${System.currentTimeMillis()}.png")
            f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 90, it) }
            bmp.recycle()
            if (f.length() > 0) f else null
        } catch (_: Exception) {
            null
        }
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
        b.recycler.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                updateStickyDate()
            }
        })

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
        b.btnAttach.setOnClickListener { showAttachSheet() }
        b.btnCamera.setOnClickListener {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                launchCameraCapture()
            } else camPermission.launch(Manifest.permission.CAMERA)
        }
        b.avatar.setOnClickListener { showContactInfo() }
        b.tvName.setOnClickListener { showContactInfo() }
        b.etMessage.setOnKeyListener { _, keyCode, event ->
            if (Store.enterSend && keyCode == android.view.KeyEvent.KEYCODE_ENTER &&
                event.action == android.view.KeyEvent.ACTION_DOWN
            ) {
                sendText()
                true
            } else false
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
        b.recycler.post { updateStickyDate() }
    }

    private val stickyFadeRunnable = object : Runnable {
        override fun run() {
            // Sembunyikan hanya bila masih di bawah hari ini (gaya WhatsApp: fade saat idle di pesan terbaru).
            val lm = b.recycler.layoutManager as? LinearLayoutManager ?: return
            val lastChild = lm.findViewByPosition(rows.size - 1)
            val atBottom = lastChild != null &&
                kotlin.math.abs(lastChild.bottom - (b.recycler.height - b.recycler.paddingBottom)) <= 4
            if (atBottom) {
                b.tvStickyDate.visibility = View.GONE
            }
        }
    }

    /** Box tanggal sticky di atas daftar chat (gaya WhatsApp): menempel di atas-tengah,
     *  isinya tanggal pesan pertama yang terlihat, berganti saat hari berganti, dan
     *  terdorong saat divider tanggal berikutnya mendekat. */
    private fun updateStickyDate() {
        val lm = b.recycler.layoutManager as? LinearLayoutManager ?: return
        val firstPos = lm.findFirstVisibleItemPosition()
        if (firstPos == RecyclerView.NO_POSITION || firstPos !in rows.indices) {
            b.tvStickyDate.visibility = View.GONE
            return
        }
        // Tanggal dari pesan pertama yang terlihat (lewati baris divider bila perlu).
        var msgPos = firstPos
        while (msgPos < rows.size && rows[msgPos] !is Message) msgPos++
        if (msgPos >= rows.size) {
            b.tvStickyDate.visibility = View.GONE
            return
        }
        val msg = rows[msgPos] as Message
        b.tvStickyDate.text = Fmt.stickyLabel(msg.ts)
        b.tvStickyDate.visibility = View.VISIBLE
        // Efek "terdorong" saat divider tanggal berikutnya mendekat ke atas.
        b.tvStickyDate.translationY = 0f
        val chipH = b.tvStickyDate.height
        if (chipH > 0) {
            val dp = resources.displayMetrics.density
            val topLimit = chipH + (10 * dp).toInt()
            for (p in msgPos until rows.size) {
                if (rows[p] is String) {
                    val child = lm.findViewByPosition(p) ?: break
                    if (child.top < topLimit) {
                        b.tvStickyDate.translationY = (child.top - topLimit).toFloat()
                    }
                    break
                }
            }
        }
        // Di pesan terbaru hari ini, box memudar setelah idle di posisi paling bawah (seperti WhatsApp).
        handler.removeCallbacks(stickyFadeRunnable)
        val lastChild = lm.findViewByPosition(rows.size - 1)
        val atBottom = lastChild != null &&
            kotlin.math.abs(lastChild.bottom - (b.recycler.height - b.recycler.paddingBottom)) <= 4
        if (atBottom && Fmt.isToday(msg.ts)) {
            handler.postDelayed(stickyFadeRunnable, 1800)
        }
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
        val popup = android.widget.PopupMenu(androidx.appcompat.view.ContextThemeWrapper(this, R.style.Theme_SmartCalc_PopupDark), b.btnMore)
        popup.menu.add(0, 1, 0, "Grup baru")
        popup.menu.add(0, 2, 1, "Lihat kontak")
        popup.menu.add(0, 3, 2, "Cari")
        popup.menu.add(0, 4, 3, "Media, tautan, dan dok")
        popup.menu.add(0, 5, 4, if (Store.isMuted(contact.id)) "Nyatakan notifikasi" else "Bisukan notifikasi")
        popup.menu.add(0, 6, 5, "Pesan sementara")
        popup.menu.add(0, 7, 6, "Tema chat")
        val other = popup.menu.addSubMenu(0, 8, 7, "Lainnya")
        other.add(0, 101, 0, "Laporkan")
        other.add(0, 102, 1, if (Store.isBlocked(contact.id)) "Buka blokir" else "Blokir")
        other.add(0, 103, 2, "Bersihkan chat")
        other.add(0, 104, 3, "Ekspor chat")
        other.add(0, 105, 4, "Tambah pintasan")
        other.add(0, 106, 5, "Tambahkan ke Daftar")
        popup.setOnMenuItemClickListener {
            when (it.itemId) {
                1 -> { Toast.makeText(this, "Grup belum tersedia di versi ini", Toast.LENGTH_SHORT).show(); true }
                2 -> { showContactInfo(); true }
                3 -> { Nav.open(this, Intent(this, SearchActivity::class.java)); true }
                4 -> { showMediaList(); true }
                5 -> {
                    val muted = !Store.isMuted(contact.id)
                    Store.setMuted(contact.id, muted)
                    Toast.makeText(this, if (muted) "Notifikasi dibisukan" else "Notifikasi dinyalakan", Toast.LENGTH_SHORT).show()
                    true
                }
                6 -> { showTtlDialog(); true }
                7 -> { showThemeDialog(); true }
                101 -> { confirmReport(); true }
                102 -> { toggleBlock(); true }
                103 -> { confirmClearChat(); true }
                104 -> { exportChat(); true }
                105 -> { addHomeShortcut(); true }
                106 -> { showAddToListDialog(); true }
                else -> false
            }
        }
        popup.show()
    }

    private fun showContactInfo() {
        val detail = buildString {
            append(contact.name)
            if (contact.phone.isNotBlank()) append("\n").append(contact.phone)
            append("\n").append(if (ChatClient.connected) "Online" else "Terakhir dilihat baru saja (mode offline)")
            append("\nBisukan: ").append(if (Store.isMuted(contact.id)) "Ya" else "Tidak")
            append("\nDiblokir: ").append(if (Store.isBlocked(contact.id)) "Ya" else "Tidak")
        }
        com.smarcalc.not.util.Dialogs.builder(this)
            .setTitle("Kontak")
            .setMessage(detail)
            .setPositiveButton("Panggilan suara") { _, _ -> startCall(audioOnly = true) }
            .setNeutralButton("Panggilan video") { _, _ -> startCall(audioOnly = false) }
            .setNegativeButton("Tutup", null)
            .show()
    }

    private fun showThemeDialog() {
        val labels = Themes.ALL.map { it.label }.toTypedArray()
        val cur = Themes.ALL.indexOfFirst { it.id == Store.themeId }.let { if (it < 0) 0 else it }
        com.smarcalc.not.util.Dialogs.builder(this)
            .setTitle("Tema chat")
            .setSingleChoiceItems(labels, cur) { d, which ->
                Store.themeId = Themes.ALL[which].id
                Store.save()
                Ui.applyChat(this, b.root)
                reload()
                updateChatIcons()
                d.dismiss()
                Toast.makeText(this, "Tema ${Themes.ALL[which].label} diterapkan", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Tutup", null)
            .show()
    }

    private fun showMediaList() {
        val media = messages.filter { it.type == "image" || it.type == "doc" || it.type == "audio" }
        if (media.isEmpty()) {
            Toast.makeText(this, "Belum ada media di chat ini", Toast.LENGTH_SHORT).show()
            return
        }
        val labels = media.map { m ->
            val name = m.text.ifBlank { File(m.mediaPath).name }
            "${Fmt.dayLabel(m.ts)} • $name"
        }.toTypedArray()
        com.smarcalc.not.util.Dialogs.builder(this)
            .setTitle("Media, tautan, dan dok (${media.size})")
            .setItems(labels) { _, which -> openMedia(media[which]) }
            .show()
    }

    private fun confirmReport() {
        com.smarcalc.not.util.Dialogs.builder(this)
            .setTitle("Laporkan ${contact.name}")
            .setMessage("Laporan dikirim dan kontak akan diblokir di perangkat ini.")
            .setPositiveButton("Laporkan") { _, _ ->
                Store.setBlocked(contact.id, true)
                Toast.makeText(this, "Laporan terkirim. ${contact.name} diblokir.", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun toggleBlock() {
        if (Store.isBlocked(contact.id)) {
            Store.setBlocked(contact.id, false)
            Toast.makeText(this, "${contact.name} dibuka blokirnya", Toast.LENGTH_SHORT).show()
        } else {
            com.smarcalc.not.util.Dialogs.builder(this)
                .setTitle("Blokir ${contact.name}?")
                .setMessage("Anda tidak akan menerima pesan dari kontak ini dan notifikasinya dibisukan.")
                .setPositiveButton("Blokir") { _, _ ->
                    Store.setBlocked(contact.id, true)
                    Toast.makeText(this, "${contact.name} diblokir", Toast.LENGTH_SHORT).show()
                }
                .setNegativeButton("Batal", null)
                .show()
        }
    }

    private fun confirmClearChat() {
        com.smarcalc.not.util.Dialogs.builder(this)
            .setTitle("Bersihkan chat")
            .setMessage("Semua pesan dengan ${contact.name} dihapus dari perangkat ini.")
            .setPositiveButton("Bersihkan") { _, _ ->
                Store.clearConversation(contact.id)
                reload()
                Toast.makeText(this, "Chat dibersihkan", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun exportChat() {
        if (messages.isEmpty()) {
            Toast.makeText(this, "Belum ada pesan untuk diekspor", Toast.LENGTH_SHORT).show()
            return
        }
        val body = buildString {
            append("Ekspor chat dengan ").append(contact.name)
            if (contact.phone.isNotBlank()) append(" (").append(contact.phone).append(")")
            append("\n\n")
            for (m in messages) {
                append(Fmt.dayLabel(m.ts)).append(" ").append(Fmt.chatTime(m.ts)).append(" ")
                append(if (m.fromMe) "Saya" else contact.name).append(": ")
                append(MessageCodec.previewLabel(m.type, m.text))
                if (m.edited) append(" (diedit)")
                append("\n")
            }
        }
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Chat ${contact.name}")
            putExtra(Intent.EXTRA_TEXT, body)
        }
        startActivity(Intent.createChooser(send, "Ekspor chat"))
    }

    private fun addHomeShortcut() {
        try {
            val intent = Intent(this, ConversationActivity::class.java).apply {
                action = Intent.ACTION_VIEW
                putExtra(EXTRA_CONTACT_ID, contact.id)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            }
            val info = androidx.core.content.pm.ShortcutInfoCompat.Builder(this, "chat-" + contact.id)
                .setShortLabel(contact.name.take(18).ifBlank { "Chat" })
                .setLongLabel("Chat ${contact.name}")
                .setIcon(androidx.core.graphics.drawable.IconCompat.createWithResource(this, R.drawable.ic_launcher))
                .setIntent(intent)
                .build()
            val ok = androidx.core.content.pm.ShortcutManagerCompat.requestPinShortcut(this, info, null)
            Toast.makeText(
                this,
                if (ok) "Pintasan diminta — terima di layar utama" else "Perangkat tidak mendukung pintasan layar utama",
                Toast.LENGTH_LONG
            ).show()
        } catch (e: Exception) {
            Toast.makeText(this, "Gagal membuat pintasan: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showAddToListDialog() {
        val lists = Store.customLists()
        val items = mutableListOf<String>()
        for (l in lists) items.add(l.name)
        items.add("Daftar baru…")
        com.smarcalc.not.util.Dialogs.builder(this)
            .setTitle("Tambahkan ke Daftar")
            .setItems(items.toTypedArray()) { _, which ->
                if (which < lists.size) {
                    if (Store.addToCustomList(lists[which].id, contact.id)) {
                        Toast.makeText(this, "${contact.name} ditambahkan ke ${lists[which].name}", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(this, "Sudah ada di daftar itu", Toast.LENGTH_SHORT).show()
                    }
                } else {
                    askNewListName()
                }
            }
            .show()
    }

    private fun askNewListName() {
        val input = android.widget.EditText(this).apply {
            hint = "Nama daftar (mis. Keluarga)"
        }
        com.smarcalc.not.util.Dialogs.builder(this)
            .setTitle("Daftar baru")
            .setView(input)
            .setPositiveButton("Buat") { _, _ ->
                val name = input.text.toString().trim()
                if (name.isEmpty()) {
                    Toast.makeText(this, "Nama daftar kosong", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                Store.addCustomList(name, listOf(contact.id))
                Toast.makeText(this, "Daftar $name dibuat", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun replyPreviewText(m: Message): String =
        MessageCodec.previewLabel(m.type, m.text).take(120)

    private fun decodeSampled(path: String, maxDim: Int = 900): Bitmap? {
        return try {
            val opts = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            android.graphics.BitmapFactory.decodeFile(path, opts)
            var sample = 1
            while (opts.outWidth / sample > maxDim * 2 || opts.outHeight / sample > maxDim * 2) sample *= 2
            var bmp = android.graphics.BitmapFactory.decodeFile(
                path, android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }
            ) ?: return null
            if (bmp.width > maxDim || bmp.height > maxDim) {
                val scale = maxDim.toFloat() / maxOf(bmp.width, bmp.height)
                val scaled = Bitmap.createScaledBitmap(
                    bmp, (bmp.width * scale).toInt().coerceAtLeast(1),
                    (bmp.height * scale).toInt().coerceAtLeast(1), true
                )
                if (scaled !== bmp) bmp.recycle()
                bmp = scaled
            }
            bmp
        } catch (_: Exception) {
            null
        }
    }

    private fun openMedia(m: Message) {
        when (m.type) {
            "image", "sticker" -> showImageDialog(m)
            "doc", "audio" -> openFileExternally(m)
            "location" -> openLocationExternally(m)
            "contact" -> showContactCardDialog(m)
            "event" -> showEventDialog(m)
            else -> Toast.makeText(this, MessageCodec.previewLabel(m.type, m.text), Toast.LENGTH_SHORT).show()
        }
    }

    private fun showImageDialog(m: Message) {
        val iv = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            adjustViewBounds = true
        }
        val bmp = decodeSampled(m.mediaPath, 1400)
        if (bmp != null) iv.setImageBitmap(bmp) else Ui.loadSticker(iv, m.mediaPath)
        com.smarcalc.not.util.Dialogs.builder(this)
            .setTitle(m.text.ifBlank { "Foto" })
            .setView(iv)
            .setPositiveButton("Tutup", null)
            .show()
    }

    private fun openFileExternally(m: Message) {
        try {
            val f = File(m.mediaPath)
            if (!f.exists()) {
                Toast.makeText(this, "File tidak ditemukan di perangkat ini", Toast.LENGTH_SHORT).show()
                return
            }
            val ext = f.extension.lowercase()
            val mime = android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
                ?: if (m.type == "audio") "audio/*" else "*/*"
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", f)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mime)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(intent, "Buka file"))
        } catch (_: Exception) {
            Toast.makeText(this, "Tidak ada aplikasi untuk membuka file ini", Toast.LENGTH_SHORT).show()
        }
    }

    private fun openLocationExternally(m: Message) {
        val obj = MessageCodec.jsonOrNull(m.mediaPath)
        val lat = obj?.optDouble("lat", 0.0) ?: 0.0
        val lng = obj?.optDouble("lng", 0.0) ?: 0.0
        val url = if (lat != 0.0 || lng != 0.0) {
            "https://www.openstreetmap.org/?mlat=$lat&mlon=$lng#map=16/$lat/$lng"
        } else "https://www.openstreetmap.org/"
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: Exception) {
            Toast.makeText(this, m.text, Toast.LENGTH_SHORT).show()
        }
    }

    private fun showContactCardDialog(m: Message) {
        val obj = MessageCodec.jsonOrNull(m.mediaPath)
        val name = obj?.optString("name")?.ifBlank { null } ?: m.text.ifBlank { "Kontak" }
        val phone = obj?.optString("phone") ?: ""
        com.smarcalc.not.util.Dialogs.builder(this)
            .setTitle(name)
            .setMessage(if (phone.isNotBlank()) phone else "Tanpa nomor")
            .setPositiveButton("Buka chat") { _, _ ->
                val digits = phone.filter { it.isDigit() }
                val normalized = when {
                    digits.startsWith("62") -> digits
                    digits.startsWith("0") -> "62" + digits.substring(1)
                    else -> digits
                }
                val target = Store.contactByPhone(normalized) ?: Store.contactByPhone(digits)
                    ?: Store.addContact(name, normalized)
                Nav.open(
                    this,
                    Intent(this, ConversationActivity::class.java)
                        .putExtra(EXTRA_CONTACT_ID, target.id)
                )
            }
            .setNegativeButton("Tutup", null)
            .show()
    }

    private fun showEventDialog(m: Message) {
        val obj = MessageCodec.jsonOrNull(m.mediaPath) ?: run {
            Toast.makeText(this, m.text, Toast.LENGTH_SHORT).show()
            return
        }
        val name = obj.optString("name").ifBlank { m.text }
        val ts = obj.optLong("ts", 0L)
        val fmt = SimpleDateFormat("EEEE, d MMMM yyyy • HH:mm", Locale("id", "ID"))
        val lines = mutableListOf<String>()
        if (ts > 0) lines.add(fmt.format(Date(ts)))
        val loc = obj.optString("location")
        if (loc.isNotBlank()) lines.add("📍 $loc")
        val desc = obj.optString("desc")
        if (desc.isNotBlank()) lines.add("\n$desc")
        if (obj.optBoolean("callLink")) lines.add("🔗 Termasuk link panggilan SmartCalc")
        val rsvp = obj.optBoolean("rsvp", false)
        lines.add(if (rsvp) "\n✓ Anda hadir" else "\nBelum ditandai hadir")
        com.smarcalc.not.util.Dialogs.builder(this)
            .setTitle(name)
            .setMessage(lines.joinToString("\n"))
            .setPositiveButton(if (rsvp) "Batalkan hadir" else "Tandai hadir") { _, _ ->
                obj.put("rsvp", !rsvp)
                Store.updateMessageData(m.id, obj.toString())
                reload()
                Toast.makeText(this, if (!rsvp) "Anda ditandai hadir ✓" else "Kehadiran dibatalkan", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Tutup", null)
            .show()
    }

    private fun votePoll(m: Message, idx: Int, multi: Boolean) {
        val obj = MessageCodec.jsonOrNull(m.mediaPath) ?: return
        val votes = obj.optJSONObject("votes") ?: JSONObject()
        val prevArr = votes.optJSONArray(Store.phone) ?: JSONArray()
        val prev = mutableListOf<Int>()
        for (i in 0 until prevArr.length()) prev.add(prevArr.optInt(i))
        val next = if (multi) {
            if (idx in prev) prev.filter { it != idx } else prev + idx
        } else {
            if (prev.contains(idx)) emptyList() else listOf(idx)
        }
        val nextArr = JSONArray()
        for (v in next) nextArr.put(v)
        votes.put(Store.phone, nextArr)
        obj.put("votes", votes)
        Store.updateMessageData(m.id, obj.toString())
        reload()
        ChatClient.emitCall(
            "poll-vote",
            JSONObject().put("id", m.id).put("index", idx).put("multi", multi)
        )
    }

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
            "poll-updated" -> {
                if (Store.updateMessageData(data.optString("id"), data.optString("data"))) {
                    reload()
                }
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

        val type = m.optString("type", "text")
        val path = MessageCodec.decodeIncoming(this, type, m.optString("data"))
        val text = if (type == "sticker") "" else m.optString("text")
        // File media gagal didekode -> jangan simpan bubble kosong yang rusak.
        if ((type == "sticker" || type == "image" || type == "doc" || type == "audio") && path.isBlank()) return

        if (from != contact.phone) {
            val other = Store.contactByPhone(from) ?: Store.addContact(from, from)
            Store.addMessage(
                other.id, text, false, m.optLong("ts", System.currentTimeMillis()),
                markUnread = !Store.isBlockedFor(other.id),
                type = type, mediaPath = path,
                ttlMs = m.optLong("ttl"), viewLimit = m.optInt("viewLimit"), id = sid,
                edited = m.optBoolean("edited"), editedAt = m.optLong("editedAt"),
                replyId = m.optString("replyId"), replyFrom = m.optString("replyFrom"),
                replyText = m.optString("replyText"), replyType = m.optString("replyType", "text")
            )
            if (!Store.isBlockedFor(other.id)) {
                com.smarcalc.not.util.Notifier.postCoded(
                    this,
                    "P. ${Fmt.initialsOf(other.name)} = ${Store.unreadCount(other.id)}",
                    other.id
                )
            }
            return
        }

        Store.addMessage(
            contact.id, text, false,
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
        } else if (m.type == "image") {
            val iv = ImageView(this)
            val bmp = decodeSampled(m.mediaPath, 1200)
            if (bmp != null) iv.setImageBitmap(bmp)
            iv.adjustViewBounds = true
            iv.scaleType = ImageView.ScaleType.FIT_CENTER
            builder.setView(iv)
        } else {
            builder.setMessage(MessageCodec.previewLabel(m.type, m.text))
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
                holder.quoteText.text = MessageCodec.previewLabel(m.replyType, m.replyText)
            } else {
                holder.quoteBox.visibility = View.GONE
            }

            val locked = !mine && m.viewLimit > 0 && m.viewsLeft > 0

            // Reset semua container khusus
            holder.ivMedia.visibility = View.GONE
            holder.llFile.visibility = View.GONE
            holder.llPoll.visibility = View.GONE
            holder.llEvent.visibility = View.GONE
            holder.llLoc.visibility = View.GONE
            holder.llContact.visibility = View.GONE
            holder.llCall.visibility = View.GONE
            holder.text.setOnClickListener(null)
            holder.ivMedia.setOnClickListener(null)
            holder.llFile.setOnClickListener(null)
            holder.llEvent.setOnClickListener(null)
            holder.llLoc.setOnClickListener(null)
            holder.llContact.setOnClickListener(null)

            if (locked) {
                holder.sticker.visibility = View.GONE
                holder.sticker.setImageDrawable(null)
                holder.text.visibility = View.VISIBLE
                holder.text.setTextColor(Ui.bubbleText(t))
                holder.text.text = "🔒 Ketuk untuk lihat (${m.viewsLeft}×)"
                holder.text.setOnClickListener { showViewOnce(m) }
                holder.bubble.setOnClickListener { showViewOnce(m) }
            } else {
                holder.bubble.setOnClickListener(null)
                when (m.type) {
                    "sticker" -> {
                        holder.text.visibility = View.GONE
                        holder.sticker.visibility = View.VISIBLE
                        Ui.loadSticker(holder.sticker, m.mediaPath)
                    }
                    "image" -> {
                        holder.sticker.visibility = View.GONE
                        holder.sticker.setImageDrawable(null)
                        holder.ivMedia.visibility = View.VISIBLE
                        val bmp = decodeSampled(m.mediaPath, 900)
                        if (bmp != null) holder.ivMedia.setImageBitmap(bmp) else holder.ivMedia.setImageDrawable(null)
                        holder.ivMedia.setOnClickListener { showImageDialog(m) }
                        if (m.text.isNotBlank()) {
                            holder.text.visibility = View.VISIBLE
                            holder.text.setTextColor(Ui.bubbleText(t))
                            holder.text.text = m.text
                        } else {
                            holder.text.visibility = View.GONE
                        }
                    }
                    "doc", "audio" -> {
                        holder.sticker.visibility = View.GONE
                        holder.sticker.setImageDrawable(null)
                        holder.text.visibility = View.GONE
                        holder.llFile.visibility = View.VISIBLE
                        val f = File(m.mediaPath)
                        holder.tvFileIcon.text = if (m.type == "audio") "🎵" else "📄"
                        holder.tvFileName.text = m.text.ifBlank { f.name }
                        holder.tvFileName.setTextColor(Ui.bubbleText(t))
                        val sizeTxt = if (f.exists()) MessageCodec.formatSize(f.length()) else "File tidak ada di perangkat"
                        holder.tvFileSub.text = "$sizeTxt • Ketuk untuk membuka"
                        holder.tvFileSub.setTextColor(Ui.bubbleTime(t))
                        holder.llFile.setOnClickListener { openFileExternally(m) }
                    }
                    "poll" -> {
                        holder.sticker.visibility = View.GONE
                        holder.sticker.setImageDrawable(null)
                        holder.text.visibility = View.GONE
                        holder.llPoll.visibility = View.VISIBLE
                        bindPoll(holder, m, t)
                    }
                    "event" -> {
                        holder.sticker.visibility = View.GONE
                        holder.sticker.setImageDrawable(null)
                        holder.text.visibility = View.GONE
                        holder.llEvent.visibility = View.VISIBLE
                        bindEvent(holder, m, t)
                    }
                    "location" -> {
                        holder.sticker.visibility = View.GONE
                        holder.sticker.setImageDrawable(null)
                        holder.text.visibility = View.GONE
                        holder.llLoc.visibility = View.VISIBLE
                        bindLocation(holder, m, t)
                    }
                    "contact" -> {
                        holder.sticker.visibility = View.GONE
                        holder.sticker.setImageDrawable(null)
                        holder.text.visibility = View.GONE
                        holder.llContact.visibility = View.VISIBLE
                        val obj = MessageCodec.jsonOrNull(m.mediaPath)
                        holder.tvContactName.text = "👤 " + (obj?.optString("name")?.ifBlank { null } ?: m.text.ifBlank { "Kontak" })
                        holder.tvContactName.setTextColor(Ui.bubbleText(t))
                        holder.tvContactPhone.text = obj?.optString("phone") ?: ""
                        holder.tvContactPhone.setTextColor(Ui.bubbleTime(t))
                        holder.llContact.setOnClickListener { showContactCardDialog(m) }
                    }
                    "call" -> {
                        holder.sticker.visibility = View.GONE
                        holder.sticker.setImageDrawable(null)
                        holder.text.visibility = View.GONE
                        holder.llCall.visibility = View.VISIBLE
                        bindCall(holder, m, t)
                    }
                    else -> {
                        holder.sticker.visibility = View.GONE
                        holder.sticker.setImageDrawable(null)
                        holder.text.visibility = View.VISIBLE
                        holder.text.setTextColor(Ui.bubbleText(t))
                        holder.text.text = m.text
                    }
                }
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

        private fun bindPoll(holder: VH, m: Message, t: com.smarcalc.not.data.ChatTheme) {
            val obj = MessageCodec.jsonOrNull(m.mediaPath)
            val q = obj?.optString("q")?.ifBlank { null } ?: m.text
            val multi = obj?.optBoolean("multi", true) ?: true
            val opts = obj?.optJSONArray("opts") ?: JSONArray()
            val votes = obj?.optJSONObject("votes") ?: JSONObject()
            holder.tvPollQ.text = q
            holder.tvPollQ.setTextColor(Ui.bubbleText(t))
            holder.llPollOpts.removeAllViews()
            val dp = holder.itemView.resources.displayMetrics.density
            // Hitung suara per opsi
            val counts = IntArray(opts.length())
            var totalVoters = 0
            val myVotes = mutableSetOf<Int>()
            val keys = votes.keys()
            while (keys.hasNext()) {
                val voter = keys.next()
                val arr = votes.optJSONArray(voter) ?: continue
                if (arr.length() > 0) totalVoters++
                if (voter == Store.phone) for (i in 0 until arr.length()) myVotes.add(arr.optInt(i))
                for (i in 0 until arr.length()) {
                    val o = arr.optInt(i)
                    if (o in counts.indices) counts[o]++
                }
            }
            for (i in 0 until opts.length()) {
                val label = opts.optString(i)
                val mineSel = i in myVotes
                val rowView = LinearLayout(holder.itemView.context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { topMargin = (4 * dp).toInt() }
                    setPadding((8 * dp).toInt(), (8 * dp).toInt(), (8 * dp).toInt(), (8 * dp).toInt())
                    setBackgroundResource(android.R.drawable.list_selector_background)
                    setOnClickListener { votePoll(m, i, multi) }
                }
                val marker = TextView(holder.itemView.context).apply {
                    text = if (mineSel) "●" else "○"
                    textSize = 16f
                    setTextColor(if (mineSel) 0xFF25D366.toInt() else Ui.bubbleTime(t))
                }
                val nameTv = TextView(holder.itemView.context).apply {
                    text = label
                    textSize = 14f
                    setTextColor(Ui.bubbleText(t))
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                        .apply { marginStart = (8 * dp).toInt() }
                }
                val cntTv = TextView(holder.itemView.context).apply {
                    text = if (counts[i] > 0) counts[i].toString() else ""
                    textSize = 12f
                    setTextColor(Ui.bubbleTime(t))
                }
                rowView.addView(marker)
                rowView.addView(nameTv)
                rowView.addView(cntTv)
                holder.llPollOpts.addView(rowView)
            }
            val myLabels = myVotes.mapNotNull { opts.optString(it).ifBlank { null } }
            holder.tvPollFoot.text = buildString {
                append("$totalVoters suara")
                append(if (multi) " • Banyak jawaban boleh" else " • Satu jawaban")
                if (myLabels.isNotEmpty()) append(" • Anda: ").append(myLabels.joinToString(", "))
                append(" • Ketuk opsi untuk memilih")
            }
            holder.tvPollFoot.setTextColor(Ui.bubbleTime(t))
        }

        private fun bindEvent(holder: VH, m: Message, t: com.smarcalc.not.data.ChatTheme) {
            val obj = MessageCodec.jsonOrNull(m.mediaPath)
            val emoji = obj?.optString("emoji") ?: "📅"
            val name = obj?.optString("name")?.ifBlank { null } ?: m.text
            holder.tvEventTitle.text = "$emoji $name"
            holder.tvEventTitle.setTextColor(Ui.bubbleText(t))
            val ts = obj?.optLong("ts", 0L) ?: 0L
            val fmt = SimpleDateFormat("EEEE, d MMM yyyy • HH:mm", Locale("id", "ID"))
            val parts = mutableListOf<String>()
            if (ts > 0) parts.add(fmt.format(Date(ts)))
            val loc = obj?.optString("location") ?: ""
            if (loc.isNotBlank()) parts.add("📍 $loc")
            val desc = obj?.optString("desc") ?: ""
            if (desc.isNotBlank()) parts.add(desc)
            if (obj?.optBoolean("callLink") == true) parts.add("🔗 Link panggilan SmartCalc")
            if (obj?.optBoolean("guestPlus") == true) parts.add("Tamu boleh membawa satu orang")
            if (obj?.optBoolean("rsvp") == true) parts.add("✓ Anda hadir")
            holder.tvEventMeta.text = parts.joinToString("\n")
            holder.tvEventMeta.setTextColor(Ui.bubbleTime(t))
            holder.llEvent.setOnClickListener { showEventDialog(m) }
        }

        private fun bindLocation(holder: VH, m: Message, t: com.smarcalc.not.data.ChatTheme) {
            val obj = MessageCodec.jsonOrNull(m.mediaPath)
            val label = obj?.optString("label")?.ifBlank { null } ?: m.text.ifBlank { "Lokasi" }
            holder.tvLocTitle.text = label
            holder.tvLocTitle.setTextColor(Ui.bubbleText(t))
            val address = obj?.optString("address") ?: ""
            val lat = obj?.optDouble("lat", 0.0) ?: 0.0
            val lng = obj?.optDouble("lng", 0.0) ?: 0.0
            val live = obj?.optBoolean("live", false) ?: false
            val until = obj?.optLong("until", 0L) ?: 0L
            val sub = buildString {
                if (address.isNotBlank() && address != label) append(address).append("\n")
                append("%.5f, %.5f".format(lat, lng))
                if (live && until > System.currentTimeMillis()) {
                    append(" • Langsung s.d. ").append(Fmt.chatTime(until))
                }
                append("\nKetuk untuk membuka peta")
            }
            holder.tvLocSub.text = sub
            holder.tvLocSub.setTextColor(Ui.bubbleTime(t))
            holder.llLoc.setOnClickListener { openLocationExternally(m) }
        }

        private fun bindCall(holder: VH, m: Message, t: com.smarcalc.not.data.ChatTheme) {
            val obj = MessageCodec.jsonOrNull(m.mediaPath)
            val video = obj?.optBoolean("video", true) ?: true
            val dur = obj?.optLong("dur", 0L) ?: 0L
            val dir = obj?.optString("dir") ?: ""
            holder.tvCallIcon.text = if (video) "📹" else "📞"
            holder.tvCallTitle.text = m.text.ifBlank {
                if (video) "Panggilan video" else "Panggilan suara"
            }
            holder.tvCallTitle.setTextColor(Ui.bubbleText(t))
            holder.tvCallSub.text = when {
                dur > 0 -> "%d:%02d".format(dur / 60, dur % 60)
                dir == "missed" -> "Tidak ada jawaban"
                dir == "out" -> "Tidak ada jawaban"
                else -> "Berakhir"
            }
            holder.tvCallSub.setTextColor(Ui.bubbleTime(t))
        }

        inner class VH(v: View) : RecyclerView.ViewHolder(v) {
            val root: LinearLayout = v as LinearLayout
            val bubble: LinearLayout = v.findViewById(R.id.bubble)
            val text: TextView = v.findViewById(R.id.tvText)
            val sticker: ImageView = v.findViewById(R.id.ivSticker)
            val ivMedia: ImageView = v.findViewById(R.id.ivMedia)
            val llFile: LinearLayout = v.findViewById(R.id.llFile)
            val tvFileIcon: TextView = v.findViewById(R.id.tvFileIcon)
            val tvFileName: TextView = v.findViewById(R.id.tvFileName)
            val tvFileSub: TextView = v.findViewById(R.id.tvFileSub)
            val llPoll: LinearLayout = v.findViewById(R.id.llPoll)
            val tvPollQ: TextView = v.findViewById(R.id.tvPollQ)
            val llPollOpts: LinearLayout = v.findViewById(R.id.llPollOpts)
            val tvPollFoot: TextView = v.findViewById(R.id.tvPollFoot)
            val llEvent: LinearLayout = v.findViewById(R.id.llEvent)
            val tvEventTitle: TextView = v.findViewById(R.id.tvEventTitle)
            val tvEventMeta: TextView = v.findViewById(R.id.tvEventMeta)
            val llLoc: LinearLayout = v.findViewById(R.id.llLoc)
            val tvLocTitle: TextView = v.findViewById(R.id.tvLocTitle)
            val tvLocSub: TextView = v.findViewById(R.id.tvLocSub)
            val llContact: LinearLayout = v.findViewById(R.id.llContact)
            val tvContactName: TextView = v.findViewById(R.id.tvContactName)
            val tvContactPhone: TextView = v.findViewById(R.id.tvContactPhone)
            val llCall: LinearLayout = v.findViewById(R.id.llCall)
            val tvCallIcon: TextView = v.findViewById(R.id.tvCallIcon)
            val tvCallTitle: TextView = v.findViewById(R.id.tvCallTitle)
            val tvCallSub: TextView = v.findViewById(R.id.tvCallSub)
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
