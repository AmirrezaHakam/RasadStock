@file:OptIn(kotlin.time.ExperimentalTime::class, kotlin.uuid.ExperimentalUuidApi::class)

package org.example.project.data

import org.example.project.domain.model.*
import org.example.project.domain.util.StockAdjustment
import org.example.project.domain.util.UnitPresetValidationResult
import org.example.project.domain.util.validateUnitPresetValues

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.status.SessionStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.TimeSource
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.flow.flow
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.exception.PostgrestRestException
import kotlinx.serialization.json.*
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.query.Order
import io.github.jan.supabase.postgrest.query.Columns
import org.example.project.domain.util.localShiftTime
import org.example.project.domain.util.finalizedShiftCard
import org.example.project.domain.util.shiftTotals
import kotlin.time.Duration.Companion.days
import kotlin.time.Clock
import kotlin.concurrent.Volatile
import kotlin.uuid.Uuid
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import org.example.project.domain.model.Branch
import org.example.project.domain.model.BranchMembership
import org.example.project.domain.model.BranchRole
import org.example.project.domain.model.CatalogImportRow
import org.example.project.domain.model.CatalogItem
import org.example.project.domain.model.CatalogItemDraft
import org.example.project.domain.model.DispatchDraftLine
import org.example.project.domain.model.MovementType
import org.example.project.domain.model.ReorderSummaryItem
import org.example.project.domain.model.ShiftDispatchRecord
import org.example.project.domain.model.StockMovementRecord
import org.example.project.domain.model.UnitPreset
import org.example.project.domain.model.UserProfile
import org.example.project.domain.model.UserRole
import org.example.project.domain.model.UserSession

