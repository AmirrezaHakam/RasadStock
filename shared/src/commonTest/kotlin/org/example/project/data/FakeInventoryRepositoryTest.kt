package org.example.project.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import org.example.project.domain.model.ActiveShiftContext
import org.example.project.domain.model.ShiftSlot
import org.example.project.domain.util.localShiftTime
import kotlin.time.Instant
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.minus
import org.example.project.domain.model.CatalogImportRow
import org.example.project.domain.model.CatalogItemDraft
import org.example.project.domain.model.DispatchDraftLine
import org.example.project.domain.model.MovementType

class FakeInventoryRepositoryTest {

    @Test
    fun itemOutflowUsesShiftDatesAndFillsTheWholeWindow() = runTest {
        val timestamp = "2026-03-20T09:00:00Z"
        val repo = FakeInventoryRepository(initialUser = FakeInventoryRepository.DEFAULT_MANAGER, nowIso = { timestamp })
        val today = localShiftTime(Instant.parse(timestamp)).date
        val yesterday = today.minus(1, DateTimeUnit.DAY).toString()
        val item = "item-cup"
        suspend fun submit(date: String, slot: ShiftSlot, vararg quantities: Double) {
            val context = ActiveShiftContext(FakeInventoryRepository.DEFAULT_BRANCH_ID, date, slot, null, "مریم")
            repo.submitShiftDispatch(slot.label, null,
                quantities.map { DispatchDraftLine(item, "لیوان", "عدد", it, "عدد") }, context).getOrThrow()
        }
        submit(yesterday, ShiftSlot.MORNING, 2.0, 3.0)
        submit(yesterday, ShiftSlot.NIGHT, 4.0)
        submit(today.toString(), ShiftSlot.NIGHT, 3.0)
        submit(today.minus(3, DateTimeUnit.DAY).toString(), ShiftSlot.NIGHT, 10.0)
        repo.recordManagerAdjustment(item, 12.0, MovementType.RESTOCK, null).getOrThrow()

        val report = repo.getItemOutflowReport(item, 3).getOrThrow()
        assertEquals(3, report.daysWindow)
        assertEquals(item, report.itemId)
        assertEquals((2 downTo 0).map { today.minus(it, DateTimeUnit.DAY).toString() }, report.points.map { it.dateIso })
        assertEquals(listOf(0.0, 9.0, 3.0), report.points.map { it.totalQuantity })
        assertEquals(listOf(0, 2, 1), report.points.map { it.dispatchCount })
        assertEquals(12.0, report.totalOutflow)
        assertEquals(4.0, report.avgDailyOutflow)
        assertEquals(report.points[1], report.peakPoint)
        assertEquals(5.0, report.points[1].morningQuantity)
        assertEquals(4.0, report.points[1].nightQuantity)
        assertEquals(5.0, report.morningTotal)
        assertEquals(7.0, report.nightTotal)
        repo.setActiveBranch(FakeInventoryRepository.SECOND_BRANCH_ID).getOrThrow()
        assertEquals(null, repo.getItemOutflowReport(item, 3).getOrThrow().peakPoint)
    }

    @Test
    fun legacyWithdrawalsUseTehranDateAndIgnoreOtherItems() = runTest {
        var clock = "2026-03-19T21:15:00Z"
        val repo = FakeInventoryRepository(nowIso = { clock })
        val lines = listOf(
            DispatchDraftLine("item-cup", "لیوان", "عدد", 3.0, ""),
            DispatchDraftLine("item-beans", "قهوه", "گرم", 20.0, ""),
        )
        repo.submitShiftDispatch("شیفت عصر", null, lines).getOrThrow()
        clock = "2026-03-21T12:00:00Z"
        val report = repo.getItemOutflowReport("item-cup", 4).getOrThrow()
        assertEquals(3.0, report.totalOutflow)
        assertEquals(3.0, report.nightTotal)
        assertEquals(0.0, report.morningTotal)
        assertEquals("2026-03-20", report.peakPoint?.dateIso)
    }

