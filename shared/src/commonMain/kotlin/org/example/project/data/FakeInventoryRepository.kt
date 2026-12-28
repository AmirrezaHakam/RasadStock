@file:OptIn(kotlin.uuid.ExperimentalUuidApi::class)

package org.example.project.data

import org.example.project.domain.model.*
import org.example.project.domain.util.StockAdjustment
import org.example.project.domain.util.UnitPresetValidationResult
import org.example.project.domain.util.sortedPresets
import org.example.project.domain.util.validateUnitPresetValues

import org.example.project.domain.util.localShiftTime
import org.example.project.domain.util.FinalizedShift
import org.example.project.domain.util.mergeShiftLists
import org.example.project.domain.util.shiftTotals
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant
import kotlin.math.abs
import kotlin.uuid.Uuid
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
import org.example.project.domain.model.StockStatus
import org.example.project.domain.model.UnitPreset
import org.example.project.domain.model.UserProfile
import org.example.project.domain.model.UserRole
import org.example.project.domain.model.UserSession

class FakeInventoryRepository(
    seedItems: List<CatalogItem> = defaultCatalog(),
    initialUser: UserProfile? = DEFAULT_STAFF,
    private val nowIso: () -> String = { kotlin.time.Clock.System.now().toString() },
    seedDemoHistory: Boolean = false,
    private val startUncounted: Boolean = false,
) : InventoryRepository {

    private val branches = listOf(
        Branch(id = DEFAULT_BRANCH_ID, code = "main", name = "شعبه اصلی"),
        Branch(id = SECOND_BRANCH_ID, code = "north", name = "شعبه شمال"),
    )
    private val items = seedItems
        .map { if (it.branchId == null) it.copy(branchId = DEFAULT_BRANCH_ID) else it }
        .toMutableList()
    private val directory = listOf(
        "نسرین یزدان پرست",
        "صدرا طریقی",
        "علیرضا میرجمالی",
        "شایان جهانمنش",
    ).map { ShiftSupervisor(Uuid.random().toString(), DEFAULT_BRANCH_ID, it) }.toMutableList()

    override suspend fun supervisors(branch: String) = runCatching {
        require(requireBranchId() == branch)
        directory.filter { it.branchId == branch && it.isActive }
    }

    override suspend fun addSupervisor(branch: String, name: String) = runCatching {
        requireAdmin()
        require(branch == requireBranchId() && name.isNotBlank())
        val index = directory.indexOfFirst { it.branchId == branch && it.fullName == name.trim() }
        if (index >= 0) directory[index] = directory[index].copy(isActive = true)
        else directory += ShiftSupervisor(Uuid.random().toString(), branch, name.trim())
    }

    override suspend fun deactivateSupervisor(branch: String, id: String) = runCatching {
        requireAdmin()
        require(branch == requireBranchId())
        val index = directory.indexOfFirst { it.id == id && it.branchId == branch }
        directory[index] = directory[index].copy(isActive = false)
    }

    private fun ShiftDispatchRecord.date() = context?.shiftDateIso ?: submittedAtIso.orEmpty().take(10)
    private fun ShiftDispatchRecord.slot() = context?.shiftSlot ?: ShiftSlot.entries.first { it.label == shiftLabel }

    private fun summedItems(records: List<ShiftDispatchRecord>) =
        records.flatMap { it.lines }.groupBy { it.itemId }.map { (id, lines) ->
            ShiftItem(id, lines.first().itemName, items.firstOrNull { it.id == id }?.baseUnit.orEmpty(),
                lines.sumOf { -it.deltaBase })
        }.sortedBy { it.name }

    private fun finalizedShifts(branch: String): List<FinalizedShift> {
        val catalog = items.filter { it.branchId == branch }.associateBy { it.id }
        val reporters = movements.filter { it.branchId == branch && it.batchId != null }
            .associate { it.batchId to it.reportedByName }
        return shiftVouchers.filter { it.branchId == branch && it.status == ShiftVoucherStatus.FINALIZED }.map { voucher ->
            FinalizedShift(
                voucher.id, voucher.shiftDateIso, voucher.shiftType, checkNotNull(voucher.finalizedAtIso),
                reporters[voucher.id].orEmpty(),
                voucher.items.map { line ->
                    val item = catalog.getValue(line.itemId)
                    ShiftItem(item.id, item.name, item.baseUnit, line.qtyBase)
                },
            )
        }
    }

    override suspend fun shiftLists(branch: String, beforeDate: String?, limit: Int) = runCatching {
        require(branch == requireBranchId())
        val legacy = dispatches.filter { it.branchId == branch }.groupBy { it.date() to it.slot() }.map { (key, records) ->
            val latest = records.maxBy { it.submittedAtIso.orEmpty() }
            val latestNamed = records.asReversed()
                .filter { !it.context?.supervisorName.isNullOrBlank() }
                .maxByOrNull { it.submittedAtIso.orEmpty() }
            val totals = summedItems(records)
            ShiftList(branch, key.first, key.second, latestNamed?.context?.supervisorName.orEmpty(),
                latest.submittedAtIso.orEmpty(), records.size, totals.size, totals.sumOf { it.quantity },
                hasDelayedEntry = records.any { it.isDelayed },
            )
        }
        mergeShiftLists(branch, legacy, finalizedShifts(branch)) { shiftItems(it).getOrThrow() }
            .filter { beforeDate == null || it.date < beforeDate }
            .sortedWith(compareByDescending<ShiftList> { it.date }.thenByDescending { it.slot })
            .take(limit)
    }

    override suspend fun shiftItems(list: ShiftList) = runCatching {
        require(list.branchId == requireBranchId())
        list.consolidatedItems ?: summedItems(
            dispatches.filter { it.branchId == list.branchId && it.date() == list.date && it.slot() == list.slot }
        )
    }

    override suspend fun shiftItemsInRange(
        branch: String,
        fromDateIso: String,
        toDateIso: String,
    ): Result<List<ShiftItem>> = runCatching {
        require(branch == requireBranchId())
        val legacy = summedItems(
            dispatches.filter {
                it.branchId == branch && it.date() in fromDateIso..toDateIso
            },
        )
        val voucherItems = finalizedShifts(branch).filter { it.date in fromDateIso..toDateIso }.flatMap { it.items }
        (legacy + voucherItems).shiftTotals()
    }

    private val movements = mutableListOf<StockMovementRecord>()
    private val dispatches = mutableListOf<ShiftDispatchRecord>()
    private val shiftVouchers = mutableListOf<ShiftVoucher>()
    private var currentUser: UserProfile? = initialUser
    private var activeBranchId: String? = if (initialUser == null) null else DEFAULT_BRANCH_ID

    init {
        if (seedDemoHistory) populateDemoHistory()
    }

    /** Activates an in-memory demo session without any email/password credentials. */
    fun activateDemoSession(role: UserRole): UserSession {
        val profile = if (role == UserRole.MANAGER) DEFAULT_MANAGER else DEFAULT_STAFF
        currentUser = profile
        activeBranchId = DEFAULT_BRANCH_ID
        return buildSession(profile, DEFAULT_BRANCH_ID)
    }

    private fun populateDemoHistory() {
        val now = Instant.parse(nowIso())
        val staff = DEFAULT_STAFF
        val byId = items.associateBy { it.id }

        // Seed 10 days of Morning/Night dispatches with intentional gaps (day 2 morning, day 5 night)
        // so MissingShiftGapBanner and ItemOutflowSheetDialog charts are immediately populated.
        val schedule = listOf(
            // daysAgo, slot, supervisor, delayed, qty multipliers
            Triple(10, ShiftSlot.MORNING, "نسرین یزدان پرست"),
            Triple(10, ShiftSlot.NIGHT, "صدرا طریقی"),
            Triple(9, ShiftSlot.MORNING, "علیرضا میرجمالی"),
            Triple(9, ShiftSlot.NIGHT, "شایان جهانمنش"),
            Triple(8, ShiftSlot.MORNING, "نسرین یزدان پرست"),
            Triple(8, ShiftSlot.NIGHT, "صدرا طریقی"),
            Triple(7, ShiftSlot.MORNING, "علیرضا میرجمالی"),
            Triple(7, ShiftSlot.NIGHT, "شایان جهانمنش"),
            Triple(6, ShiftSlot.MORNING, "نسرین یزدان پرست"),
            Triple(6, ShiftSlot.NIGHT, "صدرا طریقی"),
            // day 5 night intentionally skipped for MissingShiftGapBanner
            Triple(5, ShiftSlot.MORNING, "علیرضا میرجمالی"),
            Triple(4, ShiftSlot.MORNING, "نسرین یزدان پرست"),
            Triple(4, ShiftSlot.NIGHT, "شایان جهانمنش"),
            Triple(3, ShiftSlot.MORNING, "صدرا طریقی"),
            Triple(3, ShiftSlot.NIGHT, "علیرضا میرجمالی"),
            // day 2 morning intentionally skipped for MissingShiftGapBanner
            Triple(2, ShiftSlot.NIGHT, "شایان جهانمنش"),
            Triple(1, ShiftSlot.MORNING, "نسرین یزدان پرست"),
            Triple(1, ShiftSlot.NIGHT, "صدرا طریقی"),
        )

        val perShiftOutflow = mapOf(
            "item-milk" to 1200.0,
            "item-beans" to 420.0,
            "item-syrup" to 180.0,
            "item-cocoa" to 120.0,
            "item-cup" to 14.0,
            "item-straw" to 8.0,
        )

        schedule.forEachIndexed { idx, (daysAgo, slot, supervisor) ->
            val ts = now - daysAgo.days
            val localDate = localShiftTime(ts).date.toString()
            val dispatchId = "demo-dispatch-$idx"
            val hourOffset = if (slot == ShiftSlot.MORNING) 4 else 1
            val submittedAt = (ts - hourOffset.days / 24).toString()
            val factor = if (slot == ShiftSlot.MORNING) 1.2 else 0.85
            val lines = perShiftOutflow.entries.mapNotNull { (itemId, baseQty) ->
                val item = byId[itemId] ?: return@mapNotNull null
                val qty = (baseQty * factor).toLong().toDouble()
                StockMovementRecord(
                    id = "demo-mov-$idx-$itemId",
                    itemId = item.id,
                    itemName = item.name,
                    dispatchId = dispatchId,
                    deltaBase = -qty,
                    movementType = MovementType.WITHDRAWAL,
                    reportedBy = staff.id,
                    note = "${qty.toLong()} ${item.baseUnit}",
                    createdAtIso = submittedAt,
                    branchId = DEFAULT_BRANCH_ID,
                )
            }
            movements += lines
            val isDelayed = daysAgo == 3 && slot == ShiftSlot.NIGHT
            dispatches += ShiftDispatchRecord(
                id = dispatchId,
                shiftLabel = slot.label,
                submittedBy = staff.id,
                submittedByName = supervisor,
                note = if (isDelayed) "ثبت با تأخیر (نمونه دمو)" else null,
                submittedAtIso = submittedAt,
                lines = lines,
                context = ActiveShiftContext(
                    branchId = DEFAULT_BRANCH_ID,
                    supervisorId = directory.firstOrNull { it.fullName == supervisor }?.id,
                    supervisorName = supervisor,
                    shiftDateIso = localDate,
                    shiftSlot = slot,
                    isDelayed = isDelayed,
                ),
                branchId = DEFAULT_BRANCH_ID,
                isDelayed = isDelayed,
            )
        }

        // Opening restock / adjustment movements so items span CRITICAL, LOW, and HEALTHY cleanly.
        val restocks = mapOf(
            "item-milk" to 13000.0,   // ~CRITICAL (< 5 days left)
            "item-beans" to 3800.0,   // ~CRITICAL (< 5 days left)
            "item-syrup" to 2200.0,   // ~LOW (5–10 days left)
            "item-cocoa" to 1500.0,   // ~LOW (5–10 days left)
            "item-cup" to 260.0,      // ~HEALTHY (> 10 days left)
            "item-straw" to 420.0,    // ~HEALTHY (> 10 days left)
        )
        restocks.forEach { (itemId, qty) ->
            val item = byId[itemId] ?: return@forEach
            movements += StockMovementRecord(
                id = "demo-restock-$itemId",
                itemId = item.id,
                itemName = item.name,
                deltaBase = qty,
                movementType = MovementType.RESTOCK,
                reportedBy = DEFAULT_MANAGER.id,
                note = "موجودی افتتاحیه دمو",
                createdAtIso = (now - 11.days).toString(),
                branchId = DEFAULT_BRANCH_ID,
            )
        }
    }

    override suspend fun signIn(email: String, password: String): Result<UserSession> = runCatching {
        require(email.isNotBlank()) { "Email must not be blank" }
        require(password.isNotBlank()) { "Password must not be blank" }
        val role = if (email.contains("manager")) UserRole.MANAGER else UserRole.STAFF
        val profile = UserProfile(
            id = "user-${role.name.lowercase()}",
            fullName = if (role == UserRole.MANAGER) "مدیر انبار" else "انباردار شیفت",
            role = role,
            branchId = DEFAULT_BRANCH_ID,
        )
        currentUser = profile
        activeBranchId = null
        buildSession(profile, preferredBranchId = null)
    }

    override suspend fun updatePassword(newPassword: String): Result<Unit> = Result.success(Unit)

    override fun observeSessionExpired(): kotlinx.coroutines.flow.Flow<Unit> = kotlinx.coroutines.flow.emptyFlow()

    override suspend fun signOut(): Result<Unit> = runCatching {
        currentUser = null
        activeBranchId = null
    }

    override suspend fun cachedUserId() = currentUser?.id

    override suspend fun currentSession(): Result<UserSession?> = runCatching {
        currentUser?.let { buildSession(it, activeBranchId) }
    }

    override suspend fun setActiveBranch(branchId: String): Result<UserSession> = runCatching {
        val profile = currentUser ?: error("Authentication required")
        val session = buildSession(profile, activeBranchId)
        require(session.canAccessBranch(branchId)) { "دسترسی به این شعبه مجاز نیست." }
        buildSession(profile, branchId)
    }

    override suspend fun getCatalogWithPresets(): Result<List<CatalogItem>> = runCatching {
        val branchId = requireBranchId()
        items.filter { it.branchId == branchId && it.isActive }.sortedBy { it.name }
    }

    override suspend fun getAdminCatalog(): Result<List<CatalogItem>> = runCatching {
        requireAdmin()
        val branchId = requireBranchId()
        items.filter { it.branchId == branchId }.sortedBy { it.name }
    }

    override suspend fun addUnitPreset(
        itemId: String,
        label: String,
        multiplierToBase: Double,
    ): Result<UnitPreset> = runCatching {
        val index = requirePresetItemIndex(itemId)
        val item = items[index]
        val validated = when (
            val result = validateUnitPresetValues(
                rawLabel = label,
                multiplierToBase = multiplierToBase,
                existingPresets = item.presets,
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
        items[index] = item.copy(presets = (item.presets + preset).sortedPresets())
        preset
    }

    override suspend fun updateUnitPreset(
        itemId: String,
        presetId: String,
        label: String,
        multiplierToBase: Double,
        sortOrder: Int?,
    ): Result<UnitPreset> = runCatching {
        val index = requirePresetItemIndex(itemId)
        val item = items[index]
        val existing = item.presets.firstOrNull { it.id == presetId }
            ?: throw IllegalArgumentException("پریست مورد نظر پیدا نشد.")
        val validated = when (
            val result = validateUnitPresetValues(
                rawLabel = label,
                multiplierToBase = multiplierToBase,
                existingPresets = item.presets,
                excludePresetId = presetId,
                sortOrder = sortOrder,
            )
        ) {
            is UnitPresetValidationResult.Valid -> result.input
            is UnitPresetValidationResult.Invalid -> throw IllegalArgumentException(result.message)
        }
        val updated = existing.copy(
            label = validated.label,
            multiplierToBase = validated.multiplierToBase,
            sortOrder = validated.sortOrder,
        )
        items[index] = item.copy(
            presets = item.presets.map { if (it.id == presetId) updated else it }.sortedPresets(),
        )
        updated
    }

    override suspend fun deleteUnitPreset(itemId: String, presetId: String): Result<Unit> = runCatching {
        val index = requirePresetItemIndex(itemId)
        val item = items[index]
        items[index] = item.copy(presets = item.presets.filterNot { it.id == presetId }.sortedPresets())
    }

    private suspend fun requirePresetItemIndex(itemId: String): Int {
        val branchId = requireAdmin().activeBranchId ?: error("شعبه فعال انتخاب نشده است.")
        val index = items.indexOfFirst { it.id == itemId && it.branchId == branchId }
        require(index >= 0) { "کالای مورد نظر در این شعبه پیدا نشد." }
        return index
    }

    override suspend fun saveCatalogItem(draft: CatalogItemDraft): Result<CatalogItem> = runCatching {
        requireAdmin()
        val branchId = requireBranchId()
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

        val branchItems = items.filter { it.branchId == branchId }
        val duplicate = branchItems.filter { it.id != draft.id }
        require(duplicate.none { it.sku?.trim().equals(sku, ignoreCase = true) }) {
            "کد کالا «$sku» قبلاً در این شعبه ثبت شده است."
        }
        require(duplicate.none { it.name.trim().equals(name, ignoreCase = true) }) {
            "نام کالا «$name» قبلاً در این شعبه ثبت شده است."
        }

        if (draft.id == null) {
            val created = CatalogItem(
                id = Uuid.random().toString(),
                name = name,
                category = category,
                baseUnit = unit,
                safetyStockBase = draft.minStock,
                sku = sku,
                branchId = branchId,
                isActive = draft.isActive,
            )
            items += created
            created
        } else {
            val index = items.indexOfFirst { it.id == draft.id && it.branchId == branchId }
            require(index >= 0) { "کالای مورد نظر در این شعبه پیدا نشد." }
            val updated = items[index].copy(
                name = name,
                category = category,
                baseUnit = unit,
                safetyStockBase = draft.minStock,
                sku = sku,
                isActive = draft.isActive,
            )
            items[index] = updated
            updated
        }
    }

    override suspend fun setCatalogItemActive(itemId: String, isActive: Boolean): Result<Unit> = runCatching {
        requireAdmin()
        val branchId = requireBranchId()
        val index = items.indexOfFirst { it.id == itemId && it.branchId == branchId }
        require(index >= 0) { "کالای مورد نظر در این شعبه پیدا نشد." }
        items[index] = items[index].copy(isActive = isActive)
    }

    override suspend fun importCatalogItems(rows: List<CatalogImportRow>): Result<Int> = runCatching {
        requireAdmin()
        val branchId = requireBranchId()
        rows.forEach { row ->
            require(row.sku.isNotBlank()) { "کد کالا در سطر ${row.rowNumber} خالی است." }
            require(row.nameFa.isNotBlank()) { "نام کالا در سطر ${row.rowNumber} خالی است." }
            require(row.unit.isNotBlank()) { "واحد کالا در سطر ${row.rowNumber} خالی است." }
        }
        val branchItems = items.filter { it.branchId == branchId }
        val byId = branchItems.associateBy { it.id }
        val bySku = branchItems.mapNotNull { item ->
            item.sku?.trim()?.takeIf { it.isNotEmpty() }?.lowercase()?.let { it to item }
        }.toMap()
        val byName = branchItems.associateBy { it.name.trim().lowercase() }

        rows.forEach { row ->
            val matched = row.existingItemId?.let(byId::get)
                ?: bySku[row.sku.trim().lowercase()]
                ?: byName[row.nameFa.trim().lowercase()]
            val category = row.category.trim().ifBlank { "عمومی" }
            if (matched == null) {
                items += CatalogItem(
                    id = Uuid.random().toString(),
                    name = row.nameFa.trim(),
                    category = category,
                    baseUnit = row.unit.trim(),
                    safetyStockBase = row.minStock,
                    sku = row.sku.trim(),
                    branchId = branchId,
                    isActive = row.isActive,
                )
            } else {
                val index = items.indexOfFirst { it.id == matched.id }
                items[index] = items[index].copy(
                    name = row.nameFa.trim(),
                    category = category,
                    baseUnit = row.unit.trim(),
                    safetyStockBase = row.minStock,
                    sku = row.sku.trim(),
                    isActive = row.isActive,
                )
            }
        }
        rows.size
    }

    override suspend fun submitShiftDispatch(
        shiftLabel: String,
        note: String?,
        lines: List<DispatchDraftLine>,
        context: ActiveShiftContext?,
        requestId: String?,
    ): Result<String> = runCatching {
        val session = currentSession().getOrThrow() ?: error("Authentication required")
        val branchId = session.activeBranchId ?: error("شعبه فعال انتخاب نشده است.")
        require(shiftLabel.isNotBlank()) { "Shift label must not be blank" }
        require(lines.isNotEmpty()) { "A dispatch needs at least one line" }
        lines.forEach { line ->
            require(line.quantityBase > 0.0) { "Quantity must be positive for item ${line.itemId}" }
        }

        require(context == null || context.branchId == branchId)
        val confirmedContext = if (context != null && context.supervisorId == null) {
            require(context.supervisorName.isNotBlank()) { "Substitute name is required" }
            context.copy(supervisorName = context.supervisorName.trim())
        } else {
            context
        }
        val dispatchId = requestId ?: Uuid.random().toString()
        if (dispatches.any { it.id == dispatchId }) return@runCatching dispatchId
        val submittedAt = nowIso()
        val movementRecords = lines.map { line ->
            StockMovementRecord(
                id = Uuid.random().toString(),
                itemId = line.itemId,
                itemName = line.itemName,
                dispatchId = dispatchId,
                deltaBase = -line.quantityBase,
                movementType = MovementType.WITHDRAWAL,
                reportedBy = session.profile.id,
                note = line.displaySummary,
                createdAtIso = submittedAt,
                branchId = branchId,
            )
        }
        movements += movementRecords
        dispatches += ShiftDispatchRecord(
            id = dispatchId,
            shiftLabel = shiftLabel,
            submittedBy = session.profile.id,
            submittedByName = session.profile.fullName,
            note = note,
            submittedAtIso = submittedAt,
            lines = movementRecords,
            context = confirmedContext,
            branchId = branchId,
            isDelayed = confirmedContext?.isDelayed == true,
        )
        dispatchId
    }

    override suspend fun getReorderSummary(): Result<List<ReorderSummaryItem>> = runCatching {
        val branchId = requireBranchId()
        items.filter { it.branchId == branchId }.map { item ->
            val itemMovements = movements.filter { it.itemId == item.id && it.branchId == branchId }
            val isCounted = !startUncounted || itemMovements.isNotEmpty()
            val currentStock: Double? = when {
                !isCounted -> null
                startUncounted -> itemMovements.sumOf { it.deltaBase }
                else -> item.safetyStockBase * 2 + itemMovements.sumOf { it.deltaBase }
            }
            val avgDailyBurn = itemMovements
                .filter { it.movementType == MovementType.WITHDRAWAL || it.movementType == MovementType.DISPATCH }
                .sumOf { abs(it.deltaBase) } / 14.0
            val estDaysRemaining = if (currentStock != null && avgDailyBurn > 0) {
                currentStock.coerceAtLeast(0.0) / avgDailyBurn
            } else {
                null
            }
            val suggested = ((avgDailyBurn * 14.0) + item.safetyStockBase - (currentStock ?: 0.0)).coerceAtLeast(0.0)
            val status = when {
                !isCounted -> StockStatus.HEALTHY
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
                branchId = branchId,
                isCounted = isCounted,
            )
        }
    }

    override suspend fun getItemOutflowReport(itemId: String, days: Int): Result<ItemOutflowReport> = runCatching {
        require(days > 0)
        val branch = requireBranchId()
        val now = Instant.parse(nowIso())
        val cutoff = now - (days.toLong() + 7).days
        val rows = movements.filter {
            it.branchId == branch && it.itemId == itemId && it.movementType == MovementType.WITHDRAWAL
        }.mapNotNull { movement ->
            val created = movement.createdAtIso ?: return@mapNotNull null
            if (Instant.parse(created) in cutoff..now) OutflowMovement(movement.dispatchId, created, movement.deltaBase)
            else null
        }
        val headers = dispatches.filter { it.branchId == branch }.associate { dispatch ->
            dispatch.id to OutflowDispatch(dispatch.id, dispatch.context?.shiftDateIso, dispatch.context?.shiftSlot,
                dispatch.shiftLabel, dispatch.submittedAtIso)
        }
        aggregateOutflow(itemId, days, localShiftTime(now).date, rows, headers)
    }

    override suspend fun getRecentDispatches(limit: Int): Result<List<ShiftDispatchRecord>> = runCatching {
        val branchId = requireBranchId()
        dispatches
            .filter { it.branchId == branchId }
            .sortedByDescending { it.submittedAtIso.orEmpty() }
            .take(limit)
    }

    override suspend fun getMovementHistory(limit: Int): Result<List<StockMovementRecord>> = runCatching {
        val branchId = requireBranchId()
        movements
            .filter { it.branchId == branchId }
            .sortedByDescending { it.createdAtIso.orEmpty() }
            .take(limit)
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
        val session = currentSession().getOrThrow() ?: error("Authentication required")
        require(session.isAdmin) { "این عملیات فقط برای مدیر شعبه مجاز است." }
        require(session.activeBranchId == branchId) { "شعبه فعال تغییر کرده است." }
        val rows = adjustments.map {
            val item = items.firstOrNull { candidate -> candidate.id == it.itemId && candidate.branchId == branchId }
                ?: error("کالا در شعبه فعال پیدا نشد.")
            StockMovementRecord(
                id = it.id,
                itemId = it.itemId,
                itemName = item.name,
                deltaBase = it.delta,
                movementType = type,
                reportedBy = session.profile.id,
                note = it.note,
                createdAtIso = nowIso(),
                branchId = branchId,
            )
        }
        val existingIds = movements.mapTo(mutableSetOf()) { it.id }
        movements += rows.filter { existingIds.add(it.id) }
    }

    override suspend fun getOrCreateOpenShiftVoucher(
        branchId: String,
        shiftDateIso: String,
        shiftType: ShiftSlot,
        note: String?,
    ): Result<ShiftVoucher> = runCatching {
        val session = currentSession().getOrThrow() ?: error("Authentication required")
        require(session.activeBranchId == branchId) { "شعبه فعال تغییر کرده است." }
        require(shiftDateIso.isNotBlank()) { "تاریخ شیفت الزامی است." }
        val existing = shiftVouchers.firstOrNull {
            it.branchId == branchId && it.shiftDateIso == shiftDateIso && it.shiftType == shiftType
        }
        if (existing != null) {
            require(existing.status == ShiftVoucherStatus.OPEN) {
                "حواله این شیفت قبلاً نهایی شده است."
            }
            return@runCatching existing
        }
        val now = nowIso()
        val created = ShiftVoucher(
            id = Uuid.random().toString(),
            branchId = branchId,
            shiftDateIso = shiftDateIso,
            shiftType = shiftType,
            status = ShiftVoucherStatus.OPEN,
            note = note?.trim()?.ifBlank { null },
            createdBy = session.profile.id,
            createdAtIso = now,
            updatedAtIso = now,
        )
        shiftVouchers += created
        created
    }

    override suspend fun upsertVoucherItem(
        voucherId: String,
        itemId: String,
        qtyBase: Double,
        note: String?,
    ): Result<ShiftVoucherItem> = runCatching {
        val session = currentSession().getOrThrow() ?: error("Authentication required")
        val branchId = requireBranchId()
        require(qtyBase.isFinite() && qtyBase > 0.0) { "مقدار کالا باید عددی و بیشتر از صفر باشد." }
        val index = shiftVouchers.indexOfFirst { it.id == voucherId && it.branchId == branchId }
        require(index >= 0) { "حواله شیفت پیدا نشد." }
        val voucher = shiftVouchers[index]
        require(voucher.status == ShiftVoucherStatus.OPEN) { "حواله نهایی‌شده قابل ویرایش نیست." }
        require(items.any { it.id == itemId && it.branchId == branchId }) { "کالا در شعبه فعال پیدا نشد." }

        val now = nowIso()
        val existingItem = voucher.items.firstOrNull { it.itemId == itemId }
        val updatedItem = ShiftVoucherItem(
            id = existingItem?.id ?: Uuid.random().toString(),
            voucherId = voucherId,
            itemId = itemId,
            qtyBase = qtyBase,
            note = note?.trim()?.ifBlank { null },
            updatedBy = session.profile.id,
            updatedAtIso = now,
        )
        val nextItems = if (existingItem == null) {
            voucher.items + updatedItem
        } else {
            voucher.items.map { if (it.itemId == itemId) updatedItem else it }
        }
        shiftVouchers[index] = voucher.copy(items = nextItems, updatedAtIso = now)
        updatedItem
    }

    override suspend fun removeVoucherItem(
        voucherId: String,
        itemId: String,
    ): Result<Unit> = runCatching {
        val branchId = requireBranchId()
        val index = shiftVouchers.indexOfFirst { it.id == voucherId && it.branchId == branchId }
        require(index >= 0) { "حواله شیفت پیدا نشد." }
        val voucher = shiftVouchers[index]
        require(voucher.status == ShiftVoucherStatus.OPEN) { "حواله نهایی‌شده قابل ویرایش نیست." }
        shiftVouchers[index] = voucher.copy(
            items = voucher.items.filterNot { it.itemId == itemId },
            updatedAtIso = nowIso(),
        )
    }

    override suspend fun getShiftVoucherById(voucherId: String): Result<ShiftVoucher> = runCatching {
        val branchId = requireBranchId()
        shiftVouchers.single { it.id == voucherId && it.branchId == branchId }
    }

    override suspend fun finalizeShiftVoucher(voucherId: String): Result<ShiftVoucher> = runCatching {
        val session = currentSession().getOrThrow() ?: error("Authentication required")
        val branchId = requireBranchId()
        val index = shiftVouchers.indexOfFirst { it.id == voucherId && it.branchId == branchId }
        require(index >= 0) { "حواله شیفت پیدا نشد." }
        val voucher = shiftVouchers[index]
        require(voucher.status == ShiftVoucherStatus.OPEN) { "حواله این شیفت قبلاً نهایی شده است." }
        require(voucher.items.isNotEmpty()) { "نمی‌توان حواله خالی را نهایی کرد." }

        val now = nowIso()
        val itemNames = items.filter { it.branchId == branchId }.associate { it.id to it.name }
        val dispatchMovements = voucher.items.map { line ->
            StockMovementRecord(
                id = Uuid.random().toString(),
                itemId = line.itemId,
                itemName = itemNames[line.itemId].orEmpty(),
                dispatchId = null,
                batchId = voucher.id,
                voucherShift = VoucherShift(voucher.shiftDateIso, voucher.shiftType),
                reportedByName = session.profile.fullName,
                deltaBase = -line.qtyBase,
                movementType = MovementType.DISPATCH,
                reportedBy = session.profile.id,
                note = line.note?.takeIf { it.isNotBlank() } ?: voucher.note,
                createdAtIso = now,
                branchId = branchId,
            )
        }
        movements += dispatchMovements

        val finalized = voucher.copy(
            status = ShiftVoucherStatus.FINALIZED,
            finalizedBy = session.profile.id,
            finalizedAtIso = now,
            updatedAtIso = now,
        )
        shiftVouchers[index] = finalized
        finalized
    }

    private fun buildSession(profile: UserProfile, preferredBranchId: String?): UserSession {
        val memberships = membershipsFor(profile)
        val visibleBranches = if (profile.role == UserRole.MANAGER) {
            branches
        } else {
            branches.filter { branch -> memberships.any { it.branchId == branch.id } }
        }
        val allowedBranchIds = buildSet {
            addAll(memberships.map { it.branchId })
            profile.branchId?.let(::add)
            if (profile.role == UserRole.MANAGER) addAll(branches.map { it.id })
        }
        val resolvedBranchId = sequenceOf(
            preferredBranchId,
            memberships.firstOrNull { it.role == BranchRole.SUPERVISOR }?.branchId,
            profile.branchId,
            visibleBranches.firstOrNull()?.id,
        ).filterNotNull().firstOrNull { it in allowedBranchIds }
            ?: visibleBranches.firstOrNull()?.id

        activeBranchId = resolvedBranchId
        return UserSession(
            profile = profile,
            branches = visibleBranches,
            memberships = memberships,
            activeBranchId = resolvedBranchId,
        )
    }

    private fun membershipsFor(profile: UserProfile): List<BranchMembership> =
        if (profile.role == UserRole.MANAGER) {
            branches.map { branch ->
                BranchMembership(
                    id = "membership-${profile.id}-${branch.id}",
                    userId = profile.id,
                    branchId = branch.id,
                    role = BranchRole.ADMIN,
                )
            }
        } else {
            listOf(
                BranchMembership(
                    id = "membership-${profile.id}-$DEFAULT_BRANCH_ID",
                    userId = profile.id,
                    branchId = DEFAULT_BRANCH_ID,
                    role = BranchRole.SUPERVISOR,
                ),
            )
        }

    private suspend fun requireBranchId(): String =
        activeBranchId ?: currentSession().getOrThrow()?.activeBranchId
        ?: error("شعبه فعال انتخاب نشده است.")

    private suspend fun requireAdmin(): UserSession {
        val session = currentSession().getOrThrow() ?: error("Authentication required")
        require(session.isAdmin) { "این عملیات فقط برای مدیر شعبه مجاز است." }
        return session
    }

    companion object {
        const val DEFAULT_BRANCH_ID = "branch-main"
        const val SECOND_BRANCH_ID = "branch-north"

        val DEFAULT_STAFF = UserProfile(
            id = "staff-1",
            fullName = "انباردار شیفت",
            role = UserRole.STAFF,
            branchId = DEFAULT_BRANCH_ID,
        )
        val DEFAULT_MANAGER = UserProfile(
            id = "manager-1",
            fullName = "مدیر انبار",
            role = UserRole.MANAGER,
            branchId = DEFAULT_BRANCH_ID,
        )

        fun createDemo(role: UserRole): FakeInventoryRepository = FakeInventoryRepository(
            seedItems = demoCatalog(),
            initialUser = if (role == UserRole.MANAGER) DEFAULT_MANAGER else DEFAULT_STAFF,
            seedDemoHistory = true,
        )

        fun demoCatalog(branchId: String = DEFAULT_BRANCH_ID): List<CatalogItem> = defaultCatalog(branchId) + listOf(
            CatalogItem(
                id = "item-syrup",
                name = "شربت کارامل",
                category = "مواد اولیه",
                baseUnit = "میلی‌لیتر",
                safetyStockBase = 1000.0,
                sku = "SYR-001",
                branchId = branchId,
                presets = listOf(
                    UnitPreset("p-syrup-1", "item-syrup", "۱ بطری (۷۵۰ میل)", 750.0, 1),
                ),
            ),
            CatalogItem(
                id = "item-cocoa",
                name = "پودر کاکائو",
                category = "مواد اولیه",
                baseUnit = "گرم",
                safetyStockBase = 800.0,
                sku = "COC-001",
                branchId = branchId,
                presets = listOf(
                    UnitPreset("p-cocoa-1", "item-cocoa", "۱ بسته (۵۰۰ گرم)", 500.0, 1),
                ),
            ),
            CatalogItem(
                id = "item-straw",
                name = "نی بامبو",
                category = "بسته‌بندی",
                baseUnit = "عدد",
                safetyStockBase = 120.0,
                sku = "STR-001",
                branchId = branchId,
                presets = listOf(
                    UnitPreset("p-straw-1", "item-straw", "۱ بسته (۱۰۰ عدد)", 100.0, 1),
                ),
            ),
        )

        fun defaultCatalog(branchId: String = DEFAULT_BRANCH_ID): List<CatalogItem> = listOf(
            CatalogItem(
                id = "item-milk",
                name = "شیر پرچرب",
                category = "لبنیات",
                baseUnit = "میلی‌لیتر",
                safetyStockBase = 5000.0,
                sku = "MILK-001",
                branchId = branchId,
                isFrequent = true,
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
                sku = "BEANS-001",
                branchId = branchId,
                isFrequent = true,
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
                sku = "CUP-001",
                branchId = branchId,
                presets = listOf(
                    UnitPreset("p-cup-1", "item-cup", "۱ بسته (۵۰ عدد)", 50.0, 1),
                ),
            ),
        )
    }
}
