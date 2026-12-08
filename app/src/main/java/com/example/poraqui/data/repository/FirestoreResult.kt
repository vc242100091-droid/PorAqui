package com.example.poraqui.data.repository

sealed class FirestoreResult<out T> {
    data class Success<out T>(val data: T) : FirestoreResult<T>()
    object Empty : FirestoreResult<Nothing>()
    object PermissionDenied : FirestoreResult<Nothing>()
    data class NetworkError(val exception: Exception) : FirestoreResult<Nothing>()
    data class UnknownError(val exception: Exception) : FirestoreResult<Nothing>()
}