    @Test
    fun unitPresetWritesRequireAnAdminAndAnItemInTheActiveBranch() = runTest {
        val repo = FakeInventoryRepository(initialUser = FakeInventoryRepository.DEFAULT_MANAGER)
        val item = repo.getAdminCatalog().getOrThrow().first { it.id == "item-cup" }
        for (invalid in listOf(0.0, -1.0, Double.NaN, Double.POSITIVE_INFINITY)) {
            assertTrue(repo.addUnitPreset(item.id, "اسلیو", invalid).isFailure)
        }
        assertTrue(repo.addUnitPreset(item.id, "  ", 25.0).isFailure)

        val added = repo.addUnitPreset(item.id, "  ۱ اسلیو  ", 25.0).getOrThrow()
        assertEquals("۱ اسلیو", added.label)
        assertEquals(25.0, added.multiplierToBase)
        assertEquals(item.presets + added, repo.getCatalogWithPresets().getOrThrow().single { it.id == item.id }.presets)

        repo.setActiveBranch(FakeInventoryRepository.SECOND_BRANCH_ID).getOrThrow()
        assertTrue(repo.addUnitPreset(item.id, "اسلیو", 25.0).isFailure)
        assertTrue(repo.deleteUnitPreset(item.id, added.id).isFailure)

        repo.signIn("supervisor@demo.local", "pass").getOrThrow()
        assertTrue(repo.addUnitPreset(item.id, "اسلیو", 25.0).isFailure)
        assertTrue(repo.deleteUnitPreset(item.id, added.id).isFailure)
        assertTrue(repo.getCatalogWithPresets().getOrThrow().single { it.id == item.id }.presets.contains(added))

        repo.signIn("manager@demo.local", "pass").getOrThrow()
        repo.deleteUnitPreset(item.id, added.id).getOrThrow()
        assertEquals(item.presets, repo.getCatalogWithPresets().getOrThrow().single { it.id == item.id }.presets)
    }

    @Test
    fun unitPresetUpdatePreservesSortOrderEnforcesDuplicatesAndLeavesLedgerUntouched() = runTest {
        val repo = FakeInventoryRepository(initialUser = FakeInventoryRepository.DEFAULT_MANAGER)
        val item = repo.getAdminCatalog().getOrThrow().first { it.id == "item-milk" }
        val originalStock = repo.getReorderSummary().getOrThrow().first { it.itemId == item.id }.currentStock
        val originalMovements = repo.getMovementHistory(limit = 200).getOrThrow()
        val firstPreset = item.presets.first()
        val secondPreset = item.presets[1]

        // Duplicate label rejected on add (Persian/Arabic digit equivalence)
        assertTrue(repo.addUnitPreset(item.id, "1 بطری (1 لیتر)", 1000.0).isFailure)

        // Update label & multiplier preserves sortOrder when sortOrder is null
        val updated = repo.updateUnitPreset(
            itemId = item.id,
            presetId = firstPreset.id,
            label = "  بطری شیشه‌ای  ",
            multiplierToBase = 750.0,
        ).getOrThrow()
        assertEquals("بطری شیشه‌ای", updated.label)
        assertEquals(750.0, updated.multiplierToBase)
        assertEquals(firstPreset.sortOrder, updated.sortOrder)

        // Self-label update with new multiplier succeeds
        val selfUpdated = repo.updateUnitPreset(
            itemId = item.id,
            presetId = firstPreset.id,
            label = "بطری شیشه‌ای",
            multiplierToBase = 800.0,
        ).getOrThrow()
        assertEquals(800.0, selfUpdated.multiplierToBase)

        // Updating to another preset's label fails
        assertTrue(
            repo.updateUnitPreset(item.id, firstPreset.id, secondPreset.label, 800.0).isFailure,
        )

        // Unknown presetId fails
        assertTrue(
            repo.updateUnitPreset(item.id, "missing-preset", "جدید", 100.0).isFailure,
        )

        // Explicit sortOrder reorders presets
        val reordered = repo.updateUnitPreset(
            itemId = item.id,
            presetId = secondPreset.id,
            label = secondPreset.label,
            multiplierToBase = secondPreset.multiplierToBase,
            sortOrder = 0,
        ).getOrThrow()
        assertEquals(0, reordered.sortOrder)
        val refreshedPresets = repo.getAdminCatalog().getOrThrow().single { it.id == item.id }.presets
        assertEquals(secondPreset.id, refreshedPresets.first().id)

        // Cross-branch & non-admin updates fail
        repo.setActiveBranch(FakeInventoryRepository.SECOND_BRANCH_ID).getOrThrow()
        assertTrue(repo.updateUnitPreset(item.id, firstPreset.id, "تغییر", 500.0).isFailure)
        repo.signIn("supervisor@demo.local", "pass").getOrThrow()
        assertTrue(repo.updateUnitPreset(item.id, firstPreset.id, "تغییر", 500.0).isFailure)

        // Historical movements & stock remain untouched
        repo.signIn("manager@demo.local", "pass").getOrThrow()
        assertEquals(originalStock, repo.getReorderSummary().getOrThrow().first { it.itemId == item.id }.currentStock)
        assertEquals(originalMovements, repo.getMovementHistory(limit = 200).getOrThrow())
    }

