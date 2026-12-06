package com.smarcalc.not.util

import android.os.Handler
import android.os.Looper
import android.text.Html
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import kotlin.random.Random

/**
 * Random Math Trivia dari internet:
 * 1) Wikipedia Bahasa Indonesia — artikel "<angka> (angka)", kalimat pertama.
 * 2) Open Trivia DB kategori Science: Mathematics.
 * 3) Cadangan fakta bawaan (Bahasa Indonesia) bila offline.
 */
object Trivia {

    val BUILTIN = listOf(
        "42 adalah jawaban atas pertanyaan tentang kehidupan, alam semesta, dan segalanya dalam novel The Hitchhiker's Guide to the Galaxy.",
        "Nol adalah satu-satunya bilangan yang tidak bisa dibagi dengan bilangan apa pun, karena pembagian dengan nol tidak terdefinisi.",
        "Jumlah semua angka dari 1 sampai 100 adalah 5.050 — Gauss kecil menemukannya dengan menjumlahkan pasangan angka dari luar ke dalam.",
        "Barisan Fibonacci dimulai dari 0, 1, 1, 2, 3, 5, 8, dan setiap suku berikutnya adalah jumlah dua suku sebelumnya.",
        "Satu googol adalah angka 1 yang diikuti oleh 100 angka nol — jauh lebih besar dari jumlah atom di alam semesta yang teramati.",
        "1729 adalah bilangan terkecil yang bisa dinyatakan sebagai jumlah dua pangkat tiga dengan dua cara berbeda: 1³+12³ = 9³+10³.",
        "π kira-kira sama dengan 3,1415926535 dan dipakai untuk menghitung keliling serta luas lingkaran.",
        "Bilangan prima adalah bilangan asli lebih besar dari 1 yang hanya bisa dibagi oleh 1 dan bilangan itu sendiri."
    )

    private val http = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .build()
    private val main = Handler(Looper.getMainLooper())

    private val NUMBERS = intArrayOf(
        2, 3, 5, 7, 11, 13, 17, 19, 23, 42, 69, 100, 101, 111, 123,
        256, 404, 500, 666, 777, 888, 999, 1000, 1024, 1234, 1729, 2000, 2024, 2025, 31337
    )

    fun fetchSync(): List<String> {
        val facts = mutableListOf<String>()
        facts.addAll(fetchWikiFacts(2))
        facts.addAll(fetchOpenTdbFacts(6))
        return facts
    }

    fun fetch(cb: (List<String>) -> Unit) {
        Thread {
            val facts = fetchSync()
            main.post { cb(facts) }
        }.start()
    }

    private fun fetchWikiFacts(count: Int): List<String> {
        val out = mutableListOf<String>()
        val shuffled = NUMBERS.toList().shuffled(Random(System.nanoTime()))
        for (n in shuffled) {
            if (out.size >= count) break
            try {
                val url = "https://id.wikipedia.org/w/api.php" +
                    "?action=query&prop=extracts&exintro=1&explaintext=1" +
                    "&format=json&formatversion=2&titles=" + n + "%20(angka)"
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", "SmartCalc/2.8 (Android math trivia)")
                    .get()
                    .build()
                http.newCall(req).execute().use { res ->
                    val body = res.body?.string() ?: return@use
                    val pages = JSONObject(body).optJSONObject("query")?.optJSONArray("pages") ?: return@use
                    val page = pages.optJSONObject(0) ?: return@use
                    if (page.has("missing")) return@use
                    val fact = firstGoodSentence(page.optString("extract"))
                    if (fact != null) out.add(fact)
                }
            } catch (_: Exception) {
            }
        }
        return out
    }

    private fun firstGoodSentence(extract: String): String? {
        val clean = extract.replace("\n", " ").trim()
        if (clean.isBlank()) return null
        for (raw in clean.split(". ")) {
            val t = raw.trim()
            if (t.isEmpty()) continue
            if (t.startsWith("Artikel ini") || t.startsWith("Halaman ini") ||
                t.startsWith("Untuk tahun") || t.startsWith("Untuk kegunaan lain")
            ) {
                continue
            }
            if (t.length >= 40) {
                val cropped = t.take(180).trim()
                return if (cropped.endsWith(".")) cropped else "$cropped."
            }
        }
        return null
    }

    private fun fetchOpenTdbFacts(count: Int): List<String> {
        return try {
            val url = "https://opentdb.com/api.php?amount=$count&category=19&type=boolean"
            val req = Request.Builder().url(url).get().build()
            http.newCall(req).execute().use { res ->
                val body = res.body?.string() ?: return emptyList()
                val arr = JSONObject(body).optJSONArray("results") ?: return emptyList()
                val out = mutableListOf<String>()
                for (i in 0 until arr.length()) {
                    val q = arr.optJSONObject(i)?.optString("question") ?: continue
                    @Suppress("DEPRECATION")
                    val decoded = Html.fromHtml(q, Html.FROM_HTML_MODE_COMPACT).toString().trim()
                    if (decoded.isNotBlank()) out.add(decoded.take(180))
                }
                out
            }
        } catch (_: Exception) {
            emptyList()
        }
    }
}
