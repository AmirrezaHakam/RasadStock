package org.example.project.ui.state

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.example.project.domain.model.ActiveShiftContext
import org.example.project.domain.model.MovementType
import org.example.project.domain.util.BulkStockPreview
import org.example.project.domain.util.StockAdjustment
import org.example.project.domain.model.CatalogImportPreview
import org.example.project.domain.model.CatalogItem
import org.example.project.domain.model.DispatchDraftLine
import org.example.project.domain.model.ReorderSummaryItem
import org.example.project.domain.model.ShiftVoucher
import org.example.project.domain.model.ShiftSlot
import org.example.project.domain.model.ShiftList
import org.example.project.domain.model.StockMovementRecord
import org.example.project.domain.model.ShiftVoucherItem
import org.example.project.domain.model.ShiftVoucherStatus
import org.example.project.domain.model.StockStatus
import org.example.project.domain.model.UnitPreset
import org.example.project.domain.model.UserProfile
import org.example.project.domain.model.UserSession

enum class LoginRoleMode(val label: String) {
    SUPERVISOR("ورود سرشیفت"),
    MANAGER("ورود مدیریت"),
}

sealed interface AuthState {
    data object LoggedOut : AuthState
    data object Loading : AuthState
    data object SigningIn : AuthState
    data object SigningOut : AuthState
    data class Authenticated(val session: UserSession) : AuthState {
        val profile: UserProfile get() = session.profile
    }
}

enum class StockStatusFilter(val label: String, val status: StockStatus?) {
    ALL("همه", null),
    CRITICAL("بحرانی", StockStatus.CRITICAL),
    LOW("رو به اتمام", StockStatus.LOW),
    HEALTHY("مطلوب", StockStatus.HEALTHY),
}

data class SupervisorDraftState(
    val context: ActiveShiftContext? = null,
    val restored: Boolean = false,
    val shiftLabel: String = SHIFT_OPTIONS.first(),
    val searchQuery: String = "",
    val categoryFilter: String? = null,
    val draftLines: List<DispatchDraftLine> = emptyList(),
    val note: String = "",
    val isSubmitting: Boolean = false,
    val lastSubmittedDispatchId: String? = null,
) {
    companion object {
        val SHIFT_OPTIONS = listOf("شیفت صبح", "شیفت شب")
        const val FREQUENT_CATEGORY_FILTER = "__FREQUENT__"
    }
}

data class PendingAdjustment(
    val type: MovementType,
    val quantity: Double,
    val movement: StockAdjustment,
)

data class ManagerDashboardState(
    val reorderSummary: List<ReorderSummaryItem> = emptyList(),
    val statusFilter: StockStatusFilter = StockStatusFilter.ALL,
    val orderQuantityOverrides: Map<String, String> = emptyMap(),
    val isLoading: Boolean = false,
    val isAdjusting: Boolean = false,
    val adjustmentTarget: ReorderSummaryItem? = null,
    val adjustmentError: String? = null,
    val pendingAdjustment: PendingAdjustment? = null,
    val summaryError: String? = null,
    val isUpdatingPassword: Boolean = false,
    val passwordUpdateError: String? = null,
)

data class CatalogEditorState(
    val itemId: String? = null,
    val sku: String = "",
    val nameFa: String = "",
    val unit: String = "",
    val minStock: String = "",
    val category: String = DEFAULT_CATEGORY,
    val isActive: Boolean = true,
    val isSaving: Boolean = false,
    val skuError: String? = null,
    val nameError: String? = null,
    val unitError: String? = null,
    val minStockError: String? = null,
    val saveError: String? = null,
    val presets: List<UnitPreset> = emptyList(),
    val editingPresetId: String? = null,
    val presetLabel: String = "",
    val presetMultiplier: String = "",
    val presetError: String? = null,
    val isChangingPresets: Boolean = false,
) {
    val isBusy: Boolean get() = isSaving || isChangingPresets
    val isEditing: Boolean get() = itemId != null

    companion object {
        const val DEFAULT_CATEGORY = "عمومی"
    }
}

data class BulkStockState(
    val text: String = "",
    val type: MovementType = MovementType.AUDIT,
    val preview: BulkStockPreview? = null,
    val adjustments: List<StockAdjustment> = emptyList(),
    val isPreviewing: Boolean = false,
)

data class SupervisorMutationState(
    val busy: Boolean = false,
    val error: String? = null,
    val revision: Long = 0,
    val lastAddition: Long = 0,
)

data class AdminInventoryState(
    val supervisors: SupervisorMutationState = SupervisorMutationState(),
    val loadError: String? = null,
    val bulkStock: BulkStockState = BulkStockState(),
    val items: List<CatalogItem> = emptyList(),
    val isLoading: Boolean = false,
    val editor: CatalogEditorState? = null,
    val importText: String = "",
    val preview: CatalogImportPreview? = null,
    val isParsing: Boolean = false,
    val isCommitting: Boolean = false,
    val lastCommitCount: Int? = null,
    val togglingItemId: String? = null,
)

