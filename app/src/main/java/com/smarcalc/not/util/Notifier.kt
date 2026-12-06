package com.smarcalc.not.util

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.media.AudioAttributes
import android.media.RingtoneManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.smarcalc.not.CalculatorActivity
import com.smarcalc.not.R
import com.smarcalc.not.TriviaWorker
import com.smarcalc.not.data.Store
import java.util.concurrent.TimeUnit

/**
 * Notifikasi sistem Android bergaya "Random Math Trivia" (seperti notifikasi WhatsApp):
 * - berkala per jam berisi fakta matematika dari internet,
 * - berkode (P. R. = 1 / M. C. R. = 1) saat ada pesan/miscall masuk.
 * Ketuk notifikasi membuka kalkulator.
 */
object Notifier {

    private const val CHANNEL = "smartcalc_v2"
    private const val TRIVIA_ID = 4242

    fun ensureChannel(ctx: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
            try {
                if (nm.getNotificationChannel("smartcalc") != null) {
                    nm.deleteNotificationChannel("smartcalc")
                }
            } catch (_: Exception) {
            }
            if (nm.getNotificationChannel(CHANNEL) == null) {
                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                val ch = NotificationChannel(CHANNEL, "SmartCalc", NotificationManager.IMPORTANCE_DEFAULT)
                ch.description = "Trivia matematika dan info chat"
                ch.setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION), attrs)
                ch.enableVibration(true)
                ch.vibrationPattern = longArrayOf(0, 250, 100, 250)
                nm.createNotificationChannel(ch)
            }
        }
    }

    fun canPost(ctx: Context): Boolean {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        return NotificationManagerCompat.from(ctx).areNotificationsEnabled()
    }

    fun schedulePeriodic(ctx: Context) {
        val req = PeriodicWorkRequestBuilder<TriviaWorker>(1, TimeUnit.HOURS)
            .setConstraints(
                Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
            )
            .build()
        try {
            WorkManager.getInstance(ctx)
                .enqueueUniquePeriodicWork("smartcalc_trivia", ExistingPeriodicWorkPolicy.KEEP, req)
        } catch (_: Exception) {
        }
    }

    fun runNow(ctx: Context) {
        val req = OneTimeWorkRequestBuilder<TriviaWorker>()
            .setConstraints(
                Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
            )
            .build()
        try {
            WorkManager.getInstance(ctx)
                .enqueueUniqueWork("smartcalc_trivia_now", ExistingWorkPolicy.REPLACE, req)
        } catch (_: Exception) {
        }
    }

    fun postTrivia(ctx: Context, fact: String) {
        post(ctx, fact, TRIVIA_ID)
    }

    fun postCoded(ctx: Context, body: String, key: String, missed: Boolean = false) {
        if (Store.isMutedFor(key)) return
        val base = if (missed) 2000 else 1000
        post(ctx, body, base + (key.hashCode() and 0x3FFF))
    }

    fun postCallCover(ctx: Context, key: String) {
        val facts = Trivia.BUILTIN
        val fact = facts[kotlin.random.Random.nextInt(facts.size)]
        post(ctx, fact, 3000 + (key.hashCode() and 0x3FFF), silent = true)
    }

    private fun post(ctx: Context, body: String, id: Int, silent: Boolean = false) {
        if (!canPost(ctx)) return
        ensureChannel(ctx)
        val open = Intent(ctx, CalculatorActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            ctx, id, open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_notif_calc)
            .setContentTitle("Random Math Trivia")
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setAutoCancel(true)
            .setContentIntent(pi)
        if (silent) {
            builder.setSilent(true)
        } else {
            builder.setDefaults(
                NotificationCompat.DEFAULT_SOUND or NotificationCompat.DEFAULT_VIBRATE
            )
        }
        val notif = builder.build()
        try {
            NotificationManagerCompat.from(ctx).notify(id, notif)
        } catch (_: Exception) {
        }
    }
}
