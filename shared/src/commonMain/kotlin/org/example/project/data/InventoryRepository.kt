package org.example.project.data

import kotlinx.coroutines.flow.Flow

import org.example.project.domain.model.*
import org.example.project.domain.util.StockAdjustment

import org.example.project.domain.model.CatalogImportRow
import org.example.project.domain.model.CatalogItem
import org.example.project.domain.model.CatalogItemDraft
import org.example.project.domain.model.DispatchDraftLine
import org.example.project.domain.model.MovementType
import org.example.project.domain.model.ReorderSummaryItem
import org.example.project.domain.model.ShiftDispatchRecord
import org.example.project.domain.model.UserProfile
import org.example.project.domain.model.UserSession

internal class UncertainFinalization(cause: Throwable) : Exception("Voucher status requires reconciliation", cause)
internal class LocalSignOutFailure(cause: Throwable) : Exception("Local session cleanup failed", cause)

interface InventoryRepository {

    suspend fun signIn(email: String, password: String): Result<UserSession>

    suspend fun signOut(): Result<Unit>

    suspend fun updatePassword(newPassword: String): Result<Unit>

    /** Emits when an authenticated session ends unexpectedly (not via [signOut]). */
    fun observeSessionExpired(): Flow<Unit>

    suspend fun cachedUserId(): String?

    suspend fun currentSession(): Result<UserSession?>

    suspend fun currentUserProfile(): Result<UserProfile?> = currentSession().map { it?.profile }

    suspend fun setActiveBranch(branchId: String): Result<UserSession>

    suspend fun getCatalogWithPresets(): Result<List<CatalogItem>>

    suspend fun getAdminCatalog(): Result<List<CatalogItem>>

    suspend fun addUnitPreset(itemId: String, label: String, multiplierToBase: Double): Result<UnitPreset>

    suspend fun updateUnitPreset(
        itemId: String,
        presetId: String,
        label: String,
        multiplierToBase: Double,
        sortOrder: Int? = null,
    ): Result<UnitPreset>

    suspend fun deleteUnitPreset(itemId: String, presetId: String): Result<Unit>

    suspend fun saveCatalogItem(draft: CatalogItemDraft): Result<CatalogItem>

    suspend fun setCatalogItemActive(itemId: String, isActive: Boolean): Result<Unit>

    suspend fun importCatalogItems(rows: List<CatalogImportRow>): Result<Int>

    suspend fun supervisors(branch: String): Result<List<ShiftSupervisor>>
    suspend fun addSupervisor(branch: String, name: String): Result<Unit>
    suspend fun deactivateSupervisor(branch: String, id: String): Result<Unit>
    suspend fun shiftLists(branch: String, beforeDate: String? = null, limit: Int = Int.MAX_VALUE): Result<List<ShiftList>>
    suspend fun shiftItems(list: ShiftList): Result<List<ShiftItem>>
    suspend fun shiftItemsInRange(branch: String, fromDateIso: String, toDateIso: String): Result<List<ShiftItem>>

    suspend fun submitShiftDispatch(
        shiftLabel: String,
        note: String?,
        lines: List<DispatchDraftLine>,
        context: ActiveShiftContext? = null,
        requestId: String? = null,
    ): Result<String>

    suspend fun getReorderSummary(): Result<List<ReorderSummaryItem>>

    suspend fun getItemOutflowReport(itemId: String, days: Int = 14): Result<ItemOutflowReport>

    suspend fun getRecentDispatches(limit: Int = 50): Result<List<ShiftDispatchRecord>>

    suspend fun recordManagerAdjustments(
        branchId: String,
        type: MovementType,
        adjustments: List<StockAdjustment>,
    ): Result<Unit>

    suspend fun recordManagerAdjustment(
        itemId: String,
        deltaBase: Double,
        type: MovementType,
        note: String?,
    ): Result<String>

    suspend fun getOrCreateOpenShiftVoucher(
        branchId: String,
        shiftDateIso: String,
        shiftType: ShiftSlot,
        note: String? = null,
    ): Result<ShiftVoucher>

    suspend fun upsertVoucherItem(
        voucherId: String,
        itemId: String,
        qtyBase: Double,
        note: String? = null,
    ): Result<ShiftVoucherItem>

    suspend fun removeVoucherItem(
        voucherId: String,
        itemId: String,
    ): Result<Unit>

    /** Read either OPEN or FINALIZED without creating a voucher or posting movements. */
    suspend fun getShiftVoucherById(voucherId: String): Result<ShiftVoucher>

    suspend fun finalizeShiftVoucher(voucherId: String): Result<ShiftVoucher>

    suspend fun getMovementHistory(limit: Int = 100): Result<List<StockMovementRecord>> =
        Result.success(emptyList())
}
