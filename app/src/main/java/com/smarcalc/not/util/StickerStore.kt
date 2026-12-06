package com.smarcalc.not.util

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import android.util.Base64
import java.io.File
import java.util.UUID

object StickerStore {

    private val EXT = listOf(".webp", ".png", ".jpg", ".jpeg")
    private const val MAX_SIZE = 2_000_000L

    fun dir(ctx: Context): File = File(ctx.filesDir, "stickers").apply { mkdirs() }

    fun list(ctx: Context): List<File> =
        dir(ctx).listFiles()?.filter { it.isFile }?.sortedByDescending { it.lastModified() } ?: emptyList()

    fun importUri(ctx: Context, uri: Uri): File? {
        return try {
            val f = File(dir(ctx), "${UUID.randomUUID()}.webp")
            ctx.contentResolver.openInputStream(uri)?.use { input ->
                f.outputStream().use { out -> input.copyTo(out) }
            } ?: return null
            if (f.length() <= 0L) {
                f.delete()
                null
            } else f
        } catch (_: Exception) {
            null
        }
    }

    fun saveBase64(ctx: Context, data: String): File? {
        return try {
            val bytes = Base64.decode(data, Base64.DEFAULT)
            if (bytes.isEmpty()) return null
            val f = File(dir(ctx), "${UUID.randomUUID()}.webp")
            f.writeBytes(bytes)
            f
        } catch (_: Exception) {
            null
        }
    }

    fun base64(file: File): String = Base64.encodeToString(file.readBytes(), Base64.NO_WRAP)

    fun delete(ctx: Context, path: String) {
        try {
            File(path).takeIf { it.parentFile == dir(ctx) }?.delete()
        } catch (_: Exception) {
        }
    }

    // ---------------- Impor otomatis ----------------

    /** Folder stiker WhatsApp / WhatsApp Business yang umum dipakai. */
    fun whatsappDirs(): List<File> {
        val root = Environment.getExternalStorageDirectory()
        return listOf(
            File(root, "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Stickers"),
            File(root, "WhatsApp/Media/WhatsApp Stickers"),
            File(root, "Android/media/com.whatsapp.w4b/WhatsApp Business/Media/WhatsApp Stickers"),
            File(root, "WhatsApp Business/Media/WhatsApp Stickers")
        )
    }

    /** Scan folder WhatsApp yang bisa diakses langsung (butuh izin baca media). */
    fun scanWhatsApp(ctx: Context): Int {
        var count = 0
        val sizes = existingSizes(ctx)
        for (dir in whatsappDirs()) {
            val files = try {
                dir.listFiles()
            } catch (_: Exception) {
                null
            } ?: continue
            for (f in files) {
                if (!f.isFile) continue
                val name = f.name.lowercase()
                if (EXT.none { name.endsWith(it) }) continue
                val len = try {
                    f.length()
                } catch (_: Exception) {
                    0L
                }
                if (len <= 0L || len > MAX_SIZE) continue
                if (!sizes.add(len)) continue // sudah pernah diimpor (dedupe ukuran)
                val ok = try {
                    dir(ctx).resolve("${UUID.randomUUID()}.webp").also { out ->
                        f.inputStream().use { input -> out.outputStream().use { input.copyTo(it) } }
                    }
                } catch (_: Exception) {
                    null
                }
                if (ok != null) count++
            }
        }
        return count
    }

    /** Impor semua gambar di dalam folder yang dipilih (SAF), termasuk subfolder. */
    fun importTree(ctx: Context, treeUri: Uri): Int {
        var count = 0
        val sizes = existingSizes(ctx)
        val stack = ArrayDeque<Uri>()
        try {
            val docId = DocumentsContract.getTreeDocumentId(treeUri)
            stack.add(DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId))
        } catch (_: Exception) {
            return 0
        }
        while (stack.isNotEmpty()) {
            val children = stack.removeFirst()
            val cursor = try {
                ctx.contentResolver.query(
                    children,
                    arrayOf(
                        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                        DocumentsContract.Document.COLUMN_MIME_TYPE,
                        DocumentsContract.Document.COLUMN_SIZE
                    ),
                    null, null, null
                )
            } catch (_: Exception) {
                null
            } ?: continue
            cursor.use { c ->
                while (c.moveToNext()) {
                    val id = c.getString(0)
                    val name = (c.getString(1) ?: "").lowercase()
                    val mime = c.getString(2) ?: ""
                    val size = c.getLong(3)
                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                        stack.add(DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, id))
                        continue
                    }
                    if (EXT.none { name.endsWith(it) }) continue
                    if (size <= 0L || size > MAX_SIZE) continue
                    if (!sizes.add(size)) continue
                    val ok = importUri(ctx, DocumentsContract.buildDocumentUriUsingTree(treeUri, id))
                    if (ok != null) count++
                }
            }
        }
        return count
    }

    private fun existingSizes(ctx: Context): MutableSet<Long> {
        val set = mutableSetOf<Long>()
        for (f in dir(ctx).listFiles() ?: emptyArray()) {
            if (f.isFile) set.add(f.length())
        }
        return set
    }
}
