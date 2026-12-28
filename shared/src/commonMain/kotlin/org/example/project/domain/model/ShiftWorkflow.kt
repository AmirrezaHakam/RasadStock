package org.example.project.domain.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

@Serializable
enum class ShiftSlot(val label: String) {
    MORNING("شیفت صبح"), NIGHT("شیفت شب");

    companion object {
        fun atHour(hour: Int) = if (hour < 16) MORNING else NIGHT
    }
}

@Serializable
data class ShiftSupervisor(
    val id: String,
    @SerialName("branch_id") val branchId: String,
    @SerialName("full_name") val fullName: String,
    @SerialName("is_active") val isActive: Boolean = true,
)

@Serializable
data class ActiveShiftContext(
    val branchId: String,
    val shiftDateIso: String,
    val shiftSlot: ShiftSlot,
    val supervisorId: String?,
    val supervisorName: String,
    val confirmedDuring: ShiftSlot = shiftSlot,
    val isDelayed: Boolean = false,
) {
    fun appliesOn(date: String, period: ShiftSlot): Boolean =
        shiftDateIso == date && (confirmedDuring == period || shiftSlot == period)
}

@Serializable
data class ShiftDraft(
    val context: ActiveShiftContext,
    val items: Map<String, DispatchDraftLine>,
    val updatedAtEpochMs: Long,
    val requestId: String,
    val note: String = "",
)

@Serializable
data class ShiftList(
    @SerialName("branch_id") val branchId: String,
    @SerialName("shift_date") val date: String,
    @SerialName("shift_slot") val slot: ShiftSlot,
    @SerialName("supervisor_name") val supervisorName: String,
    @SerialName("last_updated_at") val lastUpdated: String,
    @SerialName("submission_count") val submissions: Int,
    @SerialName("total_distinct_items") val itemCount: Int,
    // Voucher summaries omit quantities until details are requested.
    @SerialName("total_quantity") val totalQuantity: Double?,
    @SerialName("has_delayed_entry") val hasDelayedEntry: Boolean = false,
    @Transient val voucherId: String? = null,
    @Transient val consolidatedItems: List<ShiftItem>? = null,
)

@Serializable
data class ShiftItem(
    @SerialName("item_id") val itemId: String,
    val name: String,
    @SerialName("base_unit") val unit: String,
    val quantity: Double,
)
