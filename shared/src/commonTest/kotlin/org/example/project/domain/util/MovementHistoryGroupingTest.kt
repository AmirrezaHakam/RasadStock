package org.example.project.domain.util

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import org.example.project.domain.model.MovementType
import org.example.project.domain.model.StockMovementRecord

class MovementHistoryGroupingTest {

    @Test
    fun groupsDispatchMovementsByBatchIdAndKeepsLegacyMovementsSeparate() {
        val movements = listOf(
            StockMovementRecord(
                id = "m1",
                itemId = "item-milk",
                itemName = "شیر پرچرب",
                batchId = "batch-1",
                deltaBase = -2000.0,
                movementType = MovementType.DISPATCH,
                reportedBy = "user-1",
                note = "حواله صبح",
                createdAtIso = "2026-12-28T08:00:00Z",
            ),
            StockMovementRecord(
                id = "m2",
                itemId = "item-beans",
                itemName = "دانه قهوه",
                batchId = "batch-1",
                deltaBase = -500.0,
                movementType = MovementType.DISPATCH,
                reportedBy = "user-1",
                note = "حواله صبح",
                createdAtIso = "2026-12-28T08:00:00Z",
            ),
            StockMovementRecord(
                id = "m3",
                itemId = "item-cup",
                itemName = "لیوان",
                dispatchId = "legacy-d1",
                deltaBase = -10.0,
                movementType = MovementType.WITHDRAWAL,
                reportedBy = "user-2",
                createdAtIso = "2026-12-27T18:00:00Z",
            ),
            StockMovementRecord(
                id = "m4",
                itemId = "item-milk",
                itemName = "شیر پرچرب",
                deltaBase = 5000.0,
                movementType = MovementType.RESTOCK,
                reportedBy = "manager-1",
                createdAtIso = "2026-12-26T10:00:00Z",
            ),
            StockMovementRecord(
                id = "m5",
                itemId = "item-cocoa",
                itemName = "پودر کاکائو",
                deltaBase = 0.0,
                movementType = MovementType.OPENING_BALANCE,
                reportedBy = "manager-1",
                createdAtIso = "2026-12-25T10:00:00Z",
            ),
        )

        val entries = groupMovementsForHistory(movements)
        assertEquals(4, entries.size)

        val first = assertIs<HistoryFeedEntry.ConsolidatedVoucher>(entries[0])
        assertEquals("batch-1", first.batchId)
        assertEquals(2, first.totalLines)
        assertEquals("user-1", first.reportedBy)
        assertEquals("حواله صبح", first.note)
        assertEquals(listOf("دانه قهوه", "شیر پرچرب"), first.lines.map { it.itemName })

        val second = assertIs<HistoryFeedEntry.SingleMovement>(entries[1])
        assertEquals(MovementType.WITHDRAWAL, second.movement.movementType)
        val third = assertIs<HistoryFeedEntry.SingleMovement>(entries[2])
        assertEquals(MovementType.RESTOCK, third.movement.movementType)
        val fourth = assertIs<HistoryFeedEntry.SingleMovement>(entries[3])
        assertEquals(MovementType.OPENING_BALANCE, fourth.movement.movementType)
    }

    @Test
    fun handlesEmptyListAndDispatchWithoutBatchId() {
        assertTrue(groupMovementsForHistory(emptyList()).isEmpty())

        val unbatched = StockMovementRecord(
            id = "m-unbatched",
            itemId = "item-cup",
            itemName = "لیوان",
            batchId = null,
            deltaBase = -5.0,
            movementType = MovementType.DISPATCH,
            reportedBy = "user-1",
            createdAtIso = "2026-12-28T09:00:00Z",
        )
        val entries = groupMovementsForHistory(listOf(unbatched))
        assertEquals(1, entries.size)
        val single = assertIs<HistoryFeedEntry.SingleMovement>(entries.single())
        assertEquals("m-unbatched", single.movement.id)
    }
}
