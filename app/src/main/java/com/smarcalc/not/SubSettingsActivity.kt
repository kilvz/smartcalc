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
import com.smarcalc.not.util.Crypto
import com.smarcalc.not.util.Dialogs
import com.smarcalc.not.util.Nav

class SubSettingsActivity : BaseActivity() {

    companion object {
        const val EXTRA_PAGE = "page"
        fun intent(ctx: android.content.Context, page: String): Intent =
            Intent(ctx, SubSettingsActivity::class.java).putExtra(EXTRA_PAGE, page)
    }

    private lateinit var b: ActivitySubSettingsBinding
    private var page = "profil"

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
            "tema" -> "Tema"
            "chat" -> "Chat"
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
            else -> buildProfile()
        }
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

    private fun buildChats() {
        section("Chat")
        switchRow("Kirim dengan Enter", "Enter mengirim pesan, bukan baris baru", Store.enterSend) { v ->
            Store.enterSend = v; Store.save()
        }
        switchRow("Tetap diarsipkan", "Chat yang diarsipkan tetap tersembunyi", Store.keepArchived) { v ->
            Store.keepArchived = v; Store.save()
        }
        row("Tema chat", Themes.byId(Store.themeId).label) {
            startActivity(intent(this, "tema"))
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
    }
}
