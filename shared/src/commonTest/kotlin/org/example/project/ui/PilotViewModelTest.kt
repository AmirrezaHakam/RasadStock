package org.example.project.ui

import io.github.jan.supabase.exceptions.HttpRequestException
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.minimalSettings
import io.github.jan.supabase.auth.user.UserSession as AuthSession
import io.github.jan.supabase.auth.user.UserInfo
import io.github.jan.supabase.postgrest.Postgrest
import io.ktor.http.Url
import io.ktor.http.headersOf
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.exception.PostgrestRestException
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.get
import io.ktor.http.HttpStatusCode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import org.example.project.data.FakeInventoryRepository
import org.example.project.data.InventoryRepository
import org.example.project.data.SupabaseInventoryRepository
import org.example.project.data.UncertainFinalization
import org.example.project.data.voucherDiagnostic
import org.example.project.domain.model.ActiveShiftContext
import org.example.project.domain.model.CatalogImportRow
import org.example.project.domain.model.CatalogItemDraft
import org.example.project.domain.model.DispatchDraftLine
import org.example.project.domain.model.ShiftSlot
import org.example.project.domain.model.ShiftList
import org.example.project.domain.model.ShiftSupervisor
import org.example.project.domain.model.ShiftVoucher
import org.example.project.domain.model.ShiftVoucherItem
import org.example.project.domain.model.ShiftVoucherStatus
import org.example.project.domain.util.formatQuantity
import org.example.project.domain.util.HistoryFeedEntry
import org.example.project.domain.util.StockAdjustment
import org.example.project.domain.util.ShiftFeedEntry
import org.example.project.domain.util.buildShiftCsv
import org.example.project.domain.util.buildShiftFeedTimeline
import org.example.project.domain.util.groupMovementsForHistory
import org.example.project.domain.util.localShiftTime
import org.example.project.domain.model.CatalogItem
import org.example.project.domain.model.ReorderSummaryItem
import org.example.project.domain.model.MovementType
import org.example.project.domain.model.StockMovementRecord
import org.example.project.domain.model.StockStatus
import org.example.project.domain.model.UserRole
import org.example.project.domain.model.UserSession
import org.example.project.platform.DraftStorage
import org.example.project.ui.screen.filterAdminItems
import org.example.project.ui.screen.filterManagerSummary
import org.example.project.ui.screen.managerCategoryOptions
import org.example.project.ui.screen.loadSupervisorDirectory
import org.example.project.ui.screen.SupervisorDirectoryState
import org.example.project.ui.screen.withOrderOverride
import org.example.project.ui.state.AuthState
import org.example.project.ui.state.LoginRoleMode
import org.example.project.ui.state.PilotViewModel
import org.example.project.ui.state.StockStatusFilter
import org.example.project.ui.state.SupervisorDraftState
import org.example.project.ui.state.userMessage

@OptIn(ExperimentalCoroutinesApi::class)
class PilotViewModelTest {

    @Test
    fun orderOverrideUsesLocalizedQuantityWithoutMutatingSuggestion() = runTest {
        val repo = FakeInventoryRepository(initialUser = FakeInventoryRepository.DEFAULT_MANAGER)
        val item = repo.getReorderSummary().getOrThrow().first().copy(suggestedBiweeklyOrder = 5.0)
        assertEquals(item.copy(suggestedBiweeklyOrder = 12.0), item.withOrderOverride("۱۲"))
        assertEquals(5.0, item.withOrderOverride("").suggestedBiweeklyOrder)
        assertEquals(5.0, item.withOrderOverride("-1").suggestedBiweeklyOrder)
    }

    @Test
    fun catalogImportDoubleTapCommitsOnePreviewOnce() = runTest {
        val backing = FakeInventoryRepository(initialUser = FakeInventoryRepository.DEFAULT_MANAGER)
        val release = CompletableDeferred<Unit>()
        var calls = 0
        val repo = object : InventoryRepository by backing {
            override suspend fun importCatalogItems(rows: List<CatalogImportRow>): Result<Int> {
                calls++
                release.await()
                return backing.importCatalogItems(rows)
            }
        }
        val vm = PilotViewModel(repo, this)
        advanceUntilIdle()
        vm.setCatalogImportText("sku,name,unit\nTEST-1,شیر نمونه,عدد")
        vm.parseCatalogImportPreview()
        advanceUntilIdle()
        val preview = assertNotNull(vm.uiState.value.admin.preview)
        assertTrue(preview.canCommit)
        vm.commitCatalogImport()
        assertTrue(vm.uiState.value.admin.isCommitting)
        vm.commitCatalogImport()
        vm.setCatalogImportText("")
        vm.parseCatalogImportPreview()
        advanceUntilIdle()
        assertEquals(1, calls)
        assertEquals(preview, vm.uiState.value.admin.preview)
        release.complete(Unit)
        advanceUntilIdle()
        val admin = vm.uiState.value.admin
        assertFalse(admin.isCommitting)
        assertNull(admin.preview)
        assertEquals(1, admin.lastCommitCount)
        assertEquals(1, admin.items.count { it.sku == "TEST-1" })
    }

    @Test
    fun supervisorDoubleTapsShareGuardAndFailureAllowsRetry() = runTest {
        val backing = FakeInventoryRepository(initialUser = FakeInventoryRepository.DEFAULT_MANAGER)
        val calls = mutableListOf<String>()
        val repo = object : InventoryRepository by backing {
            override suspend fun addSupervisor(branch: String, name: String): Result<Unit> {
                calls += name
                return if (calls.size == 1) Result.failure(Exception("timeout")) else Result.success(Unit)
            }

            override suspend fun deactivateSupervisor(branch: String, id: String): Result<Unit> {
                calls += id
                return Result.success(Unit)
            }
        }
        val vm = PilotViewModel(repo, this)
        advanceUntilIdle()
        val branch = assertNotNull(assertIs<AuthState.Authenticated>(vm.uiState.value.auth).session.activeBranchId)
        fun mutations() = vm.uiState.value.admin.supervisors
        vm.addSupervisor(branch, "سارا")
        assertTrue(mutations().busy)
        vm.addSupervisor(branch, "سارا")
        vm.deactivateSupervisor(branch, "other")
        advanceUntilIdle()
        assertEquals(listOf("سارا"), calls)
        assertFalse(mutations().busy)
        assertNotNull(mutations().error)
        assertEquals(0L, mutations().revision)
        vm.addSupervisor(branch, "سارا")
        advanceUntilIdle()
        assertNull(mutations().error)
        assertEquals(1L, mutations().lastAddition)
        vm.deactivateSupervisor(branch, "person")
        vm.deactivateSupervisor(branch, "person")
        advanceUntilIdle()
        assertEquals(listOf("سارا", "سارا", "person"), calls)
        assertEquals(2L, mutations().revision)
        assertEquals(1L, mutations().lastAddition)
        assertFalse(mutations().busy)
    }

    @Test
    fun failedAdjustmentKeepsDialogAndFrozenPayloadUntilRetrySucceeds() = runTest {
        val backing = FakeInventoryRepository(initialUser = FakeInventoryRepository.DEFAULT_MANAGER)
        val attempts = mutableListOf<StockAdjustment>()
        val repo = object : InventoryRepository by backing {
            override suspend fun recordManagerAdjustments(
                branchId: String, type: MovementType, adjustments: List<StockAdjustment>,
            ): Result<Unit> {
                attempts += adjustments.single()
                return if (attempts.size == 1) Result.failure(Exception("timeout"))
                else backing.recordManagerAdjustments(branchId, type, adjustments)
            }
        }
        val vm = PilotViewModel(repo, this)
        advanceUntilIdle()
        fun manager() = vm.uiState.value.manager
        val item = manager().reorderSummary.first { it.itemId == "item-milk" }
        vm.beginAdjustment(item)
        vm.submitAdjustment(item.itemId, "۱۰", MovementType.RESTOCK, "خرید")
        vm.dismissAdjustment()
        assertEquals(item, manager().adjustmentTarget)
        advanceUntilIdle()
        vm.clearMessages()
        vm.dismissAdjustment()
        assertEquals(item, manager().adjustmentTarget)
        assertNotNull(manager().adjustmentError)
        val pending = assertNotNull(manager().pendingAdjustment)
        assertEquals(10.0, pending.quantity)
        assertEquals("خرید", pending.movement.note)
        assertEquals(attempts.single(), pending.movement)
        vm.retryAdjustment(pending)
        assertNull(manager().adjustmentError)
        assertEquals(item, manager().adjustmentTarget)
        advanceUntilIdle()
        assertEquals(listOf(pending.movement, pending.movement), attempts)
        assertNull(manager().adjustmentTarget)
        assertNull(manager().pendingAdjustment)
        assertNull(manager().adjustmentError)
    }

    @Test
    fun adminCatalogLoadFailureSurvivesDismissalUntilSuccessfulRetry() = runTest {
        val backing = FakeInventoryRepository(initialUser = FakeInventoryRepository.DEFAULT_MANAGER)
        var offline = true
        val repo = object : InventoryRepository by backing {
            override suspend fun getAdminCatalog(): Result<List<CatalogItem>> =
                if (offline) Result.failure(Exception("timeout")) else backing.getAdminCatalog()
        }
        val vm = PilotViewModel(repo, this)
        advanceUntilIdle()
        fun admin() = vm.uiState.value.admin
        val error = assertNotNull(admin().loadError)
        assertFalse(admin().isLoading)
        assertTrue(admin().items.isEmpty())
        vm.clearMessages()
        assertEquals(error, admin().loadError)
        offline = false
        vm.loadAdminCatalog()
        assertTrue(admin().isLoading)
        advanceUntilIdle()
        assertNull(admin().loadError)
        val cached = admin().items
        assertTrue(cached.isNotEmpty())
        offline = true
        vm.loadAdminCatalog()
        advanceUntilIdle()
        assertEquals(cached, admin().items)
        assertEquals(error, vm.uiState.value.catalogError)
        vm.clearMessages()
        assertNull(vm.uiState.value.catalogError)
        assertEquals(error, admin().loadError)
    }

