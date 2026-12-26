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
    val sku: String? = null,
    @SerialName("branch_id") val branchId: String? = null,
    @SerialName("is_active") val isActive: Boolean = true,
    @SerialName("is_frequent") val isFrequent: Boolean = false,
    val aliases: List<String> = emptyList(),
    val presets: List<UnitPreset> = emptyList(),
)
