package org.example.project.domain.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class UnitPreset(
    val id: String,
    @SerialName("item_id") val itemId: String,
    val label: String,
    @SerialName("multiplier_to_base") val multiplierToBase: Double,
    @SerialName("sort_order") val sortOrder: Int = 0,
)
