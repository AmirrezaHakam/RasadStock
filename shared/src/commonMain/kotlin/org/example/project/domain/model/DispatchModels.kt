package org.example.project.domain.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class MovementType {
    @SerialName("WITHDRAWAL")
    WITHDRAWAL,

    @SerialName("DISPATCH")
    DISPATCH,

    @SerialName("RESTOCK")
    RESTOCK,

    @SerialName("AUDIT")
    AUDIT,

    @SerialName("OPENING_BALANCE")
    OPENING_BALANCE,
}

fun MovementType.toPersianLabel(): String = when (this) {
    MovementType.WITHDRAWAL -> "خروج انبار"
    MovementType.DISPATCH -> "حواله انبار"
    MovementType.RESTOCK -> "شارژ انبار"
    MovementType.AUDIT -> "شمارش انبار"
    MovementType.OPENING_BALANCE -> "موجودی اولیه"
}

@Serializable
data class DispatchDraftLine(
    val itemId: String,
    val itemName: String,
    val baseUnit: String,
    val quantityBase: Double,
    val displaySummary: String,
)

@Serializable
data class VoucherShift(
    @SerialName("shift_date") val dateIso: String,
    @SerialName("shift_type") val slot: ShiftSlot,
)

@Serializable
data class StockMovementRecord(
    val id: String,
    @SerialName("item_id") val itemId: String,
    @SerialName("item_name") val itemName: String = "",
    @SerialName("dispatch_id") val dispatchId: String? = null,
    @SerialName("batch_id") val batchId: String? = null,
    @SerialName("delta_base") val deltaBase: Double,
    @SerialName("movement_type") val movementType: MovementType,
    @SerialName("reported_by") val reportedBy: String,
    val note: String? = null,
    @SerialName("created_at") val createdAtIso: String? = null,
    @SerialName("branch_id") val branchId: String? = null,
    @SerialName("shift_vouchers") val voucherShift: VoucherShift? = null,
    @SerialName("reported_by_name") val reportedByName: String = "",
)

@Serializable
data class ShiftDispatchRecord(
    val id: String,
    @SerialName("shift_label") val shiftLabel: String,
    @SerialName("submitted_by") val submittedBy: String,
    @SerialName("submitted_by_name") val submittedByName: String = "",
    val note: String? = null,
    @SerialName("submitted_at") val submittedAtIso: String? = null,
    val lines: List<StockMovementRecord> = emptyList(),
    val context: ActiveShiftContext? = null,
    @SerialName("branch_id") val branchId: String? = null,
    @SerialName("is_delayed") val isDelayed: Boolean = false,
)
