package org.example.project.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.example.project.data.FakeInventoryRepository
import org.example.project.data.InventoryRepository
import org.example.project.domain.model.CatalogItem
import org.example.project.domain.model.ReorderSummaryItem
import org.example.project.domain.model.MovementType
import org.example.project.domain.model.StockStatus
import org.example.project.domain.model.UserRole
import org.example.project.ui.screen.filterManagerSummary
import org.example.project.ui.screen.managerCategoryOptions
import org.example.project.ui.state.AuthState
import org.example.project.ui.state.LoginRoleMode
import org.example.project.ui.state.PilotViewModel
import org.example.project.ui.state.StockStatusFilter
import org.example.project.ui.state.SupervisorDraftState

@OptIn(ExperimentalCoroutinesApi::class)
class PilotViewModelTest {

    @Test
    fun demoLoginSignsInSupervisorAndLoadsCatalog() = runTest {
        val repo = FakeInventoryRepository(initialUser = null)
        val vm = PilotViewModel(repo, this)

        vm.signIn("supervisor@demo.local", "pass")
        advanceUntilIdle()

        val state = vm.uiState.value
        val auth = state.auth
        assertTrue(auth is AuthState.Authenticated)
        assertEquals(UserRole.STAFF, auth.profile.role)
        assertTrue(state.catalog.isNotEmpty())
    }

    @Test
    fun mergingPresetTapsAccumulatesDraftQuantity() = runTest {
        val repo = FakeInventoryRepository(initialUser = FakeInventoryRepository.DEFAULT_STAFF)
        val vm = PilotViewModel(repo, this)
        advanceUntilIdle()

        val item = vm.uiState.value.catalog.first { it.id == "item-milk" }
        val preset = item.presets.first()

        vm.addPresetToDraft(item, preset)
        vm.addPresetToDraft(item, preset)

        val draft = vm.uiState.value.supervisorDraft.draftLines.single()
        assertEquals("item-milk", draft.itemId)
        assertEquals(preset.multiplierToBase * 2, draft.quantityBase)
        assertTrue(draft.displaySummary.contains("+"))
    }

    @Test
    fun twoSleeveTapsSubmitFiftyBaseUnits() = runTest {
        val repo = FakeInventoryRepository(initialUser = FakeInventoryRepository.DEFAULT_MANAGER)
        val preset = repo.addUnitPreset("item-cup", "۱ اسلیو (۲۵ عددی)", 25.0).getOrThrow()
        repo.signIn("supervisor@demo.local", "pass").getOrThrow()
        val vm = PilotViewModel(repo, this)
        advanceUntilIdle()
        val item = vm.uiState.value.catalog.first { it.id == preset.itemId }
        val sleeve = item.presets.single { it.id == preset.id }
        vm.addPresetToDraft(item, sleeve)
        vm.addPresetToDraft(item, sleeve)
        assertEquals(50.0, vm.uiState.value.supervisorDraft.draftLines.single().quantityBase)

        vm.submitDispatch()
        advanceUntilIdle()

        val movement = repo.getRecentDispatches().getOrThrow().single().lines.single()
        assertEquals(MovementType.WITHDRAWAL, movement.movementType)
        assertEquals(-50.0, movement.deltaBase)
    }

    @Test
    fun catalogEditorAddsAndDeletesQuickCountPresets() = runTest {
        val repo = FakeInventoryRepository(initialUser = FakeInventoryRepository.DEFAULT_MANAGER)
        val vm = PilotViewModel(repo, this)
        advanceUntilIdle()
        val item = vm.uiState.value.admin.items.first { it.id == "item-cup" }
        vm.beginEditCatalogItem(item)
        vm.setPresetLabel("  ۱ اسلیو  ")
        vm.setPresetMultiplier("۲۵")
        vm.addCatalogPreset()
        advanceUntilIdle()

        val added = assertNotNull(vm.uiState.value.admin.editor).presets.single { it.label == "۱ اسلیو" }
        assertEquals(25.0, added.multiplierToBase)
        assertTrue(vm.uiState.value.catalog.single { it.id == item.id }.presets.contains(added))

        vm.deleteCatalogPreset(added.id)
        advanceUntilIdle()

        assertEquals(item.presets, assertNotNull(vm.uiState.value.admin.editor).presets)
        assertEquals(item.presets, repo.getAdminCatalog().getOrThrow().single { it.id == item.id }.presets)
    }