class SupabaseInventoryRepository(
    private val client: SupabaseClient,
) : InventoryRepository {

    private class ValidatedSession(val auth: SessionStatus.Authenticated, val session: UserSession) {
        val validatedAt = TimeSource.Monotonic.markNow()
    }

    private val sessionMutex = Mutex()
    @Volatile private var validated: ValidatedSession? = null
    @Volatile private var activeBranchId: String? = null
    @Volatile private var explicitSignOut = false

    override suspend fun signIn(email: String, password: String): Result<UserSession> = runCatching {
        validated = null
        activeBranchId = null
        explicitSignOut = false
        client.auth.signInWith(Email) {
            this.email = email
            this.password = password
        }
        sessionContext(refresh = true) ?: error("Signed in but profile was not found")
    }

    override fun observeSessionExpired(): Flow<Unit> = flow {
        var wasAuthenticated = false
        client.auth.sessionStatus.collect { status ->
            if (client.auth.sessionStatus.value !== status) return@collect
            if (validated?.auth !== status) validated = null
            when (status) {
                is SessionStatus.Authenticated -> wasAuthenticated = true
                is SessionStatus.NotAuthenticated -> {
                    activeBranchId = null
                    // SDK 3.9 also sets isSignOut when a rejected refresh clears the session.
                    if (wasAuthenticated && !explicitSignOut && client.auth.sessionStatus.value == status) emit(Unit)
                    wasAuthenticated = false
                }
                SessionStatus.Initializing, is SessionStatus.RefreshFailure -> Unit
            }
        }
    }

    override suspend fun signOut(): Result<Unit> = runCatching {
        explicitSignOut = true
        validated = null
        activeBranchId = null
        try {
            client.auth.signOut()
        } catch (remote: Throwable) {
            // Auth 3.9 clears on success but transport failures can skip SDK cleanup.
            withContext(NonCancellable) {
                try {
                    client.auth.clearSession()
                } catch (local: Throwable) {
                    throw LocalSignOutFailure(local)
                }
            }
            throw remote
        }
    }

    override suspend fun updatePassword(newPassword: String): Result<Unit> {
        return try {
            client.auth.updateUser {
                password = newPassword
            }
            Result.success(Unit)
        } catch (e: Throwable) {
            val raw = e.message?.lowercase().orEmpty()
            val message = when {
                "401" in raw || "jwt" in raw || "session" in raw || "unauthorized" in raw ->
                    "نشست کاربری شما منقضی شده است. لطفاً دوباره وارد شوید."
                "same password" in raw || "different from the old" in raw ->
                    "رمز عبور جدید باید با رمز قبلی متفاوت باشد."
                "weak" in raw || "at least" in raw || "length" in raw ->
                    "رمز عبور باید حداقل ۸ کاراکتر و امن‌تر باشد."
                "network" in raw || "timeout" in raw || "connect" in raw || "socket" in raw ->
                    "ارتباط با سرور برقرار نشد. اتصال اینترنت را بررسی کنید."
                else -> "تغییر رمز عبور ناموفق بود. لطفاً دوباره تلاش کنید."
            }
            Result.failure(Exception(message, e))
        }
    }

    override suspend fun cachedUserId(): String? {
        client.auth.awaitInitialization()
        if (explicitSignOut) return null
        return client.auth.currentUserOrNull()?.id
    }

    override suspend fun currentSession(): Result<UserSession?> = runCatching {
        sessionContext(refresh = true)
    }

    private suspend fun sessionContext(refresh: Boolean = false, target: String? = null): UserSession? = sessionMutex.withLock {
        client.auth.awaitInitialization()
        val status = client.auth.sessionStatus.value
        if (explicitSignOut || status !is SessionStatus.Authenticated) validated = null
        check(status !is SessionStatus.RefreshFailure) {
            "تمدید نشست در حال انجام است. پس از برقراری ارتباط دوباره تلاش کنید."
        }
        if (explicitSignOut || status !is SessionStatus.Authenticated) return@withLock null
        if (status.session.expiresAt <= Clock.System.now()) {
            validated = null
            error("نشست کاربری منقضی شده است. دوباره وارد شوید.")
        }
        val cached = validated
        // Token/role changes replace the SDK status. Bound server-side membership staleness too.
        if (!refresh && target == null && cached?.auth === status &&
            cached.session.activeBranchId == activeBranchId && cached.validatedAt.elapsedNow() < 1.minutes
        ) return@withLock cached.session
        validated = null
        val previous = activeBranchId
        val session = buildSession(target ?: previous) ?: return@withLock null
        check(!explicitSignOut && client.auth.sessionStatus.value === status) { "نشست تغییر کرده است." }
        if (!refresh && target == null && previous != null) {
            check(session.activeBranchId == previous) { "دسترسی به شعبه تغییر کرده است. دوباره وارد شوید." }
        }
        if (target != null) {
            require(session.canAccessBranch(target)) { "دسترسی به این شعبه مجاز نیست." }
            require(session.activeBranchId == target && session.activeBranch != null) { "شعبه انتخاب‌شده در دسترس نیست." }
        }
        activeBranchId = session.activeBranchId
        validated = ValidatedSession(status, session)
        session
    }

    override suspend fun setActiveBranch(branchId: String): Result<UserSession> = runCatching {
        sessionContext(target = branchId)
            ?: error("Authentication required")
    }

    override suspend fun getCatalogWithPresets(): Result<List<CatalogItem>> = runCatching {
        val branchId = requireBranchId()
        val items = fetchCatalogRows(branchId, activeOnly = true)
        val presetsByItem = loadPresets(items.map { it.id })
        items.map { it.toDomain(presetsByItem[it.id].orEmpty()) }
    }

    override suspend fun getAdminCatalog(): Result<List<CatalogItem>> = runCatching {
        val branchId = requireBranchId()
        val items = fetchCatalogRows(branchId, activeOnly = false)
        val presetsByItem = loadPresets(items.map { it.id })
        items.map { it.toDomain(presetsByItem[it.id].orEmpty()) }
    }

    override suspend fun addUnitPreset(
        itemId: String,
        label: String,
        multiplierToBase: Double,
    ): Result<UnitPreset> = runCatching {
        requirePresetItem(itemId)
        val existing = loadPresets(listOf(itemId))[itemId].orEmpty()
        val validated = when (
            val result = validateUnitPresetValues(
                rawLabel = label,
                multiplierToBase = multiplierToBase,
                existingPresets = existing,
            )
        ) {
            is UnitPresetValidationResult.Valid -> result.input
            is UnitPresetValidationResult.Invalid -> throw IllegalArgumentException(result.message)
        }
        val preset = UnitPreset(
            id = Uuid.random().toString(),
            itemId = itemId,
            label = validated.label,
            multiplierToBase = validated.multiplierToBase,
            sortOrder = validated.sortOrder,
        )
        client.from(TABLE_ITEM_UNIT_PRESETS).insert(preset)
        preset
    }

    override suspend fun updateUnitPreset(
        itemId: String,
        presetId: String,
        label: String,
        multiplierToBase: Double,
        sortOrder: Int?,
    ): Result<UnitPreset> = runCatching {
        requirePresetItem(itemId)
        val existing = loadPresets(listOf(itemId))[itemId].orEmpty()
        val target = existing.firstOrNull { it.id == presetId }
            ?: throw IllegalArgumentException("پریست مورد نظر پیدا نشد.")
        val validated = when (
            val result = validateUnitPresetValues(
                rawLabel = label,
                multiplierToBase = multiplierToBase,
                existingPresets = existing,
                excludePresetId = presetId,
                sortOrder = sortOrder,
            )
        ) {
            is UnitPresetValidationResult.Valid -> result.input
            is UnitPresetValidationResult.Invalid -> throw IllegalArgumentException(result.message)
        }
        client.from(TABLE_ITEM_UNIT_PRESETS).update({
            set("label", validated.label)
            set("multiplier_to_base", validated.multiplierToBase)
            set("sort_order", validated.sortOrder)
        }) {
            filter {
                eq("item_id", itemId)
                eq("id", presetId)
            }
        }
        target.copy(
            label = validated.label,
            multiplierToBase = validated.multiplierToBase,
            sortOrder = validated.sortOrder,
        )
    }

    override suspend fun deleteUnitPreset(itemId: String, presetId: String): Result<Unit> = runCatching {
        requirePresetItem(itemId)
        client.from(TABLE_ITEM_UNIT_PRESETS).delete {
            filter {
                eq("item_id", itemId)
                eq("id", presetId)
            }
        }
    }

    private suspend fun requirePresetItem(itemId: String) {
        val branchId = requireAdminSession().activeBranchId ?: error("شعبه فعال انتخاب نشده است.")
        val item = client.from(TABLE_ITEMS).select(Columns.list("id,name")) {
            filter {
                eq("branch_id", branchId)
                eq("id", itemId)
            }
        }.decodeList<ItemNameRow>().firstOrNull()
        require(item != null) { "کالای مورد نظر در این شعبه پیدا نشد." }
    }

    override suspend fun saveCatalogItem(draft: CatalogItemDraft): Result<CatalogItem> = runCatching {
        val session = requireAdminSession()
        val branchId = session.activeBranchId ?: error("شعبه فعال انتخاب نشده است.")
        val sku = draft.sku.trim()
        val name = draft.nameFa.trim()
        val unit = draft.unit.trim()
        val category = draft.category.trim().ifBlank { "عمومی" }
        require(sku.isNotEmpty()) { "کد کالا الزامی است." }
        require(name.isNotEmpty()) { "نام کالا الزامی است." }
        require(unit.isNotEmpty()) { "واحد کالا الزامی است." }
        require(draft.minStock >= 0.0 && !draft.minStock.isNaN() && !draft.minStock.isInfinite()) {
            "حداقل موجودی معتبر نیست."
        }

        val rows = fetchCatalogRows(branchId, activeOnly = false)
        val duplicate = rows.filter { it.id != draft.id }
        require(duplicate.none { it.sku?.trim().equals(sku, ignoreCase = true) }) {
            "کد کالا «$sku» قبلاً در این شعبه ثبت شده است."
        }
        require(duplicate.none { it.name.trim().equals(name, ignoreCase = true) }) {
            "نام کالا «$name» قبلاً در این شعبه ثبت شده است."
        }

        val nowIso = Clock.System.now().toString()
        val itemId = draft.id
        if (itemId == null) {
            val newId = Uuid.random().toString()
            client.from(TABLE_ITEMS).insert(
                CatalogItemInsert(
                    id = newId,
                    branchId = branchId,
                    sku = sku,
                    name = name,
                    category = category,
                    baseUnit = unit,
                    safetyStockBase = draft.minStock,
                    isActive = draft.isActive,
                ),
            )
            CatalogItem(
                id = newId,
                name = name,
                category = category,
                baseUnit = unit,
                safetyStockBase = draft.minStock,
                sku = sku,
                branchId = branchId,
                isActive = draft.isActive,
            )
        } else {
            val existing = rows.firstOrNull { it.id == itemId }
                ?: error("کالای مورد نظر در این شعبه پیدا نشد.")
            client.from(TABLE_ITEMS).update(
                {
                    set("sku", sku)
                    set("name", name)
                    set("category", category)
                    set("base_unit", unit)
                    set("safety_stock_base", draft.minStock)
                    set("is_active", draft.isActive)
                    set("updated_at", nowIso)
                },
            ) {
                filter { eq("id", itemId) }
            }
            CatalogItem(
                id = existing.id,
                name = name,
                category = category,
                baseUnit = unit,
                safetyStockBase = draft.minStock,
                sku = sku,
                branchId = branchId,
                isActive = draft.isActive,
            )
        }
    }

    override suspend fun setCatalogItemActive(itemId: String, isActive: Boolean): Result<Unit> = runCatching {
        val session = requireAdminSession()
        val branchId = session.activeBranchId ?: error("شعبه فعال انتخاب نشده است.")
        client.from(TABLE_ITEMS).update(
            {
                set("is_active", isActive)
                set("updated_at", Clock.System.now().toString())
            },
        ) {
            filter {
                eq("id", itemId)
                eq("branch_id", branchId)
            }
        }
    }

    override suspend fun importCatalogItems(rows: List<CatalogImportRow>): Result<Int> = runCatching {
        val session = requireAdminSession()
        val branchId = session.activeBranchId ?: error("شعبه فعال انتخاب نشده است.")
        if (rows.isEmpty()) return@runCatching 0

        val existing = fetchCatalogRows(branchId, activeOnly = false)
        val byId = existing.associateBy { it.id }
        val bySku = existing
            .mapNotNull { row -> row.sku?.trim()?.takeIf { it.isNotEmpty() }?.lowercase()?.let { it to row } }
            .toMap()
        val byName = existing.associateBy { it.name.trim().lowercase() }

        val payload = rows.map { row ->
            val matched = row.existingItemId?.let(byId::get)
                ?: bySku[row.sku.trim().lowercase()]
                ?: byName[row.nameFa.trim().lowercase()]
            CatalogItemUpsert(
                id = matched?.id ?: Uuid.random().toString(),
                branchId = branchId,
                sku = row.sku.trim(),
                name = row.nameFa.trim(),
                category = row.category.trim().ifBlank { "عمومی" },
                baseUnit = row.unit.trim(),
                safetyStockBase = row.minStock,
                isActive = row.isActive,
            )
        }

        client.from(TABLE_ITEMS).upsert(payload) {
            onConflict = "id"
        }
        payload.size
    }

    override suspend fun submitShiftDispatch(
        shiftLabel: String,
        note: String?,
        lines: List<DispatchDraftLine>,
        context: ActiveShiftContext?,
        requestId: String?,
    ): Result<String> = runCatching {
        require(shiftLabel.isNotBlank()) { "Shift label must not be blank" }
        require(lines.isNotEmpty()) { "A dispatch needs at least one line" }
        lines.forEach { line ->
            require(line.quantityBase > 0.0) { "Quantity must be positive for item ${line.itemId}" }
        }

        requireNotNull(context) { "برای ثبت حواله ابتدا شیفت را تأیید کنید." }
        val id = requireNotNull(requestId) { "شناسه ثبت حواله در دسترس نیست." }
        val session = currentSession().getOrThrow() ?: error("Authentication required")
        val branchId = session.activeBranchId ?: error("شعبه فعال انتخاب نشده است.")
        require(context.branchId == branchId)
        client.postgrest.rpc("submit_shift_batch", buildJsonObject {
            put("p_id", id)
            put("p_branch", branchId)
            put("p_date", context.shiftDateIso)
            put("p_slot", context.shiftSlot.name)
            put("p_is_delayed", context.isDelayed)
            put("p_supervisor", context.supervisorId?.let { JsonPrimitive(it) } ?: JsonNull)
            put("p_supervisor_name", context.supervisorName.trim())
            put("p_note", note)
            putJsonArray("p_lines") {
                lines.forEach { line ->
                    add(buildJsonObject {
                        put("id", Uuid.random().toString())
                        put("item_id", line.itemId)
                        put("quantity", line.quantityBase)
                        put("note", line.displaySummary)
                    })
                }
            }
        })
        id
    }

    override suspend fun getReorderSummary(): Result<List<ReorderSummaryItem>> = runCatching {
        val branchId = requireBranchId()
        readPages { first, last ->
            client.from(TABLE_REORDER_SUMMARY).select {
                filter { eq("branch_id", branchId) }
                order("est_days_remaining", Order.ASCENDING)
                order("item_id", Order.ASCENDING)
                range(first, last)
            }.decodeList<ReorderSummaryItem>()
        }
    }

    override suspend fun getItemOutflowReport(itemId: String, days: Int): Result<ItemOutflowReport> = runCatching {
        require(days > 0)
        val branch = requireBranchId()
        val now = Clock.System.now()
        val cutoff = now - (days.toLong() + 7).days
        val rows = mutableListOf<OutflowMovement>()
        val pageSize = 500L
        do {
            val offset = rows.size.toLong()
            val page = client.from(TABLE_STOCK_MOVEMENTS).select(Columns.list("dispatch_id,created_at,delta_base")) {
                filter {
                    eq("branch_id", branch)
                    eq("item_id", itemId)
                    eq("movement_type", "WITHDRAWAL")
                    gte("created_at", cutoff.toString())
                    lte("created_at", now.toString())
                }
                order("created_at", Order.DESCENDING)
                order("id", Order.DESCENDING)
                range(offset, offset + pageSize - 1)
            }.decodeList<OutflowMovement>()
            rows.addAll(page)
        } while (page.size.toLong() == pageSize)
        val headers = rows.mapNotNull { it.dispatchId }.distinct().chunked(80).flatMap { ids ->
            client.from(TABLE_SHIFT_DISPATCHES).select(Columns.list("id,shift_date,shift_slot,shift_label,submitted_at")) {
                filter {
                    eq("branch_id", branch)
                    isIn("id", ids)
                }
            }.decodeList<OutflowDispatch>()
        }.associateBy { it.id }
        aggregateOutflow(itemId, days, localShiftTime(now).date, rows, headers)
    }

    override suspend fun getRecentDispatches(limit: Int): Result<List<ShiftDispatchRecord>> = runCatching {
        val branchId = requireBranchId()
        val dispatches = client.from(TABLE_SHIFT_DISPATCHES).select {
            filter { eq("branch_id", branchId) }
            order("submitted_at", Order.DESCENDING)
            this.limit(limit.toLong())
        }.decodeList<ShiftDispatchRow>()
        if (dispatches.isEmpty()) return@runCatching emptyList()

        val dispatchIds = dispatches.map { it.id }
        val movements = client.from(TABLE_STOCK_MOVEMENTS).select {
            filter {
                isIn("dispatch_id", dispatchIds)
                eq("branch_id", branchId)
            }
            order("created_at", Order.DESCENDING)
        }.decodeList<MovementRow>()

        val itemIds = movements.map { it.itemId }.distinct()
        val itemNames = itemNames(itemIds)

        val userIds = (dispatches.map { it.submittedBy } + movements.map { it.reportedBy }).distinct()
        val userNames = profileNames(userIds)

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
                branchId = row.branchId,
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
                branchId = row.branchId,
                isDelayed = row.isDelayed,
            )
        }
    }

    override suspend fun recordManagerAdjustment(
        itemId: String,
        deltaBase: Double,
        type: MovementType,
        note: String?,
    ): Result<String> = runCatching {
        val branchId = requireBranchId()
        val movementId = Uuid.random().toString()
        recordManagerAdjustments(branchId, type, listOf(StockAdjustment(movementId, itemId, deltaBase, note))).getOrThrow()
        movementId
    }

    override suspend fun recordManagerAdjustments(
        branchId: String,
        type: MovementType,
        adjustments: List<StockAdjustment>,
    ): Result<Unit> = runCatching {
        require(type == MovementType.AUDIT || type == MovementType.RESTOCK || type == MovementType.OPENING_BALANCE)
        require(adjustments.isNotEmpty() && adjustments.all {
            it.delta.isFinite() && when (type) {
                MovementType.AUDIT -> it.delta != 0.0
                MovementType.RESTOCK -> it.delta > 0.0
                MovementType.OPENING_BALANCE -> it.delta >= 0.0
                MovementType.WITHDRAWAL, MovementType.DISPATCH -> false
            }
        }) { "مقدار تعدیل معتبر نیست." }
        val session = requireAdminSession()
        require(session.activeBranchId == branchId) { "شعبه فعال تغییر کرده است." }
        val payload = adjustments.map {
            StockMovementInsert(
                id = it.id,
                branchId = branchId,
                itemId = it.itemId,
                deltaBase = it.delta,
                movementType = type,
                reportedBy = session.profile.id,
                note = it.note,
            )
        }
        // Retry IDs are immutable. A conflict skips the existing ledger row.
        client.from(TABLE_STOCK_MOVEMENTS).upsert(payload) {
            onConflict = "id"
            ignoreDuplicates = true
        }
    }

    private suspend fun buildSession(preferredBranchId: String?): UserSession? {
        val user = client.auth.currentUserOrNull() ?: return null
        val profile = client.from(TABLE_PROFILES).select {
            filter { eq("id", user.id) }
            limit(1)
        }.decodeList<UserProfile>().firstOrNull() ?: return null

        val memberships = client.from(TABLE_BRANCH_MEMBERSHIPS).select {
            filter { eq("user_id", user.id) }
        }.decodeList<BranchMembership>()

        val branches = client.from(TABLE_BRANCHES).select {
            filter { eq("is_active", true) }
            order("name_fa", Order.ASCENDING)
        }.decodeList<Branch>()

        val isAdmin = profile.role == UserRole.MANAGER || memberships.any { it.role == BranchRole.ADMIN }
        val allowedBranchIds = buildSet {
            addAll(memberships.map { it.branchId })
            profile.branchId?.let(::add)
            if (isAdmin) addAll(branches.map { it.id })
        }
        val resolvedBranchId = sequenceOf(
            preferredBranchId,
            activeBranchId,
            memberships.firstOrNull { it.role == BranchRole.SUPERVISOR }?.branchId,
            profile.branchId,
            branches.firstOrNull()?.id,
        ).filterNotNull().firstOrNull { it in allowedBranchIds }
            ?: branches.firstOrNull()?.id

        if (explicitSignOut || client.auth.currentUserOrNull()?.id != user.id) return null
        return UserSession(
            profile = profile,
            branches = branches,
            memberships = memberships,
            activeBranchId = resolvedBranchId,
        )
    }

    private suspend fun requireBranchId(): String =
        sessionContext()?.activeBranchId
        ?: error("شعبه فعال انتخاب نشده است.")

    private suspend fun requireAdminSession(): UserSession {
        val session = currentSession().getOrThrow() ?: error("Authentication required")
        require(session.isAdmin) { "این عملیات فقط برای مدیر شعبه مجاز است." }
        return session
    }

    private suspend fun <T> readPages(limit: Int = Int.MAX_VALUE, fetch: suspend (Long, Long) -> List<T>): List<T> {
        val rows = mutableListOf<T>()
        while (rows.size < limit) {
            val size = minOf(500, limit - rows.size)
            val first = rows.size.toLong()
            val page = fetch(first, first + size - 1)
            rows += page
            if (page.size < size) break
        }
        return rows
    }

    private suspend fun fetchCatalogRows(branchId: String, activeOnly: Boolean): List<CatalogItemRow> =
        readPages { first, last ->
            client.from(TABLE_ITEMS).select {
                filter {
                    eq("branch_id", branchId)
                    if (activeOnly) eq("is_active", true)
                }
                order("name", Order.ASCENDING)
                order("id", Order.ASCENDING)
                range(first, last)
            }.decodeList<CatalogItemRow>()
        }

    private suspend fun loadPresets(itemIds: List<String>): Map<String, List<UnitPreset>> {
        return itemIds.distinct().chunked(80).flatMap { ids ->
            readPages { first, last ->
                client.from(TABLE_ITEM_UNIT_PRESETS).select {
                    filter { isIn("item_id", ids) }
                    order("sort_order", Order.ASCENDING)
                    order("id", Order.ASCENDING)
                    range(first, last)
                }.decodeList<UnitPreset>()
            }
        }.groupBy { it.itemId }
    }

    override suspend fun supervisors(branch: String): Result<List<ShiftSupervisor>> = runCatching {
        client.from("shift_supervisors").select {
            filter { eq("branch_id", branch); eq("is_active", true) }
            order("full_name", Order.ASCENDING)
        }.decodeList()
    }

    override suspend fun addSupervisor(branch: String, name: String): Result<Unit> = runCatching {
        client.from("shift_supervisors").upsert(buildJsonObject {
            put("branch_id", branch)
            put("full_name", name.trim())
            put("is_active", true)
        }) { onConflict = "branch_id,full_name" }
    }

    override suspend fun deactivateSupervisor(branch: String, id: String): Result<Unit> = runCatching {
        client.from("shift_supervisors").update({ set("is_active", false) }) {
            filter { eq("branch_id", branch); eq("id", id) }
        }
    }

    override suspend fun shiftLists(branch: String, beforeDate: String?, limit: Int): Result<List<ShiftList>> = runCatching {
        // Both sources have at most one row per date/slot. Take the newest keys after merging.
        val legacy = readPages(limit) { first, last ->
            client.from("v_shift_consolidated_lists").select {
                filter {
                    eq("branch_id", branch)
                    if (beforeDate != null) lt("shift_date", beforeDate)
                }
                order("shift_date", Order.DESCENDING)
                order("shift_slot", Order.DESCENDING)
                range(first, last)
            }.decodeList<ShiftList>()
        }.associateBy { it.date to it.slot }
        val columns = Columns.list(
            "id,shift_date,shift_type,finalized_at,supervisor:profiles!finalized_by(full_name)," +
                "lines:shift_voucher_items(count)"
        )
        val vouchers = readPages(limit) { first, last ->
            client.from(TABLE_SHIFT_VOUCHERS).select(columns) {
                filter {
                    eq("branch_id", branch)
                    eq("status", "FINALIZED")
                    if (beforeDate != null) lt("shift_date", beforeDate)
                }
                order("shift_date", Order.DESCENDING)
                order("shift_type", Order.DESCENDING)
                range(first, last)
            }.decodeList<FinalizedShiftRow>()
        }.associateBy { it.date to it.slot }
        val keys = (legacy.keys + vouchers.keys)
            .sortedWith(compareByDescending<Pair<String, ShiftSlot>> { it.first }.thenByDescending { it.second })
            .take(limit)
        val mixed = keys.filter { it in legacy }.mapNotNull { vouchers[it] }
        val counts = mixedItemCounts(branch, mixed)
        keys.map { key ->
            val previous = legacy[key]
            val row = vouchers[key] ?: return@map checkNotNull(previous)
            finalizedShiftCard(
                branch, row.id, row.date, row.slot, row.finalizedAt, row.supervisor?.fullName.orEmpty(),
                previous, counts[row.id] ?: row.lines.single().count,
            )
        }
    }

    // Only overlapping legacy/voucher shifts need IDs to count shared items once.
    private suspend fun mixedItemCounts(branch: String, mixed: List<FinalizedShiftRow>): Map<String, Int> =
        mixed.chunked(80).flatMap { batch ->
            val voucherKeys = readPages { first, last ->
                client.from(TABLE_SHIFT_VOUCHER_ITEMS).select(Columns.list("voucher_id,item_id")) {
                    filter { isIn("voucher_id", batch.map { it.id }) }
                    order("voucher_id", Order.ASCENDING)
                    order("item_id", Order.ASCENDING)
                    range(first, last)
                }.decodeList<VoucherItemKey>()
            }.groupBy({ it.voucher }, { it.item })
            val legacyKeys = readPages { first, last ->
                client.from("v_shift_consolidated_items").select(Columns.list("shift_date,shift_slot,item_id")) {
                    filter {
                        eq("branch_id", branch)
                        isIn("shift_date", batch.map { it.date }.distinct())
                    }
                    order("shift_date", Order.ASCENDING)
                    order("shift_slot", Order.ASCENDING)
                    order("item_id", Order.ASCENDING)
                    range(first, last)
                }.decodeList<LegacyItemKey>()
            }.groupBy({ it.date to it.slot }, { it.item })
            batch.map { row ->
                row.id to voucherKeys[row.id].orEmpty().union(legacyKeys[row.date to row.slot].orEmpty()).size
            }
        }.toMap()

    override suspend fun shiftItems(list: ShiftList): Result<List<ShiftItem>> = runCatching {
        list.consolidatedItems?.let { return@runCatching it }
        val legacy = if (list.voucherId == null || list.submissions > 1)
            legacyItems(list.branchId, list.date, list.date, list.slot) else emptyList()
        val id = list.voucherId ?: return@runCatching legacy.sortedBy { it.name }
        (legacy + voucherItems(list.branchId, list.date, list.date, id)).shiftTotals()
    }

    override suspend fun shiftItemsInRange(
        branch: String, fromDateIso: String, toDateIso: String,
    ): Result<List<ShiftItem>> = runCatching {
        (legacyItems(branch, fromDateIso, toDateIso) + voucherItems(branch, fromDateIso, toDateIso)).shiftTotals()
    }

    private suspend fun legacyItems(
        branch: String, from: String, to: String, slot: ShiftSlot? = null,
    ): List<ShiftItem> = readPages { first, last ->
        client.from("v_shift_consolidated_items").select(Columns.list("item_id,name,base_unit,quantity")) {
            filter {
                eq("branch_id", branch)
                gte("shift_date", from)
                lte("shift_date", to)
                if (slot != null) eq("shift_slot", slot.name)
            }
            order("shift_date", Order.ASCENDING)
            order("shift_slot", Order.ASCENDING)
            order("item_id", Order.ASCENDING)
            range(first, last)
        }.decodeList<ShiftItem>()
    }

    private suspend fun voucherItems(
        branch: String, from: String, to: String, voucherId: String? = null,
    ): List<ShiftItem> = readPages { first, last ->
        val columns = Columns.list("item_id,qty_base,items(name,base_unit),shift_vouchers!inner()")
        client.from(TABLE_SHIFT_VOUCHER_ITEMS).select(columns) {
            filter {
                eq("shift_vouchers.branch_id", branch)
                eq("shift_vouchers.status", "FINALIZED")
                gte("shift_vouchers.shift_date", from)
                lte("shift_vouchers.shift_date", to)
                if (voucherId != null) eq("voucher_id", voucherId)
            }
            order("voucher_id", Order.ASCENDING)
            order("item_id", Order.ASCENDING)
            range(first, last)
        }.decodeList<FinalizedShiftRow.Line>().map { ShiftItem(it.id, it.items.name, it.items.unit, it.quantity) }
    }

    private inline fun <T> voucherResult(operation: String, block: () -> T): Result<T> =
        runCatching(block).onFailure {
            when (it.remoteFailure()) {
                RemoteFailure.PERMISSION, RemoteFailure.UNAUTHORIZED -> validated = null
                else -> Unit
            }
            println("Voucher $operation failed: ${it.voucherDiagnostic()}")
        }

    override suspend fun getOrCreateOpenShiftVoucher(
        branchId: String,
        shiftDateIso: String,
        shiftType: ShiftSlot,
        note: String?,
    ): Result<ShiftVoucher> = voucherResult("load") {
        val session = sessionContext() ?: error("Authentication required")
        require(session.activeBranchId == branchId) { "شعبه فعال تغییر کرده است." }
        require(shiftDateIso.isNotBlank()) { "تاریخ شیفت الزامی است." }

        val existing = findShiftVoucher(branchId, shiftDateIso, shiftType)
        if (existing != null) {
            require(existing.status == ShiftVoucherStatus.OPEN) {
                "حواله این شیفت قبلاً نهایی شده است."
            }
            return@voucherResult existing.copy(items = fetchVoucherItems(existing.id))
        }

        val newId = Uuid.random().toString()
        val insertPayload = ShiftVoucherInsert(
            id = newId,
            branchId = branchId,
            shiftDate = shiftDateIso,
            shiftType = shiftType,
            note = note?.trim()?.ifBlank { null },
            createdBy = session.profile.id,
        )
        runCatching {
            client.from(TABLE_SHIFT_VOUCHERS).insert(insertPayload)
        }.onFailure { err ->
            val raw = err.message?.lowercase().orEmpty()
            if ("duplicate" !in raw && "unique" !in raw && "23505" !in raw) throw err
        }

        val resolved = findShiftVoucher(branchId, shiftDateIso, shiftType)
            ?: error("ایجاد حواله شیفت ناموفق بود.")
        require(resolved.status == ShiftVoucherStatus.OPEN) {
            "حواله این شیفت قبلاً نهایی شده است."
        }
        resolved.copy(items = fetchVoucherItems(resolved.id))
    }

    override suspend fun upsertVoucherItem(
        voucherId: String,
        itemId: String,
        qtyBase: Double,
        note: String?,
    ): Result<ShiftVoucherItem> = voucherResult("upsert") {
        val session = sessionContext() ?: error("Authentication required")
        require(qtyBase.isFinite() && qtyBase > 0.0) { "مقدار کالا باید عددی و بیشتر از صفر باشد." }

        val payload = ShiftVoucherItemUpsert(
            voucherId = voucherId,
            itemId = itemId,
            qtyBase = qtyBase,
            note = note?.trim()?.ifBlank { null },
            updatedBy = session.profile.id,
            updatedAt = Clock.System.now().toString(),
        )
        client.from(TABLE_SHIFT_VOUCHER_ITEMS).upsert(payload) {
            onConflict = "voucher_id,item_id"
            select()
        }.decodeSingle<ShiftVoucherItem>()
    }

    override suspend fun removeVoucherItem(
        voucherId: String,
        itemId: String,
    ): Result<Unit> = voucherResult("remove") {
        client.from(TABLE_SHIFT_VOUCHER_ITEMS).delete {
            filter {
                eq("voucher_id", voucherId)
                eq("item_id", itemId)
            }
        }
    }

    override suspend fun finalizeShiftVoucher(voucherId: String): Result<ShiftVoucher> = voucherResult("finalize") {
        try {
            client.postgrest.rpc(
                "finalize_shift_voucher",
                buildJsonObject { put("p_voucher_id", voucherId) },
            )
        } catch (error: Exception) {
            // 22023 also covers a voucher finalized by another client.
            if (error is PostgrestRestException && error.statusCode in 400..499 &&
                error.statusCode != 408 && error.code != "22023") throw error
            throw UncertainFinalization(error)
        }
        getShiftVoucherById(voucherId).getOrElse { throw UncertainFinalization(it) }
    }

    override suspend fun getShiftVoucherById(voucherId: String): Result<ShiftVoucher> = voucherResult("read") {
        val voucher = client.from(TABLE_SHIFT_VOUCHERS).select {
            filter { eq("id", voucherId) }
            limit(1)
        }.decodeList<ShiftVoucher>().firstOrNull()
            ?: error("حواله شیفت پیدا نشد.")
        voucher.copy(items = fetchVoucherItems(voucherId))
    }

    override suspend fun getMovementHistory(limit: Int): Result<List<StockMovementRecord>> = runCatching {
        val branchId = requireBranchId()
        // batch_id references one shift voucher. Its work date can precede the ledger timestamp.
        val rows = client.from(TABLE_STOCK_MOVEMENTS).select(
            Columns.list("id,item_id,dispatch_id,batch_id,delta_base,movement_type,reported_by,note," +
                "created_at,branch_id,shift_vouchers(shift_date,shift_type)"),
        ) {
            filter { eq("branch_id", branchId) }
            order("created_at", Order.DESCENDING)
            this.limit(limit.toLong())
        }.decodeList<StockMovementRecord>()
        if (rows.isEmpty()) return@runCatching emptyList()

        val itemIds = rows.map { it.itemId }.distinct()
        val itemNames = itemNames(itemIds)

        val reporterIds = rows.filter { it.movementType == MovementType.DISPATCH && it.batchId != null }
            .map { it.reportedBy }.distinct()
        val names = profileNames(reporterIds)
        rows.map { row ->
            row.copy(
                itemName = itemNames[row.itemId].orEmpty(),
                reportedByName = names[row.reportedBy].orEmpty(),
            )
        }
    }

    private suspend fun itemNames(ids: List<String>): Map<String, String> =
        ids.chunked(80).flatMap { batch ->
            client.from(TABLE_ITEMS).select(Columns.list("id,name")) {
                filter { isIn("id", batch) }
            }.decodeList<ItemNameRow>()
        }.associate { it.id to it.name }

    private suspend fun profileNames(ids: List<String>): Map<String, String> {
        return ids.chunked(80).flatMap { batch ->
            client.from(TABLE_PROFILES).select(Columns.list("id,full_name")) {
                filter { isIn("id", batch) }
            }.decodeList<ProfileNameRow>()
        }.associate { it.id to it.fullName }
    }

    private suspend fun findShiftVoucher(
        branchId: String,
        shiftDateIso: String,
        shiftType: ShiftSlot,
    ): ShiftVoucher? = client.from(TABLE_SHIFT_VOUCHERS).select {
        filter {
            eq("branch_id", branchId)
            eq("shift_date", shiftDateIso)
            eq("shift_type", shiftType.name)
        }
        limit(1)
    }.decodeList<ShiftVoucher>().firstOrNull()

    private suspend fun fetchVoucherItems(voucherId: String): List<ShiftVoucherItem> =
        client.from(TABLE_SHIFT_VOUCHER_ITEMS).select {
            filter { eq("voucher_id", voucherId) }
            order("updated_at", Order.ASCENDING)
        }.decodeList()

    private companion object {
        const val TABLE_PROFILES = "profiles"
        const val TABLE_BRANCHES = "branches"
        const val TABLE_BRANCH_MEMBERSHIPS = "branch_memberships"
        const val TABLE_ITEMS = "items"
        const val TABLE_ITEM_UNIT_PRESETS = "item_unit_presets"
        const val TABLE_REORDER_SUMMARY = "v_reorder_summary"
        const val TABLE_STOCK_MOVEMENTS = "stock_movements"
        const val TABLE_SHIFT_DISPATCHES = "shift_dispatches"
        const val TABLE_SHIFT_VOUCHERS = "shift_vouchers"
        const val TABLE_SHIFT_VOUCHER_ITEMS = "shift_voucher_items"
    }
}

