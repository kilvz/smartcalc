package com.smarcalc.not.net

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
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
import android.util.Log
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
 * Auto-update: cek latest.json tiap 6 jam, unduh APK sesuai ABI perangkat
 * secara otomatis di latar belakang, verifikasi MD5, simpan sebagai
 * "siap dipasang", lalu user memasangnya sekali ketuk dari kalkulator/chat.
 */
object UpdateManager {

    private const val PREFS = "smartcalc_update"
    private const val CHECK_INTERVAL_MS = 6 * 60 * 60 * 1000L

    private val http = OkHttpClient.Builder().build()
    private val main = Handler(Looper.getMainLooper())

    data class Apk(val url: String, val md5: String)
    data class Info(val code: Int, val name: String, val notes: String, val apks: Map<String, Apk>)
    data class ReadyUpdate(val info: Info, val apk: Apk, val file: File)

    fun autoCheck(activity: Activity) {
        autoCheck(activity, null)
    }

    /**
     * Cek berkala (6 jam). Jika sudah ada update terunduh, langsung panggil
     * onReady. Jika ada versi baru, unduh otomatis tanpa dialog, lalu onReady.
     */
    fun autoCheck(activity: Activity, onReady: ((ReadyUpdate) -> Unit)?) {
        val ready = readyUpdate(activity)
        if (ready != null) {
            if (onReady != null) main.post { onReady(ready) }
            return
        }
        val prefs = activity.getSharedPreferences(PREFS, Activity.MODE_PRIVATE)
        val last = prefs.getLong("lastCheck", 0L)
        val now = System.currentTimeMillis()
        if (now - last < CHECK_INTERVAL_MS) return
        prefs.edit().putLong("lastCheck", now).apply()
        fetchLatest { info ->
            if (activity.isFinishing || info == null || info.code <= BuildConfig.VERSION_CODE) {
                return@fetchLatest
            }
            val apk = apkForDevice(info) ?: return@fetchLatest
            downloadFile(activity, info, apk, showDialog = false,
                onDone = { file ->
                    if (!activity.isFinishing && onReady != null) {
                        onReady(ReadyUpdate(info, apk, file))
                    }
                },
                onError = { })
        }
    }

    fun readyUpdate(ctx: Context): ReadyUpdate? {
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val code = prefs.getInt("ready_code", 0)
        if (code <= BuildConfig.VERSION_CODE) return null
        val path = prefs.getString("ready_path", null) ?: return null
        val file = File(path)
        if (!file.exists()) return null
        val storedMd5 = prefs.getString("ready_md5", "") ?: ""
        if (storedMd5.isNotBlank() && !storedMd5.equals(md5(file), true)) {
            clearReady(ctx)
            return null
        }
        val name = prefs.getString("ready_name", code.toString()) ?: code.toString()
        val info = Info(code, name, "", emptyMap())
        return ReadyUpdate(info, Apk(path, storedMd5), file)
    }

