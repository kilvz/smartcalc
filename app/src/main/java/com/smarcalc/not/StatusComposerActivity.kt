package com.smarcalc.not

import android.Manifest
import android.content.ContentUris
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.MediaMetadataRetriever
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Size
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.smarcalc.not.data.StatusItem
import com.smarcalc.not.data.Store
import com.smarcalc.not.databinding.ActivityStatusComposerBinding
import com.smarcalc.not.net.ChatClient
import com.smarcalc.not.util.Dialogs
import com.smarcalc.not.util.GifEncoder
import com.smarcalc.not.util.MessageCodec
import com.smarcalc.not.util.Nav
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

class StatusComposerActivity : BaseActivity() {

    companion object {
        const val EXTRA_MODE = "mode" // text | photo | camera
    }

    private lateinit var b: ActivityStatusComposerBinding
    private val handler = Handler(Looper.getMainLooper())
    private var mode = "photo"
    private var fontStyle = 0
    private val textColors = intArrayOf(
        0xFF19B5D6.toInt(), 0xFF4FC3F7.toInt(), 0xFF5B8DEF.toInt(), 0xFF7ED3B2.toInt(),
        0xFF4CAF7D.toInt(), 0xFF8A9A3B.toInt(), 0xFFC0CA33.toInt(), 0xFFF97F6A.toInt(),
        0xFFB39DDB.toInt(), 0xFF263238.toInt(), 0xFF375623.toInt(), 0xFF8E3A3A.toInt()
    )
    private var selectedBg = 0xFF8A9A3B.toInt()
    private val galleryUris = mutableListOf<Uri>()
    private val galleryAdapter = GalleryAdapter { uri -> onGalleryPick(uri) }

    // Editor foto/video
    private var mediaKind = "image"
    private var mediaFile: File? = null
    private var workingBitmap: Bitmap? = null
    private var mediaAudioFile: File? = null
    private var gifSourceVideo: File? = null
    private var mediaOverlayText = ""
    private val mediaExcluded = mutableListOf<String>()
    private var trimStartMs = 0L
    private var trimEndMs = 0L
    private var videoDurationMs = 0L

    private var recorder: MediaRecorder? = null
    private var recordFile: File? = null
    private var recordStart = 0L
    private val recordTick = object : Runnable {
        override fun run() {
            if (recorder == null) return
            val sec = (System.currentTimeMillis() - recordStart) / 1000
            b.tvRecordTime.text = "%d:%02d".format(sec / 60, sec % 60)
            handler.postDelayed(this, 250)
        }
    }

