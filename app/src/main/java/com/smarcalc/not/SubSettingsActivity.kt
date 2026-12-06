package com.smarcalc.not

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.google.android.material.switchmaterial.SwitchMaterial
import com.smarcalc.not.data.Store
import com.smarcalc.not.data.Themes
import com.smarcalc.not.databinding.ActivitySubSettingsBinding
import com.smarcalc.not.net.ChatClient
import com.smarcalc.not.net.UpdateManager
import com.smarcalc.not.util.Crypto
import com.smarcalc.not.util.Dialogs
import com.smarcalc.not.util.Fmt
import com.smarcalc.not.util.MessageCodec
import com.smarcalc.not.util.Nav
import com.smarcalc.not.util.Ui
import java.io.File
import java.io.FileOutputStream

class SubSettingsActivity : BaseActivity() {

    companion object {
        const val EXTRA_PAGE = "page"
        fun intent(ctx: android.content.Context, page: String): Intent =
            Intent(ctx, SubSettingsActivity::class.java).putExtra(EXTRA_PAGE, page)
    }

    private lateinit var b: ActivitySubSettingsBinding
    private var page = "profil"

    private val pickWallpaper = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) setWallpaper(uri)
    }
    private val exportBackupLauncher = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        if (uri != null) exportBackup(uri)
    }
    private val importBackupLauncher = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) importBackup(uri)
    }

    private val pickProfilePhoto = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) compressAndSetProfile(uri)
    }

    private val ttlLabels = listOf(
        "Nonaktif", "30 detik", "1 menit", "3 menit", "5 menit",
        "10 menit", "30 menit", "1 jam", "24 jam"
    )
    private val ttlValues = listOf(
        0L, 30_000L, 60_000L, 180_000L, 300_000L,
        600_000L, 1_800_000L, 3_600_000L, 86_400_000L
    )
    private val viewLabels = listOf("Tanpa batas", "1× dilihat", "2× dilihat", "3× dilihat")
    private val viewValues = listOf(0, 1, 2, 3)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivitySubSettingsBinding.inflate(layoutInflater)
        setContentView(b.root)
        Store.init(this)
        com.smarcalc.not.util.Ui.applyChat(this, b.root)
        page = intent.getStringExtra(EXTRA_PAGE) ?: "profil"

        b.btnBack.setOnClickListener { Nav.close(this) }
        b.tvPageTitle.text = when (page) {
            "akun" -> "Akun"
            "privasi" -> "Privasi"
            "notif" -> "Notifikasi"
            "tema" -> "Tampilan"
            "chat" -> "Chat"
            "aksesibilitas" -> "Aksesibilitas"
            "lists" -> "Daftar"
            "storage" -> "Penyimpanan dan data"
            else -> "Profil"
        }
        buildPage()
    }

    override fun onResume() {
        super.onResume()
        com.smarcalc.not.util.Ui.applyChat(this, b.root)
    }

    // ---------- Pembangun UI ----------

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun section(title: String) {
        val tv = TextView(this).apply {
            text = title
            setTextColor(Color.parseColor("#FF25D366"))
            textSize = 13f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(dp(20), dp(22), dp(20), dp(6))
        }
        b.pageRoot.addView(tv)
    }

    private fun row(title: String, sub: String = "", danger: Boolean = false, onClick: (() -> Unit)? = null): LinearLayout {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(14), dp(20), dp(14))
            setBackgroundResource(android.R.drawable.list_selector_background)
            if (onClick != null) setOnClickListener { onClick() }
        }
        val t = TextView(this).apply {
            text = title
            textSize = 15f
            setTextColor(if (danger) Color.parseColor("#FFE57373") else Color.parseColor("#FFE9EDEF"))
        }
        col.addView(t)
        if (sub.isNotBlank()) {
            val s = TextView(this).apply {
                text = sub
                textSize = 12f
                setTextColor(Color.parseColor("#FF8696A0"))
                setPadding(0, dp(2), 0, 0)
            }
            col.addView(s)
        }
        b.pageRoot.addView(col)
        return col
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

    private fun input(hint: String, value: String = "", password: Boolean = false, numeric: Boolean = false): EditText {
        val et = EditText(this).apply {
            this.hint = hint
            setHintTextColor(Color.parseColor("#FF667781"))
            setTextColor(Color.parseColor("#FFE9EDEF"))
            textSize = 15f
            setSingleLine(true)
            setText(value)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            setBackgroundResource(R.drawable.bg_input)
            backgroundTintList = android.content.res.ColorStateList.valueOf(Store.theme.inputBg)
            inputType = when {
                password && numeric -> InputType.TYPE_CLASS_NUMBER or InputType.TYPE_TEXT_VARIATION_PASSWORD
                password -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                numeric -> InputType.TYPE_CLASS_NUMBER
                else -> InputType.TYPE_CLASS_TEXT
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(dp(20), dp(6), dp(20), dp(6)) }
        }
        b.pageRoot.addView(et)
        return et
    }

    private fun actionButton(label: String, danger: Boolean = false, onClick: () -> Unit) {
        val btn = Button(this).apply {
            text = label
            isAllCaps = false
            textSize = 15f
            setTextColor(Color.WHITE)
            background = if (danger) {
                android.graphics.drawable.GradientDrawable().apply {
                    cornerRadius = dp(12).toFloat()
                    setColor(Color.parseColor("#FFB3261E"))
                }
            } else {
                context.getDrawable(R.drawable.bg_primary_button)
            }
            setOnClickListener { onClick() }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(52)
            ).apply { setMargins(dp(20), dp(10), dp(20), dp(6)) }
        }
        b.pageRoot.addView(btn)
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

    private fun normalizePhone(raw: String): String {
        var p = raw.filter { it.isDigit() || it == '+' }
        if (p.startsWith("+")) p = p.substring(1)
        if (p.startsWith("0")) p = "62" + p.substring(1)
        return p
    }

    // ---------- Halaman ----------

    private fun buildPage() {
        b.pageRoot.removeAllViews()
        when (page) {
            "akun" -> buildAccount()
            "privasi" -> buildPrivacy()
            "notif" -> buildNotif()
            "tema" -> buildTheme()
            "chat" -> buildChats()
            "lists" -> buildLists()
            "storage" -> buildStorage()
            "aksesibilitas" -> buildAccessibility()
            else -> buildProfile()
        }
    }

    private fun compressAndSetProfile(uri: android.net.Uri) {
        Thread {
            try {
                val copied = MessageCodec.copyUriToFile(this, uri) ?: run {
                    runOnUiThread { toast("Gagal membaca foto") }
                    return@Thread
                }
                val opts = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                android.graphics.BitmapFactory.decodeFile(copied.absolutePath, opts)
                var sample = 1
                while (opts.outWidth / sample > 512 || opts.outHeight / sample > 512) sample *= 2
                var bmp = android.graphics.BitmapFactory.decodeFile(
                    copied.absolutePath,
                    android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }
                )
                if (bmp == null) {
                    runOnUiThread { toast("Gagal membaca foto") }
                    return@Thread
                }
                val size = minOf(bmp.width, bmp.height)
                val cropped = android.graphics.Bitmap.createBitmap(
                    bmp, (bmp.width - size) / 2, (bmp.height - size) / 2, size, size
                )
                val scaled = android.graphics.Bitmap.createScaledBitmap(cropped, 256, 256, true)
                val dir = File(filesDir, "profiles").apply { mkdirs() }
                val out = File(dir, "me.jpg")
                FileOutputStream(out).use { scaled.compress(android.graphics.Bitmap.CompressFormat.JPEG, 82, it) }
                val about = Store.profileFor(Store.phone).about
                Store.setProfile(Store.phone, out.absolutePath, about)
                ChatClient.updateProfile(MessageCodec.base64File(out), about)
                runOnUiThread {
                    toast("Foto profil diperbarui")
                    buildPage()
                }
            } catch (_: Exception) {
                runOnUiThread { toast("Gagal memperbarui foto") }
            }
        }.start()
    }

    private fun buildProfile() {
        section("Profil")
        row("Nama tampilan", Store.userName.ifBlank { "(belum diatur)" })
        row("Nomor terdaftar", Store.phone.ifBlank { "-" })
        val etName = input("Nama tampilan", Store.userName)
        actionButton("Simpan nama") {
            val name = etName.text.toString().trim()
            if (name.isEmpty()) { toast("Nama tidak boleh kosong"); return@actionButton }
            if (Store.pinHash.isBlank()) {
                applyNameLocal(name, "Nama tersimpan di perangkat")
                return@actionButton
            }
            ChatClient.accountRename(Store.phone, Store.pinHash, name) { code, obj ->
                if (code == 200) {
                    applyNameLocal(name, "Nama diperbarui")
                } else if (code == -1) {
                    applyNameLocal(name, "Nama tersimpan lokal (server tidak terjangkau)")
                } else {
                    toast(obj?.optString("error") ?: "Gagal mengganti nama di server")
                }
            }
        }
        section("Foto & Tentang")
        val curProfile = Store.profileFor(Store.phone)
        val avatarTv = TextView(this).apply {
            text = Fmt.initial(Store.userName.ifBlank { Store.phone.ifBlank { "S" } })
            gravity = Gravity.CENTER
            textSize = 30f
            setTextColor(Color.WHITE)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            background = resources.getDrawable(R.drawable.bg_avatar, theme)
            layoutParams = LinearLayout.LayoutParams(dp(84), dp(84)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                topMargin = dp(16)
            }
        }
        Ui.avatarDrawable(this, curProfile.photo)?.let {
            avatarTv.background = it
            avatarTv.text = ""
        }
        b.pageRoot.addView(avatarTv)
        actionButton("Ganti foto profil") {
            pickProfilePhoto.launch(arrayOf("image/*"))
        }
        val etAbout = input("Tentang Anda (maks 140 karakter)", curProfile.about)
        actionButton("Simpan tentang") {
            val about = etAbout.text.toString().trim().take(140)
            val cur = Store.profileFor(Store.phone)
            Store.setProfile(Store.phone, cur.photo, about)
            val photoB64 = cur.photo.takeIf { it.isNotBlank() && File(it).exists() }
                ?.let { MessageCodec.base64File(File(it)) } ?: ""
            ChatClient.updateProfile(photoB64, about)
            toast("Tentang diperbarui")
            buildPage()
        }
        section("Bagikan")
        row("Bagikan profil saya", "Kirim nama & server SmartCalc") {
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(
                    Intent.EXTRA_TEXT,
                    "Hubungi saya di SmartCalc: ${Store.userName.ifBlank { Store.phone }} · https://samrtcalc.alwaysdata.net/"
                )
            }
            startActivity(Intent.createChooser(send, "Bagikan profil"))
        }
    }

    private fun applyNameLocal(name: String, msg: String) {
        Store.userName = name
        Store.save()
        toast(msg)
        buildPage()
    }

    private fun buildAccount() {
        section("Nomor terdaftar")
        row(Store.phone.ifBlank { "-" }, "Dipakai untuk masuk Sichat")

        section("Ganti PIN")
        val etOldPin = input("PIN lama", password = true, numeric = true)
        val etNewPin = input("PIN baru (4-8 angka)", password = true, numeric = true)
        actionButton("Ganti PIN") {
            val oldPin = etOldPin.text.toString().trim()
            val newPin = etNewPin.text.toString().trim()
            if (Crypto.pinHash(Store.phone, oldPin) != Store.pinHash) { toast("PIN lama salah"); return@actionButton }
            if (!newPin.matches(Regex("^[0-9]{4,8}$"))) { toast("PIN baru harus 4-8 angka"); return@actionButton }
            val newHash = Crypto.pinHash(Store.phone, newPin)
            ChatClient.accountChangePin(Store.phone, Store.pinHash, newHash) { code, obj ->
                if (code == 200) {
                    Store.pinHash = newHash
                    Store.save()
                    etOldPin.setText(""); etNewPin.setText("")
                    toast("PIN diperbarui")
                } else toast(obj?.optString("error") ?: "Gagal mengganti PIN di server")
            }
        }

        section("Kunci aplikasi")
        row("Kunci sekarang", "Keluar ke kalkulator dan kunci chat") {
            ChatClient.disconnect()
            lockToCalculator()
        }

        section("Password pemulihan")
        val etOldPass = input("Password lama", password = true)
        val etNewPass = input("Password baru", password = true)
        actionButton("Ganti password") {
            val oldPass = etOldPass.text.toString()
            val newPass = etNewPass.text.toString()
            if (oldPass.isEmpty() || newPass.isEmpty()) { toast("Isi password lama & baru"); return@actionButton }
            if (Crypto.passHash(Store.phone, oldPass) != Store.passHash) { toast("Password lama salah"); return@actionButton }
            val newHash = Crypto.passHash(Store.phone, newPass)
            ChatClient.accountPassword(Store.phone, Store.passHash, newHash) { code, obj ->
                if (code == 200) {
                    Store.passHash = newHash
                    Store.save()
                    etOldPass.setText(""); etNewPass.setText("")
                    toast("Password pemulihan diperbarui")
                } else toast(obj?.optString("error") ?: "Gagal mengganti password di server")
            }
        }

        section("Ganti nomor HP")
        val etNewPhone = input("Nomor baru (mis. 0812…)", numeric = true)
        val etPinPhone = input("PIN saat ini (untuk verifikasi)", password = true, numeric = true)
        val etPassPhone = input("Password pemulihan lama (opsional)", password = true)
        actionButton("Ganti nomor") {
            val newPhone = normalizePhone(etNewPhone.text.toString())
            val pinPlain = etPinPhone.text.toString().trim()
            if (!newPhone.matches(Regex("^[1-9][0-9]{6,14}$"))) { toast("Nomor baru tidak valid"); return@actionButton }
            if (Crypto.pinHash(Store.phone, pinPlain) != Store.pinHash) { toast("PIN salah"); return@actionButton }
            val passPlain = etPassPhone.text.toString()
            val newPinHash = Crypto.pinHash(newPhone, pinPlain)
            val newPassHash = if (passPlain.isNotEmpty()) Crypto.passHash(newPhone, passPlain) else ""
            Dialogs.builder(this)
                .setTitle("Ganti nomor")
                .setMessage("Nomor ${Store.phone} akan diganti ke $newPhone?")
                .setPositiveButton("Ganti") { _, _ ->
                    ChatClient.accountChangePhone(Store.phone, newPhone, Store.pinHash, newPinHash, newPassHash) { code, obj ->
                        if (code == 200) {
                            Store.phone = newPhone
                            Store.pinHash = newPinHash
                            if (newPassHash.isNotBlank()) Store.passHash = newPassHash
                            Store.save()
                            ChatClient.disconnect()
                            ChatClient.connect(Store.serverUrl, Store.phone, Store.userName)
                            toast("Nomor diperbarui")
                            buildPage()
                        } else toast(obj?.optString("error") ?: "Gagal mengganti nomor di server")
                    }
                }
                .setNegativeButton("Batal", null)
                .show()
        }

        section("Zona bahaya")
        row("Hapus akun", "Menghapus akun, pesan server & pertemanan", danger = true) {
            val etPin = EditText(this).apply {
                hint = "PIN Anda"
                inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_TEXT_VARIATION_PASSWORD
                setSingleLine(true)
            }
            Dialogs.builder(this)
                .setTitle("Hapus akun")
                .setMessage("Tindakan ini permanen. Masukkan PIN untuk konfirmasi.")
                .setView(etPin)
                .setPositiveButton("Hapus akun") { _, _ ->
                    val pin = etPin.text.toString().trim()
                    if (Crypto.pinHash(Store.phone, pin) != Store.pinHash) { toast("PIN salah"); return@setPositiveButton }
                    ChatClient.accountDelete(Store.phone, Store.pinHash) { code, obj ->
                        if (code == 200) {
                            toast("Akun dihapus. Keluar sekarang...")
                            ChatClient.disconnect()
                            lockToCalculator()
                        } else toast(obj?.optString("error") ?: "Gagal menghapus akun di server")
                    }
                }
                .setNegativeButton("Batal", null)
                .show()
        }
    }

    private fun lockToCalculator() {
        val i = Intent(this, CalculatorActivity::class.java)
        i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        startActivity(i)
        finish()
    }

    private fun buildPrivacy() {
        section("Pesan hilang otomatis (bawaan)")
        val ttlLabel = ttlLabels[ttlValues.indexOf(Store.secretTtlMs).let { if (it < 0) 0 else it }]
        row("Hapus pesan otomatis", ttlLabel) {
            Dialogs.builder(this)
                .setTitle("Hapus pesan otomatis bawaan")
                .setSingleChoiceItems(ttlLabels.toTypedArray(), ttlValues.indexOf(Store.secretTtlMs).let { if (it < 0) 0 else it }) { d, which ->
                    Store.secretTtlMs = ttlValues[which]
                    Store.save()
                    d.dismiss()
                    buildPage()
                }
                .setNegativeButton("Tutup", null)
                .show()
        }
        val viewLabel = viewLabels[viewValues.indexOf(Store.viewLimit).let { if (it < 0) 0 else it }]
        row("Batas kali dilihat (bawaan)", viewLabel) {
            Dialogs.builder(this)
                .setTitle("Batas kali dilihat bawaan")
                .setSingleChoiceItems(viewLabels.toTypedArray(), viewValues.indexOf(Store.viewLimit).let { if (it < 0) 0 else it }) { d, which ->
                    Store.viewLimit = viewValues[which]
                    Store.save()
                    d.dismiss()
                    buildPage()
                }
                .setNegativeButton("Tutup", null)
                .show()
        }
        row("Per chat", "Atur dari ikon jam & mata di header chat")

        section("Tanda terima")
        switchRow("Tanda terima dibaca", "Centang dua biru pada pesan Anda", Store.readReceipts) { v ->
            Store.readReceipts = v; Store.save()
        }

        section("Chat diblokir")
        val blockedIds = Store.allContacts().filter { Store.isBlocked(it.id) }
        // Blokir juga bisa tersimpan sebagai nomor langsung.
        if (blockedIds.isEmpty() && Store.allContacts().none { Store.isBlockedFor(it.phone) }) {
            row("Tidak ada kontak diblokir", "")
        }
        for (c in blockedIds) {
            row(c.name, c.phone.ifBlank { c.id }) {
                Dialogs.builder(this)
                    .setTitle("Buka blokir ${c.name}?")
                    .setMessage("Anda akan bisa menerima pesan dari kontak ini lagi.")
                    .setPositiveButton("Buka blokir") { _, _ ->
                        Store.setBlocked(c.id, false)
                        toast("${c.name} dibuka blokirnya")
                        buildPage()
                    }
                    .setNegativeButton("Batal", null)
                    .show()
            }
        }
    }

    private fun buildNotif() {
        section("Notifikasi SmartCalc")
        row(
            "Saluran notifikasi",
            "Bunyi & getar mengikuti setelan Android (channel smartcalc_v2)"
        )
        actionButton("Buka pengaturan notifikasi Android") {
            try {
                val intent = Intent(android.provider.Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).apply {
                    putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, packageName)
                    putExtra(android.provider.Settings.EXTRA_CHANNEL_ID, "smartcalc_v2")
                }
                startActivity(intent)
            } catch (_: Exception) {
                try {
                    startActivity(
                        Intent(
                            android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            android.net.Uri.parse("package:$packageName")
                        )
                    )
                } catch (_: Exception) {
                    toast("Buka Pengaturan Android > Notifikasi > SmartCalc")
                }
            }
        }
        section("Chat dibisukan")
        val mutedChats = Store.allContacts().filter { Store.isMuted(it.id) }
        if (mutedChats.isEmpty()) {
            row("Tidak ada chat dibisukan", "")
        }
        for (c in mutedChats) {
            row(c.name, "Ketuk untuk menyalakan notifikasi lagi") {
                Store.setMuted(c.id, false)
                toast("Notifikasi ${c.name} dinyalakan")
                buildPage()
            }
        }
    }

    private fun buildTheme() {
        section("Tema chat")
        for (t in Themes.ALL) {
            val selected = t.id == Store.themeId
            row(
                t.label,
                if (selected) "Dipakai ✓" else ""
            ) {
                Store.themeId = t.id
                Store.save()
                toast("Tema ${t.label} diterapkan")
                buildPage()
            }
        }
        section("Wallpaper chat")
        row(
            "Pilih dari galeri",
            if (Store.wallpaperPath.isBlank()) "Wallpaper bawaan" else "Wallpaper kustom terpasang"
        ) {
            pickWallpaper.launch(arrayOf("image/*"))
        }
        row("Wallpaper bawaan", "Hapus wallpaper kustom") {
            Store.wallpaperPath = ""
            Store.save()
            Ui.applyChat(this, b.root)
            toast("Wallpaper bawaan dipakai")
            buildPage()
        }
        section("Ikon aplikasi")
        val iconChoices = listOf(
            "default" to "Kalkulator (bawaan)",
            "chat" to "Chat hijau",
            "dark" to "Gelap"
        )
        for ((key, label) in iconChoices) {
            row(label, if (Store.appIcon == key) "Dipakai ✓" else "") {
                applyAppIcon(key)
                buildPage()
            }
        }
        section("Ukuran font")
        val sizes = listOf("Kecil", "Normal", "Besar")
        for ((idx, label) in sizes.withIndex()) {
            row(label, if (Store.fontSizeMode == idx) "Dipakai ✓" else "") {
                Store.fontSizeMode = idx
                Store.save()
                toast("Ukuran font: $label")
                buildPage()
            }
        }

    }

    private fun buildAccessibility() {
        section("Aksesibilitas")
        switchRow("Kontras tinggi", "Teks lebih terang dan terbaca", Store.highContrast) { v ->
            Store.highContrast = v
            Store.save()
            Ui.applyChat(this, b.root)
            toast(if (v) "Kontras tinggi aktif" else "Kontras tinggi nonaktif")
        }
        switchRow("Kurangi animasi", "Nonaktifkan animasi pesan masuk", Store.reduceAnim) { v ->
            Store.reduceAnim = v
            Store.save()
            toast(if (v) "Animasi pesan dikurangi" else "Animasi pesan normal")
        }
    }

    private fun buildLists() {
        section("Daftar kustom")
        b.pageRoot.addView(TextView(this).apply {
            text = "Daftar yang kamu buat menjadi chip filter di atas tab Chat."
            textSize = 13f
            setTextColor(Color.parseColor("#FF8696A0"))
            setPadding(dp(20), dp(10), dp(20), dp(12))
        })
        actionButton("+ Buat daftar baru") { showCreateListDialog() }
        section("Daftar kamu")
        row("Belum dibaca", "Preset") {
            toast("Gunakan chip Belum dibaca di tab Chat")
        }
        row("Favorit", "Tambah orang atau grup") { showFavoritesEditor() }
        row("Grup", "Preset") {
            toast("Gunakan chip Grup di tab Chat")
        }
        val customs = Store.customLists()
        if (customs.isEmpty()) {
            row("Belum ada daftar kustom", "")
        }
        for (list in customs) {
            row(list.name, "${list.ids.size} chat") { showListOptions(list.id, list.name) }
        }
    }

    private fun showListOptions(listId: String, name: String) {
        Dialogs.builder(this)
            .setTitle(name)
            .setItems(arrayOf("Ubah nama", "Hapus daftar")) { _, which ->
                if (which == 0) {
                    val input = EditText(this).apply {
                        setText(name)
                        setSelection(name.length)
                        setSingleLine(true)
                    }
                    Dialogs.builder(this)
                        .setTitle("Ubah nama daftar")
                        .setView(input)
                        .setPositiveButton("Simpan") { _, _ ->
                            val n = input.text.toString().trim()
                            if (n.isNotEmpty()) {
                                Store.renameCustomList(listId, n)
                                buildPage()
                            }
                        }
                        .setNegativeButton("Batal", null)
                        .show()
                } else {
                    Dialogs.builder(this)
                        .setTitle("Hapus daftar")
                        .setMessage("Daftar \"$name\" dihapus? Chat di dalamnya tidak ikut terhapus.")
                        .setPositiveButton("Hapus") { _, _ ->
                            Store.deleteCustomList(listId)
                            buildPage()
                        }
                        .setNegativeButton("Batal", null)
                        .show()
                }
            }
            .show()
    }

    private fun showCreateListDialog() {
        val input = EditText(this).apply {
            hint = "Nama daftar (mis. Keluarga)"
            setSingleLine(true)
        }
        Dialogs.builder(this)
            .setTitle("Buat daftar baru")
            .setView(input)
            .setPositiveButton("Lanjut") { _, _ ->
                val name = input.text.toString().trim()
                if (name.isEmpty()) {
                    toast("Nama daftar kosong")
                    return@setPositiveButton
                }
                showMemberPickerDialog(name)
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun showMemberPickerDialog(listName: String) {
        val contacts = Store.allContacts().filter { !Store.isGroup(it.id) }
        if (contacts.isEmpty()) {
            Store.addCustomList(listName, emptyList())
            buildPage()
            return
        }
        val chosen = mutableSetOf<String>()
        val names = contacts.map { it.name }.toTypedArray()
        val checked = BooleanArray(contacts.size)
        Dialogs.builder(this)
            .setTitle("Pilih anggota: $listName")
            .setMultiChoiceItems(names, checked) { _, which, isChecked ->
                if (isChecked) chosen.add(contacts[which].id) else chosen.remove(contacts[which].id)
            }
            .setPositiveButton("Buat") { _, _ ->
                Store.addCustomList(listName, chosen.toList())
                toast("Daftar $listName dibuat (${chosen.size} chat)")
                buildPage()
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun showFavoritesEditor() {
        val contacts = Store.allContacts().filter { !Store.isGroup(it.id) }
        if (contacts.isEmpty()) {
            toast("Belum ada kontak")
            return
        }
        val names = contacts.map { it.name }.toTypedArray()
        val checked = BooleanArray(contacts.size) { Store.isFavorite(contacts[it].id) }
        Dialogs.builder(this)
            .setTitle("Favorit")
            .setMessage("Centang untuk menambahkan ke favorit (chip Favorit di tab Chat).")
            .setMultiChoiceItems(names, checked) { _, which, isChecked ->
                Store.setFavorite(contacts[which].id, isChecked)
            }
            .setPositiveButton("Selesai") { _, _ -> buildPage() }
            .setNegativeButton("Tutup", null)
            .show()
    }

    private fun dirSize(dir: File): Long {
        if (!dir.exists()) return 0L
        var total = 0L
        dir.walkTopDown().forEach { if (it.isFile) total += it.length() }
        return total
    }

    private fun buildStorage() {
        section("Penyimpanan perangkat")
        val mediaSize = dirSize(File(filesDir, "media"))
        val stickerSize = dirSize(File(filesDir, "stickers"))
        val statusSize = dirSize(File(filesDir, "status"))
        val profileSize = dirSize(File(filesDir, "profiles"))
        val cacheSize = dirSize(cacheDir)
        row("Media chat", MessageCodec.formatSize(mediaSize))
        row("Stiker", MessageCodec.formatSize(stickerSize))
        row("Status", MessageCodec.formatSize(statusSize))
        row("Profil & wallpaper", MessageCodec.formatSize(profileSize + Store.wallpaperPath.let { if (it.isBlank()) 0L else File(it).length() }))
        row("Cache sementara", MessageCodec.formatSize(cacheSize))
        actionButton("Bersihkan cache") {
            try { cacheDir.deleteRecursively() } catch (_: Exception) {}
            toast("Cache dibersihkan")
            buildPage()
        }
        section("Per chat (media)")
        val perChat = Store.allContacts().map { c ->
            val size = Store.messagesFor(c.id).sumOf { m ->
                if (m.type in setOf("image", "doc", "audio", "sticker")) File(m.mediaPath).length() else 0L
            }
            c to size
        }.filter { it.second > 0 }.sortedByDescending { it.second }
        if (perChat.isEmpty()) {
            row("Belum ada media lokal", "")
        }
        for ((c, size) in perChat) {
            row(c.name, MessageCodec.formatSize(size)) {
                Dialogs.builder(this)
                    .setTitle("Penyimpanan ${c.name}")
                    .setMessage("Media lokal chat ini memakai ${MessageCodec.formatSize(size)}. Hapus salinan lokalnya?")
                    .setPositiveButton("Hapus media") { _, _ ->
                        var removed = 0
                        for (m in Store.messagesFor(c.id)) {
                            if (m.type in setOf("image", "doc", "audio", "sticker") && File(m.mediaPath).delete()) removed++
                        }
                        toast("$removed file dihapus")
                        buildPage()
                    }
                    .setNegativeButton("Batal", null)
                    .show()
            }
        }
    }

    private fun setWallpaper(uri: android.net.Uri) {
        Thread {
            try {
                val copied = MessageCodec.copyUriToFile(this, uri) ?: run {
                    runOnUiThread { toast("Gagal membaca gambar") }
                    return@Thread
                }
                val dir = File(filesDir, "wallpaper").apply { mkdirs() }
                val out = File(dir, "bg.jpg")
                copied.copyTo(out, overwrite = true)
                Store.wallpaperPath = out.absolutePath
                Store.save()
                runOnUiThread {
                    Ui.applyChat(this, b.root)
                    toast("Wallpaper chat diperbarui")
                    buildPage()
                }
            } catch (_: Exception) {
                runOnUiThread { toast("Gagal memasang wallpaper") }
            }
        }.start()
    }

    private fun applyAppIcon(key: String) {
        try {
            val pm = packageManager
            fun setEnabled(className: String, enabled: Boolean) {
                pm.setComponentEnabledSetting(
                    android.content.ComponentName(packageName, className),
                    if (enabled) android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                    else android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    android.content.pm.PackageManager.DONT_KILL_APP
                )
            }
            val main = CalculatorActivity::class.java.name
            val altChat = "$packageName.AltChatIcon"
            val altDark = "$packageName.AltDarkIcon"
            setEnabled(main, key == "default")
            setEnabled(altChat, key == "chat")
            setEnabled(altDark, key == "dark")
            Store.appIcon = key
            Store.save()
            toast("Ikon aplikasi diperbarui — cek di launcher")
        } catch (_: Exception) {
            toast("Gagal mengganti ikon aplikasi")
        }
    }

    private fun exportBackup(uri: android.net.Uri) {
        Thread {
            try {
                Store.save()
                val stateJson = getSharedPreferences("smartcalc_state", MODE_PRIVATE).getString("state", "") ?: ""
                val out = contentResolver.openOutputStream(uri) ?: throw Exception("no stream")
                java.util.zip.ZipOutputStream(out).use { zip ->
                    zip.putNextEntry(java.util.zip.ZipEntry("backup.json"))
                    zip.write(stateJson.toByteArray(Charsets.UTF_8))
                    zip.closeEntry()
                    for (dirName in listOf("media", "stickers", "status", "profiles", "wallpaper")) {
                        val d = File(filesDir, dirName)
                        if (!d.exists()) continue
                        d.walkTopDown().filter { it.isFile }.forEach { f ->
                            val rel = f.relativeTo(filesDir).path
                            zip.putNextEntry(java.util.zip.ZipEntry(rel))
                            f.inputStream().use { it.copyTo(zip) }
                            zip.closeEntry()
                        }
                    }
                }
                runOnUiThread { toast("Backup disimpan") }
            } catch (_: Exception) {
                runOnUiThread { toast("Gagal membuat backup") }
            }
        }.start()
    }

    private fun importBackup(uri: android.net.Uri) {
        Thread {
            try {
                var stateJson = ""
                val input = contentResolver.openInputStream(uri) ?: throw Exception("no stream")
                java.util.zip.ZipInputStream(input).use { zip ->
                    var entry = zip.nextEntry
                    while (entry != null) {
                        val name = entry.name
                        if (name == "backup.json") {
                            stateJson = zip.readBytes().toString(Charsets.UTF_8)
                        } else if (listOf("media/", "stickers/", "status/", "profiles/", "wallpaper/").any { name.startsWith(it) }) {
                            val outFile = File(filesDir, name)
                            val canonicalDir = filesDir.canonicalPath
                            if (outFile.canonicalPath.startsWith(canonicalDir)) {
                                outFile.parentFile?.mkdirs()
                                outFile.outputStream().use { zip.copyTo(it) }
                            } else {
                                zip.readBytes()
                            }
                        } else {
                            zip.readBytes()
                        }
                        zip.closeEntry()
                        entry = zip.nextEntry
                    }
                }
                if (stateJson.isBlank()) throw Exception("backup.json tidak ditemukan")
                getSharedPreferences("smartcalc_state", MODE_PRIVATE).edit().putString("state", stateJson).commit()
                runOnUiThread {
                    Toast.makeText(this, "Backup dipulihkan. Aplikasi dimulai ulang…", Toast.LENGTH_LONG).show()
                    android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                        android.os.Process.killProcess(android.os.Process.myPid())
                    }, 800)
                }
            } catch (_: Exception) {
                runOnUiThread { toast("Gagal memulihkan backup") }
            }
        }.start()
    }


    private fun buildChats() {
        section("Chat")
        switchRow("Kirim dengan Enter", "Enter mengirim pesan, bukan baris baru", Store.enterSend) { v ->
            Store.enterSend = v; Store.save()
        }
        switchRow("Tetap diarsipkan", "Chat yang diarsipkan tetap tersembunyi", Store.keepArchived) { v ->
            Store.keepArchived = v; Store.save()
        }
        row("Tampilan", Themes.byId(Store.themeId).label) {
            startActivity(intent(this, "tema"))
        }
        row("Daftar", "Filter chat kustom") {
            startActivity(intent(this, "lists"))
        }
        row("Penyimpanan", "Ukuran media per chat") {
            startActivity(intent(this, "storage"))
        }
        section("Backup")
        actionButton("Ekspor backup") {
            exportBackupLauncher.launch("smartcalc-backup.zip")
        }
        actionButton("Pulihkan backup") {
            importBackupLauncher.launch(arrayOf("application/zip", "application/octet-stream"))
        }
        section("Data panggilan")
        row("Hapus semua log panggilan", "${Store.callLogs().size} entri") {
            Dialogs.builder(this)
                .setTitle("Hapus log panggilan")
                .setMessage("Semua riwayat panggilan dihapus dari perangkat ini.")
                .setPositiveButton("Hapus") { _, _ ->
                    Store.clearCallLogs()
                    toast("Log panggilan dihapus")
                    buildPage()
                }
                .setNegativeButton("Batal", null)
                .show()
        }
        section("Versi aplikasi")
        row(
            "SmartCalc ${BuildConfig.VERSION_NAME}",
            "Build ${BuildConfig.VERSION_CODE} · Android 7.0+"
        )
        actionButton("Periksa update") {
            UpdateManager.check(this, manual = true)
        }

    }
}
