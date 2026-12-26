package org.example.project.domain.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class StockStatus {
    @SerialName("CRITICAL")
    CRITICAL,

    @SerialName("LOW")
    LOW,

    @SerialName("HEALTHY")
    HEALTHY,
}

@Serializable
data class ReorderSummaryItem(
    @SerialName("item_id") val itemId: String,
    val name: String,
    val category: String,
    @SerialName("base_unit") val baseUnit: String,
    @SerialName("safety_stock_base") val safetyStockBase: Double,
    @SerialName("current_stock") val currentStock: Double? = null,
    @SerialName("avg_daily_burn") val avgDailyBurn: Double,
    @SerialName("est_days_remaining") val estDaysRemaining: Double? = null,
    @SerialName("suggested_biweekly_order") val suggestedBiweeklyOrder: Double,
    @SerialName("stock_status") val stockStatus: StockStatus,
    @SerialName("branch_id") val branchId: String? = null,
    @SerialName("is_counted") val isCounted: Boolean = currentStock != null,
) {
    val isUncounted: Boolean get() = !isCounted || currentStock == null
}