@Serializable
private data class CatalogItemRow(
    val id: String,
    val name: String,
    val category: String,
    @SerialName("base_unit") val baseUnit: String,
    @SerialName("safety_stock_base") val safetyStockBase: Double = 0.0,
    val sku: String? = null,
    @SerialName("branch_id") val branchId: String? = null,
    @SerialName("is_active") val isActive: Boolean = true,
    @SerialName("is_frequent") val isFrequent: Boolean = false,
    val aliases: List<String> = emptyList(),
) {
    fun toDomain(presets: List<UnitPreset>): CatalogItem = CatalogItem(
        id = id,
        name = name,
        category = category,
        baseUnit = baseUnit,
        safetyStockBase = safetyStockBase,
        sku = sku,
        branchId = branchId,
        isActive = isActive,
        isFrequent = isFrequent,
        aliases = aliases,
        presets = presets,
    )
}

@Serializable
private data class CatalogItemInsert(
    val id: String,
    @SerialName("branch_id") val branchId: String,
    val sku: String,
    val name: String,
    val category: String,
    @SerialName("base_unit") val baseUnit: String,
    @SerialName("safety_stock_base") val safetyStockBase: Double,
    @SerialName("is_active") val isActive: Boolean,
)

@Serializable
private data class CatalogItemUpsert(
    val id: String,
    @SerialName("branch_id") val branchId: String,
    val sku: String,
    val name: String,
    val category: String,
    @SerialName("base_unit") val baseUnit: String,
    @SerialName("safety_stock_base") val safetyStockBase: Double,
    @SerialName("is_active") val isActive: Boolean,
)

