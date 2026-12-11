package org.example.project.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import org.example.project.domain.model.CatalogImportRow
import org.example.project.domain.model.CatalogItemDraft
import org.example.project.domain.model.DispatchDraftLine
import org.example.project.domain.model.MovementType

class FakeInventoryRepositoryTest {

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
}
