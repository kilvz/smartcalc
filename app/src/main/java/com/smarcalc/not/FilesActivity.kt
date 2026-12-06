package com.smarcalc.not

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.PopupMenu
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.smarcalc.not.databinding.ActivityFilesBinding
import com.smarcalc.not.util.MessageCodec
import com.smarcalc.not.util.Nav
import java.io.File

class FilesActivity : BaseActivity() {

    companion object {
        const val EXTRA_URI = "uri"
        const val EXTRA_KIND = "kind" // image | doc | audio
        const val EXTRA_NAME = "name"
    }

    private lateinit var b: ActivityFilesBinding
    private var pendingPhoto: File? = null

    private val pickDoc = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) finishWith(uri, "doc")
    }
    private val pickGallery = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        val uri = uris.firstOrNull() ?: return@registerForActivityResult
        val mime = contentResolver.getType(uri) ?: ""
        finishWith(uri, if (mime.startsWith("video")) "video" else "image")
    }
    private val pickAudio = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) finishWith(uri, "audio")
    }
    private val takePicture = registerForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        b.progress.visibility = View.GONE
        if (ok) {
            val f = pendingPhoto
            if (f != null && f.exists() && f.length() > 0) {
                val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", f)
                finishWith(uri, "image")
            } else {
                Toast.makeText(this, "Foto tidak tersimpan", Toast.LENGTH_SHORT).show()
            }
        }
    }
    private val camPerm = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) launchCamera() else Toast.makeText(this, "Izin kamera ditolak", Toast.LENGTH_SHORT).show()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityFilesBinding.inflate(layoutInflater)
        setContentView(b.root)

        b.btnBack.setOnClickListener { Nav.close(this) }
        b.btnFilesSort.setOnClickListener { v ->
            val popup = PopupMenu(this, v)
            popup.menu.add(0, 1, 0, "Nama")
            popup.menu.add(0, 2, 1, "Tanggal")
            popup.menu.add(0, 3, 2, "Ukuran")
            popup.setOnMenuItemClickListener {
                Toast.makeText(this, "Diurutkan: ${it.title}", Toast.LENGTH_SHORT).show()
                true
            }
            popup.show()
        }
        b.rowBrowseDocs.setOnClickListener {
            pickDoc.launch(arrayOf("*/*"))
        }
        b.rowGallery.setOnClickListener {
            pickGallery.launch(arrayOf("image/*", "video/*"))
        }
        b.rowAudio.setOnClickListener {
            pickAudio.launch(arrayOf("audio/*"))
        }
        b.rowScan.setOnClickListener {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                launchCamera()
            } else {
                camPerm.launch(Manifest.permission.CAMERA)
            }
        }
    }

    private fun launchCamera() {
        try {
            val f = File(MessageCodec.mediaDir(this), "scan_${System.currentTimeMillis()}.jpg")
            pendingPhoto = f
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", f)
            b.progress.visibility = View.VISIBLE
            takePicture.launch(uri)
        } catch (e: Exception) {
            b.progress.visibility = View.GONE
            Toast.makeText(this, "Kamera tidak tersedia: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun finishWith(uri: Uri, kind: String) {
        val name = MessageCodec.displayName(this, uri)
        setResult(
            RESULT_OK,
            Intent()
                .putExtra(EXTRA_URI, uri.toString())
                .putExtra(EXTRA_KIND, kind)
                .putExtra(EXTRA_NAME, name)
        )
        finish()
    }
}
