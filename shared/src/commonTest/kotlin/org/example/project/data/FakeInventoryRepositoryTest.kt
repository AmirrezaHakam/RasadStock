package org.example.project.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import org.example.project.domain.model.DispatchDraftLine
import org.example.project.domain.model.MovementType

class FakeInventoryRepositoryTest {

    @Test
    fun dispatchSubmissionCreatesImmutableNegativeMovementsAndLowersStock() = runTest {
        val repo = FakeInventoryRepository()

        val before = repo.getReorderSummary().getOrThrow().first { it.itemId == "item-milk" }.currentStock
        val dispatchId = repo.submitShiftDispatch(
            shiftLabel = "شیفت صبح",
            note = "ارسال به بار",
            lines = listOf(
                DispatchDraftLine(
                    itemId = "item-milk",
                    itemName = "شیر پرچرب",
                    baseUnit = "میلی‌لیتر",
                    quantityBase = 2000.0,
                    displaySummary = "۲ بطری",
                ),
            ),
        ).getOrThrow()

        val dispatches = repo.getRecentDispatches().getOrThrow()
        val dispatch = dispatches.first { it.id == dispatchId }
        assertEquals("شیفت صبح", dispatch.shiftLabel)
        assertEquals(1, dispatch.lines.size)
        assertEquals(MovementType.WITHDRAWAL, dispatch.lines.single().movementType)
        assertEquals(-2000.0, dispatch.lines.single().deltaBase)

        val after = repo.getReorderSummary().getOrThrow().first { it.itemId == "item-milk" }.currentStock
        assertEquals(before - 2000.0, after)
    }

    @Test
    fun rejectsEmptyOrNonPositiveDrafts() = runTest {
        val repo = FakeInventoryRepository()

        val empty = repo.submitShiftDispatch("شیفت شب", null, emptyList())
        assertTrue(empty.isFailure)

        val nonPositive = repo.submitShiftDispatch(
            shiftLabel = "شیفت شب",
            note = null,
            lines = listOf(
                DispatchDraftLine("item-milk", "شیر پرچرب", "میلی‌لیتر", 0.0, "۰"),
            ),
        )
        assertTrue(nonPositive.isFailure)
    }

    @Test
    fun managerAdjustmentsUpdateStock() = runTest {
        val repo = FakeInventoryRepository(initialUser = FakeInventoryRepository.DEFAULT_MANAGER)
        val before = repo.getReorderSummary().getOrThrow().first { it.itemId == "item-beans" }.currentStock

        val restock = repo.recordManagerAdjustment("item-beans", 1500.0, MovementType.RESTOCK, "خرید")
        val audit = repo.recordManagerAdjustment("item-beans", -200.0, MovementType.AUDIT, "شمارش")
        assertTrue(restock.isSuccess)
        assertTrue(audit.isSuccess)

        val after = repo.getReorderSummary().getOrThrow().first { it.itemId == "item-beans" }.currentStock
        assertEquals(before + 1300.0, after)
    }

    @Test
    fun rejectsInvalidAdjustments() = runTest {
        val repo = FakeInventoryRepository(initialUser = FakeInventoryRepository.DEFAULT_MANAGER)

        assertTrue(repo.recordManagerAdjustment("item-beans", 100.0, MovementType.WITHDRAWAL, null).isFailure)
        assertTrue(repo.recordManagerAdjustment("item-beans", -100.0, MovementType.RESTOCK, null).isFailure)
        assertTrue(repo.recordManagerAdjustment("item-beans", 0.0, MovementType.AUDIT, null).isFailure)
    }
}
