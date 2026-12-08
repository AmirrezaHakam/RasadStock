package org.example.project.ui.state

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.example.project.config.AppBuildConfig
import org.example.project.data.InventoryRepository
import org.example.project.domain.model.CatalogItem
import org.example.project.domain.model.DispatchDraftLine
import org.example.project.domain.model.MovementType
import org.example.project.domain.model.ReorderSummaryItem
import org.example.project.domain.model.StockStatus
import org.example.project.domain.model.UnitPreset
import org.example.project.domain.model.UserRole
import org.example.project.domain.util.formatQuantity
import org.example.project.domain.util.parsePositiveNumber
import org.example.project.domain.util.toPersianDigits

class PilotViewModel(
    private val repository: InventoryRepository,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
) {
    private val _uiState = MutableStateFlow(PilotUiState())
    val uiState: StateFlow<PilotUiState> = _uiState.asStateFlow()

    init {
        scope.launch {
            repository.currentUserProfile().onSuccess { profile ->
                if (profile != null) {
                    _uiState.update { it.copy(auth = AuthState.Authenticated(profile)) }
                    refreshAllFor(profile.role)
                }
            }
        }
    }

    fun clearMessages() {
        _uiState.update { it.copy(errorMessage = null, successMessage = null) }
    }

    fun signInDemoSupervisor() {
        signIn(AppBuildConfig.DEMO_SUPERVISOR_EMAIL, AppBuildConfig.DEMO_SUPERVISOR_PASSWORD)
    }

    fun signInDemoManager() {
        signIn(AppBuildConfig.DEMO_MANAGER_EMAIL, AppBuildConfig.DEMO_MANAGER_PASSWORD)
    }

    fun signIn(email: String, password: String) {
        if (email.isBlank() || password.isBlank()) {
            _uiState.update { it.copy(errorMessage = "ایمیل و رمز عبور را وارد کنید.") }
            return
        }
        _uiState.update { it.copy(auth = AuthState.Loading, errorMessage = null, successMessage = null) }
        scope.launch {
            val result = repository.signIn(email.trim(), password)
            result.fold(
                onSuccess = { profile ->
                    _uiState.update {
                        it.copy(
                            auth = AuthState.Authenticated(profile),
                            errorMessage = null,
                            supervisorDraft = SupervisorDraftState(),
                        )
                    }
                    refreshAllFor(profile.role)
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            auth = AuthState.LoggedOut,
                            errorMessage = error.message?.takeIf { m -> m.isNotBlank() } ?: "ورود ناموفق بود.",
                        )
                    }
                },
            )
        }
    }

    fun signOut() {
        scope.launch {
            repository.signOut()
            _uiState.update { PilotUiState(successMessage = "با موفقیت خارج شدید.") }
        }
    }

    fun refreshAll() {
        val role = (_uiState.value.auth as? AuthState.Authenticated)?.profile?.role ?: return
        refreshAllFor(role)
    }

    private fun refreshAllFor(role: UserRole) {
        when (role) {
            UserRole.STAFF -> loadCatalog()
            UserRole.MANAGER -> {
                loadCatalog()
                loadManagerData()
            }
        }
    }

    fun loadCatalog() {
        _uiState.update { it.copy(isCatalogLoading = true) }
        scope.launch {
            repository.getCatalogWithPresets().fold(
                onSuccess = { items ->
                    _uiState.update { it.copy(catalog = items, isCatalogLoading = false) }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isCatalogLoading = false,
                            errorMessage = error.message ?: "بارگذاری فهرست کالا ناموفق بود.",
                        )
                    }
                },
            )
        }
    }

    fun setShiftLabel(label: String) {
        _uiState.update { it.copy(supervisorDraft = it.supervisorDraft.copy(shiftLabel = label)) }
    }

    fun setSearchQuery(query: String) {
        _uiState.update { it.copy(supervisorDraft = it.supervisorDraft.copy(searchQuery = query)) }
    }

    fun setCategoryFilter(category: String?) {
        _uiState.update { it.copy(supervisorDraft = it.supervisorDraft.copy(categoryFilter = category)) }
    }

    fun setDraftNote(note: String) {
        _uiState.update { it.copy(supervisorDraft = it.supervisorDraft.copy(note = note)) }
    }

    fun addPresetToDraft(item: CatalogItem, preset: UnitPreset) {
        val delta = preset.multiplierToBase
        val label = preset.label
        addOrMergeDraftLine(item, delta, label)
    }

    fun addCustomQuantityToDraft(item: CatalogItem, rawInput: String) {
        val quantity = parsePositiveNumber(rawInput)
        if (quantity == null) {
            _uiState.update { it.copy(errorMessage = "مقدار وارد شده معتبر نیست.") }
            return
        }
        val label = "${toPersianDigits(formatQuantity(quantity))} ${item.baseUnit}"
        addOrMergeDraftLine(item, quantity, label)
    }

    private fun addOrMergeDraftLine(item: CatalogItem, quantityBase: Double, label: String) {
        _uiState.update { state ->
            val existing = state.supervisorDraft.draftLines.find { it.itemId == item.id }
            val newLines = if (existing == null) {
                state.supervisorDraft.draftLines + DispatchDraftLine(
                    itemId = item.id,
                    itemName = item.name,
                    baseUnit = item.baseUnit,
                    quantityBase = quantityBase,
                    displaySummary = label,
                )
            } else {
                state.supervisorDraft.draftLines.map { line ->
                    if (line.itemId == item.id) {
                        line.copy(
                            quantityBase = line.quantityBase + quantityBase,
                            displaySummary = mergeDisplaySummary(line.displaySummary, label),
                        )
                    } else {
                        line
                    }
                }
            }
            state.copy(
                supervisorDraft = state.supervisorDraft.copy(
                    draftLines = newLines,
                    lastSubmittedDispatchId = null,
                ),
                errorMessage = null,
                successMessage = null,
            )
        }
    }

    fun removeDraftLine(itemId: String) {
        _uiState.update { state ->
            state.copy(
                supervisorDraft = state.supervisorDraft.copy(
                    draftLines = state.supervisorDraft.draftLines.filterNot { it.itemId == itemId },
                ),
            )
        }
    }

    fun clearDraft() {
        _uiState.update { it.copy(supervisorDraft = SupervisorDraftState(shiftLabel = it.supervisorDraft.shiftLabel)) }
    }

    fun submitDispatch() {
        val draft = _uiState.value.supervisorDraft
        if (draft.draftLines.isEmpty()) {
            _uiState.update { it.copy(errorMessage = "پیش‌نویس حواله خالی است.") }
            return
        }
        _uiState.update { it.copy(supervisorDraft = it.supervisorDraft.copy(isSubmitting = true), errorMessage = null) }
        scope.launch {
            repository.submitShiftDispatch(
                shiftLabel = draft.shiftLabel,
                note = draft.note.trim().ifBlank { null },
                lines = draft.draftLines,
            ).fold(
                onSuccess = { dispatchId ->
                    _uiState.update {
                        it.copy(
                            supervisorDraft = SupervisorDraftState(
                                shiftLabel = draft.shiftLabel,
                                lastSubmittedDispatchId = dispatchId,
                            ),
                            successMessage = "حواله شیفت با موفقیت ثبت شد.",
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            supervisorDraft = it.supervisorDraft.copy(isSubmitting = false),
                            errorMessage = error.message ?: "ثبت حواله ناموفق بود.",
                        )
                    }
                },
            )
        }
    }

    fun loadManagerData() {
        _uiState.update { it.copy(manager = it.manager.copy(isLoading = true)) }
        scope.launch {
            val summaryResult = repository.getReorderSummary()
            val dispatchesResult = repository.getRecentDispatches()
            _uiState.update { state ->
                val summary = summaryResult.getOrElse { emptyList() }
                val dispatches = dispatchesResult.getOrElse { emptyList() }
                val error = summaryResult.exceptionOrNull()?.message
                    ?: dispatchesResult.exceptionOrNull()?.message
                    ?: state.errorMessage
                state.copy(
                    manager = state.manager.copy(
                        reorderSummary = summary,
                        recentDispatches = dispatches,
                        isLoading = false,
                    ),
                    errorMessage = if (summaryResult.isFailure || dispatchesResult.isFailure) error else state.errorMessage,
                )
            }
        }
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

    fun submitAdjustment(itemId: String, rawDelta: String, type: MovementType, note: String?) {
        val delta = parsePositiveNumber(rawDelta)
        if (delta == null) {
            _uiState.update { it.copy(errorMessage = "مقدار تعدیل معتبر نیست.") }
            return
        }
        val signedDelta = when (type) {
            MovementType.RESTOCK -> delta
            MovementType.AUDIT -> -delta
            MovementType.WITHDRAWAL -> {
                _uiState.update { it.copy(errorMessage = "برای خروج کالا از ثبت حواله شیفت استفاده کنید.") }
                return
            }
        }
        _uiState.update { it.copy(manager = it.manager.copy(isAdjusting = true), errorMessage = null) }
        scope.launch {
            repository.recordManagerAdjustment(
                itemId = itemId,
                deltaBase = signedDelta,
                type = type,
                note = note?.trim()?.ifBlank { null },
            ).fold(
                onSuccess = {
                    _uiState.update {
                        it.copy(
                            manager = it.manager.copy(isAdjusting = false),
                            successMessage = "تعدیل موجودی با موفقیت ثبت شد.",
                        )
                    }
                    loadManagerData()
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            manager = it.manager.copy(isAdjusting = false),
                            errorMessage = error.message ?: "ثبت تعدیل ناموفق بود.",
                        )
                    }
                },
            )
        }
    }

    fun filteredCatalog(): List<CatalogItem> {
        val state = _uiState.value
        val query = state.supervisorDraft.searchQuery.trim()
        val category = state.supervisorDraft.categoryFilter
        return state.catalog.filter { item ->
            (category == null || item.category == category) &&
                (query.isBlank() || item.name.contains(query) || item.category.contains(query))
        }
    }

    fun categories(): List<String> = _uiState.value.catalog.map { it.category }.distinct()

    fun filteredSummary(): List<ReorderSummaryItem> {
        val state = _uiState.value.manager
        val filtered = when (state.statusFilter.status) {
            null -> state.reorderSummary
            else -> state.reorderSummary.filter { it.stockStatus == state.statusFilter.status }
        }
        return filtered.sortedWith(
            compareBy<ReorderSummaryItem> { statusRank(it.stockStatus) }
                .thenBy { it.estDaysRemaining ?: Double.MAX_VALUE }
                .thenBy { it.name },
        )
    }

    fun stockCounts(): Triple<Int, Int, Int> {
        val items = _uiState.value.manager.reorderSummary
        val critical = items.count { it.stockStatus == StockStatus.CRITICAL }
        val low = items.count { it.stockStatus == StockStatus.LOW }
        val healthy = items.count { it.stockStatus == StockStatus.HEALTHY }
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

    private fun mergeDisplaySummary(existing: String, added: String): String = "$existing + $added"

    private fun statusRank(status: StockStatus): Int = when (status) {
        StockStatus.CRITICAL -> 0
        StockStatus.LOW -> 1
        StockStatus.HEALTHY -> 2
    }
}
