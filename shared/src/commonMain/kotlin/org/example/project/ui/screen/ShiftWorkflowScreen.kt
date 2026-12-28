package org.example.project.ui.screen

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.minus
import kotlinx.datetime.number
import org.example.project.data.InventoryRepository
import org.example.project.domain.model.*
import org.example.project.domain.util.*
import org.example.project.platform.csvExportSuccessMessage
import org.example.project.platform.exportCsvFile
import org.example.project.theme.AppThemeTokens
import org.example.project.theme.LocalIsDarkTheme
import org.example.project.ui.components.AppIcons
import org.example.project.ui.components.InlineFeedbackBanner
import org.example.project.ui.components.RasadCard
import org.example.project.ui.components.RasadClickableCard
import org.example.project.ui.components.RasadSegmentedSelector
import org.example.project.ui.components.rasadFieldColors
import org.example.project.ui.state.PilotViewModel
import org.example.project.ui.state.ShiftVoucherUiState
import org.example.project.ui.state.SupervisorDraftState

internal fun normalizePersianName(raw: String): String =
    raw.trim()
        .replace('\u064A', '\u06CC')
        .replace('\u0643', '\u06A9')

internal fun resolveAuthenticatedSupervisor(
    profileFullName: String,
    supervisors: List<ShiftSupervisor>,
): String? {
    val trimmed = profileFullName.trim()
    if (trimmed.isEmpty()) return null
    if (supervisors.isEmpty()) return trimmed
    val target = normalizePersianName(trimmed)
    return supervisors.firstOrNull { normalizePersianName(it.fullName) == target }?.fullName
}

internal fun resolveEffectiveSupervisor(
    profileFullName: String,
    supervisors: List<ShiftSupervisor>,
    lastContext: ActiveShiftContext?,
): Pair<String?, String>? {
    val matchedName = resolveAuthenticatedSupervisor(profileFullName, supervisors)
    if (matchedName != null) {
        val matchedId = supervisors.firstOrNull { it.fullName == matchedName }?.id
        return matchedId to matchedName
    }
    return lastContext?.let { it.supervisorId to it.supervisorName }
}

internal sealed interface SupervisorDirectoryState {
    data object Loading : SupervisorDirectoryState
    data object Failed : SupervisorDirectoryState
    data class Ready(
        val choices: List<ShiftSupervisor>,
        val authenticated: Pair<String?, String>?,
    ) : SupervisorDirectoryState
}

internal suspend fun loadSupervisorDirectory(
    repository: InventoryRepository, branch: String, profileName: String,
): SupervisorDirectoryState = repository.supervisors(branch).fold(
    onSuccess = { SupervisorDirectoryState.Ready(it, resolveEffectiveSupervisor(profileName, it, null)) },
    onFailure = { SupervisorDirectoryState.Failed },
)

