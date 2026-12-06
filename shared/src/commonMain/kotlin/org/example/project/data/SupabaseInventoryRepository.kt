@file:OptIn(kotlin.time.ExperimentalTime::class, kotlin.uuid.ExperimentalUuidApi::class)

package org.example.project.data

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.query.Order
import kotlin.time.Clock
import kotlin.uuid.Uuid
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import org.example.project.domain.model.CatalogItem
import org.example.project.domain.model.DispatchDraftLine
import org.example.project.domain.model.MovementType
import org.example.project.domain.model.ReorderSummaryItem
import org.example.project.domain.model.ShiftDispatchRecord
import org.example.project.domain.model.StockMovementRecord
import org.example.project.domain.model.UnitPreset
import org.example.project.domain.model.UserProfile

class SupabaseInventoryRepository(
    private val client: SupabaseClient,
) : InventoryRepository {

    override suspend fun signIn(email: String, password: String): Result<UserProfile> = runCatching {
        client.auth.signInWith(Email) {
            this.email = email
            this.password = password
        }
        currentUserProfile().getOrThrow() ?: error("Signed in but profile was not found")
    }

    override suspend fun signOut(): Result<Unit> = runCatching {
        client.auth.signOut()
    }

    override suspend fun currentUserProfile(): Result<UserProfile?> = runCatching {
        val user = client.auth.currentUserOrNull() ?: return@runCatching null
        client.from(TABLE_PROFILES).select {
            filter { eq("id", user.id) }
            limit(1)
        }.decodeList<UserProfile>().firstOrNull()
    }

    override suspend fun getCatalogWithPresets(): Result<List<CatalogItem>> = runCatching {
        val items = client.from(TABLE_ITEMS).select {
            filter { eq("is_active", true) }
            order("name", Order.ASCENDING)
        }.decodeList<CatalogItemRow>()
        val presets = client.from(TABLE_ITEM_UNIT_PRESETS).select {
            order("sort_order", Order.ASCENDING)
        }.decodeList<UnitPreset>()
        val presetsByItem = presets.groupBy { it.itemId }
        items.map { it.toDomain(presetsByItem[it.id].orEmpty()) }
    }

    override suspend fun submitShiftDispatch(
        shiftLabel: String,
        note: String?,
        lines: List<DispatchDraftLine>,
    ): Result<String> = runCatching {
        require(shiftLabel.isNotBlank()) { "Shift label must not be blank" }
        require(lines.isNotEmpty()) { "A dispatch needs at least one line" }
        lines.forEach { line ->
            require(line.quantityBase > 0.0) { "Quantity must be positive for item ${line.itemId}" }
        }

        val userId = requireCurrentUserId()
        val dispatchId = Uuid.random().toString()

        client.from(TABLE_SHIFT_DISPATCHES).insert(
            ShiftDispatchInsert(
                id = dispatchId,
                shiftLabel = shiftLabel,
                submittedBy = userId,
                note = note,
            ),
        )

        val movements = lines.map { line ->
            StockMovementInsert(
                id = Uuid.random().toString(),
                itemId = line.itemId,
                dispatchId = dispatchId,
                deltaBase = -line.quantityBase,
                movementType = MovementType.WITHDRAWAL,
                reportedBy = userId,
                note = line.displaySummary.takeIf { it.isNotBlank() },
            )
        }
        client.from(TABLE_STOCK_MOVEMENTS).insert(movements)
        dispatchId
    }

    override suspend fun getReorderSummary(): Result<List<ReorderSummaryItem>> = runCatching {
        client.from(TABLE_REORDER_SUMMARY).select {
            order("est_days_remaining", Order.ASCENDING)
        }.decodeList()
    }

    override suspend fun getRecentDispatches(limit: Int): Result<List<ShiftDispatchRecord>> = runCatching {
        val dispatches = client.from(TABLE_SHIFT_DISPATCHES).select {
            order("submitted_at", Order.DESCENDING)
            this.limit(limit.toLong())
        }.decodeList<ShiftDispatchRow>()
        if (dispatches.isEmpty()) return@runCatching emptyList()

        val dispatchIds = dispatches.map { it.id }
        val movements = client.from(TABLE_STOCK_MOVEMENTS).select {
            filter { isIn("dispatch_id", dispatchIds) }
            order("created_at", Order.DESCENDING)
        }.decodeList<MovementRow>()

        val itemIds = movements.map { it.itemId }.distinct()
        val itemNames = if (itemIds.isEmpty()) {
            emptyMap()
        } else {
            client.from(TABLE_ITEMS).select {
                filter { isIn("id", itemIds) }
            }.decodeList<ItemNameRow>().associate { it.id to it.name }
        }

        val userIds = (dispatches.map { it.submittedBy } + movements.map { it.reportedBy }).distinct()
        val userNames = if (userIds.isEmpty()) {
            emptyMap()
        } else {
            client.from(TABLE_PROFILES).select {
                filter { isIn("id", userIds) }
            }.decodeList<ProfileNameRow>().associate { it.id to it.fullName }
        }

        val movementRecords = movements.map { row ->
            StockMovementRecord(
                id = row.id,
                itemId = row.itemId,
                itemName = itemNames[row.itemId].orEmpty(),
                dispatchId = row.dispatchId,
                deltaBase = row.deltaBase,
                movementType = row.movementType,
                reportedBy = row.reportedBy,
                note = row.note,
                createdAtIso = row.createdAt,
            )
        }
        val movementsByDispatch = movementRecords.groupBy { it.dispatchId }

        dispatches.map { row ->
            ShiftDispatchRecord(
                id = row.id,
                shiftLabel = row.shiftLabel,
                submittedBy = row.submittedBy,
                submittedByName = userNames[row.submittedBy].orEmpty(),
                note = row.note,
                submittedAtIso = row.submittedAt,
                lines = movementsByDispatch[row.id].orEmpty(),
            )
        }
    }

    override suspend fun recordManagerAdjustment(
        itemId: String,
        deltaBase: Double,
        type: MovementType,
        note: String?,
    ): Result<String> = runCatching {
        require(type != MovementType.WITHDRAWAL) { "Use submitShiftDispatch for withdrawals" }
        require(deltaBase != 0.0) { "Adjustment must not be zero" }
        if (type == MovementType.RESTOCK) {
            require(deltaBase > 0.0) { "Restock adjustment must be positive" }
        }

        val userId = requireCurrentUserId()
        val movementId = Uuid.random().toString()
        client.from(TABLE_STOCK_MOVEMENTS).insert(
            StockMovementInsert(
                id = movementId,
                itemId = itemId,
                dispatchId = null,
                deltaBase = deltaBase,
                movementType = type,
                reportedBy = userId,
                note = note,
            ),
        )
        movementId
    }

    private fun requireCurrentUserId(): String =
        client.auth.currentUserOrNull()?.id ?: error("Authentication required")

    private companion object {
        const val TABLE_PROFILES = "profiles"
        const val TABLE_ITEMS = "items"
        const val TABLE_ITEM_UNIT_PRESETS = "item_unit_presets"
        const val TABLE_REORDER_SUMMARY = "v_reorder_summary"
        const val TABLE_STOCK_MOVEMENTS = "stock_movements"
        const val TABLE_SHIFT_DISPATCHES = "shift_dispatches"
    }
}

