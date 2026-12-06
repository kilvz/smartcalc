package com.smarcalc.not

import android.content.Intent
import android.os.Bundle
import android.widget.EditText
import android.widget.Toast
import com.smarcalc.not.data.Store
import com.smarcalc.not.util.Crypto
import com.smarcalc.not.util.Dialogs
import com.smarcalc.not.util.Nav

/** Membuka link panggilan smarcalc://call/start?phone=...&video=0/1 setelah verifikasi PIN. */
class CallLinkActivity : BaseActivity() {

    private var targetPhone = ""
    private var targetVideo = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Store.init(this)
        val data = intent.data
        targetPhone = data?.getQueryParameter("phone")?.filter { it.isDigit() } ?: ""
        targetVideo = data?.getQueryParameter("video") != "0"
        if (targetPhone.isBlank()) {
            Toast.makeText(this, "Link panggilan tidak valid", Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        if (Store.pinHash.isBlank() || !Store.onboarded) {
            proceed()
            return
        }
        val input = EditText(this).apply {
            hint = "PIN Anda"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
            setSingleLine(true)
        }
        Dialogs.builder(this)
            .setTitle("Masukkan PIN")
            .setMessage("Verifikasi PIN untuk membuka link panggilan.")
            .setView(input)
            .setPositiveButton("Buka") { _, _ ->
                val pin = input.text.toString().trim()
                if (Crypto.pinHash(Store.phone, pin) == Store.pinHash) {
                    proceed()
                } else {
                    Toast.makeText(this, "PIN salah", Toast.LENGTH_SHORT).show()
                    finish()
                }
            }
            .setNegativeButton("Batal") { _, _ -> finish() }
            .setOnCancelListener { finish() }
            .show()
    }

    private fun proceed() {
        val contact = Store.contactByPhone(targetPhone)
        Nav.open(
            this,
            Intent(this, CallActivity::class.java)
                .putExtra(CallActivity.EXTRA_MODE, "outgoing")
                .putExtra(CallActivity.EXTRA_PHONE, targetPhone)
                .putExtra(CallActivity.EXTRA_NAME, contact?.name?.ifBlank { targetPhone } ?: targetPhone)
                .putExtra(CallActivity.EXTRA_AUDIO_ONLY, !targetVideo)
        )
        finish()
    }
}
