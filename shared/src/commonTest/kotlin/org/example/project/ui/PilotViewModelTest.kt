package org.example.project.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.example.project.data.FakeInventoryRepository
import org.example.project.domain.model.MovementType
import org.example.project.domain.model.UserRole
import org.example.project.ui.state.AuthState
import org.example.project.ui.state.PilotViewModel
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
    fun managerRestockAdjustmentRefreshesSummary() = runTest {
        val repo = FakeInventoryRepository(initialUser = FakeInventoryRepository.DEFAULT_MANAGER)
        val vm = PilotViewModel(repo, this)
        advanceUntilIdle()

        val before = vm.uiState.value.manager.reorderSummary.first { it.itemId == "item-milk" }.currentStock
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
}
