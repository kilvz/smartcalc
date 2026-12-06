package com.smarcalc.not

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.FileProvider
import com.google.android.material.switchmaterial.SwitchMaterial
import com.smarcalc.not.data.Contact
import com.smarcalc.not.data.Message
import com.smarcalc.not.data.Store
import com.smarcalc.not.databinding.ActivityContactInfoBinding
import com.smarcalc.not.net.ChatClient
import com.smarcalc.not.util.Crypto
import com.smarcalc.not.util.Dialogs
import com.smarcalc.not.util.Fmt
import com.smarcalc.not.util.MessageCodec
import com.smarcalc.not.util.Nav
import com.smarcalc.not.util.Ui
import java.io.File

class ContactInfoActivity : BaseActivity() {

    companion object {
        const val EXTRA_CONTACT_ID = "contact_id"
    }

    private lateinit var b: ActivityContactInfoBinding
    private lateinit var contact: Contact
    private val isGroup: Boolean get() = Store.isGroup(contact.id)

    private val ttlLabels = listOf(
        "Nonaktif", "30 detik", "1 menit", "3 menit", "5 menit",
        "10 menit", "30 menit", "1 jam", "24 jam"
    )
    private val ttlValues = listOf(
        0L, 30_000L, 60_000L, 180_000L, 300_000L,
        600_000L, 1_800_000L, 3_600_000L, 86_400_000L
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityContactInfoBinding.inflate(layoutInflater)
        setContentView(b.root)
        Store.init(this)
        val id = intent.getStringExtra(EXTRA_CONTACT_ID) ?: run { finish(); return }
        contact = Store.contactById(id) ?: run { finish(); return }
        b.tvTitle.text = if (isGroup) "Info grup" else "Info kontak"
        b.btnBack.setOnClickListener { Nav.close(this) }
        buildPage()
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun centerText(txt: String, size: Float, color: Int, bold: Boolean = false): TextView {
        return TextView(this).apply {
            text = txt
            textSize = size
            setTextColor(color)
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            )
            if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
        }
    }

