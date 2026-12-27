package org.example.project.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import org.example.project.domain.model.ShiftSlot
import org.example.project.domain.model.ShiftVoucherStatus

class ShiftVoucherRepositoryTest {

    @Test
    fun getOrCreateReturnsSameOpenVoucherForSameShift() = runTest {
        val repo = FakeInventoryRepository()
        val branch = FakeInventoryRepository.DEFAULT_BRANCH_ID

        val first = repo.getOrCreateOpenShiftVoucher(branch, "2026-12-28", ShiftSlot.MORNING, "حواله صبح").getOrThrow()
        val second = repo.getOrCreateOpenShiftVoucher(branch, "2026-12-28", ShiftSlot.MORNING, "یادداشت دیگر").getOrThrow()

        assertEquals(first.id, second.id)
        assertEquals(ShiftVoucherStatus.OPEN, second.status)
        assertEquals("حواله صبح", second.note)

        val night = repo.getOrCreateOpenShiftVoucher(branch, "2026-12-28", ShiftSlot.NIGHT).getOrThrow()
        assertTrue(night.id != first.id)
    }

    @Test
    fun upsertReplacesExistingItemQuantityWithoutDuplicateLines() = runTest {
        val repo = FakeInventoryRepository()
        val branch = FakeInventoryRepository.DEFAULT_BRANCH_ID

        val voucher = repo.getOrCreateOpenShiftVoucher(branch, "2026-12-28", ShiftSlot.MORNING).getOrThrow()
        val initial = repo.upsertVoucherItem(voucher.id, "item-milk", 1000.0, "اولیه").getOrThrow()
        repo.upsertVoucherItem(voucher.id, "item-beans", 500.0, "دانه").getOrThrow()
        val updated = repo.upsertVoucherItem(voucher.id, "item-milk", 2500.0, "اصلاح شده").getOrThrow()

        assertEquals(initial.id, updated.id)
        assertEquals(2500.0, updated.qtyBase)
        assertEquals("اصلاح شده", updated.note)

        val reloaded = repo.getOrCreateOpenShiftVoucher(branch, "2026-12-28", ShiftSlot.MORNING).getOrThrow()
        assertEquals(2, reloaded.items.size)
        val milkLine = reloaded.items.single { it.itemId == "item-milk" }
        assertEquals(2500.0, milkLine.qtyBase)
        assertEquals("اصلاح شده", milkLine.note)
    }

    @Test
    fun removeVoucherItemDeletesLineWhileOpen() = runTest {
        val repo = FakeInventoryRepository()
        val branch = FakeInventoryRepository.DEFAULT_BRANCH_ID

        val voucher = repo.getOrCreateOpenShiftVoucher(branch, "2026-12-28", ShiftSlot.MORNING).getOrThrow()
        repo.upsertVoucherItem(voucher.id, "item-milk", 1000.0).getOrThrow()
        repo.upsertVoucherItem(voucher.id, "item-cup", 50.0).getOrThrow()

        repo.removeVoucherItem(voucher.id, "item-milk").getOrThrow()
        val reloaded = repo.getOrCreateOpenShiftVoucher(branch, "2026-12-28", ShiftSlot.MORNING).getOrThrow()
        assertEquals(1, reloaded.items.size)
        assertEquals("item-cup", reloaded.items.single().itemId)
    }

    @Test
    fun finalizeRejectsEmptyVoucherAndKeepsItOpen() = runTest {
        val repo = FakeInventoryRepository()
        val branch = FakeInventoryRepository.DEFAULT_BRANCH_ID

        val voucher = repo.getOrCreateOpenShiftVoucher(branch, "2026-12-28", ShiftSlot.MORNING).getOrThrow()
        val result = repo.finalizeShiftVoucher(voucher.id)

        assertTrue(result.isFailure)
        val stillOpen = repo.getOrCreateOpenShiftVoucher(branch, "2026-12-28", ShiftSlot.MORNING).getOrThrow()
        assertEquals(ShiftVoucherStatus.OPEN, stillOpen.status)
    }

    @Test
    fun finalizeLocksVoucherWritesDispatchMovementsAndLowersStock() = runTest {
        val repo = FakeInventoryRepository(nowIso = { "2026-12-28T08:00:00Z" })
        val branch = FakeInventoryRepository.DEFAULT_BRANCH_ID
        val milkBefore = assertNotNull(repo.getReorderSummary().getOrThrow().single { it.itemId == "item-milk" }.currentStock)
        val beansBefore = assertNotNull(repo.getReorderSummary().getOrThrow().single { it.itemId == "item-beans" }.currentStock)

        val voucher = repo.getOrCreateOpenShiftVoucher(branch, "2026-12-28", ShiftSlot.MORNING).getOrThrow()
        repo.upsertVoucherItem(voucher.id, "item-milk", 2000.0).getOrThrow()
        repo.upsertVoucherItem(voucher.id, "item-beans", 500.0).getOrThrow()
        // Update milk line before finalizing to confirm only consolidated total is deducted
        repo.upsertVoucherItem(voucher.id, "item-milk", 3000.0).getOrThrow()

        val finalized = repo.finalizeShiftVoucher(voucher.id).getOrThrow()
        assertEquals(ShiftVoucherStatus.FINALIZED, finalized.status)
        assertNotNull(finalized.finalizedAtIso)
        assertEquals(FakeInventoryRepository.DEFAULT_STAFF.id, finalized.finalizedBy)

        val milkAfter = assertNotNull(repo.getReorderSummary().getOrThrow().single { it.itemId == "item-milk" }.currentStock)
        val beansAfter = assertNotNull(repo.getReorderSummary().getOrThrow().single { it.itemId == "item-beans" }.currentStock)
        assertEquals(milkBefore - 3000.0, milkAfter)
        assertEquals(beansBefore - 500.0, beansAfter)

        // Further edits, removals, re-creation, and re-finalization must all fail once finalized.
        assertTrue(repo.upsertVoucherItem(voucher.id, "item-cup", 10.0).isFailure)
        assertTrue(repo.removeVoucherItem(voucher.id, "item-milk").isFailure)
        assertTrue(repo.finalizeShiftVoucher(voucher.id).isFailure)
        assertTrue(repo.getOrCreateOpenShiftVoucher(branch, "2026-12-28", ShiftSlot.MORNING).isFailure)
    }

    @Test
    fun upsertRejectsNonPositiveOrNonFiniteQuantities() = runTest {
        val repo = FakeInventoryRepository()
        val branch = FakeInventoryRepository.DEFAULT_BRANCH_ID
        val voucher = repo.getOrCreateOpenShiftVoucher(branch, "2026-12-28", ShiftSlot.MORNING).getOrThrow()

        for (invalid in listOf(0.0, -5.0, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY)) {
            assertTrue(repo.upsertVoucherItem(voucher.id, "item-milk", invalid).isFailure)
        }
    }
}
