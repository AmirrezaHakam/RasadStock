package org.example.project.data

import org.example.project.domain.model.CatalogItem
import org.example.project.domain.model.DispatchDraftLine
import org.example.project.domain.model.MovementType
import org.example.project.domain.model.ReorderSummaryItem
import org.example.project.domain.model.ShiftDispatchRecord
import org.example.project.domain.model.UserProfile

interface InventoryRepository {

    suspend fun signIn(email: String, password: String): Result<UserProfile>

    suspend fun signOut(): Result<Unit>

    suspend fun currentUserProfile(): Result<UserProfile?>

    suspend fun getCatalogWithPresets(): Result<List<CatalogItem>>

    suspend fun submitShiftDispatch(
        shiftLabel: String,
        note: String?,
        lines: List<DispatchDraftLine>,
    ): Result<String>

    suspend fun getReorderSummary(): Result<List<ReorderSummaryItem>>

    suspend fun getRecentDispatches(limit: Int = 50): Result<List<ShiftDispatchRecord>>

    suspend fun recordManagerAdjustment(
        itemId: String,
        deltaBase: Double,
        type: MovementType,
        note: String?,
    ): Result<String>
}