    @Test
    fun catalogEditorEditsPresetRejectsDuplicatesAndClearsDeletedEditState() = runTest {
        val repo = FakeInventoryRepository(initialUser = FakeInventoryRepository.DEFAULT_MANAGER)
        val vm = PilotViewModel(repo, this)
        advanceUntilIdle()
        val item = vm.uiState.value.admin.items.first { it.id == "item-milk" }
        val first = item.presets.first()
        val second = item.presets[1]

        vm.beginEditCatalogItem(item)
        vm.beginEditCatalogPreset(first)
        val editingState = assertNotNull(vm.uiState.value.admin.editor)
        assertEquals(first.id, editingState.editingPresetId)
        assertEquals(first.label, editingState.presetLabel)
        assertEquals("1000", editingState.presetMultiplier)

        // Duplicate label rejected without mutating presets
        vm.setPresetLabel(second.label)
        vm.saveCatalogPreset()
        advanceUntilIdle()
        assertNotNull(assertNotNull(vm.uiState.value.admin.editor).presetError)
        assertEquals(item.presets, assertNotNull(vm.uiState.value.admin.editor).presets)

        // Valid edit with Persian digits updates editor, admin.items, and catalog
        vm.setPresetLabel("  ۱ بطری جدید  ")
        vm.setPresetMultiplier("۷۵۰")
        vm.saveCatalogPreset()
        advanceUntilIdle()

        val afterEdit = assertNotNull(vm.uiState.value.admin.editor)
        assertNull(afterEdit.editingPresetId)
        assertEquals("", afterEdit.presetLabel)
        assertEquals("", afterEdit.presetMultiplier)
        assertNull(afterEdit.presetError)
        val updated = afterEdit.presets.single { it.id == first.id }
        assertEquals("۱ بطری جدید", updated.label)
        assertEquals(750.0, updated.multiplierToBase)
        assertEquals(first.sortOrder, updated.sortOrder)
        assertEquals(updated, vm.uiState.value.catalog.single { it.id == item.id }.presets.single { it.id == first.id })

        // Deleting the currently edited preset clears edit form state
        vm.beginEditCatalogPreset(updated)
        vm.deleteCatalogPreset(updated.id)
        advanceUntilIdle()
        val afterDelete = assertNotNull(vm.uiState.value.admin.editor)
        assertNull(afterDelete.editingPresetId)
        assertEquals("", afterDelete.presetLabel)
        assertEquals("", afterDelete.presetMultiplier)
        assertTrue(afterDelete.presets.none { it.id == updated.id })
    }

    @Test
    fun catalogEditorPresetFailurePreservesDraftAndSurfacesMessage() = runTest {
        val repo = FakeInventoryRepository(initialUser = FakeInventoryRepository.DEFAULT_MANAGER)
        val failingRepo = object : InventoryRepository by repo {
            override suspend fun updateUnitPreset(
                itemId: String,
                presetId: String,
                label: String,
                multiplierToBase: Double,
                sortOrder: Int?,
            ): Result<org.example.project.domain.model.UnitPreset> =
                Result.failure(IllegalStateException("network timeout"))
        }
        val vm = PilotViewModel(failingRepo, this)
        advanceUntilIdle()
        val item = vm.uiState.value.admin.items.first { it.id == "item-milk" }
        val first = item.presets.first()

        vm.beginEditCatalogItem(item)
        vm.beginEditCatalogPreset(first)
        vm.setPresetLabel("بطری ویرایش‌شده")
        vm.setPresetMultiplier("۹۰۰")
        vm.saveCatalogPreset()
        advanceUntilIdle()

        val editor = assertNotNull(vm.uiState.value.admin.editor)
        assertEquals(first.id, editor.editingPresetId)
        assertEquals("بطری ویرایش‌شده", editor.presetLabel)
        assertEquals("۹۰۰", editor.presetMultiplier)
        assertEquals("ارتباط با سرور برقرار نشد. اتصال اینترنت را بررسی کنید و دوباره تلاش کنید.", editor.presetError)
        assertEquals(item.presets, editor.presets)
        assertEquals(item.presets, vm.uiState.value.catalog.single { it.id == item.id }.presets)
    }

