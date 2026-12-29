@file:OptIn(kotlin.uuid.ExperimentalUuidApi::class, kotlin.time.ExperimentalTime::class)

package org.example.project.ui.state

import kotlin.uuid.Uuid
import kotlin.time.Clock
import org.example.project.domain.model.*
import org.example.project.platform.DraftStorage
import org.example.project.platform.ShiftRecords
import org.example.project.domain.util.localShiftTime
import org.example.project.domain.util.StockAdjustment
import org.example.project.domain.util.buildStockCountTemplate
import org.example.project.domain.util.parseBulkStock
import org.example.project.domain.util.stockAdjustmentQuantity

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.yield
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import org.example.project.config.AppBuildConfig
import org.example.project.data.FakeInventoryRepository
import org.example.project.data.InventoryRepository
import org.example.project.data.LocalSignOutFailure
import org.example.project.data.UncertainFinalization
import org.example.project.data.RemoteFailure
import org.example.project.data.remoteFailure
import org.example.project.domain.model.CatalogItem
import org.example.project.domain.model.CatalogItemDraft
import org.example.project.domain.model.DispatchDraftLine
import org.example.project.domain.model.MovementType
import org.example.project.domain.model.ReorderSummaryItem
import org.example.project.domain.model.StockStatus
import org.example.project.domain.model.UnitPreset
import org.example.project.domain.model.UserSession
import org.example.project.domain.util.UnitPresetValidationResult
import org.example.project.domain.util.adjustQuantity
import org.example.project.domain.util.convertToBaseQuantity
import org.example.project.domain.util.positiveQuantity
import org.example.project.domain.util.formatConversionQuantity
import org.example.project.domain.util.formatQuantity
import org.example.project.domain.util.normalizeSearchText
import org.example.project.domain.util.parseCatalogImport
import org.example.project.domain.util.parseNonNegativeNumber
import org.example.project.domain.util.parsePositiveNumber
import org.example.project.domain.util.sortedPresets
import org.example.project.domain.util.toPersianDigits
import org.example.project.domain.util.validateUnitPresetInput

private const val INVALID_QUANTITY = "مقدار وارد شده معتبر نیست یا خارج از محدوده است."
private const val SHIFT_PAGE_SIZE = 30
private const val CHECK_FINALIZATION = "نتیجه ثبت نهایی مشخص نیست. برای ادامه، وضعیت حواله را دوباره بررسی کنید."
private const val NETWORK_ERROR_MESSAGE = "ارتباط با سرور برقرار نشد. اتصال اینترنت را بررسی کنید و دوباره تلاش کنید."
private const val SESSION_EXPIRED_MESSAGE = "نشست کاربری شما منقضی شد. لطفاً دوباره وارد شوید."
private val NETWORK_HINTS = listOf(
    "network", "timeout", "timed out", "connect", "resolve", "offline", "unreachable", "socket", "ioexception",
)

// Persian domain messages pass through; raw English Postgrest/Ktor/network text never reaches a banner.
internal fun Throwable.userMessage(fallback: String): String {
    val raw = message?.trim().orEmpty()
    val lower = raw.lowercase()
    if ("invalid login" in lower || "invalid_credentials" in lower) return "ایمیل یا رمز عبور نادرست است."
    return when (remoteFailure()) {
        RemoteFailure.SCHEMA -> "ساختار پایگاه داده سرور به‌روز نیست. با مدیر سامانه تماس بگیرید."
        RemoteFailure.UNAUTHORIZED -> "تأیید نشست ناموفق بود. دوباره تلاش کنید و در صورت نیاز با همان حساب وارد شوید."
        RemoteFailure.PERMISSION -> "دسترسی لازم برای این عملیات را ندارید."
        RemoteFailure.TRANSPORT -> NETWORK_ERROR_MESSAGE
        RemoteFailure.RESPONSE, RemoteFailure.SERIALIZATION -> fallback
        null -> {
            if (raw.any { it in '\u0600'..'\u06FF' }) return raw
            val kind = this::class.simpleName.orEmpty().lowercase()
            if (NETWORK_HINTS.any { it in lower || it in kind }) NETWORK_ERROR_MESSAGE else fallback
        }
    }
}

