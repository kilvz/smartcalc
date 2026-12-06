package com.smarcalc.not.util

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

object Fmt {

    private fun en(): Boolean {
        val tag = try { androidx.appcompat.app.AppCompatDelegate.getApplicationLocales().get(0)?.language } catch (_: Exception) { null }
        if (tag == "en") return true
        if (tag == "id" || tag == "in") return false
        return Locale.getDefault().language == "en"
    }

    private val hm = SimpleDateFormat("HH:mm", Locale.getDefault())
    private val dm = SimpleDateFormat("dd/MM", Locale.getDefault())

    fun time(ts: Long): String {
        if (ts <= 0) return ""
        val now = Calendar.getInstance()
        val then = Calendar.getInstance().apply { timeInMillis = ts }
        val sameDay = now.get(Calendar.YEAR) == then.get(Calendar.YEAR) &&
            now.get(Calendar.DAY_OF_YEAR) == then.get(Calendar.DAY_OF_YEAR)
        return if (sameDay) hm.format(Date(ts)) else dm.format(Date(ts))
    }

    fun chatTime(ts: Long): String {
        if (ts <= 0) return ""
        return hm.format(Date(ts))
    }

    private val dayKeyFmt = SimpleDateFormat("yyyyMMdd", Locale.US)
    private val dayLabelFmt get() = SimpleDateFormat("d MMMM yyyy", Locale.getDefault())

    fun dayKey(ts: Long): String = dayKeyFmt.format(Date(ts))

    fun dayLabel(ts: Long): String {
        val now = Calendar.getInstance()
        val then = Calendar.getInstance().apply { timeInMillis = ts }
        val sameYear = now.get(Calendar.YEAR) == then.get(Calendar.YEAR)
        val dayDiff = now.get(Calendar.DAY_OF_YEAR) - then.get(Calendar.DAY_OF_YEAR)
        return when {
            sameYear && dayDiff == 0 -> if (en()) "Today" else "Hari ini"
            sameYear && dayDiff == 1 -> if (en()) "Yesterday" else "Kemarin"
            else -> dayLabelFmt.format(Date(ts))
        }
    }

    /** Label box tanggal sticky di atas chat: Hari ini / Kemarin / nama hari / tanggal penuh. */
    fun stickyLabel(ts: Long): String {
        if (ts <= 0) return ""
        val startOfDay = { t: Long ->
            val c = Calendar.getInstance().apply {
                timeInMillis = t
                set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            }
            c.timeInMillis
        }
        val diffDays = ((startOfDay(System.currentTimeMillis()) - startOfDay(ts)) / 86_400_000L).toInt()
        return when {
            diffDays <= 0 -> if (en()) "Today" else "Hari ini"
            diffDays == 1 -> if (en()) "Yesterday" else "Kemarin"
            diffDays in 2..6 -> SimpleDateFormat("EEEE", Locale.getDefault()).format(Date(ts))
            else -> dayLabel(ts)
        }
    }

    fun isToday(ts: Long): Boolean =
        dayKey(ts) == dayKey(System.currentTimeMillis())

    fun recentTime(ts: Long): String {
        if (ts <= 0) return ""
        val diffSec = (System.currentTimeMillis() - ts) / 1000
        if (diffSec < 60) return if (en()) "Just now" else "Baru saja"
        if (diffSec < 3600) return if (en()) "${diffSec / 60} min ago" else "${diffSec / 60} menit lalu"
        return callTime(ts)
    }

    fun callTime(ts: Long): String {
        if (ts <= 0) return ""
        val hm = chatTime(ts)
        val now = Calendar.getInstance()
        val then = Calendar.getInstance().apply { timeInMillis = ts }
        fun sameDay(a: Calendar, b: Calendar) =
            a.get(Calendar.YEAR) == b.get(Calendar.YEAR) &&
                a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)
        if (sameDay(now, then)) return if (en()) "Today, $hm" else "Hari ini, $hm"
        val yesterday = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
        if (sameDay(yesterday, then)) return if (en()) "Yesterday, $hm" else "Kemarin, $hm"
        return dm.format(Date(ts)) + ", " + hm
    }

    fun initialsOf(name: String): String {
        val t = name.trim()
        if (t.isEmpty()) return "?"
        if (t.all { it.isDigit() }) return t.takeLast(4)
        val parts = t.split(Regex("\\s+")).take(3)
        return parts.joinToString(". ") { it.first().uppercaseChar().toString() } + "."
    }

    fun initial(name: String): String {
        val c = name.trim().firstOrNull() ?: '?'
        if (c.isDigit()) return "S"
        return c.uppercaseChar().toString()
    }
}
