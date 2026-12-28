package org.example.project.domain.util

import org.example.project.domain.model.MovementType
import org.example.project.domain.model.StockMovementRecord

sealed interface HistoryFeedEntry {
    val key: String
    val sortTimestampIso: String

    data class ConsolidatedVoucher(
        val batchId: String,
        val reportedBy: String,
        val createdAtIso: String,
        val lines: List<StockMovementRecord>,
    ) : HistoryFeedEntry {
        override val key: String = "voucher-$batchId"
        override val sortTimestampIso: String = createdAtIso
        val shift = lines.firstNotNullOfOrNull { it.voucherShift }
        val title: String get() = shift?.let { "حواله ${it.slot.label}" } ?: "حواله شیفت"
        val shiftDate: String? get() = shift?.let { formatShiftDate(it.dateIso) }
        val totalLines: Int get() = lines.size
        val note: String? get() = lines.firstOrNull { !it.note.isNullOrBlank() }?.note
    }

    data class SingleMovement(
        val movement: StockMovementRecord,
    ) : HistoryFeedEntry {
        override val key: String = "mov-${movement.id}"
        override val sortTimestampIso: String = movement.createdAtIso.orEmpty()
    }
}

/**
 * Groups `MovementType.DISPATCH` movements sharing the same non-null `batchId` into a single
 * consolidated voucher entry, while keeping legacy `WITHDRAWAL`, `RESTOCK`, `AUDIT`, and
 * `OPENING_BALANCE` movements as individual rows.
 */
fun groupMovementsForHistory(movements: List<StockMovementRecord>): List<HistoryFeedEntry> {
    val groupedDispatches = linkedMapOf<String, MutableList<StockMovementRecord>>()
    val singles = mutableListOf<HistoryFeedEntry.SingleMovement>()

    for (movement in movements) {
        val batchId = movement.batchId?.takeIf { it.isNotBlank() }
        if (movement.movementType == MovementType.DISPATCH && batchId != null) {
            groupedDispatches.getOrPut(batchId) { mutableListOf() }.add(movement)
        } else {
            singles += HistoryFeedEntry.SingleMovement(movement)
        }
    }

    val voucherEntries = groupedDispatches.map { (batchId, lines) ->
        val latest = lines.maxByOrNull { it.createdAtIso.orEmpty() } ?: lines.first()
        HistoryFeedEntry.ConsolidatedVoucher(
            batchId = batchId,
            reportedBy = latest.reportedBy,
            createdAtIso = latest.createdAtIso.orEmpty(),
            lines = lines.sortedBy { it.itemName.ifBlank { it.itemId } },
        )
    }

    return (voucherEntries + singles).sortedByDescending { it.sortTimestampIso }
}