class PilotViewModel(
    private val repository: InventoryRepository,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    private val storage: DraftStorage? = null,
    private val isDemoMode: Boolean = false,
    private val onEnterDemo: ((UserRole) -> Unit)? = null,
    private val onExitDemoMode: (() -> Unit)? = null,
) {
    private var records: ShiftRecords? = null
    private var requestId: String? = null
    private val voucherGeneration = MutableStateFlow(0L)
    private val voucherWrites = Mutex()
    // Keep retries private across reauthentication and branch changes within this ViewModel.
    private val pendingAdjustments = MutableStateFlow<Map<Pair<String, String>, PendingAdjustment>>(emptyMap())

    private fun UserSession.adjustmentKey() = profile.id to checkNotNull(activeBranchId)

    private fun managerState(session: UserSession) = ManagerDashboardState(
        pendingAdjustment = if (session.isAdmin && session.activeBranchId != null)
            pendingAdjustments.value[session.adjustmentKey()] else null,
    )

    // Keep an interrupted editor private while the login screen is visible.
    private data class InterruptedVoucher(
        val userId: String,
        val draft: SupervisorDraftState,
        val active: ShiftVoucherUiState,
        val draftRequestId: String?,
    )
    private var interrupted: InterruptedVoucher? = null

    fun restoreShift(user: String, branch: String, date: String, period: ShiftSlot) {
        if (_uiState.value.supervisorDraft.isSubmitting || _uiState.value.shiftVoucher.isFinalizing) return
        val local = storage?.let { ShiftRecords(it, user, branch) } ?: return
        records = local
        runCatching {
            val state = _uiState.value
            val draft = state.supervisorDraft
            val current = draft.context?.takeIf { it.branchId == branch }
            // Voucher lines live separately from legacy draftLines. Re-entering the
            // workspace after midnight must not invalidate their owner or a pending write.
            if (current != null && state.shiftVoucher.request?.matchesContext(current) == true &&
                (state.shiftVoucher.voucher?.status == ShiftVoucherStatus.OPEN ||
                    (state.shiftVoucher.voucher == null && current.shiftDateIso != date))) return
            if (current != null && (current.isDelayed || draft.draftLines.isNotEmpty() || current.appliesOn(date, period))) return
            val saved = local.draft()?.takeIf { it.items.isNotEmpty() }
            val active = saved?.context
            requestId = saved?.requestId
            _uiState.update { it.copy(supervisorDraft = SupervisorDraftState(
                context = active,
                restored = saved != null,
                shiftLabel = (active?.shiftSlot ?: period).label,
                draftLines = saved?.items?.values?.toList().orEmpty(),
                note = saved?.note.orEmpty(),
            )) }
            if (active != null && _uiState.value.shiftVoucher.usesVoucher) {
                loadActiveShiftVoucher(active.branchId, active.shiftDateIso, active.shiftSlot)
            }
        }.onFailure { storageError() }
    }

    fun confirmShift(context: ActiveShiftContext) {
        val state = _uiState.value
        if (state.supervisorDraft.isSubmitting || state.shiftVoucher.isFinalizing || state.shiftVoucher.pendingVoucherWrites > 0) return
        runCatching {
            records?.confirm(context)
            _uiState.update { it.copy(supervisorDraft = it.supervisorDraft.copy(
                context = context, shiftLabel = context.shiftSlot.label, restored = false,
            )) }
            if (_uiState.value.supervisorDraft.draftLines.isNotEmpty() || requestId != null) persistDraft()
        }.onFailure { storageError() }
        loadActiveShiftVoucher(context.branchId, context.shiftDateIso, context.shiftSlot)
    }

    fun resumeDraft() {
        _uiState.update { it.copy(supervisorDraft = it.supervisorDraft.copy(restored = false)) }
    }

    fun discardDraft() {
        if (_uiState.value.supervisorDraft.isSubmitting) return
        runCatching {
            records?.clearDraft()
            requestId = null
            val now = localShiftTime()
            val period = ShiftSlot.atHour(now.hour)
            _uiState.update { state ->
                val active = state.supervisorDraft.context?.takeIf { it.isDelayed || it.appliesOn(now.date.toString(), period) }
                state.copy(supervisorDraft = SupervisorDraftState(context = active, shiftLabel = (active?.shiftSlot ?: period).label))
            }
        }.onFailure { storageError() }
    }

    fun updateDelayedEntry(isDelayed: Boolean, shiftDateIso: String, shiftSlot: ShiftSlot) {
        val state = _uiState.value
        val draft = state.supervisorDraft
        val current = draft.context ?: return
        val active = state.shiftVoucher
        if (draft.isSubmitting || draft.restored || active.isFinalizing) return
        val today = localShiftTime().date
        val date = if (isDelayed) runCatching { LocalDate.parse(shiftDateIso) }.getOrNull() else today
        if (date == null || date > today) {
            _uiState.update { it.copy(errorMessage = "تاریخ شیفت باید معتبر و حداکثر امروز باشد.") }
            return
        }
        val updated = current.copy(
            isDelayed = isDelayed,
            shiftDateIso = date.toString(),
            shiftSlot = shiftSlot,
        )
        val sameVoucher = active.request?.matchesContext(updated) == true
        if (!sameVoucher && active.pendingVoucherWrites > 0) {
            _uiState.update { it.copy(errorMessage = "پس از ذخیره اقلام، شیفت را تغییر دهید.") }
            return
        }
        runCatching {
            records?.confirm(updated)
            _uiState.update {
                it.copy(
                    supervisorDraft = it.supervisorDraft.copy(
                        context = updated,
                        shiftLabel = shiftSlot.label,
                    ),
                )
            }
            if (_uiState.value.supervisorDraft.draftLines.isNotEmpty() || requestId != null) {
                persistDraft()
            }
        }.onFailure {
            storageError()
            return
        }
        // The delayed flag alone does not change the voucher key.
        if (sameVoucher && (active.voucher != null || active.isLoading)) return
        loadActiveShiftVoucher(updated.branchId, updated.shiftDateIso, updated.shiftSlot)
    }

    private fun persistDraft(): Boolean {
        val draft = _uiState.value.supervisorDraft
        val context = draft.context ?: return true
        val id = requestId ?: Uuid.random().toString()
        requestId = id
        return runCatching {
            records?.save(ShiftDraft(context, draft.draftLines.associateBy { it.itemId },
                Clock.System.now().toEpochMilliseconds(), id, draft.note))
        }.onFailure { storageError() }.isSuccess
    }

    private fun storageError() {
        _uiState.update { it.copy(errorMessage = "ذخیره یا بازیابی پیش‌نویس روی این دستگاه ممکن نشد.") }
    }

    private val _uiState = MutableStateFlow(PilotUiState(auth = AuthState.Loading, isDemoMode = isDemoMode))
    val uiState: StateFlow<PilotUiState> = _uiState.asStateFlow()

    init {
        scope.launch {
            repository.observeSessionExpired().collect { handleSessionExpired() }
        }
        scope.launch {
            repository.currentSession().onSuccess { session ->
                if (session != null) {
                    _uiState.update {
                        if (it.auth != AuthState.Loading) return@launch
                        it.copy(auth = AuthState.Authenticated(session))
                    }
                    refreshAllFor(session)
                }
            }.onFailure { restoreOfflineWorkspace() }
            _uiState.update { if (it.auth == AuthState.Loading) it.copy(auth = AuthState.LoggedOut) else it }
        }
    }

    private fun handleSessionExpired() {
        val state = _uiState.value
        val session = (state.auth as? AuthState.Authenticated)?.session ?: return
        val active = state.shiftVoucher
        val draft = state.supervisorDraft
        val request = active.request
        interrupted = if (request != null && request.branchId == session.activeBranchId &&
            request.matchesContext(draft.context) &&
            active.voucher?.status != ShiftVoucherStatus.FINALIZED &&
            (draft.context != null || active.items.isNotEmpty() || active.pendingVoucherWrites > 0)
        ) {
            InterruptedVoucher(
                session.profile.id, draft.copy(isSubmitting = false),
                active.copy(
                    request = request.copy(generation = voucherGeneration.updateAndGet { it + 1 }),
                    isLoading = false, isFinalizing = false, pendingVoucherWrites = 0, needsReload = true,
                    finalizationUncertain = active.isFinalizing || active.finalizationUncertain,
                ),
                requestId,
            )
        } else null
        records = null
        requestId = null
        val message = if (interrupted == null) SESSION_EXPIRED_MESSAGE else
            "نشست شما منقضی شد. برای ادامه همین حواله با همان حساب دوباره وارد شوید و مقادیر ذخیره‌شده را بررسی کنید."
        _uiState.value = PilotUiState(auth = AuthState.LoggedOut, errorMessage = message)
    }

    // Only the SDK's locally authenticated user may reopen their own saved lines.
    // Submission still resolves the live session and branch in the repository.
    private suspend fun restoreOfflineWorkspace() {
        val store = storage ?: return
        val owner = repository.cachedUserId() ?: return
        runCatching {
            val context = ShiftRecords.lastContext(store, owner) ?: return
            val draft = ShiftRecords(store, owner, context.branchId).draft()?.takeIf { it.items.isNotEmpty() } ?: return
            val profile = UserProfile(owner, draft.context.supervisorName, UserRole.STAFF, context.branchId)
            val session = UserSession(profile, emptyList(), emptyList(), context.branchId)
            val cachedItems = draft.items.values.map {
                CatalogItem(it.itemId, it.itemName, "پیش‌نویس", it.baseUnit, branchId = context.branchId)
            }
            _uiState.update {
                if (it.auth != AuthState.Loading) return
                it.copy(auth = AuthState.Authenticated(session), catalog = cachedItems,
                    errorMessage = "پیش‌نویس محلی در دسترس است. برای ارسال به اینترنت وصل شوید.")
            }
        }.onFailure { storageError() }
    }

    fun clearMessages() {
        _uiState.update {
            it.copy(
                errorMessage = null,
                successMessage = null,
                catalogError = if (it.catalog.isEmpty()) it.catalogError else null,
            )
        }
    }

    fun enterDemoSupervisor() = enterDemoSession(UserRole.STAFF)

    fun enterDemoManager() = enterDemoSession(UserRole.MANAGER)

    private fun enterDemoSession(role: UserRole) {
        interrupted = null
        onEnterDemo?.let {
            it(role)
            return
        }
        val fakeRepo = repository as? FakeInventoryRepository ?: return
        records = null
        requestId = null
        val session = fakeRepo.activateDemoSession(role)
        _uiState.update {
            it.copy(
                auth = AuthState.Authenticated(session),
                isDemoMode = true,
                historyByBranch = emptyMap(),
                errorMessage = null,
                successMessage = null,
                supervisorDraft = SupervisorDraftState(),
                shiftVoucher = ShiftVoucherUiState(),
                manager = ManagerDashboardState(),
                admin = AdminInventoryState(),
            )
        }
        refreshAllFor(session)
    }

    fun signIn(email: String, password: String, mode: LoginRoleMode = LoginRoleMode.SUPERVISOR) {
        if (_uiState.value.auth == AuthState.SigningOut) return
        if (email.isBlank() || password.isBlank()) {
            _uiState.update { it.copy(errorMessage = "ایمیل و رمز عبور را وارد کنید.") }
            return
        }
        records = null
        requestId = null
        _uiState.update {
            it.copy(
                auth = AuthState.SigningIn,
                historyByBranch = emptyMap(),
                supervisorDraft = SupervisorDraftState(),
                shiftVoucher = ShiftVoucherUiState(),
                openInDispatchMode = false,
                errorMessage = null,
                successMessage = null,
            )
        }
        scope.launch {
            val result = repository.signIn(email.trim(), password).mapCatching { session ->
                val branch = interrupted?.takeIf { it.userId == session.profile.id }?.active?.request?.branchId
                if (branch != null && branch != session.activeBranchId &&
                    session.canAccessBranch(branch) && session.branches.any { it.id == branch }
                ) repository.setActiveBranch(branch).getOrThrow() else session
            }
            result.fold(
                onSuccess = { session ->
                    if (mode == LoginRoleMode.MANAGER && !session.isAdmin) {
                        val warning = signOutWarning()
                        val denied = "این حساب دسترسی مدیریت ندارد؛ لطفاً از بخش ورود سرشیفت وارد شوید."
                        _uiState.update {
                            it.copy(
                                auth = AuthState.LoggedOut,
                                openInDispatchMode = false,
                                errorMessage = if (warning == null) denied else "$denied $warning",
                            )
                        }
                        return@fold
                    }
                    val resume = interrupted?.takeIf {
                        it.userId == session.profile.id && it.active.request?.branchId == session.activeBranchId
                    }
                    interrupted = null
                    requestId = resume?.draftRequestId
                    resume?.active?.quantityEdits?.releasePendingInputs()
                    _uiState.update {
                        it.copy(
                            auth = AuthState.Authenticated(session),
                            openInDispatchMode = mode == LoginRoleMode.SUPERVISOR && session.isAdmin,
                            errorMessage = null,
                            supervisorDraft = resume?.draft ?: SupervisorDraftState(),
                            shiftVoucher = resume?.active ?: ShiftVoucherUiState(),
                            manager = managerState(session),
                            admin = AdminInventoryState(),
                        )
                    }
                    refreshAllFor(session)
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            auth = AuthState.LoggedOut,
                            errorMessage = error.userMessage("ورود ناموفق بود."),
                        )
                    }
                },
            )
        }
    }

    fun clearPasswordUpdateError() {
        _uiState.update { it.copy(manager = it.manager.copy(passwordUpdateError = null)) }
    }

    fun updatePassword(newPassword: String, confirmPassword: String, onSuccess: () -> Unit = {}) {
        val validationError = when {
            newPassword.isBlank() -> "رمز عبور جدید را وارد کنید."
            newPassword.length < 8 -> "رمز عبور جدید باید حداقل ۸ کاراکتر باشد."
            newPassword != confirmPassword -> "رمز عبور جدید و تکرار آن یکسان نیستند."
            else -> null
        }
        if (validationError != null) {
            _uiState.update { it.copy(manager = it.manager.copy(passwordUpdateError = validationError)) }
            return
        }
        if (_uiState.value.manager.isUpdatingPassword) return
        _uiState.update {
            it.copy(
                manager = it.manager.copy(isUpdatingPassword = true, passwordUpdateError = null),
                errorMessage = null,
                successMessage = null,
            )
        }
        scope.launch {
            repository.updatePassword(newPassword).fold(
                onSuccess = {
                    _uiState.update {
                        it.copy(
                            manager = it.manager.copy(isUpdatingPassword = false, passwordUpdateError = null),
                            successMessage = "رمز عبور با موفقیت تغییر یافت.",
                        )
                    }
                    onSuccess()
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            manager = it.manager.copy(
                                isUpdatingPassword = false,
                                passwordUpdateError = error.userMessage("تغییر رمز عبور ناموفق بود."),
                            ),
                        )
                    }
                },
            )
        }
    }

    private suspend fun signOutWarning(): String? {
        val failure = runCatching { repository.signOut().getOrThrow() }.exceptionOrNull() ?: return null
        return if (failure is LocalSignOutFailure) {
            "پاک شدن اطلاعات ورود از دستگاه تأیید نشد. پیش از واگذاری دستگاه با پشتیبانی تماس بگیرید."
        } else {
            "از این دستگاه خارج شدید، اما خروج از سرور تأیید نشد."
        }
    }

    fun signOut() {
        _uiState.update {
            if (it.auth !is AuthState.Authenticated) return
            PilotUiState(auth = AuthState.SigningOut)
        }
        interrupted = null
        records = null
        requestId = null
        scope.launch {
            val warning = signOutWarning()
            _uiState.value = PilotUiState(
                auth = AuthState.LoggedOut,
                successMessage = if (warning == null) "با موفقیت خارج شدید." else null,
                errorMessage = warning,
            )
            onExitDemoMode?.invoke()
        }
    }

    fun refreshAll() {
        val session = (_uiState.value.auth as? AuthState.Authenticated)?.session ?: return
        refreshAllFor(session)
    }

    private fun refreshAllFor(session: UserSession) {
        loadCatalog()
        if (session.isAdmin) {
            loadManagerData()
            refreshLoadedHistory(session)
        }
        val activeBranch = session.activeBranchId
        if (activeBranch != null && (!session.isAdmin || _uiState.value.shiftVoucher.usesVoucher)) {
            val ctx = _uiState.value.supervisorDraft.context
            loadActiveShiftVoucher(
                branchId = activeBranch,
                shiftDateIso = ctx?.shiftDateIso,
                shiftSlot = ctx?.shiftSlot,
            )
        }
    }

    private fun refreshLoadedHistory(session: UserSession) {
        val branch = session.activeBranchId ?: return
        if (branch in _uiState.value.historyByBranch) loadHistory(branch, refresh = true)
    }

    fun loadHistory(branch: String, refresh: Boolean = false, more: Boolean = false) {
        val owner = _uiState.value.auth as? AuthState.Authenticated ?: return
        if (!owner.session.isAdmin || owner.session.activeBranchId != branch) return
        val started = _uiState.updateAndGet { state ->
            if (state.auth !== owner) return
            val old = state.historyByBranch[branch] ?: HistoryFeedState()
            if (more) {
                if (!old.hasMore || old.loadingShifts) return
            } else if (!refresh && old.generation != 0L) return
            val next = old.copy(
                generation = if (more) old.generation else old.generation + 1,
                loadingShifts = true, shiftsFailed = false,
                loadingMovements = !more || old.loadingMovements,
                movementsFailed = more && old.movementsFailed,
            )
            state.copy(historyByBranch = state.historyByBranch + (branch to next))
        }.historyByBranch.getValue(branch)

        fun publish(change: (HistoryFeedState) -> HistoryFeedState) {
            _uiState.update { state ->
                val current = state.historyByBranch[branch]
                if (state.auth !== owner || current?.generation != started.generation) state
                else state.copy(historyByBranch = state.historyByBranch + (branch to change(current)))
            }
        }

        scope.launch {
            coroutineScope {
                val shifts = async {
                    val cursor = if (more) started.lists.last().date else null
                    val result = repository.shiftLists(branch, cursor, SHIFT_PAGE_SIZE + 1)
                    publish { feed ->
                        val rows = result.getOrNull()
                            ?: return@publish feed.copy(loadingShifts = false, shiftsFailed = true)
                        // Never split the two slots of one day across a date cursor.
                        val boundary = rows.getOrNull(SHIFT_PAGE_SIZE)?.date
                        val page = rows.takeWhile { it.date != boundary }
                        feed.copy(
                            lists = if (more) feed.lists + page else page,
                            loadingShifts = false, hasMore = boundary != null,
                        )
                    }
                }
                val movements = if (more) null else async {
                    val result = repository.getMovementHistory(limit = 100)
                    publish { feed ->
                        feed.copy(
                            movements = result.getOrElse { feed.movements },
                            loadingMovements = false, movementsFailed = result.isFailure,
                        )
                    }
                }
                shifts.await()
                movements?.await()
            }
        }
    }

    fun switchBranch(branchId: String) {
        val state = _uiState.value
        val session = (state.auth as? AuthState.Authenticated)?.session ?: return
        if (session.activeBranchId == branchId || state.isBranchSwitching || state.manager.isAdjusting ||
            state.admin.bulkStock.isPreviewing || state.admin.isCommitting || state.admin.supervisors.busy) return
        if (!session.canAccessBranch(branchId)) {
            _uiState.update { it.copy(errorMessage = "دسترسی به این شعبه مجاز نیست.") }
            return
        }
        _uiState.update {
            if (it.auth !== state.auth || it.isBranchSwitching || it.admin.isCommitting || it.admin.supervisors.busy) return
            it.copy(
                isBranchSwitching = true,
                errorMessage = null,
                successMessage = null,
            )
        }
        scope.launch {
            repository.setActiveBranch(branchId).fold(
                onSuccess = { updated ->
                    _uiState.update {
                        if (it.auth !== state.auth) return@launch
                        it.copy(
                            auth = AuthState.Authenticated(updated),
                            isBranchSwitching = false,
                            catalog = emptyList(),
                            catalogError = null,
                            isCatalogLoading = false,
                            supervisorDraft = SupervisorDraftState(),
                            shiftVoucher = ShiftVoucherUiState(),
                            manager = managerState(updated),
                            admin = AdminInventoryState(),
                        )
                    }
                    refreshAllFor(updated)
                },
                onFailure = { error ->
                    _uiState.update {
                        if (it.auth !== state.auth) return@launch
                        it.copy(
                            isBranchSwitching = false,
                            errorMessage = error.userMessage("تغییر شعبه ناموفق بود."),
                        )
                    }
                },
            )
        }
    }

    // Reserve each generation in the same state update that starts loading. A new
    // login can have identical session values, so also check the auth instance.
    private fun <T> loadInventory(
        generation: (PilotUiState) -> Long,
        begin: (PilotUiState) -> PilotUiState?,
        fetch: suspend () -> Result<T>,
        finish: (PilotUiState, Result<T>) -> PilotUiState,
    ) {
        val owner = _uiState.value.auth as? AuthState.Authenticated ?: return
        val branch = owner.session.activeBranchId
        val started = _uiState.updateAndGet {
            if (it.auth !== owner || it.isBranchSwitching) return
            begin(it) ?: return
        }
        val request = generation(started)
        scope.launch {
            val result = fetch()
            _uiState.update { state ->
                val current = state.auth as? AuthState.Authenticated ?: return@update state
                if (current !== owner || current.session.activeBranchId != branch || generation(state) != request) state
                else finish(state, result)
            }
        }
    }

    fun loadAdminCatalog() {
        if ((_uiState.value.auth as? AuthState.Authenticated)?.session?.isAdmin == true) loadCatalog()
    }

    fun loadCatalog() {
        val admin = (_uiState.value.auth as? AuthState.Authenticated)?.session?.isAdmin ?: return
        loadInventory(
            generation = PilotUiState::catalogGeneration,
            begin = { state ->
                if ((state.auth as? AuthState.Authenticated)?.session?.isAdmin != admin) null
                else state.copy(
                    catalogGeneration = state.catalogGeneration + 1,
                    isCatalogLoading = true, catalogError = null,
                    admin = if (admin) state.admin.copy(isLoading = true) else state.admin,
                )
            },
            fetch = { if (admin) repository.getAdminCatalog() else repository.getCatalogWithPresets() },
        ) { state, result ->
            val error = result.exceptionOrNull()?.userMessage("بارگذاری فهرست کالا ناموفق بود.")
            val items = result.getOrNull()
            state.copy(
                catalog = items?.filter { it.isActive } ?: state.catalog,
                isCatalogLoading = false,
                catalogError = error,
                admin = if (admin) state.admin.copy(
                    items = items ?: state.admin.items, isLoading = false, loadError = error,
                ) else state.admin,
            )
        }
    }

    fun setShiftLabel(label: String) {
        if (label !in SupervisorDraftState.SHIFT_OPTIONS) return
        _uiState.update { it.copy(supervisorDraft = it.supervisorDraft.copy(shiftLabel = label)) }
    }

    fun setSearchQuery(query: String) {
        _uiState.update { it.copy(supervisorDraft = it.supervisorDraft.copy(searchQuery = query)) }
    }

    fun setCategoryFilter(category: String?) {
        _uiState.update { it.copy(supervisorDraft = it.supervisorDraft.copy(categoryFilter = category)) }
    }

    fun setDraftNote(note: String) {
        val draft = _uiState.value.supervisorDraft
        if (draft.isSubmitting || draft.restored) return
        _uiState.update { it.copy(supervisorDraft = it.supervisorDraft.copy(note = note)) }
        persistDraft()
    }

    fun addPresetToDraft(item: CatalogItem, preset: UnitPreset) {
        addOrMergeDraftLine(item, convertToBaseQuantity(1.0, preset))
    }

    fun addCustomQuantityToDraft(item: CatalogItem, rawInput: String, onResult: (Boolean) -> Unit = {}) {
        onResult(addOrMergeDraftLine(item, parsePositiveNumber(rawInput)))
    }

    private fun addOrMergeDraftLine(item: CatalogItem, quantityBase: Double?): Boolean {
        while (true) {
            val state = _uiState.value
            val draft = state.supervisorDraft
            if (draft.isSubmitting || draft.restored) return false
            val existing = draft.draftLines.find { it.itemId == item.id }
            val total = quantityBase?.let { adjustQuantity(existing?.quantityBase ?: 0.0, it) }
                ?: run {
                    _uiState.update { it.copy(errorMessage = INVALID_QUANTITY) }
                    return false
                }
            // Bound the breakdown to the prior subtotal and the current addition.
            fun label(qty: Double) = "${toPersianDigits(formatQuantity(qty))} ${item.baseUnit}"
            val line = DispatchDraftLine(
                itemId = item.id,
                itemName = item.name,
                baseUnit = item.baseUnit,
                quantityBase = total,
                displaySummary = if (existing == null) label(total)
                    else "${label(existing.quantityBase)} + ${label(quantityBase)}",
            )
            val lines = if (existing == null) draft.draftLines + line
                else draft.draftLines.map { if (it.itemId == item.id) line else it }
            val updated = draft.copy(draftLines = lines, lastSubmittedDispatchId = null)
            val next = state.copy(supervisorDraft = updated, errorMessage = null, successMessage = null)
            if (!_uiState.compareAndSet(state, next)) continue
            if (persistDraft()) return true
            // A retry after a storage failure must not add the amount twice.
            _uiState.update { if (it.supervisorDraft == updated) it.copy(supervisorDraft = draft) else it }
            return false
        }
    }

    fun decreaseDraftQuantity(itemId: String, deltaBase: Double = 1.0) {
        _uiState.update { state ->
            val draft = state.supervisorDraft
            if (draft.isSubmitting || draft.restored) return
            val line = draft.draftLines.find { it.itemId == itemId } ?: return
            val remaining = positiveQuantity(deltaBase)?.let { adjustQuantity(line.quantityBase, -it) }
                ?: return@update state.copy(errorMessage = INVALID_QUANTITY)
            val lines = draft.draftLines.mapNotNull {
                when {
                    it.itemId != itemId -> it
                    remaining == 0.0 -> null
                    else -> it.copy(
                        quantityBase = remaining,
                        displaySummary = "${toPersianDigits(formatQuantity(remaining))} ${it.baseUnit}",
                    )
                }
            }
            state.copy(supervisorDraft = draft.copy(draftLines = lines), errorMessage = null)
        }
        persistDraft()
    }

    fun removeDraftLine(itemId: String) {
        val draft = _uiState.value.supervisorDraft
        if (draft.isSubmitting || draft.restored) return
        _uiState.update { state ->
            state.copy(
                supervisorDraft = state.supervisorDraft.copy(
                    draftLines = state.supervisorDraft.draftLines.filterNot { it.itemId == itemId },
                ),
            )
        }
        persistDraft()
    }

    fun clearDraft() {
        if (_uiState.value.supervisorDraft.isSubmitting) return
        requestId = null
        _uiState.update { it.copy(supervisorDraft = SupervisorDraftState(shiftLabel = it.supervisorDraft.shiftLabel)) }
    }

    // Reserve a load, write or finalization atomically before launching any coroutine.
    private inline fun reserveVoucher(
        change: (PilotUiState) -> ShiftVoucherUiState,
    ): ShiftVoucherUiState {
        while (true) {
            val state = _uiState.value
            val next = change(state)
            if (_uiState.compareAndSet(state, state.copy(shiftVoucher = next))) return next
        }
    }

    private fun PilotUiState.matchesRequest(request: VoucherRequest): Boolean {
        val session = (auth as? AuthState.Authenticated)?.session ?: return false
        return shiftVoucher.request == request && session.activeBranchId == request.branchId &&
            request.matchesContext(supervisorDraft.context)
    }

    private fun PilotUiState.ownsVoucher(owner: ShiftVoucherUiState): Boolean =
        owner.request != null && matchesRequest(owner.request) &&
            shiftVoucher.voucher?.id == owner.voucher?.id

    fun loadActiveShiftVoucher(
        branchId: String? = null,
        shiftDateIso: String? = null,
        shiftSlot: ShiftSlot? = null,
    ) {
        val now = localShiftTime()
        val generation = voucherGeneration.updateAndGet { it + 1 }
        val loading = reserveVoucher { state ->
            val session = (state.auth as? AuthState.Authenticated)?.session ?: return
            val branch = branchId ?: session.activeBranchId ?: return
            val previous = state.shiftVoucher
            if (session.activeBranchId != branch || previous.isFinalizing ||
                (previous.request?.generation ?: 0) >= generation) return
            val ctx = state.supervisorDraft.context
            val pinned = previous.request?.takeIf {
                it.branchId == branch && previous.voucher?.status != ShiftVoucherStatus.FINALIZED
            }
            val request = VoucherRequest(
                generation, branch, shiftDateIso ?: ctx?.shiftDateIso ?: pinned?.date ?: now.date.toString(),
                shiftSlot ?: ctx?.shiftSlot ?: pinned?.slot ?: ShiftSlot.atHour(now.hour),
            )
            if (!request.matchesContext(ctx)) return
            if (previous.voucher?.let(request::matches) == true) {
                if (previous.pendingVoucherWrites > 0 || previous.voucher.status == ShiftVoucherStatus.FINALIZED) return
                previous.copy(request = request, isLoading = true, error = null)
            } else {
                ShiftVoucherUiState(request = request, isLoading = true)
            }
        }
        val request = checkNotNull(loading.request)
        scope.launch {
            // A write started before reauthentication may still be committing. Read
            // its result before enabling edits, without replaying the quantity change.
            if (loading.needsReload && loading.voucher != null) voucherWrites.withLock { }
            if (!_uiState.value.matchesRequest(request)) return@launch
            val reconciling = loading.finalizationUncertain
            val result = if (reconciling) {
                repository.getShiftVoucherById(checkNotNull(loading.voucher).id)
            } else repository.getOrCreateOpenShiftVoucher(
                request.branchId, request.date, request.slot,
                _uiState.value.supervisorDraft.note.trim().ifBlank { null },
            )
            _uiState.update { state ->
                if (!state.matchesRequest(request)) return@update state
                val voucher = result.getOrNull()?.takeIf {
                    request.matches(it) && (loading.voucher == null || loading.voucher.id == it.id)
                }
                val message = if (reconciling && voucher == null) CHECK_FINALIZATION
                else if (voucher == null) {
                    result.exceptionOrNull()?.userMessage("دریافت حواله فعال شیفت ناموفق بود.")
                        ?: "حواله با شیفت انتخابی مطابقت ندارد."
                } else null
                val updated = loading.copy(
                    voucher = voucher ?: loading.voucher,
                    items = voucher?.items ?: loading.items,
                    isLoading = false,
                    needsReload = voucher == null,
                    finalizationUncertain = reconciling && voucher == null,
                    quantityEdits = loading.quantityEdits ?: voucher?.let { QuantityEdits() },
                    error = message,
                )
                if (!reconciling) state.copy(shiftVoucher = updated)
                else state.copy(
                    shiftVoucher = updated,
                    errorMessage = message,
                    successMessage = when (voucher?.status) {
                        ShiftVoucherStatus.FINALIZED -> "ثبت نهایی حواله تأیید شد."
                        ShiftVoucherStatus.OPEN -> "حواله هنوز باز است. می‌توانید ثبت نهایی را دوباره انجام دهید."
                        null -> null
                    },
                )
            }
            if (reconciling && _uiState.value.ownsVoucher(loading) &&
                _uiState.value.shiftVoucher.voucher?.status == ShiftVoucherStatus.FINALIZED) refreshAfterFinalization()
        }
    }

    fun addPresetToVoucher(item: CatalogItem, preset: UnitPreset) =
        addVoucherQuantity(item.id, convertToBaseQuantity(1.0, preset))

    fun addCustomQuantityToVoucher(item: CatalogItem, rawInput: String, onResult: (Boolean) -> Unit = {}) {
        val delta = parsePositiveNumber(rawInput)
        mutateVoucherItem(item.id, onResult = onResult) { current ->
            delta?.let { adjustQuantity(current, it) }
        }
    }

    private fun addVoucherQuantity(itemId: String, delta: Double?) =
        mutateVoucherItem(itemId) { current -> delta?.let { adjustQuantity(current, it) } }

    fun decreaseVoucherQuantity(itemId: String, deltaBase: Double = 1.0) =
        mutateVoucherItem(itemId) { current ->
            positiveQuantity(deltaBase)?.let { adjustQuantity(current, -it) }
        }

    fun setVoucherItemQuantity(item: CatalogItem, rawInput: String, onResult: (Boolean) -> Unit = {}) =
        mutateVoucherItem(item.id, onResult = onResult) { parsePositiveNumber(rawInput) }

    fun upsertVoucherItem(item: CatalogItem, qtyBase: Double, note: String? = null) =
        mutateVoucherItem(item.id, note) { positiveQuantity(qtyBase) }

    fun removeVoucherItem(itemId: String) = mutateVoucherItem(itemId) { 0.0 }

    private fun mutateVoucherItem(
        itemId: String,
        note: String? = null,
        onResult: (Boolean) -> Unit = {},
        quantity: (Double) -> Double?,
    ) {
        val owner = reserveVoucher { state ->
            val active = state.shiftVoucher
            if (!state.ownsVoucher(active) || !active.canEditQuantities(state.supervisorDraft.context)) return onResult(false)
            active.copy(pendingVoucherWrites = active.pendingVoucherWrites + 1)
        }
        // Join the FIFO mutex in tap order, even when the scope uses Dispatchers.Default.
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            var savedSuccessfully = false
            try {
                voucherWrites.withLock {
                    yield()
                    val state = _uiState.value
                    if (!state.ownsVoucher(owner)) return@withLock
                    val voucher = checkNotNull(owner.voucher)
                    val current = state.shiftVoucher.items.firstOrNull { it.itemId == itemId }
                    val next = quantity(current?.qtyBase ?: 0.0)
                    if (next == null) {
                        voucherError(owner, INVALID_QUANTITY)
                        return@withLock
                    }
                    val result: Result<ShiftVoucherItem?> = if (next == 0.0) {
                        if (current == null) return@withLock
                        repository.removeVoucherItem(voucher.id, itemId).map { null }
                    } else {
                        repository.upsertVoucherItem(voucher.id, itemId, next, note)
                    }
                    result.fold(
                        onSuccess = { saved ->
                            if (saved != null && (saved.voucherId != voucher.id || saved.itemId != itemId)) {
                                return@fold
                            }
                            _uiState.update { latest ->
                                if (!latest.ownsVoucher(owner)) return@update latest
                                val active = latest.shiftVoucher
                                val items = when {
                                    saved == null -> active.items.filterNot { it.itemId == itemId }
                                    current == null -> active.items + saved
                                    else -> active.items.map { if (it.itemId == itemId) saved else it }
                                }
                                latest.copy(
                                    shiftVoucher = active.copy(
                                        voucher = voucher.copy(items = items), items = items, error = null,
                                    ),
                                    errorMessage = null,
                                )
                            }
                            savedSuccessfully = true
                        },
                        onFailure = { voucherError(owner, it.userMessage("تغییر مقدار قلم در حواله ناموفق بود.")) },
                    )
                }
            } finally {
                _uiState.update { state ->
                    if (!state.ownsVoucher(owner)) return@update state
                    val active = state.shiftVoucher
                    state.copy(shiftVoucher = active.copy(pendingVoucherWrites = active.pendingVoucherWrites - 1))
                }
                onResult(savedSuccessfully && _uiState.value.ownsVoucher(owner))
            }
        }
    }

    private fun voucherError(owner: ShiftVoucherUiState, message: String) {
        _uiState.update { state ->
            if (!state.ownsVoucher(owner)) return@update state
            state.copy(shiftVoucher = state.shiftVoucher.copy(error = message), errorMessage = message)
        }
    }

    fun finalizeActiveShiftVoucher() {
        val owner = reserveVoucher { state ->
            val active = state.shiftVoucher
            if (!state.ownsVoucher(active) || !active.canEditQuantities(state.supervisorDraft.context)) return
            if (active.pendingVoucherWrites > 0) {
                voucherError(active, "ثبت تغییرات کالاها تمام نشده است. دوباره تلاش کنید.")
                return
            }
            if (active.items.isEmpty()) {
                voucherError(active, "نمی‌توان حواله خالی را نهایی کرد.")
                return
            }
            active.copy(isFinalizing = true, error = null)
        }
        scope.launch {
            if (!_uiState.value.ownsVoucher(owner)) return@launch
            val voucher = checkNotNull(owner.voucher)
            val result = voucherWrites.withLock {
                if (!_uiState.value.ownsVoucher(owner)) return@launch
                repository.finalizeShiftVoucher(voucher.id)
            }
            val finalized = result.getOrNull()?.takeIf {
                it.id == voucher.id && owner.request?.matches(it) == true && it.status == ShiftVoucherStatus.FINALIZED
            }
            _uiState.update { state ->
                if (!state.ownsVoucher(owner)) return@update state
                if (finalized == null) {
                    val failure = result.exceptionOrNull()
                    val uncertain = failure == null || failure is UncertainFinalization
                    val message = if (uncertain) CHECK_FINALIZATION
                        else failure.userMessage("ثبت نهایی حواله شیفت ناموفق بود.")
                    state.copy(
                        shiftVoucher = owner.copy(
                            isFinalizing = false, error = message,
                            needsReload = uncertain, finalizationUncertain = uncertain,
                        ),
                        successMessage = null,
                        errorMessage = message,
                    )
                } else {
                    state.copy(
                        shiftVoucher = owner.copy(voucher = finalized, items = finalized.items, isFinalizing = false),
                        successMessage = "حواله شیفت با موفقیت نهایی و در دفتر انبار ثبت شد.",
                        errorMessage = null,
                    )
                }
            }
            if (finalized != null && _uiState.value.ownsVoucher(owner)) refreshAfterFinalization()
        }
    }

    private fun refreshAfterFinalization() {
        val session = (_uiState.value.auth as? AuthState.Authenticated)?.session ?: return
        if (session.isAdmin) {
            loadManagerData()
            refreshLoadedHistory(session)
        }
    }

    fun submitDispatch() {
        val draft = _uiState.value.supervisorDraft
        if (draft.isSubmitting || draft.restored || (storage != null && draft.context == null)) return
        val submittedRecords = records
        if (draft.draftLines.isEmpty()) {
            _uiState.update { it.copy(errorMessage = "پیش‌نویس حواله خالی است.") }
            return
        }
        val submittedId = requestId ?: Uuid.random().toString().also { requestId = it }
        _uiState.update { it.copy(supervisorDraft = it.supervisorDraft.copy(isSubmitting = true), errorMessage = null) }
        scope.launch {
            repository.submitShiftDispatch(
                shiftLabel = draft.shiftLabel,
                note = draft.note.trim().ifBlank { null },
                lines = draft.draftLines,
                context = draft.context,
                requestId = submittedId,
            ).fold(
                onSuccess = { dispatchId ->
                    val cleared = runCatching {
                        if (submittedRecords?.draft()?.requestId == submittedId) submittedRecords.clearDraft()
                    }
                    if (records !== submittedRecords || requestId != submittedId) return@fold
                    requestId = null
                    val now = localShiftTime()
                    val today = now.date.toString()
                    val period = ShiftSlot.atHour(now.hour)
                    val active = draft.context?.let { ctx ->
                        if (ctx.isDelayed) {
                            ctx.copy(
                                shiftDateIso = today,
                                shiftSlot = period,
                                confirmedDuring = period,
                                isDelayed = false,
                            )
                        } else {
                            ctx.takeIf { it.appliesOn(today, period) }
                        }
                    }
                    _uiState.update {
                        it.copy(
                            supervisorDraft = SupervisorDraftState(
                                context = active,
                                shiftLabel = (active?.shiftSlot ?: draft.context?.shiftSlot ?: period).label,
                                lastSubmittedDispatchId = dispatchId,
                            ),
                            successMessage = if (draft.context?.isDelayed == true) {
                                "حواله با برچسب «ثبت با تأخیر» در سیستم ثبت شد."
                            } else {
                                "حواله شیفت با موفقیت ثبت شد."
                            },
                            errorMessage = if (cleared.isFailure) "پاک کردن پیش‌نویس محلی ممکن نشد." else null,
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            supervisorDraft = it.supervisorDraft.copy(isSubmitting = false),
                            errorMessage = error.userMessage("ثبت حواله ناموفق بود."),
                        )
                    }
                },
            )
        }
    }

    fun loadManagerData() = loadInventory(
        generation = PilotUiState::summaryGeneration,
        begin = {
            if (it.manager.isAdjusting) null else it.copy(
                summaryGeneration = it.summaryGeneration + 1,
                manager = it.manager.copy(isLoading = true, summaryError = null),
            )
        },
        fetch = repository::getReorderSummary,
    ) { state, result ->
        state.copy(manager = state.manager.copy(
            reorderSummary = result.getOrElse { state.manager.reorderSummary },
            isLoading = false,
            summaryError = result.exceptionOrNull()?.userMessage("دریافت موجودی انبار ناموفق بود."),
        ))
    }

    fun setManagerStatusFilter(filter: StockStatusFilter) {
        _uiState.update { it.copy(manager = it.manager.copy(statusFilter = filter)) }
    }

    fun setOrderQuantityOverride(itemId: String, rawValue: String) {
        _uiState.update { state ->
            state.copy(
                manager = state.manager.copy(
                    orderQuantityOverrides = state.manager.orderQuantityOverrides + (itemId to rawValue),
                ),
            )
        }
    }

    fun resetOrderQuantityOverride(itemId: String) {
        _uiState.update { state ->
            state.copy(
                manager = state.manager.copy(
                    orderQuantityOverrides = state.manager.orderQuantityOverrides - itemId,
                ),
            )
        }
    }

    fun effectiveOrderQuantity(item: ReorderSummaryItem): Double {
        val raw = _uiState.value.manager.orderQuantityOverrides[item.itemId]
        return parsePositiveNumber(raw.orEmpty()) ?: item.suggestedBiweeklyOrder
    }

    fun beginAdjustment(item: ReorderSummaryItem) {
        _uiState.update {
            if (it.manager.isAdjusting || it.manager.pendingAdjustment != null || it.isBranchSwitching) return
            it.copy(manager = it.manager.copy(adjustmentTarget = item, adjustmentError = null))
        }
    }

    fun dismissAdjustment() {
        _uiState.update {
            if (it.manager.isAdjusting || it.manager.pendingAdjustment != null) return
            it.copy(manager = it.manager.copy(adjustmentTarget = null, adjustmentError = null))
        }
    }

    fun submitAdjustment(itemId: String, rawQuantity: String, type: MovementType, note: String?) {
        val quantity = stockAdjustmentQuantity(rawQuantity, type)
        if (quantity == null) {
            _uiState.update { it.copy(errorMessage = "مقدار تعدیل معتبر نیست.", successMessage = null) }
            return
        }
        val normalizedNote = note?.trim()?.ifBlank { null }
        val pending = _uiState.value.manager.pendingAdjustment
        if (pending != null) {
            if (pending.type == type && pending.quantity == quantity &&
                pending.movement.itemId == itemId && pending.movement.note == normalizedNote
            ) retryAdjustment(pending)
            else _uiState.update { it.copy(errorMessage = "ابتدا وضعیت تعدیل قبلی را مشخص کنید.") }
            return
        }
        commitStockAdjustments { session ->
            val delta = when (type) {
                MovementType.AUDIT -> {
                    val current = repository.getReorderSummary().getOrThrow().firstOrNull { it.itemId == itemId }
                        ?: error("موجودی فعلی کالا در دسترس نیست.")
                    val currentStock = current.takeIf { !it.isUncounted }?.currentStock
                        ?: error("این کالا هنوز شمارش نشده است؛ ابتدا موجودی اولیه ثبت کنید.")
                    quantity - currentStock
                }
                MovementType.RESTOCK, MovementType.OPENING_BALANCE -> quantity
                MovementType.WITHDRAWAL, MovementType.DISPATCH -> error("نوع تعدیل معتبر نیست.")
            }
            if (type != MovementType.OPENING_BALANCE && delta == 0.0) {
                return@commitStockAdjustments "موجودی تغییر نکرده است"
            }
            val movement = StockAdjustment(Uuid.random().toString(), itemId, delta, normalizedNote)
            val operation = PendingAdjustment(type, quantity, movement)
            _uiState.update {
                check((it.auth as? AuthState.Authenticated)?.session == session && it.manager.isAdjusting)
                it.copy(manager = it.manager.copy(pendingAdjustment = operation))
            }
            pendingAdjustments.update { it + (session.adjustmentKey() to operation) }
            writeAdjustment(session, operation)
        }
    }

    fun retryAdjustment(pending: PendingAdjustment) {
        commitStockAdjustments(retry = pending) { session -> writeAdjustment(session, pending) }
    }

    fun abandonAdjustment(pending: PendingAdjustment) {
        val state = _uiState.value
        val session = (state.auth as? AuthState.Authenticated)?.session ?: return
        _uiState.update {
            if (it.auth != state.auth || it.manager.isAdjusting || it.manager.pendingAdjustment != pending) return
            it.copy(
                manager = it.manager.copy(pendingAdjustment = null, adjustmentTarget = null, adjustmentError = null),
                errorMessage = null,
            )
        }
        forgetAdjustment(session, pending)
    }

    private fun forgetAdjustment(session: UserSession, pending: PendingAdjustment) {
        val key = session.adjustmentKey()
        pendingAdjustments.update { if (it[key] == pending) it - key else it }
    }

    private suspend fun writeAdjustment(session: UserSession, pending: PendingAdjustment): String {
        repository.recordManagerAdjustments(
            checkNotNull(session.activeBranchId), pending.type, listOf(pending.movement),
        ).getOrThrow()
        forgetAdjustment(session, pending)
        return if (pending.type == MovementType.OPENING_BALANCE) "موجودی اولیه با موفقیت ثبت شد."
        else "تعدیل موجودی با موفقیت ثبت شد."
    }

    fun editBulkStock(text: String, type: MovementType) {
        _uiState.update { state ->
            if (state.manager.isAdjusting || state.admin.bulkStock.isPreviewing || state.isBranchSwitching) state
            else state.copy(admin = state.admin.copy(bulkStock = BulkStockState(text, type)))
        }
    }

    fun previewBulkStock() {
        val state = _uiState.value
        val session = (state.auth as? AuthState.Authenticated)?.session ?: return
        val stock = state.admin.bulkStock
        if (!session.isAdmin || state.isBranchSwitching || state.manager.isAdjusting || stock.isPreviewing || stock.text.isBlank()) return
        _uiState.update { it.copy(admin = it.admin.copy(bulkStock = stock.copy(isPreviewing = true, preview = null)),
            errorMessage = null, successMessage = null) }
        scope.launch {
            val result = runCatching {
                val catalog = repository.getAdminCatalog().getOrThrow()
                val summary = repository.getReorderSummary().getOrThrow()
                parseBulkStock(stock.text, catalog, summary, stock.type)
            }
            _uiState.update { current ->
                if ((current.auth as? AuthState.Authenticated)?.session != session || current.isBranchSwitching) current
                else {
                    val preview = result.getOrNull()
                    val adjustments = preview?.changes.orEmpty().map { row ->
                        StockAdjustment(Uuid.random().toString(), checkNotNull(row.item).id, checkNotNull(row.delta), row.note)
                    }
                    current.copy(admin = current.admin.copy(bulkStock = stock.copy(preview = preview, adjustments = adjustments)),
                        errorMessage = result.exceptionOrNull()?.userMessage("پیش‌نمایش تغییر موجودی ناموفق بود.") ?: if (preview?.rows?.isEmpty() == true) "هیچ سطر داده‌ای پیدا نشد." else null)
                }
            }
        }
    }

    suspend fun stockCountTemplate(): Result<String> = runCatching {
        val session = (_uiState.value.auth as? AuthState.Authenticated)?.session ?: error("ورود لازم است.")
        require(session.isAdmin)
        val catalog = repository.getAdminCatalog().getOrThrow()
        val summary = repository.getReorderSummary().getOrThrow()
        check((_uiState.value.auth as? AuthState.Authenticated)?.session == session && !_uiState.value.isBranchSwitching) {
            "شعبه فعال تغییر کرده است."
        }
        buildStockCountTemplate(catalog, summary)
    }

    fun commitBulkStock() {
        val stock = _uiState.value.admin.bulkStock
        val preview = stock.preview?.takeIf { it.canCommit } ?: return
        commitStockAdjustments(resetBulk = true) { session ->
            if (stock.type == MovementType.AUDIT) {
                val balances = repository.getReorderSummary().getOrThrow().associateBy { it.itemId }
                check(preview.rows.all { balances[it.item?.id]?.currentStock == it.currentStock }) {
                    "موجودی پس از پیش‌نمایش تغییر کرده است. دوباره پیش‌نمایش بگیرید."
                }
            }
            repository.recordManagerAdjustments(checkNotNull(session.activeBranchId), stock.type, stock.adjustments).getOrThrow()
            "تغییر موجودی ${toPersianDigits(stock.adjustments.size.toString())} کالا ثبت شد."
        }
    }

    private fun commitStockAdjustments(
        resetBulk: Boolean = false,
        retry: PendingAdjustment? = null,
        commit: suspend (session: UserSession) -> String,
    ) {
        val state = _uiState.value
        val session = (state.auth as? AuthState.Authenticated)?.session ?: return
        if (session.activeBranchId == null || !session.isAdmin) return
        _uiState.update {
            if (it.auth != state.auth || it.manager.pendingAdjustment != retry || it.isBranchSwitching ||
                it.manager.isAdjusting || it.manager.isLoading || it.admin.bulkStock.isPreviewing) return
            it.copy(
                manager = it.manager.copy(isAdjusting = true, adjustmentError = null),
                errorMessage = null,
                successMessage = null,
            )
        }
        scope.launch {
            val result = runCatching { commit(session) }
            val failure = result.exceptionOrNull()?.userMessage("ثبت تعدیل ناموفق بود.")
            val refreshed = if (result.isSuccess) repository.getReorderSummary() else null
            _uiState.update { current ->
                if (current.auth !== state.auth) current
                else current.copy(
                    manager = current.manager.copy(
                        isAdjusting = false,
                        adjustmentTarget = if (result.isSuccess) null else current.manager.adjustmentTarget,
                        adjustmentError = if (resetBulk) null else failure,
                        pendingAdjustment = pendingAdjustments.value[session.adjustmentKey()],
                        reorderSummary = refreshed?.getOrNull() ?: current.manager.reorderSummary,
                        summaryError = if (refreshed == null) current.manager.summaryError
                            else refreshed.exceptionOrNull()?.userMessage("دریافت موجودی انبار ناموفق بود."),
                    ),
                    admin = if (resetBulk && result.isSuccess) {
                        current.admin.copy(bulkStock = BulkStockState(type = current.admin.bulkStock.type))
                    } else current.admin,
                    successMessage = result.getOrNull(),
                    errorMessage = when {
                        failure != null -> failure
                        refreshed?.isFailure == true -> "موجودی ثبت شد، اما دریافت موجودی جدید ممکن نشد."
                        else -> null
                    },
                )
            }
            if (result.isSuccess && _uiState.value.auth === state.auth) refreshLoadedHistory(session)
        }
    }

    fun beginCreateCatalogItem() {
        _uiState.update {
            it.copy(
                admin = it.admin.copy(
                    editor = CatalogEditorState(minStock = "0"),
                    lastCommitCount = null,
                ),
            )
        }
    }

    fun beginEditCatalogItem(item: CatalogItem) {
        _uiState.update {
            it.copy(
                admin = it.admin.copy(
                    editor = CatalogEditorState(
                        itemId = item.id,
                        sku = item.sku.orEmpty(),
                        nameFa = item.name,
                        unit = item.baseUnit,
                        minStock = formatQuantity(item.safetyStockBase),
                        category = item.category.ifBlank { CatalogEditorState.DEFAULT_CATEGORY },
                        isActive = item.isActive,
                        presets = item.presets,
                    ),
                    lastCommitCount = null,
                ),
            )
        }
    }

    fun cancelCatalogEditor() {
        _uiState.update {
            if (it.admin.editor?.isBusy == true) return
            it.copy(admin = it.admin.copy(editor = null))
        }
    }

    private fun updateCatalogEditor(transform: (CatalogEditorState) -> CatalogEditorState) {
        _uiState.update { state ->
            if (state.admin.editor?.isSaving == true) return
            state.copy(admin = state.admin.copy(editor = state.admin.editor?.let(transform)))
        }
    }

    fun setEditorSku(value: String) = updateCatalogEditor { it.copy(sku = value, skuError = null, saveError = null) }

    fun setEditorName(value: String) = updateCatalogEditor { it.copy(nameFa = value, nameError = null, saveError = null) }

    fun setEditorUnit(value: String) = updateCatalogEditor { it.copy(unit = value, unitError = null, saveError = null) }

    fun setEditorMinStock(value: String) = updateCatalogEditor { it.copy(minStock = value, minStockError = null, saveError = null) }

    fun setEditorCategory(value: String) = updateCatalogEditor { it.copy(category = value, saveError = null) }

    fun setEditorActive(value: Boolean) = updateCatalogEditor { it.copy(isActive = value, saveError = null) }

    fun setPresetLabel(value: String) = updateCatalogEditor { it.copy(presetLabel = value, presetError = null) }

    fun setPresetMultiplier(value: String) = updateCatalogEditor {
        it.copy(presetMultiplier = value, presetError = null)
    }

    fun beginEditCatalogPreset(preset: UnitPreset) {
        updateCatalogEditor { editor ->
            if (editor.isBusy) return@updateCatalogEditor editor
            editor.copy(
                editingPresetId = preset.id,
                presetLabel = preset.label,
                presetMultiplier = formatConversionQuantity(preset.multiplierToBase),
                presetError = null,
            )
        }
    }

    fun cancelEditCatalogPreset() {
        updateCatalogEditor { editor ->
            if (editor.isBusy) return@updateCatalogEditor editor
            editor.copy(
                editingPresetId = null,
                presetLabel = "",
                presetMultiplier = "",
                presetError = null,
            )
        }
    }

    fun saveCatalogPreset() {
        val editor = _uiState.value.admin.editor ?: return
        if (editor.isBusy) return
        val editingId = editor.editingPresetId
        val validated = when (
            val validation = validateUnitPresetInput(
                rawLabel = editor.presetLabel,
                rawMultiplier = editor.presetMultiplier,
                existingPresets = editor.presets,
                excludePresetId = editingId,
            )
        ) {
            is UnitPresetValidationResult.Invalid -> {
                updateCatalogEditor { it.copy(presetError = validation.message) }
                return
            }
            is UnitPresetValidationResult.Valid -> validation.input
        }
        changeCatalogPresets(editor, clearFields = true) { itemId ->
            if (editingId == null) {
                repository.addUnitPreset(itemId, validated.label, validated.multiplierToBase)
                    .map { added -> (editor.presets + added).sortedPresets() }
            } else {
                repository.updateUnitPreset(itemId, editingId, validated.label, validated.multiplierToBase)
                    .map { updated ->
                        editor.presets.map { if (it.id == editingId) updated else it }.sortedPresets()
                    }
            }
        }
    }

    fun addCatalogPreset() = saveCatalogPreset()

    fun deleteCatalogPreset(presetId: String) {
        val editor = _uiState.value.admin.editor ?: return
        val deletingActiveEdit = editor.editingPresetId == presetId
        changeCatalogPresets(editor, clearFields = deletingActiveEdit) { itemId ->
            repository.deleteUnitPreset(itemId, presetId)
                .map { editor.presets.filterNot { it.id == presetId }.sortedPresets() }
        }
    }

    private fun changeCatalogPresets(
        editor: CatalogEditorState,
        clearFields: Boolean,
        change: suspend (String) -> Result<List<UnitPreset>>,
    ) {
        val itemId = editor.itemId ?: return
        if (editor.isBusy) return
        updateCatalogEditor { it.copy(isChangingPresets = true, presetError = null) }
        scope.launch {
            val result = change(itemId)
            _uiState.update { state ->
                val current = state.admin.editor
                if (current?.itemId != itemId || !current.isChangingPresets) return@update state
                val presets = result.getOrElse { error ->
                    return@update state.copy(
                        admin = state.admin.copy(
                            editor = current.copy(
                                isChangingPresets = false,
                                presetError = error.userMessage("ذخیره تغییرات پریست ناموفق بود."),
                            ),
                        ),
                    )
                }
                state.copy(
                    catalog = state.catalog.map { if (it.id == itemId) it.copy(presets = presets) else it },
                    admin = state.admin.copy(
                        items = state.admin.items.map { if (it.id == itemId) it.copy(presets = presets) else it },
                        editor = current.copy(
                            presets = presets,
                            isChangingPresets = false,
                            editingPresetId = if (clearFields) null else current.editingPresetId,
                            presetLabel = if (clearFields) "" else current.presetLabel,
                            presetMultiplier = if (clearFields) "" else current.presetMultiplier,
                        ),
                    ),
                )
            }
        }
    }

    fun saveCatalogEditor() {
        val state = _uiState.value
        val editor = state.admin.editor ?: return
        if (editor.isBusy) return
        val minStock = parseNonNegativeNumber(editor.minStock)
        if (minStock == null || editor.sku.isBlank() || editor.nameFa.isBlank() || editor.unit.isBlank()) {
            updateCatalogEditor {
                it.copy(
                    skuError = if (editor.sku.isBlank()) "کد کالا الزامی است." else null,
                    nameError = if (editor.nameFa.isBlank()) "نام کالا الزامی است." else null,
                    unitError = if (editor.unit.isBlank()) "واحد کالا الزامی است." else null,
                    minStockError = if (minStock == null) "حداقل موجودی معتبر نیست." else null,
                    saveError = null,
                )
            }
            return
        }
        val draft = CatalogItemDraft(
            id = editor.itemId,
            sku = editor.sku,
            nameFa = editor.nameFa,
            unit = editor.unit,
            minStock = minStock,
            category = editor.category.trim().ifBlank { CatalogEditorState.DEFAULT_CATEGORY },
            isActive = editor.isActive,
        )
        val saving = editor.copy(isSaving = true, saveError = null)
        _uiState.update {
            if (it.auth !== state.auth || it.admin.editor !== editor || it.isBranchSwitching) return
            it.copy(admin = it.admin.copy(editor = saving), errorMessage = null, successMessage = null)
        }
        scope.launch {
            repository.saveCatalogItem(draft).fold(
                onSuccess = {
                    _uiState.update {
                        if (it.auth !== state.auth || it.admin.editor !== saving) return@launch
                        it.copy(
                            admin = it.admin.copy(editor = null),
                            successMessage = if (editor.isEditing) {
                                "کالا با موفقیت ویرایش شد."
                            } else {
                                "کالای جدید ثبت شد."
                            },
                        )
                    }
                    loadCatalog()
                    loadManagerData()
                },
                onFailure = { error ->
                    _uiState.update {
                        if (it.auth !== state.auth || it.admin.editor !== saving) return@launch
                        val failed = saving.copy(
                            isSaving = false, saveError = error.userMessage("ذخیره کالا ناموفق بود."),
                        )
                        it.copy(admin = it.admin.copy(editor = failed))
                    }
                },
            )
        }
    }

    fun toggleCatalogItemActive(item: CatalogItem) {
        if (_uiState.value.admin.togglingItemId != null) return
        _uiState.update {
            it.copy(
                admin = it.admin.copy(togglingItemId = item.id),
                errorMessage = null,
                successMessage = null,
            )
        }
        scope.launch {
            repository.setCatalogItemActive(item.id, !item.isActive).fold(
                onSuccess = {
                    _uiState.update {
                        it.copy(
                            admin = it.admin.copy(togglingItemId = null),
                            successMessage = if (item.isActive) "کالا غیرفعال شد." else "کالا فعال شد.",
                        )
                    }
                    loadCatalog()
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            admin = it.admin.copy(togglingItemId = null),
                            errorMessage = error.userMessage("تغییر وضعیت کالا ناموفق بود."),
                        )
                    }
                },
            )
        }
    }

    fun addSupervisor(branch: String, name: String) {
        if (name.isBlank()) return
        changeSupervisor(branch, adding = true) { repository.addSupervisor(branch, name.trim()) }
    }

    fun deactivateSupervisor(branch: String, id: String) {
        changeSupervisor(branch, adding = false) { repository.deactivateSupervisor(branch, id) }
    }

    private fun changeSupervisor(branch: String, adding: Boolean, action: suspend () -> Result<Unit>) {
        val owner = _uiState.value.auth as? AuthState.Authenticated ?: return
        if (!owner.session.isAdmin || owner.session.activeBranchId != branch) return
        _uiState.update {
            val supervisors = it.admin.supervisors
            if (it.auth !== owner || it.isBranchSwitching || supervisors.busy) return
            it.copy(admin = it.admin.copy(supervisors = supervisors.copy(busy = true, error = null)))
        }
        scope.launch {
            val result = action()
            _uiState.update {
                if (it.auth !== owner) return@launch
                val previous = it.admin.supervisors
                val updated = previous.copy(
                    busy = false,
                    error = result.exceptionOrNull()?.userMessage("ذخیره تغییرات ناموفق بود."),
                    revision = if (result.isSuccess) previous.revision + 1 else previous.revision,
                    lastAddition = if (adding && result.isSuccess) previous.revision + 1 else previous.lastAddition,
                )
                it.copy(admin = it.admin.copy(supervisors = updated))
            }
        }
    }

    fun setCatalogImportText(text: String) {
        _uiState.update {
            if (it.admin.isCommitting || it.admin.isParsing) return
            it.copy(
                admin = it.admin.copy(importText = text, preview = null, lastCommitCount = null),
                errorMessage = null,
            )
        }
    }

    fun parseCatalogImportPreview() {
        val state = _uiState.value
        val text = state.admin.importText
        if (text.isBlank()) {
            _uiState.update { it.copy(errorMessage = "ابتدا محتوای فایل CSV یا TSV را وارد کنید.") }
            return
        }
        _uiState.update {
            if (it.auth !== state.auth || it.admin.isCommitting || it.admin.isParsing || it.admin.importText != text) return
            it.copy(
                admin = it.admin.copy(isParsing = true, preview = null, lastCommitCount = null),
                errorMessage = null,
                successMessage = null,
            )
        }
        scope.launch {
            val preview = parseCatalogImport(text, state.admin.items)
            _uiState.update {
                if (it.auth !== state.auth || !it.admin.isParsing || it.admin.importText != text) return@launch
                it.copy(admin = it.admin.copy(preview = preview, isParsing = false))
            }
        }
    }

    fun commitCatalogImport() {
        val state = _uiState.value
        val preview = state.admin.preview
        if (preview == null) {
            _uiState.update { it.copy(errorMessage = "ابتدا فایل را بررسی کنید.") }
            return
        }
        if (!preview.canCommit) {
            _uiState.update { it.copy(errorMessage = "فایل خطا دارد یا سطر قابل ثبتی ندارد.") }
            return
        }
        val rows = preview.validNew + preview.validUpdates
        _uiState.update {
            if (it.auth !== state.auth || it.isBranchSwitching || it.admin.preview !== preview ||
                it.admin.isCommitting || it.admin.isParsing) return
            it.copy(
                admin = it.admin.copy(isCommitting = true),
                errorMessage = null,
                successMessage = null,
            )
        }
        scope.launch {
            repository.importCatalogItems(rows).fold(
                onSuccess = { count ->
                    _uiState.update {
                        if (it.auth !== state.auth) return@launch
                        it.copy(
                            admin = it.admin.copy(
                                isCommitting = false,
                                importText = "",
                                preview = null,
                                lastCommitCount = count,
                            ),
                            successMessage = "«${toPersianDigits("$count")}» کالا ثبت یا به‌روزرسانی شد.",
                        )
                    }
                    loadCatalog()
                    loadManagerData()
                },
                onFailure = { error ->
                    _uiState.update {
                        if (it.auth !== state.auth) return@launch
                        it.copy(
                            admin = it.admin.copy(isCommitting = false),
                            errorMessage = error.userMessage("ثبت فهرست کالا ناموفق بود."),
                        )
                    }
                },
            )
        }
    }

    fun filteredCatalog(): List<CatalogItem> {
        val state = _uiState.value
        val query = normalizeSearchText(state.supervisorDraft.searchQuery)
        val category = state.supervisorDraft.categoryFilter
        return state.catalog.filter { item ->
            val matchesCategory = when (category) {
                null -> true
                SupervisorDraftState.FREQUENT_CATEGORY_FILTER -> item.isFrequent
                else -> item.category == category
            }
            val matchesQuery = query.isBlank() ||
                normalizeSearchText(item.name).contains(query) ||
                normalizeSearchText(item.category).contains(query) ||
                item.sku?.let { normalizeSearchText(it).contains(query) } == true ||
                item.aliases.any { normalizeSearchText(it).contains(query) }
            matchesCategory && matchesQuery
        }
    }

    fun categories(): List<String> {
        val items = _uiState.value.catalog
        val realCategories = items.map { it.category }.distinct()
        return if (items.any { it.isFrequent }) {
            listOf(SupervisorDraftState.FREQUENT_CATEGORY_FILTER) + realCategories
        } else {
            realCategories
        }
    }

    fun filteredSummary(): List<ReorderSummaryItem> {
        val state = _uiState.value.manager
        val filtered = when (state.statusFilter.status) {
            null -> state.reorderSummary
            StockStatus.CRITICAL, StockStatus.LOW -> state.reorderSummary.filter {
                !it.isUncounted && it.stockStatus == state.statusFilter.status
            }
            StockStatus.HEALTHY -> state.reorderSummary.filter {
                !it.isUncounted && it.stockStatus == StockStatus.HEALTHY
            }
        }
        return filtered.sortedWith(
            compareBy<ReorderSummaryItem> { if (it.isUncounted) 3 else statusRank(it.stockStatus) }
                .thenBy { it.estDaysRemaining ?: Double.MAX_VALUE }
                .thenBy { it.name },
        )
    }

    fun stockCounts(): Triple<Int, Int, Int> {
        val counted = _uiState.value.manager.reorderSummary.filterNot { it.isUncounted }
        val critical = counted.count { it.stockStatus == StockStatus.CRITICAL }
        val low = counted.count { it.stockStatus == StockStatus.LOW }
        val healthy = counted.count { it.stockStatus == StockStatus.HEALTHY }
        return Triple(critical, low, healthy)
    }

    fun orderRowsWithOverrides(): List<ReorderSummaryItem> {
        val state = _uiState.value.manager
        return state.reorderSummary.sortedWith(
            compareBy<ReorderSummaryItem> { statusRank(it.stockStatus) }
                .thenBy { it.name },
        ).map { item ->
            val override = parsePositiveNumber(state.orderQuantityOverrides[item.itemId].orEmpty())
            if (override == null) item else item.copy(suggestedBiweeklyOrder = override)
        }
    }

    private fun statusRank(status: StockStatus): Int = when (status) {
        StockStatus.CRITICAL -> 0
        StockStatus.LOW -> 1
        StockStatus.HEALTHY -> 2
    }
}