@Serializable
private data class CatalogItemRow(
    val id: String,
    val name: String,
    val category: String,
    @SerialName("base_unit") val baseUnit: String,
    @SerialName("safety_stock_base") val safetyStockBase: Double = 0.0,
) {
    fun toDomain(presets: List<UnitPreset>): CatalogItem = CatalogItem(
        id = id,
        name = name,
        category = category,
        baseUnit = baseUnit,
        safetyStockBase = safetyStockBase,
        presets = presets,
    )
}

@Serializable
private data class ShiftDispatchInsert(
    val id: String,
    @SerialName("shift_label") val shiftLabel: String,
    @SerialName("submitted_by") val submittedBy: String,
    val note: String? = null,
)

@Serializable
private data class StockMovementInsert(
    val id: String,
    @SerialName("item_id") val itemId: String,
    @SerialName("dispatch_id") val dispatchId: String? = null,
    @SerialName("delta_base") val deltaBase: Double,
    @SerialName("movement_type") val movementType: MovementType,
    @SerialName("reported_by") val reportedBy: String,
    val note: String? = null,
)

@Serializable
private data class ShiftDispatchRow(
    val id: String,
    @SerialName("shift_label") val shiftLabel: String,
    @SerialName("submitted_by") val submittedBy: String,
    val note: String? = null,
    @SerialName("submitted_at") val submittedAt: String? = null,
)

@Serializable
private data class MovementRow(
    val id: String,
    @SerialName("item_id") val itemId: String,
    @SerialName("dispatch_id") val dispatchId: String? = null,
    @SerialName("delta_base") val deltaBase: Double,
    @SerialName("movement_type") val movementType: MovementType,
    @SerialName("reported_by") val reportedBy: String,
    val note: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
)

@Serializable
private data class ItemNameRow(val id: String, val name: String)

@Serializable
private data class ProfileNameRow(val id: String, @SerialName("full_name") val fullName: String)
