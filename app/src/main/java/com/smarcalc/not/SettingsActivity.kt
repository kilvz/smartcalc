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
                (b.spTheme.selectedView as? android.widget.TextView)?.setTextColor(Store.theme.inputText)
                b.tvFooter.setTextColor(Store.theme.textSecondary)
            }

            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
        }

        b.btnBack.setOnClickListener { Nav.close(this) }
        b.btnSave.setOnClickListener { save() }
        b.btnLock.setOnClickListener { lockNow() }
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
        ChatClient.disconnect()
        ChatClient.connect(Store.serverUrl, Store.phone, Store.userName)
        b.etOldPin.setText("")
        b.etNewPin.setText("")
        Toast.makeText(this, "Pengaturan tersimpan", Toast.LENGTH_SHORT).show()
    }

    private fun lockNow() {
        ChatClient.disconnect()
        val i = Intent(this, CalculatorActivity::class.java)
        i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        startActivity(i)
        finish()
    }
}
