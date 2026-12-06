package com.smarcalc.not

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import com.smarcalc.not.data.Store
import com.smarcalc.not.data.Themes
import com.smarcalc.not.databinding.ActivitySettingsBinding
import com.smarcalc.not.net.ChatClient
import com.smarcalc.not.net.UpdateManager
import com.smarcalc.not.util.Crypto
import com.smarcalc.not.util.Nav
import com.smarcalc.not.util.Dialogs
import com.smarcalc.not.util.Fmt
import com.smarcalc.not.util.Trivia
import com.smarcalc.not.util.Ui

class SettingsActivity : BaseActivity() {

    private lateinit var b: ActivitySettingsBinding


    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(b.root)
        Store.init(this)
        Ui.applyChat(this, b.root)

        b.etName.setText(Store.userName)
        b.etPhone.setText(Store.phone)
        b.etPhone.isEnabled = false
        b.etPhone.alpha = 0.6f
        b.tvVersion.text = "SmartCalc ${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})"
        b.tvVersion.setTextColor(Store.theme.textSecondary)
        b.tvFooter.text = "SmartCalc ${BuildConfig.VERSION_NAME} · Server: samrtcalc · Screenshot & rekaman layar diblokir."
        b.btnUpdate.setOnClickListener { UpdateManager.check(this, manual = true) }

        b.spTheme.adapter = Ui.spinnerAdapter(this, Themes.ALL.map { it.label })

        b.spTheme.setSelection(Themes.ALL.indexOfFirst { it.id == Store.themeId }.let { if (it < 0) 0 else it })

        b.spTheme.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: android.view.View?, position: Int, id: Long) {
                Store.themeId = Themes.ALL[position].id
                Store.save()
                Ui.applyChat(this@SettingsActivity, b.root)
                b.tvThemeSub.text = Themes.ALL[position].label
                (b.spTheme.selectedView as? android.widget.TextView)?.setTextColor(Store.theme.inputText)
                b.tvFooter.setTextColor(Store.theme.textSecondary)
            }

            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
        }

        b.btnBack.setOnClickListener { Nav.close(this) }
        refreshProfileHeader()
        b.btnProfileSearch.setOnClickListener { Nav.open(this, Intent(this, SearchActivity::class.java)) }
        b.btnProfileShare.setOnClickListener {
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, "Hubungi saya di SmartCalc: ${b.tvHandle.text} · https://samrtcalc.alwaysdata.net/")
            }
            startActivity(Intent.createChooser(send, "Bagikan profil"))
        }
        b.btnProfileEdit.setOnClickListener {
            scrollToView(b.formSection)
            b.etName.requestFocus()
        }
        b.avatarProfile.setOnClickListener {
            Nav.open(this, SubSettingsActivity.intent(this, "profil"))
        }
        b.btnAvatarPlus.setOnClickListener {
            Nav.open(this, SubSettingsActivity.intent(this, "profil"))
        }
        b.rowProfile.setOnClickListener { Nav.open(this, SubSettingsActivity.intent(this, "profil")) }
        b.rowAccount.setOnClickListener { Nav.open(this, SubSettingsActivity.intent(this, "akun")) }
        b.rowTheme.setOnClickListener { Nav.open(this, SubSettingsActivity.intent(this, "tema")) }
        b.rowChats.setOnClickListener { Nav.open(this, SubSettingsActivity.intent(this, "chat")) }
        b.rowPrivacy.setOnClickListener { Nav.open(this, SubSettingsActivity.intent(this, "privasi")) }
        b.rowNotif.setOnClickListener { Nav.open(this, SubSettingsActivity.intent(this, "notif")) }
        b.btnSave.setOnClickListener { save() }
        b.btnLock.setOnClickListener { lockNow() }
    }

    override fun onResume() {
        super.onResume()
        refreshProfileHeader()
    }

    private fun save() {
        val newPin = b.etNewPin.text?.toString()?.trim().orEmpty()
        val oldPin = b.etOldPin.text?.toString()?.trim().orEmpty()

        if (newPin.isNotEmpty()) {
            if (Crypto.pinHash(Store.phone, oldPin) != Store.pinHash) {
                Toast.makeText(this, "PIN lama salah", Toast.LENGTH_SHORT).show()
                return
            }
            if (!newPin.matches(Regex("^[0-9]{4,8}$"))) {
                Toast.makeText(this, "PIN baru harus 4-8 angka", Toast.LENGTH_SHORT).show()
                return
            }
            val newHash = Crypto.pinHash(Store.phone, newPin)
            ChatClient.accountChangePin(Store.phone, Store.pinHash, newHash) { code, obj ->
                if (code == 200) {
                    Store.pinHash = newHash
                    applyProfile()
                    Toast.makeText(this, "PIN diperbarui", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(this, obj?.optString("error") ?: "Gagal mengubah PIN di server", Toast.LENGTH_LONG).show()
                }
            }
            return
        }
        applyProfile()
    }

    private fun applyProfile() {
        Store.userName = b.etName.text?.toString()?.trim().orEmpty()
        Store.save()
        refreshProfileHeader()
        ChatClient.disconnect()
        ChatClient.connect(Store.serverUrl, Store.phone, Store.userName)
        b.etOldPin.setText("")
        b.etNewPin.setText("")
        Toast.makeText(this, "Pengaturan tersimpan", Toast.LENGTH_SHORT).show()
    }

    private fun refreshProfileHeader() {
        val name = Store.userName.ifBlank { Store.phone }
        b.tvProfileName.text = name.ifBlank { "Pengguna" }
        b.avatarProfile.text = Fmt.initial(name.ifBlank { "S" })
        val myPhoto = Ui.avatarDrawable(this, Store.profileFor(Store.phone).photo)
        if (myPhoto != null) {
            b.avatarProfile.background = myPhoto
            b.avatarProfile.text = ""
        } else {
            b.avatarProfile.background = resources.getDrawable(R.drawable.bg_avatar, theme)
        }
        val handleBase = Store.userName.ifBlank { Store.phone }
            .lowercase().filter { it.isLetterOrDigit() }
        b.tvHandle.text = "@" + handleBase.ifBlank { "smartcalc" }
        val facts = Trivia.BUILTIN
        b.tvBubble.text = facts[kotlin.random.Random.nextInt(facts.size)].take(52) + "…"
        b.tvThemeSub.text = Themes.ALL.firstOrNull { it.id == Store.themeId }?.label ?: "Tema"
    }

    private fun scrollToView(target: android.view.View) {
        b.scrollSettings.smoothScrollTo(0, absTop(target))
    }

    private fun absTop(v: android.view.View): Int {
        var y = v.top
        var p: android.view.View? = v.parent as? android.view.View
        while (p != null && p != b.scrollSettings) {
            y += p.top
            p = p.parent as? android.view.View
        }
        return y
    }

    private fun openNotifSettings() {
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
                Toast.makeText(this, "Buka Pengaturan Android > Notifikasi > SmartCalc", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun lockNow() {
        ChatClient.disconnect()
        val i = Intent(this, CalculatorActivity::class.java)
        i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        startActivity(i)
        finish()
    }
}
