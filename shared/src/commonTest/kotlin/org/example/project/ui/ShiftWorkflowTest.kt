@file:OptIn(kotlin.time.ExperimentalTime::class)

package org.example.project.ui

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.*
import kotlin.time.Instant
import org.example.project.data.*
import org.example.project.domain.model.*
import org.example.project.domain.util.*
import org.example.project.platform.*
import org.example.project.ui.screen.resolveAuthenticatedSupervisor
import org.example.project.ui.screen.resolveEffectiveSupervisor
import org.example.project.ui.state.AuthState
import org.example.project.ui.state.PilotViewModel

@OptIn(ExperimentalCoroutinesApi::class)
class ShiftWorkflowTest {
    private val branch = FakeInventoryRepository.DEFAULT_BRANCH_ID
    private val date = "2024-03-20"
    private val context = ActiveShiftContext(branch, date, ShiftSlot.NIGHT, "person", "سرشیفت دو", ShiftSlot.MORNING)
    private val beans = DispatchDraftLine("item-beans", "قهوه", "گرم", 2.0, "۲ گرم")

    @Test
    fun localClockUsesDeviceZoneAndFourPmBoundary() {
        val utc = Instant.parse("2024-03-19T21:15:00Z")
        val local = localShiftTime(utc, "Asia/Tehran")
        assertEquals("۱۴۰۳/۰۱/۰۱", formatShiftDate(local.date.toString()))
        assertEquals("۰۰:۴۵", formatShiftTime(local))
        assertEquals("۱۴۰۲/۱۲/۲۹", formatShiftDate(localShiftTime(utc, "UTC").date.toString()))
        assertEquals(ShiftSlot.MORNING, ShiftSlot.atHour(15))
        assertEquals(ShiftSlot.NIGHT, ShiftSlot.atHour(16))
    }

    private class MemoryStorage : DraftStorage {
        val data = mutableMapOf<String, String>()
        override fun read(key: String) = data[key]
        override fun write(key: String, value: String?) {
            if (value == null) data.remove(key) else data[key] = value
        }
    }

    @Test
    fun draftSurvivesReopeningAndFailedSubmission() = runTest {
        val now = localShiftTime()
        val date = now.date.toString()
        val period = ShiftSlot.atHour(now.hour)
        val context = this@ShiftWorkflowTest.context.copy(shiftDateIso = date, confirmedDuring = period)
        val storage = MemoryStorage()
        val repo = FakeInventoryRepository()
        val user = FakeInventoryRepository.DEFAULT_STAFF.id
        val first = PilotViewModel(repo, this, storage)
        advanceUntilIdle()
        first.restoreShift(user, branch, date, ShiftSlot.MORNING)
        first.confirmShift(context)
        val item = first.uiState.value.catalog.first()
        first.addCustomQuantityToDraft(item, "۳")
        first.setDraftNote("دوم")
        val records = ShiftRecords(storage, user, branch)
        val saved = assertNotNull(records.draft())
        assertEquals(3.0, saved.items.getValue(item.id).quantityBase)
        assertEquals("دوم", saved.note)
        assertNull(ShiftRecords(storage, user, "other").draft())
        assertNull(ShiftRecords(storage, "other", branch).context())

        var offline = true
        val connection = object : InventoryRepository by repo {
            override suspend fun currentSession(): Result<UserSession?> =
                if (offline) Result.failure(Exception("offline")) else repo.currentSession()

            override suspend fun submitShiftDispatch(shiftLabel: String, note: String?, lines: List<DispatchDraftLine>,
                context: ActiveShiftContext?, requestId: String?): Result<String> =
                if (offline) Result.failure(Exception("offline"))
                else repo.submitShiftDispatch(shiftLabel, note, lines, context, requestId)
        }
        val reopened = PilotViewModel(connection, this, storage)
        advanceUntilIdle()
        assertEquals(listOf(item.id), reopened.uiState.value.catalog.map { it.id })
        assertIs<AuthState.Authenticated>(reopened.uiState.value.auth)
        reopened.restoreShift(user, branch, date, ShiftSlot.MORNING)
        assertTrue(reopened.uiState.value.supervisorDraft.restored)
        assertEquals(context, reopened.uiState.value.supervisorDraft.context)
        assertEquals(saved.items.values.toList(), reopened.uiState.value.supervisorDraft.draftLines)
        reopened.resumeDraft()
        reopened.submitDispatch()
        advanceUntilIdle()
        assertEquals(saved, records.draft())
        offline = false
        reopened.submitDispatch()
        advanceUntilIdle()
        assertNull(records.draft())
        assertEquals(context, records.context())
        assertEquals(context, reopened.uiState.value.supervisorDraft.context)
        reopened.restoreShift(user, branch, date, period)
        assertEquals(context, reopened.uiState.value.supervisorDraft.context)

        val fresh = PilotViewModel(connection, this, storage)
        advanceUntilIdle()
        fresh.restoreShift(user, branch, date, period)
        assertNull(fresh.uiState.value.supervisorDraft.context)
        assertFalse(fresh.uiState.value.supervisorDraft.restored)
    }

