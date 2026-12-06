package com.smarcalc.not.util

import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.widget.EditText
import android.widget.ImageView
import android.widget.Spinner
import android.widget.TextView
import android.widget.ArrayAdapter
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.floatingactionbutton.FloatingActionButton
import com.smarcalc.not.R
import com.smarcalc.not.data.ChatTheme
import com.smarcalc.not.data.Store

object Ui {

    fun applyChat(activity: Activity, root: View) {
        val t = Store.theme
        activity.window.statusBarColor = t.header
        activity.window.navigationBarColor = t.chatBg
        root.setBackgroundColor(t.chatBg)

        root.findViewById<View>(R.id.header)?.setBackgroundColor(t.header)
        root.findViewById<View>(R.id.inputBar)?.setBackgroundColor(t.inputBar)
        root.findViewById<View>(R.id.inputPill)?.backgroundTintList = ColorStateList.valueOf(t.inputBg)
        root.findViewById<View>(R.id.navBar)?.setBackgroundColor(t.header)
        root.findViewById<View>(R.id.pickerPanel)?.setBackgroundColor(if (t.dark) t.inputBar else Color.WHITE)
        root.findViewById<View>(R.id.recycler)?.setBackgroundColor(t.chatBg)
        val customWall = Store.wallpaperPath.takeIf { it.isNotBlank() && java.io.File(it).exists() }
        if (customWall != null) {
            try {
                val bmp = android.graphics.BitmapFactory.decodeFile(customWall)
                if (bmp != null) {
                    val tile = android.graphics.drawable.BitmapDrawable(activity.resources, bmp).apply {
                        setTileModeXY(android.graphics.Shader.TileMode.REPEAT, android.graphics.Shader.TileMode.REPEAT)
                        gravity = android.view.Gravity.CENTER
                    }
                    root.findViewById<View>(R.id.recycler)?.background =
                        android.graphics.drawable.LayerDrawable(
                            arrayOf(android.graphics.drawable.ColorDrawable(t.chatBg), tile)
                        )
                }
            } catch (_: Exception) {}
        } else if (root.findViewById<View>(R.id.pickerPanel) != null && t.dark) {
            root.findViewById<View>(R.id.recycler)?.background = wallpaper(activity, t.chatBg)
        }
        root.findViewById<View>(R.id.tvEmpty)?.let {
            (it as TextView).setTextColor(t.textSecondary)
        }
        root.findViewById<View>(R.id.etMessage)?.let {
            it as EditText
            it.setBackgroundColor(t.inputBg)
            it.setTextColor(t.inputText)
            it.setHintTextColor(t.textSecondary)
        }
        root.findViewById<View>(R.id.fab)?.let {
            (it as? FloatingActionButton)?.backgroundTintList = ColorStateList.valueOf(t.accent)
        }
        root.findViewById<View>(R.id.btnTabEmoji)?.let { (it as TextView).setTextColor(t.textPrimary) }
        root.findViewById<View>(R.id.btnTabSticker)?.let { (it as TextView).setTextColor(t.textSecondary) }

        // Semua input & spinner mengikuti tema.
        walk(root) { v ->
            when (v) {
                is EditText -> if (v.id != R.id.etMessage) {
                    v.backgroundTintList = ColorStateList.valueOf(t.inputBg)
                    v.setTextColor(t.inputText)
                    v.setHintTextColor(t.textSecondary)
                }
                is Spinner -> v.backgroundTintList = ColorStateList.valueOf(t.inputBg)
                is TextView -> when (v.tag) {
                    "sec" -> v.setTextColor(if (t.dark) 0xFF25D366.toInt() else t.accent)
                    "sub" -> v.setTextColor(t.textSecondary)
                }
            }
        }
    }

    private fun walk(v: View, fn: (View) -> Unit) {
        fn(v)
        if (v is android.view.ViewGroup) {
            for (i in 0 until v.childCount) walk(v.getChildAt(i), fn)
        }
    }

    /** Spinner dengan teks & latar yang mengikuti tema (bukan putih). */
    fun spinnerAdapter(activity: Activity, items: List<String>): ArrayAdapter<String> {
        return object : ArrayAdapter<String>(activity, R.layout.item_spinner, items) {
            override fun getView(position: Int, convertView: View?, parent: android.view.ViewGroup): View {
                val v = super.getView(position, convertView, parent) as TextView
                v.setTextColor(Store.theme.inputText)
                v.setBackgroundColor(Color.TRANSPARENT)
                return v
            }

            override fun getDropDownView(position: Int, convertView: View?, parent: android.view.ViewGroup): View {
                val v = super.getDropDownView(position, convertView, parent) as TextView
                v.setTextColor(Store.theme.inputText)
                v.setBackgroundColor(Store.theme.inputBg)
                return v
            }
        }
    }

