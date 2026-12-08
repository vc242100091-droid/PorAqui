package com.example.poraqui.viewmodel

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.poraqui.data.model.BusinessCreateRequest
import com.example.poraqui.data.model.Category
import com.example.poraqui.data.repository.BusinessRepository
import com.example.poraqui.data.repository.FirestoreResult
import kotlinx.coroutines.launch

sealed class AccessState {
    object Checking : AccessState()
    object Allowed : AccessState()
    data class Denied(val message: String) : AccessState()
    data class Error(val message: String) : AccessState()
}

class BusinessRegistrationViewModel(
    private val repository: BusinessRepository = BusinessRepository()
) : ViewModel() {

    private val _accessState = MutableLiveData<AccessState>(AccessState.Checking)
    val accessState: LiveData<AccessState> get() = _accessState

    private val _isLoading = MutableLiveData<Boolean>(false)
    val isLoading: LiveData<Boolean> get() = _isLoading

    private val _registrationResult = MutableLiveData<FirestoreResult<String>>()
    val registrationResult: LiveData<FirestoreResult<String>> get() = _registrationResult

    private val _selectedLatitude = MutableLiveData<Double?>()
    val selectedLatitude: LiveData<Double?> get() = _selectedLatitude

    private val _selectedLongitude = MutableLiveData<Double?>()
    val selectedLongitude: LiveData<Double?> get() = _selectedLongitude
    private val _business = MutableLiveData<com.example.poraqui.data.model.Business?>()
    val business: LiveData<com.example.poraqui.data.model.Business?> get() = _business
    private val _isOpen = MutableLiveData(true)
    val isOpen: LiveData<Boolean> get() = _isOpen
    private var businessId: String? = null

    init {
        verifyMerchantAccess()
    }

    fun verifyMerchantAccess() {
        _accessState.value = AccessState.Checking
        viewModelScope.launch {
            when (val result = repository.checkMerchantAccess()) {
                is FirestoreResult.Success -> {
                    _accessState.value = AccessState.Allowed
                }
                is FirestoreResult.PermissionDenied -> {
                    _accessState.value = AccessState.Denied("Acceso denegado: sección exclusiva para comerciantes activos (pendientes o aprobados).")
                }
                is FirestoreResult.NetworkError -> {
                    _accessState.value = AccessState.Error("Error de conexión al verificar el perfil. Inténtalo de nuevo.")
                }
                else -> {
                    _accessState.value = AccessState.Error("No fue posible verificar las credenciales de la cuenta.")
                }
            }
        }
    }

    fun loadBusiness(id: String) {
        businessId = id
        viewModelScope.launch {
            val business = repository.getBusinessesByOwner().firstOrNull { it.id == id }
            if (business == null) {
                _accessState.value = AccessState.Denied("No se encontró un negocio propio para editar.")
            } else {
                _business.value = business
                _isOpen.value = business.isOpen
                _selectedLatitude.value = business.latitude
                _selectedLongitude.value = business.longitude
            }
        }
    }

    fun setOpen(value: Boolean) { _isOpen.value = value }

    fun updateCoordinates(lat: Double, lng: Double) {
        if (lat in -90.0..90.0 && lng in -180.0..180.0 && !lat.isNaN() && !lng.isNaN() && !lat.isInfinite() && !lng.isInfinite()) {
            _selectedLatitude.value = lat
            _selectedLongitude.value = lng
        }
    }

    fun getCategories(): List<Category> {
        return repository.getCategories()
    }

    val isEditing: Boolean get() = businessId != null

    fun saveBusiness(name: String, category: String, location: String, distance: String, description: String) {
        if (businessId == null) registerBusiness(name, category, location, distance, description) else {
            val lat = _selectedLatitude.value
            val lng = _selectedLongitude.value
            if (name.isBlank() || category.isBlank() || location.isBlank() || lat == null || lng == null) {
                _registrationResult.value = FirestoreResult.UnknownError(IllegalArgumentException("Completa los campos obligatorios y selecciona ubicación.")); return
            }
            _isLoading.value = true
            viewModelScope.launch {
                val request = BusinessCreateRequest(name.trim(), category.trim(), location.trim(), if (distance.isBlank()) "1 km" else distance.trim(), descripcion = description.trim(), latitude = lat, longitude = lng)
                _registrationResult.value = repository.updateBusiness(businessId!!, request, _isOpen.value ?: true)
                _isLoading.value = false
            }
        }
    }

    fun registerBusiness(
        name: String,
        category: String,
        location: String,
        distance: String,
        description: String
    ) {
        val trimmedName = name.trim()
        val trimmedCategory = category.trim()
        val trimmedLocation = location.trim()
        val trimmedDistance = if (distance.isBlank()) "1 km" else distance.trim()
        val trimmedDesc = description.trim()

        if (trimmedName.isEmpty() || trimmedCategory.isEmpty() || trimmedLocation.isEmpty()) {
            _registrationResult.value = FirestoreResult.UnknownError(
                IllegalArgumentException("Por favor completa los campos obligatorios (*)")
            )
            return
        }

        val lat = _selectedLatitude.value
        val lng = _selectedLongitude.value

        if (lat == null || lng == null || lat !in -90.0..90.0 || lng !in -180.0..180.0 || lat.isNaN() || lng.isNaN() || lat.isInfinite() || lng.isInfinite()) {
            _registrationResult.value = FirestoreResult.UnknownError(
                IllegalArgumentException("Por favor selecciona una ubicación válida en el mapa")
            )
            return
        }

        _isLoading.value = true
        viewModelScope.launch {
            val request = BusinessCreateRequest(
                name = trimmedName,
                category = trimmedCategory,
                location = trimmedLocation,
                distance = trimmedDistance,
                descripcion = trimmedDesc,
                latitude = lat,
                longitude = lng
            )
            val result = if (businessId == null) repository.createBusiness(request)
            else repository.updateBusiness(businessId!!, request, _isOpen.value ?: true)
            _isLoading.value = false
            _registrationResult.value = result
        }
    }
}