    private fun row(title: String, sub: String = "", danger: Boolean = false, onClick: (() -> Unit)? = null) {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(14), dp(20), dp(14))
            setBackgroundResource(android.R.drawable.list_selector_background)
            if (onClick != null) setOnClickListener { onClick() }
        }
        col.addView(TextView(this).apply {
            text = title
            textSize = 15f
            setTextColor(if (danger) Color.parseColor("#FFE57373") else Color.parseColor("#FFE9EDEF"))
        })
        if (sub.isNotBlank()) {
            col.addView(TextView(this).apply {
                text = sub
                textSize = 12f
                setTextColor(Color.parseColor("#FF8696A0"))
                setPadding(0, dp(2), 0, 0)
            })
        }
        b.pageRoot.addView(col)
    }

    private fun switchRow(title: String, sub: String, checked: Boolean, onChange: (Boolean) -> Unit) {
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(20), dp(12), dp(20), dp(12))
        }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        col.addView(TextView(this).apply {
            text = title; textSize = 15f
            setTextColor(Color.parseColor("#FFE9EDEF"))
        })
        if (sub.isNotBlank()) {
            col.addView(TextView(this).apply {
                text = sub; textSize = 12f
                setTextColor(Color.parseColor("#FF8696A0"))
                setPadding(0, dp(2), 0, 0)
            })
        }
        val sw = SwitchMaterial(this).apply {
            isChecked = checked
            trackTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#FF25D366"))
            setOnCheckedChangeListener { _, v -> onChange(v) }
        }
        wrap.addView(col)
        wrap.addView(sw)
        b.pageRoot.addView(wrap)
    }

    private fun tr(idText: String, enText: String): String =
        if (Store.resolvedLanguage() == "en") enText else idText

    private fun section(title: String) {
        b.pageRoot.addView(TextView(this).apply {
            text = title
            setTextColor(Color.parseColor("#FF25D366"))
            textSize = 13f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(dp(20), dp(22), dp(20), dp(6))
        })
    }

    private fun buildPage() {
        b.pageRoot.removeAllViews()
        // Avatar + nama + info dasar
        val avatar = TextView(this).apply {
            text = Fmt.initial(contact.name)
            gravity = Gravity.CENTER
            textSize = 40f
            setTextColor(Color.WHITE)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            background = resources.getDrawable(R.drawable.bg_avatar, theme)
            layoutParams = LinearLayout.LayoutParams(dp(110), dp(110)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                topMargin = dp(20)
            }
        }
        if (!isGroup) {
            val photo = Store.profileFor(contact.phone).photo
            Ui.avatarDrawable(this, photo)?.let { avatar.background = it; avatar.text = "" }
        }
        b.pageRoot.addView(avatar)
        b.pageRoot.addView(centerText(contact.name, 22f, Color.WHITE, bold = true).apply {
            setPadding(0, dp(12), 0, 0)
        })
        if (!isGroup) {
            if (contact.phone.isNotBlank()) {
                b.pageRoot.addView(centerText(contact.phone, 14f, Color.parseColor("#FF8696A0")))
            }
            val about = Store.profileFor(contact.phone).about
            if (about.isNotBlank()) {
                b.pageRoot.addView(centerText(about, 14f, Color.parseColor("#FFCFCFCF")).apply {
                    setPadding(dp(32), dp(4), dp(32), 0)
                })
            }
            val presence = when {
                Store.isOnline(contact.phone) -> "online"
                Store.lastSeenFor(contact.phone) > 0 -> "terakhir dilihat " + Fmt.recentTime(Store.lastSeenFor(contact.phone))
                else -> ""
            }
            if (presence.isNotBlank()) {
                b.pageRoot.addView(centerText(presence, 13f, Color.parseColor("#FF25D366")))
            }
        } else {
            val members = Store.groupMembersFor(contact.id)
            b.pageRoot.addView(centerText("\uD83D\uDC65 Grup • ${members.size} anggota", 14f, Color.parseColor("#FF8696A0")))
        }

        if (!isGroup) {
            // Aksi cepat: suara | video | cari
            val actions = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                setPadding(dp(16), dp(18), dp(16), dp(6))
            }
            fun actionBtn(icon: Int, label: String, act: () -> Unit): LinearLayout {
                return LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    val iv = ImageView(context).apply {
                        setImageResource(icon)
                        setColorFilter(Color.parseColor("#FFE9EDEF"))
                        scaleType = ImageView.ScaleType.CENTER_INSIDE
                        setPadding(dp(15), dp(15), dp(15), dp(15))
                        layoutParams = LinearLayout.LayoutParams(dp(56), dp(56))
                        background = resources.getDrawable(R.drawable.bg_call_btn_dark, theme)
                    }
                    val tv = TextView(context).apply {
                        text = label
                        textSize = 12f
                        setTextColor(Color.parseColor("#FFE9EDEF"))
                        setPadding(0, dp(6), 0, 0)
                    }
                    addView(iv); addView(tv)
                    setOnClickListener { act() }
                }
            }
            actions.addView(actionBtn(R.drawable.ic_call, if (Store.resolvedLanguage() == "en") "Voice" else "Suara") { startCall(true) })
            actions.addView(actionBtn(R.drawable.ic_videocam, "Video") { startCall(false) })
            actions.addView(actionBtn(R.drawable.ic_search, if (Store.resolvedLanguage() == "en") "Search" else "Cari") {
                Nav.open(this, Intent(this, SearchActivity::class.java))
            })
            b.pageRoot.addView(actions)

            section(tr("Media, tautan, dan dok", "Media, links and docs"))
            val media = Store.messagesFor(contact.id).filter {
                it.type in setOf("image", "doc", "audio", "sticker", "location", "contact", "poll", "event")
            }
            row(tr("Lihat semua media", "See all media"), "${media.size} item") { showMediaList() }
            val totalSize = media.sumOf { m ->
                if (m.type in setOf("image", "doc", "audio", "sticker")) File(m.mediaPath).length() else 0L
            }
            row(tr("Kelola penyimpanan", "Manage storage"), MessageCodec.formatSize(totalSize) + " di perangkat ini") { showStorageDialog(totalSize) }
        } else {
            section(tr("Anggota", "Members"))
            val creator = Store.groupCreatorFor(contact.id)
            for (phone in Store.groupMembersFor(contact.id)) {
                val member = Store.contactByPhone(phone)
                val label = when {
                    phone == Store.phone -> "Anda" + if (phone == creator) " (admin)" else ""
                    phone == creator -> (member?.name ?: phone) + " (admin)"
                    else -> member?.name ?: phone
                }
                row(label, phone) {
                    if (phone == creator) {
                        Toast.makeText(this, "Pembuat grup tidak bisa dikeluarkan", Toast.LENGTH_SHORT).show()
                    } else if (creator == Store.phone) {
                        Dialogs.builder(this)
                            .setTitle("Keluarkan anggota")
                            .setMessage("Keluarkan ${member?.name ?: phone} dari grup?")
                            .setPositiveButton("Keluarkan") { _, _ ->
                                val updated = Store.groupMembersFor(contact.id).filter { it != phone }
                                Store.setGroupMembers(contact.id, updated)
                                ChatClient.groupRemove(contact.id, phone)
                                buildPage()
                            }
                            .setNegativeButton("Batal", null)
                            .show()
                    }
                }
            }
            if (creator == Store.phone) {
                row(tr("Tambah anggota", "Add member"), "Undang kontak lain") { showAddMemberDialog() }
                row(tr("Ganti nama grup", "Rename group"), contact.name) { showRenameDialog() }
            }
        }

        section(tr("Chat", "Chats"))
        switchRow(
            tr("Bisukan notifikasi", "Mute notifications"),
            if (Store.isMuted(contact.id)) tr("Notifikasi dibisukan", "Notifications muted") else tr("Notifikasi menyala", "Notifications on"),
            Store.isMuted(contact.id)
        ) { v ->
            Store.setMuted(contact.id, v)
            toast(if (v) tr("Notifikasi dibisukan", "Notifications muted") else "Notifikasi dinyalakan")
            buildPage()
        }
        if (!isGroup) {
            switchRow(
                tr("Visibilitas media", "Media visibility"),
                if (Store.isMediaVisOn(contact.id)) tr("Media masuk disimpan ke galeri", "Incoming media is saved to gallery") else tr("Media hanya di aplikasi", "Media stays in the app"),
                Store.isMediaVisOn(contact.id)
            ) { v ->
                Store.setMediaVis(contact.id, v)
                toast(if (v) "Media masuk akan disimpan ke galeri" else tr("Media hanya di aplikasi", "Media stays in the app"))
            }
        }
        row(
            tr("Enkripsi", "Encryption"),
            if (isGroup) "Pesan grup terenkripsi perangkat-ke-perangkat lewat server"
            else tr("Ketuk untuk melihat kode keamanan", "Tap to view security code")
        ) { showEncryptionDialog() }
        val ttl = Store.ttlFor(contact.id)
        row(
            tr("Pesan hilang otomatis", "Disappearing messages"),
            ttlLabels[ttlValues.indexOf(ttl).let { if (it < 0) ttlValues.size - 1 else it }]
        ) { showTtlDialog() }
        switchRow(
            tr("Kunci chat", "Chat lock"),
            if (Store.isLocked(contact.id)) "Terkunci — perlu PIN untuk membuka" else "Sembunyikan isi chat dengan PIN",
            Store.isLocked(contact.id)
        ) { v ->
            if (v) {
                Store.setLocked(contact.id, true)
                Store.unlockedSession.remove(contact.id)
                toast("Chat terkunci")
            } else {
                promptPin {
                    Store.setLocked(contact.id, false)
                    Store.unlockedSession.remove(contact.id)
                    toast("Kunci chat dibuka")
                    buildPage()
                }
            }
        }
        switchRow(
            tr("Privasi chat lanjutan", "Advanced chat privacy"),
            if (Store.isAdvancedPrivacy(contact.id)) "Aktif" else "Nonaktif",
            Store.isAdvancedPrivacy(contact.id)
        ) { v ->
            Store.setAdvancedPrivacy(contact.id, v)
            toast(if (v) "Privasi lanjutan aktif" else "Privasi lanjutan nonaktif")
        }

        section(tr("Lainnya", "Other"))
        row(tr("Bersihkan chat", "Clear chat"), "Hapus semua pesan di perangkat ini") {
            Dialogs.builder(this)
                .setTitle(tr("Bersihkan chat", "Clear chat"))
                .setMessage("Semua pesan dengan ${contact.name} dihapus dari perangkat ini.")
                .setPositiveButton("Bersihkan") { _, _ ->
                    Store.clearConversation(contact.id)
                    if (isGroup) {
                        contact = Store.contactById(contact.id) ?: contact
                    }
                    buildPage()
                    Toast.makeText(this, "Chat dibersihkan", Toast.LENGTH_SHORT).show()
                }
                .setNegativeButton("Batal", null)
                .show()
        }
        if (isGroup) {
            row(tr("Keluar dari grup", "Leave group"), "Berhenti menerima pesan grup ini", danger = true) {
                Dialogs.builder(this)
                    .setTitle(tr("Keluar dari grup", "Leave group"))
                    .setMessage("Kamu akan keluar dari ${contact.name}.")
                    .setPositiveButton("Keluar") { _, _ ->
                        ChatClient.groupLeave(contact.id)
                        Store.deleteConversation(contact.id)
                        Nav.close(this)
                    }
                    .setNegativeButton("Batal", null)
                    .show()
            }
        } else if (Store.isBlocked(contact.id)) {
            row((tr("Buka blokir ", "Unblock ") + contact.name), "", danger = true) {
                Store.setBlocked(contact.id, false)
                toast("${contact.name} dibuka blokirnya")
                buildPage()
            }
        } else {
            row((tr("Blokir ", "Block ") + contact.name), "", danger = true) {
                Dialogs.builder(this)
                    .setTitle(tr("Blokir ", "Block ") + contact.name + "?")
                    .setMessage("Kamu tidak akan menerima pesan dari kontak ini.")
                    .setPositiveButton(tr("Blokir", "Block")) { _, _ ->
                        Store.setBlocked(contact.id, true)
                        toast("${contact.name} diblokir")
                        buildPage()
                    }
                    .setNegativeButton("Batal", null)
                    .show()
            }
            row((tr("Laporkan ", "Report ") + contact.name), tr("Laporkan dan blokir kontak ini", "Report and block this contact")) {
                Dialogs.builder(this)
                    .setTitle((tr("Laporkan ", "Report ") + contact.name))
                    .setMessage("Laporan dikirim dan kontak akan diblokir di perangkat ini.")
                    .setPositiveButton(tr("Laporkan", "Report")) { _, _ ->
                        Store.setBlocked(contact.id, true)
                        Toast.makeText(this, "Laporan terkirim. ${contact.name} diblokir.", Toast.LENGTH_SHORT).show()
                        buildPage()
                    }
                    .setNegativeButton("Batal", null)
                    .show()
            }
        }
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

    private fun startCall(audioOnly: Boolean) {
        if (isGroup) {
            if (!ChatClient.connected) {
                Toast.makeText(this, "Belum terhubung ke server chat", Toast.LENGTH_SHORT).show()
                return
            }
            val members = Store.groupMembersFor(contact.id).filter { it.isNotBlank() && it != Store.phone }
            if (members.isEmpty()) {
                Toast.makeText(this, "Grup belum punya anggota lain", Toast.LENGTH_SHORT).show()
                return
            }
            Nav.open(
                this,
                Intent(this, CallActivity::class.java)
                    .putExtra(CallActivity.EXTRA_MODE, "outgoing")
                    .putExtra(CallActivity.EXTRA_PHONE, "")
                    .putExtra(CallActivity.EXTRA_NAME, contact.name)
                    .putExtra(CallActivity.EXTRA_AUDIO_ONLY, audioOnly)
                    .putExtra(CallActivity.EXTRA_GROUP_ID, contact.id)
                    .putExtra(CallActivity.EXTRA_GROUP_NAME, contact.name)
                    .putExtra(CallActivity.EXTRA_MEMBERS, ArrayList(members))
            )
            return
        }
        if (contact.phone.isBlank()) {
            Toast.makeText(this, "Kontak ini belum punya nomor HP", Toast.LENGTH_SHORT).show()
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

    private fun showMediaList() {
        val media = Store.messagesFor(contact.id).filter {
            it.type in setOf("image", "doc", "audio", "sticker", "location", "contact", "poll", "event")
        }
        if (media.isEmpty()) {
            Toast.makeText(this, "Belum ada media di chat ini", Toast.LENGTH_SHORT).show()
            return
        }
        val labels = media.map { m ->
            val name = m.text.ifBlank { File(m.mediaPath).name }
            "${Fmt.dayLabel(m.ts)} • $name"
        }.toTypedArray()
        Dialogs.builder(this)
            .setTitle("Media, tautan, dan dok (${media.size})")
            .setItems(labels) { _, which -> openMedia(media[which]) }
            .show()
    }

    private fun openMedia(m: Message) {
        try {
            when (m.type) {
                "image", "sticker" -> {
                    val iv = android.widget.ImageView(this)
                    val bmp = android.graphics.BitmapFactory.decodeFile(m.mediaPath)
                    if (bmp != null) iv.setImageBitmap(bmp) else Ui.loadSticker(iv, m.mediaPath)
                    iv.adjustViewBounds = true
                    iv.scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
                    Dialogs.builder(this)
                        .setTitle(m.text.ifBlank { "Media" })
                        .setView(iv)
                        .setPositiveButton("Tutup", null)
                        .show()
                }
                "location" -> {
                    val obj = MessageCodec.jsonOrNull(m.mediaPath)
                    val lat = obj?.optDouble("lat", 0.0) ?: 0.0
                    val lng = obj?.optDouble("lng", 0.0) ?: 0.0
                    val url = "https://www.openstreetmap.org/?mlat=$lat&mlon=$lng#map=16/$lat/$lng"
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                }
                else -> {
                    val f = File(m.mediaPath)
                    if (!f.exists()) {
                        Toast.makeText(this, "File tidak ditemukan di perangkat ini", Toast.LENGTH_SHORT).show()
                        return
                    }
                    val mime = android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(f.extension.lowercase())
                        ?: if (m.type == "audio") "audio/*" else "*/*"
                    val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", f)
                    val intent = Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(uri, mime)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    startActivity(Intent.createChooser(intent, "Buka file"))
                }
            }
        } catch (_: Exception) {
            Toast.makeText(this, "Tidak bisa membuka media ini", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showStorageDialog(totalSize: Long) {
        Dialogs.builder(this)
            .setTitle("Penyimpanan chat")
            .setMessage(
                "Media di chat ini memakai ${MessageCodec.formatSize(totalSize)} di perangkat.\n\n" +
                    "Menghapus salinan lokal tidak menghapus pesan dari server atau perangkat lawan."
            )
            .setPositiveButton("Hapus salinan lokal") { _, _ ->
                var removed = 0
                for (m in Store.messagesFor(contact.id)) {
                    if (m.type in setOf("image", "doc", "audio", "sticker")) {
                        if (File(m.mediaPath).delete()) removed++
                    }
                }
                Toast.makeText(this, "$removed file dihapus", Toast.LENGTH_SHORT).show()
                buildPage()
            }
            .setNegativeButton("Tutup", null)
            .show()
    }

    private fun showEncryptionDialog() {
        val mine = Store.phone
        val other = if (isGroup) contact.id else contact.phone
        val seed = listOf(mine, other).sorted().joinToString("|") + "|" + Store.pinHash.take(12)
        val hex = Crypto.sha256(seed).uppercase()
        val grouped = hex.chunked(4).take(15).joinToString(" ") { it }
        Dialogs.builder(this)
            .setTitle("Kode keamanan")
            .setMessage(
                "Sidik jari identitas percakapan ini:\n\n$grouped\n\n" +
                    "Catatan: SmartCalc meneruskan pesan lewat server relay, bukan enkripsi ujung-ke-ujung seperti WhatsApp. Kode ini hanya sidik jari perangkat untuk mengenali percakapan."
            )
            .setPositiveButton("Mengerti", null)
            .show()
    }

    private fun showTtlDialog() {
        val current = Store.ttlFor(contact.id)
        val idx = ttlValues.indexOf(current).let { if (it < 0) 0 else it }
        Dialogs.builder(this)
            .setTitle(tr("Pesan hilang otomatis", "Disappearing messages"))
            .setSingleChoiceItems(ttlLabels.toTypedArray(), idx) { d, which ->
                Store.setChatTtl(contact.id, ttlValues[which])
                d.dismiss()
                buildPage()
            }
            .setNegativeButton("Tutup", null)
            .show()
    }

    private fun promptPin(onOk: () -> Unit) {
        val input = android.widget.EditText(this).apply {
            hint = "PIN Anda"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
            setSingleLine(true)
        }
        Dialogs.builder(this)
            .setTitle("Masukkan PIN")
            .setView(input)
            .setPositiveButton("Buka") { _, _ ->
                val pin = input.text.toString().trim()
                if (Crypto.pinHash(Store.phone, pin) == Store.pinHash) onOk()
                else Toast.makeText(this, "PIN salah", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun showRenameDialog() {
        val input = android.widget.EditText(this).apply {
            setText(contact.name)
            setSelection(contact.name.length)
            setSingleLine(true)
        }
        Dialogs.builder(this)
            .setTitle(tr("Ganti nama grup", "Rename group"))
            .setView(input)
            .setPositiveButton("Simpan") { _, _ ->
                val name = input.text.toString().trim()
                if (name.isEmpty()) return@setPositiveButton
                ChatClient.groupRename(contact.id, name)
                toast("Nama grup diperbarui")
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun showAddMemberDialog() {
        val members = Store.groupMembersFor(contact.id)
        val candidates = Store.allContacts().filter {
            it.phone.isNotBlank() && it.phone != Store.phone && it.phone !in members && !Store.isGroup(it.id)
        }
        if (candidates.isEmpty()) {
            Toast.makeText(this, "Tidak ada kontak lain untuk ditambahkan", Toast.LENGTH_SHORT).show()
            return
        }
        val names = candidates.map { it.name }.toTypedArray()
        Dialogs.builder(this)
            .setTitle(tr("Tambah anggota", "Add member"))
            .setItems(names) { _, which ->
                val phone = candidates[which].phone
                ChatClient.groupAdd(contact.id, phone)
                toast("${candidates[which].name} ditambahkan")
                buildPage()
            }
            .setNegativeButton("Batal", null)
            .show()
    }
}