@Composable
internal fun ShiftWorkspace(
    session: UserSession, repository: InventoryRepository, vm: PilotViewModel,
    draft: SupervisorDraftState, voucher: ShiftVoucherUiState, error: String?,
    onBackToManager: (() -> Unit)? = null,
    content: @Composable (shiftHeader: @Composable () -> Unit) -> Unit,
) {
    val branch = session.activeBranchId
    if (branch == null) {
        GateCanvas {
            Column(
                modifier = Modifier.fillMaxWidth().weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
            ) {
                Text("شعبه فعال در دسترس نیست.", style = MaterialTheme.typography.titleLarge)
                Button(
                    onClick = vm::signOut,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text("خروج", style = MaterialTheme.typography.labelLarge) }
            }
        }
        return
    }
    val now by produceState(localShiftTime()) {
        while (true) {
            value = localShiftTime()
            delay(15_000)
        }
    }
    val today = now.date
    val date = today.toString()
    val period = ShiftSlot.atHour(now.hour)
    var ready by remember { mutableStateOf(false) }
    var changing by remember { mutableStateOf(false) }
    // The ticking clock supplies defaults for new shifts, never a new editor identity.
    LaunchedEffect(session.profile.id, branch) {
        vm.restoreShift(session.profile.id, branch, date, period)
        ready = true
    }
    if (!ready) {
        GateCanvas {
            Spacer(Modifier.height(24.dp))
            ShiftSkeleton()
        }
        return
    }
    val current = draft.context
    if (current == null || changing) {
        var selected by remember(current) { mutableStateOf(current?.supervisorId) }
        var substituteSelected by remember(current) { mutableStateOf(current != null && current.supervisorId == null) }
        var customName by remember(current) {
            mutableStateOf(current?.takeIf { it.supervisorId == null }?.supervisorName.orEmpty())
        }
        var slot by remember(current, period) { mutableStateOf(current?.shiftSlot ?: period) }
        var reload by remember { mutableIntStateOf(0) }
        var directory by remember(branch, session.profile, reload) {
            mutableStateOf<SupervisorDirectoryState>(SupervisorDirectoryState.Loading)
        }
        LaunchedEffect(branch, session.profile, reload) {
            directory = loadSupervisorDirectory(repository, branch, session.profile.fullName)
        }
        val loaded = directory as? SupervisorDirectoryState.Ready
        val effective = loaded?.authenticated
        val resolvedSupervisor = effective?.second
        val person = loaded?.choices?.firstOrNull { it.id == selected }
        val canConfirm = when {
            loaded == null -> false
            resolvedSupervisor != null -> true
            substituteSelected -> customName.isNotBlank()
            else -> person != null
        }
        GateCanvas {
            val colors = MaterialTheme.colorScheme
            val surfaces = AppThemeTokens.surfaceColors
            val status = AppThemeTokens.statusColors
            val border = gateControlBorder()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = colors.primary,
                        contentColor = colors.onPrimary,
                    ) {
                        Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                            Icon(AppIcons.Warehouse, null, Modifier.size(20.dp))
                        }
                    }
                    Column {
                        Text("رصد انبار", style = MaterialTheme.typography.titleLarge, color = colors.onSurface)
                        Text(
                            text = if (changing) "تغییر سرشیفت" else "انتخاب سرشیفت",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                        )
                    }
                }
                if (changing) {
                    Surface(
                        onClick = { changing = false },
                        shape = RoundedCornerShape(12.dp),
                        color = surfaces.card,
                        contentColor = colors.onSurface,
                        border = BorderStroke(1.dp, border),
                    ) {
                        Box(
                            Modifier
                                .heightIn(min = 44.dp)
                                .padding(horizontal = 12.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("بازگشت", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        }
                    }
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (onBackToManager != null) {
                            Surface(
                                onClick = onBackToManager,
                                shape = RoundedCornerShape(12.dp),
                                color = colors.primaryContainer,
                                contentColor = colors.onPrimaryContainer,
                                border = BorderStroke(1.dp, status.healthyBorder ?: surfaces.outline),
                            ) {
                                Box(
                                    Modifier
                                        .heightIn(min = 44.dp)
                                        .padding(horizontal = 12.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = "پنل مدیریت",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                        Surface(
                            onClick = vm::signOut,
                            modifier = Modifier.size(44.dp),
                            shape = RoundedCornerShape(8.dp),
                            color = status.criticalContainer.copy(alpha = 0.6f),
                            contentColor = status.criticalContent,
                            border = BorderStroke(1.dp, status.criticalBorder ?: surfaces.outline),
                        ) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Icon(AppIcons.Logout, "خروج از حساب", Modifier.size(20.dp))
                            }
                        }
                    }
                }
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                ShiftGateDateCard(now)
                if (directory == SupervisorDirectoryState.Loading) {
                    ShiftSkeleton()
                } else if (loaded == null) {
                    GateEmptyState(isError = true, onRetry = { reload++ })
                } else if (resolvedSupervisor != null) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = surfaces.card,
                        border = BorderStroke(1.dp, surfaces.outline),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = colors.primaryContainer,
                                contentColor = colors.onPrimaryContainer,
                                border = BorderStroke(1.dp, status.healthyBorder ?: surfaces.outline),
                                modifier = Modifier.size(36.dp),
                            ) {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Icon(AppIcons.Person, contentDescription = null, modifier = Modifier.size(18.dp))
                                }
                            }
                            Text(
                                text = "سرشیفت: $resolvedSupervisor",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = colors.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text("نام سرشیفت", style = MaterialTheme.typography.titleLarge, color = colors.onSurface)
                            Text("انتخاب الزامی", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                        }
                        Column(
                            modifier = Modifier.selectableGroup(),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            SupervisorGrid(loaded.choices, selected) { id ->
                                selected = id
                                substituteSelected = false
                            }
                            if (loaded.choices.isEmpty()) {
                                GateEmptyState(
                                    isError = false,
                                    onRetry = { reload++ },
                                )
                            }
                            SupervisorChoice(
                                name = "غیبت سرشیفت (ثبت نام جایگزین)",
                                selected = substituteSelected,
                                modifier = Modifier.fillMaxWidth(),
                                substitute = true,
                                onClick = { selected = null; substituteSelected = true },
                            )
                        }
                        if (substituteSelected) {
                            OutlinedTextField(
                                value = customName,
                                onValueChange = { customName = it },
                                label = { Text("نام و نام خانوادگی جایگزین") },
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                colors = rasadFieldColors(),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp),
                            )
                        }
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("نوبت شیفت", style = MaterialTheme.typography.titleLarge, color = colors.onSurface)
                    ShiftSegmentedSelector(slot.label) { label -> slot = ShiftSlot.entries.first { it.label == label } }
                }
                if (changing && draft.draftLines.isNotEmpty()) {
                    Text(
                        "اقلام پیش‌نویس به شیفت انتخاب‌شده منتقل می‌شوند.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                }
                error?.let { message ->
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = status.criticalContainer,
                        contentColor = status.criticalContent,
                        border = BorderStroke(1.dp, status.criticalBorder ?: surfaces.outline),
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(AppIcons.Warning, null, Modifier.size(18.dp))
                            Text(message, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
            Button(
                onClick = {
                    val supervisorId: String?
                    val name: String
                    if (effective != null) {
                        supervisorId = effective.first
                        name = effective.second
                    } else if (substituteSelected) {
                        supervisorId = null
                        name = customName.trim()
                    } else {
                        supervisorId = person?.id
                        name = person?.fullName.orEmpty()
                    }
                    if (name.isNotBlank()) {
                        val target = if (current != null && voucher.voucher?.status == ShiftVoucherStatus.OPEN) {
                            current.copy(shiftSlot = slot, supervisorId = supervisorId, supervisorName = name)
                        } else {
                            ActiveShiftContext(branch, date, slot, supervisorId, name, period)
                        }
                        vm.confirmShift(target)
                        changing = false
                    }
                },
                enabled = canConfirm,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
                    .heightIn(min = 48.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.primary,
                    contentColor = colors.onPrimary,
                ),
                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
            ) {
                Text(
                    text = "تأیید و شروع ثبت (${slot.label})",
                    style = MaterialTheme.typography.labelLarge,
                    textAlign = TextAlign.Center,
                )
            }
        }
        return
    }
    content {
        val colors = MaterialTheme.colorScheme
        val surfaces = AppThemeTokens.surfaceColors
        val status = AppThemeTokens.statusColors
        Column(
            Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = surfaces.card,
                border = BorderStroke(1.dp, surfaces.outline),
            ) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Surface(
                        shape = CircleShape,
                        color = colors.primaryContainer,
                        contentColor = colors.onPrimaryContainer,
                        border = BorderStroke(1.dp, status.healthyBorder ?: surfaces.outline),
                        modifier = Modifier.size(40.dp),
                    ) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                text = current.supervisorName.trim().firstOrNull()?.toString().orEmpty(),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = current.supervisorName,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = colors.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                            itemVerticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = if (current.shiftSlot == ShiftSlot.MORNING) AppIcons.Sun else AppIcons.Moon,
                                    contentDescription = null,
                                    tint = colors.onSurfaceVariant,
                                    modifier = Modifier.size(14.dp),
                                )
                                Text(
                                    text = current.shiftSlot.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.onSurfaceVariant,
                                )
                            }
                            if (current.isDelayed) {
                                DelayedEntryBadge("با تأخیر • ${formatShiftDate(current.shiftDateIso)}")
                            }
                        }
                    }
                    val canChange = !draft.isSubmitting && !draft.restored && !voucher.isLoading &&
                        !voucher.isFinalizing && voucher.pendingVoucherWrites == 0
                    Surface(
                        onClick = { changing = true },
                        enabled = canChange,
                        shape = RoundedCornerShape(12.dp),
                        color = if (LocalIsDarkTheme.current) surfaces.tile else surfaces.cardPure,
                        contentColor = if (canChange) colors.onSurface else colors.onSurfaceVariant.copy(alpha = 0.5f),
                        border = BorderStroke(1.dp, if (canChange) gateControlBorder() else surfaces.outline),
                    ) {
                        Box(
                            Modifier
                                .heightIn(min = 44.dp)
                                .padding(horizontal = 12.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("تغییر", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
            if (draft.restored) RestoredDraftNotice(current, draft.draftLines.size, vm::resumeDraft, vm::discardDraft)
        }
    }
}


@Composable
private fun GateCanvas(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .safeDrawingPadding()
            .imePadding()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        content = content,
    )
}

