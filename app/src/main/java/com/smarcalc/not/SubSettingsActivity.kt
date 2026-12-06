package com.smarcalc.not

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.google.android.material.switchmaterial.SwitchMaterial
import com.smarcalc.not.data.Store
import com.smarcalc.not.data.Themes
import com.smarcalc.not.databinding.ActivitySubSettingsBinding
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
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
            "akun" -> tr("Akun", "Account")
            "privasi" -> tr("Privasi", "Privacy")
            "notif" -> tr("Notifikasi", "Notifications")
            "tema" -> tr("Tampilan", "Appearance")
            "chat" -> tr("Chat", "Chats")
            "aksesibilitas" -> tr("Aksesibilitas", "Accessibility")
            "bahasa" -> tr("Bahasa aplikasi", "App language")
            "lists" -> tr("Daftar", "Lists")
            "storage" -> tr("Penyimpanan dan data", "Storage and data")
            else -> tr("Profil", "Profile")
        }
        buildPage()
    }

    override fun onResume() {
        super.onResume()
        com.smarcalc.not.util.Ui.applyChat(this, b.root)
    }

    // ---------- Pembangun UI ----------

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    /** Label dua bahasa untuk halaman pengaturan (Indonesia / English). */
    private fun tr(idText: String, enText: String): String =
        if (Store.resolvedLanguage() == "en") enText else idText

    private fun addDivider() {
        val d = View(this).apply {
            setBackgroundColor(Color.parseColor("#FF1F2C34"))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 1
            ).apply { setMargins(dp(20), 0, dp(20), 0) }
        }
        b.pageRoot.addView(d)
    }

    private fun section(title: String) {
        val tv = TextView(this).apply {
            text = title
            setTextColor(Color.parseColor("#FF8696A0"))
            textSize = 14f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(dp(20), dp(24), dp(20), dp(8))
        }
        b.pageRoot.addView(tv)
    }

    private fun row(title: String, sub: String = "", danger: Boolean = false, iconRes: Int = 0, onClick: (() -> Unit)? = null): LinearLayout {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            if (iconRes == 0) setPadding(dp(20), dp(12), dp(20), dp(12))
            setBackgroundResource(android.R.drawable.list_selector_background)
            if (onClick != null) setOnClickListener { onClick() }
        }
        val t = TextView(this).apply {
            text = title
            textSize = 16f
            setTextColor(if (danger) Color.parseColor("#FFF26D6D") else Color.parseColor("#FFE9EDEF"))
        }
        col.addView(t)
        if (sub.isNotBlank()) {
            val s = TextView(this).apply {
                text = sub
                textSize = 13f
                setTextColor(Color.parseColor("#FF8696A0"))
                setPadding(0, dp(2), 0, 0)
            }
            col.addView(s)
        }
        if (iconRes != 0) {
            val outer = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(20), dp(12), dp(20), dp(12))
                setBackgroundResource(android.R.drawable.list_selector_background)
                if (onClick != null) setOnClickListener { onClick() }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
                )
            }
            val icon = ImageView(this).apply {
                setImageResource(iconRes)
                setColorFilter(Color.parseColor("#FF8696A0"))
                layoutParams = LinearLayout.LayoutParams(dp(24), dp(24)).apply { marginEnd = dp(16) }
            }
            col.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            outer.addView(icon)
            outer.addView(col)
            b.pageRoot.addView(outer)
        } else {
            b.pageRoot.addView(col)
        }
        addDivider()
        return col
    }

    private fun switchRow(title: String, sub: String, checked: Boolean, iconRes: Int = 0, onChange: (Boolean) -> Unit) {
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
            text = title; textSize = 16f
            setTextColor(Color.parseColor("#FFE9EDEF"))
        })
        if (sub.isNotBlank()) {
            col.addView(TextView(this).apply {
                text = sub; textSize = 13f
                setTextColor(Color.parseColor("#FF8696A0"))
                setPadding(0, dp(2), 0, 0)
            })
        }
        val sw = SwitchMaterial(this).apply {
            isChecked = checked
            trackTintList = android.content.res.ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(Color.parseColor("#FF00A884"), Color.parseColor("#FF3B4A54"))
            )
            thumbTintList = android.content.res.ColorStateList.valueOf(Color.WHITE)
            setOnCheckedChangeListener { _, v -> onChange(v) }
        }
        if (iconRes != 0) {
            wrap.addView(ImageView(this).apply {
                setImageResource(iconRes)
                setColorFilter(Color.parseColor("#FF8696A0"))
                layoutParams = LinearLayout.LayoutParams(dp(24), dp(24)).apply { marginEnd = dp(16) }
            })
        }
        wrap.addView(col)
        wrap.addView(sw)
        b.pageRoot.addView(wrap)
        addDivider()
    }

    private fun input(hint: String, value: String = "", password: Boolean = false, numeric: Boolean = false): EditText {
        val et = EditText(this).apply {
            this.hint = hint
            setHintTextColor(Color.parseColor("#FF667781"))
            setTextColor(Color.parseColor("#FFE9EDEF"))
            textSize = 16f
            setSingleLine(true)
            setText(value)
            setPadding(dp(2), dp(10), dp(2), dp(10))
            setBackgroundResource(R.drawable.bg_setting_input)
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
                    cornerRadius = dp(24).toFloat()
                    setColor(Color.parseColor("#FFB3261E"))
                }
            } else {
                context.getDrawable(R.drawable.bg_setting_button)
            }
            setOnClickListener { onClick() }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(48)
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
            "bahasa" -> buildBahasa()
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
        val curProfile = Store.profileFor(Store.phone)
        // Avatar besar di tengah — ketuk untuk ganti foto (gaya halaman profil WhatsApp)
        val avatarBox = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(112), dp(112)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                topMargin = dp(24)
                bottomMargin = dp(8)
            }
        }
        val avatarTv = TextView(this).apply {
            text = Fmt.initial(Store.userName.ifBlank { Store.phone.ifBlank { "S" } })
            gravity = Gravity.CENTER
            textSize = 40f
            setTextColor(Color.WHITE)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            background = resources.getDrawable(R.drawable.bg_avatar, theme)
            layoutParams = FrameLayout.LayoutParams(dp(112), dp(112))
        }
        Ui.avatarDrawable(this, curProfile.photo)?.let {
            avatarTv.background = it
            avatarTv.text = ""
        }
        val plusBadge = TextView(this).apply {
            text = "+"
            gravity = Gravity.CENTER
            textSize = 20f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(Color.parseColor("#FF07221A"))
            background = resources.getDrawable(R.drawable.bg_green_circle, theme)
            layoutParams = FrameLayout.LayoutParams(dp(36), dp(36), Gravity.BOTTOM or Gravity.END)
        }
        avatarBox.addView(avatarTv)
        avatarBox.addView(plusBadge)
        avatarBox.setOnClickListener { pickProfilePhoto.launch(arrayOf("image/*")) }
        b.pageRoot.addView(avatarBox)

        val etName = input(tr("Nama tampilan", "Display name"), Store.userName)
        val etAbout = input(tr("Tentang Anda (maks 140 karakter)", "About you (max 140 characters)"), curProfile.about)
        row(Store.phone.ifBlank { "-" }, tr("Nomor terdaftar", "Registered number"))

        actionButton(tr("Simpan", "Save")) {
            val name = etName.text.toString().trim()
            if (name.isEmpty()) {
                toast(tr("Nama tidak boleh kosong", "Name cannot be empty"))
                return@actionButton
            }
            val about = etAbout.text.toString().trim().take(140)
            val cur = Store.profileFor(Store.phone)
            Store.setProfile(Store.phone, cur.photo, about)
            val photoB64 = cur.photo.takeIf { it.isNotBlank() && File(it).exists() }
                ?.let { MessageCodec.base64File(File(it)) } ?: ""
            ChatClient.updateProfile(photoB64, about)
            if (name != Store.userName) {
                if (Store.pinHash.isBlank()) {
                    Store.userName = name
                    Store.save()
                    toast(tr("Profil diperbarui", "Profile updated"))
                    buildPage()
                } else {
                    ChatClient.accountRename(Store.phone, Store.pinHash, name) { code, obj ->
                        if (code == 200 || code == -1) {
                            Store.userName = name
                            Store.save()
                            toast(tr("Profil diperbarui", "Profile updated"))
                            buildPage()
                        } else {
                            toast(obj?.optString("error") ?: tr("Gagal mengganti nama di server", "Failed to change name on the server"))
                        }
                    }
                }
            } else {
                toast(tr("Profil diperbarui", "Profile updated"))
                buildPage()
            }
        }

        section(tr("Bagikan", "Share"))
        row(tr("Bagikan profil saya", "Share my profile"), tr("Kirim nama & server SmartCalc", "Send name & SmartCalc server")) {
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(
                    Intent.EXTRA_TEXT,
                    "Hubungi saya di SmartCalc: ${Store.userName.ifBlank { Store.phone }} · https://samrtcalc.alwaysdata.net/"
                )
            }
            startActivity(Intent.createChooser(send, tr("Bagikan profil", "Share profile")))
        }
    }

    private fun applyNameLocal(name: String, msg: String) {
        Store.userName = name
        Store.save()
        toast(msg)
        buildPage()
    }

    private fun buildAccount() {
        section(tr("Nomor terdaftar", "Registered number"))
        row(Store.phone.ifBlank { "-" }, tr("Dipakai untuk masuk Sichat", "Used to sign in to Sichat"))

        section(tr("Ganti PIN", "Change PIN"))
        val etOldPin = input(tr("PIN lama", "Old PIN"), password = true, numeric = true)
        val etNewPin = input(tr("PIN baru (4-8 angka)", "New PIN (4-8 digits)"), password = true, numeric = true)
        actionButton(tr("Ganti PIN", "Change PIN")) {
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

        section(tr("Kunci aplikasi", "App lock"))
        row(tr("Kunci sekarang", "Lock now"), tr("Keluar ke kalkulator dan kunci chat", "Exit to calculator and lock chats")) {
            ChatClient.disconnect()
            lockToCalculator()
        }

        section(tr("Password pemulihan", "Recovery password"))
        val etOldPass = input(tr("Password lama", "Old password"), password = true)
        val etNewPass = input(tr("Password baru", "New password"), password = true)
        actionButton(tr("Ganti password", "Change password")) {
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

        section(tr("Ganti nomor HP", "Change phone number"))
        val etNewPhone = input(tr("Nomor baru (mis. 0812…)", "New number (e.g. 0812…)"), numeric = true)
        val etPinPhone = input(tr("PIN saat ini (untuk verifikasi)", "Current PIN (for verification)"), password = true, numeric = true)
        val etPassPhone = input(tr("Password pemulihan lama (opsional)", "Old recovery password (optional)"), password = true)
        actionButton(tr("Ganti nomor", "Change number")) {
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

        section(tr("Zona bahaya", "Danger zone"))
        row(tr("Hapus akun", "Delete account"), tr("Menghapus akun, pesan server & pertemanan", "Deletes account, server messages & friendships"), danger = true, iconRes = R.drawable.ic_trash) {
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
        section(tr("Pesan hilang otomatis (bawaan)", "Disappearing messages (default)"))
        val ttlLabels = if (Store.resolvedLanguage() == "en") {
            listOf("Off", "30 seconds", "1 minute", "3 minutes", "5 minutes", "10 minutes", "30 minutes", "1 hour", "24 hours")
        } else this.ttlLabels
        val viewLabels = if (Store.resolvedLanguage() == "en") {
            listOf("No limit", "Viewed 1×", "Viewed 2×", "Viewed 3×")
        } else this.viewLabels
        val ttlLabel = ttlLabels[ttlValues.indexOf(Store.secretTtlMs).let { if (it < 0) 0 else it }]
        row(tr("Hapus pesan otomatis", "Delete messages automatically"), ttlLabel, iconRes = R.drawable.ic_timer) {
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
        row(tr("Batas kali dilihat (bawaan)", "View limit (default)"), viewLabel, iconRes = R.drawable.ic_eye) {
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
        row(tr("Per chat", "Per chat"), tr("Atur dari ikon jam & mata di header chat", "Set from the timer & eye icons in the chat header"), iconRes = R.drawable.ic_chat)

        section(tr("Tanda terima", "Read receipts"))
        switchRow(tr("Tanda terima dibaca", "Read receipt"), tr("Centang dua biru pada pesan Anda", "Blue ticks on your messages"), Store.readReceipts, iconRes = R.drawable.ic_double_check) { v ->
            Store.readReceipts = v; Store.save()
        }

        section(tr("Chat diblokir", "Blocked chats"))
        val blockedIds = Store.allContacts().filter { Store.isBlocked(it.id) }
        // Blokir juga bisa tersimpan sebagai nomor langsung.
        if (blockedIds.isEmpty() && Store.allContacts().none { Store.isBlockedFor(it.phone) }) {
            row(tr("Tidak ada kontak diblokir", "No blocked contacts"), "")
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
        section(tr("Notifikasi SmartCalc", "SmartCalc notifications"))
        row(
            "Saluran notifikasi",
            "Bunyi & getar mengikuti setelan Android (channel smartcalc_v2)"
        )
        actionButton(tr("Buka pengaturan notifikasi Android", "Open Android notification settings")) {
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
        section(tr("Chat dibisukan", "Muted chats"))
        val mutedChats = Store.allContacts().filter { Store.isMuted(it.id) }
        if (mutedChats.isEmpty()) {
            row(tr("Tidak ada chat dibisukan", "No muted chats"), "")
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
        section(tr("Tema chat", "Chat theme"))
        for (t in Themes.ALL) {
            val selected = t.id == Store.themeId
            row(
                t.label,
                if (selected) tr("Dipakai ✓", "In use ✓") else ""
            ) {
                Store.themeId = t.id
                Store.save()
                toast("Tema ${t.label} diterapkan")
                buildPage()
            }
        }
        section(tr("Wallpaper chat", "Chat wallpaper"))
        row(
            "Pilih dari galeri",
            if (Store.wallpaperPath.isBlank()) "Wallpaper bawaan" else "Wallpaper kustom terpasang"
        ) {
            pickWallpaper.launch(arrayOf("image/*"))
        }
        row(tr("Wallpaper bawaan", "Default wallpaper"), tr("Hapus wallpaper kustom", "Remove custom wallpaper")) {
            Store.wallpaperPath = ""
            Store.save()
            Ui.applyChat(this, b.root)
            toast("Wallpaper bawaan dipakai")
            buildPage()
        }
        section(tr("Ikon aplikasi", "App icon"))
        val iconChoices = listOf(
            "default" to "Kalkulator (bawaan)",
            "chat" to "Chat hijau",
            "dark" to "Gelap"
        )
        for ((key, label) in iconChoices) {
            row(label, if (Store.appIcon == key) tr("Dipakai ✓", "In use ✓") else "") {
                applyAppIcon(key)
                buildPage()
            }
        }
        section(tr("Ukuran font", "Font size"))
        val sizes = listOf("Kecil", "Normal", "Besar")
        for ((idx, label) in sizes.withIndex()) {
            row(label, if (Store.fontSizeMode == idx) tr("Dipakai ✓", "In use ✓") else "") {
                Store.fontSizeMode = idx
                Store.save()
                toast("Ukuran font: $label")
                buildPage()
            }
        }

    }

    private fun buildAccessibility() {
        section(tr("Aksesibilitas", "Accessibility"))
        switchRow(tr("Kontras tinggi", "High contrast"), tr("Teks lebih terang dan terbaca", "Brighter, more readable text"), Store.highContrast, iconRes = R.drawable.ic_eye) { v ->
            Store.highContrast = v
            Store.save()
            Ui.applyChat(this, b.root)
            toast(if (v) "Kontras tinggi aktif" else "Kontras tinggi nonaktif")
        }
        switchRow(tr("Kurangi animasi", "Reduce animations"), tr("Nonaktifkan animasi pesan masuk", "Disable incoming message animations"), Store.reduceAnim, iconRes = R.drawable.ic_status) { v ->
            Store.reduceAnim = v
            Store.save()
            toast(if (v) "Animasi pesan dikurangi" else "Animasi pesan normal")
        }
    }

    private fun buildBahasa() {
        section(tr("Bahasa aplikasi", "App language"))
        row(tr("Bahasa Indonesia", "Indonesian"), if (Store.resolvedLanguage() != "en") tr("Dipakai ✓", "In use ✓") else "") {
            setAppLanguage("id")
        }
        row("English", if (Store.resolvedLanguage() == "en") tr("Dipakai ✓", "In use ✓") else "") {
            setAppLanguage("en")
        }
    }

    private fun setAppLanguage(code: String) {
        if (Store.appLanguage == code) return
        Store.appLanguage = code
        Store.save()
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.create(java.util.Locale.forLanguageTag(code)))
    }

    private fun buildLists() {
        section(tr("Daftar kustom", "Custom lists"))
        b.pageRoot.addView(TextView(this).apply {
            text = tr("Daftar yang kamu buat menjadi chip filter di atas tab Chat.", "Custom lists you create become filter chips above the Chats tab.")
            textSize = 13f
            setTextColor(Color.parseColor("#FF8696A0"))
            setPadding(dp(20), dp(10), dp(20), dp(12))
        })
        actionButton(tr("+ Buat daftar baru", "+ Create new list")) { showCreateListDialog() }
        section(tr("Daftar kamu", "Your lists"))
        row(tr("Belum dibaca", "Unread"), tr("Preset", "Preset"), iconRes = R.drawable.ic_bell) {
            toast("Gunakan chip Belum dibaca di tab Chat")
        }
        row(tr("Favorit", "Favorites"), tr("Tambah orang atau grup", "Add people or groups"), iconRes = R.drawable.ic_emoji) { showFavoritesEditor() }
        row(tr("Grup", "Groups"), tr("Preset", "Preset"), iconRes = R.drawable.ic_group) {
            toast("Gunakan chip Grup di tab Chat")
        }
        val customs = Store.customLists()
        if (customs.isEmpty()) {
            row(tr("Belum ada daftar kustom", "No custom lists yet"), "")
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
        section(tr("Penyimpanan perangkat", "Device storage"))
        val mediaSize = dirSize(File(filesDir, "media"))
        val stickerSize = dirSize(File(filesDir, "stickers"))
        val statusSize = dirSize(File(filesDir, "status"))
        val profileSize = dirSize(File(filesDir, "profiles"))
        val cacheSize = dirSize(cacheDir)
        row(tr("Media chat", "Chat media"), MessageCodec.formatSize(mediaSize), iconRes = R.drawable.ic_image)
        row(tr("Stiker", "Stickers"), MessageCodec.formatSize(stickerSize), iconRes = R.drawable.ic_emoji)
        row(tr("Status", "Status"), MessageCodec.formatSize(statusSize), iconRes = R.drawable.ic_status)
        row(tr("Profil & wallpaper", "Profile & wallpaper"), MessageCodec.formatSize(profileSize + Store.wallpaperPath.let { if (it.isBlank()) 0L else File(it).length() }), iconRes = R.drawable.ic_person)
        row(tr("Cache sementara", "Temporary cache"), MessageCodec.formatSize(cacheSize), iconRes = R.drawable.ic_trash)
        actionButton(tr("Bersihkan cache", "Clear cache")) {
            try { cacheDir.deleteRecursively() } catch (_: Exception) {}
            toast("Cache dibersihkan")
            buildPage()
        }
        section(tr("Per chat (media)", "Per chat (media)"))
        val perChat = Store.allContacts().map { c ->
            val size = Store.messagesFor(c.id).sumOf { m ->
                if (m.type in setOf("image", "doc", "audio", "sticker")) File(m.mediaPath).length() else 0L
            }
            c to size
        }.filter { it.second > 0 }.sortedByDescending { it.second }
        if (perChat.isEmpty()) {
            row(tr("Belum ada media lokal", "No local media yet"), "")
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
        section(tr("Chat", "Chats"))
        switchRow(tr("Kirim dengan Enter", "Send with Enter"), tr("Enter mengirim pesan, bukan baris baru", "Enter sends the message instead of a new line"), Store.enterSend, iconRes = R.drawable.ic_keyboard) { v ->
            Store.enterSend = v; Store.save()
        }
        switchRow(tr("Tetap diarsipkan", "Keep archived"), tr("Chat yang diarsipkan tetap tersembunyi", "Archived chats stay hidden"), Store.keepArchived, iconRes = R.drawable.ic_archive) { v ->
            Store.keepArchived = v; Store.save()
        }
        row(tr("Tampilan", "Appearance"), Themes.byId(Store.themeId).label, iconRes = R.drawable.ic_eye) {
            startActivity(intent(this, "tema"))
        }
        row(tr("Daftar", "Lists"), tr("Filter chat kustom", "Custom chat filters"), iconRes = R.drawable.ic_group) {
            startActivity(intent(this, "lists"))
        }
        row(tr("Penyimpanan", "Storage"), tr("Ukuran media per chat", "Media size per chat"), iconRes = R.drawable.ic_files_docs) {
            startActivity(intent(this, "storage"))
        }
        section(tr("Backup", "Backup"))
        actionButton(tr("Ekspor backup", "Export backup")) {
            exportBackupLauncher.launch("smartcalc-backup.zip")
        }
        actionButton(tr("Pulihkan backup", "Restore backup")) {
            importBackupLauncher.launch(arrayOf("application/zip", "application/octet-stream"))
        }
        section(tr("Data panggilan", "Call data"))
        row(tr("Hapus semua log panggilan", "Clear all call logs"), if (Store.resolvedLanguage() == "en") "${Store.callLogs().size} entries" else "${Store.callLogs().size} entri") {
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
        section(tr("Versi aplikasi", "App version"))
        row(
            "SmartCalc ${BuildConfig.VERSION_NAME}",
            "Build ${BuildConfig.VERSION_CODE} · Android 7.0+"
        )
        actionButton(tr("Periksa update", "Check for updates")) {
            UpdateManager.check(this, manual = true)
        }

    }
}
