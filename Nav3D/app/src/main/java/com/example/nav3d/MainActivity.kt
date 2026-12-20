package com.example.nav3d

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.google.android.material.floatingactionbutton.FloatingActionButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.location.LocationComponentActivationOptions
import org.maplibre.android.location.modes.CameraMode
import org.maplibre.android.location.modes.RenderMode
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.PropertyFactory.circleColor
import org.maplibre.android.style.layers.PropertyFactory.circleRadius
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeColor
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeWidth
import org.maplibre.android.style.layers.PropertyFactory.lineCap
import org.maplibre.android.style.layers.PropertyFactory.lineColor
import org.maplibre.android.style.layers.PropertyFactory.lineJoin
import org.maplibre.android.style.layers.PropertyFactory.lineWidth
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

class MainActivity : AppCompatActivity() {

    companion object {
        // Free vector style with 3D building extrusions (no API key needed).
        private const val STYLE_URL = "https://tiles.openfreemap.org/styles/liberty"

        // Free public demo routing server (OSRM). For production, host your own or use a paid provider.
        private const val OSRM_BASE = "https://router.project-osrm.org/route/v1/driving"

        // Free geocoder (OpenStreetMap Nominatim). Please keep requests light and set a User-Agent.
        private const val NOMINATIM = "https://nominatim.openstreetmap.org/search"
        private const val USER_AGENT = "Nav3D-Android/1.0 (learning project)"

        private const val ROUTE_SOURCE = "route-source"
        private const val DEST_SOURCE = "dest-source"
    }

    private lateinit var mapView: MapView
    private var map: MapLibreMap? = null
    private var style: Style? = null

    private lateinit var searchInput: EditText
    private lateinit var routeCard: View
    private lateinit var routeInfo: TextView
    private lateinit var startBtn: Button
    private lateinit var recenterBtn: FloatingActionButton

