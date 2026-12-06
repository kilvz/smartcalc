package com.smarcalc.not.util

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * Encode/decode payload pesan non-teks.
 * - sticker/image/doc/audio: file lokal, dikirim sebagai base64 di field `data`.
 * - poll/event/location/contact/call: `data` berisi JSON string, disimpan apa adanya di mediaPath.
 */
object MessageCodec {

    fun mediaDir(ctx: Context): File = File(ctx.filesDir, "media").apply { mkdirs() }
    fun statusDir(ctx: Context): File = File(ctx.filesDir, "status").apply { mkdirs() }

    val FILE_TYPES = setOf("sticker", "image", "doc", "audio", "video")
    val JSON_TYPES = setOf("poll", "event", "location", "contact", "call")

    fun guessExt(bytes: ByteArray, fallback: String = "bin"): String {
        if (bytes.size >= 3 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte()) return "jpg"
        if (bytes.size >= 8 && bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte()) return "png"
        if (bytes.size >= 6 && bytes[0] == 0x47.toByte() && bytes[1] == 0x49.toByte()) return "gif"
        if (bytes.size >= 12 && bytes[4] == 0x66.toByte() && bytes[5] == 0x74.toByte()) return "mp4"
        if (bytes.size >= 4 && bytes[0] == 0x25.toByte() && bytes[1] == 0x50.toByte()) return "pdf"
        if (bytes.size >= 4 && bytes[0] == 0x52.toByte() && bytes[1] == 0x49.toByte()) return "webp"
        // ID3 / frame MP3 / AAC ADTS
        if (bytes.size >= 3 && bytes[0] == 0x49.toByte()) return "mp3"
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && (bytes[1].toInt() and 0xF6) == 0xF0) return "aac"
        return fallback
    }

    /** Simpan base64 dari server menjadi file lokal. Return path atau "" bila gagal. */
    fun saveBase64(ctx: Context, data: String, dir: File = mediaDir(ctx)): String {
        if (data.isBlank()) return ""
        return try {
            val bytes = Base64.decode(data, Base64.DEFAULT)
            if (bytes.isEmpty()) return ""
            val ext = guessExt(bytes, "bin")
            val f = File(dir, "${UUID.randomUUID()}.$ext")
            f.writeBytes(bytes)
            f.absolutePath
        } catch (_: Exception) {
            ""
        }
    }

    /** mediaPath untuk pesan masuk sesuai tipenya. */
    fun decodeIncoming(ctx: Context, type: String, data: String): String = when (type) {
        in FILE_TYPES -> if (type == "sticker") {
            StickerStore.saveBase64(ctx, data)?.absolutePath ?: ""
        } else saveBase64(ctx, data)
        in JSON_TYPES -> data
        else -> ""
    }

    fun base64File(file: File): String = try {
        Base64.encodeToString(file.readBytes(), Base64.NO_WRAP)
    } catch (_: Exception) {
        ""
    }

    fun base64Uri(ctx: Context, uri: Uri): String {
        return try {
            val bytes = ctx.contentResolver.openInputStream(uri)?.readBytes() ?: return ""
            Base64.encodeToString(bytes, Base64.NO_WRAP)
        } catch (_: Exception) {
            ""
        }
    }

    /** Salin Uri (galeri/kamera/dokumen) ke folder media lokal. Return File atau null. */
    fun copyUriToFile(ctx: Context, uri: Uri, extHint: String = ""): File? {
        return try {
            val name = displayName(ctx, uri)
            val extFromName = name.substringAfterLast('.', "").lowercase().takeIf { it.isNotBlank() }
            val mime = ctx.contentResolver.getType(uri) ?: ""
            val bytes = ctx.contentResolver.openInputStream(uri)?.readBytes() ?: return null
            if (bytes.isEmpty()) return null
            val ext = extFromName ?: guessExt(bytes, extHint.ifBlank { mime.substringAfter('/', "bin") })
            val base = name.substringBeforeLast('.', "file").replace(Regex("[^A-Za-z0-9 _-]"), "_").take(40)
            val f = File(mediaDir(ctx), "${base}_${UUID.randomUUID().toString().take(6)}.$ext")
            f.writeBytes(bytes)
            f
        } catch (_: Exception) {
            null
        }
    }

    fun displayName(ctx: Context, uri: Uri): String {
        try {
            ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val n = c.getString(0)
                    if (!n.isNullOrBlank()) return n
                }
            }
        } catch (_: Exception) {
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "file"
    }

    fun formatSize(bytes: Long): String = when {
        bytes <= 0 -> "0 B"
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> String.format("%.1f KB", bytes / 1024.0)
        else -> String.format("%.1f MB", bytes / (1024.0 * 1024.0))
    }

    fun fontTypeface(style: Int): android.graphics.Typeface = when (style) {
        1 -> android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD)
        2 -> android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.ITALIC)
        3 -> android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD_ITALIC)
        4 -> android.graphics.Typeface.SERIF
        5 -> android.graphics.Typeface.create(android.graphics.Typeface.SERIF, android.graphics.Typeface.BOLD)
        6 -> android.graphics.Typeface.MONOSPACE
        else -> android.graphics.Typeface.DEFAULT
    }

    /** Simpan media masuk ke galeri publik (Pictures/Movies/Music SmartCalc) bila diizinkan. */
    fun saveToPublicGallery(ctx: Context, file: File, type: String) {
        try {
            if (!file.exists()) return
            val ext = file.extension.lowercase()
            val isVideo = type == "doc" && ext in setOf("mp4", "mkv", "webm", "3gp", "mov", "avi")
            val isAudio = type == "audio"
            val mime = android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
                ?: when {
                    isVideo -> "video/mp4"
                    isAudio -> "audio/mp4"
                    else -> "image/jpeg"
                }
            if (android.os.Build.VERSION.SDK_INT >= 29) {
                val collection = when {
                    isVideo -> android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                    isAudio -> android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
                    else -> android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                }
                val relPath = when {
                    isVideo -> "Movies/SmartCalc"
                    isAudio -> "Music/SmartCalc"
                    else -> "Pictures/SmartCalc"
                }
                val values = android.content.ContentValues().apply {
                    put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, file.name)
                    put(android.provider.MediaStore.MediaColumns.MIME_TYPE, mime)
                    put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, relPath)
                    put(android.provider.MediaStore.MediaColumns.IS_PENDING, 1)
                }
                val uri = ctx.contentResolver.insert(collection, values) ?: return
                ctx.contentResolver.openOutputStream(uri)?.use { out -> file.inputStream().use { it.copyTo(out) } }
                val done = android.content.ContentValues().apply {
                    put(android.provider.MediaStore.MediaColumns.IS_PENDING, 0)
                }
                ctx.contentResolver.update(uri, done, null, null)
            } else {
                val kind = when {
                    isVideo -> android.os.Environment.DIRECTORY_MOVIES
                    isAudio -> android.os.Environment.DIRECTORY_MUSIC
                    else -> android.os.Environment.DIRECTORY_PICTURES
                }
                val dir = File(android.os.Environment.getExternalStoragePublicDirectory(kind), "SmartCalc").apply { mkdirs() }
                file.copyTo(File(dir, file.name), overwrite = true)
            }
        } catch (_: Exception) {}
    }

    fun jsonOrNull(s: String): JSONObject? = try {
        if (s.isBlank()) null else JSONObject(s)
    } catch (_: Exception) {
        null
    }

    /** Label singkat untuk preview balasan & daftar chat. */
    fun previewLabel(type: String, text: String): String = when (type) {
        "sticker" -> "Stiker"
        "image" -> if (text.isNotBlank()) "📷 $text" else "📷 Foto"
        "doc" -> "📄 ${text.ifBlank { "Dokumen" }}"
        "audio" -> "🎵 ${text.ifBlank { "Audio" }}"
        "video" -> "🎥 ${text.ifBlank { "Video" }}"
        "location" -> "📍 ${text.ifBlank { "Lokasi" }}"
        "contact" -> "👤 ${text.ifBlank { "Kontak" }}"
        "poll" -> "📊 ${text.ifBlank { "Polling" }}"
        "event" -> "📅 ${text.ifBlank { "Acara" }}"
        "call" -> text.ifBlank { "Panggilan" }
        else -> text.replace("\n", " ").take(120)
    }
}
