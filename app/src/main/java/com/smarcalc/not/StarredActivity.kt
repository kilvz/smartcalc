package com.smarcalc.not

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Toast
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.smarcalc.not.data.Message
import com.smarcalc.not.data.Store
import com.smarcalc.not.databinding.ActivityStarredBinding
import com.smarcalc.not.util.Dialogs
import com.smarcalc.not.util.Fmt
import com.smarcalc.not.util.MessageCodec
import com.smarcalc.not.util.Nav
import com.smarcalc.not.util.Ui

class StarredActivity : BaseActivity() {

    private lateinit var b: ActivityStarredBinding
    private val adapter = StarredAdapter { m -> openChat(m) }
    private var items: List<Message> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityStarredBinding.inflate(layoutInflater)
        setContentView(b.root)
        Store.init(this)
        Ui.applyChat(this, b.root)
        b.btnBack.setOnClickListener { Nav.close(this) }
        b.recycler.layoutManager = LinearLayoutManager(this)
        b.recycler.adapter = adapter
    }

    override fun onResume() {
        super.onResume()
        items = Store.starredMessages()
        adapter.submit(items)
        b.tvEmpty.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
        b.recycler.visibility = if (items.isEmpty()) View.GONE else View.VISIBLE
    }

    private fun openChat(m: Message) {
        Nav.open(
            this,
            Intent(this, ConversationActivity::class.java)
                .putExtra(ConversationActivity.EXTRA_CONTACT_ID, m.contactId)
        )
    }

    private inner class StarredAdapter(private val onClick: (Message) -> Unit) :
        RecyclerView.Adapter<StarredAdapter.VH>() {

        private var data: List<Message> = emptyList()

        fun submit(list: List<Message>) {
            data = list
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
            VH(layoutInflater.inflate(R.layout.item_starred, parent, false))

        override fun getItemCount(): Int = data.size

        override fun onBindViewHolder(holder: VH, position: Int) {
            val m = data[position]
            val contact = Store.contactById(m.contactId)
            val name = when {
                Store.isGroup(m.contactId) -> contact?.name ?: "Grup"
                m.fromMe -> "Anda"
                else -> contact?.name ?: m.contactId
            }
            holder.avatar.text = Fmt.initial(contact?.name ?: name)
            if (!Store.isGroup(m.contactId)) {
                val photo = contact?.phone?.let { Store.profileFor(it).photo } ?: ""
                val drawable = Ui.avatarDrawable(this@StarredActivity, photo)
                if (drawable != null) {
                    holder.avatar.background = drawable
                    holder.avatar.text = ""
                }
            }
            holder.name.text = name
            holder.text.text = MessageCodec.previewLabel(m.type, m.text)
            holder.meta.text = Fmt.dayLabel(m.ts) + " • " + Fmt.chatTime(m.ts)
            holder.itemView.setOnClickListener { onClick(m) }
            holder.itemView.setOnLongClickListener {
                Dialogs.builder(this@StarredActivity)
                    .setTitle("Lepaskan bintang")
                    .setMessage("Hapus pesan ini dari daftar berbintang?")
                    .setPositiveButton("Hapus") { _, _ ->
                        Store.toggleStar(m.id)
                        items = Store.starredMessages()
                        submit(items)
                        b.tvEmpty.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
                        b.recycler.visibility = if (items.isEmpty()) View.GONE else View.VISIBLE
                        Toast.makeText(this@StarredActivity, "Bintang dilepas", Toast.LENGTH_SHORT).show()
                    }
                    .setNegativeButton("Batal", null)
                    .show()
                true
            }
        }

        inner class VH(v: View) : RecyclerView.ViewHolder(v) {
            val avatar: TextView = v.findViewById(R.id.avatar)
            val name: TextView = v.findViewById(R.id.tvName)
            val text: TextView = v.findViewById(R.id.tvText)
            val meta: TextView = v.findViewById(R.id.tvMeta)
        }
    }
}
