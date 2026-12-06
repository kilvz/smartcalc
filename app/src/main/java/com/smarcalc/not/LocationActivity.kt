package com.smarcalc.not

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.location.Geocoder
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.smarcalc.not.data.Store
import com.smarcalc.not.databinding.ActivityLocationBinding
import com.smarcalc.not.net.ChatClient
import com.smarcalc.not.util.Dialogs
import com.smarcalc.not.util.Nav
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sqrt

class LocationActivity : BaseActivity() {

    companion object {
        const val EXTRA_PHONE = "phone"
        const val EXTRA_LAT = "lat"
        const val EXTRA_LNG = "lng"
        const val EXTRA_LABEL = "label"
        const val EXTRA_ADDRESS = "address"
    }

    private data class Place(val name: String, val sub: String, val lat: Double, val lng: Double)

    private lateinit var b: ActivityLocationBinding
    private val http = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()
    private val handler = Handler(Looper.getMainLooper())
    private val places = mutableListOf<Place>()
    private val placeAdapter = PlaceAdapter { place -> sendPlace(place) }

    private var currentLoc: Location? = null
    private var currentAddress: String = ""
    private var liveUntil: Long = 0L
    private var livePhone: String = ""
    private var locationListener: LocationListener? = null

    private val liveTick = object : Runnable {
        override fun run() {
            if (liveUntil <= System.currentTimeMillis() || livePhone.isBlank()) return
            val loc = currentLoc ?: return
            sendLiveOnce(loc, liveUntil)
            handler.postDelayed(this, 60_000)
        }
    }

    private val permLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        val ok = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (ok) loadLocation() else {
            Toast.makeText(this, "Izin lokasi ditolak. Aktifkan di Pengaturan Android.", Toast.LENGTH_LONG).show()
            b.tvCurrentSub.text = "Izin lokasi ditolak"
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityLocationBinding.inflate(layoutInflater)
        setContentView(b.root)
        Store.init(this)
        livePhone = intent.getStringExtra(EXTRA_PHONE) ?: ""

        b.btnBack.setOnClickListener { cleanupLive(); Nav.close(this) }
        b.btnRefresh.setOnClickListener { loadLocation(forceFresh = true) }
        b.btnMyLoc.setOnClickListener { loadLocation(forceFresh = true) }
        b.placesRecycler.layoutManager = LinearLayoutManager(this)
        b.placesRecycler.adapter = placeAdapter

        b.rowSendCurrent.setOnClickListener {
            val loc = currentLoc
            if (loc == null) {
                Toast.makeText(this, "Lokasi belum tersedia. Ketuk ◎ untuk mencoba lagi.", Toast.LENGTH_SHORT).show()
                loadLocation(forceFresh = true)
                return@setOnClickListener
            }
            val label = currentAddress.ifBlank { "Lokasi terkini" }
            setResult(
                RESULT_OK,
                Intent()
                    .putExtra(EXTRA_LAT, loc.latitude)
                    .putExtra(EXTRA_LNG, loc.longitude)
                    .putExtra(EXTRA_LABEL, label)
                    .putExtra(EXTRA_ADDRESS, currentAddress)
            )
            finish()
        }
        b.rowLive.setOnClickListener { showLiveDialog() }

        requestLocationIfNeeded()
    }

    override fun onDestroy() {
        cleanupLive()
        super.onDestroy()
    }

    private fun cleanupLive() {
        liveUntil = 0L
        handler.removeCallbacks(liveTick)
        locationListener?.let {
            try { (getSystemService(LOCATION_SERVICE) as LocationManager).removeUpdates(it) } catch (_: Exception) {}
        }
        locationListener = null
    }

    private fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun requestLocationIfNeeded() {
        if (hasPermission()) {
            loadLocation()
        } else {
            permLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        }
    }