    @Test
    fun editingDraftAfterFailedSubmitKeepsSameRequestId() = runTest {
        val now = localShiftTime()
        val period = ShiftSlot.atHour(now.hour)
        val ctx = context.copy(shiftDateIso = now.date.toString(), shiftSlot = period, confirmedDuring = period)
        val storage = MemoryStorage()
        val repo = FakeInventoryRepository()
        val user = FakeInventoryRepository.DEFAULT_STAFF.id
        val seen = mutableListOf<String?>()
        var fail = true
        val connection = object : InventoryRepository by repo {
            override suspend fun submitShiftDispatch(shiftLabel: String, note: String?, lines: List<DispatchDraftLine>,
                context: ActiveShiftContext?, requestId: String?): Result<String> {
                seen += requestId
                return if (fail) Result.failure(Exception("offline"))
                else repo.submitShiftDispatch(shiftLabel, note, lines, context, requestId)
            }
        }
        val vm = PilotViewModel(connection, this, storage)
        advanceUntilIdle()
        vm.restoreShift(user, ctx.branchId, ctx.shiftDateIso, period)
        vm.confirmShift(ctx)
        val item = vm.uiState.value.catalog.first()
        vm.addCustomQuantityToDraft(item, "۲")
        vm.submitDispatch()
        advanceUntilIdle()

        vm.setDraftNote("ویرایش بعد از خطا")
        vm.addCustomQuantityToDraft(item, "۳")
        fail = false
        vm.submitDispatch()
        advanceUntilIdle()

        assertEquals(2, seen.size)
        assertNotNull(seen[0])
        assertEquals(seen[0], seen[1])
    }

    @Test
    fun reloginWithAnEmptyDraftRequiresQuickEntry() = runTest {
        val storage = MemoryStorage()
        val repo = FakeInventoryRepository(initialUser = null)
        val vm = PilotViewModel(repo, this, storage)
        assertEquals(AuthState.Loading, vm.uiState.value.auth)
        advanceUntilIdle()
        assertEquals(AuthState.LoggedOut, vm.uiState.value.auth)

        vm.signIn("staff@demo.local", "pass")
        assertEquals(AuthState.SigningIn, vm.uiState.value.auth)
        advanceUntilIdle()
        val user = assertIs<AuthState.Authenticated>(vm.uiState.value.auth).profile.id
        vm.restoreShift(user, branch, date, ShiftSlot.MORNING)
        vm.confirmShift(context.copy(shiftSlot = ShiftSlot.MORNING))
        vm.restoreShift(user, branch, date, ShiftSlot.NIGHT)
        assertNull(vm.uiState.value.supervisorDraft.context)

        vm.confirmShift(context)
        vm.setDraftNote("یادداشت")
        assertTrue(assertNotNull(ShiftRecords(storage, user, branch).draft()).items.isEmpty())
        vm.signOut()
        advanceUntilIdle()
        assertNull(vm.uiState.value.supervisorDraft.context)
        vm.signIn("staff@demo.local", "pass")
        advanceUntilIdle()
        vm.restoreShift(user, branch, date, ShiftSlot.MORNING)
        assertNull(vm.uiState.value.supervisorDraft.context)
        assertFalse(vm.uiState.value.supervisorDraft.restored)
    }

