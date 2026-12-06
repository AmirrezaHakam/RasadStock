@file:OptIn(kotlin.uuid.ExperimentalUuidApi::class)

package org.example.project.data

import kotlin.uuid.Uuid
import org.example.project.domain.model.CatalogItem
import org.example.project.domain.model.DispatchDraftLine
import org.example.project.domain.model.MovementType
import org.example.project.domain.model.ReorderSummaryItem
import org.example.project.domain.model.ShiftDispatchRecord
import org.example.project.domain.model.StockMovementRecord
import org.example.project.domain.model.StockStatus
import org.example.project.domain.model.UnitPreset
import org.example.project.domain.model.UserProfile
import org.example.project.domain.model.UserRole

class FakeInventoryRepository(
    seedItems: List<CatalogItem> = defaultCatalog(),
    initialUser: UserProfile? = DEFAULT_STAFF,
    private val nowIso: () -> String = { "2026-03-20T08:30:00Z" },
) : InventoryRepository {

    private val items = seedItems.toMutableList()
    private val movements = mutableListOf<StockMovementRecord>()
    private val dispatches = mutableListOf<ShiftDispatchRecord>()
    private var currentUser: UserProfile? = initialUser

    override suspend fun signIn(email: String, password: String): Result<UserProfile> = runCatching {
        require(email.isNotBlank()) { "Email must not be blank" }
        require(password.isNotBlank()) { "Password must not be blank" }
        val role = if (email.contains("manager")) UserRole.MANAGER else UserRole.STAFF
        UserProfile(
            id = "user-${role.name.lowercase()}",
            fullName = if (role == UserRole.MANAGER) "مدیر انبار" else "انباردار شیفت",
            role = role,
        ).also { currentUser = it }
    }

    override suspend fun signOut(): Result<Unit> = runCatching {
        currentUser = null
    }

    override suspend fun currentUserProfile(): Result<UserProfile?> = runCatching {
        currentUser
    }

    override suspend fun getCatalogWithPresets(): Result<List<CatalogItem>> = runCatching {
        items.sortedBy { it.name }
    }

    override suspend fun submitShiftDispatch(
        shiftLabel: String,
        note: String?,
        lines: List<DispatchDraftLine>,
    ): Result<String> = runCatching {
        val user = currentUser ?: error("Authentication required")
        require(shiftLabel.isNotBlank()) { "Shift label must not be blank" }
        require(lines.isNotEmpty()) { "A dispatch needs at least one line" }
        lines.forEach { line ->
            require(line.quantityBase > 0.0) { "Quantity must be positive for item ${line.itemId}" }
        }

        val dispatchId = Uuid.random().toString()
        val submittedAt = nowIso()
        val movementRecords = lines.map { line ->
            StockMovementRecord(
                id = Uuid.random().toString(),
                itemId = line.itemId,
                itemName = line.itemName,
                dispatchId = dispatchId,
                deltaBase = -line.quantityBase,
                movementType = MovementType.WITHDRAWAL,
                reportedBy = user.id,
                note = line.displaySummary,
                createdAtIso = submittedAt,
            )
        }
        movements += movementRecords
        dispatches += ShiftDispatchRecord(
            id = dispatchId,
            shiftLabel = shiftLabel,
            submittedBy = user.id,
            submittedByName = user.fullName,
            note = note,
            submittedAtIso = submittedAt,
            lines = movementRecords,
        )
        dispatchId
    }

    override suspend fun getReorderSummary(): Result<List<ReorderSummaryItem>> = runCatching {
        items.map { item ->
            val currentStock = movements
                .filter { it.itemId == item.id }
                .sumOf { it.deltaBase }
                .let { item.safetyStockBase * 2 + it }
            val avgDailyBurn = movements
                .filter { it.itemId == item.id && it.movementType == MovementType.WITHDRAWAL }
                .sumOf { kotlin.math.abs(it.deltaBase) } / 14.0
            val estDaysRemaining = if (avgDailyBurn > 0) currentStock / avgDailyBurn else null
            val suggested = ((avgDailyBurn * 14.0) + item.safetyStockBase - currentStock).coerceAtLeast(0.0)
            val status = when {
                estDaysRemaining != null && estDaysRemaining < 5 -> StockStatus.CRITICAL
                estDaysRemaining != null && estDaysRemaining <= 10 -> StockStatus.LOW
                else -> StockStatus.HEALTHY
            }
            ReorderSummaryItem(
                itemId = item.id,
                name = item.name,
                category = item.category,
                baseUnit = item.baseUnit,
                safetyStockBase = item.safetyStockBase,
                currentStock = currentStock,
                avgDailyBurn = avgDailyBurn,
                estDaysRemaining = estDaysRemaining,
                suggestedBiweeklyOrder = suggested,
                stockStatus = status,
            )
        }
    }

    override suspend fun getRecentDispatches(limit: Int): Result<List<ShiftDispatchRecord>> = runCatching {
        dispatches.sortedByDescending { it.submittedAtIso.orEmpty() }.take(limit)
    }

    override suspend fun recordManagerAdjustment(
        itemId: String,
        deltaBase: Double,
        type: MovementType,
        note: String?,
    ): Result<String> = runCatching {
        val user = currentUser ?: error("Authentication required")
        require(type != MovementType.WITHDRAWAL) { "Use submitShiftDispatch for withdrawals" }
        require(deltaBase != 0.0) { "Adjustment must not be zero" }
        if (type == MovementType.RESTOCK) require(deltaBase > 0.0) { "Restock adjustment must be positive" }
        require(items.any { it.id == itemId }) { "Unknown item: $itemId" }

        val movementId = Uuid.random().toString()
        val itemName = items.first { it.id == itemId }.name
        movements += StockMovementRecord(
            id = movementId,
            itemId = itemId,
            itemName = itemName,
            dispatchId = null,
            deltaBase = deltaBase,
            movementType = type,
            reportedBy = user.id,
            note = note,
            createdAtIso = nowIso(),
        )
        movementId
    }

    companion object {
        val DEFAULT_STAFF = UserProfile(id = "staff-1", fullName = "انباردار شیفت", role = UserRole.STAFF)
        val DEFAULT_MANAGER = UserProfile(id = "manager-1", fullName = "مدیر انبار", role = UserRole.MANAGER)

        fun defaultCatalog(): List<CatalogItem> = listOf(
            CatalogItem(
                id = "item-milk",
                name = "شیر پرچرب",
                category = "لبنیات",
                baseUnit = "میلی‌لیتر",
                safetyStockBase = 5000.0,
                presets = listOf(
                    UnitPreset("p-milk-1", "item-milk", "۱ بطری (۱ لیتر)", 1000.0, 1),
                    UnitPreset("p-milk-2", "item-milk", "۱ کارتن (۶ عدد)", 6000.0, 2),
                ),
            ),
            CatalogItem(
                id = "item-beans",
                name = "دانه قهوه",
                category = "قهوه",
                baseUnit = "گرم",
                safetyStockBase = 2000.0,
                presets = listOf(
                    UnitPreset("p-beans-1", "item-beans", "۱ بسته (۱ کیلو)", 1000.0, 1),
                    UnitPreset("p-beans-2", "item-beans", "نصف بسته", 500.0, 2),
                ),
            ),
            CatalogItem(
                id = "item-cup",
                name = "لیوان یکبار مصرف",
                category = "بسته‌بندی",
                baseUnit = "عدد",
                safetyStockBase = 100.0,
                presets = listOf(
                    UnitPreset("p-cup-1", "item-cup", "۱ بسته (۵۰ عدد)", 50.0, 1),
                ),
            ),
        )
    }
}