    @Test
    fun shiftOptionsOnlyAllowMorningAndNight() = runTest {
        val repo = FakeInventoryRepository(initialUser = FakeInventoryRepository.DEFAULT_STAFF)
        val vm = PilotViewModel(repo, this)
        advanceUntilIdle()

        assertEquals(listOf("شیفت صبح", "شیفت شب"), SupervisorDraftState.SHIFT_OPTIONS)
        assertEquals("شیفت صبح", vm.uiState.value.supervisorDraft.shiftLabel)

        vm.setShiftLabel("شیفت عصر")
        assertEquals("شیفت صبح", vm.uiState.value.supervisorDraft.shiftLabel)

        vm.setShiftLabel("شیفت شب")
        assertEquals("شیفت شب", vm.uiState.value.supervisorDraft.shiftLabel)
    }

    @Test
    fun submittingDispatchCreatesDispatchAndClearsDraft() = runTest {
        val repo = FakeInventoryRepository(initialUser = FakeInventoryRepository.DEFAULT_STAFF)
        val vm = PilotViewModel(repo, this)
        advanceUntilIdle()

        val item = vm.uiState.value.catalog.first { it.id == "item-beans" }
        vm.addPresetToDraft(item, item.presets.first())
        vm.setShiftLabel("شیفت شب")
        vm.submitDispatch()
        advanceUntilIdle()

        val state = vm.uiState.value
        assertTrue(state.supervisorDraft.draftLines.isEmpty())
        assertNotNull(state.supervisorDraft.lastSubmittedDispatchId)
        assertTrue(state.successMessage?.contains("ثبت شد") == true)

        val dispatches = repo.getRecentDispatches().getOrThrow()
        assertEquals(1, dispatches.size)
        assertEquals("شیفت شب", dispatches.first().shiftLabel)
        assertEquals(MovementType.WITHDRAWAL, dispatches.first().lines.first().movementType)
    }

    @Test
    fun managerAuditSetsExactStockForSurplusDeficitAndUnchangedCount() = runTest {
        val repo = FakeInventoryRepository(initialUser = FakeInventoryRepository.DEFAULT_MANAGER)
        val vm = PilotViewModel(repo, this)
        advanceUntilIdle()
        fun stock() = assertNotNull(vm.uiState.value.manager.reorderSummary.single { it.itemId == "item-milk" }.currentStock)

        val expectedSurplus = stock() + 10.0
        vm.submitAdjustment("item-milk", expectedSurplus.toString(), MovementType.AUDIT, null)
        advanceUntilIdle()
        assertEquals(expectedSurplus, stock())

        vm.submitAdjustment("item-milk", "۰", MovementType.AUDIT, null)
        advanceUntilIdle()
        assertEquals(0.0, stock())

        vm.submitAdjustment("item-milk", "۰", MovementType.AUDIT, null)
        advanceUntilIdle()
        assertEquals("موجودی تغییر نکرده است", vm.uiState.value.successMessage)
        assertEquals(0.0, stock())
    }

