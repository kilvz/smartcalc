package com.smarcalc.not

import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.smarcalc.not.data.Contact
import com.smarcalc.not.data.Store
import com.smarcalc.not.databinding.ActivitySearchBinding
import com.smarcalc.not.util.Fmt
import com.smarcalc.not.util.Nav
import com.smarcalc.not.util.Ui

class SearchActivity : BaseActivity() {

    private lateinit var b: ActivitySearchBinding
    private val freqAdapter = ContactAdapter { openChat(it) }
    private val allAdapter = ContactAdapter { openChat(it) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivitySearchBinding.inflate(layoutInflater)
        setContentView(b.root)
        Store.init(this)
        Ui.applyChat(this, b.root)

        b.freqRecycler.layoutManager = LinearLayoutManager(this)
        b.freqRecycler.adapter = freqAdapter
        b.allRecycler.layoutManager = LinearLayoutManager(this)
        b.allRecycler.adapter = allAdapter

        b.btnBack.setOnClickListener { Nav.close(this) }
        b.rowCallLink.setOnClickListener { showCallLinkDialog() }
        b.rowNewContact.setOnClickListener {
            Nav.open(this, Intent(this, NewChatActivity::class.java))
        }
        b.etQuery.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                refresh()
            }

            override fun afterTextChanged(s: Editable?) {}
        })
        b.etQuery.requestFocus()
        refresh()
    }

    private fun showCallLinkDialog() {
        if (Store.phone.isBlank()) {
            Toast.makeText(this, "Nomor Anda belum diatur", Toast.LENGTH_SHORT).show()
            return
        }
        com.smarcalc.not.util.Dialogs.builder(this)
            .setTitle("Buat link panggilan")
            .setSingleChoiceItems(arrayOf("Panggilan suara", "Panggilan video"), 1) { d, which ->
                d.dismiss()
                val video = which == 1
                val link = "smarcalc://call/start?phone=" +
                    java.net.URLEncoder.encode(Store.phone, "UTF-8") +
                    "&video=" + if (video) "1" else "0"
                com.smarcalc.not.util.Dialogs.builder(this)
                    .setTitle("Link panggilan")
                    .setMessage(link + "\n\nSiapa pun yang membuka link ini (setelah memasukkan PIN) akan langsung menelepon nomor Anda lewat SmartCalc.")
                    .setPositiveButton("Salin link") { _, _ ->
                        val cm = getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                        cm.setPrimaryClip(android.content.ClipData.newPlainText("link panggilan", link))
                        Toast.makeText(this, "Link disalin", Toast.LENGTH_SHORT).show()
                    }
                    .setNeutralButton("Bagikan") { _, _ ->
                        val send = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, link)
                        }
                        startActivity(Intent.createChooser(send, "Bagikan link panggilan"))
                    }
                    .setNegativeButton("Tutup", null)
                    .show()
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh() {
        val q = b.etQuery.text?.toString()?.trim()?.lowercase().orEmpty()
        val all = Store.allContacts()
        val filtered = if (q.isEmpty()) all else all.filter {
            it.name.lowercase().contains(q) || it.phone.contains(q)
        }
        val frequent = if (q.isEmpty()) {
            all.sortedByDescending { Store.lastMessage(it.id)?.ts ?: 0L }.take(5)
        } else {
            emptyList()
        }
        freqAdapter.submit(frequent)
        allAdapter.submit(filtered)
        b.tvFreqLabel.visibility = if (frequent.isEmpty()) View.GONE else View.VISIBLE
        b.freqRecycler.visibility = if (frequent.isEmpty()) View.GONE else View.VISIBLE
        b.tvAllLabel.visibility = if (filtered.isEmpty()) View.GONE else View.VISIBLE
        b.tvEmptySearch.visibility = if (filtered.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun openChat(c: Contact) {
        Nav.open(
            this,
            Intent(this, ConversationActivity::class.java)
                .putExtra(ConversationActivity.EXTRA_CONTACT_ID, c.id)
        )
        finish()
    }

    override fun onBackPressed() {
        Nav.close(this)
    }

    private inner class ContactAdapter(
        private val onClick: (Contact) -> Unit
    ) : RecyclerView.Adapter<ContactAdapter.VH>() {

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
            holder.avatar.text = Fmt.initial(c.name)
            holder.name.text = c.name
            holder.sub.text = c.phone.ifBlank { if (Store.resolvedLanguage() == "en") "Official account" else "Akun resmi" }
            holder.itemView.setOnClickListener { onClick(c) }
        }

        inner class VH(v: View) : RecyclerView.ViewHolder(v) {
            val avatar: TextView = v.findViewById(R.id.avatar)
            val name: TextView = v.findViewById(R.id.tvName)
            val sub: TextView = v.findViewById(R.id.tvSub)
        }
    }
}