    private val mediaPerm = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) loadGallery() else {
            b.tvSource.text = "Izin galeri ditolak — ketuk untuk coba lagi"
        }
    }
    private val camPerm = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) launchCamera() else toast("Izin kamera ditolak")
    }
    private var pendingCamFile: File? = null
    private val takePicture = registerForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        if (ok) {
            val f = pendingCamFile
            if (f != null && f.exists() && f.length() > 0) openMediaEditor(f, "image")
            else toast("Foto tidak tersimpan")
        }
    }
    private val recordVideo = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode != RESULT_OK) return@registerForActivityResult
        val uri = result.data?.data ?: return@registerForActivityResult
        copyPickedToEditor(uri, "video")
    }
    private val pickAudio = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) postAudio(uri)
    }
    private val pickVideoStatus = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) copyPickedToEditor(uri, "video")
    }
    private val pickMediaAudio = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@registerForActivityResult
        Thread {
            val f = MessageCodec.copyUriToFile(this, uri)
            runOnUiThread {
                if (f == null) {
                    toast("Gagal membaca audio")
                } else {
                    mediaAudioFile = f
                    b.tvMediaMusicPill.text = "🎵 " + MessageCodec.displayName(this, uri) + "  ✕"
                    b.tvMediaMusicPill.visibility = View.VISIBLE
                }
            }
        }.start()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityStatusComposerBinding.inflate(layoutInflater)
        setContentView(b.root)
        Store.init(this)

        b.galleryRecycler.layoutManager = GridLayoutManager(this, 3)
        b.galleryRecycler.adapter = galleryAdapter
        buildColorRow()
        buildColorRowFull()
        buildFontCircles(b.fontRowFull)
        buildFontCircles(b.fontRowMedia)
        applyFontStyle()

        b.btnClose.setOnClickListener { stopRecording(discard = true); Nav.close(this) }
        b.modeText.setOnClickListener { setMode("text") }
        b.modeMusic.setOnClickListener { setMode("music"); pickAudio.launch(arrayOf("audio/*")) }
        b.modeLayout.setOnClickListener { setMode("layout") }
        b.modeVoice.setOnClickListener { setMode("voice") }
        b.tvSource.setOnClickListener { showSourceMenu() }
        b.btnRecord.setOnClickListener { toggleRecording() }
        b.btnPostStatus.setOnClickListener { onPostClicked() }

        // --- Teks fullscreen ---
        b.btnCloseFs.setOnClickListener { stopRecording(discard = true); Nav.close(this) }
        b.btnDoneFs.setOnClickListener { showFsPanel(null); hideKeyboard() }
        b.btnFontFs.setOnClickListener { showFsPanel("font") }
        b.btnPaletteFs.setOnClickListener { showFsPanel("color") }
        b.etStatusFull.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                if (b.etStatusText.text?.toString() != s?.toString()) {
                    b.etStatusText.setText(s?.toString() ?: "")
                }
            }
            override fun afterTextChanged(s: android.text.Editable?) {}
        })
        b.tabVideoFs.setOnClickListener { pickVideoStatus.launch(arrayOf("video/*")) }
        b.tabPhotoFs.setOnClickListener { setMode("photo") }
        b.tabTextFs.setOnClickListener { /* sudah di mode teks */ }
        b.tabVoiceFs.setOnClickListener { setMode("voice") }

        // --- Editor foto/video ---
        b.btnCloseMedia.setOnClickListener {
            try { b.vvPreview.stopPlayback() } catch (_: Exception) {}
            setMode("photo")
        }
        b.btnDoneMedia.setOnClickListener { hideMediaPanels() }
        b.btnMediaDraw.setOnClickListener { enterDrawMode() }
        b.btnMediaText.setOnClickListener { enterMediaTextMode() }
        b.btnMediaRotate.setOnClickListener { rotateWorking() }
        b.btnMediaSticker.setOnClickListener { showStickerDialog() }
        b.btnMediaMusic.setOnClickListener { pickMediaAudio.launch(arrayOf("audio/*")) }
        b.btnPlayMedia.setOnClickListener {
            try {
                if (b.vvPreview.isPlaying) {
                    b.vvPreview.pause()
                    b.btnPlayMedia.text = "▶"
                } else {
                    b.vvPreview.start()
                    b.btnPlayMedia.text = "❚❚"
                }
            } catch (_: Exception) {}
        }
        b.tvMediaMusicPill.setOnClickListener {
            mediaAudioFile = null
            b.tvMediaMusicPill.visibility = View.GONE
        }
        b.btnMentionMedia.setOnClickListener {
            val et = b.etCaptionMedia
            val pos = et.selectionStart.coerceAtLeast(0)
            et.text?.insert(pos, "@")
        }
        b.tvAudienceMedia.setOnClickListener { showAudienceDialog() }
        b.btnSendMedia.setOnClickListener { sendMediaStatus() }
        b.tvVideoGifToggle.setOnClickListener {
            when {
                mediaKind == "video" -> convertCurrentVideoToGif()
                mediaKind == "gif" && gifSourceVideo != null -> {
                    val v = gifSourceVideo!!
                    gifSourceVideo = null
                    openMediaEditor(v, "video")
                }
            }
        }
        b.rainbowBar.onColorSelected = { c -> b.drawView.brushColor = c }
        b.btnBrushS.setOnClickListener { selectBrush(6f, b.btnBrushS) }
        b.btnBrushM.setOnClickListener { selectBrush(14f, b.btnBrushM) }
        b.btnBrushL.setOnClickListener { selectBrush(26f, b.btnBrushL) }
        b.btnBrushClear.setOnClickListener { b.drawView.clearAll() }
        setupTrimHandles()
        b.etOverlayText.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                mediaOverlayText = s?.toString() ?: ""
                b.tvOverlayPreview.text = mediaOverlayText
            }
            override fun afterTextChanged(s: android.text.Editable?) {}
        })

        when (intent.getStringExtra(EXTRA_MODE)) {
            "text" -> setMode("text")
            "camera" -> {
                setMode("photo")
                if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                    launchCamera()
                } else camPerm.launch(Manifest.permission.CAMERA)
            }
            else -> setMode("photo")
        }
    }

    override fun onDestroy() {
        stopRecording(discard = true)
        try { b.vvPreview.stopPlayback() } catch (_: Exception) {}
        super.onDestroy()
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

    private fun hideKeyboard() {
        try {
            val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
            imm.hideSoftInputFromWindow(b.etStatusFull.windowToken, 0)
        } catch (_: Exception) {}
    }

    // ---------- Mode ----------

    private fun setMode(next: String) {
        mode = next
        stopRecording(discard = true)
        val textMode = next == "text" || next == "layout"
        b.textFullscreen.visibility = if (textMode) View.VISIBLE else View.GONE
        b.photoFullscreen.visibility = View.GONE
        b.sheet.visibility = if (textMode) View.GONE else View.VISIBLE
        try { b.vvPreview.stopPlayback() } catch (_: Exception) {}
        b.textEditor.visibility = if (next == "text" || next == "layout") View.VISIBLE else View.GONE
        b.voicePanel.visibility = if (next == "voice") View.VISIBLE else View.GONE
        b.galleryRecycler.visibility = if (next == "photo") View.VISIBLE else View.GONE
        b.tvSource.visibility = if (next == "photo") View.VISIBLE else View.GONE
        b.btnPostStatus.visibility = when (next) {
            "text", "layout" -> View.VISIBLE
            "voice" -> if (recordFile != null) View.VISIBLE else View.GONE
            else -> View.GONE
        }
        b.btnPostStatus.translationY = if (textMode) -dp(76).toFloat() else 0f
        b.modeText.alpha = if (next == "text") 1f else 0.55f
        b.modeMusic.alpha = if (next == "music") 1f else 0.55f
        b.modeLayout.alpha = if (next == "layout") 1f else 0.55f
        b.modeVoice.alpha = if (next == "voice") 1f else 0.55f
        if (textMode) {
            showFsPanel(null)
            b.textFullscreen.setBackgroundColor(selectedBg)
            b.etStatusText.setBackgroundColor(selectedBg)
            if (b.etStatusFull.text.isNullOrEmpty()) {
                b.etStatusFull.setText(b.etStatusText.text?.toString() ?: "")
            }
            applyFontStyle()
            b.etStatusFull.requestFocus()
        }
        if (next == "photo") {
            val perm = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES
            else Manifest.permission.READ_EXTERNAL_STORAGE
            if (ContextCompat.checkSelfPermission(this, perm) == PackageManager.PERMISSION_GRANTED) {
                loadGallery()
            } else {
                mediaPerm.launch(perm)
            }
        }
    }

    private fun showSourceMenu() {
        Dialogs.builder(this)
            .setTitle("Sumber status")
            .setItems(arrayOf("Kamera", "Galeri", "Rekam video")) { _, which ->
                when (which) {
                    0 -> {
                        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                            launchCamera()
                        } else camPerm.launch(Manifest.permission.CAMERA)
                    }
                    1 -> setMode("photo")
                    2 -> {
                        try {
                            recordVideo.launch(Intent(android.provider.MediaStore.ACTION_VIDEO_CAPTURE))
                        } catch (_: Exception) {
                            toast("Aplikasi kamera video tidak tersedia")
                        }
                    }
                }
            }
            .show()
    }

    // ---------- Pilihan warna & font (fullscreen teks) ----------

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun buildColorRow() {
        b.colorRow.removeAllViews()
        for (c in textColors) {
            val sw = android.widget.TextView(this).apply {
                layoutParams = android.widget.LinearLayout.LayoutParams(dp(36), dp(36)).apply {
                    marginEnd = dp(10)
                }
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(c)
                    if (c == selectedBg) setStroke(dp(3), Color.WHITE)
                }
                setOnClickListener {
                    selectedBg = c
                    b.etStatusText.setBackgroundColor(c)
                    b.textFullscreen.setBackgroundColor(c)
                    buildColorRow()
                    buildColorRowFull()
                }
            }
            b.colorRow.addView(sw)
        }
    }

    private fun buildColorRowFull() {
        b.colorRowFull.removeAllViews()
        for (c in textColors) {
            val selected = c == selectedBg
            val cell = android.widget.FrameLayout(this).apply {
                layoutParams = LinearLayout.LayoutParams(dp(54), dp(54)).apply { marginEnd = dp(12) }
            }
            val circle = View(this).apply {
                layoutParams = android.widget.FrameLayout.LayoutParams(dp(54), dp(54))
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(c)
                    if (selected) setStroke(dp(3), Color.WHITE)
                }
            }
            val check = android.widget.TextView(this).apply {
                text = "✓"
                setTextColor(Color.WHITE)
                textSize = 20f
                gravity = Gravity.CENTER
                layoutParams = android.widget.FrameLayout.LayoutParams(dp(54), dp(54))
                visibility = if (selected) View.VISIBLE else View.GONE
            }
            cell.addView(circle)
            cell.addView(check)
            cell.setOnClickListener {
                selectedBg = c
                b.textFullscreen.setBackgroundColor(c)
                b.etStatusText.setBackgroundColor(c)
                buildColorRow()
                buildColorRowFull()
            }
            b.colorRowFull.addView(cell)
        }
    }

    private fun buildFontCircles(row: LinearLayout) {
        row.removeAllViews()
        val styles = listOf(
            Typeface.DEFAULT,
            Typeface.create(Typeface.DEFAULT, Typeface.BOLD),
            Typeface.create(Typeface.DEFAULT, Typeface.ITALIC),
            Typeface.create(Typeface.DEFAULT, Typeface.BOLD_ITALIC),
            Typeface.SERIF,
            Typeface.create(Typeface.SERIF, Typeface.BOLD),
            Typeface.MONOSPACE
        )
        for ((i, tf) in styles.withIndex()) {
            val selected = i == fontStyle
            val tv = android.widget.TextView(this).apply {
                text = "Aa"
                gravity = Gravity.CENTER
                textSize = 17f
                typeface = tf
                layoutParams = LinearLayout.LayoutParams(dp(54), dp(54)).apply { marginEnd = dp(12) }
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(if (selected) Color.WHITE else 0x66000000)
                }
                setTextColor(if (selected) Color.BLACK else Color.WHITE)
                setOnClickListener {
                    fontStyle = i
                    applyFontStyle()
                    buildFontCircles(b.fontRowFull)
                    buildFontCircles(b.fontRowMedia)
                }
            }
            row.addView(tv)
        }
    }

    private fun applyFontStyle() {
        val tf = MessageCodec.fontTypeface(fontStyle)
        b.etStatusFull.typeface = tf
        b.etOverlayText.typeface = tf
        b.tvOverlayPreview.typeface = tf
    }

    private fun showFsPanel(which: String?) {
        when (which) {
            "color" -> {
                b.colorScrollFs.visibility = View.VISIBLE
                b.fontScrollFs.visibility = View.GONE
                b.btnDoneFs.visibility = View.VISIBLE
                b.btnCloseFs.visibility = View.GONE
                b.btnPaletteFs.visibility = View.GONE
                b.btnFontFs.visibility = View.VISIBLE
            }
            "font" -> {
                b.fontScrollFs.visibility = View.VISIBLE
                b.colorScrollFs.visibility = View.GONE
                b.btnDoneFs.visibility = View.VISIBLE
                b.btnCloseFs.visibility = View.GONE
                b.btnFontFs.visibility = View.GONE
                b.btnPaletteFs.visibility = View.VISIBLE
            }
            else -> {
                b.colorScrollFs.visibility = View.GONE
                b.fontScrollFs.visibility = View.GONE
                b.btnDoneFs.visibility = View.GONE
                b.btnCloseFs.visibility = View.VISIBLE
                b.btnFontFs.visibility = View.VISIBLE
                b.btnPaletteFs.visibility = View.VISIBLE
            }
        }
    }

    // ---------- Galeri / kamera ----------

    private fun loadGallery() {
        Thread {
            val uris = mutableListOf<Uri>()
            try {
                val imgUri = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                contentResolver.query(
                    imgUri, arrayOf(MediaStore.Images.Media._ID), null, null,
                    "${MediaStore.Images.Media.DATE_ADDED} DESC"
                )?.use { c ->
                    val idIdx = c.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                    while (c.moveToNext() && uris.size < 60) {
                        uris.add(ContentUris.withAppendedId(imgUri, c.getLong(idIdx)))
                    }
                }
                val vidUri = MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                contentResolver.query(
                    vidUri, arrayOf(MediaStore.Video.Media._ID), null, null,
                    "${MediaStore.Video.Media.DATE_ADDED} DESC"
                )?.use { c ->
                    val idIdx = c.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
                    while (c.moveToNext() && uris.size < 90) {
                        uris.add(ContentUris.withAppendedId(vidUri, c.getLong(idIdx)))
                    }
                }
            } catch (_: Exception) {}
            runOnUiThread {
                galleryUris.clear()
                galleryUris.addAll(uris)
                galleryAdapter.notifyDataSetChanged()
                if (uris.isEmpty()) b.tvSource.text = "Tidak ada foto di galeri — ketuk untuk kamera"
            }
        }.start()
    }

    private fun launchCamera() {
        try {
            val dir = File(getExternalFilesDir(Environment.DIRECTORY_PICTURES) ?: filesDir, "status_cam")
                .apply { mkdirs() }
            val f = File(dir, "cam_${System.currentTimeMillis()}.jpg")
            pendingCamFile = f
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", f)
            takePicture.launch(uri)
        } catch (_: Exception) {
            toast("Kamera tidak tersedia")
        }
    }

    private fun onGalleryPick(uri: Uri) {
        val mime = contentResolver.getType(uri) ?: ""
        if (mime.startsWith("video")) {
            copyPickedToEditor(uri, "video")
        } else if (mime == "image/gif") {
            Thread {
                val copied0 = MessageCodec.copyUriToFile(this, uri)
                runOnUiThread {
                    if (copied0 == null) {
                        toast("Gagal membaca GIF")
                        return@runOnUiThread
                    }
                    var copied = copied0
                    if (!copied.name.lowercase().endsWith(".gif")) {
                        val nf = File(copied.parentFile, copied.nameWithoutExtension + "_gif.gif")
                        if (copied.renameTo(nf)) copied = nf
                    }
                    if (copied.length() > 1_400_000) toast("GIF terlalu besar (maks ±1,4 MB)")
                    else openMediaEditor(copied, "gif")
                }
            }.start()
        } else {
            Thread {
                val copied = MessageCodec.copyUriToFile(this, uri)
                runOnUiThread {
                    if (copied == null) toast("Gagal membaca foto") else openMediaEditor(copied, "image")
                }
            }.start()
        }
    }

    private fun copyPickedToEditor(uri: Uri, kind: String) {
        Thread {
            val f = MessageCodec.copyUriToFile(this, uri)
            if (f == null) {
                runOnUiThread { toast("Gagal membaca file") }
                return@Thread
            }
            if (kind == "video" && f.length() > 12_000_000) {
                runOnUiThread { toast("Video terlalu besar (maks ±12 MB)") }
                return@Thread
            }
            runOnUiThread { openMediaEditor(f, kind) }
        }.start()
    }

    private fun decodeSampledFile(path: String, maxDim: Int): Bitmap? {
        return try {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, opts)
            var sample = 1
            while (opts.outWidth / sample > maxDim * 2 || opts.outHeight / sample > maxDim * 2) sample *= 2
            var bmp = BitmapFactory.decodeFile(
                path, BitmapFactory.Options().apply { inSampleSize = sample }
            ) ?: return null
            if (bmp.width > maxDim || bmp.height > maxDim) {
                val scale = maxDim.toFloat() / maxOf(bmp.width, bmp.height)
                val scaled = Bitmap.createScaledBitmap(
                    bmp, (bmp.width * scale).toInt().coerceAtLeast(1),
                    (bmp.height * scale).toInt().coerceAtLeast(1), true
                )
                if (scaled !== bmp) bmp.recycle()
                bmp = scaled
            }
            bmp
        } catch (_: Exception) {
            null
        }
    }

    /** Kecilkan gambar maks 1280px -> JPEG di folder status. Null bila gagal. */
    private fun compressToStatusFile(bmp: Bitmap): File? {
        return try {
            val out = File(MessageCodec.statusDir(this), "photo_${UUID.randomUUID()}.jpg")
            FileOutputStream(out).use { bmp.compress(Bitmap.CompressFormat.JPEG, 80, it) }
            if (out.length() > 0) out else null
        } catch (_: Exception) {
            null
        }
    }

    private fun compressToStatus(src: File): File? {
        val bmp = decodeSampledFile(src.absolutePath, 1280) ?: return null
        val out = compressToStatusFile(bmp)
        bmp.recycle()
        return out
    }

    // ---------- Editor foto / video ----------

    private fun openMediaEditor(f: File, kind: String) {
        mediaKind = kind
        mediaFile = f
        if (kind != "gif") gifSourceVideo = null
        mediaAudioFile = null
        mediaOverlayText = ""
        mediaExcluded.clear()
        trimStartMs = 0L
        trimEndMs = 0L
        videoDurationMs = 0L
        workingBitmap = null

        b.sheet.visibility = View.GONE
        b.textFullscreen.visibility = View.GONE
        b.photoFullscreen.visibility = View.VISIBLE
        b.btnPostStatus.visibility = View.GONE
        resetMediaPanels()
        b.drawView.clearAll()
        b.drawView.visibility = View.GONE
        b.drawView.interactive = false
        b.etCaptionMedia.setText("")
        b.etOverlayText.setText("")
        b.tvOverlayPreview.text = ""
        b.tvOverlayPreview.visibility = View.GONE
        b.tvMediaMusicPill.visibility = View.GONE
        updateAudienceLabel()

        b.tvVideoGifToggle.visibility = when {
            kind == "video" -> View.VISIBLE
            kind == "gif" && gifSourceVideo != null -> View.VISIBLE
            else -> View.GONE
        }
        b.tvVideoGifToggle.text = if (kind == "gif") "GIF ✓ • Video" else "🎥 Video • GIF"
        if (kind == "video") {
            b.ivPhotoPreview.visibility = View.GONE
            b.vvPreview.visibility = View.VISIBLE
            b.btnPlayMedia.visibility = View.VISIBLE
            b.btnPlayMedia.text = "▶"
            b.filmstripBox.visibility = View.VISIBLE
            b.tvTrimInfo.visibility = View.GONE
            b.filmstripRow.removeAllViews()
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", f)
            b.vvPreview.setVideoURI(uri)
            b.vvPreview.setOnPreparedListener { mp ->
                videoDurationMs = mp.duration.toLong()
                trimStartMs = 0L
                trimEndMs = videoDurationMs
                try { b.vvPreview.pause() } catch (_: Exception) {}
                try { b.vvPreview.seekTo(0) } catch (_: Exception) {}
                b.btnPlayMedia.text = "▶"
                buildFilmstrip(f, videoDurationMs)
                updateTrimInfo()
                positionHandles()
            }
            try { b.vvPreview.start() } catch (_: Exception) {}
        } else {
            b.vvPreview.visibility = View.GONE
            b.btnPlayMedia.visibility = View.GONE
            b.filmstripBox.visibility = View.GONE
            b.tvTrimInfo.visibility = View.GONE
            b.ivPhotoPreview.visibility = View.VISIBLE
            if (kind == "gif") {
                workingBitmap = null
                com.smarcalc.not.util.Ui.loadSticker(b.ivPhotoPreview, f.absolutePath)
            } else {
                Thread {
                    val bmp = decodeSampledFile(f.absolutePath, 1600)
                    runOnUiThread {
                        workingBitmap = bmp
                        if (bmp != null) b.ivPhotoPreview.setImageBitmap(bmp)
                    }
                }.start()
            }
        }
    }

    private fun resetMediaPanels() {
        b.btnDoneMedia.visibility = View.GONE
        b.btnCloseMedia.visibility = View.VISIBLE
        b.mediaTopBtns.visibility = View.VISIBLE
        b.etOverlayText.visibility = View.GONE
        b.fontScrollMedia.visibility = View.GONE
        b.rainbowBar.visibility = View.GONE
        b.brushRowMedia.visibility = View.GONE
    }

    private fun hideMediaPanels() {
        resetMediaPanels()
        b.drawView.interactive = false
        if (mediaOverlayText.isNotBlank()) {
            b.tvOverlayPreview.text = mediaOverlayText
            b.tvOverlayPreview.typeface = MessageCodec.fontTypeface(fontStyle)
            b.tvOverlayPreview.visibility = View.VISIBLE
        } else {
            b.tvOverlayPreview.visibility = View.GONE
        }
        hideKeyboard()
    }

    private fun enterDrawMode() {
        if (mediaKind != "image") {
            toast(if (mediaKind == "gif") "Coretan tidak tersedia untuk GIF" else "Coretan hanya tersedia untuk foto")
            return
        }
        b.btnDoneMedia.visibility = View.VISIBLE
        b.btnCloseMedia.visibility = View.GONE
        b.mediaTopBtns.visibility = View.GONE
        b.rainbowBar.visibility = View.VISIBLE
        b.brushRowMedia.visibility = View.VISIBLE
        b.drawView.visibility = View.VISIBLE
        b.drawView.interactive = true
        b.drawView.brushSizePx = 14f * resources.displayMetrics.density
    }

    private fun enterMediaTextMode() {
        b.btnDoneMedia.visibility = View.VISIBLE
        b.btnCloseMedia.visibility = View.GONE
        b.mediaTopBtns.visibility = View.GONE
        b.etOverlayText.visibility = View.VISIBLE
        b.etOverlayText.setText(mediaOverlayText)
        b.etOverlayText.setSelection(mediaOverlayText.length)
        b.fontScrollMedia.visibility = View.VISIBLE
        applyFontStyle()
        b.etOverlayText.requestFocus()
    }

    private fun selectBrush(sizeDp: Float, clicked: TextView) {
        b.drawView.brushSizePx = sizeDp * resources.displayMetrics.density
        val views = listOf(b.btnBrushS, b.btnBrushM, b.btnBrushL)
        for (v in views) {
            val sel = v === clicked
            v.background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setColor(if (sel) Color.WHITE else 0x66000000)
            }
            v.setTextColor(if (sel) Color.BLACK else Color.WHITE)
        }
    }

    private fun rotateWorking() {
        if (mediaKind == "gif") {
            toast("GIF tidak bisa diputar")
            return
        }
        if (mediaKind == "video") {
            toast("Putar hanya tersedia untuk foto")
            return
        }
        val bmp = workingBitmap ?: return
        try {
            val m = Matrix().apply { postRotate(90f) }
            val rotated = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
            workingBitmap = rotated
            b.ivPhotoPreview.setImageBitmap(rotated)
            b.drawView.clearAll()
            toast("Diputar 90°")
        } catch (_: Exception) {
            toast("Gagal memutar foto")
        }
    }

    private fun showStickerDialog() {
        val emojis = listOf(
            "😀", "😂", "😍", "🥰", "😎", "🤩", "😭", "😡", "👍", "👏", "🙏", "❤️",
            "🔥", "🎉", "✨", "🌟", "💯", "👀", "🙈", "🐱", "🐶", "🦁", "🍕", "☕",
            "⚽", "🏆", "🚀", "🌍", "🎵", "💡", "📌", "✅", "⭐", "💔", "🎂", "🎁"
        )
        val grid = GridLayout(this).apply {
            columnCount = 6
            setPadding(dp(12), dp(8), dp(12), dp(12))
        }
        val dialog = Dialogs.builder(this)
            .setTitle("Stiker emoji")
            .setView(grid)
            .create()
        for (e in emojis) {
            val tv = TextView(this).apply {
                text = e
                textSize = 26f
                gravity = Gravity.CENTER
                layoutParams = GridLayout.LayoutParams().apply {
                    width = dp(52); height = dp(52)
                }
                setOnClickListener {
                    mediaOverlayText += e
                    b.etOverlayText.setText(mediaOverlayText)
                    b.tvOverlayPreview.text = mediaOverlayText
                    b.tvOverlayPreview.typeface = MessageCodec.fontTypeface(fontStyle)
                    b.tvOverlayPreview.visibility = View.VISIBLE
                    dialog.dismiss()
                }
            }
            grid.addView(tv)
        }
        dialog.show()
    }

    private fun updateAudienceLabel() {
        b.tvAudienceMedia.text = if (mediaExcluded.isEmpty()) {
            "◎ Status (semua kontak)"
        } else {
            "◎ Status (${mediaExcluded.size} dikecualikan)"
        }
    }

    private fun showAudienceDialog() {
        val contacts = Store.allContacts().filter { it.phone.isNotBlank() }
        if (contacts.isEmpty()) {
            toast("Belum ada kontak")
            return
        }
        val names = contacts.map { it.name }.toTypedArray()
        val checked = BooleanArray(contacts.size) { contacts[it].phone in mediaExcluded }
        val tempExcluded = mediaExcluded.toMutableSet()
        Dialogs.builder(this)
            .setTitle("Kecualikan dari status")
            .setMultiChoiceItems(names, checked) { _, which, isChecked ->
                val phone = contacts[which].phone
                if (isChecked) tempExcluded.add(phone) else tempExcluded.remove(phone)
            }
            .setPositiveButton("OK") { _, _ ->
                mediaExcluded.clear()
                mediaExcluded.addAll(tempExcluded)
                updateAudienceLabel()
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun setupTrimHandles() {
        fun fracOf(rawX: Float): Float {
            val boxW = b.filmstripBox.width.toFloat()
            if (boxW <= 0) return 0f
            val loc = IntArray(2)
            b.filmstripBox.getLocationOnScreen(loc)
            return ((rawX - loc[0]) / boxW).coerceIn(0f, 1f)
        }
        b.handleStart.setOnTouchListener { v, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_MOVE -> {
                    val f = fracOf(ev.rawX)
                    if (videoDurationMs > 0) {
                        trimStartMs = (f * videoDurationMs).toLong()
                            .coerceIn(0L, maxOf(0L, trimEndMs - 500L))
                        positionHandles()
                        updateTrimInfo()
                        try { b.vvPreview.seekTo(trimStartMs.toInt()) } catch (_: Exception) {}
                    }
                    true
                }
                else -> v.onTouchEvent(ev)
            }
        }
        b.handleEnd.setOnTouchListener { v, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_MOVE -> {
                    val f = fracOf(ev.rawX)
                    if (videoDurationMs > 0) {
                        trimEndMs = (f * videoDurationMs).toLong()
                            .coerceIn(trimStartMs + 500L, videoDurationMs)
                        positionHandles()
                        updateTrimInfo()
                    }
                    true
                }
                else -> v.onTouchEvent(ev)
            }
        }
    }

    private fun positionHandles() {
        val boxW = b.filmstripBox.width
        if (boxW <= 0 || videoDurationMs <= 0) {
            b.filmstripBox.post { positionHandles() }
            return
        }
        val handleW = dp(26)
        val fs = trimStartMs.toFloat() / videoDurationMs.toFloat()
        val fe = trimEndMs.toFloat() / videoDurationMs.toFloat()
        b.handleStart.translationX = (boxW * fs).coerceIn(0f, boxW.toFloat())
        b.handleEnd.translationX = (boxW * fe - handleW).coerceIn(0f, boxW.toFloat())
    }

    private fun updateTrimInfo() {
        if (videoDurationMs <= 0) return
        val selSec = ((trimEndMs - trimStartMs) / 1000).coerceAtLeast(0)
        val sizeTxt = mediaFile?.let { MessageCodec.formatSize(it.length()) } ?: ""
        b.tvTrimInfo.text = "🔊 %d:%02d • %s".format(selSec / 60, selSec % 60, sizeTxt)
        b.tvTrimInfo.visibility = View.VISIBLE
    }

    private fun buildFilmstrip(file: File, durationMs: Long) {
        Thread {
            val frames = mutableListOf<Bitmap>()
            var retriever: MediaMetadataRetriever? = null
            try {
                retriever = MediaMetadataRetriever()
                retriever.setDataSource(file.absolutePath)
                val n = 14
                for (i in 0 until n) {
                    val t = if (n == 1) 0L else durationMs * i / (n - 1)
                    try {
                        val bmp = retriever.getFrameAtTime(t * 1000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                        if (bmp != null) {
                            frames.add(Bitmap.createScaledBitmap(bmp, 110, 110, true))
                            if (bmp.width > 110) bmp.recycle()
                        }
                    } catch (_: Exception) {}
                }
            } catch (_: Exception) {}
            try { retriever?.release() } catch (_: Exception) {}
            runOnUiThread {
                b.filmstripRow.removeAllViews()
                for (bmp in frames) {
                    val iv = ImageView(this).apply {
                        layoutParams = LinearLayout.LayoutParams(dp(64), dp(64))
                        scaleType = ImageView.ScaleType.CENTER_CROP
                        setImageBitmap(bmp)
                    }
                    b.filmstripRow.addView(iv)
                }
                positionHandles()
            }
        }.start()
    }

    private fun drawCenteredText(canvas: Canvas, bmp: Bitmap, text: String) {
        val paint = Paint().apply {
            color = Color.WHITE
            textAlign = Paint.Align.CENTER
            isAntiAlias = true
            typeface = MessageCodec.fontTypeface(fontStyle)
            setShadowLayer(8f, 0f, 3f, Color.BLACK)
        }
        paint.textSize = (minOf(bmp.width, bmp.height) / 9f).coerceAtLeast(28f)
        // Bungkus kata
        val words = text.split(" ")
        val lines = mutableListOf<String>()
        var line = ""
        for (w in words) {
            val trial = if (line.isEmpty()) w else "$line $w"
            if (paint.measureText(trial) > bmp.width * 0.82f && line.isNotEmpty()) {
                lines.add(line); line = w
            } else line = trial
        }
        if (line.isNotEmpty()) lines.add(line)
        val lineH = paint.textSize * 1.3f
        var y = bmp.height / 2f - (lines.size - 1) * lineH / 2f
        for (l in lines.take(6)) {
            canvas.drawText(l, bmp.width / 2f, y, paint)
            y += lineH
        }
    }

    // ---------- Video -> GIF ----------

    private fun convertCurrentVideoToGif() {
        val src = mediaFile ?: return
        val start = trimStartMs
        val end = trimEndMs
        b.tvVideoGifToggle.isEnabled = false
        b.tvVideoGifToggle.text = "⏳ Membuat GIF…"
        toast("Membuat GIF dari potongan Video…")
        Thread {
            var gif = convertVideoToGifFile(src, start, end, 440, 12, 6000)
            if (gif != null && gif.length() > 1_400_000) {
                gif.delete()
                gif = convertVideoToGifFile(src, start, end, 320, 10, 4000)
            }
            runOnUiThread {
                b.tvVideoGifToggle.isEnabled = true
                b.tvVideoGifToggle.text = "🎥 Video • GIF"
                if (gif == null || gif.length() > 1_400_000) {
                    gif?.delete()
                    toast("GIF terlalu besar — pendekkan potongan Video lalu coba lagi")
                    return@runOnUiThread
                }
                gifSourceVideo = src
                openMediaEditor(gif, "gif")
                toast("Mode GIF aktif — status akan dikirim sebagai GIF berulang")
            }
        }.start()
    }

    private fun convertVideoToGifFile(
        src: File, startMs: Long, endMs: Long, targetWidth: Int, fps: Int, maxDurMs: Long
    ): File? {
        val mmr = MediaMetadataRetriever()
        return try {
            mmr.setDataSource(src.absolutePath)
            val rotation = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            val vw = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            val vh = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            val durMeta = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            val end = when {
                endMs > startMs -> minOf(endMs, startMs + maxDurMs)
                durMeta > startMs -> minOf(durMeta, startMs + maxDurMs)
                else -> startMs + maxDurMs
            }
            val swapped = rotation == 90 || rotation == 270
            val srcW = if (swapped) vh else vw
            val srcH = if (swapped) vw else vh
            if (srcW <= 0 || srcH <= 0) return null
            val tw = targetWidth
            val th = (srcH.toFloat() * tw / srcW).toInt().coerceIn(16, 1200)
            val frames = mutableListOf<IntArray>()
            val intervalUs = 1_000_000L / fps
            var tUs = startMs * 1000L
            val endUs = end * 1000L
            while (tUs <= endUs && frames.size < 80) {
                var bmp: Bitmap? = null
                if (Build.VERSION.SDK_INT >= 30) {
                    try {
                        bmp = mmr.getScaledFrameAtTime(tUs, tw, th, MediaMetadataRetriever.OPTION_CLOSEST)
                    } catch (_: Exception) {
                        bmp = null
                    }
                }
                if (bmp == null) {
                    val raw = mmr.getFrameAtTime(tUs, MediaMetadataRetriever.OPTION_CLOSEST) ?: break
                    var oriented = raw
                    if (rotation != 0) {
                        val m = Matrix().apply { postRotate(rotation.toFloat()) }
                        oriented = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, m, true)
                        if (oriented !== raw) raw.recycle()
                    }
                    bmp = Bitmap.createScaledBitmap(oriented, tw, th, true)
                    if (bmp !== oriented) oriented.recycle()
                }
                val pixels = IntArray(tw * th)
                bmp!!.getPixels(pixels, 0, tw, 0, 0, tw, th)
                bmp.recycle()
                frames.add(GifEncoder.quantize(pixels, tw, th))
                tUs += intervalUs
            }
            if (frames.size < 2) {
                null
            } else {
                val outFile = File(MessageCodec.mediaDir(this), "status_gif_${System.currentTimeMillis()}.gif")
                val delayCs = (100.0 / fps).toInt().coerceAtLeast(2)
                outFile.outputStream().use { GifEncoder.write(it, tw, th, frames, delayCs) }
                if (outFile.length() > 0) outFile else null
            }
        } catch (_: Exception) {
            null
        } finally {
            try { mmr.release() } catch (_: Exception) {}
        }
    }

    private fun sendMediaStatus() {
        val src = mediaFile ?: return
        val caption = b.etCaptionMedia.text?.toString()?.trim().orEmpty()
        val audio = mediaAudioFile
        if (audio != null && audio.length() > 1_500_000) {
            toast("Audio terlalu besar (maks ±1,5 MB)")
            return
        }
        if (mediaKind == "gif" && src.length() > 1_400_000) {
            toast("GIF terlalu besar (maks ±1,4 MB)")
            return
        }
        val sentType = if (mediaKind == "gif") "image" else mediaKind
        Thread {
            val finalFile: File?
            if (mediaKind == "image") {
                val base = workingBitmap ?: decodeSampledFile(src.absolutePath, 1600)
                if (base == null) {
                    finalFile = compressToStatus(src)
                } else {
                    val mutable = base.copy(Bitmap.Config.ARGB_8888, true)
                    val canvas = Canvas(mutable)
                    if (b.drawView.hasStrokes()) {
                        b.drawView.applyTo(canvas, mutable.width, mutable.height)
                    }
                    if (mediaOverlayText.isNotBlank()) {
                        drawCenteredText(canvas, mutable, mediaOverlayText)
                    }
                    finalFile = compressToStatusFile(mutable)
                    mutable.recycle()
                    if (base !== workingBitmap) base.recycle()
                }
            } else {
                finalFile = src
            }
            if (finalFile == null) {
                runOnUiThread { toast("Gagal menyiapkan status") }
                return@Thread
            }
            val audioB64 = audio?.let { MessageCodec.base64File(it) } ?: ""
            val item = StatusItem(
                id = UUID.randomUUID().toString(),
                type = sentType,
                text = caption,
                path = finalFile.absolutePath,
                bgColor = selectedBg,
                fontStyle = fontStyle,
                overlayText = if (mediaKind == "video") mediaOverlayText else "",
                audioPath = audio?.absolutePath ?: "",
                excluded = mediaExcluded.toList(),
                startMs = if (mediaKind == "video") trimStartMs else 0L,
                endMs = if (mediaKind == "video") trimEndMs else 0L
            )
            Store.addStatus(item)
            ChatClient.postStatus(
                sentType, caption, selectedBg, MessageCodec.base64File(finalFile),
                fontStyle, item.overlayText, audioB64, mediaExcluded.toList(),
                item.startMs, item.endMs
            )
            runOnUiThread {
                toast("Status terkirim")
                finish()
            }
        }.start()
    }

    // ---------- Musik (mode sheet) ----------

    private fun postAudio(uri: Uri) {
        Thread {
            val f = MessageCodec.copyUriToFile(this, uri) ?: run {
                runOnUiThread { toast("Gagal membaca audio") }
                return@Thread
            }
            if (f.length() > 2_600_000) {
                runOnUiThread { toast("Audio terlalu besar (maks ±2,6 MB)") }
                return@Thread
            }
            val name = MessageCodec.displayName(this, uri)
            val item = StatusItem(UUID.randomUUID().toString(), "audio", name, f.absolutePath, selectedBg)
            Store.addStatus(item)
            ChatClient.postStatus("audio", name, selectedBg, MessageCodec.base64File(f))
            runOnUiThread {
                toast("Status musik terkirim")
                finish()
            }
        }.start()
    }

    // ---------- Suara (mode sheet) ----------

    private fun toggleRecording() {
        if (recorder == null) startRecording() else stopRecording(discard = false)
    }

    private fun startRecording() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 77)
            toast("Izinkan mikrofon untuk merekam suara status")
            return
        }
        try {
            val f = File(MessageCodec.statusDir(this), "voice_${UUID.randomUUID()}.m4a")
            @Suppress("DEPRECATION")
            val rec = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(this) else MediaRecorder()
            rec.setAudioSource(MediaRecorder.AudioSource.MIC)
            rec.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            rec.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            rec.setOutputFile(f.absolutePath)
            rec.setAudioEncodingBitRate(64000)
            rec.prepare()
            rec.start()
            recorder = rec
            recordFile = f
            recordStart = System.currentTimeMillis()
            b.btnRecord.setImageResource(R.drawable.ic_stop)
            b.tvRecordTime.text = "0:00"
            handler.post(recordTick)
            b.btnPostStatus.visibility = View.GONE
        } catch (e: Exception) {
            toast("Gagal merekam: ${e.message}")
            cleanupRecorder()
        }
    }

    private fun stopRecording(discard: Boolean) {
        val wasRecording = recorder != null
        if (wasRecording) {
            try { recorder?.stop() } catch (_: Exception) {}
        }
        cleanupRecorder()
        handler.removeCallbacks(recordTick)
        if (discard) {
            recordFile?.delete()
            recordFile = null
            b.btnPostStatus.visibility = View.GONE
            b.tvRecordTime.text = "0:00"
            b.btnRecord.setImageResource(R.drawable.ic_mic)
        } else if (wasRecording && recordFile != null) {
            b.btnRecord.setImageResource(R.drawable.ic_mic)
            b.btnPostStatus.visibility = View.VISIBLE
        }
    }

    private fun cleanupRecorder() {
        try { recorder?.release() } catch (_: Exception) {}
        recorder = null
    }

    // ---------- Kirim dari sheet (teks & suara) ----------

    private fun onPostClicked() {
        when (mode) {
            "text", "layout" -> {
                val fullVisible = b.textFullscreen.visibility == View.VISIBLE
                val text = (if (fullVisible) b.etStatusFull.text?.toString()
                else b.etStatusText.text?.toString())?.trim().orEmpty()
                if (text.isEmpty()) {
                    toast("Tulis status dulu")
                    return
                }
                val item = StatusItem(
                    UUID.randomUUID().toString(), "text", text, "", selectedBg,
                    fontStyle = fontStyle
                )
                Store.addStatus(item)
                ChatClient.postStatus("text", text, selectedBg, "", fontStyle = fontStyle)
                toast("Status terkirim")
                finish()
            }
            "voice" -> {
                val f = recordFile
                if (f == null || !f.exists() || f.length() == 0L) {
                    toast("Rekam suara dulu")
                    return
                }
                val item = StatusItem(UUID.randomUUID().toString(), "voice", "", f.absolutePath, selectedBg)
                Store.addStatus(item)
                ChatClient.postStatus("voice", "", selectedBg, MessageCodec.base64File(f))
                toast("Status suara terkirim")
                finish()
            }
        }
    }

    private inner class GalleryAdapter(private val onClick: (Uri) -> Unit) :
        RecyclerView.Adapter<GalleryAdapter.VH>() {

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val iv = ImageView(parent.context).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
            }
            val dp = parent.resources.displayMetrics.density
            iv.layoutParams = android.view.ViewGroup.MarginLayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, (110 * dp).toInt()
            ).apply { setMargins(dp.toInt(), dp.toInt(), dp.toInt(), dp.toInt()) }
            return VH(iv)
        }

        override fun getItemCount(): Int = galleryUris.size

        override fun onBindViewHolder(holder: VH, position: Int) {
            val uri = galleryUris[position]
            holder.iv.setImageBitmap(null)
            holder.iv.setOnClickListener { onClick(uri) }
            Thread {
                val bmp = loadThumb(uri)
                runOnUiThread { if (bmp != null) holder.iv.setImageBitmap(bmp) }
            }.start()
        }

        private fun loadThumb(uri: Uri): Bitmap? {
            return try {
                if (Build.VERSION.SDK_INT >= 29) {
                    contentResolver.loadThumbnail(uri, Size(240, 240), null)
                } else {
                    contentResolver.openInputStream(uri)?.use { input ->
                        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeStream(input, null, opts)
                        var s = 1
                        while (opts.outWidth / s > 240 || opts.outHeight / s > 240) s *= 2
                        contentResolver.openInputStream(uri)?.use { input2 ->
                            BitmapFactory.decodeStream(input2, null, BitmapFactory.Options().apply { inSampleSize = s })
                        }
                    }
                }
            } catch (_: Exception) {
                null
            }
        }

        inner class VH(val iv: ImageView) : RecyclerView.ViewHolder(iv)
    }
}