    @Test
    fun managerBulkAuditPreviewsThenCommitsAndRefreshes() = runTest {
        val repo = FakeInventoryRepository(initialUser = FakeInventoryRepository.DEFAULT_MANAGER)
        val vm = PilotViewModel(repo, this)
        advanceUntilIdle()
        val item = repo.getAdminCatalog().getOrThrow().first { it.id == "item-milk" }
        val original = assertNotNull(vm.uiState.value.manager.reorderSummary.single { it.itemId == item.id }.currentStock)
        vm.editBulkStock("name\tquantity\t note\n${item.name}\t۰\tشمارش", MovementType.AUDIT)
        vm.previewBulkStock()
        advanceUntilIdle()

        val preview = assertNotNull(vm.uiState.value.admin.bulkStock.preview)
        assertTrue(preview.canCommit)
        assertEquals(-original, preview.changes.single().delta)
        assertEquals(original, repo.getReorderSummary().getOrThrow().single { it.itemId == item.id }.currentStock)
        vm.commitBulkStock()
        advanceUntilIdle()
        assertEquals(0.0, vm.uiState.value.manager.reorderSummary.single { it.itemId == item.id }.currentStock)
    }

    @Test
    fun managerBulkAuditRejectsAnOutdatedPreview() = runTest {
        val repo = FakeInventoryRepository(initialUser = FakeInventoryRepository.DEFAULT_MANAGER)
        val vm = PilotViewModel(repo, this)
        advanceUntilIdle()
        val item = repo.getAdminCatalog().getOrThrow().first { it.id == "item-milk" }
        val original = assertNotNull(repo.getReorderSummary().getOrThrow().single { it.itemId == item.id }.currentStock)
        vm.editBulkStock("name\tquantity\n${item.name}\t۰", MovementType.AUDIT)
        vm.previewBulkStock()
        advanceUntilIdle()
        assertTrue(assertNotNull(vm.uiState.value.admin.bulkStock.preview).canCommit)

        repo.recordManagerAdjustment(item.id, 4.0, MovementType.RESTOCK, null).getOrThrow()
        vm.commitBulkStock()
        advanceUntilIdle()

        assertEquals("موجودی پس از پیش‌نمایش تغییر کرده است. دوباره پیش‌نمایش بگیرید.", vm.uiState.value.errorMessage)
        assertEquals(original + 4.0, repo.getReorderSummary().getOrThrow().single { it.itemId == item.id }.currentStock)
    }

    @Test
    fun managerRestockAdjustmentRefreshesSummary() = runTest {
        val repo = FakeInventoryRepository(initialUser = FakeInventoryRepository.DEFAULT_MANAGER)
        val vm = PilotViewModel(repo, this)
        advanceUntilIdle()

        val before = assertNotNull(vm.uiState.value.manager.reorderSummary.first { it.itemId == "item-milk" }.currentStock)
        vm.submitAdjustment("item-milk", "1000", MovementType.RESTOCK, "خرید")
        advanceUntilIdle()

        val after = vm.uiState.value.manager.reorderSummary.first { it.itemId == "item-milk" }.currentStock
        assertEquals(before + 1000.0, after)
        assertTrue(vm.uiState.value.successMessage?.contains("تعدیل") == true)
    }