@Serializable
private data class StockMovementInsert(
    val id: String,
    @SerialName("branch_id") val branchId: String,
    @SerialName("item_id") val itemId: String,
    @SerialName("batch_id") val batchId: String? = null,
    @SerialName("delta_base") val deltaBase: Double,
    @SerialName("movement_type") val movementType: MovementType,
    @SerialName("reported_by") val reportedBy: String,
    val note: String? = null,
)

@Serializable
private data class ShiftDispatchRow(
    val id: String,
    @SerialName("branch_id") val branchId: String? = null,
    @SerialName("shift_label") val shiftLabel: String,
    @SerialName("submitted_by") val submittedBy: String,
    val note: String? = null,
    @SerialName("submitted_at") val submittedAt: String? = null,
    @SerialName("is_delayed") val isDelayed: Boolean = false,
)

@Serializable
private data class MovementRow(
    val id: String,
    @SerialName("branch_id") val branchId: String? = null,
    @SerialName("item_id") val itemId: String,
    @SerialName("dispatch_id") val dispatchId: String? = null,
    @SerialName("batch_id") val batchId: String? = null,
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

@Serializable
private data class FinalizedShiftRow(
    val id: String,
    @SerialName("shift_date") val date: String,
    @SerialName("shift_type") val slot: ShiftSlot,
    @SerialName("finalized_at") val finalizedAt: String,
    val supervisor: Supervisor?,
    val lines: List<Count>,
) {
    @Serializable
    data class Count(val count: Int)

    @Serializable
    data class Supervisor(@SerialName("full_name") val fullName: String)

    @Serializable
    data class Line(@SerialName("item_id") val id: String, @SerialName("qty_base") val quantity: Double, val items: Item)

    @Serializable
    data class Item(val name: String, @SerialName("base_unit") val unit: String)
}

@Serializable
private data class VoucherItemKey(@SerialName("voucher_id") val voucher: String, @SerialName("item_id") val item: String)

@Serializable
private data class LegacyItemKey(
    @SerialName("shift_date") val date: String,
    @SerialName("shift_slot") val slot: ShiftSlot,
    @SerialName("item_id") val item: String,
)

@Serializable
private data class ShiftVoucherInsert(
    val id: String,
    @SerialName("branch_id") val branchId: String,
    @SerialName("shift_date") val shiftDate: String,
    @SerialName("shift_type") val shiftType: ShiftSlot,
    val status: ShiftVoucherStatus = ShiftVoucherStatus.OPEN,
    val note: String? = null,
    @SerialName("created_by") val createdBy: String,
)

@Serializable
private data class ShiftVoucherItemUpsert(
    @SerialName("voucher_id") val voucherId: String,
    @SerialName("item_id") val itemId: String,
    @SerialName("qty_base") val qtyBase: Double,
    val note: String? = null,
    @SerialName("updated_by") val updatedBy: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
)
