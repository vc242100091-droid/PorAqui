package com.example.poraqui.data.repository

import com.example.poraqui.data.model.Business
import com.example.poraqui.data.model.BusinessCreateRequest
import com.example.poraqui.data.model.Category
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

class BusinessRepository(
    private val firestore: FirebaseFirestore = FirebaseFirestore.getInstance(),
    private val auth: FirebaseAuth = FirebaseAuth.getInstance()
) {

    fun getCategories(): List<Category> {
        return listOf(
            Category("1", "Comida", "🍔"),
            Category("2", "Cafeterías", "☕"),
            Category("3", "Ropa", "👗"),
            Category("4", "Belleza", "💇"),
            Category("5", "Servicios", "🔧"),
            Category("6", "Tiendas", "🛒"),
            Category("7", "Hospedaje", "🏨"),
            Category("8", "Otros", "✨")
        )
    }

    fun observeNearbyBusinesses(): Flow<FirestoreResult<List<Business>>> = callbackFlow {
        val registration = firestore.collection("negocios")
            .whereEqualTo("aprobado", true)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    val failure = when (error.code) {
                        FirebaseFirestoreException.Code.PERMISSION_DENIED -> FirestoreResult.PermissionDenied
                        FirebaseFirestoreException.Code.UNAVAILABLE,
                        FirebaseFirestoreException.Code.DEADLINE_EXCEEDED -> FirestoreResult.NetworkError(error)
                        else -> FirestoreResult.UnknownError(error)
                    }
                    trySend(failure)
                    return@addSnapshotListener
                }

                if (snapshot == null || snapshot.isEmpty) {
                    trySend(FirestoreResult.Empty)
                    return@addSnapshotListener
                }

                val list = snapshot.documents.mapNotNull { it.toBusiness() }
                trySend(if (list.isNotEmpty()) FirestoreResult.Success(list) else FirestoreResult.Empty)
            }

        awaitClose { registration.remove() }
    }

    suspend fun getNearbyBusinesses(): FirestoreResult<List<Business>> {
        return try {
            val snapshot = firestore.collection("negocios")
                .whereEqualTo("aprobado", true)
                .get()
                .await()
            if (!snapshot.isEmpty) {
                val list = snapshot.documents.mapNotNull { it.toBusiness() }
                if (list.isNotEmpty()) {
                    FirestoreResult.Success(list)
                } else {
                    FirestoreResult.Empty
                }
            } else {
                FirestoreResult.Empty
            }
        } catch (e: FirebaseFirestoreException) {
            if (e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                FirestoreResult.PermissionDenied
            } else if (e.code == FirebaseFirestoreException.Code.UNAVAILABLE || e.code == FirebaseFirestoreException.Code.DEADLINE_EXCEEDED) {
                FirestoreResult.NetworkError(e)
            } else {
                FirestoreResult.UnknownError(e)
            }
        } catch (e: Exception) {
            FirestoreResult.NetworkError(e)
        }
    }

    suspend fun createBusiness(request: BusinessCreateRequest): FirestoreResult<String> {
        val currentUid = auth.currentUser?.uid ?: return FirestoreResult.PermissionDenied

        if (request.name.isBlank() || request.category.isBlank() || request.location.isBlank()) {
            return FirestoreResult.UnknownError(IllegalArgumentException("Nombre, categoría y ubicación son obligatorios"))
        }

        if (request.latitude !in -90.0..90.0 || request.longitude !in -180.0..180.0 || request.latitude.isNaN() || request.longitude.isNaN() || request.latitude.isInfinite() || request.longitude.isInfinite()) {
            return FirestoreResult.UnknownError(IllegalArgumentException("Coordenadas geográficas inválidas"))
        }

        val documentData = hashMapOf(
            "name" to request.name.trim(),
            "category" to request.category.trim(),
            "location" to request.location.trim(),
            "distance" to request.distance.trim(),
            "iconEmoji" to request.iconEmoji,
            "iconBgColorHex" to request.iconBgColorHex,
            "descripcion" to request.descripcion.trim(),
            "latitude" to request.latitude,
            "longitude" to request.longitude,
            "propietarioUid" to currentUid,
            "aprobado" to false,
            "rating" to 5.0,
            "isOpen" to true,
            "createdAt" to FieldValue.serverTimestamp(),
            "actualizadoEn" to FieldValue.serverTimestamp()
        )

        return try {
            val docRef = firestore.collection("negocios").add(documentData).await()
            FirestoreResult.Success(docRef.id)
        } catch (e: FirebaseFirestoreException) {
            when (e.code) {
                FirebaseFirestoreException.Code.PERMISSION_DENIED -> FirestoreResult.PermissionDenied
                FirebaseFirestoreException.Code.UNAVAILABLE,
                FirebaseFirestoreException.Code.DEADLINE_EXCEEDED -> FirestoreResult.NetworkError(e)
                else -> FirestoreResult.UnknownError(e)
            }
        } catch (e: Exception) {
            FirestoreResult.NetworkError(e)
        }
    }

    suspend fun checkMerchantAccess(): FirestoreResult<Boolean> {
        val currentUid = auth.currentUser?.uid ?: return FirestoreResult.PermissionDenied
        return try {
            val doc = firestore.collection("usuarios").document(currentUid).get().await()
            if (!doc.exists()) {
                return FirestoreResult.PermissionDenied
            }
            val tipoCuenta = doc.getString("tipoCuenta") ?: ""
            val estadoAprobacion = doc.getString("estadoAprobacion") ?: if (tipoCuenta == "negocio") "pendiente" else "aprobado"

            if (tipoCuenta == "negocio" && estadoAprobacion != "rechazado") {
                FirestoreResult.Success(true)
            } else {
                FirestoreResult.PermissionDenied
            }
        } catch (e: FirebaseFirestoreException) {
            if (e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                FirestoreResult.PermissionDenied
            } else if (e.code == FirebaseFirestoreException.Code.UNAVAILABLE || e.code == FirebaseFirestoreException.Code.DEADLINE_EXCEEDED) {
                FirestoreResult.NetworkError(e)
            } else {
                FirestoreResult.UnknownError(e)
            }
        } catch (e: Exception) {
            FirestoreResult.NetworkError(e)
        }
    }

    suspend fun getBusinessesByOwner(): List<Business> {
        val currentUid = auth.currentUser?.uid ?: return emptyList()
        return try {
            firestore.collection("negocios").whereEqualTo("propietarioUid", currentUid)
                .get().await().documents.mapNotNull { it.toBusiness() }
        } catch (e: Exception) {
            emptyList()
        }
    }

    suspend fun updateBusiness(businessId: String, request: BusinessCreateRequest, isOpen: Boolean): FirestoreResult<String> {
        val uid = auth.currentUser?.uid ?: return FirestoreResult.PermissionDenied
        if (businessId.isBlank() || request.name.isBlank() || request.category.isBlank() || request.location.isBlank() ||
            request.latitude !in -90.0..90.0 || request.longitude !in -180.0..180.0 || request.latitude.isNaN() || request.longitude.isNaN() || request.latitude.isInfinite() || request.longitude.isInfinite()) {
            return FirestoreResult.UnknownError(IllegalArgumentException("Revisa los campos obligatorios y la ubicación seleccionada."))
        }
        return try {
            val ref = firestore.collection("negocios").document(businessId)
            val doc = ref.get().await()
            if (!doc.exists() || doc.getString("propietarioUid") != uid) return FirestoreResult.PermissionDenied
            ref.update(mapOf(
                "name" to request.name.trim(), "category" to request.category.trim(), "location" to request.location.trim(),
                "distance" to request.distance.trim(), "isOpen" to isOpen, "iconEmoji" to request.iconEmoji,
                "iconBgColorHex" to request.iconBgColorHex, "descripcion" to request.descripcion.trim(),
                "latitude" to request.latitude, "longitude" to request.longitude,
                "actualizadoEn" to FieldValue.serverTimestamp()
            )).await()
            FirestoreResult.Success(businessId)
        } catch (e: FirebaseFirestoreException) {
            when (e.code) {
                FirebaseFirestoreException.Code.PERMISSION_DENIED -> FirestoreResult.PermissionDenied
                FirebaseFirestoreException.Code.UNAVAILABLE, FirebaseFirestoreException.Code.DEADLINE_EXCEEDED -> FirestoreResult.NetworkError(e)
                else -> FirestoreResult.UnknownError(e)
            }
        } catch (e: Exception) { FirestoreResult.NetworkError(e) }
    }

    private fun DocumentSnapshot.toBusiness(): Business? {
        val name = getString("name") ?: return null
        return Business(
            id = id,
            name = name,
            category = getString("category") ?: "Otros",
            rating = getDouble("rating") ?: 5.0,
            distance = getString("distance") ?: "1 km",
            location = getString("location") ?: "Sonsonate",
            isOpen = getBoolean("isOpen") ?: true,
            iconEmoji = getString("iconEmoji") ?: "✨",
            iconBgColorHex = getString("iconBgColorHex") ?: "#FDE68A",
            isDemo = false,
            latitude = getDouble("latitude"),
            longitude = getDouble("longitude")
        )
    }

    fun saveBusiness(
        name: String,
        category: String,
        location: String,
        iconEmoji: String,
        isOpen: Boolean,
        latitude: Double,
        longitude: Double,
        ownerUid: String?,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        val uid = ownerUid ?: auth.currentUser?.uid
        if (uid == null) {
            onError("Debes iniciar sesión para registrar un negocio.")
            return
        }
        val request = BusinessCreateRequest(
            name = name,
            category = category,
            location = location,
            distance = "1 km",
            iconEmoji = iconEmoji,
            iconBgColorHex = "#DFF3E7",
            descripcion = "",
            latitude = latitude,
            longitude = longitude
        )
        kotlinx.coroutines.MainScope().launch {
            when (val result = createBusiness(request)) {
                is FirestoreResult.Success -> onSuccess()
                else -> onError("No se pudo registrar el negocio.")
            }
        }
    }

    fun getDemoBusinesses(): List<Business> {
        return listOf(
            Business(
                id = "1",
                name = "Cafetería La Esquina",
                category = "Cafeterías",
                rating = 4.8,
                distance = "850 m",
                location = "Centro de Sonsonate",
                isOpen = true,
                iconEmoji = "☕",
                iconBgColorHex = "#FDE68A",
                isDemo = true,
                latitude = 13.7188,
                longitude = -89.7242
            ),
            Business(
                id = "2",
                name = "Pupusería Doña Marta",
                category = "Comida",
                rating = 4.7,
                distance = "1.2 km",
                location = "Colonia El Ángel",
                isOpen = true,
                iconEmoji = "🍔",
                iconBgColorHex = "#FDE68A",
                isDemo = true,
                latitude = 13.7150,
                longitude = -89.7300
            ),
            Business(
                id = "3",
                name = "Estilo & Corte",
                category = "Belleza",
                rating = 4.6,
                distance = "1.7 km",
                location = "Avenida Morazán",
                isOpen = false,
                iconEmoji = "✂️",
                iconBgColorHex = "#C7D2FE",
                isDemo = true,
                latitude = 13.7220,
                longitude = -89.7200
            ),
            Business(
                id = "4",
                name = "Tienda El Ahorro",
                category = "Tiendas",
                rating = 4.8,
                distance = "2.1 km",
                location = "Barrio El Centro",
                isOpen = true,
                iconEmoji = "🛒",
                iconBgColorHex = "#A7F3D0",
                isDemo = true,
                latitude = 13.7160,
                longitude = -89.7280
            ),
            Business(
                id = "5",
                name = "Reparaciones Express",
                category = "Servicios",
                rating = 4.7,
                distance = "2.6 km",
                location = "Calle Principal",
                isOpen = true,
                iconEmoji = "🔧",
                iconBgColorHex = "#C7D2FE",
                isDemo = true,
                latitude = 13.7250,
                longitude = -89.7150
            )
        )
    }
}