    @Test
    fun managerCanSwitchBranchAndCreateCatalogItem() = runTest {
        val repo = FakeInventoryRepository(initialUser = FakeInventoryRepository.DEFAULT_MANAGER)
        val vm = PilotViewModel(repo, this)
        advanceUntilIdle()

        val initial = (vm.uiState.value.auth as AuthState.Authenticated).session
        assertEquals(2, initial.branches.size)
        assertEquals(3, vm.uiState.value.admin.items.size)

        vm.switchBranch(FakeInventoryRepository.SECOND_BRANCH_ID)
        advanceUntilIdle()

        val switched = (vm.uiState.value.auth as AuthState.Authenticated).session
        assertEquals(FakeInventoryRepository.SECOND_BRANCH_ID, switched.activeBranchId)
        assertTrue(vm.uiState.value.admin.items.isEmpty())

        vm.beginCreateCatalogItem()
        vm.setEditorSku("NORTH-2")
        vm.setEditorName("کالای شعبه شمال")
        vm.setEditorUnit("عدد")
        vm.setEditorMinStock("۱۵")
        vm.saveCatalogEditor()
        advanceUntilIdle()

        assertEquals(1, vm.uiState.value.admin.items.size)
        assertEquals("NORTH-2", vm.uiState.value.admin.items.single().sku)
        assertEquals(15.0, vm.uiState.value.admin.items.single().safetyStockBase)
        assertEquals(null, vm.uiState.value.admin.editor)
        assertTrue(vm.uiState.value.successMessage?.contains("ثبت") == true)

        vm.switchBranch(FakeInventoryRepository.DEFAULT_BRANCH_ID)
        advanceUntilIdle()
        assertEquals(3, vm.uiState.value.admin.items.size)
    }

    @Test
    fun enterDemoSupervisorEntersSupervisorWorkspaceWithDemoMode() = runTest {
        val repo = FakeInventoryRepository.createDemo(UserRole.STAFF)
        val vm = PilotViewModel(repo, this)

        vm.enterDemoSupervisor()
        advanceUntilIdle()

        val state = vm.uiState.value
        val auth = state.auth
        assertTrue(auth is AuthState.Authenticated)
        assertEquals(UserRole.STAFF, auth.profile.role)
        assertTrue(state.isDemoMode)
        assertTrue(state.catalog.isNotEmpty())
    }

    @Test
    fun enterDemoManagerEntersManagerWorkspaceWithDemoMode() = runTest {
        val repo = FakeInventoryRepository.createDemo(UserRole.MANAGER)
        val vm = PilotViewModel(repo, this)

        vm.enterDemoManager()
        advanceUntilIdle()

        val state = vm.uiState.value
        val auth = state.auth
        assertTrue(auth is AuthState.Authenticated)
        assertEquals(UserRole.MANAGER, auth.profile.role)
        assertTrue(state.isDemoMode)
        val statuses = state.manager.reorderSummary.map { it.stockStatus }.toSet()
        assertEquals(setOf(
            org.example.project.domain.model.StockStatus.CRITICAL,
            org.example.project.domain.model.StockStatus.LOW,
            org.example.project.domain.model.StockStatus.HEALTHY,
        ), statuses)
        assertTrue(repo.getRecentDispatches().getOrThrow().size >= 10)
    }

    @Test
    fun logoutClearsDemoModeAndReturnsToLoginScreen() = runTest {
        var exitedDemo = false
        val repo = FakeInventoryRepository.createDemo(UserRole.MANAGER)
        val vm = PilotViewModel(
            repository = repo,
            scope = this,
            isDemoMode = true,
            onExitDemoMode = { exitedDemo = true },
        )
        advanceUntilIdle()
        assertTrue(vm.uiState.value.isDemoMode)

        vm.signOut()
        advanceUntilIdle()

        val state = vm.uiState.value
        assertEquals(AuthState.LoggedOut, state.auth)
        assertEquals(false, state.isDemoMode)
        assertTrue(exitedDemo)
    }

