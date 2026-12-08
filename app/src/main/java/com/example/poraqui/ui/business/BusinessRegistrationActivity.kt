package com.example.poraqui.ui.business

import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.example.poraqui.R
import com.example.poraqui.data.repository.FirestoreResult
import com.example.poraqui.viewmodel.AccessState
import com.example.poraqui.viewmodel.BusinessRegistrationViewModel

class BusinessRegistrationActivity : AppCompatActivity() {

    private var pickerReady = false
    private var pendingCoordinates: Pair<Double, Double>? = null
    private val viewModel: BusinessRegistrationViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_business_registration)

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.business_registration_main)) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        setupViews()
        setupWebView()
        observeViewModel()
        intent.getStringExtra("business_id")?.let(viewModel::loadBusiness)
    }

    private fun setupViews() {
        val btnBack = findViewById<TextView>(R.id.btn_back_business_reg)
        btnBack.setOnClickListener {
            finish()
        }

        val spinnerCategory = findViewById<Spinner>(R.id.spinner_biz_category)
        val categories = viewModel.getCategories()
        val categoryNames = categories.map { "${it.iconEmoji} ${it.name}" }
        val adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, categoryNames)
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        spinnerCategory.adapter = adapter

        val btnSubmit = findViewById<Button>(R.id.btn_submit_business)
        val switchOpen = findViewById<androidx.appcompat.widget.SwitchCompat>(R.id.switch_biz_open)
        switchOpen.setOnCheckedChangeListener { _, checked -> viewModel.setOpen(checked) }
        val etName = findViewById<EditText>(R.id.et_biz_name)
        val etLocation = findViewById<EditText>(R.id.et_biz_location)
        val etDistance = findViewById<EditText>(R.id.et_biz_distance)
        val etDescription = findViewById<EditText>(R.id.et_biz_description)

        btnSubmit.setOnClickListener {
            val name = etName.text.toString()
            val selectedCategoryObj = categories[spinnerCategory.selectedItemPosition]
            val category = selectedCategoryObj.name
            val location = etLocation.text.toString()
            val distance = etDistance.text.toString()
            val description = etDescription.text.toString()

            viewModel.saveBusiness(name, category, location, distance, description)
        }
    }

    private fun setupWebView() {
        val webView = findViewById<WebView>(R.id.webview_picker)
        webView.setOnTouchListener { view, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE ->
                    view.parent?.requestDisallowInterceptTouchEvent(true)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                    view.parent?.requestDisallowInterceptTouchEvent(false)
            }
            false
        }
        webView.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView, url: String) {
                pickerReady = true
                pendingCoordinates?.let { initializePickerLocation(it.first, it.second) }
            }
        }
        webView.settings.javaScriptEnabled = true
        webView.settings.domStorageEnabled = true
        webView.settings.allowFileAccess = false
        webView.settings.allowContentAccess = false
        webView.settings.allowFileAccessFromFileURLs = false
        webView.settings.allowUniversalAccessFromFileURLs = false

        webView.addJavascriptInterface(AndroidBridge { lat, lng ->
            runOnUiThread {
                viewModel.updateCoordinates(lat, lng)
                val tvCoords = findViewById<TextView>(R.id.tv_selected_coords)
                tvCoords.text = "📍 Ubicación seleccionada: Lat: $lat, Lng: $lng"
            }
        }, "AndroidBridge")

        val editMode = intent.hasExtra("business_id")
        webView.loadUrl("file:///android_asset/leaflet_picker.html" + if (editMode) "?mode=edit" else "")
    }

    private fun initializePickerLocation(lat: Double, lng: Double) {
        if (pickerReady) findViewById<WebView>(R.id.webview_picker).evaluateJavascript("initializeEditLocation($lat, $lng)", null)
    }

    private fun observeViewModel() {
        val btnSubmit = findViewById<Button>(R.id.btn_submit_business)
        val progressBar = findViewById<ProgressBar>(R.id.progress_bar)
        val tvStatus = findViewById<TextView>(R.id.tv_registration_status)
        val etName = findViewById<EditText>(R.id.et_biz_name)
        val etLocation = findViewById<EditText>(R.id.et_biz_location)
        val etDistance = findViewById<EditText>(R.id.et_biz_distance)
        val etDescription = findViewById<EditText>(R.id.et_biz_description)
        val spinnerCategory = findViewById<Spinner>(R.id.spinner_biz_category)
        val switchOpen = findViewById<androidx.appcompat.widget.SwitchCompat>(R.id.switch_biz_open)
        val title = findViewById<TextView>(R.id.tv_business_form_title)

        viewModel.business.observe(this) { business ->
            if (business != null) {
                title.text = "Editar negocio"
                btnSubmit.text = "Guardar cambios"
                etName.setText(business.name)
                etLocation.setText(business.location)
                etDistance.setText(business.distance)
                spinnerCategory.setSelection(viewModel.getCategories().indexOfFirst { it.name == business.category }.coerceAtLeast(0))
                switchOpen.isChecked = business.isOpen
                val coordinateText = if (business.latitude != null && business.longitude != null) {
                    "📍 Lat: ${business.latitude}, Lng: ${business.longitude}"
                } else {
                    "📍 Coordenadas guardadas no disponibles"
                }
                findViewById<TextView>(R.id.tv_selected_coords).text = coordinateText
                val lat = business.latitude
                val lng = business.longitude
                if (lat != null && lng != null) {
                    pendingCoordinates = lat to lng
                    initializePickerLocation(lat, lng)
                }
            }
        }
        viewModel.isOpen.observe(this) { switchOpen.isChecked = it }

        viewModel.accessState.observe(this) { state ->
            when (state) {
                is AccessState.Checking -> {
                    progressBar.visibility = View.VISIBLE
                    btnSubmit.isEnabled = false
                    etName.isEnabled = false
                    etLocation.isEnabled = false
                    etDistance.isEnabled = false
                    etDescription.isEnabled = false
                    spinnerCategory.isEnabled = false
                }
                is AccessState.Allowed -> {
                    progressBar.visibility = View.GONE
                    btnSubmit.isEnabled = true
                    etName.isEnabled = true
                    etLocation.isEnabled = true
                    etDistance.isEnabled = true
                    etDescription.isEnabled = true
                    spinnerCategory.isEnabled = true
                }
                is AccessState.Denied -> {
                    Toast.makeText(this, state.message, Toast.LENGTH_LONG).show()
                    finish()
                }
                is AccessState.Error -> {
                    Toast.makeText(this, state.message, Toast.LENGTH_LONG).show()
                    finish()
                }
            }
        }

        viewModel.isLoading.observe(this) { isLoading ->
            if (viewModel.accessState.value is AccessState.Allowed) {
                progressBar.visibility = if (isLoading) View.VISIBLE else View.GONE
                btnSubmit.isEnabled = !isLoading
                btnSubmit.text = if (isLoading) "" else if (viewModel.isEditing) "Guardar cambios" else "Registrar negocio"
            }
        }

        viewModel.registrationResult.observe(this) { result ->
            tvStatus.visibility = View.GONE
            when (result) {
                is FirestoreResult.Success -> {
                    Toast.makeText(
                        this,
                        if (viewModel.isEditing) "Cambios guardados correctamente." else "¡Negocio registrado! Quedará pendiente de aprobación",
                        Toast.LENGTH_LONG
                    ).show()
                    finish()
                }
                is FirestoreResult.PermissionDenied -> {
                    tvStatus.visibility = View.VISIBLE
                    tvStatus.text = "Acceso denegado: cuenta no autorizada o rechazada."
                }
                is FirestoreResult.NetworkError -> {
                    tvStatus.visibility = View.VISIBLE
                    tvStatus.text = "Error de conexión. Comprueba tu red."
                }
                is FirestoreResult.Empty -> {
                    tvStatus.visibility = View.VISIBLE
                    tvStatus.text = "No se pudo completar el registro."
                }
                is FirestoreResult.UnknownError -> {
                    tvStatus.visibility = View.VISIBLE
                    tvStatus.text = result.exception.localizedMessage ?: "Ocurrió un error inesperado."
                }
            }
        }
    }
}

class AndroidBridge(private val onLocationSelected: (Double, Double) -> Unit) {
    @JavascriptInterface
    fun onLocationSelected(latStr: String, lngStr: String) {
        try {
            val lat = latStr.toDouble()
            val lng = lngStr.toDouble()
            onLocationSelected(lat, lng)
        } catch (e: Exception) {
            // ignore invalid parsing
        }
    }
}