    @Test
    fun dispatchSubmissionCreatesImmutableNegativeMovementsAndLowersStock() = runTest {
        val repo = FakeInventoryRepository()

        val before = assertNotNull(repo.getReorderSummary().getOrThrow().first { it.itemId == "item-milk" }.currentStock)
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
        val before = assertNotNull(repo.getReorderSummary().getOrThrow().first { it.itemId == "item-beans" }.currentStock)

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
        assertTrue(repo.recordManagerAdjustment("item-beans", -1.0, MovementType.OPENING_BALANCE, null).isFailure)
    }

    @Test
    fun uncountedItemsStartNullAndOpeningBalanceAcceptsZeroOrPositive() = runTest {
        val repo = FakeInventoryRepository(
            initialUser = FakeInventoryRepository.DEFAULT_MANAGER,
            startUncounted = true,
        )
        val initialMilk = repo.getReorderSummary().getOrThrow().first { it.itemId == "item-milk" }
        assertEquals(null, initialMilk.currentStock)
        assertEquals(false, initialMilk.isCounted)
        assertTrue(initialMilk.isUncounted)

        val zeroOpening = repo.recordManagerAdjustment("item-milk", 0.0, MovementType.OPENING_BALANCE, "موجودی اولیه صفر")
        assertTrue(zeroOpening.isSuccess)
        val countedZero = repo.getReorderSummary().getOrThrow().first { it.itemId == "item-milk" }
        assertEquals(0.0, countedZero.currentStock)
        assertEquals(true, countedZero.isCounted)

        val positiveOpening = repo.recordManagerAdjustment("item-beans", 2500.0, MovementType.OPENING_BALANCE, "موجودی اولیه")
        assertTrue(positiveOpening.isSuccess)
        val countedBeans = repo.getReorderSummary().getOrThrow().first { it.itemId == "item-beans" }
        assertEquals(2500.0, countedBeans.currentStock)
        assertEquals(true, countedBeans.isCounted)
    }

    @Test
    fun managerCanSwitchBranchesAndCatalogIsScoped() = runTest {
        val repo = FakeInventoryRepository(initialUser = FakeInventoryRepository.DEFAULT_MANAGER)

        val mainCatalog = repo.getAdminCatalog().getOrThrow()
        assertEquals(3, mainCatalog.size)

        val session = repo.setActiveBranch(FakeInventoryRepository.SECOND_BRANCH_ID).getOrThrow()
        assertEquals(FakeInventoryRepository.SECOND_BRANCH_ID, session.activeBranchId)
        assertTrue(repo.getAdminCatalog().getOrThrow().isEmpty())

        val created = repo.saveCatalogItem(
            CatalogItemDraft(
                sku = "NORTH-1",
                nameFa = "کالای شعبه شمال",
                unit = "عدد",
                minStock = 12.0,
            ),
        ).getOrThrow()
        assertEquals(FakeInventoryRepository.SECOND_BRANCH_ID, created.branchId)
        assertEquals(1, repo.getAdminCatalog().getOrThrow().size)

        repo.setActiveBranch(FakeInventoryRepository.DEFAULT_BRANCH_ID).getOrThrow()
        assertEquals(3, repo.getAdminCatalog().getOrThrow().size)
    }

    @Test
    fun supervisorCannotSwitchToAnotherBranch() = runTest {
        val repo = FakeInventoryRepository(initialUser = FakeInventoryRepository.DEFAULT_STAFF)

        val result = repo.setActiveBranch(FakeInventoryRepository.SECOND_BRANCH_ID)

        assertTrue(result.isFailure)
        assertEquals(FakeInventoryRepository.DEFAULT_BRANCH_ID, repo.currentSession().getOrThrow()?.activeBranchId)
    }

