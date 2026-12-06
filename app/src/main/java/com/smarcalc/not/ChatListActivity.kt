package com.smarcalc.not

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.EditText
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.smarcalc.not.data.Contact
import com.smarcalc.not.data.CallLog
import com.smarcalc.not.data.Store
import com.smarcalc.not.databinding.ActivityChatListBinding
import com.smarcalc.not.net.ChatClient
import com.smarcalc.not.net.UpdateManager
import com.smarcalc.not.util.Dialogs
import com.smarcalc.not.util.Fmt
import com.smarcalc.not.util.MessageCodec
import com.smarcalc.not.util.Notifier
import com.smarcalc.not.util.Nav
import com.smarcalc.not.util.Ui
import org.json.JSONArray
import org.json.JSONObject

class ChatListActivity : BaseActivity() {

    private lateinit var b: ActivityChatListBinding
    private val adapter = ConversationAdapter { openChat(it) }
    private val statusCardAdapter = StatusCardAdapter()
    private val channelAdapter = ChannelAdapter()
    private val favCallAdapter = FavCallAdapter()
    private val callAdapter = CallAdapter { pair ->
        val log = pair.first
        Nav.open(
            this,
            Intent(this, CallActivity::class.java)
                .putExtra(CallActivity.EXTRA_MODE, "outgoing")
                .putExtra(CallActivity.EXTRA_PHONE, log.phone)
                .putExtra(CallActivity.EXTRA_NAME, log.name.ifBlank { log.phone })
                .putExtra(CallActivity.EXTRA_AUDIO_ONLY, !log.video)
        )
    }
    private var tab = 0
    private var chipMode = 0
    private var archivedOnly = false
    private var query = ""
    private val selectedIds = mutableSetOf<String>()
    private var customChipListId: String? = null
    private var selectionMode = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityChatListBinding.inflate(layoutInflater)
        setContentView(b.root)
        Store.init(this)
        Ui.applyChat(this, b.root)

        b.recycler.layoutManager = LinearLayoutManager(this)
        b.recycler.adapter = adapter
        b.recycler.addItemDecoration(SimpleDivider(this))
        b.updatesRecycler.layoutManager = LinearLayoutManager(this)
        b.updatesRecycler.adapter = channelAdapter
        b.statusRecycler.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        b.statusRecycler.adapter = statusCardAdapter
        b.favCallRecycler.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        b.favCallRecycler.adapter = favCallAdapter
        b.callsRecycler.layoutManager = LinearLayoutManager(this)
        b.callsRecycler.adapter = callAdapter
        b.avatarYou.text = Fmt.initial(Store.userName.ifBlank { Store.phone.ifBlank { "S" } })

        b.fab.setOnClickListener { Nav.open(this, Intent(this, NewChatActivity::class.java)) }
        b.searchBar.setOnClickListener { Nav.open(this, Intent(this, SearchActivity::class.java)) }
        b.btnMoreMenu.setOnClickListener { v -> showTabMenu(v) }
        b.btnSelBack.setOnClickListener { exitSelection() }
        b.btnSelPin.setOnClickListener { selectionPin() }
        b.btnSelDelete.setOnClickListener { selectionDelete() }
        b.btnSelMute.setOnClickListener { selectionMute() }
        b.btnSelArchive.setOnClickListener { selectionArchive() }
        b.btnSelMore.setOnClickListener { v -> selectionMore(v) }
        b.chipAll.setOnClickListener { selectChip(0) }
        b.chipUnread.setOnClickListener { selectChip(1) }
        b.chipFav.setOnClickListener { selectChip(2) }
        b.chipGroups.setOnClickListener { selectChip(3) }
        b.chipComm.setOnClickListener { selectTab(2) }
        b.rowArchived.setOnClickListener {
            archivedOnly = !archivedOnly
            refresh()
        }
        b.fabStatusCam.setOnClickListener {
            Nav.open(this, Intent(this, StatusComposerActivity::class.java).putExtra(StatusComposerActivity.EXTRA_MODE, "camera"))
        }
        b.fabStatusEdit.setOnClickListener {
            Nav.open(this, Intent(this, StatusComposerActivity::class.java).putExtra(StatusComposerActivity.EXTRA_MODE, "text"))
        }
        b.fabCall.setOnClickListener { Nav.open(this, Intent(this, NewChatActivity::class.java)) }
        b.actionCall.setOnClickListener { Nav.open(this, Intent(this, NewChatActivity::class.java)) }
        b.actionSchedule.setOnClickListener {
            Nav.open(this, Intent(this, EventComposerActivity::class.java))
        }
        b.actionKeypad.setOnClickListener { showKeypadDialog() }

