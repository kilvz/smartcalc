package com.smarcalc.not

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Intent
import android.os.Bundle
import android.widget.TextView
import android.widget.Toast
import com.smarcalc.not.data.Store
import com.smarcalc.not.databinding.ActivityEventComposerBinding
import com.smarcalc.not.util.Dialogs
import com.smarcalc.not.util.Nav
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class EventComposerActivity : BaseActivity() {

    companion object {
        const val EXTRA_NAME = "name"
        const val EXTRA_DESC = "desc"
        const val EXTRA_TS = "ts"
        const val EXTRA_END_TS = "end_ts"
        const val EXTRA_LOCATION = "location"
        const val EXTRA_CALL_LINK = "call_link"
        const val EXTRA_REMINDER_MIN = "reminder_min"
        const val EXTRA_GUEST_PLUS = "guest_plus"
        const val EXTRA_EMOJI = "emoji"
    }

    private lateinit var b: ActivityEventComposerBinding
    private val cal: Calendar = Calendar.getInstance().apply {
        add(Calendar.DAY_OF_YEAR, 1)
        set(Calendar.HOUR_OF_DAY, 19)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
    }
    private var endCal: Calendar? = null
    private var reminderMin = 60
    private var emojiIdx = 0
    private val emojis = listOf("✉️", "🎉", "🎂", "⚽", "🎵", "🍽️")

    private val dateFmt = SimpleDateFormat("EEEE, d MMMM yyyy", Locale("id", "ID"))
    private val timeFmt = SimpleDateFormat("HH:mm", Locale("id", "ID"))
    private val reminderLabels = listOf("Tidak ada", "15 menit sebelumnya", "1 jam sebelumnya", "1 hari sebelumnya")
    private val reminderValues = listOf(0, 15, 60, 1440)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityEventComposerBinding.inflate(layoutInflater)
        setContentView(b.root)
        Store.init(this)

        b.btnBack.setOnClickListener { Nav.close(this) }
        b.tvHost.text = Store.userName.ifBlank { Store.phone }
        refreshDateLabels()

        val bannerEmoji = b.root.findViewById<TextView>(android.R.id.content) // tidak dipakai, emoji dari layout
        b.btnBannerEdit.setOnClickListener {
            emojiIdx = (emojiIdx + 1) % emojis.size
            // Ganti emoji spanduk (TextView tengah FrameLayout)
            val frame = b.btnBannerEdit.parent as? android.view.ViewGroup
            frame?.let { p ->
                for (i in 0 until p.childCount) {
                    val child = p.getChildAt(i)
                    if (child is TextView && child.id != R.id.btnBannerEdit) child.text = emojis[emojiIdx]
                }
            }
            Toast.makeText(this, "Spanduk diperbarui", Toast.LENGTH_SHORT).show()
            bannerEmoji?.text = null
        }
        b.rowDate.setOnClickListener { pickDateTime() }
        b.rowEndTime.setOnClickListener {
            if (endCal != null) {
                endCal = null
                b.rowEndTime.text = "Tambah jam selesai"
            } else {
                val base = endCal ?: cal
                TimePickerDialog(this, { _, h, m ->
                    endCal = (cal.clone() as Calendar).apply {
                        set(Calendar.HOUR_OF_DAY, h); set(Calendar.MINUTE, m)
                    }
                    b.rowEndTime.text = "Selesai ${timeFmt.format(endCal!!.time)} (ketuk untuk menghapus)"
                }, base.get(Calendar.HOUR_OF_DAY), base.get(Calendar.MINUTE), true).show()
            }
        }
        b.rowReminder.setOnClickListener {
            val cur = reminderValues.indexOf(reminderMin).let { if (it < 0) 2 else it }
            Dialogs.builder(this)
                .setTitle("Pengingat")
                .setSingleChoiceItems(reminderLabels.toTypedArray(), cur) { d, which ->
                    reminderMin = reminderValues[which]
                    b.tvReminder.text = reminderLabels[which].lowercase().replaceFirstChar { it.uppercase() }
                    d.dismiss()
                }
                .setNegativeButton("Batal", null)
                .show()
        }
        b.btnSendEvent.setOnClickListener { send() }
    }

    private fun refreshDateLabels() {
        b.tvDate.text = dateFmt.format(cal.time)
        b.tvTime.text = timeFmt.format(cal.time)
    }

    private fun pickDateTime() {
        DatePickerDialog(
            this,
            { _, y, mo, d ->
                cal.set(Calendar.YEAR, y); cal.set(Calendar.MONTH, mo); cal.set(Calendar.DAY_OF_MONTH, d)
                TimePickerDialog(this, { _, h, mi ->
                    cal.set(Calendar.HOUR_OF_DAY, h); cal.set(Calendar.MINUTE, mi)
                    refreshDateLabels()
                }, cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE), true).show()
            },
            cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)
        ).show()
    }

    private fun send() {
        val name = b.etEventName.text?.toString()?.trim().orEmpty()
        if (name.isEmpty()) {
            Toast.makeText(this, "Isi nama acara dulu", Toast.LENGTH_SHORT).show()
            return
        }
        setResult(
            RESULT_OK,
            Intent()
                .putExtra(EXTRA_NAME, name)
                .putExtra(EXTRA_DESC, b.etEventDesc.text?.toString()?.trim().orEmpty())
                .putExtra(EXTRA_TS, cal.timeInMillis)
                .putExtra(EXTRA_END_TS, endCal?.timeInMillis ?: 0L)
                .putExtra(EXTRA_LOCATION, b.etEventLoc.text?.toString()?.trim().orEmpty())
                .putExtra(EXTRA_CALL_LINK, b.swCallLink.isChecked)
                .putExtra(EXTRA_REMINDER_MIN, reminderMin)
                .putExtra(EXTRA_GUEST_PLUS, b.swGuest.isChecked)
                .putExtra(EXTRA_EMOJI, emojis[emojiIdx])
        )
        finish()
    }
}