    @Test
    fun catalogItemCrudValidatesUniquenessAndToggle() = runTest {
        val repo = FakeInventoryRepository(initialUser = FakeInventoryRepository.DEFAULT_MANAGER)

        val created = repo.saveCatalogItem(
            CatalogItemDraft(sku = "NEW-1", nameFa = "کالای جدید", unit = "عدد", minStock = 5.0),
        ).getOrThrow()

        assertTrue(
            repo.saveCatalogItem(
                CatalogItemDraft(sku = "NEW-1", nameFa = "نام دیگر", unit = "عدد"),
            ).isFailure,
        )
        assertTrue(
            repo.saveCatalogItem(
                CatalogItemDraft(sku = "NEW-2", nameFa = "کالای جدید", unit = "عدد"),
            ).isFailure,
        )

        val edited = repo.saveCatalogItem(
            CatalogItemDraft(
                id = created.id,
                sku = "NEW-1",
                nameFa = "کالای ویرایش‌شده",
                unit = "بسته",
                minStock = 9.0,
                category = "دسته جدید",
            ),
        ).getOrThrow()
        assertEquals("کالای ویرایش‌شده", edited.name)
        assertEquals(9.0, edited.safetyStockBase)

        repo.setCatalogItemActive(created.id, false).getOrThrow()
        assertTrue(repo.getCatalogWithPresets().getOrThrow().none { it.id == created.id })
        assertTrue(repo.getAdminCatalog().getOrThrow().any { it.id == created.id && !it.isActive })
    }

    @Test
    fun importUpsertsExistingBySkuAndAddsNewRows() = runTest {
        val repo = FakeInventoryRepository(initialUser = FakeInventoryRepository.DEFAULT_MANAGER)
        val existing = repo.getAdminCatalog().getOrThrow().first { it.id == "item-milk" }

        val count = repo.importCatalogItems(
            listOf(
                CatalogImportRow(
                    sku = "MILK-001",
                    nameFa = "شیر پرچرب ممتاز",
                    unit = "لیتر",
                    minStock = 7000.0,
                    isActive = true,
                    category = "لبنیات",
                    existingItemId = existing.id,
                ),
                CatalogImportRow(
                    sku = "TEA-001",
                    nameFa = "چای",
                    unit = "گرم",
                    minStock = 300.0,
                    isActive = true,
                    category = "نوشیدنی",
                ),
            ),
        ).getOrThrow()

        assertEquals(2, count)
        val items = repo.getAdminCatalog().getOrThrow()
        assertEquals(4, items.size)
        val milk = items.first { it.id == existing.id }
        assertEquals("شیر پرچرب ممتاز", milk.name)
        assertEquals(7000.0, milk.safetyStockBase)
        val tea = items.first { it.sku == "TEA-001" }
        assertNotNull(tea)
        assertEquals(300.0, tea.safetyStockBase)
    }

    @Test
    fun shiftItemsInRangeAggregatesAcrossShiftsAndRespectsDateBounds() = runTest {
        val repo = FakeInventoryRepository(initialUser = FakeInventoryRepository.DEFAULT_MANAGER)
        val branch = FakeInventoryRepository.DEFAULT_BRANCH_ID
        val milk = DispatchDraftLine("item-milk", "شیر پرچرب", "میلی‌لیتر", 1000.0, "۱ بطری")
        val beans = DispatchDraftLine("item-beans", "دانه قهوه", "گرم", 500.0, "نصف بسته")

        fun ctx(date: String, slot: ShiftSlot) =
            ActiveShiftContext(branch, date, slot, "sup-1", "سرشیفت تست")

        repo.submitShiftDispatch(ShiftSlot.MORNING.label, null, listOf(milk), ctx("2024-03-18", ShiftSlot.MORNING)).getOrThrow()
        repo.submitShiftDispatch(ShiftSlot.MORNING.label, null, listOf(milk, beans), ctx("2024-03-20", ShiftSlot.MORNING)).getOrThrow()
        repo.submitShiftDispatch(ShiftSlot.NIGHT.label, null, listOf(milk.copy(quantityBase = 2000.0)), ctx("2024-03-22", ShiftSlot.NIGHT)).getOrThrow()
        repo.submitShiftDispatch(ShiftSlot.MORNING.label, null, listOf(beans.copy(quantityBase = 900.0)), ctx("2024-03-25", ShiftSlot.MORNING)).getOrThrow()

        val inRange = repo.shiftItemsInRange(branch, "2024-03-20", "2024-03-22").getOrThrow()
        assertEquals(2, inRange.size)
        val beansRow = inRange.single { it.itemId == "item-beans" }
        val milkRow = inRange.single { it.itemId == "item-milk" }
        assertEquals(500.0, beansRow.quantity)
        assertEquals("گرم", beansRow.unit)
        assertEquals(3000.0, milkRow.quantity)
        assertEquals("میلی‌لیتر", milkRow.unit)

        val emptyRange = repo.shiftItemsInRange(branch, "2024-03-10", "2024-03-17").getOrThrow()
        assertTrue(emptyRange.isEmpty())
    }
}