data class AdminInventoryActions(
    val onRetryLoad: () -> Unit,
    val onCreateItem: () -> Unit,
    val onEditItem: (CatalogItem) -> Unit,
    val onToggleItemActive: (CatalogItem) -> Unit,
    val onCancelEditor: () -> Unit,
    val onSaveItem: () -> Unit,
    val onSkuChange: (String) -> Unit,
    val onNameChange: (String) -> Unit,
    val onUnitChange: (String) -> Unit,
    val onMinStockChange: (String) -> Unit,
    val onCategoryChange: (String) -> Unit,
    val onActiveChange: (Boolean) -> Unit,
    val onPresetLabelChange: (String) -> Unit,
    val onPresetMultiplierChange: (String) -> Unit,
    val onAddPreset: () -> Unit,
    val onDeletePreset: (String) -> Unit,
    val onBeginEditPreset: (UnitPreset) -> Unit = {},
    val onCancelEditPreset: () -> Unit = {},
    val onSavePreset: () -> Unit = onAddPreset,
    val onImportTextChange: (String) -> Unit,
    val onParseImport: () -> Unit,
    val onCommitImport: () -> Unit,
)

data class VoucherRequest(
    val generation: Long,
    val branchId: String,
    val date: String,
    val slot: ShiftSlot,
) {
    fun matches(voucher: ShiftVoucher): Boolean =
        voucher.branchId == branchId && voucher.shiftDateIso == date && voucher.shiftType == slot

    internal fun matchesContext(context: ActiveShiftContext?): Boolean =
        context == null || (context.branchId == branchId && context.shiftDateIso == date && context.shiftSlot == slot)
}

internal class QuantityEdit(val presets: List<UnitPreset>) {
    var text by mutableStateOf("")
    var presetId by mutableStateOf(presets.minByOrNull { it.sortOrder }?.id)
    var saving by mutableStateOf(false)

    fun select(id: String?) {
        if (saving || id == presetId) return
        text = ""
        presetId = id
    }
}

// Unsaved quantity fields belong to the open voucher, even while login replaces the editor.
class QuantityEdits internal constructor() {
    internal var editingItemId by mutableStateOf<String?>(null)
    internal var editText by mutableStateOf("")
    private val byItem = mutableMapOf<String, QuantityEdit>()

    internal fun releasePendingInputs() {
        byItem.values.forEach { it.saving = false }
    }

    internal fun reset() {
        byItem.values.forEach {
            it.text = ""
            it.presetId = it.presets.minByOrNull { preset -> preset.sortOrder }?.id
        }
    }

    internal fun forItem(item: CatalogItem): QuantityEdit =
        byItem[item.id]?.takeIf { it.presets == item.presets }
            ?: QuantityEdit(item.presets).also { byItem[item.id] = it }
}

data class ShiftVoucherUiState(
    val voucher: ShiftVoucher? = null,
    val items: List<ShiftVoucherItem> = emptyList(),
    val isLoading: Boolean = false,
    val isFinalizing: Boolean = false,
    val error: String? = null,
    val request: VoucherRequest? = null,
    val pendingVoucherWrites: Int = 0,
    val needsReload: Boolean = false,
    val finalizationUncertain: Boolean = false,
    internal val quantityEdits: QuantityEdits? = null,
) {
    // A missing voucher during load/failure must never enable direct dispatch.
    val usesVoucher: Boolean get() = request != null || voucher != null

    internal fun canEditQuantities(context: ActiveShiftContext?): Boolean =
        !isLoading && !needsReload && !isFinalizing && voucher?.status == ShiftVoucherStatus.OPEN &&
            request != null && request.matchesContext(context) && request.matches(voucher)
}

data class HistoryFeedState(
    val generation: Long = 0,
    val lists: List<ShiftList> = emptyList(),
    val movements: List<StockMovementRecord> = emptyList(),
    val loadingShifts: Boolean = false,
    val loadingMovements: Boolean = false,
    val shiftsFailed: Boolean = false,
    val movementsFailed: Boolean = false,
    val hasMore: Boolean = false,
)

data class PilotUiState(
    val auth: AuthState = AuthState.LoggedOut,
    val isDemoMode: Boolean = false,
    val errorMessage: String? = null,
    val successMessage: String? = null,
    val isBranchSwitching: Boolean = false,
    val catalog: List<CatalogItem> = emptyList(),
    val isCatalogLoading: Boolean = false,
    val catalogError: String? = null,
    val supervisorDraft: SupervisorDraftState = SupervisorDraftState(),
    val shiftVoucher: ShiftVoucherUiState = ShiftVoucherUiState(),
    val manager: ManagerDashboardState = ManagerDashboardState(),
    val admin: AdminInventoryState = AdminInventoryState(),
    val openInDispatchMode: Boolean = false,
    internal val catalogGeneration: Long = 0,
    internal val summaryGeneration: Long = 0,
    val historyByBranch: Map<String, HistoryFeedState> = emptyMap(),
)