    @Test
    fun loadFailuresSetCatalogAndSummaryErrorsAndRetryClearsThem() = runTest {
        val repo = FakeInventoryRepository(initialUser = FakeInventoryRepository.DEFAULT_MANAGER)
        var failing = true
        val connection = object : InventoryRepository by repo {
            override suspend fun getCatalogWithPresets(): Result<List<CatalogItem>> =
                if (failing) Result.failure(Exception("java.net.UnknownHostException: offline"))
                else repo.getCatalogWithPresets()

            override suspend fun getReorderSummary(): Result<List<ReorderSummaryItem>> =
                if (failing) Result.failure(Exception("HTTP 503 upstream connect error"))
                else repo.getReorderSummary()
        }
        val vm = PilotViewModel(connection, this)
        advanceUntilIdle()

        val failed = vm.uiState.value
        val catalogError = assertNotNull(failed.catalogError)
        val summaryError = assertNotNull(failed.manager.summaryError)
        assertTrue(failed.catalog.isEmpty())
        assertTrue(failed.manager.reorderSummary.isEmpty())
        // Raw English transport text must never reach the UI.
        assertFalse(catalogError.any { it in 'a'..'z' || it in 'A'..'Z' })
        assertFalse(summaryError.any { it in 'a'..'z' || it in 'A'..'Z' })

        failing = false
        vm.loadCatalog()
        vm.loadManagerData()
        assertNull(vm.uiState.value.catalogError)
        assertNull(vm.uiState.value.manager.summaryError)
        advanceUntilIdle()

        val recovered = vm.uiState.value
        assertNull(recovered.catalogError)
        assertNull(recovered.manager.summaryError)
        assertTrue(recovered.catalog.isNotEmpty())
    }

    @Test
    fun unexpectedSessionExpiryReturnsToLoginWithPersianMessage() = runTest {
        val repo = FakeInventoryRepository()
        val expired = CompletableDeferred<Unit>()
        val connection = object : InventoryRepository by repo {
            override fun observeSessionExpired(): Flow<Unit> = flow {
                expired.await()
                emit(Unit)
            }
        }
        val vm = PilotViewModel(connection, this)
        advanceUntilIdle()
        assertTrue(vm.uiState.value.auth is AuthState.Authenticated)

        expired.complete(Unit)
        advanceUntilIdle()

        val state = vm.uiState.value
        assertEquals(AuthState.LoggedOut, state.auth)
        assertEquals("نشست کاربری شما منقضی شد. لطفاً دوباره وارد شوید.", state.errorMessage)
    }

    @Test
    fun frequentFilterChipFiltersHighTurnoverItemsAndComposesWithSearch() = runTest {
        val branch = FakeInventoryRepository.DEFAULT_BRANCH_ID
        val seed = listOf(
            CatalogItem("i-1", "شیر بادام", "مواد اولیه", "میلی‌لیتر", branchId = branch, isFrequent = true),
            CatalogItem("i-2", "رول پرینتر", "متفرقه", "رول", branchId = branch, isFrequent = true),
            CatalogItem("i-3", "شکر قهوه‌ای", "مواد اولیه", "عدد", branchId = branch, isFrequent = false),
        )
        val repo = FakeInventoryRepository(seedItems = seed)
        val vm = PilotViewModel(repo, this)
        advanceUntilIdle()

        assertEquals(SupervisorDraftState.FREQUENT_CATEGORY_FILTER, vm.categories().first())
        assertEquals(
            setOf(SupervisorDraftState.FREQUENT_CATEGORY_FILTER, "مواد اولیه", "متفرقه"),
            vm.categories().toSet(),
        )

        vm.setCategoryFilter(SupervisorDraftState.FREQUENT_CATEGORY_FILTER)
        assertEquals(setOf("i-1", "i-2"), vm.filteredCatalog().map { it.id }.toSet())

        vm.setSearchQuery("رول")
        assertEquals(listOf("i-2"), vm.filteredCatalog().map { it.id })

        vm.setSearchQuery("")
        vm.setCategoryFilter("مواد اولیه")
        assertEquals(setOf("i-1", "i-3"), vm.filteredCatalog().map { it.id }.toSet())
    }

