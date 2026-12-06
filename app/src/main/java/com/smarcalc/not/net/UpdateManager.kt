package com.smarcalc.not.net

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.FileProvider
import com.smarcalc.not.BuildConfig
import com.smarcalc.not.data.Store
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/**
 * Auto-update: cek /api/app/latest, unduh APK sesuai ABI perangkat,
 * verifikasi MD5, lalu buka installer Android.
 */
object UpdateManager {

    private const val PREFS = "smartcalc_update"
    private const val CHECK_INTERVAL_MS = 6 * 60 * 60 * 1000L

    private val http = OkHttpClient.Builder().build()
    private val main = Handler(Looper.getMainLooper())

    data class Apk(val url: String, val md5: String)
    data class Info(val code: Int, val name: String, val notes: String, val apks: Map<String, Apk>)

    fun autoCheck(activity: Activity) {
        val prefs = activity.getSharedPreferences(PREFS, Activity.MODE_PRIVATE)
        val last = prefs.getLong("lastCheck", 0L)
        val now = System.currentTimeMillis()
        if (now - last < CHECK_INTERVAL_MS) return
        prefs.edit().putLong("lastCheck", now).apply()
        check(activity, manual = false)
    }

    fun check(activity: Activity, manual: Boolean) {
        val url = Store.serverUrl.trimEnd('/') + "/latest.json"
        val req = Request.Builder().url(url).get().build()
        http.newCall(req).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                main.post {
                    if (manual && !activity.isFinishing) {
                        Toast.makeText(activity, "Gagal memeriksa update", Toast.LENGTH_SHORT).show()
                    }
                }
            }

            override fun onResponse(call: Call, response: Response) {
                response.use {
                    val text = try {
                        it.body?.string() ?: ""
                    } catch (_: Exception) {
                        ""
                    }
                    val info = parse(text)
                    main.post {
                        if (activity.isFinishing) return@post
                        when {
                            info == null -> if (manual) {
                                Toast.makeText(activity, "Gagal memeriksa update", Toast.LENGTH_SHORT).show()
                            }
                            info.code > BuildConfig.VERSION_CODE -> prompt(activity, info)
                            manual -> Toast.makeText(activity, "Sudah versi terbaru (${BuildConfig.VERSION_NAME})", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }
        })
    }

    private fun parse(text: String): Info? {
        return try {
            val o = JSONObject(text)
            val apkObj = o.optJSONObject("apk") ?: JSONObject()
            val map = mutableMapOf<String, Apk>()
            for (abi in apkObj.keys()) {
                val a = apkObj.optJSONObject(abi) ?: continue
                val u = a.optString("url")
                if (u.isNotBlank()) map[abi] = Apk(u, a.optString("md5"))
            }
            Info(
                o.optInt("versionCode", 0),
                o.optString("versionName", ""),
                o.optString("notes", ""),
                map
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun apkForDevice(info: Info): Apk? {
        for (abi in Build.SUPPORTED_ABIS) {
            info.apks[abi]?.let { return it }
        }
        return info.apks["arm64-v8a"] ?: info.apks.values.firstOrNull()
    }

    private fun prompt(activity: Activity, info: Info) {
        val apk = apkForDevice(info) ?: return
        val notes = if (info.notes.isBlank()) "Versi ${info.name} tersedia." else info.notes
        com.smarcalc.not.util.Dialogs.builder(activity)
            .setTitle("Update tersedia · v${info.name}")
            .setMessage(notes)
            .setPositiveButton("Unduh & Pasang") { _, _ -> download(activity, info, apk) }
            .setNegativeButton("Nanti", null)
            .show()
    }

    private fun download(activity: Activity, info: Info, apk: Apk) {
        val bar = ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        val label = TextView(activity).apply {
            text = "Mengunduh 0%"
            setPadding(48, 32, 48, 8)
        }
        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            addView(label)
            addView(bar)
        }
        val dialog = com.smarcalc.not.util.Dialogs.builder(activity)
            .setTitle("Mengunduh update v${info.name}")
            .setView(box)
            .setCancelable(false)
            .setNegativeButton("Batal") { _, _ ->
                http.dispatcher.executorService.shutdown()
            }
            .create()
        dialog.show()

        val target = File(activity.cacheDir, "smartcalc-update.apk")
        if (target.exists()) target.delete()

        val req = Request.Builder().url(apk.url).get().build()
        http.newCall(req).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                main.post {
                    dialog.dismiss()
                    Toast.makeText(activity, "Unduhan gagal: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }

            override fun onResponse(call: Call, response: Response) {
                response.use { res ->
                    val body = res.body
                    if (body == null || !res.isSuccessful) {
                        main.post {
                            dialog.dismiss()
                            Toast.makeText(activity, "Unduhan gagal (HTTP ${res.code})", Toast.LENGTH_LONG).show()
                        }
                        return
                    }
                    val total = body.contentLength()
                    var downloaded = 0L
                    try {
                        body.byteStream().use { input ->
                            target.outputStream().use { out ->
                                val buf = ByteArray(64 * 1024)
                                while (true) {
                                    val n = input.read(buf)
                                    if (n <= 0) break
                                    out.write(buf, 0, n)
                                    downloaded += n
                                    if (total > 0) {
                                        val pct = (downloaded * 100 / total).toInt()
                                        main.post {
                                            bar.progress = pct
                                            label.text = "Mengunduh $pct%"
                                        }
                                    }
                                }
                            }
                        }
                    } catch (e: Exception) {
                        main.post {
                            dialog.dismiss()
                            Toast.makeText(activity, "Unduhan gagal: ${e.message}", Toast.LENGTH_LONG).show()
                        }
                        return
                    }
                    main.post {
                        dialog.dismiss()
                        if (apk.md5.isNotBlank() && !apk.md5.equals(md5(target), true)) {
                            target.delete()
                            Toast.makeText(activity, "File update rusak (MD5 tidak cocok)", Toast.LENGTH_LONG).show()
                            return@post
                        }
                        install(activity, target)
                    }
                }
            }
        })
    }

    private fun md5(file: File): String {
        val digest = MessageDigest.getInstance("MD5")
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                digest.update(buf, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun install(activity: Activity, file: File) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !activity.packageManager.canRequestPackageInstalls()
        ) {
            Toast.makeText(activity, "Izinkan 'Instal aplikasi tidak dikenal' untuk SmartCalc", Toast.LENGTH_LONG).show()
            try {
                activity.startActivity(
                    Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + activity.packageName))
                )
            } catch (_: Exception) {
            }
            return
        }
        try {
            val uri = FileProvider.getUriForFile(activity, activity.packageName + ".fileprovider", file)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            activity.startActivity(intent)
        } catch (e: Exception) {
            Toast.makeText(activity, "Tidak bisa membuka installer: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }
}