@Composable
private fun gateControlBorder(): Color {
    val surfaces = AppThemeTokens.surfaceColors
    return if (LocalIsDarkTheme.current) surfaces.outlineStrong else surfaces.outline
}

private val JALALI_MONTH_NAMES = listOf(
    "فروردین", "اردیبهشت", "خرداد", "تیر", "مرداد", "شهریور",
    "مهر", "آبان", "آذر", "دی", "بهمن", "اسفند",
)

private fun persianDayOfWeek(dayOfWeek: DayOfWeek): String = when (dayOfWeek) {
    DayOfWeek.SATURDAY -> "شنبه"
    DayOfWeek.SUNDAY -> "یکشنبه"
    DayOfWeek.MONDAY -> "دوشنبه"
    DayOfWeek.TUESDAY -> "سه‌شنبه"
    DayOfWeek.WEDNESDAY -> "چهارشنبه"
    DayOfWeek.THURSDAY -> "پنج‌شنبه"
    DayOfWeek.FRIDAY -> "جمعه"
}

@Composable
private fun ShiftGateDateCard(now: LocalDateTime) {
    val colors = MaterialTheme.colorScheme
    val surfaces = AppThemeTokens.surfaceColors
    val status = AppThemeTokens.statusColors
    val (jy, jm, jd) = gregorianToJalali(now.year, now.month.number, now.day)
    val monthName = JALALI_MONTH_NAMES[(jm - 1).coerceIn(0, 11)]
    val dateLabel = "${persianDayOfWeek(now.dayOfWeek)}، ${toPersianDigits(jd.toString())} $monthName ${toPersianDigits(jy.toString())}"

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = surfaces.card,
        border = BorderStroke(1.dp, surfaces.outline),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = surfaces.card,
                    border = BorderStroke(1.dp, gateControlBorder()),
                ) {
                    Column(
                        modifier = Modifier
                            .width(44.dp)
                            .height(44.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(colors.primary)
                                .padding(vertical = 1.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = monthName,
                                style = MaterialTheme.typography.labelSmall,
                                fontSize = 9.sp,
                                color = colors.onPrimary,
                                maxLines = 1,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = toPersianDigits(jd.toString()),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = colors.onSurface,
                                maxLines = 1,
                            )
                        }
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = dateLabel,
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "تاریخ ثبت حواله",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant,
                    )
                }
            }
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = surfaces.input,
                border = BorderStroke(1.dp, gateControlBorder()),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .background(status.healthyContent, CircleShape),
                    )
                    Text(
                        text = formatShiftTime(now),
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.onSurface,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun GateEmptyState(isError: Boolean, onRetry: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val surfaces = AppThemeTokens.surfaceColors
    val status = AppThemeTokens.statusColors
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = if (isError) status.criticalContainer else surfaces.cardPure,
        contentColor = if (isError) status.criticalContent else colors.onSurfaceVariant,
        border = BorderStroke(
            width = 1.dp,
            color = if (isError) status.criticalBorder ?: surfaces.outline else gateControlBorder(),
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = if (isError) AppIcons.Warning else AppIcons.Person,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = if (isError) "دریافت نام سرشیفت‌ها ناموفق بود." else "برای این شعبه سرشیفت فعالی ثبت نشده است.",
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodySmall,
            )
            Surface(
                onClick = onRetry,
                shape = RoundedCornerShape(8.dp),
                color = surfaces.tile,
                contentColor = colors.onSurface,
                border = BorderStroke(1.dp, gateControlBorder()),
            ) {
                Box(
                    modifier = Modifier
                        .heightIn(min = 44.dp)
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("تلاش دوباره", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

@Composable
private fun SupervisorGrid(choices: List<ShiftSupervisor>, selected: String?, onSelect: (String) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = if (maxWidth < 280.dp) 1 else 2
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            choices.chunked(columns).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { lead ->
                        SupervisorChoice(lead.fullName, lead.id == selected, Modifier.weight(1f)) { onSelect(lead.id) }
                    }
                    if (row.size < columns) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun SupervisorChoice(
    name: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    substitute: Boolean = false,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val surfaces = AppThemeTokens.surfaceColors
    val border = gateControlBorder()

    if (substitute) {
        Surface(
            selected = selected,
            onClick = onClick,
            modifier = modifier,
            shape = RoundedCornerShape(12.dp),
            color = if (selected) colors.primaryContainer else surfaces.tile,
            contentColor = if (selected) colors.onPrimaryContainer else colors.onSurface,
            border = BorderStroke(1.dp, if (selected) colors.primary else border),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = AppIcons.PersonAdd,
                    contentDescription = null,
                    tint = if (selected) colors.primary else colors.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = name,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Icon(
                    imageVector = if (selected) AppIcons.ChevronUp else AppIcons.ChevronDown,
                    contentDescription = null,
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        return
    }

    val monogram = name.trim().firstOrNull()?.toString().orEmpty()
    Surface(
        selected = selected,
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = if (selected) colors.primaryContainer else surfaces.card,
        contentColor = if (selected) colors.onPrimaryContainer else colors.onSurface,
        border = BorderStroke(1.dp, if (selected) colors.primary else border),
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = 56.dp)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(
                shape = CircleShape,
                color = if (selected) colors.primary else surfaces.tile,
                contentColor = if (selected) colors.onPrimary else colors.onSurfaceVariant,
                modifier = Modifier.size(32.dp),
            ) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = monogram,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
            Text(
                text = name,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun RestoredDraftNotice(context: ActiveShiftContext, itemCount: Int, onResume: () -> Unit, onDiscard: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val surfaces = AppThemeTokens.surfaceColors
    val status = AppThemeTokens.statusColors
    val noticeBorder = status.healthyBorder ?: surfaces.outline
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = colors.primaryContainer,
        contentColor = colors.onPrimaryContainer,
        border = BorderStroke(1.dp, noticeBorder),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .fillMaxHeight()
                    .background(colors.primary),
            )
            Row(
                modifier = Modifier
                    .weight(1f)
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = surfaces.card,
                    contentColor = colors.primary,
                    border = BorderStroke(1.dp, noticeBorder),
                    modifier = Modifier.size(36.dp),
                ) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Icon(AppIcons.Restore, null, Modifier.size(18.dp))
                    }
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    Text(
                        text = "پیش‌نویس بازیابی شد",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${toPersianDigits(itemCount.toString())} قلم • ${context.shiftSlot.label}",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Surface(
                    onClick = onResume,
                    shape = RoundedCornerShape(8.dp),
                    color = surfaces.card,
                    contentColor = colors.onPrimaryContainer,
                    border = BorderStroke(1.dp, noticeBorder),
                ) {
                    Box(
                        modifier = Modifier
                            .heightIn(min = 44.dp)
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("ادامه", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    }
                }
                Surface(
                    onClick = onDiscard,
                    modifier = Modifier.size(44.dp),
                    shape = RoundedCornerShape(8.dp),
                    color = status.criticalContainer.copy(alpha = 0.7f),
                    contentColor = status.criticalContent,
                    border = BorderStroke(1.dp, status.criticalBorder ?: surfaces.outline),
                ) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Icon(AppIcons.Delete, "حذف پیش‌نویس", Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SupervisorDirectory(repository: InventoryRepository, branch: String) {
    var expanded by rememberSaveable(branch) { mutableStateOf(false) }
    var names by remember(branch) { mutableStateOf<List<ShiftSupervisor>?>(null) }
    var name by rememberSaveable(branch) { mutableStateOf("") }
    var revision by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme
    val surfaces = AppThemeTokens.surfaceColors
    val status = AppThemeTokens.statusColors
    LaunchedEffect(branch, revision) {
        repository.supervisors(branch).onSuccess { names = it; error = null }
            .onFailure { error = "دریافت فهرست ناموفق بود." }
    }
    fun change(action: suspend () -> Result<Unit>) {
        busy = true
        error = null
        scope.launch {
            action().onSuccess { name = ""; revision++ }.onFailure { error = "ذخیره تغییرات ناموفق بود." }
            busy = false
        }
    }

    RasadCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FlowRow(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = "سرشیفت‌های شعبه",
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.onSurface,
                )
                names?.let {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = status.healthyContainer,
                        contentColor = status.healthyContent,
                    ) {
                        Text(
                            text = toPersianDigits(it.size.toString()) + " سرشیفت فعال",
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                }
            }
            OutlinedButton(
                onClick = { expanded = !expanded },
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, surfaces.outline),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = surfaces.tile,
                    contentColor = colors.onSurface,
                ),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                modifier = Modifier.heightIn(min = 44.dp),
            ) {
                Text(if (expanded) "بستن" else "باز کردن", style = MaterialTheme.typography.labelSmall)
                Spacer(Modifier.width(4.dp))
                Icon(
                    imageVector = if (expanded) AppIcons.ChevronUp else AppIcons.ChevronDown,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
        if (expanded) {
            Spacer(Modifier.height(8.dp))
            if (names == null && error == null) ShiftSkeleton()
            if (names?.isEmpty() == true) {
                Text(
                    text = "هنوز سرشیفتی برای این شعبه ثبت نشده است.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 4.dp),
                )
            }
            names.orEmpty().forEach { person ->
                HorizontalDivider(color = surfaces.outline)
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = AppIcons.Person,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = colors.primary,
                    )
                    Text(
                        text = person.fullName,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurface,
                    )
                    TextButton(
                        enabled = !busy,
                        onClick = { change { repository.deactivateSupervisor(branch, person.id) } },
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.textButtonColors(contentColor = colors.error),
                        modifier = Modifier.heightIn(min = 44.dp),
                    ) { Text("غیرفعال", style = MaterialTheme.typography.labelMedium) }
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    label = { Text("نام سرشیفت") },
                    shape = RoundedCornerShape(12.dp),
                    colors = rasadFieldColors(),
                    modifier = Modifier.weight(1f),
                )
                Button(
                    enabled = name.isNotBlank() && !busy,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    modifier = Modifier.heightIn(min = 44.dp),
                    onClick = {
                        val value = name.trim()
                        change { repository.addSupervisor(branch, value) }
                    },
                ) { Text("افزودن", style = MaterialTheme.typography.labelMedium) }
            }
            error?.let {
                Spacer(Modifier.height(8.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = status.criticalContainer,
                    contentColor = status.criticalContent,
                    border = BorderStroke(1.dp, status.criticalBorder ?: surfaces.outline),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = it,
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedButton(
                            onClick = { revision++ },
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, surfaces.outline),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = surfaces.cardPure,
                                contentColor = status.criticalContent,
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier.heightIn(min = 44.dp),
                        ) {
                            Text("تلاش دوباره", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
    }
}

private enum class SummaryPeriod(val label: String, val days: Int?) {
    SEVEN_DAYS("۷ روزه", 7),
    FOURTEEN_DAYS("دوهفته‌ای", 14),
    THIRTY_DAYS("یک‌ماهه", 30),
    CUSTOM("دلخواه", null),
}

private fun jalaliToGregorianIso(input: String): String? {
    val normalized = normalizeToAsciiDigits(input).trim().replace('-', '/')
    val parts = normalized.split('/')
    if (parts.size != 3) return null
    val jy = parts[0].toIntOrNull() ?: return null
    val jm = parts[1].toIntOrNull() ?: return null
    val jd = parts[2].toIntOrNull() ?: return null
    if (jy !in 1200..1600 || jm !in 1..12) return null
    val maxDay = if (jm <= 6) 31 else 30
    if (jd !in 1..maxDay) return null
    val (gy, gm, gd) = jalaliToGregorian(jy, jm, jd)
    if (gregorianToJalali(gy, gm, gd) != Triple(jy, jm, jd)) return null
    return runCatching { LocalDate(gy, gm, gd).toString() }.getOrNull()
}

private fun jalaliToGregorian(jy: Int, jm: Int, jd: Int): Triple<Int, Int, Int> {
    val jy2 = jy + 1595
    var days = -355668 + (365 * jy2) + ((jy2 / 33) * 8) + (((jy2 % 33) + 3) / 4) + jd +
        (if (jm < 7) (jm - 1) * 31 else ((jm - 7) * 30) + 186)
    var gy = 400 * (days / 146097)
    days %= 146097
    if (days > 36524) {
        days -= 1
        gy += 100 * (days / 36524)
        days %= 36524
        if (days >= 365) days += 1
    }
    gy += 4 * (days / 1461)
    days %= 1461
    if (days > 365) {
        gy += (days - 1) / 365
        days = (days - 1) % 365
    }
    var gd = days + 1
    val leap = (gy % 4 == 0 && gy % 100 != 0) || gy % 400 == 0
    val monthLengths = intArrayOf(0, 31, if (leap) 29 else 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31)
    var gm = 0
    while (gm < 13 && gd > monthLengths[gm]) {
        gd -= monthLengths[gm]
        gm++
    }
    return Triple(gy, gm, gd)
}

@Composable
internal fun ConsolidatedFeed(repository: InventoryRepository, branch: String, refreshing: Boolean) {
    var lists by remember(branch) { mutableStateOf(emptyList<ShiftList>()) }
    var movements by remember(branch) { mutableStateOf(emptyList<StockMovementRecord>()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    val historyEntries = remember(movements, lists) { groupMovementsForHistory(movements, lists) }
    val hasVouchers = lists.isNotEmpty() || historyEntries.any { it is HistoryFeedEntry.ConsolidatedVoucher }
    var selectedPeriod by rememberSaveable(branch) { mutableStateOf(SummaryPeriod.SEVEN_DAYS) }
    val today = localShiftTime().date
    var customFrom by rememberSaveable(branch) {
        mutableStateOf(formatShiftDate(today.minus(6, DateTimeUnit.DAY).toString()))
    }
    var customTo by rememberSaveable(branch) { mutableStateOf(formatShiftDate(today.toString())) }
    var isExportingSummary by remember(branch) { mutableStateOf(false) }
    var feedback by remember(branch) { mutableStateOf<Pair<String, Boolean>?>(null) }
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val timeline = remember(lists) { buildShiftFeedTimeline(lists) }
    val customFromIso = remember(customFrom) { jalaliToGregorianIso(customFrom) }
    val customToIso = remember(customTo) { jalaliToGregorianIso(customTo) }
    val rangeError: String? = if (selectedPeriod == SummaryPeriod.CUSTOM) {
        val from = customFromIso
        val to = customToIso
        when {
            from == null || to == null -> "تاریخ شمسی را به شکل ۱۴۰۵/۰۹/۲۲ وارد کنید."
            from > to -> "تاریخ شروع باید پیش از تاریخ پایان باشد."
            else -> null
        }
    } else {
        null
    }
    val fromIso: String? = if (selectedPeriod == SummaryPeriod.CUSTOM) {
        customFromIso
    } else {
        today.minus((selectedPeriod.days ?: 7) - 1, DateTimeUnit.DAY).toString()
    }
    val toIso: String? = if (selectedPeriod == SummaryPeriod.CUSTOM) customToIso else today.toString()
    val rangeText = if (selectedPeriod == SummaryPeriod.CUSTOM) {
        "بازه: ${customFrom.ifBlank { "—" }} تا ${customTo.ifBlank { "—" }}"
    } else {
        "بازه: ${formatShiftDate(fromIso ?: today.toString())} تا ${formatShiftDate(today.toString())}"
    }

    suspend fun triggerCsvExport(fileName: String, csv: String) {
        if (exportCsvFile(fileName, csv)) {
            feedback = csvExportSuccessMessage to false
        } else {
            clipboard.setText(AnnotatedString(csv))
            feedback = "دانلود مستقیم در این دستگاه ممکن نشد؛ گزارش CSV در حافظه کپی شد." to false
        }
    }

    LaunchedEffect(branch, refreshing, retry) {
        loading = true
        val result = repository.shiftLists(branch)
        result.onSuccess { lists = it }
        val history = repository.getMovementHistory(limit = 100)
        history.onSuccess { movements = it }
        error = result.isFailure || history.isFailure
        loading = false
    }

    Column(modifier = Modifier.fillMaxSize()) {
        feedback?.let { (message, isError) ->
            InlineFeedbackBanner(
                message = message,
                isError = isError,
                onDismiss = { feedback = null },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "period-summary-export") {
                PeriodSummaryExportBar(
                    selectedPeriod = selectedPeriod,
                    rangeText = rangeText,
                    rangeError = rangeError,
                    customFrom = customFrom,
                    customTo = customTo,
                    onCustomFromChange = { customFrom = it },
                    onCustomToChange = { customTo = it },
                    isExporting = isExportingSummary,
                    onSelectPeriod = { selectedPeriod = it },
                    onExport = {
                        if (isExportingSummary || rangeError != null) return@PeriodSummaryExportBar
                        val from = fromIso ?: return@PeriodSummaryExportBar
                        val to = toIso ?: return@PeriodSummaryExportBar
                        isExportingSummary = true
                        feedback = null
                        scope.launch {
                            repository.shiftItemsInRange(branch, from, to)
                                .onSuccess { items ->
                                    if (items.isEmpty()) {
                                        feedback = "در این بازه زمانی حواله‌ای ثبت نشده است." to false
                                    } else {
                                        val rangeLabel = "${selectedPeriod.label} (${formatShiftDate(from)} تا ${formatShiftDate(to)})"
                                        val csv = buildPeriodSummaryCsv(rangeLabel, items)
                                        val suffix = selectedPeriod.days?.let { "${it}d" } ?: "custom"
                                        val fileName = "rasad-summary-$suffix-$to.csv"
                                        triggerCsvExport(fileName, csv)
                                    }
                                }
                                .onFailure {
                                    feedback = "دریافت گزارش بازه زمانی ناموفق بود." to true
                                }
                            isExportingSummary = false
                        }
                    },
                )
            }
            if (loading && !hasVouchers) {
                items(3) { RasadCard(Modifier.fillMaxWidth()) { ShiftSkeleton() } }
            } else if (error || !hasVouchers) {
                item(key = "feed-empty-or-error") {
                    RasadCard(Modifier.fillMaxWidth()) {
                        if (error) {
                            val status = AppThemeTokens.statusColors
                            val surfaces = AppThemeTokens.surfaceColors
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    "دریافت فهرست ناموفق بود.",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = status.criticalContent,
                                    modifier = Modifier.weight(1f),
                                )
                                OutlinedButton(
                                    onClick = { retry++ },
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(1.dp, surfaces.outline),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = surfaces.cardPure,
                                        contentColor = status.criticalContent,
                                    ),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    modifier = Modifier.heightIn(min = 44.dp),
                                ) { Text("تلاش دوباره", style = MaterialTheme.typography.labelSmall) }
                            }
                        } else {
                            Text(
                                "هنوز حواله‌ای ثبت نشده است.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            items(timeline, key = { it.key }) { entry ->
                when (entry) {
                    is ShiftFeedEntry.Shift -> ConsolidatedShiftCard(
                        list = entry.list,
                        repository = repository,
                        onExportCsv = ::triggerCsvExport,
                        onFeedback = { msg, isErr -> feedback = msg to isErr },
                    )
                    is ShiftFeedEntry.MissingGap -> MissingShiftGapBanner(entry)
                }
            }
            if (historyEntries.isNotEmpty()) {
                item(key = "movement-history-header") {
                    Text(
                        text = "تاریخچه حواله‌ها و گردش انبار",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
                items(historyEntries, key = { it.key }) { entry ->
                    when (entry) {
                        is HistoryFeedEntry.ConsolidatedVoucher -> ConsolidatedVoucherHistoryCard(entry)
                        is HistoryFeedEntry.SingleMovement -> SingleMovementHistoryRow(entry.movement)
                    }
                }
            }
        }
    }
}

@Composable
private fun ConsolidatedVoucherHistoryCard(entry: HistoryFeedEntry.ConsolidatedVoucher) {
    var expanded by remember(entry.batchId) { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val surfaces = AppThemeTokens.surfaceColors
    val status = AppThemeTokens.statusColors

    RasadCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(14.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = status.healthyContainer,
                    contentColor = status.healthyContent,
                ) {
                    Text(
                        text = entry.title,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
                Text(
                    text = "${toPersianDigits(entry.totalLines.toString())} قلم",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                )
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { expanded = !expanded }) {
                    Text(
                        text = if (expanded) "بستن" else "جزئیات",
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
            Text(
                text = entry.shiftDate?.let { "تاریخ شیفت: $it" } ?: "کد حواله: ${entry.batchId.take(8)}",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurface,
            )
            Text(
                text = "ثبت‌کننده: ${entry.reporterName}",
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
            )
            if (!entry.note.isNullOrBlank()) {
                Text(
                    text = entry.note.orEmpty(),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                )
            }
            if (expanded) {
                HorizontalDivider(color = surfaces.outline)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    entry.lines.forEach { line ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = line.itemName.ifBlank { line.itemId },
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurface,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = "${toPersianDigits(formatQuantity(kotlin.math.abs(line.deltaBase)))}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = status.criticalContent,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SingleMovementHistoryRow(movement: StockMovementRecord) {
    val colors = MaterialTheme.colorScheme
    val status = AppThemeTokens.statusColors
    val isNegative = movement.deltaBase < 0.0

    RasadCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = movement.itemName.ifBlank { movement.itemId },
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    color = colors.onSurface,
                )
                Text(
                    text = "${movement.movementType.toPersianLabel()} • ${formatShiftDate(movement.createdAtIso.orEmpty().take(10))}",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                )
            }
            Text(
                text = "${if (isNegative) "-" else "+"}${toPersianDigits(formatQuantity(kotlin.math.abs(movement.deltaBase)))}",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = if (isNegative) status.criticalContent else status.healthyContent,
            )
        }
    }
}

@Composable
private fun PeriodSummaryExportBar(
    selectedPeriod: SummaryPeriod,
    rangeText: String,
    rangeError: String?,
    customFrom: String,
    customTo: String,
    onCustomFromChange: (String) -> Unit,
    onCustomToChange: (String) -> Unit,
    isExporting: Boolean,
    onSelectPeriod: (SummaryPeriod) -> Unit,
    onExport: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    RasadCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "گزارش تجمیعی خروج کالا",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.onSurface,
                )
                Text(
                    text = rangeText,
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.onSurfaceVariant,
                )
            }
            RasadSegmentedSelector(
                options = SummaryPeriod.entries,
                selected = selectedPeriod,
                label = { it.label },
                onSelect = onSelectPeriod,
                enabled = !isExporting,
            )
            if (selectedPeriod == SummaryPeriod.CUSTOM) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CustomDateField(
                        label = "از تاریخ (شمسی)",
                        value = customFrom,
                        onValueChange = onCustomFromChange,
                        enabled = !isExporting,
                        modifier = Modifier.weight(1f),
                    )
                    CustomDateField(
                        label = "تا تاریخ (شمسی)",
                        value = customTo,
                        onValueChange = onCustomToChange,
                        enabled = !isExporting,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (rangeError != null) {
                    Text(
                        text = rangeError,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.error,
                    )
                }
            }
            Button(
                onClick = onExport,
                enabled = !isExporting && rangeError == null,
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
            ) {
                if (isExporting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = colors.onPrimary,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("در حال تهیه گزارش...", style = MaterialTheme.typography.labelLarge)
                } else {
                    Icon(AppIcons.Download, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("دانلود گزارش اکسل (CSV)", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
private fun CustomDateField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    enabled: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = colors.onSurface,
        )
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            OutlinedTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium,
                shape = RoundedCornerShape(12.dp),
                colors = rasadFieldColors(),
                enabled = enabled,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun MissingShiftGapBanner(gap: ShiftFeedEntry.MissingGap) {
    val status = AppThemeTokens.statusColors
    val surfaces = AppThemeTokens.surfaceColors
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = status.lowContainer,
        contentColor = status.lowContent,
        border = BorderStroke(1.dp, status.lowBorder ?: surfaces.outline),
    ) {
        Box {
            Spacer(
                Modifier
                    .matchParentSize()
                    .wrapContentWidth(Alignment.Start)
                    .width(4.dp)
                    .background(status.lowContent),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = AppIcons.Warning,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = status.lowContent,
                )
                Text(
                    text = gap.toPersianMessage(),
                    style = MaterialTheme.typography.labelMedium,
                    color = status.lowContent,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ConsolidatedShiftCard(
    list: ShiftList,
    repository: InventoryRepository,
    onExportCsv: suspend (fileName: String, csv: String) -> Unit,
    onFeedback: (message: String, isError: Boolean) -> Unit,
) {
    var expanded by rememberSaveable(list.branchId, list.date, list.slot.name) { mutableStateOf(false) }
    var details by remember(list.branchId, list.date, list.slot, list.lastUpdated, list.submissions) {
        mutableStateOf<List<ShiftItem>?>(null)
    }
    var detailsFailed by remember(list.branchId, list.date, list.slot, list.lastUpdated, list.submissions) {
        mutableStateOf(false)
    }
    var attempt by remember(list.branchId, list.date, list.slot) { mutableIntStateOf(0) }
    var isExporting by remember(list.branchId, list.date, list.slot) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(expanded, list, attempt) {
        if (expanded && details == null) {
            detailsFailed = false
            repository.shiftItems(list)
                .onSuccess { details = it }
                .onFailure { detailsFailed = true }
        }
    }

    val colors = MaterialTheme.colorScheme
    val surfaces = AppThemeTokens.surfaceColors
    val updated = remember(list.lastUpdated) { parseInstantOrNull(list.lastUpdated)?.let { localShiftTime(it) } }

    RasadClickableCard(onClick = { expanded = !expanded }, modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = "${list.slot.label} • ${formatShiftDate(list.date)}",
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.onSurface,
                        )
                        if (list.hasDelayedEntry) DelayedEntryBadge("با تأخیر")
                    }
                    Text(
                        text = toPersianDigits(list.submissions.toString()) + " حواله • " +
                            toPersianDigits(list.itemCount.toString()) + " کالا",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant,
                    )
                    Text(
                        text = "نام سرشیفت: " + list.supervisorName.ifBlank { "ثبت نشده" },
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurface,
                    )
                    updated?.let {
                        Text(
                            text = "آخرین بروزرسانی: " + formatShiftDate(it.date.toString()) + " • " + formatShiftTime(it),
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                        )
                    }
                }
                Surface(
                    modifier = Modifier.size(44.dp),
                    shape = RoundedCornerShape(8.dp),
                    color = Color.Transparent,
                    contentColor = colors.onSurfaceVariant,
                ) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (expanded) AppIcons.ChevronUp else AppIcons.ChevronDown,
                            contentDescription = if (expanded) "بستن جزئیات شیفت" else "باز کردن جزئیات شیفت",
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
            if (expanded) {
                ConsolidatedItems(details = details, failed = detailsFailed, onRetry = { attempt++ })
            }
            OutlinedButton(
                onClick = {
                    if (isExporting) return@OutlinedButton
                    isExporting = true
                    scope.launch {
                        val itemsResult = details?.let { Result.success(it) } ?: repository.shiftItems(list)
                        itemsResult
                            .onSuccess { items ->
                                details = items
                                detailsFailed = false
                                if (items.isEmpty()) {
                                    onFeedback("قلمی برای این شیفت ثبت نشده است.", false)
                                } else {
                                    val csv = buildShiftCsv(list, items)
                                    val fileName = "rasad-shift-${list.date}-${list.slot.name.lowercase()}.csv"
                                    onExportCsv(fileName, csv)
                                }
                            }
                            .onFailure {
                                onFeedback("دریافت اقلام شیفت برای خروجی اکسل ناموفق بود.", true)
                            }
                        isExporting = false
                    }
                },
                enabled = !isExporting,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, surfaces.outline),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = surfaces.cardPure,
                    contentColor = colors.onSurface,
                ),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 44.dp),
            ) {
                if (isExporting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = colors.primary,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("در حال آماده‌سازی...", style = MaterialTheme.typography.labelMedium)
                } else {
                    Icon(AppIcons.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("دانلود اکسل", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

@Composable
private fun ConsolidatedItems(details: List<ShiftItem>?, failed: Boolean, onRetry: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val surfaces = AppThemeTokens.surfaceColors
    when {
        failed -> OutlinedButton(
            onClick = onRetry,
            shape = RoundedCornerShape(8.dp),
            border = BorderStroke(1.dp, surfaces.outline),
            colors = ButtonDefaults.outlinedButtonColors(
                containerColor = surfaces.cardPure,
                contentColor = colors.onSurface,
            ),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            modifier = Modifier.heightIn(min = 44.dp),
        ) { Text("تلاش دوباره", style = MaterialTheme.typography.labelMedium) }
        details == null -> ShiftSkeleton()
        details.isEmpty() -> Text(
            text = "قلمی برای این شیفت ثبت نشده است.",
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
        )
        else -> {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = surfaces.input,
                border = BorderStroke(1.dp, surfaces.outline),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                ) {
                    details.forEachIndexed { index, item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(
                                text = item.name,
                                modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = toPersianDigits(formatQuantity(item.quantity)) + " " + item.unit,
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.onSurface,
                            )
                        }
                        if (index < details.lastIndex) {
                            HorizontalDivider(thickness = Dp.Hairline, color = surfaces.outline)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun DelayedEntryBadge(label: String = "ثبت با تأخیر") {
    val status = AppThemeTokens.statusColors
    ShiftPill(label, container = status.lowContainer, foreground = status.lowContent, icon = AppIcons.Warning)
}

@Composable
private fun ShiftPill(
    label: String, container: Color = MaterialTheme.colorScheme.surfaceVariant,
    foreground: Color = MaterialTheme.colorScheme.onSurfaceVariant, icon: ImageVector? = null,
) {
    Surface(shape = RoundedCornerShape(50), color = container, contentColor = foreground) {
        Row(
            Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            icon?.let { Icon(it, null, Modifier.size(14.dp)) }
            Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun ShiftSkeleton() {
    val surfaces = AppThemeTokens.surfaceColors
    Column(
        Modifier
            .fillMaxWidth()
            .semantics { progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate },
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth().height(68.dp),
            shape = RoundedCornerShape(12.dp),
            color = surfaces.card,
            border = BorderStroke(1.dp, surfaces.outline),
        ) {}
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            repeat(2) {
                Surface(
                    modifier = Modifier.weight(1f).height(56.dp),
                    shape = RoundedCornerShape(12.dp),
                    color = surfaces.card,
                    border = BorderStroke(1.dp, surfaces.outline),
                ) {}
            }
        }
    }
}
