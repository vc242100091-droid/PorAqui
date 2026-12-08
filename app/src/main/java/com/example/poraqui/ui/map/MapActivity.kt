package com.example.poraqui.ui.map

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.example.poraqui.MainActivity
import com.example.poraqui.R
import com.example.poraqui.data.model.Business
import com.example.poraqui.ui.explore.ExploreActivity
import com.example.poraqui.viewmodel.MapViewModel
import com.google.android.material.bottomnavigation.BottomNavigationView
import org.json.JSONArray
import org.json.JSONObject

class MapActivity : AppCompatActivity() {

    private val viewModel: MapViewModel by viewModels()
    private lateinit var mapWebView: WebView
    private var isMapReady = false
    private var pendingBusinessesJson: String? = null
    private var lastDispatchedJson: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_map)

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.map_main)) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, 0)
            val bottomNav = findViewById<BottomNavigationView>(R.id.bottom_navigation)
            bottomNav.setPadding(0, 6, 0, systemBars.bottom + 6)
            insets
        }

        setupViews()
        setupWebView()
        setupNavigation()
        observeViewModel()
    }

    override fun onResume() {
        super.onResume()
        val bottomNav = findViewById<BottomNavigationView>(R.id.bottom_navigation)
        bottomNav.selectedItemId = R.id.nav_map
    }

    private fun setupViews() {
        val btnFilter = findViewById<TextView>(R.id.btn_map_filter)
        btnFilter.setOnClickListener {
            Toast.makeText(this, "Filtros de mapa (Radio: 3.5 km)", Toast.LENGTH_SHORT).show()
        }

    }

    override fun onDestroy() {
        if (::mapWebView.isInitialized) {
            mapWebView.removeJavascriptInterface("AndroidBridge")
            mapWebView.stopLoading()
        }
        super.onDestroy()
    }

    private fun setupWebView() {
        mapWebView = findViewById(R.id.webview_map)
        mapWebView.settings.javaScriptEnabled = true
        mapWebView.settings.domStorageEnabled = true
        mapWebView.settings.allowFileAccess = false
        mapWebView.settings.allowContentAccess = false
        mapWebView.settings.allowFileAccessFromFileURLs = false
        mapWebView.settings.allowUniversalAccessFromFileURLs = false

        mapWebView.addJavascriptInterface(
            MapAndroidBridge(
                onMapReady = {
                    runOnUiThread {
                        if (isFinishing || isDestroyed) return@runOnUiThread
                        isMapReady = true
                        pendingBusinessesJson?.let { json ->
                            dispatchBusinessesJson(json)
                            pendingBusinessesJson = null
                        }
                    }
                },
                onBusinessSelected = { businessId ->
                    runOnUiThread {
                        if (isFinishing || isDestroyed) return@runOnUiThread
                        viewModel.selectBusinessById(businessId)
                    }
                }
            ),
            "AndroidBridge"
        )

        mapWebView.webViewClient = object : android.webkit.WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                // Fallback if DOMContentLoaded initialized Leaflet before bridge notification
                view?.evaluateJavascript("typeof isMapInitialized !== 'undefined' && isMapInitialized") { ready ->
                    if (ready == "true" && !isMapReady && !isFinishing && !isDestroyed) {
                        isMapReady = true
                        pendingBusinessesJson?.let { json ->
                            dispatchBusinessesJson(json)
                            pendingBusinessesJson = null
                        }
                    }
                }
            }
        }

        mapWebView.loadUrl("file:///android_asset/leaflet_map.html")
    }

    private fun sendBusinessesToMap(businesses: List<Business>) {
        val jsonArray = JSONArray()
        for (b in businesses) {
            val lat = b.latitude
            val lng = b.longitude
            if (b.id.isNotBlank() && MapViewModel.isValidCoordinates(lat, lng)) {
                val obj = JSONObject().apply {
                    put("id", b.id)
                    put("name", b.name)
                    put("category", b.category)
                    put("location", b.location)
                    put("isOpen", b.isOpen)
                    put("iconEmoji", b.iconEmoji)
                    put("latitude", lat!!)
                    put("longitude", lng!!)
                }
                jsonArray.put(obj)
            }
        }
        val jsonString = jsonArray.toString()
        if (isMapReady) {
            if (jsonString != lastDispatchedJson) {
                dispatchBusinessesJson(jsonString)
            }
        } else {
            pendingBusinessesJson = jsonString
        }
    }

    private fun dispatchBusinessesJson(jsonString: String) {
        lastDispatchedJson = jsonString
        val safeJsArg = JSONObject.quote(jsonString)
            .replace("\u2028", "\\u2028")
            .replace("\u2029", "\\u2029")
        mapWebView.evaluateJavascript("setBusinesses($safeJsArg)", null)
    }

    private fun setupNavigation() {
        val bottomNav = findViewById<BottomNavigationView>(R.id.bottom_navigation)
        bottomNav.selectedItemId = R.id.nav_map

        bottomNav.setOnItemSelectedListener { item ->
            when (item.itemId) {
                R.id.nav_map -> true
                R.id.nav_home -> {
                    val intent = Intent(this, MainActivity::class.java)
                    intent.flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                    startActivity(intent)
                    finish()
                    true
                }
                R.id.nav_explore -> {
                    val intent = Intent(this, ExploreActivity::class.java)
                    intent.flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                    startActivity(intent)
                    finish()
                    true
                }
                R.id.nav_profile -> {
                    val intent = Intent(this, com.example.poraqui.ui.profile.ProfileActivity::class.java)
                    intent.flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                    startActivity(intent)
                    finish()
                    true
                }
                else -> false
            }
        }
    }

    private fun observeViewModel() {
        val tvHeaderTitle = findViewById<TextView>(R.id.tv_map_header_title)
        val tvRadius = findViewById<TextView>(R.id.tv_map_radius)

        val tvIcon = findViewById<TextView>(R.id.tv_selected_icon)
        val tvName = findViewById<TextView>(R.id.tv_selected_name)
        val tvRatingCategory = findViewById<TextView>(R.id.tv_selected_rating_category)
        val tvLocation = findViewById<TextView>(R.id.tv_selected_location)
        val tvStatus = findViewById<TextView>(R.id.tv_selected_status)

        viewModel.mapHeaderTitle.observe(this) { title ->
            tvHeaderTitle.text = title
        }

        viewModel.radiusText.observe(this) { radius ->
            tvRadius.text = radius
        }

        viewModel.businesses.observe(this) { businesses ->
            sendBusinessesToMap(businesses)
        }

        viewModel.selectedBusiness.observe(this) { business ->
            tvIcon.text = business.iconEmoji
            tvName.text = business.name
            tvRatingCategory.text = "★ ${business.rating} · ${business.category}"
            tvLocation.text = "📍 ${business.distance} · ${business.location}"

            if (business.isOpen) {
                tvStatus.text = "• Abierto"
                tvStatus.setTextColor(Color.parseColor("#00FF87"))
            } else {
                tvStatus.text = "• Cerrado"
                tvStatus.setTextColor(Color.parseColor("#F59E0B"))
            }
        }
    }
}

class MapAndroidBridge(
    private val onMapReady: () -> Unit,
    private val onBusinessSelected: (String) -> Unit
) {
    @JavascriptInterface
    fun onMapReady() {
        onMapReady.invoke()
    }

    @JavascriptInterface
    fun onBusinessSelected(id: String?) {
        val cleanId = id?.trim() ?: return
        if (cleanId.isNotEmpty() && cleanId.length <= 128 && cleanId.none { it.isISOControl() }) {
            onBusinessSelected.invoke(cleanId)
        }
    }
}
