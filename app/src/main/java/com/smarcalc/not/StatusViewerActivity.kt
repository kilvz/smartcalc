package com.smarcalc.not

import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Color
import android.media.MediaPlayer
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.Toast
import com.smarcalc.not.data.StatusItem
import com.smarcalc.not.data.Store
import com.smarcalc.not.databinding.ActivityStatusViewerBinding
import com.smarcalc.not.net.ChatClient
import com.smarcalc.not.util.Dialogs
import com.smarcalc.not.util.Fmt
import com.smarcalc.not.util.MessageCodec
import com.smarcalc.not.util.Nav
import java.io.File

class StatusViewerActivity : BaseActivity() {

    companion object {
        const val EXTRA_NAME = "name"
        const val EXTRA_PHONE = "phone"
        const val EXTRA_CONTACT_ID = "contact_id"
        const val EXTRA_TYPE = "type"
        const val EXTRA_TEXT = "text"
        const val EXTRA_PATH = "path"
        const val EXTRA_BG = "bg"
        const val EXTRA_TS = "ts"
        const val EXTRA_FONT = "font"
        const val EXTRA_OVERLAY = "overlay"
        const val EXTRA_AUDIO_PATH = "audio_path"
        const val EXTRA_START = "start_ms"
        const val EXTRA_END = "end_ms"
        const val EXTRA_ID = "id"
        const val EXTRA_MINE = "mine"
    }

    private lateinit var b: ActivityStatusViewerBinding
    private val handler = Handler(Looper.getMainLooper())
    private var items: MutableList<StatusItem> = mutableListOf()
    private var index = 0
    private var displayName = ""
    private var phone = ""
    private var contactId = ""
    private var mine = false
    private var liked = false

    private var player: MediaPlayer? = null
    private var progressStart = 0L
    private var segWidth = 0
    private val fills = mutableListOf<View>()
    private val tick = object : Runnable {
        override fun run() {
            if (items.isEmpty()) return
            val item = items[index]
            val isVideo = item.type == "video"
            val playerDriven = !isVideo && (item.type == "voice" || item.type == "audio" || item.audioPath.isNotBlank())
            val totalMs = when {
                isVideo -> {
                    val seg = if (item.endMs > item.startMs) item.endMs - item.startMs else 0L
                    if (seg > 0) seg else (try { b.vvStatus.duration.toLong() } catch (_: Exception) { 0L }).coerceAtLeast(1000L)
                }
                playerDriven -> (player?.duration ?: 0).toLong().coerceAtLeast(1000L)
                else -> 5000L
            }
            val fighting = when {
                isVideo -> (try { b.vvStatus.currentPosition.toLong() - item.startMs } catch (_: Exception) { 0L }).coerceAtLeast(0L)
                playerDriven -> (player?.currentPosition ?: 0).toLong()
                else -> System.currentTimeMillis() - progressStart
            }
            val frac = (fighting.toFloat() / totalMs.toFloat()).coerceIn(0f, 1f)
            setFill(index, frac)
            if (frac >= 1f && !playerDriven && !isVideo) {
                next()
                return
            }
            handler.postDelayed(this, 60)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityStatusViewerBinding.inflate(layoutInflater)
        setContentView(b.root)
        Store.init(this)

        displayName = intent.getStringExtra(EXTRA_NAME) ?: ""
        phone = intent.getStringExtra(EXTRA_PHONE) ?: ""
        contactId = intent.getStringExtra(EXTRA_CONTACT_ID) ?: ""
        mine = intent.getBooleanExtra(EXTRA_MINE, false)

        if (mine) {
            items = Store.myStatuses().toMutableList()
            if (displayName.isBlank()) displayName = Store.userName.ifBlank { Store.phone }
        } else {
            val item = StatusItem(
                id = intent.getStringExtra(EXTRA_ID) ?: "",
                type = intent.getStringExtra(EXTRA_TYPE) ?: "text",
                text = intent.getStringExtra(EXTRA_TEXT) ?: "",
                path = intent.getStringExtra(EXTRA_PATH) ?: "",
                bgColor = intent.getIntExtra(EXTRA_BG, 0xFF375623.toInt()),
                ts = intent.getLongExtra(EXTRA_TS, System.currentTimeMillis()),
                fontStyle = intent.getIntExtra(EXTRA_FONT, 0),
                overlayText = intent.getStringExtra(EXTRA_OVERLAY) ?: "",
                audioPath = intent.getStringExtra(EXTRA_AUDIO_PATH) ?: "",
                startMs = intent.getLongExtra(EXTRA_START, 0L),
                endMs = intent.getLongExtra(EXTRA_END, 0L)
            )
            items = mutableListOf(item)
        }
        if (items.isEmpty()) { finish(); return }

        b.btnBack.setOnClickListener { Nav.close(this) }
        b.zonePrev.setOnClickListener { prev() }
        b.zoneNext.setOnClickListener { next() }
        b.btnPlayVoice.setOnClickListener { togglePlay() }
        b.btnLike.setOnClickListener { toggleLike() }
        b.btnStatusMore.setOnClickListener { showMore() }
        b.etReply.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_SEND) {
                sendReply()
                true
            } else false
        }
        b.bottomRow.visibility = if (mine) View.GONE else View.VISIBLE