    @Test
    fun substituteDraftSurvivesReopeningAndAppearsInAdminShiftList() = runTest {
        val storage = MemoryStorage()
        val repo = FakeInventoryRepository()
        val user = FakeInventoryRepository.DEFAULT_STAFF.id
        val substitute = context.copy(supervisorId = null, supervisorName = "مریم احمدی")
        val first = PilotViewModel(repo, this, storage)
        advanceUntilIdle()
        first.restoreShift(user, branch, date, ShiftSlot.MORNING)
        first.confirmShift(substitute)
        val item = first.uiState.value.catalog.first()
        first.addCustomQuantityToDraft(item, "۳")

        val records = ShiftRecords(storage, user, branch)
        val saved = assertNotNull(records.draft())
        assertNull(saved.context.supervisorId)
        assertEquals(substitute.supervisorName, saved.context.supervisorName)
        assertEquals(3.0, saved.items.getValue(item.id).quantityBase)

        val reopened = PilotViewModel(repo, this, storage)
        advanceUntilIdle()
        reopened.restoreShift(user, branch, date, ShiftSlot.MORNING)
        assertTrue(reopened.uiState.value.supervisorDraft.restored)
        assertEquals(substitute, reopened.uiState.value.supervisorDraft.context)
        reopened.resumeDraft()
        reopened.submitDispatch()
        advanceUntilIdle()

        assertNull(records.draft())
        assertEquals(substitute, records.context())
        repo.signIn("manager@demo.local", "pass").getOrThrow()
        val list = repo.shiftLists(branch).getOrThrow().single()
        assertEquals(substitute.supervisorName, list.supervisorName)
        assertEquals(1, list.submissions)
        assertEquals(3.0, repo.shiftItems(list).getOrThrow().single().quantity)
    }