    @Test
    fun catalogEditorReportsEachFieldAndKeepsDraftOnSaveFailure() = runTest {
        val backing = FakeInventoryRepository(initialUser = FakeInventoryRepository.DEFAULT_MANAGER)
        var attempts = 0
        val repo = object : InventoryRepository by backing {
            override suspend fun saveCatalogItem(draft: CatalogItemDraft): Result<CatalogItem> {
                attempts++
                return if (attempts == 1) Result.failure(Exception("timeout")) else backing.saveCatalogItem(draft)
            }
        }
        val vm = PilotViewModel(repo, this)
        advanceUntilIdle()
        fun editor() = assertNotNull(vm.uiState.value.admin.editor)
        vm.beginCreateCatalogItem()
        vm.setEditorMinStock("-1")
        vm.saveCatalogEditor()
        assertNotNull(editor().skuError)
        assertNotNull(editor().nameError)
        assertNotNull(editor().unitError)
        assertNotNull(editor().minStockError)
        vm.setEditorSku("TEST-2")
        assertNull(editor().skuError)
        assertNotNull(editor().nameError)
        vm.setEditorName("شیر نمونه")
        vm.setEditorUnit("عدد")
        vm.setEditorMinStock("۲")
        val draft = editor()
        vm.saveCatalogEditor()
        vm.setEditorName("تغییر هنگام ذخیره")
        vm.cancelCatalogEditor()
        assertTrue(editor().isSaving)
        advanceUntilIdle()
        assertEquals(1, attempts)
        assertNotNull(editor().saveError)
        assertEquals(draft, editor().copy(saveError = null))
        vm.saveCatalogEditor()
        advanceUntilIdle()
        assertEquals(2, attempts)
        assertNull(vm.uiState.value.admin.editor)
    }

    @Test
    fun identicalLoginFailureReappearsAfterDismissingPreviousAttempt() = runTest {
        val repo = object : InventoryRepository by FakeInventoryRepository(initialUser = null) {
            override suspend fun signIn(email: String, password: String): Result<UserSession> =
                Result.failure(Exception("invalid_credentials"))
        }
        val vm = PilotViewModel(repo, this)
        advanceUntilIdle()
        vm.signIn("user@example.com", "wrong")
        advanceUntilIdle()
        val first = assertNotNull(vm.uiState.value.errorMessage)
        assertEquals("ایمیل یا رمز عبور نادرست است.", first)
        vm.clearMessages()
        assertNull(vm.uiState.value.errorMessage)
        vm.signIn("user@example.com", "wrong")
        assertEquals(AuthState.SigningIn, vm.uiState.value.auth)
        advanceUntilIdle()
        assertEquals(AuthState.LoggedOut, vm.uiState.value.auth)
        assertEquals(first, vm.uiState.value.errorMessage)
    }

