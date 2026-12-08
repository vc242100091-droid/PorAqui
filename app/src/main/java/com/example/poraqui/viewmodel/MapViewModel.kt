package com.example.poraqui.viewmodel

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.poraqui.data.model.Business
import com.example.poraqui.data.repository.BusinessRepository
import com.example.poraqui.data.repository.FirestoreResult
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class MapViewModel(
    private val repository: BusinessRepository = BusinessRepository()
) : ViewModel() {

    private val _businesses = MutableLiveData<List<Business>>()
    val businesses: LiveData<List<Business>> get() = _businesses

    private val _selectedBusiness = MutableLiveData<Business>()
    val selectedBusiness: LiveData<Business> get() = _selectedBusiness

    private val _mapHeaderTitle = MutableLiveData("Negocios cerca de Sonsonate")
    val mapHeaderTitle: LiveData<String> get() = _mapHeaderTitle

    private val _radiusText = MutableLiveData("Radio actual: 3.5 km")
    val radiusText: LiveData<String> get() = _radiusText

    private val allBusinesses = mutableListOf<Business>()
    private var businessesJob: Job? = null
    private var hasRealData = false

    init {
        startObservingBusinesses()
    }

    private fun startObservingBusinesses() {
        if (businessesJob?.isActive == true) return
        businessesJob = viewModelScope.launch {
            repository.observeNearbyBusinesses().collect { result ->
                val businessesList = when (result) {
                    is FirestoreResult.Success -> {
                        hasRealData = true
                        result.data
                    }
                    is FirestoreResult.Empty -> {
                        if (hasRealData) emptyList() else repository.getDemoBusinesses()
                    }
                    is FirestoreResult.NetworkError,
                    is FirestoreResult.UnknownError -> {
                        if (hasRealData) return@collect else repository.getDemoBusinesses()
                    }
                    is FirestoreResult.PermissionDenied -> {
                        hasRealData = false
                        emptyList()
                    }
                }

                allBusinesses.clear()
                allBusinesses.addAll(businessesList)

                val validBusinesses = businessesList.filter { b ->
                    isValidCoordinates(b.latitude, b.longitude)
                }

                _businesses.value = validBusinesses

                val currentSelectedId = _selectedBusiness.value?.id
                val preserved = if (currentSelectedId != null) {
                    businessesList.find { it.id == currentSelectedId }
                } else {
                    null
                }
                val nextSelected = preserved
                    ?: validBusinesses.firstOrNull()
                    ?: businessesList.firstOrNull()
                if (nextSelected != null) {
                    _selectedBusiness.value = nextSelected
                }
            }
        }
    }

    fun selectBusinessById(id: String) {
        val cleanId = id.trim()
        if (cleanId.isEmpty()) return
        val found = allBusinesses.find { it.id == cleanId }
        if (found != null) {
            _selectedBusiness.value = found
        }
    }

    companion object {
        fun isValidCoordinates(latitude: Double?, longitude: Double?): Boolean {
            if (latitude == null || longitude == null) return false
            if (latitude.isNaN() || longitude.isNaN() || latitude.isInfinite() || longitude.isInfinite()) {
                return false
            }
            if (latitude !in -90.0..90.0 || longitude !in -180.0..180.0) return false
            return !(latitude == 0.0 && longitude == 0.0)
        }
    }

    fun selectBusinessByName(name: String) {
        val found = allBusinesses.find { it.name.contains(name, ignoreCase = true) }
        if (found != null) {
            _selectedBusiness.value = found
        }
    }
}