    @Test
    fun delayedEntryTogglesUpdatesSavedDraftSubmitsAndResetsToToday() = runTest {
        val storage = MemoryStorage()
        val repo = FakeInventoryRepository()
        val user = FakeInventoryRepository.DEFAULT_STAFF.id
        val now = localShiftTime()
        val today = now.date.toString()
        val period = ShiftSlot.atHour(now.hour)
        val pastDate = "2024-03-19"
        val initialContext = context.copy(shiftDateIso = today, shiftSlot = period, confirmedDuring = period)
        val vm = PilotViewModel(repo, this, storage)
        advanceUntilIdle()
        vm.restoreShift(user, branch, today, period)
        vm.confirmShift(initialContext)
        vm.addCustomQuantityToDraft(vm.uiState.value.catalog.first(), "۳")

        vm.updateDelayedEntry(isDelayed = true, shiftDateIso = pastDate, shiftSlot = ShiftSlot.NIGHT)
        val expectedDelayed = initialContext.copy(
            isDelayed = true,
            shiftDateIso = pastDate,
            shiftSlot = ShiftSlot.NIGHT,
        )
        assertEquals(expectedDelayed, vm.uiState.value.supervisorDraft.context)
        assertEquals(ShiftSlot.NIGHT.label, vm.uiState.value.supervisorDraft.shiftLabel)
        assertEquals(expectedDelayed, assertNotNull(ShiftRecords(storage, user, branch).draft()).context)

        // Toggling delayed entry back OFF resets isDelayed and shiftDateIso to today
        vm.updateDelayedEntry(isDelayed = false, shiftDateIso = pastDate, shiftSlot = period)
        val resetContext = initialContext.copy(isDelayed = false, shiftDateIso = today, shiftSlot = period)
        assertEquals(resetContext, vm.uiState.value.supervisorDraft.context)
        assertEquals(period.label, vm.uiState.value.supervisorDraft.shiftLabel)
        assertEquals(resetContext, assertNotNull(ShiftRecords(storage, user, branch).draft()).context)

        // Toggle delayed entry ON again and verify persistence across reopen before submission
        vm.updateDelayedEntry(isDelayed = true, shiftDateIso = pastDate, shiftSlot = ShiftSlot.NIGHT)
        val reopenedBeforeSubmit = PilotViewModel(repo, this, storage)
        advanceUntilIdle()
        reopenedBeforeSubmit.restoreShift(user, branch, today, period)
        assertTrue(reopenedBeforeSubmit.uiState.value.supervisorDraft.restored)
        assertEquals(expectedDelayed, reopenedBeforeSubmit.uiState.value.supervisorDraft.context)
        assertEquals(ShiftSlot.NIGHT.label, reopenedBeforeSubmit.uiState.value.supervisorDraft.shiftLabel)

        reopenedBeforeSubmit.resumeDraft()
        reopenedBeforeSubmit.submitDispatch()
        advanceUntilIdle()

        assertContains(assertNotNull(reopenedBeforeSubmit.uiState.value.successMessage), "ثبت با تأخیر")
        val afterSubmitContext = assertNotNull(reopenedBeforeSubmit.uiState.value.supervisorDraft.context)
        assertFalse(afterSubmitContext.isDelayed)
        assertEquals(today, afterSubmitContext.shiftDateIso)
        assertEquals(period, afterSubmitContext.shiftSlot)
        assertEquals(period.label, reopenedBeforeSubmit.uiState.value.supervisorDraft.shiftLabel)
        assertTrue(reopenedBeforeSubmit.uiState.value.supervisorDraft.draftLines.isEmpty())
        assertNull(ShiftRecords(storage, user, branch).draft())

        val list = repo.shiftLists(branch).getOrThrow().single()
        assertEquals(pastDate, list.date)
        assertEquals(ShiftSlot.NIGHT, list.slot)
        assertTrue(list.hasDelayedEntry)
        assertTrue(repo.getRecentDispatches().getOrThrow().single().isDelayed)

        val reopenedAfterSubmit = PilotViewModel(repo, this, storage)
        advanceUntilIdle()
        reopenedAfterSubmit.restoreShift(user, branch, today, period)
        assertNull(reopenedAfterSubmit.uiState.value.supervisorDraft.context)
    }

    @Test
    fun onTimeSubmissionUsesStandardConfirmationAndHasNoDelayedFlag() = runTest {
        val repo = FakeInventoryRepository()
        val now = localShiftTime()
        val period = ShiftSlot.atHour(now.hour)
        val onTime = context.copy(shiftDateIso = now.date.toString(), shiftSlot = period, confirmedDuring = period)
        val vm = PilotViewModel(repo, this, MemoryStorage())
        advanceUntilIdle()
        vm.restoreShift(FakeInventoryRepository.DEFAULT_STAFF.id, branch, onTime.shiftDateIso, period)
        vm.confirmShift(onTime)
        vm.addCustomQuantityToDraft(vm.uiState.value.catalog.first(), "۲")
        vm.submitDispatch()
        advanceUntilIdle()

        assertEquals("حواله شیفت با موفقیت ثبت شد.", vm.uiState.value.successMessage)
        assertFalse(repo.shiftLists(branch).getOrThrow().single().hasDelayedEntry)
        assertFalse(repo.getRecentDispatches().getOrThrow().single().isDelayed)
    }