    @Test
    fun adminSearchMatchesNamesAndCategoriesWithoutChangingItems() {
        val milk = CatalogItem("1", "شیر کاکائو", "نوشیدنی‌ها", "لیتر", branchId = "branch")
        val tea = CatalogItem("2", "Tea 12", "نوشیدنی گرم", "بسته", branchId = "branch")
        val items = listOf(milk, tea)
        assertEquals(listOf(milk), filterAdminItems(items, " شير كا "))
        assertEquals(listOf(milk), filterAdminItems(items, "نوشیدنی ها"))
        assertEquals(listOf(milk), filterAdminItems(items, "نوشیدنیها"))
        assertEquals(listOf(tea), filterAdminItems(items, "TEA ۱۲"))
        assertEquals(items, filterAdminItems(items, "نوشيدني"))
        assertEquals(emptyList(), filterAdminItems(items, "قهوه"))
        assertEquals(items, filterAdminItems(items, "  "))
    }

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
    fun dispatchWithoutDraftStorageKeepsItsIdAfterLostAcknowledgment() = runTest {
        val backing = FakeInventoryRepository(initialUser = FakeInventoryRepository.DEFAULT_STAFF)
        val ids = mutableListOf<String?>()
        val repo = object : InventoryRepository by backing {
            override suspend fun submitShiftDispatch(
                shiftLabel: String, note: String?, lines: List<DispatchDraftLine>,
                context: ActiveShiftContext?, requestId: String?,
            ): Result<String> {
                ids += requestId
                val result = backing.submitShiftDispatch(shiftLabel, note, lines, context, requestId)
                return if (ids.size == 1) Result.failure(Exception("timeout")) else result
            }
        }
        val vm = PilotViewModel(repo, this)
        advanceUntilIdle()
        val item = vm.uiState.value.catalog.first { it.id == "item-beans" }
        vm.addPresetToDraft(item, item.presets.first())
        repeat(2) {
            vm.submitDispatch()
            advanceUntilIdle()
        }
        val id = assertNotNull(ids.first())
        assertEquals(listOf<String?>(id, id), ids)
        assertEquals(id, backing.getRecentDispatches().getOrThrow().single().id)
        assertEquals(1, backing.getMovementHistory().getOrThrow().count { it.dispatchId == id })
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
    fun timedOutRestockReusesMovementUntilAcknowledged() = runTest {
        val backing = FakeInventoryRepository(initialUser = FakeInventoryRepository.DEFAULT_MANAGER)
        val attempts = mutableListOf<StockAdjustment>()
        val repo = object : InventoryRepository by backing {
            override suspend fun recordManagerAdjustments(
                branchId: String, type: MovementType, adjustments: List<StockAdjustment>,
            ): Result<Unit> {
                attempts += adjustments.single()
                backing.recordManagerAdjustments(branchId, type, adjustments).getOrThrow()
                return if (attempts.size == 1) Result.failure(Exception("timeout")) else Result.success(Unit)
            }
        }
        val vm = PilotViewModel(repo, this)
        advanceUntilIdle()
        fun stock() = assertNotNull(vm.uiState.value.manager.reorderSummary.single { it.itemId == "item-milk" }.currentStock)
        val before = stock()
        vm.submitAdjustment("item-milk", "۱۰", MovementType.RESTOCK, "خرید")
        advanceUntilIdle()
        assertNotNull(vm.uiState.value.errorMessage)
        vm.submitAdjustment("item-milk", "10", MovementType.RESTOCK, "خرید")
        advanceUntilIdle()
        assertEquals(2, attempts.size)
        assertEquals(attempts.first(), attempts.last())
        assertEquals(1, backing.getMovementHistory().getOrThrow().count { it.id == attempts.first().id })
        assertEquals(before + 10.0, stock())
        vm.submitAdjustment("item-milk", "10", MovementType.RESTOCK, "خرید")
        advanceUntilIdle()
        assertTrue(attempts.last().id != attempts.first().id)
        assertEquals(before + 20.0, stock())
    }

    @Test
    fun auditRetryKeepsOriginalDeltaAndAbandonReleasesPendingOperation() = runTest {
        val backing = FakeInventoryRepository(initialUser = FakeInventoryRepository.DEFAULT_MANAGER)
        val attempts = mutableListOf<StockAdjustment>()
        val repo = object : InventoryRepository by backing {
            override suspend fun recordManagerAdjustments(
                branchId: String, type: MovementType, adjustments: List<StockAdjustment>,
            ): Result<Unit> {
                attempts += adjustments.single()
                return Result.failure(Exception("offline"))
            }
        }
        val vm = PilotViewModel(repo, this)
        advanceUntilIdle()
        val stock = assertNotNull(vm.uiState.value.manager.reorderSummary.single { it.itemId == "item-milk" }.currentStock)
        vm.submitAdjustment("item-milk", (stock + 10).toString(), MovementType.AUDIT, null)
        advanceUntilIdle()
        val pending = assertNotNull(vm.uiState.value.manager.pendingAdjustment)
        backing.recordManagerAdjustment("item-milk", 4.0, MovementType.RESTOCK, null).getOrThrow()
        vm.submitAdjustment("item-milk", "2", MovementType.RESTOCK, null)
        vm.retryAdjustment(pending)
        vm.retryAdjustment(pending)
        advanceUntilIdle()
        assertEquals(10.0, pending.movement.delta)
        assertEquals(listOf(pending.movement, pending.movement), attempts)
        vm.abandonAdjustment(pending)
        assertNull(vm.uiState.value.manager.pendingAdjustment)
        vm.retryAdjustment(pending)
        vm.submitAdjustment("item-milk", "2", MovementType.RESTOCK, null)
        advanceUntilIdle()
        assertEquals(3, attempts.size)
        assertTrue(attempts.last().id != pending.movement.id)
        assertEquals(2.0, attempts.last().delta)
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
    fun managerRefreshDerivesActiveItemsFromOneCompleteCatalog() = runTest {
        val seed = FakeInventoryRepository.defaultCatalog().mapIndexed { i, item -> item.copy(isActive = i != 0) }
        val backing = FakeInventoryRepository(seed, FakeInventoryRepository.DEFAULT_MANAGER)
        var complete = 0
        var active = 0
        val repo = object : InventoryRepository by backing {
            override suspend fun getAdminCatalog(): Result<List<CatalogItem>> {
                complete++
                return backing.getAdminCatalog()
            }
            override suspend fun getCatalogWithPresets(): Result<List<CatalogItem>> {
                active++
                return backing.getCatalogWithPresets()
            }
        }
        val vm = PilotViewModel(repo, this)
        advanceUntilIdle()
        assertEquals(1, complete)
        vm.refreshAll()
        advanceUntilIdle()
        assertEquals(2, complete)
        assertEquals(0, active)
        assertEquals(backing.getAdminCatalog().getOrThrow(), vm.uiState.value.admin.items)
        assertEquals(backing.getCatalogWithPresets().getOrThrow(), vm.uiState.value.catalog)
        assertTrue(vm.uiState.value.catalog.size < vm.uiState.value.admin.items.size)
    }

    @Test
    fun historyRefreshRunsOnceAndPublishesIndependentResultsAcrossTabReentry() = runTest {
        val backing = FakeInventoryRepository.createDemo(UserRole.MANAGER)
        val gate = CompletableDeferred<Unit>()
        var shifts = 0
        var movements = 0
        val repo = object : InventoryRepository by backing {
            override suspend fun shiftLists(branch: String, beforeDate: String?, limit: Int): Result<List<ShiftList>> {
                shifts++
                gate.await()
                return backing.shiftLists(branch, beforeDate, limit)
            }
            override suspend fun getMovementHistory(limit: Int): Result<List<StockMovementRecord>> {
                movements++
                return if (movements == 2) Result.failure(Exception("offline")) else backing.getMovementHistory(limit)
            }
        }
        val vm = PilotViewModel(repo, this)
        val branch = FakeInventoryRepository.DEFAULT_BRANCH_ID
        fun feed() = vm.uiState.value.historyByBranch.getValue(branch)
        advanceUntilIdle()
        assertEquals(0, shifts)
        vm.loadHistory(branch)
        advanceUntilIdle()
        val cached = feed().movements
        assertTrue(cached.isNotEmpty())
        assertTrue(feed().loadingShifts)
        assertFalse(feed().loadingMovements)
        gate.complete(Unit)
        advanceUntilIdle()
        vm.loadHistory(branch)
        advanceUntilIdle()
        assertEquals(1, shifts)
        assertEquals(1, movements)
        vm.refreshAll()
        vm.loadHistory(branch)
        advanceUntilIdle()
        assertEquals(2, shifts)
        assertEquals(2, movements)
        assertEquals(2L, feed().generation)
        assertTrue(feed().movementsFailed)
        assertFalse(feed().shiftsFailed)
        assertEquals(cached, feed().movements)
    }

    @Test
    fun historyPagesKeepBothSlotsOfBoundaryDayAndDoNotRepeatMovementReads() = runTest {
        val branch = FakeInventoryRepository.DEFAULT_BRANCH_ID
        val backing = FakeInventoryRepository(initialUser = FakeInventoryRepository.DEFAULT_MANAGER)
        val rows = (31 downTo 1).map { day ->
            ShiftList(branch, "2025-01-${day.toString().padStart(2, '0')}", ShiftSlot.NIGHT, "مدیر",
                "2025-02-01T10:00:00Z", 1, 1, 2.0)
        }.toMutableList()
        rows.add(30, rows[29].copy(slot = ShiftSlot.MORNING))
        val cursors = mutableListOf<String?>()
        var movementReads = 0
        val repo = object : InventoryRepository by backing {
            override suspend fun shiftLists(branch: String, beforeDate: String?, limit: Int): Result<List<ShiftList>> {
                cursors += beforeDate
                return Result.success(rows.filter { beforeDate == null || it.date < beforeDate }.take(limit))
            }
            override suspend fun getMovementHistory(limit: Int): Result<List<StockMovementRecord>> {
                movementReads++
                return Result.success(emptyList())
            }
        }
        val vm = PilotViewModel(repo, this)
        advanceUntilIdle()
        vm.loadHistory(branch)
        advanceUntilIdle()
        val first = vm.uiState.value.historyByBranch.getValue(branch)
        assertTrue(first.hasMore)
        assertEquals(29, first.lists.size)
        vm.loadHistory(branch, more = true)
        vm.loadHistory(branch, more = true)
        advanceUntilIdle()
        val all = vm.uiState.value.historyByBranch.getValue(branch)
        assertEquals(listOf(null, "2025-01-03"), cursors)
        assertEquals(rows, all.lists)
        assertFalse(all.hasMore)
        assertEquals(1, movementReads)
    }

    private suspend fun withRemote(
        respondTo: (Url) -> String,
        test: suspend (SupabaseInventoryRepository) -> Unit,
    ) {
        val engine = MockEngine { request ->
            respond(respondTo(request.url), headers = headersOf("Content-Type", "application/json"))
        }
        val client = createSupabaseClient("https://example.invalid", "test-key") {
            httpEngine = engine
            install(Auth) { minimalSettings() }
            install(Postgrest)
        }
        try {
            client.auth.importSession(AuthSession(
                "access", "refresh", expiresIn = 3600, tokenType = "bearer",
                user = UserInfo(aud = "authenticated", id = "u"),
            ))
            test(SupabaseInventoryRepository(client))
        } finally {
            client.close()
            engine.close()
        }
    }

    @Test
    fun remoteFeedCountsMixedItemsAndDefersQuantitiesUntilExpansionOrExport() = runTest {
        var details = 0
        val requests = mutableListOf<Url>()
        withRemote({ url ->
            requests += url
            val select = url.parameters["select"].orEmpty()
            when (url.encodedPath.substringAfterLast('/')) {
                "v_shift_consolidated_lists" -> """[{"branch_id":"a","shift_date":"2025-01-01","shift_slot":"MORNING",
                    "supervisor_name":"قدیمی","last_updated_at":"2025-01-01T10:00:00Z","submission_count":1,
                    "total_distinct_items":1,"total_quantity":2}]"""
                "shift_vouchers" -> """[{"id":"v","shift_date":"2025-01-01","shift_type":"MORNING",
                    "finalized_at":"2025-01-02T10:00:00Z","supervisor":{"full_name":"جدید"},"lines":[{"count":2}]}]"""
                "v_shift_consolidated_items" -> if ("quantity" in select) {
                    details++
                    """[{"item_id":"i","name":"شیر","base_unit":"لیتر","quantity":2}]"""
                } else """[{"shift_date":"2025-01-01","shift_slot":"MORNING","item_id":"i"}]"""
                "shift_voucher_items" -> if ("qty_base" in select) {
                    details++
                    """[{"item_id":"i","qty_base":3,"items":{"name":"شیر","base_unit":"لیتر"}},
                        {"item_id":"j","qty_base":4,"items":{"name":"آب","base_unit":"لیتر"}}]"""
                } else """[{"voucher_id":"v","item_id":"i"},{"voucher_id":"v","item_id":"j"}]"""
                else -> error("Unexpected request")
            }
        }) { repo ->
            val card = repo.shiftLists("a", limit = 31).getOrThrow().single()
            assertEquals(0, details)
            val header = requests.single { it.encodedPath.endsWith("/shift_vouchers") }
            assertEquals("31", header.parameters["limit"])
            assertTrue("shift_voucher_items(count)" in header.parameters["select"].orEmpty())
            assertFalse("qty_base" in header.parameters["select"].orEmpty())
            assertEquals(2, card.itemCount)
            assertEquals(2, card.submissions)
            assertEquals("جدید", card.supervisorName)
            assertTrue(card.hasDelayedEntry)
            assertNull(card.consolidatedItems)
            val items = repo.shiftItems(card).getOrThrow()
            assertEquals(5.0, items.single { it.itemId == "i" }.quantity)
            assertEquals(4.0, items.single { it.itemId == "j" }.quantity)
            assertEquals(items, repo.shiftItemsInRange("a", card.date, card.date).getOrThrow())
            assertEquals(4, details)
        }
    }

    @Test
    fun catalogAndReorderPaginationBoundPresetFiltersAndProjectHistoryColumns() = runTest {
        val calls = mutableListOf<Url>()
        withRemote({ url ->
            calls += url
            val table = url.encodedPath.substringAfterLast('/')
            val offset = url.parameters["offset"]?.toInt() ?: 0
            val ids = offset until minOf(offset + 500, 501)
            when (table) {
                "profiles" -> """[{"id":"u","full_name":"مدیر","role":"manager","branch_id":"a"}]"""
                "branches" -> """[{"id":"a","code":"a","name_fa":"الف"}]"""
                "branch_memberships", "item_unit_presets" -> "[]"
                "items" -> if (url.parameters["select"] == "id,name") """[{"id":"i0","name":"شیر"}]"""
                    else ids.joinToString(",", "[", "]") { """{"id":"i$it","name":"شیر","category":"c","base_unit":"u"}""" }
                "v_reorder_summary" -> ids.joinToString(",", "[", "]") {
                    """{"item_id":"i$it","name":"شیر","category":"c","base_unit":"u","safety_stock_base":1,
                        "avg_daily_burn":0,"suggested_biweekly_order":0,"stock_status":"HEALTHY"}"""
                }
                "stock_movements" -> """[{"id":"m","item_id":"i0","delta_base":2,"movement_type":"RESTOCK","reported_by":"u"}]"""
                else -> error("Unexpected request")
            }
        }) { repo ->
            assertEquals(501, repo.getAdminCatalog().getOrThrow().distinctBy { it.id }.size)
            assertEquals(501, repo.getReorderSummary().getOrThrow().distinctBy { it.itemId }.size)
            val batches = calls.filter { it.encodedPath.endsWith("/item_unit_presets") }
            assertEquals(7, batches.size)
            assertTrue(batches.all { checkNotNull(it.parameters["item_id"]).split(',').size <= 80 })
            assertEquals("شیر", repo.getMovementHistory().getOrThrow().single().itemName)
            val projection = calls.single { it.encodedPath.endsWith("/stock_movements") }.parameters["select"]
            assertFalse("*" in assertNotNull(projection))
            assertEquals("id,name", calls.last().parameters["select"])
        }
    }

    @Test
    fun rapidVoucherUpsertsReuseValidatedContextUntilSwitchRoleChangeOrLogout() = runTest {
        val calls = mutableListOf<String>()
        var role = "manager"
        withRemote({ url ->
            val table = url.encodedPath.substringAfterLast('/')
            calls += table
            when (table) {
                "profiles" -> """[{"id":"u","full_name":"مدیر","role":"$role","branch_id":"a"}]"""
                "branches" -> """[{"id":"a","code":"a","name_fa":"الف"},{"id":"b","code":"b","name_fa":"ب"}]"""
                "branch_memberships" -> "[]"
                "shift_voucher_items" -> """[{"id":"line","voucher_id":"v","item_id":"i","qty_base":1}]"""
                "logout" -> "{}"
                else -> error("Unexpected request $table")
            }
        }) { repo ->
            assertEquals("a", repo.currentSession().getOrThrow()?.activeBranchId)
            repeat(5) { repo.upsertVoucherItem("v", "i", it + 1.0).getOrThrow() }
            assertEquals(5, calls.count { it == "shift_voucher_items" })
            assertEquals(1, calls.count { it == "profiles" })
            assertEquals("b", repo.setActiveBranch("b").getOrThrow().activeBranchId)
            repo.upsertVoucherItem("v", "i", 6.0).getOrThrow()
            for (table in listOf("profiles", "branches", "branch_memberships")) {
                assertEquals(2, calls.count { it == table })
            }
            role = "staff"
            assertFalse(assertNotNull(repo.currentSession().getOrThrow()).isAdmin)
            assertTrue(repo.setActiveBranch("b").isFailure)
            repo.signOut().getOrThrow()
            assertTrue(repo.upsertVoucherItem("v", "i", 7.0).isFailure)
            assertEquals(6, calls.count { it == "shift_voucher_items" })
        }
    }

    @Test
    fun offlineManagerRefreshRetainsRowsUntilRetrySucceeds() = runTest {
        val backing = FakeInventoryRepository(initialUser = FakeInventoryRepository.DEFAULT_MANAGER)
        var offline = false
        val repo = object : InventoryRepository by backing {
            override suspend fun getReorderSummary(): Result<List<ReorderSummaryItem>> =
                if (offline) Result.failure(Exception("offline")) else backing.getReorderSummary()
        }
        val vm = PilotViewModel(repo, this)
        advanceUntilIdle()
        val rows = vm.uiState.value.manager.reorderSummary
        assertTrue(rows.isNotEmpty())
        offline = true
        vm.loadManagerData()
        advanceUntilIdle()
        val failed = vm.uiState.value.manager
        assertEquals(rows, failed.reorderSummary)
        assertFalse(failed.isLoading)
        assertTrue(assertNotNull(failed.summaryError).contains("اینترنت"))
        offline = false
        backing.recordManagerAdjustment("item-milk", 5.0, MovementType.RESTOCK, null).getOrThrow()
        vm.refreshAll()
        advanceUntilIdle()
        val recovered = vm.uiState.value.manager
        assertNull(recovered.summaryError)
        assertEquals(backing.getReorderSummary().getOrThrow(), recovered.reorderSummary)
        assertTrue(rows != recovered.reorderSummary)
    }

    private class DelayedInventory(
        val backing: FakeInventoryRepository = FakeInventoryRepository(initialUser = FakeInventoryRepository.DEFAULT_MANAGER),
    ) : InventoryRepository by backing {
        val release = CompletableDeferred<Unit>()
        var delayed = false
        var failDelayed = false
        var waiting = 0

        private suspend fun <T> hold(snapshot: Result<T>): Result<T> {
            if (!delayed) return snapshot
            waiting++
            release.await()
            return if (failDelayed) Result.failure(Exception("offline")) else snapshot
        }

        override suspend fun getCatalogWithPresets() = hold(backing.getCatalogWithPresets())
        override suspend fun getAdminCatalog() = hold(backing.getAdminCatalog())
        override suspend fun getReorderSummary() = hold(backing.getReorderSummary())
    }

    @Test
    fun previousBranchCannotReplaceInventoryAfterSwitch() = runTest {
        val repo = DelayedInventory()
        val vm = PilotViewModel(repo, this)
        advanceUntilIdle()
        assertTrue(vm.uiState.value.catalog.isNotEmpty())
        repo.delayed = true
        vm.loadCatalog() // Overlap an independent catalog request with the combined manager refresh.
        vm.refreshAll()
        advanceUntilIdle()
        assertEquals(3, repo.waiting)
        repo.delayed = false
        vm.switchBranch(FakeInventoryRepository.SECOND_BRANCH_ID)
        advanceUntilIdle()
        val switched = vm.uiState.value
        assertEquals(FakeInventoryRepository.SECOND_BRANCH_ID, assertIs<AuthState.Authenticated>(switched.auth).session.activeBranchId)
        assertTrue(switched.catalog.isEmpty())
        assertTrue(switched.admin.items.isEmpty())
        assertTrue(switched.manager.reorderSummary.isEmpty())
        repo.release.complete(Unit)
        advanceUntilIdle()
        assertEquals(switched, vm.uiState.value)
    }

    @Test
    fun olderFailuresCannotOverwriteSuccessfulSameBranchRefresh() = runTest {
        val repo = DelayedInventory()
        val vm = PilotViewModel(repo, this)
        advanceUntilIdle()
        repo.delayed = true
        repo.failDelayed = true
        vm.loadCatalog()
        vm.refreshAll()
        advanceUntilIdle()
        assertEquals(3, repo.waiting)
        repo.delayed = false
        vm.refreshAll()
        advanceUntilIdle()
        val fresh = vm.uiState.value
        assertNull(fresh.errorMessage)
        assertFalse(fresh.isCatalogLoading || fresh.manager.isLoading || fresh.admin.isLoading)
        repo.release.complete(Unit)
        advanceUntilIdle()
        assertEquals(fresh, vm.uiState.value)
    }

    @Test
    fun sameAccountLoginIgnoresLoadsFromPreviousSession() = runTest {
        val repo = DelayedInventory()
        repo.backing.signIn("manager@demo.local", "pass").getOrThrow()
        repo.delayed = true
        repo.failDelayed = true
        val vm = PilotViewModel(repo, this)
        advanceUntilIdle()
        vm.loadCatalog()
        advanceUntilIdle()
        assertEquals(3, repo.waiting)
        val oldAuth = assertIs<AuthState.Authenticated>(vm.uiState.value.auth)
        vm.signOut()
        advanceUntilIdle()
        repo.delayed = false
        vm.signIn("manager@demo.local", "pass", LoginRoleMode.MANAGER)
        advanceUntilIdle()
        vm.loadCatalog() // Match the old session's catalog generation as well as its identity values.
        advanceUntilIdle()
        val fresh = vm.uiState.value
        assertEquals(oldAuth, fresh.auth)
        assertTrue(fresh.manager.reorderSummary.isNotEmpty())
        repo.release.complete(Unit)
        advanceUntilIdle()
        assertEquals(fresh, vm.uiState.value)
    }

    @Test
    fun signOutDuringBranchSwitchCannotRestoreAuthentication() = runTest {
        val backing = FakeInventoryRepository(initialUser = FakeInventoryRepository.DEFAULT_MANAGER)
        val release = CompletableDeferred<Unit>()
        val repo = object : InventoryRepository by backing {
            override suspend fun setActiveBranch(branchId: String): Result<UserSession> {
                val response = backing.setActiveBranch(branchId)
                release.await()
                return response
            }
        }
        val vm = PilotViewModel(repo, this)
        advanceUntilIdle()
        vm.switchBranch(FakeInventoryRepository.SECOND_BRANCH_ID)
        advanceUntilIdle()
        assertTrue(vm.uiState.value.isBranchSwitching)
        vm.signOut()
        assertTrue(vm.uiState.value.catalog.isEmpty())
        advanceUntilIdle()
        release.complete(Unit)
        advanceUntilIdle()
        assertEquals(AuthState.LoggedOut, vm.uiState.value.auth)
        assertFalse(vm.uiState.value.isBranchSwitching)
        assertNull(repo.cachedUserId())
    }

    @Test
    fun supervisorDirectoryFailureDoesNotAuthorizeProfileFallback() = runTest {
        var offline = true
        val repo = object : InventoryRepository by FakeInventoryRepository() {
            override suspend fun supervisors(branch: String): Result<List<ShiftSupervisor>> =
                if (offline) Result.failure(Exception("offline")) else Result.success(emptyList())
        }
        val branch = FakeInventoryRepository.DEFAULT_BRANCH_ID
        val name = "سرشیفت نمونه"
        assertEquals(SupervisorDirectoryState.Failed, loadSupervisorDirectory(repo, branch, name))
        offline = false
        val recovered = assertIs<SupervisorDirectoryState.Ready>(loadSupervisorDirectory(repo, branch, name))
        assertTrue(recovered.choices.isEmpty())
        assertEquals(name, assertNotNull(recovered.authenticated).second)
    }

    @Test
    fun transportFailureDuringSupabaseLogoutClearsStoredAndActiveSession() = runTest {
        var attempted = false
        val engine = MockEngine {
            attempted = true
            throw IllegalStateException("offline")
        }
        val client = createSupabaseClient("https://example.invalid", "test-key") {
            httpEngine = engine
            install(Auth) { minimalSettings(autoSaveToStorage = true) }
        }
        try {
            val auth = client.auth
            auth.importSession(AuthSession("access", "refresh", expiresIn = 3600, tokenType = "bearer"))
            assertNotNull(auth.currentSessionOrNull())
            assertNotNull(auth.sessionManager.loadSessionOrNull())
            val result = SupabaseInventoryRepository(client).signOut()
            assertTrue(attempted)
            assertTrue(result.isFailure)
            assertNull(auth.currentSessionOrNull())
            assertNull(auth.sessionManager.loadSessionOrNull())
        } finally {
            client.close()
            engine.close()
        }
    }

    @Test
    fun failedRemoteSignOutClearsLocalStateAndRejectsLateInventory() = runTest {
        val inventory = DelayedInventory()
        val repo = object : InventoryRepository by inventory {
            override suspend fun signOut(): Result<Unit> {
                inventory.backing.signOut().getOrThrow()
                return Result.failure(Exception("offline"))
            }
        }
        val vm = PilotViewModel(repo, this)
        advanceUntilIdle()
        assertNotNull(repo.cachedUserId())
        inventory.delayed = true
        vm.loadCatalog()
        vm.refreshAll()
        advanceUntilIdle()
        assertEquals(3, inventory.waiting)
        vm.signOut()
        advanceUntilIdle()
        assertNull(repo.cachedUserId())
        val signedOut = vm.uiState.value
        assertEquals(AuthState.LoggedOut, signedOut.auth)
        assertTrue(signedOut.catalog.isEmpty() && signedOut.admin.items.isEmpty() && signedOut.manager.reorderSummary.isEmpty())
        assertNull(signedOut.successMessage)
        assertTrue(assertNotNull(signedOut.errorMessage).contains("سرور"))
        inventory.release.complete(Unit)
        advanceUntilIdle()
        assertEquals(signedOut, vm.uiState.value)
    }

    @Test
    fun loadFailuresSetCatalogAndSummaryErrorsAndRetryClearsThem() = runTest {
        val repo = FakeInventoryRepository(initialUser = FakeInventoryRepository.DEFAULT_MANAGER)
        var failing = true
        val connection = object : InventoryRepository by repo {
            override suspend fun getAdminCatalog(): Result<List<CatalogItem>> =
                if (failing) Result.failure(Exception("java.net.UnknownHostException: offline"))
                else repo.getAdminCatalog()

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

    private class ControlledVouchers(
        val backing: FakeInventoryRepository = FakeInventoryRepository.createDemo(UserRole.STAFF),
    ) : InventoryRepository by backing {
        var loadGate: CompletableDeferred<Unit>? = null
        var writeGate: CompletableDeferred<Unit>? = null
        var finalizeGate: CompletableDeferred<Unit>? = null
        var failLoad = false
        var failWrite = false
        var wrongItemOwner = false
        val writes = mutableListOf<Pair<String, Double>>()
        var finalizations = 0

        override suspend fun getOrCreateOpenShiftVoucher(
            branchId: String, shiftDateIso: String, shiftType: ShiftSlot, note: String?,
        ): Result<ShiftVoucher> {
            loadGate?.await()
            if (failLoad) return Result.failure(Exception("offline"))
            return backing.getOrCreateOpenShiftVoucher(branchId, shiftDateIso, shiftType, note)
        }

        override suspend fun upsertVoucherItem(
            voucherId: String, itemId: String, qtyBase: Double, note: String?,
        ): Result<ShiftVoucherItem> {
            writes += voucherId to qtyBase
            writeGate?.await()
            if (failWrite) return Result.failure(Exception("timeout"))
            return backing.upsertVoucherItem(voucherId, itemId, qtyBase, note).map {
                if (wrongItemOwner) it.copy(voucherId = "foreign") else it
            }
        }

        override suspend fun removeVoucherItem(voucherId: String, itemId: String): Result<Unit> {
            writeGate?.await()
            return backing.removeVoucherItem(voucherId, itemId)
        }

        override suspend fun finalizeShiftVoucher(voucherId: String): Result<ShiftVoucher> {
            finalizations++
            finalizeGate?.await()
            return backing.finalizeShiftVoucher(voucherId)
        }
    }

    private fun PilotViewModel.syrup() = uiState.value.catalog.first { it.id == "item-syrup" }

    private class ShiftStorage : DraftStorage {
        private val data = mutableMapOf<String, String>()
        override fun read(key: String) = data[key]
        override fun write(key: String, value: String?) {
            if (value == null) data.remove(key) else data[key] = value
        }
    }

    @Test
    fun midnightKeepsConfirmedNightVoucherAndPendingWriteThroughRefresh() = runTest {
        val repo = ControlledVouchers()
        val vm = PilotViewModel(repo, this, ShiftStorage())
        advanceUntilIdle()
        val auth = assertIs<AuthState.Authenticated>(vm.uiState.value.auth)
        val night = ActiveShiftContext(FakeInventoryRepository.DEFAULT_BRANCH_ID, "2026-12-27", ShiftSlot.NIGHT, null, "شایان")
        vm.restoreShift(auth.profile.id, night.branchId, night.shiftDateIso, night.shiftSlot)
        vm.confirmShift(night)
        advanceUntilIdle()
        val item = vm.syrup()
        vm.addCustomQuantityToVoucher(item, "۳")
        advanceUntilIdle()
        val before = assertNotNull(vm.uiState.value.shiftVoucher.voucher)
        assertTrue(vm.uiState.value.supervisorDraft.draftLines.isEmpty())
        val gate = CompletableDeferred<Unit>()
        repo.writeGate = gate
        vm.addCustomQuantityToVoucher(item, "۲")
        advanceUntilIdle()

        // The workspace clock crosses midnight while the second upsert is in flight.
        vm.restoreShift(auth.profile.id, night.branchId, "2026-12-28", ShiftSlot.MORNING)
        vm.refreshAll()
        gate.complete(Unit)
        advanceUntilIdle()
        val after = vm.uiState.value
        assertEquals(auth, after.auth)
        assertEquals(night, after.supervisorDraft.context)
        assertEquals(before.id, after.shiftVoucher.voucher?.id)
        assertEquals("2026-12-27", after.shiftVoucher.voucher?.shiftDateIso)
        assertEquals(ShiftSlot.NIGHT, after.shiftVoucher.voucher?.shiftType)
        assertEquals(5.0, after.shiftVoucher.items.single().qtyBase)
        assertEquals(0, after.shiftVoucher.pendingVoucherWrites)
        assertEquals(listOf(before.id to 3.0, before.id to 5.0), repo.writes)
    }

    @Test
    fun failedSameShiftRefreshRetainsItemsUntilRetryAndNeverLogsOut() = runTest {
        val repo = ControlledVouchers()
        val vm = PilotViewModel(repo, this)
        advanceUntilIdle()
        val night = ActiveShiftContext(FakeInventoryRepository.DEFAULT_BRANCH_ID, "2026-12-27", ShiftSlot.NIGHT, null, "شایان")
        vm.confirmShift(night)
        advanceUntilIdle()
        vm.addCustomQuantityToVoucher(vm.syrup(), "۳")
        advanceUntilIdle()
        val before = vm.uiState.value
        repo.failLoad = true
        vm.refreshAll()
        assertEquals(before.shiftVoucher.items, vm.uiState.value.shiftVoucher.items)
        advanceUntilIdle()
        val failed = vm.uiState.value
        assertEquals(before.auth, failed.auth)
        assertEquals(night, failed.supervisorDraft.context)
        assertEquals(before.shiftVoucher.voucher, failed.shiftVoucher.voucher)
        assertEquals(before.shiftVoucher.items, failed.shiftVoucher.items)
        assertNotNull(failed.shiftVoucher.error)
        assertFalse(failed.shiftVoucher.canEditQuantities(night))
        repo.failLoad = false
        vm.loadActiveShiftVoucher()
        advanceUntilIdle()
        assertTrue(vm.uiState.value.shiftVoucher.canEditQuantities(night))
        assertEquals(before.shiftVoucher.items, vm.uiState.value.shiftVoucher.items)
    }

    @Test
    fun expiryRestoresNightVoucherOnlyForItsOwnerAfterReauthentication() = runTest {
        for (sameUser in listOf(true, false)) {
            val expired = CompletableDeferred<Unit>()
            val repo = ControlledVouchers(FakeInventoryRepository(initialUser = null))
            val connection = object : InventoryRepository by repo {
                override fun observeSessionExpired(): Flow<Unit> = flow {
                    expired.await()
                    emit(Unit)
                }
            }
            val vm = PilotViewModel(connection, this, ShiftStorage())
            advanceUntilIdle()
            vm.signIn("staff@demo.local", "pass")
            advanceUntilIdle()
            val night = ActiveShiftContext(FakeInventoryRepository.DEFAULT_BRANCH_ID, "2024-01-02", ShiftSlot.NIGHT, null, "شایان")
            vm.confirmShift(night)
            advanceUntilIdle()
            vm.addCustomQuantityToVoucher(vm.uiState.value.catalog.first(), "۴")
            vm.setDraftNote("یادداشت شب")
            advanceUntilIdle()
            val before = vm.uiState.value.shiftVoucher
            assertEquals(4.0, before.items.single().qtyBase)
            val item = vm.uiState.value.catalog.first()
            val edits = assertNotNull(before.quantityEdits)
            edits.forItem(item).text = "۵"
            edits.editingItemId = item.id
            edits.editText = "۷"
            expired.complete(Unit)
            advanceUntilIdle()
            assertEquals(AuthState.LoggedOut, vm.uiState.value.auth)
            assertTrue(assertNotNull(vm.uiState.value.errorMessage).contains("دوباره وارد شوید"))
            assertNull(vm.uiState.value.shiftVoucher.voucher)
            vm.signIn(if (sameUser) "staff@demo.local" else "manager@demo.local", "pass")
            advanceUntilIdle()
            val state = vm.uiState.value
            assertIs<AuthState.Authenticated>(state.auth)
            if (sameUser) {
                assertEquals(night, state.supervisorDraft.context)
                assertEquals("یادداشت شب", state.supervisorDraft.note)
                assertEquals(before.voucher?.id, state.shiftVoucher.voucher?.id)
                assertEquals(before.items, state.shiftVoucher.items)
                assertTrue(state.shiftVoucher.canEditQuantities(night))
                val resumed = assertNotNull(state.shiftVoucher.quantityEdits)
                assertEquals("۵", resumed.forItem(item).text)
                assertEquals(item.id, resumed.editingItemId)
                assertEquals("۷", resumed.editText)
            } else {
                assertNull(state.supervisorDraft.context)
                assertTrue(state.supervisorDraft.note.isEmpty())
                assertTrue(state.shiftVoucher.items.isEmpty())
                assertNull(state.shiftVoucher.quantityEdits)
            }
        }
    }

    @Test
    fun reauthenticationWaitsForOutstandingSaveOnOriginalBranchWithoutReplayingIt() = runTest {
        val branch = FakeInventoryRepository.SECOND_BRANCH_ID
        val items = FakeInventoryRepository.defaultCatalog(branch)
        val repo = ControlledVouchers(FakeInventoryRepository(seedItems = items, initialUser = null))
        val expired = CompletableDeferred<Unit>()
        val connection = object : InventoryRepository by repo {
            override fun observeSessionExpired(): Flow<Unit> = flow {
                expired.await()
                emit(Unit)
            }
        }
        val vm = PilotViewModel(connection, this)
        advanceUntilIdle()
        vm.signIn("manager@demo.local", "pass")
        advanceUntilIdle()
        vm.switchBranch(branch)
        advanceUntilIdle()
        val night = ActiveShiftContext(branch, "2024-01-02", ShiftSlot.NIGHT, null, "شایان")
        vm.confirmShift(night)
        advanceUntilIdle()
        val id = assertNotNull(vm.uiState.value.shiftVoucher.voucher).id
        val gate = CompletableDeferred<Unit>()
        repo.writeGate = gate
        vm.addCustomQuantityToVoucher(items.first(), "۳")
        advanceUntilIdle()
        expired.complete(Unit)
        advanceUntilIdle()
        vm.signIn("manager@demo.local", "pass")
        advanceUntilIdle()
        assertTrue(vm.uiState.value.shiftVoucher.isLoading)
        gate.complete(Unit)
        advanceUntilIdle()
        val state = vm.uiState.value
        assertEquals(branch, assertIs<AuthState.Authenticated>(state.auth).session.activeBranchId)
        assertEquals(night, state.supervisorDraft.context)
        assertEquals(id, state.shiftVoucher.voucher?.id)
        assertEquals(3.0, state.shiftVoucher.items.single().qtyBase)
        assertEquals(0, state.shiftVoucher.pendingVoucherWrites)
        assertEquals(listOf(id to 3.0), repo.writes)
    }

    @Test
    fun presetDecrementFloorsBothDraftAndVoucherAtZero() = runTest {
        val vm = PilotViewModel(ControlledVouchers(), this)
        advanceUntilIdle()
        val item = vm.syrup()
        val step = item.presets.first().multiplierToBase
        assertEquals(750.0, step)
        for ((start, expected) in listOf(
            0.0 to null, 0.5 to null, 100.0 to null, 750.0 to null, 1500.0 to 750.0, 0.75 to 0.5,
        )) {
            val delta = if (start == 0.75) 0.25 else step
            if (start > 0) {
                vm.addCustomQuantityToDraft(item, formatQuantity(start))
                vm.setVoucherItemQuantity(item, formatQuantity(start))
            }
            vm.decreaseDraftQuantity(item.id, delta)
            vm.decreaseVoucherQuantity(item.id, delta)
            advanceUntilIdle()
            assertEquals(listOfNotNull(expected), vm.uiState.value.shiftVoucher.items.map { it.qtyBase })
            assertEquals(listOfNotNull(expected), vm.uiState.value.supervisorDraft.draftLines.map { it.quantityBase })
            vm.removeDraftLine(item.id)
            vm.removeVoucherItem(item.id)
            advanceUntilIdle()
        }
    }

    @Test
    fun queuedTapsUseLatestQuantityAndAccurateBoundedNotes() = runTest {
        val repo = ControlledVouchers()
        val vm = PilotViewModel(repo, this)
        advanceUntilIdle()
        val item = vm.syrup()
        val gate = CompletableDeferred<Unit>()
        repo.writeGate = gate
        repeat(2) {
            vm.addPresetToVoucher(item, item.presets.first())
            vm.addPresetToDraft(item, item.presets.first())
        }
        advanceUntilIdle()
        assertEquals(2, vm.uiState.value.shiftVoucher.pendingVoucherWrites)
        assertEquals(listOf(750.0), repo.writes.map { it.second })
        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(1500.0, vm.uiState.value.shiftVoucher.items.single().qtyBase)
        assertNull(vm.uiState.value.shiftVoucher.items.single().note)
        vm.addCustomQuantityToDraft(item, "۱/۵")
        vm.addCustomQuantityToVoucher(item, "۱/۵")
        vm.decreaseVoucherQuantity(item.id)
        vm.decreaseVoucherQuantity(item.id, 750.0)
        advanceUntilIdle()
        assertEquals(listOf(750.0, 1500.0, 1501.5, 1500.5, 750.5), repo.writes.map { it.second })
        assertEquals("۱۵۰۰ ${item.baseUnit} + ۱.۵ ${item.baseUnit}", vm.uiState.value.supervisorDraft.draftLines.single().displaySummary)
        assertEquals(0, vm.uiState.value.shiftVoucher.pendingVoucherWrites)
        val voucher = assertNotNull(vm.uiState.value.shiftVoucher.voucher)
        val saved = repo.backing.getOrCreateOpenShiftVoucher(voucher.branchId, voucher.shiftDateIso, voucher.shiftType)
            .getOrThrow().items.single()
        assertEquals(750.5, saved.qtyBase)
        assertNull(saved.note)
        vm.removeVoucherItem(item.id)
        vm.addCustomQuantityToVoucher(item, "۲")
        advanceUntilIdle()
        assertEquals(2.0, vm.uiState.value.shiftVoucher.items.single().qtyBase)
    }

    @Test
    fun fractionalStepsDoNotLeavePhantomLines() = runTest {
        val vm = PilotViewModel(ControlledVouchers(), this)
        advanceUntilIdle()
        val item = vm.syrup()
        val step = item.presets.first().copy(multiplierToBase = 0.05)
        repeat(20) {
            vm.addPresetToDraft(item, step)
            vm.addPresetToVoucher(item, step)
        }
        advanceUntilIdle()
        assertEquals(1.0, vm.uiState.value.shiftVoucher.items.single().qtyBase)
        assertEquals(1.0, vm.uiState.value.supervisorDraft.draftLines.single().quantityBase)
        vm.decreaseDraftQuantity(item.id)
        vm.decreaseVoucherQuantity(item.id)
        advanceUntilIdle()
        assertTrue(vm.uiState.value.shiftVoucher.items.isEmpty())
        assertTrue(vm.uiState.value.supervisorDraft.draftLines.isEmpty())
    }

    @Test
    fun editingPreservesPrecisionAndInvalidOrOversizedTotalsNeverReachStorage() = runTest {
        val repo = ControlledVouchers()
        val vm = PilotViewModel(repo, this)
        advanceUntilIdle()
        val item = vm.syrup()
        vm.addCustomQuantityToVoucher(item, "۱٫۲۳۴")
        advanceUntilIdle()
        vm.setVoucherItemQuantity(item, formatQuantity(vm.uiState.value.shiftVoucher.items.single().qtyBase))
        advanceUntilIdle()
        assertEquals(1.234, vm.uiState.value.shiftVoucher.items.single().qtyBase)
        vm.setVoucherItemQuantity(item, "1000000")
        vm.addCustomQuantityToDraft(item, "1000000")
        vm.addCustomQuantityToDraft(item, "1")
        vm.addCustomQuantityToVoucher(item, "1")
        vm.upsertVoucherItem(item, Double.MAX_VALUE)
        for (text in listOf("1,5", "۱٬۵", "1 2", "1,,2", "1e20", "0.0000004")) {
            vm.addCustomQuantityToDraft(item, text)
            vm.setVoucherItemQuantity(item, text)
        }
        advanceUntilIdle()
        assertEquals(1_000_000.0, vm.uiState.value.supervisorDraft.draftLines.single().quantityBase)
        assertEquals(1_000_000.0, vm.uiState.value.shiftVoucher.items.single().qtyBase)
        assertEquals(listOf(1.234, 1.234, 1_000_000.0), repo.writes.map { it.second })
        assertNotNull(vm.uiState.value.errorMessage)
    }

    @Test
    fun initialLoadingAndFailureNeverRouteToDirectDispatch() = runTest {
        val repo = ControlledVouchers()
        val gate = CompletableDeferred<Unit>()
        repo.loadGate = gate
        val vm = PilotViewModel(repo, this)
        advanceUntilIdle()
        val item = vm.syrup()
        fun tryAdding() {
            val state = vm.uiState.value.shiftVoucher
            assertTrue(state.usesVoucher)
            assertNull(state.voucher)
            vm.addPresetToVoucher(item, item.presets.first())
            vm.addCustomQuantityToVoucher(item, "۲")
            vm.finalizeActiveShiftVoucher()
            assertTrue(vm.uiState.value.supervisorDraft.draftLines.isEmpty())
        }
        assertTrue(vm.uiState.value.shiftVoucher.isLoading)
        tryAdding()
        repo.failLoad = true
        gate.complete(Unit)
        advanceUntilIdle()
        assertNotNull(vm.uiState.value.shiftVoucher.error)
        tryAdding()
        repo.failLoad = false
        vm.loadActiveShiftVoucher()
        advanceUntilIdle()
        assertNotNull(vm.uiState.value.shiftVoucher.voucher)
        assertTrue(repo.writes.isEmpty())
        assertEquals(0, repo.finalizations)
    }

    private suspend fun failure(status: HttpStatusCode, code: String): PostgrestRestException {
        val client = HttpClient(MockEngine { respond("", status) })
        return try {
            PostgrestRestException("server detail", null, null, code, client.get("https://example.invalid"))
        } finally {
            client.close()
        }
    }

    @Test
    fun unauthorizedWriteDoesNotEndSessionOrLoseLastConfirmedQuantity() = runTest {
        val backing = FakeInventoryRepository()
        val unauthorized = failure(HttpStatusCode.Unauthorized, "PGRST301")
        var reject = false
        val repo = object : InventoryRepository by backing {
            override suspend fun upsertVoucherItem(
                voucherId: String, itemId: String, qtyBase: Double, note: String?,
            ): Result<ShiftVoucherItem> = if (reject) Result.failure(unauthorized)
                else backing.upsertVoucherItem(voucherId, itemId, qtyBase, note)
        }
        val vm = PilotViewModel(repo, this)
        advanceUntilIdle()
        val item = vm.uiState.value.catalog.first()
        vm.addCustomQuantityToVoucher(item, "۴")
        advanceUntilIdle()
        val before = vm.uiState.value
        reject = true
        var saved = true
        vm.setVoucherItemQuantity(item, "۷") { saved = it }
        advanceUntilIdle()
        assertFalse(saved)
        assertEquals(before.auth, vm.uiState.value.auth)
        assertEquals(before.shiftVoucher.voucher, vm.uiState.value.shiftVoucher.voucher)
        assertEquals(4.0, vm.uiState.value.shiftVoucher.items.single().qtyBase)
        assertTrue(assertNotNull(vm.uiState.value.errorMessage).contains("نشست"))
        reject = false
        vm.setVoucherItemQuantity(item, "۷") { saved = it }
        advanceUntilIdle()
        assertTrue(saved)
        assertEquals(7.0, vm.uiState.value.shiftVoucher.items.single().qtyBase)
    }

    @Test
    fun postgrestErrorsAreNotConnectivityFailures() = runTest {
        val missing = failure(HttpStatusCode.NotFound, "PGRST205")
        assertEquals("SCHEMA HTTP=404 code=PGRST205", missing.voucherDiagnostic())
        val repo = object : InventoryRepository by FakeInventoryRepository.createDemo(UserRole.STAFF) {
            override suspend fun getOrCreateOpenShiftVoucher(
                branchId: String, shiftDateIso: String, shiftType: ShiftSlot, note: String?,
            ): Result<ShiftVoucher> = Result.failure(missing)
        }
        val vm = PilotViewModel(repo, this)
        advanceUntilIdle()
        val state = vm.uiState.value
        assertTrue(state.auth is AuthState.Authenticated)
        assertTrue(state.catalog.isNotEmpty())
        assertFalse(state.shiftVoucher.isLoading)
        assertTrue(state.shiftVoucher.usesVoucher)
        assertNull(state.shiftVoucher.voucher)
        assertFalse(state.shiftVoucher.canEditQuantities(state.supervisorDraft.context))
        assertEquals("ساختار پایگاه داده سرور به‌روز نیست. با مدیر سامانه تماس بگیرید.", state.shiftVoucher.error)
        val denied = failure(HttpStatusCode.Forbidden, "42501")
        assertEquals("PERMISSION HTTP=403 code=42501", denied.voucherDiagnostic())
        assertEquals("دسترسی لازم برای این عملیات را ندارید.", denied.userMessage("fallback"))
        assertEquals("fallback", failure(HttpStatusCode.InternalServerError, "XX000").userMessage("fallback"))
        assertEquals("fallback", SerializationException("https://example.invalid مقدار").userMessage("fallback"))
        val offline = HttpRequestException("failed", HttpRequestBuilder())
        assertEquals("TRANSPORT", offline.voucherDiagnostic())
        assertEquals("ارتباط با سرور برقرار نشد. اتصال اینترنت را بررسی کنید و دوباره تلاش کنید.", offline.userMessage("fallback"))
    }

    @Test
    fun delayedFlagAloneDoesNotDiscardTheOpenVoucherOrRestartItsLoad() = runTest {
        val repo = ControlledVouchers()
        val vm = PilotViewModel(repo, this)
        advanceUntilIdle()
        val initial = assertNotNull(vm.uiState.value.shiftVoucher.voucher)
        vm.confirmShift(ActiveShiftContext(initial.branchId, initial.shiftDateIso, initial.shiftType, null, "سرشیفت"))
        advanceUntilIdle()
        val loaded = vm.uiState.value.shiftVoucher
        repo.failLoad = true
        vm.updateDelayedEntry(true, initial.shiftDateIso, initial.shiftType)
        advanceUntilIdle()
        val delayed = assertNotNull(vm.uiState.value.supervisorDraft.context)
        assertTrue(delayed.isDelayed)
        assertEquals(loaded, vm.uiState.value.shiftVoucher)
        assertTrue(loaded.canEditQuantities(delayed))
        assertFalse(loaded.copy(isLoading = true).canEditQuantities(delayed))
        assertFalse(loaded.copy(isFinalizing = true).canEditQuantities(delayed))
        assertFalse(loaded.copy(voucher = initial.copy(status = ShiftVoucherStatus.FINALIZED)).canEditQuantities(delayed))
        assertFalse(loaded.canEditQuantities(delayed.copy(branchId = "other")))
        assertFalse(loaded.canEditQuantities(delayed.copy(shiftDateIso = "2024-01-03")))
        val otherSlot = ShiftSlot.entries.first { it != delayed.shiftSlot }
        assertFalse(loaded.canEditQuantities(delayed.copy(shiftSlot = otherSlot)))

        repo.failLoad = false
        vm.updateDelayedEntry(true, "2024-01-03", ShiftSlot.NIGHT)
        val loading = vm.uiState.value.shiftVoucher
        assertTrue(loading.isLoading)
        vm.updateDelayedEntry(true, "2024-01-03", ShiftSlot.NIGHT)
        assertEquals(loading, vm.uiState.value.shiftVoucher)
        advanceUntilIdle()
        assertEquals("2024-01-03", vm.uiState.value.shiftVoucher.voucher?.shiftDateIso)
        assertTrue(vm.uiState.value.shiftVoucher.canEditQuantities(vm.uiState.value.supervisorDraft.context))
    }

    @Test
    fun delayedMorningTwoDaysAgoPreservesSavedLinesAcrossSwitchesAndFinalizes() = runTest {
        val repo = ControlledVouchers()
        val vm = PilotViewModel(repo, this)
        advanceUntilIdle()
        val branch = assertNotNull(vm.uiState.value.shiftVoucher.voucher).branchId
        val today = localShiftTime().date
        val target = today.minus(2, DateTimeUnit.DAY).toString()
        vm.confirmShift(ActiveShiftContext(branch, today.toString(), ShiftSlot.NIGHT, null, "سرشیفت"))
        advanceUntilIdle()
        val night = assertNotNull(vm.uiState.value.shiftVoucher.voucher)
        val item = vm.syrup()
        val gate = CompletableDeferred<Unit>()
        repo.writeGate = gate
        vm.addCustomQuantityToVoucher(item, "۳")
        vm.addCustomQuantityToVoucher(item, "۲")
        advanceUntilIdle()
        vm.updateDelayedEntry(true, target, ShiftSlot.MORNING)
        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(night.id, vm.uiState.value.shiftVoucher.voucher?.id)
        assertEquals(5.0, vm.uiState.value.shiftVoucher.items.single().qtyBase)

        vm.updateDelayedEntry(true, target, ShiftSlot.MORNING)
        advanceUntilIdle()
        val morning = assertNotNull(vm.uiState.value.shiftVoucher.voucher)
        assertEquals(target, morning.shiftDateIso)
        assertEquals(ShiftSlot.MORNING, morning.shiftType)
        assertTrue(assertNotNull(vm.uiState.value.supervisorDraft.context).isDelayed)
        assertTrue(morning.items.isEmpty())
        vm.addCustomQuantityToVoucher(item, "۷")
        advanceUntilIdle()
        vm.updateDelayedEntry(false, target, ShiftSlot.NIGHT)
        advanceUntilIdle()
        assertEquals(5.0, vm.uiState.value.shiftVoucher.items.single().qtyBase)
        vm.updateDelayedEntry(true, target, ShiftSlot.MORNING)
        advanceUntilIdle()
        assertEquals(7.0, vm.uiState.value.shiftVoucher.items.single().qtyBase)
        vm.finalizeActiveShiftVoucher()
        advanceUntilIdle()
        val finalized = assertNotNull(vm.uiState.value.shiftVoucher.voucher)
        assertEquals(morning.id, finalized.id)
        assertEquals(ShiftVoucherStatus.FINALIZED, finalized.status)
        assertEquals(-7.0, repo.getMovementHistory().getOrThrow().single { it.batchId == morning.id }.deltaBase)
    }

    @Test
    fun delayedFinalizedVoucherAppearsOnceAboveStandaloneAuditRows() = runTest {
        val branch = FakeInventoryRepository.DEFAULT_BRANCH_ID
        val catalog = (1..41).map { CatalogItem("i$it", "کالا $it", "گروه", "عدد") }
        val repo = FakeInventoryRepository(
            seedItems = catalog,
            initialUser = FakeInventoryRepository.DEFAULT_STAFF.copy(fullName = "شایان جهانمنش"),
            nowIso = { "2026-12-27T21:00:00Z" }, // Already 7 Dey in Tehran.
        )
        val voucher = repo.getOrCreateOpenShiftVoucher(branch, "2026-12-27", ShiftSlot.NIGHT).getOrThrow()
        catalog.forEach { repo.upsertVoucherItem(voucher.id, it.id, 2.0).getOrThrow() }
        assertTrue(repo.shiftLists(branch).getOrThrow().isEmpty())
        repo.finalizeShiftVoucher(voucher.id).getOrThrow()
        val lists = repo.shiftLists(branch).getOrThrow()
        val card = assertIs<ShiftFeedEntry.Shift>(buildShiftFeedTimeline(lists).single()).list
        assertEquals(ShiftSlot.NIGHT, card.slot)
        assertEquals("2026-12-27", card.date)
        assertTrue(card.hasDelayedEntry)
        assertEquals("شایان جهانمنش", card.supervisorName)
        assertEquals(41, card.itemCount)
        val items = repo.shiftItems(card).getOrThrow()
        assertEquals(41, items.size)
        assertEquals(82.0, items.sumOf { it.quantity })
        assertEquals(41, buildShiftCsv(card, items).lines().count { it.contains("۱۴۰۵/۱۰/۰۶") })
        val movements = repo.getMovementHistory().getOrThrow()
        val audit = StockMovementRecord("audit", "i1", deltaBase = 1.0, movementType = MovementType.AUDIT, reportedBy = "mgr")
        assertEquals(listOf(HistoryFeedEntry.SingleMovement(audit)), groupMovementsForHistory(movements + audit, lists))
    }

    @Test
    fun voucherMergesWithSameShiftDispatchWithoutChangingPreviousDelayedCard() = runTest {
        val branch = FakeInventoryRepository.DEFAULT_BRANCH_ID
        val item = FakeInventoryRepository.defaultCatalog().first()
        val repo = FakeInventoryRepository(nowIso = { "2026-12-27T16:00:00Z" })
        val date = "2026-12-27"
        val slot = ShiftSlot.NIGHT
        for (day in listOf("2026-12-26", date)) {
            repo.submitShiftDispatch(
                slot.label, null, listOf(DispatchDraftLine(item.id, item.name, item.baseUnit, 3.0, "۳")),
                ActiveShiftContext(branch, day, slot, null, "سرشیفت", isDelayed = day != date),
            ).getOrThrow()
        }
        val voucher = repo.getOrCreateOpenShiftVoucher(branch, date, slot).getOrThrow()
        repo.upsertVoucherItem(voucher.id, item.id, 2.0).getOrThrow()
        repo.finalizeShiftVoucher(voucher.id).getOrThrow()

        val cards = buildShiftFeedTimeline(repo.shiftLists(branch).getOrThrow())
            .filterIsInstance<ShiftFeedEntry.Shift>().map { it.list }
        assertEquals(listOf(date, "2026-12-26"), cards.map { it.date })
        assertTrue(cards.last().hasDelayedEntry)
        assertFalse(cards.first().hasDelayedEntry)
        assertEquals(2, cards.first().submissions)
        assertEquals(1, cards.first().itemCount)
        assertEquals(5.0, repo.shiftItems(cards.first()).getOrThrow().single().quantity)
        assertEquals(5.0, repo.shiftItemsInRange(branch, date, date).getOrThrow().single().quantity)
    }

    @Test
    fun finalizedVoucherHistoryShowsMorningOfSixDeyForOneOrMoreLines() = runTest {
        val repo = ControlledVouchers()
        val vm = PilotViewModel(repo, this)
        advanceUntilIdle()
        val initial = assertNotNull(vm.uiState.value.shiftVoucher.voucher)
        vm.confirmShift(ActiveShiftContext(initial.branchId, initial.shiftDateIso, ShiftSlot.NIGHT, null, "سرشیفت"))
        vm.updateDelayedEntry(true, "2023-12-27", ShiftSlot.MORNING)
        advanceUntilIdle()
        val syrup = vm.syrup()
        vm.addCustomQuantityToVoucher(syrup, "۲")
        vm.addCustomQuantityToVoucher(vm.uiState.value.catalog.first { it.id != syrup.id }, "۳")
        advanceUntilIdle()
        vm.finalizeActiveShiftVoucher()
        advanceUntilIdle()
        val finalized = assertNotNull(vm.uiState.value.shiftVoucher.voucher)
        assertEquals(ShiftVoucherStatus.FINALIZED, finalized.status)
        val lines = repo.getMovementHistory().getOrThrow().filter { it.batchId == finalized.id }
        assertEquals(2, lines.size)
        for (size in 1..2) {
            val entry = assertIs<HistoryFeedEntry.ConsolidatedVoucher>(
                groupMovementsForHistory(lines.take(size)).single()
            )
            assertEquals(size, entry.totalLines)
            assertEquals("حواله خروج • شیفت صبح", entry.title)
            assertEquals("انباردار شیفت", entry.reporterName)
            assertEquals("۱۴۰۲/۱۰/۰۶", entry.shiftDate)
            assertEquals(finalized.finalizedAtIso, entry.sortTimestampIso)
        }
    }

    @Test
    fun historyDecodesEmbeddedNightShiftWithoutUsingPostingDateAsShiftDate() {
        val row = Json.decodeFromString<StockMovementRecord>(
            """{
                "id":"m1","item_id":"i1","batch_id":"v1","dispatch_id":null,
                "movement_type":"DISPATCH","delta_base":-2,"reported_by":"u1",
                "created_at":"2023-12-29T20:00:00Z",
                "shift_vouchers":{"shift_date":"2023-12-27","shift_type":"NIGHT"}
            }"""
        )
        val entry = assertIs<HistoryFeedEntry.ConsolidatedVoucher>(groupMovementsForHistory(listOf(row)).single())
        assertEquals("حواله خروج • شیفت شب", entry.title)
        assertEquals("نامشخص", entry.reporterName)
        val named = entry.copy(lines = listOf(row.copy(reportedByName = "شایان جهانمنش")))
        assertEquals("شایان جهانمنش", named.reporterName)
        assertEquals("۱۴۰۲/۱۰/۰۶", entry.shiftDate)
        val missing = entry.copy(lines = listOf(row.copy(voucherShift = null)))
        assertEquals("حواله تجمیعی", missing.title)
        assertNull(missing.shiftDate)
    }

    @Test
    fun invalidOrFutureDelayedDateLeavesActiveVoucherAndContextIntact() = runTest {
        val vm = PilotViewModel(ControlledVouchers(), this)
        advanceUntilIdle()
        val initial = assertNotNull(vm.uiState.value.shiftVoucher.voucher)
        val context = ActiveShiftContext(initial.branchId, initial.shiftDateIso, initial.shiftType, null, "سرشیفت")
        vm.confirmShift(context)
        advanceUntilIdle()
        vm.addCustomQuantityToVoucher(vm.syrup(), "۴")
        advanceUntilIdle()
        val before = vm.uiState.value.shiftVoucher
        for (date in listOf("2025-02-29", localShiftTime().date.plus(1, DateTimeUnit.DAY).toString())) {
            vm.updateDelayedEntry(true, date, ShiftSlot.MORNING)
            advanceUntilIdle()
            assertEquals(context, vm.uiState.value.supervisorDraft.context)
            assertEquals(before, vm.uiState.value.shiftVoucher)
            assertNotNull(vm.uiState.value.errorMessage)
        }
    }

    @Test
    fun delayedShiftInvalidatesPreviousVoucherEvenIfNewLoadFails() = runTest {
        val repo = ControlledVouchers()
        val vm = PilotViewModel(repo, this)
        advanceUntilIdle()
        val old = assertNotNull(vm.uiState.value.shiftVoucher.voucher)
        vm.confirmShift(ActiveShiftContext(old.branchId, old.shiftDateIso, old.shiftType, null, "سرشیفت"))
        advanceUntilIdle()
        val item = vm.syrup()
        vm.addPresetToVoucher(item, item.presets.first())
        advanceUntilIdle()
        repo.failLoad = true
        vm.updateDelayedEntry(true, "2024-01-03", ShiftSlot.NIGHT)
        assertNull(vm.uiState.value.shiftVoucher.voucher)
        assertTrue(vm.uiState.value.shiftVoucher.items.isEmpty())
        vm.addCustomQuantityToVoucher(item, "۳")
        advanceUntilIdle()
        assertNotNull(vm.uiState.value.shiftVoucher.error)
        vm.removeVoucherItem(item.id)
        vm.decreaseVoucherQuantity(item.id, 750.0)
        vm.finalizeActiveShiftVoucher()
        advanceUntilIdle()
        assertEquals(listOf(old.id to 750.0), repo.writes)
        assertEquals(0, repo.finalizations)
        assertEquals(750.0, repo.backing.getOrCreateOpenShiftVoucher(old.branchId, old.shiftDateIso, old.shiftType)
            .getOrThrow().items.single().qtyBase)
        repo.failLoad = false
        vm.loadActiveShiftVoucher()
        advanceUntilIdle()
        assertEquals("2024-01-03", vm.uiState.value.shiftVoucher.voucher?.shiftDateIso)
        assertTrue(vm.uiState.value.shiftVoucher.items.isEmpty())
    }

    @Test
    fun outOfOrderLoadsAndForeignWriteResponsesAreIgnored() = runTest {
        val repo = ControlledVouchers()
        val vm = PilotViewModel(repo, this)
        advanceUntilIdle()
        val gate = CompletableDeferred<Unit>()
        repo.loadGate = gate
        vm.loadActiveShiftVoucher(shiftDateIso = "2024-01-01")
        advanceUntilIdle()
        val first = assertNotNull(vm.uiState.value.shiftVoucher.request)
        repo.loadGate = null
        vm.loadActiveShiftVoucher(shiftDateIso = "2024-01-02")
        advanceUntilIdle()
        val active = vm.uiState.value.shiftVoucher
        assertTrue(assertNotNull(active.request).generation > first.generation)
        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals("2024-01-02", active.voucher?.shiftDateIso)
        assertEquals(active, vm.uiState.value.shiftVoucher)
        repo.wrongItemOwner = true
        vm.addCustomQuantityToVoucher(vm.syrup(), "۳")
        advanceUntilIdle()
        assertEquals(active, vm.uiState.value.shiftVoucher)
    }

    @Test
    fun oldWriteAndRemoveCannotChangeNewVoucherOrItsPendingCount() = runTest {
        val repo = ControlledVouchers()
        val vm = PilotViewModel(repo, this)
        advanceUntilIdle()
        val item = vm.syrup()
        val gate = CompletableDeferred<Unit>()
        repo.writeGate = gate
        vm.addCustomQuantityToVoucher(item, "۳")
        vm.addCustomQuantityToVoucher(item, "۵")
        advanceUntilIdle()
        vm.loadActiveShiftVoucher(shiftDateIso = "2024-01-01")
        advanceUntilIdle()
        val newState = vm.uiState.value.shiftVoucher
        assertEquals(0, newState.pendingVoucherWrites)
        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(newState, vm.uiState.value.shiftVoucher)
        assertEquals(listOf(3.0), repo.writes.map { it.second })
        vm.addCustomQuantityToVoucher(item, "۲")
        advanceUntilIdle()
        vm.loadActiveShiftVoucher(shiftDateIso = "2024-01-02")
        advanceUntilIdle()
        vm.addCustomQuantityToVoucher(item, "۹")
        advanceUntilIdle()
        val removeGate = CompletableDeferred<Unit>()
        repo.writeGate = removeGate
        vm.removeVoucherItem(item.id)
        advanceUntilIdle()
        vm.loadActiveShiftVoucher(shiftDateIso = "2024-01-01")
        advanceUntilIdle()
        removeGate.complete(Unit)
        advanceUntilIdle()
        assertEquals(2.0, vm.uiState.value.shiftVoucher.items.single().qtyBase)
        assertEquals(0, vm.uiState.value.shiftVoucher.pendingVoucherWrites)
    }

    @Test
    fun committedFinalizeWithLostReadLocksUntilReconciledById() = runTest {
        val backing = FakeInventoryRepository.createDemo(UserRole.STAFF)
        val reads = mutableListOf<String>()
        var finalizations = 0
        val repo = object : InventoryRepository by backing {
            override suspend fun finalizeShiftVoucher(voucherId: String): Result<ShiftVoucher> {
                finalizations++
                backing.finalizeShiftVoucher(voucherId).getOrThrow()
                return Result.failure(UncertainFinalization(Exception("item read timeout")))
            }

            override suspend fun getShiftVoucherById(voucherId: String): Result<ShiftVoucher> {
                reads += voucherId
                return if (reads.size == 1) Result.failure(Exception("offline"))
                else backing.getShiftVoucherById(voucherId)
            }
        }
        val vm = PilotViewModel(repo, this)
        advanceUntilIdle()
        val item = vm.syrup()
        vm.addPresetToVoucher(item, item.presets.first())
        advanceUntilIdle()
        val original = assertNotNull(vm.uiState.value.shiftVoucher.voucher)
        vm.finalizeActiveShiftVoucher()
        advanceUntilIdle()
        repeat(2) {
            val locked = vm.uiState.value.shiftVoucher
            assertTrue(locked.needsReload)
            assertFalse(locked.canEditQuantities(null))
            assertEquals(original.items, locked.items)
            assertTrue(locked.error.orEmpty().contains("بررسی"))
            vm.removeVoucherItem(item.id)
            vm.finalizeActiveShiftVoucher()
            vm.loadActiveShiftVoucher()
            advanceUntilIdle()
        }
        assertEquals(listOf(original.id, original.id), reads)
        assertEquals(1, finalizations)
        val resolved = vm.uiState.value.shiftVoucher
        assertEquals(ShiftVoucherStatus.FINALIZED, resolved.voucher?.status)
        assertFalse(resolved.needsReload)
        assertNull(resolved.error)
        assertFalse(resolved.canEditQuantities(null))
        assertEquals(1, backing.getMovementHistory().getOrThrow().count { it.batchId == original.id })
    }

    @Test
    fun uncertainFinalizeRequiresOpenReadButCleanRejectionDoesNot() = runTest {
        val backing = FakeInventoryRepository.createDemo(UserRole.STAFF)
        var calls = 0
        val repo = object : InventoryRepository by backing {
            override suspend fun finalizeShiftVoucher(voucherId: String): Result<ShiftVoucher> {
                calls++
                return if (calls == 1) Result.failure(UncertainFinalization(Exception("timeout")))
                else Result.failure(IllegalStateException("ثبت حواله رد شد."))
            }
        }
        val vm = PilotViewModel(repo, this)
        advanceUntilIdle()
        val item = vm.syrup()
        vm.addPresetToVoucher(item, item.presets.first())
        advanceUntilIdle()
        vm.finalizeActiveShiftVoucher()
        advanceUntilIdle()
        assertFalse(vm.uiState.value.shiftVoucher.canEditQuantities(null))
        vm.loadActiveShiftVoucher()
        advanceUntilIdle()
        assertTrue(vm.uiState.value.shiftVoucher.canEditQuantities(null))
        assertEquals(1, calls)
        vm.finalizeActiveShiftVoucher()
        advanceUntilIdle()
        assertEquals(2, calls)
        assertTrue(vm.uiState.value.shiftVoucher.canEditQuantities(null))
        assertEquals("ثبت حواله رد شد.", vm.uiState.value.shiftVoucher.error)
    }

    @Test
    fun pendingSaveBlocksFinalizeAndRefreshCannotUnlockFinalization() = runTest {
        val repo = ControlledVouchers()
        val vm = PilotViewModel(repo, this)
        advanceUntilIdle()
        val item = vm.syrup()
        vm.addPresetToVoucher(item, item.presets.first())
        advanceUntilIdle()
        val gate = CompletableDeferred<Unit>()
        repo.writeGate = gate
        vm.addPresetToVoucher(item, item.presets.first())
        vm.finalizeActiveShiftVoucher()
        vm.refreshAll()
        advanceUntilIdle()
        assertEquals(0, repo.finalizations)
        assertEquals(1, vm.uiState.value.shiftVoucher.pendingVoucherWrites)
        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(1500.0, vm.uiState.value.shiftVoucher.items.single().qtyBase)
        val finishing = CompletableDeferred<Unit>()
        repo.finalizeGate = finishing
        vm.finalizeActiveShiftVoucher()
        vm.refreshAll()
        vm.finalizeActiveShiftVoucher()
        vm.removeVoucherItem(item.id)
        advanceUntilIdle()
        assertTrue(vm.uiState.value.shiftVoucher.isFinalizing)
        assertEquals(1, repo.finalizations)
        finishing.complete(Unit)
        advanceUntilIdle()
        val locked = assertNotNull(vm.uiState.value.shiftVoucher.voucher)
        assertEquals(ShiftVoucherStatus.FINALIZED, locked.status)
        assertEquals(1500.0, locked.items.single().qtyBase)
        assertEquals(-1500.0, repo.backing.getMovementHistory().getOrThrow().single { it.batchId == locked.id }.deltaBase)
    }

    @Test
    fun failedSaveReleasesPendingCountAndAllowsRetry() = runTest {
        val repo = ControlledVouchers()
        val vm = PilotViewModel(repo, this)
        advanceUntilIdle()
        repo.failWrite = true
        vm.addCustomQuantityToVoucher(vm.syrup(), "۲")
        advanceUntilIdle()
        assertEquals(0, vm.uiState.value.shiftVoucher.pendingVoucherWrites)
        assertNotNull(vm.uiState.value.shiftVoucher.error)
        assertTrue(vm.uiState.value.shiftVoucher.items.isEmpty())
        repo.failWrite = false
        vm.addCustomQuantityToVoucher(vm.syrup(), "۲")
        advanceUntilIdle()
        assertEquals(2.0, vm.uiState.value.shiftVoucher.items.single().qtyBase)
        assertNull(vm.uiState.value.shiftVoucher.error)
    }
}
