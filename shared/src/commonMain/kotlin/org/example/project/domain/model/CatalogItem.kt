package org.example.project.domain.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class CatalogItem(
    val id: String,
    val name: String,
    val category: String,
    @SerialName("base_unit") val baseUnit: String,
    @SerialName("safety_stock_base") val safetyStockBase: Double = 0.0,
    val presets: List<UnitPreset> = emptyList(),
)