    private fun saveReady(ctx: Context, info: Info, apk: Apk, file: File) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putInt("ready_code", info.code)
            .putString("ready_name", info.name)
            .putString("ready_path", file.absolutePath)
            .putString("ready_md5", apk.md5)
            .apply()
    }

    private fun clearReady(ctx: Context) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .remove("ready_code")
            .remove("ready_name")
            .remove("ready_path")
            .remove("ready_md5")
            .apply()
    }

    fun installReady(activity: Activity, ready: ReadyUpdate) {
        install(activity, ready.file)
    }

    fun check(activity: Activity, manual: Boolean) {
        fetchLatest { info ->
            if (activity.isFinishing) return@fetchLatest
            when {
                info == null -> if (manual) {
                    Toast.makeText(activity, "Gagal memeriksa update", Toast.LENGTH_SHORT).show()
                }
                info.code > BuildConfig.VERSION_CODE -> {
                    val ready = readyUpdate(activity)
                    if (ready != null && ready.info.code == info.code) {
                        promptInstall(activity, info, ready)
                    } else {
                        prompt(activity, info)
                    }
                }
                manual -> Toast.makeText(
                    activity,
                    "Sudah versi terbaru (${BuildConfig.VERSION_NAME})",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    private fun fetchLatest(onResult: (Info?) -> Unit) {
        val url = Store.serverUrl.trimEnd('/') + "/latest.json"
        val req = Request.Builder().url(url).get().build()
        http.newCall(req).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                main.post { onResult(null) }
            }

            override fun onResponse(call: Call, response: Response) {
                response.use {
                    val text = try {
                        it.body?.string() ?: ""
                    } catch (_: Exception) {
                        ""
                    }
                    val info = parse(text)
                    main.post { Log.i("SmartCalcUpdate", "latest code=${info?.code} name=${info?.name}"); onResult(info) }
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

    private fun promptInstall(activity: Activity, info: Info, ready: ReadyUpdate) {
        val notes = if (info.notes.isBlank()) "Versi ${info.name} sudah terunduh dan siap dipasang." else info.notes
        com.smarcalc.not.util.Dialogs.builder(activity)
            .setTitle("Update siap · v${info.name}")
            .setMessage(notes)
            .setPositiveButton("Pasang Sekarang") { _, _ -> install(activity, ready.file) }
            .setNegativeButton("Nanti", null)
            .show()
    }

    private fun prompt(activity: Activity, info: Info) {
        val apk = apkForDevice(info) ?: return
        val notes = if (info.notes.isBlank()) "Versi ${info.name} tersedia." else info.notes
        com.smarcalc.not.util.Dialogs.builder(activity)
            .setTitle("Update tersedia · v${info.name}")
            .setMessage(notes)
            .setPositiveButton("Unduh & Pasang") { _, _ ->
                downloadFile(activity, info, apk, showDialog = true,
                    onDone = { file -> install(activity, file) },
                    onError = { msg ->
                        Toast.makeText(activity, msg, Toast.LENGTH_LONG).show()
                    })
            }
            .setNegativeButton("Nanti", null)
            .show()
    }

    private fun downloadFile(
        activity: Activity,
        info: Info,
        apk: Apk,
        showDialog: Boolean,
        onDone: (File) -> Unit,
        onError: (String) -> Unit
    ) {
        var callRef: Call? = null
        var dialog: AlertDialog? = null
        var bar: ProgressBar? = null
        var label: TextView? = null
        if (showDialog) {
            bar = ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal).apply {
                max = 100
                progress = 0
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            }
            label = TextView(activity).apply {
                text = "Mengunduh 0%"
                setPadding(48, 32, 48, 8)
            }
            val box = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                addView(label)
                addView(bar)
            }
            dialog = com.smarcalc.not.util.Dialogs.builder(activity)
                .setTitle("Mengunduh update v${info.name}")
                .setView(box)
                .setCancelable(false)
                .setNegativeButton("Batal") { _, _ -> callRef?.cancel() }
                .create()
            dialog.show()
        }

        val target = File(activity.cacheDir, "smartcalc-update.apk")
        if (target.exists()) target.delete()

        val req = Request.Builder().url(apk.url).get().build()
        val call = http.newCall(req)
        callRef = call

        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                main.post {
                    dialog?.dismiss()
                    if (!call.isCanceled()) { Log.e("SmartCalcUpdate", "download failed", e); onError("Unduhan gagal: ${e.message}") }
                }
            }

            override fun onResponse(call: Call, response: Response) {
                response.use { res ->
                    val body = res.body
                    if (body == null || !res.isSuccessful) {
                        val code = res.code
                        main.post {
                            dialog?.dismiss()
                            Log.e("SmartCalcUpdate", "HTTP $code for ${apk.url}"); onError("Unduhan gagal (HTTP $code)")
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
                                            bar?.progress = pct
                                            label?.text = "Mengunduh $pct%"
                                        }
                                    }
                                }
                            }
                        }
                    } catch (e: Exception) {
                        main.post {
                            dialog?.dismiss()
                            if (!call.isCanceled()) { Log.e("SmartCalcUpdate", "download failed", e); onError("Unduhan gagal: ${e.message}") }
                        }
                        return
                    }
                    main.post {
                        dialog?.dismiss()
                        val actualMd5 = md5(target)
                        if (apk.md5.isNotBlank() && !apk.md5.equals(actualMd5, true)) {
                            Log.e("SmartCalcUpdate", "md5 mismatch exp=${apk.md5} act=$actualMd5 size=${target.length()} url=${apk.url}")
                            target.delete()
                            onError("File update rusak (MD5 tidak cocok)")
                            return@post
                        }
                        saveReady(activity, info, apk, target)
                        onDone(target)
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