    private fun loadLocation(forceFresh: Boolean = false) {
        if (!hasPermission()) { requestLocationIfNeeded(); return }
        b.progressMap.visibility = View.VISIBLE
        val lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        var best: Location? = null
        try {
            for (p in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)) {
                try {
                    val l = lm.getLastKnownLocation(p)
                    if (l != null && (best == null || l.time > best!!.time)) best = l
                } catch (_: Exception) {}
            }
        } catch (_: Exception) {}
        if (best != null && (!forceFresh || System.currentTimeMillis() - best.time < 120_000)) {
            applyLocation(best)
            return
        }
        // Minta pembaruan baru sekali.
        try {
            val listener = object : LocationListener {
                override fun onLocationChanged(location: Location) {
                    try { lm.removeUpdates(this) } catch (_: Exception) {}
                    applyLocation(location)
                }
                override fun onProviderDisabled(provider: String) {}
                override fun onProviderEnabled(provider: String) {}
                @Deprecated("deprecated") override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
            }
            locationListener = listener
            val provider = if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) LocationManager.GPS_PROVIDER
            else LocationManager.NETWORK_PROVIDER
            lm.requestLocationUpdates(provider, 0L, 0f, listener, Looper.getMainLooper())
            handler.postDelayed({
                try { lm.removeUpdates(listener) } catch (_: Exception) {}
                if (locationListener === listener) locationListener = null
                val cached = currentLoc ?: best
                if (cached != null) applyLocation(cached) else {
                    b.progressMap.visibility = View.GONE
                    Toast.makeText(this, "Lokasi tidak ditemukan. Aktifkan GPS lalu coba lagi.", Toast.LENGTH_LONG).show()
                }
            }, 8000)
        } catch (_: Exception) {
            if (best != null) applyLocation(best) else {
                b.progressMap.visibility = View.GONE
                Toast.makeText(this, "Lokasi tidak tersedia di perangkat ini.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun applyLocation(loc: Location) {
        currentLoc = loc
        b.progressMap.visibility = View.VISIBLE
        fetchMap(loc.latitude, loc.longitude)
        fetchAddress(loc.latitude, loc.longitude)
        fetchPlaces(loc.latitude, loc.longitude)
        b.tvCurrentSub.text = "Akurat hingga ${loc.accuracy.toInt().coerceAtLeast(1)} meter"
    }

    private fun fetchMap(lat: Double, lng: Double) {
        Thread {
            var bmp: Bitmap? = null
            try {
                // Tile OSM zoom 16 untuk koordinat ini
                val zoom = 16
                val n = Math.pow(2.0, zoom.toDouble())
                val xtile = ((lng + 180.0) / 360.0 * n).toInt()
                val latRad = Math.toRadians(lat)
                val ytile = ((1.0 - kotlin.math.ln(kotlin.math.tan(latRad) + 1.0 / kotlin.math.cos(latRad)) / Math.PI) / 2.0 * n).toInt()
                val url = "https://tile.openstreetmap.org/$zoom/$xtile/$ytile.png"
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", "SmartCalc/2.9 (Android)")
                    .get().build()
                http.newCall(req).execute().use { resp ->
                    val bytes = resp.body?.bytes()
                    if (bytes != null && bytes.isNotEmpty()) {
                        val tile = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                        if (tile != null) {
                            // Kanvas 800x420, tile diperbesar mengisi layar, pin merah di tengah
                            val out = Bitmap.createBitmap(800, 420, Bitmap.Config.ARGB_8888)
                            val c = Canvas(out)
                            c.drawBitmap(tile, null, android.graphics.Rect(0, 0, 800, 420), Paint().apply { isFilterBitmap = true })
                            val pin = Paint().apply { color = android.graphics.Color.RED; isAntiAlias = true }
                            c.drawCircle(400f, 210f, 16f, pin)
                            val ring = Paint().apply {
                                color = android.graphics.Color.WHITE
                                style = android.graphics.Paint.Style.STROKE
                                strokeWidth = 5f
                                isAntiAlias = true
                            }
                            c.drawCircle(400f, 210f, 22f, ring)
                            bmp = out
                        }
                    }
                }
            } catch (_: Exception) {}
            val fallback = bmp ?: drawFallbackMap(lat, lng)
            runOnUiThread {
                b.ivMap.setImageBitmap(fallback)
                b.progressMap.visibility = View.GONE
            }
        }.start()
    }

    private fun drawFallbackMap(lat: Double, lng: Double): Bitmap {
        val bmp = Bitmap.createBitmap(800, 420, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(android.graphics.Color.parseColor("#FF202C33"))
        val grid = Paint().apply { color = android.graphics.Color.parseColor("#FF2A3942"); strokeWidth = 2f }
        var gx = 0f
        while (gx < 800f) { c.drawLine(gx, 0f, gx, 420f, grid); gx += 80f }
        var gy = 0f
        while (gy < 420f) { c.drawLine(0f, gy, 800f, gy, grid); gy += 80f }
        val pin = Paint().apply { color = android.graphics.Color.parseColor("#FF25D366"); isAntiAlias = true }
        c.drawCircle(400f, 190f, 20f, pin)
        val ring = Paint().apply {
            color = android.graphics.Color.WHITE
            style = android.graphics.Paint.Style.STROKE
            strokeWidth = 5f
            isAntiAlias = true
        }
        c.drawCircle(400f, 190f, 28f, ring)
        val p = Paint().apply {
            color = android.graphics.Color.WHITE
            textSize = 34f
            textAlign = Paint.Align.CENTER
            isAntiAlias = true
        }
        c.drawText("%.5f, %.5f".format(lat, lng), 400f, 300f, p)
        val sub = Paint().apply {
            color = android.graphics.Color.parseColor("#FF8696A0")
            textSize = 26f
            textAlign = Paint.Align.CENTER
            isAntiAlias = true
        }
        c.drawText("Peta tidak termuat — koordinat Anda", 400f, 345f, sub)
        return bmp
    }

    private fun fetchAddress(lat: Double, lng: Double) {
        Thread {
            var addr = ""
            try {
                val geo = Geocoder(this, Locale("id", "ID"))
                @Suppress("DEPRECATION")
                val list = geo.getFromLocation(lat, lng, 1)
                val a = list?.firstOrNull()
                if (a != null) {
                    addr = listOf(a.getAddressLine(0), a.thoroughfare, a.locality, a.subAdminArea)
                        .filter { !it.isNullOrBlank() }.distinct().joinToString(", ")
                }
            } catch (_: Exception) {}
            if (addr.isBlank()) {
                try {
                    val url = "https://nominatim.openstreetmap.org/reverse?format=jsonv2&lat=$lat&lon=$lng&zoom=18"
                    val req = Request.Builder().url(url).header("User-Agent", "SmartCalc/2.9").get().build()
                    http.newCall(req).execute().use { resp ->
                        val body = resp.body?.string() ?: ""
                        addr = JSONObject(body).optString("display_name", "")
                    }
                } catch (_: Exception) {}
            }
            val finalAddr = addr
            runOnUiThread {
                currentAddress = finalAddr
                if (finalAddr.isNotBlank()) {
                    b.tvCurrentSub.text = finalAddr.take(90)
                }
            }
        }.start()
    }

    private fun fetchPlaces(lat: Double, lng: Double) {
        Thread {
            val found = mutableListOf<Place>()
            try {
                val query = """
                    [out:json][timeout:12];
                    (
                      node["amenity"~"cafe|restaurant|fast_food|pharmacy|fuel|bank|atm|hospital|school|parking"](around:600,$lat,$lng);
                      node["shop"]["name"](around:600,$lat,$lng);
                      way["amenity"~"cafe|restaurant|pharmacy|fuel|bank|hospital|school"](around:600,$lat,$lng);
                    );
                    out center 40;
                """.trimIndent()
                val body = "data=" + java.net.URLEncoder.encode(query, "UTF-8")
                val req = Request.Builder()
                    .url("https://overpass-api.de/api/interpreter")
                    .header("User-Agent", "SmartCalc/2.9")
                    .post(body.toRequestBody("application/x-www-form-urlencoded".toMediaType()))
                    .build()
                http.newCall(req).execute().use { resp ->
                    val text = resp.body?.string() ?: ""
                    val arr = JSONObject(text).optJSONArray("elements") ?: JSONArray()
                    for (i in 0 until arr.length()) {
                        val el = arr.optJSONObject(i) ?: continue
                        val tags = el.optJSONObject("tags") ?: continue
                        val name = tags.optString("name")
                        if (name.isBlank()) continue
                        val center = el.optJSONObject("center")
                        val plat = if (el.has("lat")) el.optDouble("lat") else center?.optDouble("lat", Double.NaN) ?: Double.NaN
                        val plng = if (el.has("lon")) el.optDouble("lon") else center?.optDouble("lon", Double.NaN) ?: Double.NaN
                        if (plat.isNaN() || plng.isNaN()) continue
                        val kind = tags.optString("amenity").ifBlank { tags.optString("shop") }
                        val d = distanceM(lat, lng, plat, plng)
                        val detail = GraphPlaceLabel(kind) + " • " + formatDistance(d)
                        if (found.none { it.name == name && kotlin.math.abs(it.lat - plat) < 0.0001 }) {
                            found.add(Place(name, detail, plat, plng))
                        }
                    }
                }
            } catch (_: Exception) {}
            if (found.isEmpty()) {
                // Fallback: Nominatim (Overpass tidak terjangkau di sebagian jaringan)
                try {
                    val cats = listOf("cafe", "restaurant", "pharmacy", "fuel", "bank", "hospital", "school", "parking")
                    for (cat in cats) {
                        try {
                            val vb = "${lng - 0.008},${lat - 0.008},${lng + 0.008},${lat + 0.008}"
                            val url = "https://nominatim.openstreetmap.org/search?format=jsonv2&limit=4&viewbox=$vb&bounded=1&q=" +
                                java.net.URLEncoder.encode(cat, "UTF-8")
                            val req = Request.Builder().url(url).header("User-Agent", "SmartCalc/2.9").get().build()
                            http.newCall(req).execute().use { resp ->
                                val text = resp.body?.string() ?: ""
                                val arr = JSONArray(text)
                                for (i in 0 until arr.length()) {
                                    val el = arr.optJSONObject(i) ?: continue
                                    val name = el.optString("name")
                                    if (name.isBlank()) continue
                                    val plat = el.optString("lat").toDoubleOrNull() ?: continue
                                    val plng = el.optString("lon").toDoubleOrNull() ?: continue
                                    val type = el.optString("type").ifBlank { cat }
                                    val d = distanceM(lat, lng, plat, plng)
                                    val detail = GraphPlaceLabel(type) + " • " + formatDistance(d)
                                    if (found.none { it.name == name && kotlin.math.abs(it.lat - plat) < 0.0001 }) {
                                        found.add(Place(name, detail, plat, plng))
                                    }
                                }
                            }
                        } catch (_: Exception) {}
                        if (found.size >= 25) break
                    }
                } catch (_: Exception) {}
            }
            found.sortBy { distanceM(lat, lng, it.lat, it.lng) }
            runOnUiThread {
                places.clear()
                places.addAll(found.take(30))
                placeAdapter.notifyDataSetChanged()
            }
        }.start()
    }

    private fun GraphPlaceLabel(kind: String): String = when (kind) {
        "cafe" -> "Kafe"
        "restaurant" -> "Restoran"
        "fast_food" -> "Makanan cepat saji"
        "pharmacy" -> "Apotik"
        "fuel" -> "SPBU"
        "bank" -> "Bank"
        "atm" -> "ATM"
        "hospital" -> "Rumah sakit"
        "school" -> "Sekolah"
        "parking" -> "Parkir"
        else -> kind.ifBlank { "Tempat" }
    }

    private fun formatDistance(m: Double): String = when {
        m < 1000 -> "${m.toInt()} m"
        else -> String.format(Locale("id", "ID"), "%.1f km", m / 1000.0)
    }

    private fun distanceM(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6371000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = kotlin.math.sin(dLat / 2) * kotlin.math.sin(dLat / 2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
            kotlin.math.sin(dLon / 2) * kotlin.math.sin(dLon / 2)
        return 2 * r * atan2(sqrt(a), sqrt(1 - a))
    }

    private fun sendPlace(place: Place) {
        setResult(
            RESULT_OK,
            Intent()
                .putExtra(EXTRA_LAT, place.lat)
                .putExtra(EXTRA_LNG, place.lng)
                .putExtra(EXTRA_LABEL, place.name)
                .putExtra(EXTRA_ADDRESS, place.sub)
        )
        finish()
    }

    private fun showLiveDialog() {
        val loc = currentLoc
        if (loc == null) {
            Toast.makeText(this, "Lokasi belum tersedia", Toast.LENGTH_SHORT).show()
            loadLocation(forceFresh = true)
            return
        }
        if (livePhone.isBlank()) {
            // Tanpa konteks kontak: kirim sekali sebagai lokasi terkini.
            b.rowSendCurrent.performClick()
            return
        }
        val labels = arrayOf("15 menit", "1 jam", "8 jam", "Batal")
        val values = longArrayOf(15 * 60_000L, 60 * 60_000L, 8 * 60 * 60_000L, 0L)
        Dialogs.builder(this)
            .setTitle("Bagikan Lokasi Langsung")
            .setMessage("Posisi Anda akan dikirim berkala selama durasi ini, hanya selama layar ini terbuka.")
            .setItems(labels) { _, which ->
                val dur = values[which]
                if (dur > 0) {
                    liveUntil = System.currentTimeMillis() + dur
                    sendLiveOnce(loc, liveUntil)
                    handler.removeCallbacks(liveTick)
                    handler.postDelayed(liveTick, 60_000)
                    Toast.makeText(this, "Lokasi langsung dibagikan (${labels[which]})", Toast.LENGTH_SHORT).show()
                }
            }
            .show()
    }

    private fun sendLiveOnce(loc: Location, until: Long) {
        if (livePhone.isBlank()) return
        val label = currentAddress.ifBlank { "Lokasi langsung" }
        val data = JSONObject()
            .put("lat", loc.latitude)
            .put("lng", loc.longitude)
            .put("label", "Lokasi langsung")
            .put("address", label)
            .put("live", true)
            .put("until", until)
            .toString()
        ChatClient.send(livePhone, "Lokasi langsung", 0L, 0, "", "location", data)
    }

    private inner class PlaceAdapter(private val onClick: (Place) -> Unit) :
        RecyclerView.Adapter<PlaceAdapter.VH>() {

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
            VH(layoutInflater.inflate(R.layout.item_location_place, parent, false))

        override fun getItemCount(): Int = places.size

        override fun onBindViewHolder(holder: VH, position: Int) {
            val p = places[position]
            holder.name.text = p.name
            holder.sub.text = p.sub
            holder.itemView.setOnClickListener { onClick(p) }
        }

        inner class VH(v: View) : RecyclerView.ViewHolder(v) {
            val name: TextView = v.findViewById(R.id.tvName)
            val sub: TextView = v.findViewById(R.id.tvSub)
        }
    }
}