    @Test
    fun managerDashboardFrequentFilterComposesWithStatusAndSearch() {
        val summary = listOf(
            ReorderSummaryItem("i-1", "شیر بادام", "مواد اولیه", "میلی‌لیتر", 10.0, 2.0, 2.0, 1.0, 26.0, StockStatus.CRITICAL),
            ReorderSummaryItem("i-2", "رول پرینتر", "متفرقه", "رول", 10.0, 15.0, 1.0, 15.0, 0.0, StockStatus.HEALTHY),
            ReorderSummaryItem("i-3", "شکر قهوه‌ای", "مواد اولیه", "عدد", 10.0, 3.0, 1.0, 3.0, 11.0, StockStatus.CRITICAL),
        )
        val frequentIds = setOf("i-1", "i-2")

        assertEquals(
            listOf(SupervisorDraftState.FREQUENT_CATEGORY_FILTER, "مواد اولیه", "متفرقه"),
            managerCategoryOptions(summary, frequentIds),
        )
        assertEquals(
            listOf("مواد اولیه", "متفرقه"),
            managerCategoryOptions(summary, emptySet()),
        )

        assertEquals(
            listOf("i-1", "i-2"),
            filterManagerSummary(summary, StockStatusFilter.ALL, SupervisorDraftState.FREQUENT_CATEGORY_FILTER, "", frequentIds).map { it.itemId },
        )
        assertEquals(
            listOf("i-1"),
            filterManagerSummary(summary, StockStatusFilter.CRITICAL, SupervisorDraftState.FREQUENT_CATEGORY_FILTER, "", frequentIds).map { it.itemId },
        )
        assertEquals(
            listOf("i-2"),
            filterManagerSummary(summary, StockStatusFilter.ALL, SupervisorDraftState.FREQUENT_CATEGORY_FILTER, "رول", frequentIds).map { it.itemId },
        )
    }

    @Test
    fun aliasSearchMatchesOnShiftDispatchAndManagerDashboardWithNormalization() = runTest {
        val branch = FakeInventoryRepository.DEFAULT_BRANCH_ID
        val seed = listOf(
            CatalogItem(
                id = "i-1",
                name = "شیر بادام",
                category = "مواد اولیه",
                baseUnit = "میلی‌لیتر",
                branchId = branch,
                aliases = listOf("Almond Milk", "شیر گیاهي"),
            ),
            CatalogItem(
                id = "i-2",
                name = "لیوان گرم ۴۲۰",
                category = "لیوان",
                baseUnit = "عدد",
                branchId = branch,
                aliases = listOf("Hot Cup 16oz", "ليوان بزرگ"),
            ),
        )
        val repo = FakeInventoryRepository(seedItems = seed)
        val vm = PilotViewModel(repo, this)
        advanceUntilIdle()

        // Case-insensitive Latin alias on shift dispatch
        vm.setSearchQuery("almond")
        assertEquals(listOf("i-1"), vm.filteredCatalog().map { it.id })

        // Arabic-to-Persian character normalization (ي -> ی) on shift dispatch
        vm.setSearchQuery("شیر گیاهی")
        assertEquals(listOf("i-1"), vm.filteredCatalog().map { it.id })

        // Manager dashboard alias search
        val summary = listOf(
            ReorderSummaryItem("i-1", "شیر بادام", "مواد اولیه", "میلی‌لیتر", 10.0, 20.0, 1.0, 20.0, 0.0, StockStatus.HEALTHY),
            ReorderSummaryItem("i-2", "لیوان گرم ۴۲۰", "لیوان", "عدد", 10.0, 0.0, 1.0, 0.0, 24.0, StockStatus.CRITICAL),
        )
        val aliasesByItem = seed.associate { it.id to it.aliases }
        assertEquals(
            listOf("i-2"),
            filterManagerSummary(summary, StockStatusFilter.ALL, null, "16oz", emptySet(), aliasesByItem).map { it.itemId },
        )
        assertEquals(
            listOf("i-2"),
            filterManagerSummary(summary, StockStatusFilter.ALL, null, "لیوان بزرگ", emptySet(), aliasesByItem).map { it.itemId },
        )
    }

