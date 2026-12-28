package org.example.project.domain.util

import org.example.project.domain.model.MovementType
import org.example.project.domain.model.ShiftItem
import org.example.project.domain.model.ShiftList
import org.example.project.domain.model.ShiftSlot
import org.example.project.domain.model.StockMovementRecord

internal data class FinalizedShift(
    val id: String,
    val date: String,
    val slot: ShiftSlot,
    val finalizedAt: String,
    val supervisor: String,
    val items: List<ShiftItem>,
)

internal fun List<ShiftItem>.shiftTotals(): List<ShiftItem> =
    groupBy { it.itemId }.values.map { lines ->
        lines.first().copy(quantity = lines.sumOf { it.quantity })
    }.sortedBy { it.name }

// The database allows one voucher per branch/date/slot, alongside older dispatches.
internal suspend fun mergeShiftLists(
    branch: String,
    dispatches: List<ShiftList>,
    vouchers: List<FinalizedShift>,
    dispatchItems: suspend (ShiftList) -> List<ShiftItem>,
): List<ShiftList> {
    val cards = dispatches.associateBy { it.date to it.slot }.toMutableMap()
    for (voucher in vouchers) {
        val key = voucher.date to voucher.slot
        val previous = cards[key]
        val items = if (previous == null) voucher.items.sortedBy { it.name }
            else (dispatchItems(previous) + voucher.items).shiftTotals()
        cards[key] = finalizedShiftCard(
            branch, voucher.id, voucher.date, voucher.slot, voucher.finalizedAt, voucher.supervisor,
            previous, items.size, items,
        )
    }
    return cards.values.sortedByDescending { it.lastUpdated }
}

internal fun finalizedShiftCard(
    branch: String, id: String, date: String, slot: ShiftSlot, finalizedAt: String, supervisor: String,
    previous: ShiftList?, itemCount: Int, items: List<ShiftItem>? = null,
): ShiftList {
    val finalized = requireNotNull(parseInstantOrNull(finalizedAt))
    val delayed = localShiftTime(finalized, "Asia/Tehran").date.toString() > date
    val newerDispatch = previous?.takeIf { (parseInstantOrNull(it.lastUpdated) ?: finalized) > finalized }
    return ShiftList(
        branchId = branch, date = date, slot = slot,
        supervisorName = newerDispatch?.supervisorName?.takeIf { it.isNotBlank() }
            ?: supervisor.ifBlank { previous?.supervisorName.orEmpty() },
        lastUpdated = newerDispatch?.lastUpdated ?: finalizedAt,
        submissions = (previous?.submissions ?: 0) + 1,
        itemCount = itemCount,
        totalQuantity = items?.sumOf { it.quantity },
        hasDelayedEntry = delayed || previous?.hasDelayedEntry == true,
        voucherId = id,
        consolidatedItems = items,
    )
}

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
        val title: String get() = shift?.let { "حواله خروج • ${it.slot.label}" } ?: "حواله تجمیعی"
        val reporterName: String = lines.firstOrNull { it.reportedBy == reportedBy && it.reportedByName.isNotBlank() }
            ?.reportedByName?.trim() ?: "نامشخص"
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
fun groupMovementsForHistory(
    movements: List<StockMovementRecord>,
    shiftLists: List<ShiftList> = emptyList(),
): List<HistoryFeedEntry> {
    val displayedBatches = shiftLists.mapNotNull { it.voucherId }.toSet()
    val groupedDispatches = linkedMapOf<String, MutableList<StockMovementRecord>>()
    val singles = mutableListOf<HistoryFeedEntry.SingleMovement>()

    for (movement in movements) {
        val batchId = movement.batchId?.takeIf { it.isNotBlank() }
        if (movement.movementType == MovementType.DISPATCH && batchId != null) {
            if (batchId in displayedBatches) continue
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