        buildSegments()
        showCurrent()
    }

    override fun onDestroy() {
        handler.removeCallbacks(tick)
        releasePlayer()
        try { b.vvStatus.stopPlayback() } catch (_: Exception) {}
        super.onDestroy()
    }

    private fun buildSegments() {
        b.progressRow.removeAllViews()
        fills.clear()
        val dp = resources.displayMetrics.density
        for (i in items.indices) {
            val seg = android.widget.FrameLayout(this).apply {
                layoutParams = LinearLayout.LayoutParams(0, (3 * dp).toInt(), 1f)
                    .apply { marginStart = if (i == 0) 0 else (4 * dp).toInt() }
                setBackgroundResource(R.drawable.bg_progress_empty)
            }
            val fill = View(this).apply {
                layoutParams = android.widget.FrameLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT)
                setBackgroundResource(R.drawable.bg_progress_fill)
            }
            seg.addView(fill)
            b.progressRow.addView(seg)
            fills.add(fill)
        }
        b.progressRow.post { segWidth = b.progressRow.width }
    }

    private fun setFill(idx: Int, frac: Float) {
        val target = fills.getOrNull(idx) ?: return
        val seg = target.parent as? View ?: return
        val w = if (segWidth > 0) segWidth / maxOf(1, items.size) else seg.measuredWidth
        if (w <= 0) return
        val lp = target.layoutParams as android.widget.FrameLayout.LayoutParams
        val newW = (w * frac).toInt()
        if (lp.width != newW) {
            lp.width = newW
            target.layoutParams = lp
        }
    }

    private fun showCurrent() {
        if (index !in items.indices) { finish(); return }
        releasePlayer()
        handler.removeCallbacks(tick)
        val item = items[index]
        liked = false
        b.btnLike.setTextColor(Color.WHITE)

        b.ivStatus.visibility = View.GONE
        b.tvStatusText.visibility = View.GONE
        b.voiceBox.visibility = View.GONE
        b.tvOverlayText.visibility = View.GONE
        b.tvImageCaption.visibility = View.GONE
        try { b.vvStatus.stopPlayback() } catch (_: Exception) {}
        b.vvStatus.visibility = View.GONE
        b.vvStatus.setOnCompletionListener(null)
        b.vvStatus.setOnPreparedListener(null)

        fun showCaptionAndOverlay() {
            if (item.text.isNotBlank() && (item.type == "image" || item.type == "video")) {
                b.tvImageCaption.text = item.text
                b.tvImageCaption.visibility = View.VISIBLE
            }
            if (item.overlayText.isNotBlank()) {
                b.tvOverlayText.text = item.overlayText
                b.tvOverlayText.typeface = MessageCodec.fontTypeface(item.fontStyle)
                b.tvOverlayText.visibility = View.VISIBLE
            }
        }

        when (item.type) {
            "image" -> {
                b.ivStatus.visibility = View.VISIBLE
                val f = item.path.takeIf { it.isNotBlank() }?.let { File(it) }
                if (f != null && f.exists()) {
                    Thread {
                        val bmp = BitmapFactory.decodeFile(f.absolutePath)
                        runOnUiThread { if (bmp != null) b.ivStatus.setImageBitmap(bmp) }
                    }.start()
                }
                showCaptionAndOverlay()
            }
            "video" -> {
                b.vvStatus.visibility = View.VISIBLE
                val f = item.path.takeIf { it.isNotBlank() }?.let { File(it) }
                if (f != null && f.exists()) {
                    try {
                        val uri = androidx.core.content.FileProvider.getUriForFile(this, "$packageName.fileprovider", f)
                        b.vvStatus.setVideoURI(uri)
                        b.vvStatus.setOnPreparedListener { mp ->
                            try { mp.seekTo(item.startMs.toInt()) } catch (_: Exception) {}
                            try { mp.start() } catch (_: Exception) {}
                        }
                        b.vvStatus.setOnCompletionListener { next() }
                    } catch (_: Exception) {
                        b.tvStatusText.visibility = View.VISIBLE
                        b.tvStatusText.text = "Video tidak bisa diputar di perangkat ini"
                    }
                } else {
                    b.tvStatusText.visibility = View.VISIBLE
                    b.tvStatusText.text = "Video tidak ditemukan"
                }
                showCaptionAndOverlay()
            }
            "voice", "audio" -> {
                b.voiceBox.visibility = View.VISIBLE
                b.btnPlayVoice.setImageResource(R.drawable.ic_play)
                b.tvVoiceDur.text = "0:00"
                preparePlayer(item.path)
            }
            else -> {
                b.tvStatusText.visibility = View.VISIBLE
                b.tvStatusText.setBackgroundColor(item.bgColor)
                b.tvStatusText.typeface = MessageCodec.fontTypeface(item.fontStyle)
                b.tvStatusText.text = item.text
            }
        }
        if ((item.type == "image" || item.type == "video") && item.audioPath.isNotBlank()) {
            b.voiceBox.visibility = View.VISIBLE
            b.btnPlayVoice.setImageResource(R.drawable.ic_play)
            b.tvVoiceDur.text = "0:00"
            preparePlayer(item.audioPath)
        }

        b.tvName.text = displayName
        b.tvTime.text = Fmt.recentTime(item.ts)
        b.avatarHeader.text = Fmt.initial(displayName.ifBlank { "?" })

        // Reset semua segmen
        fills.forEachIndexed { i, fill ->
            val lp = fill.layoutParams as android.widget.FrameLayout.LayoutParams
            lp.width = if (i < index) Int.MAX_VALUE else 0
            fill.layoutParams = lp
        }
        progressStart = System.currentTimeMillis()
        handler.post(tick)
    }

    private fun preparePlayer(path: String) {
        try {
            val f = File(path)
            if (!f.exists()) return
            val mp = MediaPlayer()
            mp.setDataSource(f.absolutePath)
            mp.setOnPreparedListener {
                val sec = (it.duration / 1000).coerceAtLeast(0)
                b.tvVoiceDur.text = "%d:%02d".format(sec / 60, sec % 60)
            }
            mp.setOnCompletionListener {
                b.btnPlayVoice.setImageResource(R.drawable.ic_play)
                next()
            }
            mp.prepareAsync()
            player = mp
        } catch (_: Exception) {}
    }

    private fun togglePlay() {
        val mp = player ?: return
        try {
            if (mp.isPlaying) {
                mp.pause()
                b.btnPlayVoice.setImageResource(R.drawable.ic_play)
            } else {
                mp.start()
                b.btnPlayVoice.setImageResource(R.drawable.ic_pause)
            }
        } catch (_: Exception) {}
    }

    private fun releasePlayer() {
        try { player?.release() } catch (_: Exception) {}
        player = null
    }

    private fun next() {
        if (index < items.size - 1) {
            index++
            showCurrent()
        } else {
            finish()
        }
    }

    private fun prev() {
        if (index > 0) {
            index--
            showCurrent()
        } else {
            progressStart = System.currentTimeMillis()
        }
    }

    private fun sendReply() {
        val text = b.etReply.text?.toString()?.trim().orEmpty()
        if (text.isEmpty()) return
        if (phone.isBlank()) {
            Toast.makeText(this, "Kontak ini tidak punya nomor", Toast.LENGTH_SHORT).show()
            return
        }
        ChatClient.send(phone, text, 0L, 0, "", "text", "")
        b.etReply.setText("")
        Toast.makeText(this, "Balasan terkirim", Toast.LENGTH_SHORT).show()
    }

    private fun toggleLike() {
        liked = !liked
        b.btnLike.setTextColor(if (liked) Color.parseColor("#FFFF6B81") else Color.WHITE)
        if (liked) {
            Toast.makeText(this, "Disukai ❤", Toast.LENGTH_SHORT).show()
            if (!mine && phone.isNotBlank()) {
                ChatClient.send(phone, "❤", 0L, 0, "", "text", "")
            }
        }
    }

    private fun showMore() {
        val popup = PopupMenu(androidx.appcompat.view.ContextThemeWrapper(this, R.style.Theme_SmartCalc_PopupDark), b.btnStatusMore)
        if (mine) {
            popup.menu.add(0, 1, 0, "Hapus status")
            popup.menu.add(0, 2, 1, "Bagikan status")
        } else {
            popup.menu.add(0, 3, 0, "Bisukan status")
            if (contactId.isNotBlank()) popup.menu.add(0, 4, 1, "Buka chat")
        }
        popup.setOnMenuItemClickListener {
            when (it.itemId) {
                1 -> {
                    val item = items.getOrNull(index) ?: return@setOnMenuItemClickListener true
                    Dialogs.builder(this)
                        .setTitle("Hapus status")
                        .setMessage("Status ini akan dihapus.")
                        .setPositiveButton("Hapus") { _, _ ->
                            Store.deleteStatus(item.id)
                            ChatClient.deleteStatus(item.id)
                            items.removeAt(index)
                            if (items.isEmpty()) finish() else {
                                if (index >= items.size) index = items.size - 1
                                buildSegments()
                                showCurrent()
                            }
                        }
                        .setNegativeButton("Batal", null)
                        .show()
                }
                2 -> shareCurrent()
                3 -> {
                    if (contactId.isNotBlank()) {
                        Store.setMuted(contactId, true)
                        Toast.makeText(this, "Status $displayName dibisukan", Toast.LENGTH_SHORT).show()
                    }
                }
                4 -> {
                    Nav.open(
                        this,
                        Intent(this, ConversationActivity::class.java)
                            .putExtra(ConversationActivity.EXTRA_CONTACT_ID, contactId)
                    )
                }
            }
            true
        }
        popup.show()
    }

    private fun shareCurrent() {
        val item = items.getOrNull(index) ?: return
        val send = Intent(Intent.ACTION_SEND)
        when (item.type) {
            "image" -> {
                send.type = "image/*"
                try {
                    val f = File(item.path)
                    val uri = androidx.core.content.FileProvider.getUriForFile(this, "$packageName.fileprovider", f)
                    send.putExtra(Intent.EXTRA_STREAM, uri)
                    send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                } catch (_: Exception) {
                    send.type = "text/plain"
                    send.putExtra(Intent.EXTRA_TEXT, item.text)
                }
            }
            else -> {
                send.type = "text/plain"
                send.putExtra(Intent.EXTRA_TEXT, item.text.ifBlank { "Status " + item.type })
            }
        }
        startActivity(Intent.createChooser(send, "Bagikan status"))
    }
}