        b.navChats.setOnClickListener { selectTab(0) }
        b.navUpdates.setOnClickListener { selectTab(1) }
        b.navCommunities.setOnClickListener { selectTab(2) }
        b.navCalls.setOnClickListener { selectTab(3) }
        b.navYou.setOnClickListener { Nav.open(this, Intent(this, SettingsActivity::class.java)) }
        selectTab(0)
    }

    override fun onResume() {
        super.onResume()
        Store.purgeExpired()
        Ui.applyChat(this, b.root)
        b.avatarYou.text = Fmt.initial(Store.userName.ifBlank { Store.phone.ifBlank { "S" } })
        refresh()
        ChatClient.listener = ::onEvent
        ChatClient.connect(Store.serverUrl, Store.phone, Store.userName)
        ChatClient.fetchStatuses()
        ChatClient.fetchProfiles()
        ChatClient.fetchPresence()
        ChatClient.fetchGroups()
        syncAccount()
        UpdateManager.autoCheck(this)
    }

    override fun onPause() {
        super.onPause()
        ChatClient.listener = null
    }

    override fun onBackPressed() {
        if (selectionMode) {
            exitSelection()
            return
        }
        super.onBackPressed()
    }

    // ---------- Menu ⋮ per tab ----------

    private fun showTabMenu(anchor: View) {
        val popup = android.widget.PopupMenu(androidx.appcompat.view.ContextThemeWrapper(this, R.style.Theme_SmartCalc_PopupDark), anchor)
        when (tab) {
            1 -> {
                popup.menu.add(0, 11, 0, "Privasi status")
                popup.menu.add(0, 12, 1, "Pengaturan")
                popup.menu.add(0, 13, 2, "Periksa update")
                popup.menu.add(0, 14, 3, "Kunci sekarang")
            }
            3 -> {
                popup.menu.add(0, 25, 0, "Buat link panggilan")
                popup.menu.add(0, 21, 1, "Hapus log panggilan")
                popup.menu.add(0, 22, 1, "Pengaturan")
                popup.menu.add(0, 23, 2, "Periksa update")
                popup.menu.add(0, 24, 3, "Kunci sekarang")
            }
            2 -> {
                popup.menu.add(0, 31, 0, "Pengaturan")
                popup.menu.add(0, 32, 1, "Periksa update")
                popup.menu.add(0, 33, 2, "Kunci sekarang")
            }
            else -> {
                popup.menu.add(0, 41, 0, "Grup baru")
                popup.menu.add(0, 45, 1, "Pesan berbintang")
                popup.menu.add(0, 46, 2, "Tandai semua dibaca")
                popup.menu.add(0, 42, 3, "Pengaturan")
                popup.menu.add(0, 43, 4, "Periksa update")
                popup.menu.add(0, 44, 5, "Kunci sekarang")
            }
        }
        popup.setOnMenuItemClickListener {
            when (it.itemId) {
                11 -> Nav.open(this, SubSettingsActivity.intent(this, "privasi"))
                12, 22, 31, 42 -> Nav.open(this, Intent(this, SettingsActivity::class.java))
                13, 23, 32, 43 -> UpdateManager.check(this, manual = true)
                14, 24, 33, 44 -> finish()
                25 -> showCallLinkDialog()
                21 -> confirmClearCallLogs()
                41 -> Nav.open(this, Intent(this, NewChatActivity::class.java))
                45 -> Nav.open(this, Intent(this, StarredActivity::class.java))
                46 -> {
                    for (c in Store.allContacts()) Store.setUnread(c.id, 0)
                    refresh()
                    Toast.makeText(this, "Semua chat ditandai dibaca", Toast.LENGTH_SHORT).show()
                }
            }
            true
        }
        popup.show()
    }

    private fun showCallLinkDialog() {
        if (Store.phone.isBlank()) {
            Toast.makeText(this, "Nomor Anda belum diatur", Toast.LENGTH_SHORT).show()
            return
        }
        Dialogs.builder(this)
            .setTitle("Buat link panggilan")
            .setSingleChoiceItems(arrayOf("Panggilan suara", "Panggilan video"), 1) { d, which ->
                d.dismiss()
                val video = which == 1
                val link = "smarcalc://call/start?phone=" +
                    java.net.URLEncoder.encode(Store.phone, "UTF-8") +
                    "&video=" + if (video) "1" else "0"
                Dialogs.builder(this)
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

    private fun confirmClearCallLogs() {
        Dialogs.builder(this)
            .setTitle("Hapus log panggilan")
            .setMessage("Semua riwayat panggilan dihapus dari perangkat ini.")
            .setPositiveButton("Hapus") { _, _ ->
                Store.clearCallLogs()
                refresh()
                Toast.makeText(this, "Log panggilan dihapus", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun showKeypadDialog() {
        val input = android.widget.EditText(this).apply {
            hint = "Nomor HP (mis. 628123…)"
            inputType = android.text.InputType.TYPE_CLASS_PHONE
            setSingleLine(true)
        }
        Dialogs.builder(this)
            .setTitle("Keypad panggilan")
            .setView(input)
            .setPositiveButton("Panggilan suara") { _, _ ->
                dial(input.text.toString(), audioOnly = true)
            }
            .setNeutralButton("Panggilan video") { _, _ ->
                dial(input.text.toString(), audioOnly = false)
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun dial(raw: String, audioOnly: Boolean) {
        var p = raw.filter { it.isDigit() || it == '+' }
        if (p.startsWith("+")) p = p.substring(1)
        if (p.startsWith("0")) p = "62" + p.substring(1)
        if (p.isBlank()) {
            Toast.makeText(this, "Isi nomor dulu", Toast.LENGTH_SHORT).show()
            return
        }
        val contact = Store.contactByPhone(p)
        Nav.open(
            this,
            Intent(this, CallActivity::class.java)
                .putExtra(CallActivity.EXTRA_MODE, "outgoing")
                .putExtra(CallActivity.EXTRA_PHONE, p)
                .putExtra(CallActivity.EXTRA_NAME, contact?.name?.ifBlank { p } ?: p)
                .putExtra(CallActivity.EXTRA_AUDIO_ONLY, audioOnly)
        )
    }

    // ---------- Mode seleksi chat ----------

    private fun enterSelection(c: Contact) {
        selectionMode = true
        selectedIds.clear()
        selectedIds.add(c.id)
        updateSelectionHeader()
        adapter.notifyDataSetChanged()
    }

    private fun toggleSelection(c: Contact) {
        if (!selectedIds.add(c.id)) selectedIds.remove(c.id)
        if (selectedIds.isEmpty()) {
            exitSelection()
            return
        }
        updateSelectionHeader()
        adapter.notifyDataSetChanged()
    }

    private fun exitSelection() {
        selectionMode = false
        selectedIds.clear()
        updateSelectionHeader()
        adapter.notifyDataSetChanged()
    }

    private fun updateSelectionHeader() {
        b.rowNormal.visibility = if (selectionMode) View.GONE else View.VISIBLE
        b.rowSelection.visibility = if (selectionMode) View.VISIBLE else View.GONE
        b.tvSelCount.text = selectedIds.size.toString()
        val sel = selectedIds.toList()
        val allPinned = sel.isNotEmpty() && sel.all { Store.isPinned(it) }
        b.btnSelPin.setImageResource(if (allPinned) R.drawable.ic_pin_off else R.drawable.ic_pin)
        val allMuted = sel.isNotEmpty() && sel.all { Store.isMuted(it) }
        b.btnSelMute.setImageResource(if (allMuted) R.drawable.ic_bell else R.drawable.ic_bell_off)
        val allArchived = sel.isNotEmpty() && sel.all { Store.isArchived(it) }
        b.btnSelArchive.setImageResource(if (allArchived) R.drawable.ic_archive else R.drawable.ic_archive)
        b.btnSelArchive.alpha = if (allArchived) 0.5f else 1f
    }

    private fun selectionPin() {
        if (selectedIds.isEmpty()) return
        val target = !selectedIds.all { Store.isPinned(it) }
        for (id in selectedIds) Store.setPinned(id, target)
        Toast.makeText(this, if (target) "Chat disematkan" else "Sematan dilepas", Toast.LENGTH_SHORT).show()
        updateSelectionHeader()
        refresh()
    }

    private fun selectionMute() {
        if (selectedIds.isEmpty()) return
        val target = !selectedIds.all { Store.isMuted(it) }
        for (id in selectedIds) Store.setMuted(id, target)
        Toast.makeText(this, if (target) "Notifikasi dibisukan" else "Notifikasi dinyalakan", Toast.LENGTH_SHORT).show()
        updateSelectionHeader()
    }

    private fun selectionArchive() {
        if (selectedIds.isEmpty()) return
        val target = !selectedIds.all { Store.isArchived(it) }
        for (id in selectedIds) Store.setArchived(id, target)
        Toast.makeText(this, if (target) "Chat diarsipkan" else "Chat dikeluarkan dari arsip", Toast.LENGTH_SHORT).show()
        exitSelection()
        refresh()
    }

    private fun selectionDelete() {
        if (selectedIds.isEmpty()) return
        val n = selectedIds.size
        Dialogs.builder(this)
            .setTitle("Hapus chat")
            .setMessage("$n chat dan pesannya dihapus dari perangkat ini.")
            .setPositiveButton("Hapus") { _, _ ->
                for (id in selectedIds.toList()) Store.deleteConversation(id)
                exitSelection()
                refresh()
                Toast.makeText(this, "Chat dihapus", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun selectionMore(anchor: View) {
        if (selectedIds.isEmpty()) return
        val popup = android.widget.PopupMenu(androidx.appcompat.view.ContextThemeWrapper(this, R.style.Theme_SmartCalc_PopupDark), anchor)
        popup.menu.add(0, 51, 0, "Tambahkan ke favorit")
        popup.menu.add(0, 52, 1, "Tandai belum dibaca")
        popup.menu.add(0, 53, 2, "Tambahkan ke Daftar khusus")
        popup.menu.add(0, 54, 3, if (selectedIds.any { Store.isBlocked(it) }) "Buka blokir" else "Blokir kontak")
        popup.setOnMenuItemClickListener {
            when (it.itemId) {
                51 -> {
                    for (id in selectedIds) Store.setFavorite(id, true)
                    Toast.makeText(this, "Ditambahkan ke favorit", Toast.LENGTH_SHORT).show()
                    exitSelection(); refresh()
                }
                52 -> {
                    for (id in selectedIds) Store.setUnread(id, 1)
                    Toast.makeText(this, "Ditandai belum dibaca", Toast.LENGTH_SHORT).show()
                    exitSelection(); refresh()
                }
                53 -> askListForSelection()
                54 -> {
                    val target = !selectedIds.any { Store.isBlocked(it) }
                    for (id in selectedIds) Store.setBlocked(id, target)
                    Toast.makeText(this, if (target) "Kontak diblokir" else "Blokir dibuka", Toast.LENGTH_SHORT).show()
                    exitSelection(); refresh()
                }
            }
            true
        }
        popup.show()
    }

    private fun askListForSelection() {
        val lists = Store.customLists()
        val items = mutableListOf<String>()
        items.addAll(lists.map { it.name })
        items.add("Daftar baru…")
        Dialogs.builder(this)
            .setTitle("Tambahkan ke Daftar")
            .setItems(items.toTypedArray()) { _, which ->
                if (which < lists.size) {
                    var added = 0
                    for (id in selectedIds) if (Store.addToCustomList(lists[which].id, id)) added++
                    Toast.makeText(this, "$added chat ditambahkan ke ${lists[which].name}", Toast.LENGTH_SHORT).show()
                } else {
                    val input = android.widget.EditText(this).apply { hint = "Nama daftar (mis. Keluarga)" }
                    Dialogs.builder(this)
                        .setTitle("Daftar baru")
                        .setView(input)
                        .setPositiveButton("Buat") { _, _ ->
                            val name = input.text.toString().trim()
                            if (name.isEmpty()) {
                                Toast.makeText(this, "Nama daftar kosong", Toast.LENGTH_SHORT).show()
                                return@setPositiveButton
                            }
                            Store.addCustomList(name, selectedIds.toList())
                            Toast.makeText(this, "Daftar $name dibuat", Toast.LENGTH_SHORT).show()
                        }
                        .setNegativeButton("Batal", null)
                        .show()
                }
                exitSelection(); refresh()
            }
            .show()
    }

    private fun selectTab(index: Int) {
        tab = index
        b.tvTitle.text = when (index) {
            1 -> getString(R.string.nav_updates)
            2 -> getString(R.string.chip_communities)
            3 -> getString(R.string.calls_title)
            else -> getString(R.string.chat_title)
        }
        b.chatsPage.visibility = if (index == 0) View.VISIBLE else View.GONE
        b.updatesPage.visibility = if (index == 1) View.VISIBLE else View.GONE
        b.callsPage.visibility = if (index == 3) View.VISIBLE else View.GONE
        b.placeholderBox.visibility = if (index == 2) View.VISIBLE else View.GONE
        b.fab.visibility = if (index == 0) View.VISIBLE else View.GONE
        b.fabStatusCam.visibility = if (index == 1) View.VISIBLE else View.GONE
        b.fabStatusEdit.visibility = if (index == 1) View.VISIBLE else View.GONE
        b.fabCall.visibility = if (index == 3) View.VISIBLE else View.GONE
        b.tvPlaceholder.text = getString(R.string.no_communities)
        val showSearchChrome = index == 0
        b.searchBar.visibility = if (showSearchChrome) View.VISIBLE else View.GONE
        b.chipsRow.visibility = if (showSearchChrome) View.VISIBLE else View.GONE
        b.rowArchived.visibility = if (showSearchChrome) View.VISIBLE else View.GONE
        if (index == 3) Store.markCallsSeen()
        val containers = listOf(b.navChats, b.navUpdates, b.navCommunities, b.navCalls)
        val icons = listOf(b.navChatsIcon, b.navUpdatesIcon, b.navCommunitiesIcon, b.navCallsIcon)
        val labels = listOf(b.navChatsLabel, b.navUpdatesLabel, b.navCommunitiesLabel, b.navCallsLabel)
        icons.forEachIndexed { i, icon ->
            val active = i == index
            containers[i].background = if (active) {
                android.graphics.drawable.GradientDrawable().apply {
                    shape = android.graphics.drawable.GradientDrawable.RECTANGLE
                    cornerRadius = 20f * resources.displayMetrics.density
                    setColor(0xFF0E3B2E.toInt())
                }
            } else null
            val c = if (active) 0xFFFFFFFF.toInt() else 0xFF8696A0.toInt()
            icon.setColorFilter(c)
            labels[i].setTextColor(c)
        }
        refresh()
    }

    private fun rebuildCustomChips() {
        val inner = b.chipsRow.getChildAt(0) as? android.widget.LinearLayout ?: return
        while (inner.childCount > 5) inner.removeViewAt(inner.childCount - 1)
        val dp = resources.displayMetrics.density
        for (list in Store.customLists()) {
            val selected = chipMode == 4 && customChipListId == list.id
            val chip = TextView(this).apply {
                text = list.name
                textSize = 13f
                setPadding((16 * dp).toInt(), (8 * dp).toInt(), (16 * dp).toInt(), (8 * dp).toInt())
                background = resources.getDrawable(
                    if (selected) R.drawable.bg_chip_selected else R.drawable.bg_chip, theme
                )
                setTextColor(if (selected) 0xFF07221A.toInt() else 0xFFCFCFCF.toInt())
                if (selected) setTypeface(typeface, android.graphics.Typeface.BOLD)
                layoutParams = android.widget.LinearLayout.LayoutParams(
                    android.widget.LinearLayout.LayoutParams.WRAP_CONTENT,
                    android.widget.LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = (8 * dp).toInt() }
                setOnClickListener {
                    customChipListId = list.id
                    chipMode = 4
                    archivedOnly = false
                    refresh()
                }
            }
            inner.addView(chip)
        }
    }

    private fun selectChip(whichMode: Int) {
        if (whichMode < 4) customChipListId = null
        chipMode = whichMode
        archivedOnly = false
        val chips = listOf(b.chipAll, b.chipUnread, b.chipFav, b.chipGroups, b.chipComm)
        chips.forEachIndexed { i, chip ->
            val selected = whichMode < 4 && i == whichMode
            chip.setBackgroundResource(if (selected) R.drawable.bg_chip_selected else R.drawable.bg_chip)
            chip.setTextColor(if (selected) 0xFF07221A.toInt() else 0xFFCFCFCF.toInt())
        }
        refresh()
    }

    private fun refresh() {
        val all = Store.sortedContacts()
        val unreadTotal = all.filter { !Store.isArchived(it.id) }.sumOf { Store.unreadCount(it.id) }
        if (unreadTotal > 0) {
            b.navBadge.visibility = View.VISIBLE
            b.navBadge.text = if (unreadTotal > 9) "9+" else unreadTotal.toString()
        } else {
            b.navBadge.visibility = View.GONE
        }
        b.chipUnread.text = if (unreadTotal > 0) getString(R.string.chip_unread) + " •$unreadTotal" else getString(R.string.chip_unread)
        rebuildCustomChips()
        val archived = Store.allContacts().filter { Store.isArchived(it.id) }
        b.tvArchivedCount.text = archived.size.toString()
        b.rowArchived.visibility = if (tab == 0) View.VISIBLE else View.GONE

        val base = if (archivedOnly) archived else all.filter { !Store.isArchived(it.id) }
        val items = when {
            archivedOnly -> base
            chipMode == 1 -> base.filter { Store.unreadCount(it.id) > 0 }
            chipMode == 2 -> base.filter { Store.isFavorite(it.id) }
            chipMode == 3 -> emptyList()
            chipMode == 4 -> {
                val ids = Store.customLists().firstOrNull { it.id == customChipListId }?.ids ?: emptyList()
                base.filter { it.id in ids }
            }
            else -> base
        }
        adapter.submit(items)
        b.tvEmpty.visibility = if (items.isEmpty() && tab == 0) View.VISIBLE else View.GONE
        b.tvEmpty.text = when {
            archivedOnly -> "Tidak ada chat diarsipkan"
            chipMode == 1 -> "Tidak ada pesan belum dibaca"
            chipMode == 2 -> "Belum ada favorit. Tekan lama chat untuk memfavoritkan."
            chipMode == 3 -> "Belum ada grup"
            chipMode == 4 -> "Tidak ada chat di daftar ini"
            else -> getString(R.string.empty_chats)
        }

        statusCardAdapter.submit(all.filter { Store.statusesFor(it.phone).isNotEmpty() })
        channelAdapter.submit(all)

        val grouped = mutableListOf<Pair<CallLog, Int>>()
        for (log in Store.callLogs()) {
            val last = grouped.lastOrNull()
            if (last != null && last.first.phone == log.phone &&
                last.first.direction == log.direction && last.first.video == log.video
            ) {
                grouped[grouped.size - 1] = last.first to (last.second + 1)
            } else {
                grouped.add(log to 1)
            }
        }
        callAdapter.submit(grouped)
        b.tvNoCalls.visibility = if (grouped.isEmpty()) View.VISIBLE else View.GONE

        val favPhones = LinkedHashSet<String>()
        for (log in Store.callLogs()) favPhones.add(log.phone)
        val favItems = mutableListOf<Contact>()
        for (p in favPhones) {
            Store.contactByPhone(p)?.let { favItems.add(it) }
            if (favItems.size >= 4) break
        }
        if (favItems.isEmpty()) {
            favItems.addAll(all.take(3))
        }
        favCallAdapter.submit(favItems.distinctBy { it.id }.take(4))
    }

    private fun showRowMenu(c: Contact) {
        val items = arrayOf(
            if (Store.isPinned(c.id)) "Lepaskan sematan" else "Sematkan",
            if (Store.isFavorite(c.id)) "Hapus dari favorit" else "Tambahkan ke favorit",
            if (Store.isArchived(c.id)) "Keluarkan dari arsip" else "Arsipkan"
        )
        Dialogs.builder(this)
            .setItems(items) { _, which ->
                when (which) {
                    0 -> Store.togglePin(c.id)
                    1 -> Store.toggleFavorite(c.id)
                    else -> Store.toggleArchive(c.id)
                }
                refresh()
            }
            .show()
    }

    private fun openChat(c: Contact) {
        if (Store.isLocked(c.id) && !Store.unlockedSession.contains(c.id)) {
            val input = android.widget.EditText(this).apply {
                hint = "PIN Anda"
                inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
                setSingleLine(true)
            }
            Dialogs.builder(this)
                .setTitle("Chat terkunci")
                .setMessage("Masukkan PIN untuk membuka chat ${c.name}.")
                .setView(input)
                .setPositiveButton("Buka") { _, _ ->
                    val pin = input.text.toString().trim()
                    if (com.smarcalc.not.util.Crypto.pinHash(Store.phone, pin) == Store.pinHash) {
                        Store.unlockedSession.add(c.id)
                        openChatInternal(c)
                    } else {
                        Toast.makeText(this, "PIN salah", Toast.LENGTH_SHORT).show()
                    }
                }
                .setNegativeButton("Batal", null)
                .show()
            return
        }
        openChatInternal(c)
    }

    private fun openChatInternal(c: Contact) {
        Store.markRead(c.id)
        Nav.open(
            this,
            Intent(this, ConversationActivity::class.java)
                .putExtra(ConversationActivity.EXTRA_CONTACT_ID, c.id)
        )
    }

    /** Setelah login ulang / instal ulang: ambil daftar teman & pesan dari server. */
    private fun syncAccount() {
        if (!Store.pendingSync || Store.phone.isBlank()) return
        Store.pendingSync = false
        Store.save()
        ChatClient.fetchFriends(Store.phone) { friends ->
            for (f in friends) {
                val phone = f.optString("phone")
                if (phone.isNotBlank()) Store.addContact(f.optString("name", phone), phone)
            }
            runOnUiThread { refresh() }
            for (f in friends) {
                val phone = f.optString("phone")
                if (phone.isBlank()) continue
                ChatClient.fetchMessages(Store.phone, phone) { arr ->
                    val contact = Store.contactByPhone(phone) ?: return@fetchMessages
                    for (i in 0 until arr.length()) {
                        val m = arr.optJSONObject(i) ?: continue
                        val id = m.optString("id")
                        if (id.isBlank() || Store.messageExists(id)) continue
                        val fromMe = m.optString("from") == Store.phone
                        val type = m.optString("type", "text")
                        val path = MessageCodec.decodeIncoming(this, type, m.optString("data"))
                        if ((type == "sticker" || type == "image" || type == "doc" || type == "audio") && path.isBlank()) continue
                        if (m.has("reactions")) {
                            val robj = m.optJSONObject("reactions") ?: JSONObject()
                            val rmap = mutableMapOf<String, String>()
                            val rks = robj.keys()
                            while (rks.hasNext()) { val rph = rks.next(); rmap[rph] = robj.optString(rph) }
                            Store.replaceReactions(id, rmap)
                        }
                        Store.addMessage(
                            contact.id,
                            if (type == "sticker") "" else m.optString("text"),
                            fromMe,
                            m.optLong("ts", System.currentTimeMillis()),
                            markUnread = false,
                            status = m.optString("status", "sent"),
                            type = type,
                            mediaPath = path,
                            ttlMs = m.optLong("ttl"),
                            viewLimit = m.optInt("viewLimit"),
                            id = id,
                            edited = m.optBoolean("edited"),
                            editedAt = m.optLong("editedAt"),
                            replyId = m.optString("replyId"),
                            replyFrom = m.optString("replyFrom"),
                            replyText = m.optString("replyText"),
                            replyType = m.optString("replyType", "text"),
                            deliveredAt = m.optLong("deliveredAt", 0L),
                            readAt = m.optLong("readAt", 0L),
                            senderPhone = m.optString("from")
                        )
                    }
                    runOnUiThread { refresh() }
                }
            }
        }
    }

    private fun onEvent(type: String, data: JSONObject) {
        when (type) {
            "message" -> {
                val m = data.optJSONObject("message") ?: return
                val from = m.optString("from")
                val sid = m.optString("id")
                val clientId = m.optString("clientId")
                if (from == Store.phone) {
                    if (clientId.isNotEmpty() && sid.isNotEmpty()) {
                        Store.applyServerId(clientId, sid)
                        refresh()
                    }
                    return
                }
                if (from.isBlank()) return
                val contact = if (m.optString("to").startsWith("g_")) {
                    Store.contactById(m.optString("to"))
                        ?: Store.addGroupContact(m.optString("to"), "Grup")
                } else {
                    Store.contactByPhone(from) ?: Store.addContact(from, from)
                }
                val mtype = m.optString("type", "text")
                val path = MessageCodec.decodeIncoming(this, mtype, m.optString("data"))
                if ((mtype == "sticker" || mtype == "image" || mtype == "doc" || mtype == "audio") && path.isBlank()) return
                val blocked = Store.isBlockedFor(contact.id)
                if (sid.isNotBlank() && m.has("reactions")) {
                    val robj4 = m.optJSONObject("reactions") ?: JSONObject()
                    val rmap4 = mutableMapOf<String, String>()
                    val rks4 = robj4.keys()
                    while (rks4.hasNext()) { val rph4 = rks4.next(); rmap4[rph4] = robj4.optString(rph4) }
                    Store.replaceReactions(sid, rmap4)
                }
                Store.addMessage(
                    contact.id,
                    if (mtype == "sticker") "" else m.optString("text"),
                    fromMe = false,
                    ts = m.optLong("ts", System.currentTimeMillis()),
                    markUnread = !blocked,
                    type = mtype,
                    mediaPath = path,
                    ttlMs = m.optLong("ttl"),
                    viewLimit = m.optInt("viewLimit"),
                    id = sid,
                    edited = m.optBoolean("edited"),
                    editedAt = m.optLong("editedAt"),
                    replyId = m.optString("replyId"),
                    replyFrom = m.optString("replyFrom"),
                    replyText = m.optString("replyText"),
                    replyType = m.optString("replyType", "text"),
                    senderPhone = from
                )
                if (path.isNotBlank() && mtype in setOf("image", "doc", "audio") && Store.isMediaVisOn(contact.id)) {
                    val pth2 = path
                    Thread { MessageCodec.saveToPublicGallery(this, java.io.File(pth2), mtype) }.start()
                }
                if (sid.isNotBlank()) ChatClient.sendDelivered(sid)
                if (!blocked) {
                    Notifier.postCoded(
                        this,
                        "P. ${Fmt.initialsOf(contact.name)} = ${Store.unreadCount(contact.id)}",
                        contact.id
                    )
                }
                refresh()
            }
            "connect" -> ChatClient.fetchStatuses()
            "poll-updated" -> {
                Store.updateMessageData(data.optString("id"), data.optString("data"))
            }
            "status-updated" -> handleStatusUpdated(data)
            "status-list" -> handleStatusList(data)
            "status-deleted" -> {
                val from = data.optString("from")
                if (from.isNotBlank()) {
                    Store.removeOtherStatus(from, data.optString("id"))
                    refresh()
                }
            }
            "message-reacted" -> {
                val rid = data.optString("id")
                val robj = data.optJSONObject("reactions") ?: JSONObject()
                val rmap = mutableMapOf<String, String>()
                val rks = robj.keys()
                while (rks.hasNext()) { val rph = rks.next(); rmap[rph] = robj.optString(rph) }
                Store.replaceReactions(rid, rmap)
            }
            "message-delivered" -> {
                Store.applyMessageStatus(data.optString("id"), "delivered", data.optLong("ts", System.currentTimeMillis()))
            }
            "message-read" -> {
                val rid2 = data.optString("id")
                Store.applyMessageStatus(rid2, "read", data.optLong("ts", System.currentTimeMillis()))
                Store.messageById(rid2)?.let { mid ->
                    if (mid.contactId == Store.contactByPhone(data.optString("from"))?.id) refresh()
                }
            }
            "online" -> {
                val oph = data.optString("phone")
                if (oph.isNotBlank()) {
                    val on = data.optBoolean("online", false)
                    Store.setOnline(oph, on)
                    if (!on) Store.setLastSeen(oph, data.optLong("lastSeen", System.currentTimeMillis()))
                }
            }
            "profile-updated" -> {
                val pph = data.optString("phone")
                if (pph.isNotBlank()) {
                    val photoPath = decodeProfilePhoto(pph, data.optString("photo"))
                    val cur = Store.profileFor(pph)
                    Store.setProfile(pph, photoPath.ifBlank { cur.photo }, data.optString("about"))
                    refresh()
                }
            }
            "profile-list" -> {
                val profs = data.optJSONObject("profiles") ?: JSONObject()
                val pks = profs.keys()
                while (pks.hasNext()) {
                    val ph = pks.next()
                    val o = profs.optJSONObject(ph) ?: continue
                    val photoPath = decodeProfilePhoto(ph, o.optString("photo"))
                    val cur = Store.profileFor(ph)
                    Store.setProfile(ph, photoPath.ifBlank { cur.photo }, o.optString("about"))
                }
                refresh()
            }
            "status-viewed" -> {
                Store.addStatusView(
                    data.optString("statusId"),
                    data.optString("from"),
                    data.optString("emoji")
                )
            }
            "group-created", "group-updated" -> {
                val g = data.optJSONObject("group") ?: return
                val created = type == "group-created"
                syncGroup(g)
                refresh()
                if (created && g.optString("creator") == Store.phone) {
                    Store.contactById(g.optString("id"))?.let { openChatInternal(it) }
                }
            }
            "group-list" -> {
                val arr = data.optJSONArray("groups") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let { syncGroup(it) }
                }
                refresh()
            }
            "group-removed" -> {
                val gid = data.optString("groupId")
                if (gid.isNotBlank()) {
                    Store.deleteConversation(gid)
                    Store.removeContact(gid)
                    refresh()
                }
            }
            "message-deleted" -> {
                if (Store.deleteMessage(data.optString("id"))) refresh()
            }
            "message-viewed" -> {
                if (Store.setViewsLeft(data.optString("id"), data.optInt("viewsLeft", 0))) refresh()
            }
            "call-offer" -> {
                val from = data.optString("from")
                if (from.isBlank()) return
                val contact = Store.contactByPhone(from) ?: Store.addContact(from, from)
                Notifier.postCallCover(this, from)
                startActivity(
                    Intent(this, CallActivity::class.java)
                        .putExtra(CallActivity.EXTRA_MODE, "incoming")
                        .putExtra(CallActivity.EXTRA_PHONE, from)
                        .putExtra(CallActivity.EXTRA_NAME, contact.name)
                        .putExtra(CallActivity.EXTRA_AUDIO_ONLY, !data.optBoolean("video", true))
                        .putExtra(CallActivity.EXTRA_OFFER, data.optJSONObject("offer")?.toString() ?: "")
                        .putExtra(CallActivity.EXTRA_GROUP_ID, data.optString("groupId"))
                        .putExtra(CallActivity.EXTRA_GROUP_NAME, Store.contactById(data.optString("groupId"))?.name ?: "")
                        .putExtra(CallActivity.EXTRA_MEMBERS, ArrayList(data.optJSONArray("members")?.let { a -> (0 until a.length()).map { a.optString(it) } } ?: emptyList<String>()))
                )
            }
        }
    }

    private fun decodeStatusItem(from: String, o: JSONObject): com.smarcalc.not.data.StatusItem? {
        val type = o.optString("type", "text")
        val data = o.optString("data")
        var path = ""
        if ((type == "image" || type == "voice" || type == "audio" || type == "video") && data.isNotBlank()) {
            try {
                val bytes = android.util.Base64.decode(data, android.util.Base64.DEFAULT)
                val ext = when (type) {
                    "image" -> "jpg"
                    "voice" -> "m4a"
                    "video" -> "mp4"
                    else -> MessageCodec.guessExt(bytes, "mp3")
                }
                val f = java.io.File(MessageCodec.statusDir(this), "st_${o.optString("id").take(8)}.$ext")
                f.writeBytes(bytes)
                path = f.absolutePath
            } catch (_: Exception) {
                path = ""
            }
        }
        var audioPath = ""
        val audioData = o.optString("audioData")
        if (audioData.isNotBlank()) {
            try {
                val bytes = android.util.Base64.decode(audioData, android.util.Base64.DEFAULT)
                val f = java.io.File(MessageCodec.statusDir(this), "st_${o.optString("id").take(8)}_audio.m4a")
                f.writeBytes(bytes)
                audioPath = f.absolutePath
            } catch (_: Exception) {}
        }
        val excArr = o.optJSONArray("excluded") ?: org.json.JSONArray()
        val excluded = mutableListOf<String>()
        for (i in 0 until excArr.length()) excluded.add(excArr.optString(i))
        return com.smarcalc.not.data.StatusItem(
            id = o.optString("id"),
            type = type,
            text = o.optString("text"),
            path = path,
            bgColor = o.optInt("bg", 0xFF375623.toInt()),
            ts = o.optLong("ts", System.currentTimeMillis()),
            fontStyle = o.optInt("font", 0),
            overlayText = o.optString("overlay", ""),
            audioPath = audioPath,
            excluded = excluded,
            startMs = o.optLong("startMs", 0L),
            endMs = o.optLong("endMs", 0L)
        )
    }

    private fun decodeProfilePhoto(phone: String, b64: String): String {
        if (b64.isBlank()) return ""
        return try {
            val dir = java.io.File(filesDir, "profiles").apply { mkdirs() }
            val f = java.io.File(dir, "profile_$phone.jpg")
            f.writeBytes(android.util.Base64.decode(b64, android.util.Base64.DEFAULT))
            if (f.length() > 0) f.absolutePath else ""
        } catch (_: Exception) {
            ""
        }
    }

    private fun syncGroup(g: JSONObject) {
        val gid = g.optString("id")
        if (gid.isBlank()) return
        val name = g.optString("name").ifBlank { "Grup" }
        Store.addGroupContact(gid, name)
        Store.renameContact(gid, name)
        val members = mutableListOf<String>()
        val arr = g.optJSONArray("members") ?: JSONArray()
        for (i in 0 until arr.length()) arr.optString(i).takeIf { it.isNotBlank() }?.let { members.add(it) }
        Store.setGroupMembers(gid, members)
        Store.setGroupCreator(gid, g.optString("creator"))
    }

    private fun applyAvatar(tv: android.widget.TextView, c: Contact) {
        val drawable = if (Store.isGroup(c.id)) null
            else Ui.avatarDrawable(this, Store.profileFor(c.phone).photo)
        if (drawable != null) {
            tv.background = drawable
            tv.text = ""
        } else {
            tv.text = Fmt.initial(c.name)
        }
    }

    private fun handleStatusUpdated(data: JSONObject) {
        val from = data.optString("from")
        val itemObj = data.optJSONObject("item") ?: return
        if (from.isBlank() || from == Store.phone) return
        val item = decodeStatusItem(from, itemObj) ?: return
        Store.addOtherStatus(from, item)
        refresh()
    }

    private fun handleStatusList(data: JSONObject) {
        val statuses = data.optJSONObject("statuses") ?: return
        val map = mutableMapOf<String, List<com.smarcalc.not.data.StatusItem>>()
        val keys = statuses.keys()
        while (keys.hasNext()) {
            val phone = keys.next()
            if (phone == Store.phone) continue
            val arr = statuses.optJSONArray(phone) ?: continue
            val list = mutableListOf<com.smarcalc.not.data.StatusItem>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                decodeStatusItem(phone, o)?.let { list.add(it) }
            }
            if (list.isNotEmpty()) map[phone] = list
        }
        Store.replaceOtherStatuses(map)
        val viewsObj = data.optJSONObject("views")
        if (viewsObj != null) {
            val vmap = mutableMapOf<String, List<com.smarcalc.not.data.StatusView>>()
            val vks = viewsObj.keys()
            while (vks.hasNext()) {
                val sid = vks.next()
                val arr = viewsObj.optJSONArray(sid) ?: continue
                val list = mutableListOf<com.smarcalc.not.data.StatusView>()
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    list.add(com.smarcalc.not.data.StatusView(o.optString("from", o.optString("p")), o.optLong("ts", 0L), o.optString("emoji", o.optString("e"))))
                }
                if (list.isNotEmpty()) vmap[sid] = list
            }
            if (vmap.isNotEmpty()) Store.replaceStatusViews(vmap)
        }
        refresh()
    }

    private inner class StatusCardAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

        private var items: List<Contact> = emptyList()

        fun submit(list: List<Contact>) {
            items = list
            notifyDataSetChanged()
        }

        override fun getItemCount(): Int = items.size + 1

        override fun getItemViewType(position: Int): Int = if (position == 0) 1 else 0

        override fun onCreateViewHolder(parent: android.view.ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            return if (viewType == 1) {
                AddVH(layoutInflater.inflate(R.layout.item_status_add, parent, false))
            } else {
                CardVH(layoutInflater.inflate(R.layout.item_status_card, parent, false))
            }
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            if (holder is AddVH) {
                holder.avatarAdd.text = Fmt.initial(Store.userName.ifBlank { Store.phone.ifBlank { "S" } })
                holder.itemView.setOnClickListener {
                    if (Store.myStatuses().isNotEmpty()) {
                        Nav.open(this@ChatListActivity, Intent(this@ChatListActivity, StatusViewerActivity::class.java)
                            .putExtra(StatusViewerActivity.EXTRA_MINE, true)
                            .putExtra(StatusViewerActivity.EXTRA_NAME, Store.userName.ifBlank { Store.phone }))
                    } else {
                        Nav.open(this@ChatListActivity, Intent(this@ChatListActivity, StatusComposerActivity::class.java))
                    }
                }
                return
            }
            holder as CardVH
            val c = items[position - 1]
            val colors = intArrayOf(
                0xFF7A4A21.toInt(), 0xFF375623.toInt(), 0xFF5B3A8E.toInt(),
                0xFF8E3A3A.toInt(), 0xFF215E6B.toInt(), 0xFF6B215E.toInt()
            )
            val bg = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.RECTANGLE
                cornerRadius = 16f * holder.itemView.resources.displayMetrics.density
                setColor(colors[kotlin.math.abs(c.name.hashCode()) % colors.size])
            }
            holder.card.background = bg
            applyAvatar(holder.avatar, c)
            holder.name.text = c.name
            holder.itemView.setOnClickListener {
                val first = Store.statusesFor(c.phone).firstOrNull()
                if (first == null) {
                    Toast.makeText(this@ChatListActivity, "Belum ada status dari ${c.name}", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                Nav.open(this@ChatListActivity, Intent(this@ChatListActivity, StatusViewerActivity::class.java)
                    .putExtra(StatusViewerActivity.EXTRA_MINE, false)
                    .putExtra(StatusViewerActivity.EXTRA_NAME, c.name)
                    .putExtra(StatusViewerActivity.EXTRA_PHONE, c.phone)
                    .putExtra(StatusViewerActivity.EXTRA_CONTACT_ID, c.id)
                    .putExtra(StatusViewerActivity.EXTRA_ID, first.id)
                    .putExtra(StatusViewerActivity.EXTRA_TYPE, first.type)
                    .putExtra(StatusViewerActivity.EXTRA_TEXT, first.text)
                    .putExtra(StatusViewerActivity.EXTRA_PATH, first.path)
                    .putExtra(StatusViewerActivity.EXTRA_BG, first.bgColor)
                    .putExtra(StatusViewerActivity.EXTRA_TS, first.ts)
                    .putExtra(StatusViewerActivity.EXTRA_FONT, first.fontStyle)
                    .putExtra(StatusViewerActivity.EXTRA_OVERLAY, first.overlayText)
                    .putExtra(StatusViewerActivity.EXTRA_AUDIO_PATH, first.audioPath)
                    .putExtra(StatusViewerActivity.EXTRA_START, first.startMs)
                    .putExtra(StatusViewerActivity.EXTRA_END, first.endMs))
            }
        }

        inner class CardVH(v: View) : RecyclerView.ViewHolder(v) {
            val card: View = v.findViewById(R.id.cardRoot)
            val avatar: TextView = v.findViewById(R.id.avatar)
            val name: TextView = v.findViewById(R.id.tvName)
        }

        inner class AddVH(v: View) : RecyclerView.ViewHolder(v) {
            val avatarAdd: TextView = v.findViewById(R.id.avatarAdd)
        }
    }

    private inner class ChannelAdapter : RecyclerView.Adapter<ChannelAdapter.VH>() {

        private var items: List<Contact> = emptyList()

        fun submit(list: List<Contact>) {
            items = list
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: android.view.ViewGroup, viewType: Int): VH =
            VH(layoutInflater.inflate(R.layout.item_channel, parent, false))

        override fun getItemCount(): Int = items.size

        override fun onBindViewHolder(holder: VH, position: Int) {
            val c = items[position]
            val last = Store.lastMessage(c.id)
            applyAvatar(holder.avatar, c)
            holder.name.text = c.name
            holder.sub.text = when {
                last == null -> c.phone.ifBlank { if (Store.resolvedLanguage() == "en") "Official account" else "Akun resmi" }
                last.fromMe -> "Anda: " + MessageCodec.previewLabel(last.type, last.text)
                else -> MessageCodec.previewLabel(last.type, last.text)
            }
            holder.time.text = last?.let { Fmt.time(it.ts) } ?: ""
            val unread = Store.unreadCount(c.id)
            holder.time.setTextColor(if (unread > 0) 0xFF25D366.toInt() else 0xFF8696A0.toInt())
            holder.unread.visibility = if (unread > 0) View.VISIBLE else View.GONE
            holder.unread.text = if (unread > 99) "99+" else unread.toString()
            holder.itemView.setOnClickListener { openChat(c) }
        }

        inner class VH(v: View) : RecyclerView.ViewHolder(v) {
            val avatar: TextView = v.findViewById(R.id.avatar)
            val name: TextView = v.findViewById(R.id.tvName)
            val sub: TextView = v.findViewById(R.id.tvSub)
            val time: TextView = v.findViewById(R.id.tvTime)
            val unread: TextView = v.findViewById(R.id.tvUnread)
        }
    }

    private inner class FavCallAdapter : RecyclerView.Adapter<FavCallAdapter.VH>() {

        private var items: List<Contact> = emptyList()

        fun submit(list: List<Contact>) {
            items = list
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: android.view.ViewGroup, viewType: Int): VH =
            VH(layoutInflater.inflate(R.layout.item_fav_call, parent, false))

        override fun getItemCount(): Int = items.size

        override fun onBindViewHolder(holder: VH, position: Int) {
            val c = items[position]
            applyAvatar(holder.avatar, c)
            holder.name.text = c.name
            holder.itemView.setOnClickListener {
                if (c.phone.isBlank()) {
                    Toast.makeText(this@ChatListActivity, "Kontak ini belum punya nomor HP", Toast.LENGTH_SHORT).show()
                } else {
                    Nav.open(
                        this@ChatListActivity,
                        Intent(this@ChatListActivity, CallActivity::class.java)
                            .putExtra(CallActivity.EXTRA_MODE, "outgoing")
                            .putExtra(CallActivity.EXTRA_PHONE, c.phone)
                            .putExtra(CallActivity.EXTRA_NAME, c.name)
                            .putExtra(CallActivity.EXTRA_AUDIO_ONLY, true)
                    )
                }
            }
        }

        inner class VH(v: View) : RecyclerView.ViewHolder(v) {
            val avatar: TextView = v.findViewById(R.id.avatar)
            val name: TextView = v.findViewById(R.id.tvName)
        }
    }

    private inner class CallAdapter(
        private val onClick: (Pair<CallLog, Int>) -> Unit
    ) : RecyclerView.Adapter<CallAdapter.VH>() {

        private var items: List<Pair<CallLog, Int>> = emptyList()

        fun submit(list: List<Pair<CallLog, Int>>) {
            items = list
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: android.view.ViewGroup, viewType: Int): VH =
            VH(layoutInflater.inflate(R.layout.item_call, parent, false))

        override fun getItemCount(): Int = items.size

        override fun onBindViewHolder(holder: VH, position: Int) {
            val (log, count) = items[position]
            val missed = log.direction == "missed"
            run {
                val drawable = Ui.avatarDrawable(this@ChatListActivity, Store.profileFor(log.phone).photo)
                if (drawable != null) {
                    holder.avatar.background = drawable
                    holder.avatar.text = ""
                } else {
                    holder.avatar.text = Fmt.initial(log.name.ifBlank { log.phone })
                }
            }
            val baseName = log.name.ifBlank { log.phone }
            holder.name.text = if (count > 1) "$baseName ($count)" else baseName
            holder.name.setTextColor(if (missed) 0xFFE53935.toInt() else 0xFFE9EDEF.toInt())
            holder.arrow.text = if (log.direction == "out") "↗" else "↙"
            holder.arrow.setTextColor(if (missed) 0xFFE53935.toInt() else 0xFF25D366.toInt())
            holder.sub.text = Fmt.recentTime(log.ts)
            holder.sub.setTextColor(if (missed) 0xFFE53935.toInt() else 0xFF8696A0.toInt())
            holder.video.setImageResource(if (log.video) R.drawable.ic_videocam else R.drawable.ic_call)
            holder.video.setColorFilter(0xFFFFFFFF.toInt())
            holder.itemView.setOnClickListener { onClick(items[position]) }
        }

        inner class VH(v: View) : RecyclerView.ViewHolder(v) {
            val avatar: TextView = v.findViewById(R.id.avatar)
            val name: TextView = v.findViewById(R.id.tvName)
            val arrow: TextView = v.findViewById(R.id.tvArrow)
            val sub: TextView = v.findViewById(R.id.tvSub)
            val video: android.widget.ImageView = v.findViewById(R.id.ivVideo)
        }
    }

    private class SimpleDivider(ctx: android.content.Context) : RecyclerView.ItemDecoration() {
        private val density = ctx.resources.displayMetrics.density
        private val paint = android.graphics.Paint().apply { strokeWidth = 1f }

        override fun onDrawOver(c: android.graphics.Canvas, parent: RecyclerView, state: RecyclerView.State) {
            paint.color = if (Store.theme.dark) 0x1FFFFFFF else 0x1F000000
            val left = 84f * density
            for (i in 0 until parent.childCount) {
                val child = parent.getChildAt(i)
                c.drawLine(left, child.bottom.toFloat(), parent.width.toFloat(), child.bottom.toFloat(), paint)
            }
        }
    }

    private inner class ConversationAdapter(
        private val onClick: (Contact) -> Unit
    ) : RecyclerView.Adapter<ConversationAdapter.VH>() {

        private var items: List<Contact> = emptyList()

        fun submit(list: List<Contact>) {
            items = list
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: android.view.ViewGroup, viewType: Int): VH {
            val v = layoutInflater.inflate(R.layout.item_conversation, parent, false)
            return VH(v)
        }

        override fun getItemCount(): Int = items.size

        override fun onBindViewHolder(holder: VH, position: Int) {
            val t = Store.theme
            val c = items[position]
            val last = Store.lastMessage(c.id)
            val isSelected = selectionMode && selectedIds.contains(c.id)
            holder.check.visibility = if (isSelected) View.VISIBLE else View.GONE
            holder.root.setBackgroundColor(if (isSelected) 0xFF0E3B2E.toInt() else t.chatBg)
            holder.avatar.background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setColor(t.accent)
            }
            holder.avatar.setTextColor(0xFFFFFFFF.toInt())
            holder.name.setTextColor(t.textPrimary)
            holder.last.setTextColor(t.textSecondary)
            val chatLocked = Store.isLocked(c.id) && !Store.unlockedSession.contains(c.id)
            val photoDrawable = if (chatLocked || Store.isGroup(c.id)) null
                else Ui.avatarDrawable(this@ChatListActivity, Store.profileFor(c.phone).photo)
            if (photoDrawable != null) {
                holder.avatar.background = photoDrawable
                holder.avatar.text = ""
            } else {
                holder.avatar.background = android.graphics.drawable.GradientDrawable().apply {
                    shape = android.graphics.drawable.GradientDrawable.OVAL
                    setColor(t.accent)
                }
                holder.avatar.text = if (chatLocked) "🔒" else Fmt.initial(c.name)
            }
            holder.name.text = c.name
            holder.last.text = if (chatLocked) "🔒 Pesan terkunci" else when {
                last == null -> if (c.phone.isBlank()) "Chat pribadi" else c.phone
                last.fromMe -> "Anda: " + MessageCodec.previewLabel(last.type, last.text)
                else -> MessageCodec.previewLabel(last.type, last.text)
            }
            val unread = Store.unreadCount(c.id)
            holder.time.text = last?.let { Fmt.time(it.ts) } ?: ""
            holder.time.setTextColor(if (unread > 0) 0xFF25D366.toInt() else t.textSecondary)
            holder.unread.visibility = if (unread > 0 && !chatLocked) View.VISIBLE else View.GONE
            holder.unread.text = if (unread > 9) "9+" else unread.toString()
            holder.pin.visibility = if (Store.isPinned(c.id)) View.VISIBLE else View.GONE
            holder.root.setOnClickListener {
                if (selectionMode) toggleSelection(c) else onClick(c)
            }
            holder.root.setOnLongClickListener {
                if (selectionMode) toggleSelection(c) else enterSelection(c)
                true
            }
        }

        inner class VH(v: View) : RecyclerView.ViewHolder(v) {
            val root: View = v
            val avatar: TextView = v.findViewById(R.id.avatar)
            val name: TextView = v.findViewById(R.id.tvName)
            val last: TextView = v.findViewById(R.id.tvLast)
            val time: TextView = v.findViewById(R.id.tvTime)
            val unread: TextView = v.findViewById(R.id.tvUnread)
            val pin: TextView = v.findViewById(R.id.tvPin)
            val check: TextView = v.findViewById(R.id.tvCheck)
        }
    }
}