    @Test
    fun blankSubstituteNamesAreRejected() = runTest {
        val repo = FakeInventoryRepository()
        for (name in listOf("", " \t ")) {
            val substitute = context.copy(supervisorId = null, supervisorName = name)
            val result = repo.submitShiftDispatch(substitute.shiftSlot.label, null, listOf(beans), substitute)
            assertIs<IllegalArgumentException>(result.exceptionOrNull())
        }
        assertTrue(repo.shiftLists(branch).getOrThrow().isEmpty())
    }

    @Test
    fun defaultBranchHasFourNamedShiftLeads() = runTest {
        val repo = FakeInventoryRepository()
        assertEquals(
            setOf("نسرین یزدان پرست", "صدرا طریقی", "علیرضا میرجمالی", "شایان جهانمنش"),
            repo.supervisors(branch).getOrThrow().map { it.fullName }.toSet(),
        )
    }

    @Test
    fun batchesGroupByBranchDateAndSlotAndRetryCountsOnce() = runTest {
        val repo = FakeInventoryRepository(initialUser = FakeInventoryRepository.DEFAULT_MANAGER)
        suspend fun submit(id: String, ctx: ActiveShiftContext, qty: Double) {
            repo.submitShiftDispatch(ctx.shiftSlot.label, null, listOf(beans.copy(quantityBase = qty)), ctx, id).getOrThrow()
        }
        submit("one", context, 2.0)
        submit("one", context, 2.0)
        submit("two", context, 3.0)
        submit("morning", context.copy(shiftSlot = ShiftSlot.MORNING), 4.0)
        submit("tomorrow", context.copy(shiftDateIso = "2024-03-21"), 6.0)
        val lists = repo.shiftLists(branch).getOrThrow()
        assertEquals(3, lists.size)
        val night = lists.single { it.date == date && it.slot == ShiftSlot.NIGHT }
        assertEquals(2, night.submissions)
        assertEquals(1, night.itemCount)
        assertEquals(5.0, repo.shiftItems(night).getOrThrow().single().quantity)
        val other = repo.currentSession().getOrThrow()!!.branches.first { it.id != branch }.id
        repo.setActiveBranch(other).getOrThrow()
        assertTrue(repo.shiftLists(other).getOrThrow().isEmpty())
    }

    @Test
    fun resolveAuthenticatedSupervisorNormalizesArabicPersianAndHandlesFallback() {
        val supervisors = listOf(
            ShiftSupervisor("sup-1", branch, "صدرا طریقی"),
            ShiftSupervisor("sup-2", branch, "علیرضا میرجمالی"),
            ShiftSupervisor("sup-3", branch, "کریم کریمی"),
        )
        assertEquals("صدرا طریقی", resolveAuthenticatedSupervisor("صدرا طریقی", supervisors))
        // Arabic ي (\u064A) and ك (\u0643) normalize to Persian ی (\u06CC) and ک (\u06A9)
        assertEquals("کریم کریمی", resolveAuthenticatedSupervisor("  \u0643ر\u064Aم \u0643ر\u064Aم\u064A  ", supervisors))
        assertNull(resolveAuthenticatedSupervisor("کاربر ناشناس", supervisors))
        assertNull(resolveAuthenticatedSupervisor("   ", supervisors))
        assertEquals("کاربر آزمایشی", resolveAuthenticatedSupervisor("  کاربر آزمایشی  ", emptyList()))
    }

    @Test
    fun authenticatedSupervisorOverridesStaleLastContextName() {
        val supervisors = listOf(
            ShiftSupervisor("sup-1", branch, "نسرین یزدان پرست"),
            ShiftSupervisor("sup-2", branch, "شایان جهانمنش"),
        )
        val staleContext = ActiveShiftContext(
            branchId = branch,
            shiftDateIso = date,
            shiftSlot = ShiftSlot.MORNING,
            supervisorId = "sup-1",
            supervisorName = "نسرین یزدان پرست",
        )
        val effective = resolveEffectiveSupervisor("شایان جهانمنش", supervisors, staleContext)
        assertEquals("sup-2" to "شایان جهانمنش", effective)
    }
}
