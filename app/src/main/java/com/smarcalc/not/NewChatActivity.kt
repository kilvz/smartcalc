package com.smarcalc.not

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import com.smarcalc.not.data.Store
import com.smarcalc.not.databinding.ActivityNewChatBinding
import com.smarcalc.not.net.ChatClient
import com.smarcalc.not.util.Nav

class NewChatActivity : BaseActivity() {

    private lateinit var b: ActivityNewChatBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityNewChatBinding.inflate(layoutInflater)
        setContentView(b.root)
        Store.init(this)
        com.smarcalc.not.util.Ui.applyChat(this, b.root)

        b.btnBack.setOnClickListener { Nav.close(this) }
        b.btnAdd.setOnClickListener { add() }
    }

    private fun add() {
        val rawPhone = b.etPhone.text?.toString()?.trim().orEmpty()
        val name = b.etName.text?.toString()?.trim().orEmpty()
        val phone = normalizePhone(rawPhone)

        if (rawPhone.isEmpty() && name.isEmpty()) {
            Toast.makeText(this, "Isi nomor HP atau nama kontak", Toast.LENGTH_SHORT).show()
            return
        }
        if (rawPhone.isNotEmpty() && !rawPhone.matches(Regex("^\\+?[0-9]{7,15}$"))) {
            Toast.makeText(this, "Nomor HP tidak valid", Toast.LENGTH_SHORT).show()
            return
        }

        val contact = Store.addContact(name.ifBlank { phone }, phone)
        Toast.makeText(this, "Kontak ${contact.name} ditambahkan", Toast.LENGTH_SHORT).show()

        if (phone.isNotBlank() && Store.phone.isNotBlank()) {
            ChatClient.addFriend(Store.phone, phone) { ok, message ->
                if (ok) b.tvInfo.text = "Terkoneksi ke server: $message"
                else b.tvInfo.text = "Disimpan lokal. $message"
            }
        } else if (Store.phone.isBlank()) {
            b.tvInfo.text = "Isi nomor HP Anda di Pengaturan agar bisa chat lewat server."
        }

        Nav.open(
            this,
            Intent(this, ConversationActivity::class.java)
                .putExtra(ConversationActivity.EXTRA_CONTACT_ID, contact.id)
        )
        finish()
    }

    override fun onBackPressed() {
        Nav.close(this)
    }

    private fun normalizePhone(p: String): String {
        if (p.isBlank()) return ""
        var s = p.replace(" ", "").replace("-", "")
        s = if (s.startsWith("+")) "+" + s.drop(1).filter { it.isDigit() }
        else s.filter { it.isDigit() }
        // 08xxx -> +628xxx (Indonesia)
        if (s.startsWith("0")) s = "+62" + s.drop(1)
        return s
    }
}
