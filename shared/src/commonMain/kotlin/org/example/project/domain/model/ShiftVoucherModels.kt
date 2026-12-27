package org.example.project.domain.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class ShiftVoucherStatus {
    @SerialName("OPEN")
    OPEN,

    @SerialName("FINALIZED")
    FINALIZED,
}

@Serializable
data class ShiftVoucherItem(
    val id: String,
    @SerialName("voucher_id") val voucherId: String,
    @SerialName("item_id") val itemId: String,
    @SerialName("qty_base") val qtyBase: Double,
    val note: String? = null,
    @SerialName("updated_by") val updatedBy: String? = null,
    @SerialName("updated_at") val updatedAtIso: String? = null,
)

@Serializable
data class ShiftVoucher(
    val id: String,
    @SerialName("branch_id") val branchId: String,
    @SerialName("shift_date") val shiftDateIso: String,
    @SerialName("shift_type") val shiftType: ShiftSlot,
    val status: ShiftVoucherStatus = ShiftVoucherStatus.OPEN,
    val note: String? = null,
    @SerialName("created_by") val createdBy: String,
    @SerialName("created_at") val createdAtIso: String? = null,
    @SerialName("updated_at") val updatedAtIso: String? = null,
    @SerialName("finalized_by") val finalizedBy: String? = null,
    @SerialName("finalized_at") val finalizedAtIso: String? = null,
    val items: List<ShiftVoucherItem> = emptyList(),
)
