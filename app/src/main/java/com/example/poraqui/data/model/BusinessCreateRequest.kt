package com.example.poraqui.data.model

data class BusinessCreateRequest(
    val name: String,
    val category: String,
    val location: String,
    val distance: String = "1 km",
    val iconEmoji: String = "✨",
    val iconBgColorHex: String = "#FDE68A",
    val descripcion: String = "",
    val latitude: Double,
    val longitude: Double
)