    private fun wallpaper(ctx: android.content.Context, bg: Int): android.graphics.drawable.Drawable {
        val bmp = android.graphics.BitmapFactory.decodeResource(ctx.resources, R.drawable.chat_wallpaper)
        val tile = android.graphics.drawable.BitmapDrawable(ctx.resources, bmp).apply {
            setTileModeXY(android.graphics.Shader.TileMode.REPEAT, android.graphics.Shader.TileMode.REPEAT)
        }
        return android.graphics.drawable.LayerDrawable(
            arrayOf(android.graphics.drawable.ColorDrawable(bg), tile)
        )
    }

    fun bubble(theme: ChatTheme, fromMe: Boolean, firstInGroup: Boolean = true): GradientDrawable {
        val d = GradientDrawable()
        d.shape = GradientDrawable.RECTANGLE
        d.setColor(if (fromMe) theme.bubbleOut else theme.bubbleIn)
        // Sudut luar-atas kecil pada pesan pertama grup memberi kesan ekor bubble WhatsApp.
        d.cornerRadii = when {
            fromMe && firstInGroup -> floatArrayOf(14f, 14f, 4f, 4f, 14f, 14f, 14f, 14f)
            !fromMe && firstInGroup -> floatArrayOf(4f, 4f, 14f, 14f, 14f, 14f, 14f, 14f)
            else -> floatArrayOf(14f, 14f, 14f, 14f, 14f, 14f, 14f, 14f)
        }
        return d
    }

    fun bubbleText(theme: ChatTheme): Int =
        if (theme.dark) 0xFFE9EDEF.toInt() else theme.textPrimary

    fun bubbleTime(theme: ChatTheme): Int =
        if (theme.dark) 0xFF8696A0.toInt() else theme.textSecondary

    private val avatarCache = mutableMapOf<String, android.graphics.drawable.Drawable>()

    /** Drawable avatar lingkaran dari file foto (cache), atau null bila tidak ada foto. */
    fun avatarDrawable(ctx: android.content.Context, photoPath: String): android.graphics.drawable.Drawable? {
        if (photoPath.isBlank()) return null
        val key = photoPath + "_" + java.io.File(photoPath).lastModified()
        avatarCache[key]?.let { return it }
        return try {
            val bmp = android.graphics.BitmapFactory.decodeFile(photoPath) ?: return null
            val size = minOf(bmp.width, bmp.height)
            val x = (bmp.width - size) / 2
            val y = (bmp.height - size) / 2
            val cropped = android.graphics.Bitmap.createBitmap(bmp, x, y, size, size)
            val out = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(out)
            val clip = android.graphics.Paint().apply { isAntiAlias = true }
            canvas.drawCircle(size / 2f, size / 2f, size / 2f, clip)
            val xfer = android.graphics.Paint().apply {
                xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.SRC_IN)
                isAntiAlias = true
            }
            canvas.drawBitmap(cropped, 0f, 0f, xfer)
            val d = android.graphics.drawable.BitmapDrawable(ctx.resources, out)
            avatarCache[key] = d
            d
        } catch (_: Exception) {
            null
        }
    }

    fun loadSticker(iv: ImageView, path: String) {
        val ctx = iv.context
        val f = java.io.File(path)
        if (!f.exists()) {
            iv.setImageDrawable(null)
            return
        }
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            try {
                val src = android.graphics.ImageDecoder.createSource(f)
                val drawable = android.graphics.ImageDecoder.decodeDrawable(src)
                iv.setImageDrawable(drawable)
                if (drawable is android.graphics.drawable.AnimatedImageDrawable) {
                    drawable.repeatCount = android.graphics.drawable.AnimatedImageDrawable.REPEAT_INFINITE
                    drawable.start()
                }
                return
            } catch (_: Exception) {
            }
        }
        try {
            iv.setImageBitmap(android.graphics.BitmapFactory.decodeFile(f.absolutePath))
        } catch (_: Exception) {
            iv.setImageDrawable(null)
        }
    }
}