    private var routePoints: List<LatLng> = emptyList()

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) enableLocation() else toast("Kailangan ang location permission para sa GPS.")
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        MapLibre.getInstance(this)
        setContentView(R.layout.activity_main)

        mapView = findViewById(R.id.mapView)
        searchInput = findViewById(R.id.searchInput)
        routeCard = findViewById(R.id.routeCard)
        routeInfo = findViewById(R.id.routeInfo)
        startBtn = findViewById(R.id.startBtn)
        recenterBtn = findViewById(R.id.recenterBtn)

        mapView.onCreate(savedInstanceState)
        mapView.getMapAsync { m ->
            map = m
            m.cameraPosition = CameraPosition.Builder()
                .target(LatLng(14.5995, 120.9842)) // default view until GPS fix
                .zoom(15.0)
                .tilt(60.0)
                .build()

            m.setStyle(STYLE_URL) { s ->
                style = s
                setupRouteLayers(s)
                enableLocation()
            }

            m.addOnMapLongClickListener { latLng ->
                setDestination(latLng)
                true
            }
        }

        searchInput.setOnEditorActionListener { v, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                val q = v.text.toString().trim()
                if (q.isNotEmpty()) searchPlace(q)
                (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager)
                    .hideSoftInputFromWindow(v.windowToken, 0)
                true
            } else false
        }

        startBtn.setOnClickListener { startNavigationView() }
        recenterBtn.setOnClickListener { recenter() }
    }

    // ---------- Map layers ----------

    private fun setupRouteLayers(s: Style) {
        s.addSource(GeoJsonSource(ROUTE_SOURCE, FeatureCollection.fromFeatures(emptyList())))
        s.addSource(GeoJsonSource(DEST_SOURCE, FeatureCollection.fromFeatures(emptyList())))

        s.addLayer(
            LineLayer("route-casing", ROUTE_SOURCE).withProperties(
                lineColor("#0B3D91"),
                lineWidth(10f),
                lineCap(Property.LINE_CAP_ROUND),
                lineJoin(Property.LINE_JOIN_ROUND)
            )
        )
        s.addLayer(
            LineLayer("route-line", ROUTE_SOURCE).withProperties(
                lineColor("#1E88E5"),
                lineWidth(6f),
                lineCap(Property.LINE_CAP_ROUND),
                lineJoin(Property.LINE_JOIN_ROUND)
            )
        )
        s.addLayer(
            CircleLayer("dest-circle", DEST_SOURCE).withProperties(
                circleRadius(9f),
                circleColor("#E53935"),
                circleStrokeColor("#FFFFFF"),
                circleStrokeWidth(3f)
            )
        )
    }

    // ---------- Location / GPS ----------

    private fun enableLocation() {
        val m = map ?: return
        val s = style ?: return

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
            != PackageManager.PERMISSION_GRANTED
        ) {
            permissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
            return
        }

        val lc = m.locationComponent
        if (!lc.isLocationComponentActivated) {
            lc.activateLocationComponent(
                LocationComponentActivationOptions.builder(this, s)
                    .useDefaultLocationEngine(true)
                    .build()
            )
        }
        @Suppress("MissingPermission")
        lc.isLocationComponentEnabled = true
        lc.cameraMode = CameraMode.TRACKING
        lc.renderMode = RenderMode.COMPASS
        lc.zoomWhileTracking(16.5)
        lc.tiltWhileTracking(60.0)
    }

    private fun recenter() {
        val lc = map?.locationComponent ?: return
        if (!lc.isLocationComponentActivated) {
            enableLocation(); return
        }
        lc.cameraMode = CameraMode.TRACKING
    }

    private fun startNavigationView() {
        val lc = map?.locationComponent ?: return
        if (!lc.isLocationComponentActivated) {
            toast("Naghihintay pa ng GPS..."); return
        }
        // Camera follows your position AND heading, tilted for the 3D "driver's view".
        lc.zoomWhileTracking(17.5)
        lc.tiltWhileTracking(65.0)
        lc.renderMode = RenderMode.GPS
        lc.cameraMode = CameraMode.TRACKING_GPS
    }

    // ---------- Destination + routing ----------

    private fun setDestination(dest: LatLng) {
        val s = style ?: return
        s.getSourceAs<GeoJsonSource>(DEST_SOURCE)?.setGeoJson(
            Feature.fromGeometry(Point.fromLngLat(dest.longitude, dest.latitude))
        )
        fetchRoute(dest)
    }

    private fun fetchRoute(dest: LatLng) {
        val lc = map?.locationComponent
        val loc = if (lc != null && lc.isLocationComponentActivated) lc.lastKnownLocation else null
        if (loc == null) {
            toast("Wala pang GPS fix. Hintayin muna ang location mo.")
            return
        }
        val origin = LatLng(loc.latitude, loc.longitude)

        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { requestRoute(origin, dest) } }
            result.onSuccess { showRoute(it) }
                .onFailure { toast("Hindi makuha ang route: ${it.message}") }
        }
    }

    private data class RouteResult(
        val points: List<LatLng>,
        val distanceMeters: Double,
        val durationSeconds: Double
    )

    private fun requestRoute(from: LatLng, to: LatLng): RouteResult {
        val url = String.format(
            Locale.US,
            "%s/%f,%f;%f,%f?overview=full&geometries=geojson",
            OSRM_BASE, from.longitude, from.latitude, to.longitude, to.latitude
        )
        val json = JSONObject(httpGet(url))
        if (json.optString("code") != "Ok") error("Walang nahanap na route")

        val route = json.getJSONArray("routes").getJSONObject(0)
        val coords: JSONArray = route.getJSONObject("geometry").getJSONArray("coordinates")
        val pts = ArrayList<LatLng>(coords.length())
        for (i in 0 until coords.length()) {
            val c = coords.getJSONArray(i)
            pts.add(LatLng(c.getDouble(1), c.getDouble(0)))
        }
        return RouteResult(pts, route.getDouble("distance"), route.getDouble("duration"))
    }

    private fun showRoute(r: RouteResult) {
        val s = style ?: return
        val m = map ?: return
        routePoints = r.points

        s.getSourceAs<GeoJsonSource>(ROUTE_SOURCE)?.setGeoJson(
            Feature.fromGeometry(
                LineString.fromLngLats(r.points.map { Point.fromLngLat(it.longitude, it.latitude) })
            )
        )

        val km = r.distanceMeters / 1000.0
        val mins = Math.round(r.durationSeconds / 60.0).toInt()
        val timeText = if (mins >= 60) "${mins / 60} h ${mins % 60} min" else "$mins min"
        routeInfo.text = String.format(Locale.US, "%.1f km  •  %s", km, timeText)
        routeCard.visibility = View.VISIBLE

        // Show the whole route first.
        if (r.points.size >= 2) {
            val bounds = LatLngBounds.Builder().includes(r.points).build()
            m.locationComponent.cameraMode = CameraMode.NONE
            m.animateCamera(CameraUpdateFactory.newLatLngBounds(bounds, 100, 260, 100, 460), 1000)
        }
    }

    // ---------- Search (geocoding) ----------

    private fun searchPlace(query: String) {
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val url = "$NOMINATIM?q=${URLEncoder.encode(query, "UTF-8")}&format=json&limit=1"
                    val arr = JSONArray(httpGet(url))
                    if (arr.length() == 0) error("Walang nahanap na lugar")
                    val o = arr.getJSONObject(0)
                    LatLng(o.getString("lat").toDouble(), o.getString("lon").toDouble())
                }
            }
            result.onSuccess { setDestination(it) }
                .onFailure { toast(it.message ?: "Hindi makita ang lugar") }
        }
    }

    // ---------- Helpers ----------

    private fun httpGet(url: String): String {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.requestMethod = "GET"
        conn.setRequestProperty("User-Agent", USER_AGENT)
        conn.connectTimeout = 15000
        conn.readTimeout = 15000
        try {
            if (conn.responseCode !in 200..299) error("HTTP ${conn.responseCode}")
            return conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_LONG).show()

    // ---------- MapView lifecycle ----------

    override fun onStart() { super.onStart(); mapView.onStart() }
    override fun onResume() { super.onResume(); mapView.onResume() }
    override fun onPause() { mapView.onPause(); super.onPause() }
    override fun onStop() { mapView.onStop(); super.onStop() }
    override fun onLowMemory() { super.onLowMemory(); mapView.onLowMemory() }
    override fun onDestroy() { mapView.onDestroy(); super.onDestroy() }
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        mapView.onSaveInstanceState(outState)
    }
}
