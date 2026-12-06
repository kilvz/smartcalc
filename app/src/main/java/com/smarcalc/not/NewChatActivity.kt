package com.smarcalc.not

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.smarcalc.not.data.Contact
import com.smarcalc.not.data.Store
import com.smarcalc.not.databinding.ActivityNewChatBinding
import com.smarcalc.not.net.ChatClient
import com.smarcalc.not.util.Nav

class NewChatActivity : BaseActivity() {

    private lateinit var b: ActivityNewChatBinding
    private lateinit var contactsAdapter: ContactListAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityNewChatBinding.inflate(layoutInflater)
        setContentView(b.root)
        Store.init(this)
        com.smarcalc.not.util.Ui.applyChat(this, b.root)

        b.btnBack.setOnClickListener { Nav.close(this) }
        b.btnAdd.setOnClickListener { add() }
        b.contactsRecycler.layoutManager = LinearLayoutManager(this)
        b.contactsRecycler.adapter = ContactListAdapter { c ->
            Nav.open(
                this,
                Intent(this, ConversationActivity::class.java)
                    .putExtra(ConversationActivity.EXTRA_CONTACT_ID, c.id)
            )
            finish()
        }.also { contactsAdapter = it }
        b.btnGroupRow.setOnClickListener { showCreateGroupDialog() }
        b.btnCommunityRow.setOnClickListener {
            Toast.makeText(this, "Komunitas segera hadir", Toast.LENGTH_SHORT).show()
        }
        b.btnNewContactRow.setOnClickListener {
            b.etPhone.requestFocus()
            try {
                val imm = getSystemService(INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
                imm.showSoftInput(b.etPhone, 0)
            } catch (_: Exception) {
            }
        }
        reloadContacts()
    }

    private var ownListener = false

    override fun onResume() {
        super.onResume()
        ChatClient.listener = ::onNewChatEvent
        ownListener = true
    }

    override fun onPause() {
        super.onPause()
        if (ownListener) {
            ChatClient.listener = null
            ownListener = false
        }
    }

    private fun onNewChatEvent(type: String, data: org.json.JSONObject) {
        if (type != "group-created") return
        val g = data.optJSONObject("group") ?: return
        val gid = g.optString("id")
        if (gid.isBlank()) return
        Store.addGroupContact(gid, g.optString("name").ifBlank { "Grup" })
        Store.renameContact(gid, g.optString("name"))
        val members = mutableListOf<String>()
        val arr = g.optJSONArray("members") ?: org.json.JSONArray()
        for (i in 0 until arr.length()) arr.optString(i).takeIf { it.isNotBlank() }?.let { members.add(it) }
        Store.setGroupMembers(gid, members)
        Store.setGroupCreator(gid, g.optString("creator"))
        Nav.open(
            this,
            Intent(this, ConversationActivity::class.java)
                .putExtra(ConversationActivity.EXTRA_CONTACT_ID, gid)
        )
        finish()
    }

    private fun showCreateGroupDialog() {
        if (!ChatClient.connected) {
            Toast.makeText(this, "Belum terhubung ke server chat", Toast.LENGTH_SHORT).show()
            return
        }
        val input = android.widget.EditText(this).apply {
            hint = "Nama grup"
            setSingleLine(true)
        }
        com.smarcalc.not.util.Dialogs.builder(this)
            .setTitle("Grup baru")
            .setMessage("Beri nama grup, lalu pilih anggotanya.")
            .setView(input)
            .setPositiveButton("Lanjut") { _, _ ->
                val name = input.text.toString().trim()
                if (name.isEmpty()) {
                    Toast.makeText(this, "Nama grup kosong", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                showGroupMemberPicker(name)
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun showGroupMemberPicker(groupName: String) {
        val members = Store.allContacts().filter {
            it.phone.isNotBlank() && !Store.isGroup(it.id) && it.phone != Store.phone
        }
        if (members.isEmpty()) {
            Toast.makeText(this, "Belum ada kontak untuk ditambahkan", Toast.LENGTH_SHORT).show()
            return
        }
        val chosen = mutableSetOf<String>()
        val names = members.map { it.name }.toTypedArray()
        val checked = BooleanArray(members.size)
        com.smarcalc.not.util.Dialogs.builder(this)
            .setTitle("Tambah anggota")
            .setMultiChoiceItems(names, checked) { _, which, isChecked ->
                if (isChecked) chosen.add(members[which].phone) else chosen.remove(members[which].phone)
            }
            .setPositiveButton("Buat grup") { _, _ ->
                if (chosen.isEmpty()) {
                    Toast.makeText(this, "Pilih minimal satu anggota", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                ChatClient.createGroup(groupName, chosen.toList())
                Toast.makeText(this, "Membuat grup…", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Batal", null)
            .show()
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

    private fun reloadContacts() {
        val list = Store.allContacts()
        b.tvCount.text = if (Store.resolvedLanguage() == "en") "${list.size} contacts" else "${list.size} kontak"
        contactsAdapter.submit(list)
    }

    private inner class ContactListAdapter(
        private val onClick: (Contact) -> Unit
    ) : RecyclerView.Adapter<ContactListAdapter.VH>() {

        private var items: List<Contact> = emptyList()

        fun submit(list: List<Contact>) {
            items = list
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: android.view.ViewGroup, viewType: Int): VH =
            VH(layoutInflater.inflate(R.layout.item_contact_row, parent, false))

        override fun getItemCount(): Int = items.size

        override fun onBindViewHolder(holder: VH, position: Int) {
            val c = items[position]
            holder.avatar.text = com.smarcalc.not.util.Fmt.initial(c.name)
            holder.name.text = c.name
            holder.sub.text = c.phone.ifBlank { if (Store.resolvedLanguage() == "en") "Official account" else "Akun resmi" }
            holder.itemView.setOnClickListener { onClick(c) }
        }

        inner class VH(v: android.view.View) : RecyclerView.ViewHolder(v) {
            val avatar: android.widget.TextView = v.findViewById(R.id.avatar)
            val name: android.widget.TextView = v.findViewById(R.id.tvName)
            val sub: android.widget.TextView = v.findViewById(R.id.tvSub)
        }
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
