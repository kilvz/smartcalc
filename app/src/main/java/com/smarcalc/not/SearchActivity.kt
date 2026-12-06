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
        b.rowCallLink.setOnClickListener {
            Toast.makeText(this, "Link panggilan segera hadir", Toast.LENGTH_SHORT).show()
        }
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
            holder.sub.text = c.phone.ifBlank { "Akun resmi" }
            holder.itemView.setOnClickListener { onClick(c) }
        }

        inner class VH(v: View) : RecyclerView.ViewHolder(v) {
            val avatar: TextView = v.findViewById(R.id.avatar)
            val name: TextView = v.findViewById(R.id.tvName)
            val sub: TextView = v.findViewById(R.id.tvSub)
        }
    }
}
