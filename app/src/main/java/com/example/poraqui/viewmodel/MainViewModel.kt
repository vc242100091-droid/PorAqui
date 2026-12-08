package com.example.poraqui.viewmodel

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.poraqui.data.model.Business
import com.example.poraqui.data.model.Category
import com.example.poraqui.data.repository.BusinessRepository
import com.example.poraqui.data.repository.FirestoreResult
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class MainViewModel(
    private val repository: BusinessRepository = BusinessRepository(),
    private val auth: FirebaseAuth = FirebaseAuth.getInstance()
) : ViewModel() {

    private val _userName = MutableLiveData<String>()
    val userName: LiveData<String> get() = _userName

    private val _userInitial = MutableLiveData<String>()
    val userInitial: LiveData<String> get() = _userInitial

    private val _categories = MutableLiveData<List<Category>>()
    val categories: LiveData<List<Category>> get() = _categories

    private val _businesses = MutableLiveData<List<Business>>()
    val businesses: LiveData<List<Business>> get() = _businesses

    private val allBusinesses = mutableListOf<Business>()
    private var currentQuery = ""
    private var businessesJob: Job? = null
    private var hasRealData = false

    init {
        loadUserData()
        loadHomeData()
    }

    private fun loadUserData() {
        val currentUser = auth.currentUser
        val name = when {
            currentUser?.displayName?.isNotBlank() == true -> currentUser.displayName!!
            currentUser?.email?.isNotBlank() == true -> currentUser.email!!.substringBefore("@").replaceFirstChar { it.uppercase() }
            else -> "Sofía"
        }
        _userName.value = name
        _userInitial.value = name.take(1).uppercase()
    }

    private fun loadHomeData() {
        _categories.value = repository.getCategories()
        if (businessesJob?.isActive == true) return
        businessesJob = viewModelScope.launch {
            repository.observeNearbyBusinesses().collect { result ->
                when (result) {
                    is FirestoreResult.Success -> {
                        hasRealData = true
                        allBusinesses.clear()
                        allBusinesses.addAll(result.data)
                        applySearchFilter()
                    }
                    is FirestoreResult.Empty -> {
                        allBusinesses.clear()
                        if (!hasRealData) {
                            allBusinesses.addAll(repository.getDemoBusinesses())
                        }
                        applySearchFilter()
                    }
                    is FirestoreResult.NetworkError,
                    is FirestoreResult.UnknownError -> {
                        if (!hasRealData) {
                            allBusinesses.clear()
                            allBusinesses.addAll(repository.getDemoBusinesses())
                            applySearchFilter()
                        }
                    }
                    is FirestoreResult.PermissionDenied -> {
                        hasRealData = false
                        allBusinesses.clear()
                        applySearchFilter()
                    }
                }
            }
        }
    }

    fun filterBusinesses(query: String) {
        currentQuery = query.trim()
        applySearchFilter()
    }

    private fun applySearchFilter() {
        _businesses.value = if (currentQuery.isEmpty()) {
            allBusinesses.toList()
        } else {
            allBusinesses.filter {
                it.name.contains(currentQuery, ignoreCase = true) ||
                        it.category.contains(currentQuery, ignoreCase = true) ||
                        it.location.contains(currentQuery, ignoreCase = true)
            }
        }
    }
}