    @Test
    fun uncountedItemsAreDistinguishedFromZeroAndExcludedFromCriticalAlerts() = runTest {
        val repo = FakeInventoryRepository(
            initialUser = FakeInventoryRepository.DEFAULT_MANAGER,
            startUncounted = true,
        )
        val vm = PilotViewModel(repo, this)
        advanceUntilIdle()

        // Initially all items are uncounted -> 0 critical, 0 low, 0 healthy
        assertEquals(Triple(0, 0, 0), vm.stockCounts())
        assertTrue(vm.uiState.value.manager.reorderSummary.all { it.currentStock == null && !it.isCounted })

        // Submitting OPENING_BALANCE = 0 marks the item counted with 0.0 stock
        vm.submitAdjustment("item-milk", "۰", MovementType.OPENING_BALANCE, "موجودی اولیه")
        advanceUntilIdle()

        val milk = vm.uiState.value.manager.reorderSummary.single { it.itemId == "item-milk" }
        assertEquals(0.0, milk.currentStock)
        assertEquals(true, milk.isCounted)
        assertEquals(Triple(0, 0, 1), vm.stockCounts())

        // Even if a summary row has stockStatus=CRITICAL, uncounted items must not appear under CRITICAL filter
        val mixed = listOf(
            ReorderSummaryItem("u-1", "شمارش‌نشده", "عمومی", "عدد", 5.0, null, 2.0, 0.0, 33.0, StockStatus.CRITICAL, isCounted = false),
            ReorderSummaryItem("z-1", "ناموجود", "عمومی", "عدد", 5.0, 0.0, 2.0, 0.0, 33.0, StockStatus.CRITICAL, isCounted = true),
        )
        assertEquals(
            listOf("z-1"),
            filterManagerSummary(mixed, StockStatusFilter.CRITICAL, null, "", emptySet()).map { it.itemId },
        )
    }

    @Test
    fun supervisorAccountIsRejectedOnManagerLoginTabAndAdminCanEnterDispatchViaSupervisorTab() = runTest {
        val repo = FakeInventoryRepository(initialUser = null)
        val vm = PilotViewModel(repo, this)
        advanceUntilIdle()

        vm.signIn("supervisor@demo.local", "pass", LoginRoleMode.MANAGER)
        advanceUntilIdle()

        assertEquals(AuthState.LoggedOut, vm.uiState.value.auth)
        assertEquals(
            "این حساب دسترسی مدیریت ندارد؛ لطفاً از بخش ورود سرشیفت وارد شوید.",
            vm.uiState.value.errorMessage,
        )

        vm.signIn("manager@demo.local", "pass", LoginRoleMode.SUPERVISOR)
        advanceUntilIdle()
        assertTrue(vm.uiState.value.auth is AuthState.Authenticated)
        assertTrue(vm.uiState.value.openInDispatchMode)
    }

    @Test
    fun updatePasswordValidatesLengthAndMismatchThenSucceeds() = runTest {
        val repo = FakeInventoryRepository(initialUser = FakeInventoryRepository.DEFAULT_MANAGER)
        val vm = PilotViewModel(repo, this)
        advanceUntilIdle()

        var succeeded = false
        vm.updatePassword("short", "short") { succeeded = true }
        assertFalse(succeeded)
        assertEquals("رمز عبور جدید باید حداقل ۸ کاراکتر باشد.", vm.uiState.value.manager.passwordUpdateError)

        vm.updatePassword("StrongPass1", "DifferentPass2") { succeeded = true }
        assertFalse(succeeded)
        assertEquals("رمز عبور جدید و تکرار آن یکسان نیستند.", vm.uiState.value.manager.passwordUpdateError)

        vm.updatePassword("StrongPass1", "StrongPass1") { succeeded = true }
        advanceUntilIdle()
        assertTrue(succeeded)
        assertNull(vm.uiState.value.manager.passwordUpdateError)
        assertEquals("رمز عبور با موفقیت تغییر یافت.", vm.uiState.value.successMessage)
    }
}
