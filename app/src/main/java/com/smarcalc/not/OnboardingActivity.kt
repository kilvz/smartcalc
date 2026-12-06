package com.smarcalc.not

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import com.smarcalc.not.data.Store
import com.smarcalc.not.databinding.ActivityOnboardingBinding
import com.smarcalc.not.net.ChatClient
import com.smarcalc.not.util.Crypto
import com.smarcalc.not.util.Dialogs
import org.json.JSONObject

class OnboardingActivity : BaseActivity() {

    private lateinit var b: ActivityOnboardingBinding
    private var busy = false
    private var phone = ""
    private var pinHash = ""
    private var passHash = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityOnboardingBinding.inflate(layoutInflater)
        setContentView(b.root)
        Store.init(this)

        window.statusBarColor = 0xFF0B141A.toInt()
        window.navigationBarColor = 0xFF0B141A.toInt()

        b.btnNext.setOnClickListener { submit() }
        b.tvOnboardLang.text = if (Store.resolvedLanguage() == "en") "English" else "Bahasa Indonesia"
        b.rowLanguage.setOnClickListener {
            val options = arrayOf("Bahasa Indonesia", "English")
            val checked = if (Store.resolvedLanguage() == "en") 1 else 0
            Dialogs.builder(this)
                .setTitle("Bahasa aplikasi")
                .setSingleChoiceItems(options, checked) { d, which ->
                    d.dismiss()
                    val code = if (which == 1) "en" else "id"
                    if (Store.appLanguage != code) {
                        Store.appLanguage = code
                        Store.save()
                        androidx.appcompat.app.AppCompatDelegate.setApplicationLocales(
                            androidx.core.os.LocaleListCompat.create(java.util.Locale.forLanguageTag(code))
                        )
                    }
                }
                .setNegativeButton("Batal", null)
                .show()
        }
    }

    private fun submit() {
        if (busy) return
        b.tvError.visibility = android.view.View.GONE

        val phoneInput = b.etPhone.text?.toString()?.trim()?.filter { it.isDigit() }.orEmpty()
        val password = b.etPassword.text?.toString().orEmpty()
        val pin = b.etPin.text?.toString()?.trim().orEmpty()

        if (phoneInput.length < 8) return fail("Nomor HP minimal 8 angka")
        if (!pin.matches(Regex("^[0-9]{4,8}$"))) return fail("PIN harus 4-8 angka (4 angka sudah sah)")
        if (password.isNotEmpty() && password.length < 6) {
            return fail("Password tambahan minimal 6 karakter — atau kosongkan saja (opsional)")
        }

        phone = normalizePhone(phoneInput)
        pinHash = Crypto.pinHash(phone, pin)
        passHash = Crypto.passHash(phone, password)

        setBusy(true)
        ChatClient.accountRegister(phone, pinHash, passHash, phone) { code, obj ->
            setBusy(false)
            when {
                code == 200 && obj?.optBoolean("ok") == true -> success(obj)
                code == 409 -> tryLogin()
                else -> fail(obj?.optString("error") ?: "Tidak bisa menghubungi server")
            }
        }
    }

    private fun tryLogin() {
        setBusy(true)
        ChatClient.accountLogin(phone, pinHash) { _, obj ->
            setBusy(false)
            if (obj?.optBoolean("ok") == true) {
                success(obj)
                return@accountLogin
            }
            when (obj?.optString("reason")) {
                "pin_mismatch" -> askReset()
                "not_found" -> fail("Akun tidak ditemukan. Coba lagi.")
                else -> fail(obj?.optString("error") ?: "Login gagal")
            }
        }
    }

    private fun askReset() {
        Dialogs.builder(this)
            .setTitle("PIN berbeda")
            .setMessage("Nomor ini sudah terdaftar dengan PIN lain. Kalau Anda lupa PIN, chat bisa direset dan dimulai dari awal — semua pesan di server untuk nomor ini akan dihapus.\n\nKalau dulu mengisi password pemulihan, isi password yang sama di kolom password.")
            .setPositiveButton("Reset & mulai baru") { _, _ -> doReset() }
            .setNegativeButton("Batal") { _, _ ->
                b.etPin.setText("")
                b.etPin.requestFocus()
            }
            .show()
    }

    private fun doReset() {
        setBusy(true)
        ChatClient.accountReset(phone, pinHash, passHash, phone) { _, obj ->
            setBusy(false)
            if (obj?.optBoolean("ok") == true) {
                Toast.makeText(this, "Chat direset. Mulai dari awal.", Toast.LENGTH_LONG).show()
                success(obj)
            } else {
                fail(obj?.optString("error") ?: "Reset gagal")
            }
        }
    }

    private fun success(obj: JSONObject) {
        Store.onboarded = true
        Store.phone = phone
        Store.pin = ""
        Store.pinHash = pinHash
        Store.passHash = passHash
        Store.accountToken = obj.optString("token")
        val user = obj.optJSONObject("user")
        Store.userName = user?.optString("name").orEmpty().ifBlank { phone }
        Store.pendingSync = true
        Store.save()

        Toast.makeText(this, "Akun siap. PIN Anda sekarang membuka chat.", Toast.LENGTH_LONG).show()
        val i = Intent(this, CalculatorActivity::class.java)
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        startActivity(i)
        finish()
    }

    private fun fail(message: String) {
        b.tvError.text = message
        b.tvError.visibility = android.view.View.VISIBLE
    }

    private fun setBusy(value: Boolean) {
        busy = value
        b.btnNext.isEnabled = !value
        b.btnNext.text = if (value) "Memproses…" else "Lanjut"
        b.btnNext.alpha = if (value) 0.6f else 1f
    }

    private fun normalizePhone(p: String): String {
        var s = p
        if (s.startsWith("0")) s = "62" + s.drop(1)
        else if (s.startsWith("8")) s = "62$s"
        return s
    }
}
