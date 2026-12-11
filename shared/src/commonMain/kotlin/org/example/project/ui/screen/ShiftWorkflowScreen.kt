package org.example.project.ui.screen

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import org.example.project.data.InventoryRepository
import org.example.project.domain.model.*
import org.example.project.domain.util.*
import org.example.project.theme.AppThemeTokens
import org.example.project.ui.components.AppIcons
import org.example.project.ui.components.RasadCard
import org.example.project.ui.components.RasadClickableCard
import org.example.project.ui.components.rasadFieldColors
import org.example.project.ui.state.PilotViewModel
import org.example.project.ui.state.SupervisorDraftState

@Composable
internal fun ShiftWorkspace(
    session: UserSession, repository: InventoryRepository, vm: PilotViewModel,
    draft: SupervisorDraftState, error: String?,
    content: @Composable (shiftHeader: @Composable () -> Unit) -> Unit,
) {
    val branch = session.activeBranchId
    if (branch == null) {
        GateCanvas {
            Text("شعبه فعال در دسترس نیست.", style = MaterialTheme.typography.titleMedium)
            TextButton(onClick = vm::signOut, shape = RoundedCornerShape(12.dp)) { Text("خروج") }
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
    LaunchedEffect(branch, date, period) {
        vm.restoreShift(session.profile.id, branch, date, period)
        ready = true
    }
    if (!ready) {
        GateCanvas { ShiftSkeleton() }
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
        var isDelayed by remember(current) { mutableStateOf(current?.isDelayed == true) }
        var delayedDate by remember(current) {
            mutableStateOf(current?.takeIf { it.isDelayed }?.let { LocalDate.parse(it.shiftDateIso) })
        }
        val selectedDate = delayedDate?.takeIf { isDelayed }?.coerceAtMost(today) ?: today
        var reload by remember { mutableIntStateOf(0) }
        var choices by remember { mutableStateOf(emptyList<ShiftSupervisor>()) }
        var loading by remember { mutableStateOf(true) }
        var loadError by remember { mutableStateOf(false) }
        LaunchedEffect(branch, reload) {
            loading = true
            val result = repository.supervisors(branch)
            choices = result.getOrDefault(emptyList())
            loadError = result.isFailure
            loading = false
        }
        val person = choices.firstOrNull { it.id == selected }
        val canConfirm = if (substituteSelected) customName.isNotBlank() else person != null
        GateCanvas {
            Column(
                Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                        Icon(AppIcons.Warehouse, null, Modifier.padding(10.dp).size(24.dp),
                            tint = MaterialTheme.colorScheme.primary)
                    }
                    Text("ثبت سریع حواله", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
                    TextButton(
                        onClick = { if (changing) changing = false else vm.signOut() },
                        shape = RoundedCornerShape(12.dp),
                    ) { Text(if (changing) "بازگشت" else "خروج") }
                }
                ShiftPill(formatShiftDate(date) + " • " + formatShiftTime(now), icon = AppIcons.History)
                Text("نام سرشیفت", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (loading) ShiftSkeleton() else {
                        SupervisorGrid(choices, selected) { id ->
                            selected = id
                            substituteSelected = false
                        }
                        if (choices.isEmpty()) {
                            Text(
                                if (loadError) "دریافت نام سرشیفت‌ها ناموفق بود." else "برای این شعبه سرشیفت فعالی ثبت نشده است.",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            TextButton(onClick = { reload++ }, shape = RoundedCornerShape(10.dp)) { Text("تلاش دوباره") }
                        }
                    }
                    SupervisorChoice(
                        "غیبت سرشیفت (ثبت نام جایگزین)", substituteSelected, Modifier.fillMaxWidth(),
                        tonal = true, onClick = { selected = null; substituteSelected = true },
                    )
                }
                if (substituteSelected) {
                    OutlinedTextField(
                        value = customName, onValueChange = { customName = it },
                        label = { Text("نام و نام خانوادگی ثبت‌کننده") }, singleLine = true,
                        shape = RoundedCornerShape(12.dp), colors = rasadFieldColors(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                ShiftSegmentedSelector(slot.label) { label -> slot = ShiftSlot.entries.first { it.label == label } }
                DelayedEntryDatePicker(
                    isDelayed = isDelayed,
                    today = today,
                    selectedDate = selectedDate,
                    onDelayedChange = { enabled ->
                        isDelayed = enabled
                        if (!enabled) delayedDate = null
                    },
                    onDateChange = { delayedDate = it },
                )
                if (changing && draft.draftLines.isNotEmpty()) {
                    Text("اقلام پیش‌نویس به شیفت انتخاب‌شده منتقل می‌شوند.", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
            }
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = {
                    val name = if (substituteSelected) customName.trim() else person?.fullName.orEmpty()
                    if (name.isNotBlank()) {
                        vm.confirmShift(
                            ActiveShiftContext(branch, selectedDate.toString(), slot, person?.id, name, period,
                                isDelayed = isDelayed),
                        )
                        changing = false
                    }
                },
                enabled = canConfirm, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 14.dp),
            ) {
                Text(
                    text = if (isDelayed) "تأیید و شروع ثبت با تأخیر (${slot.label})" else "تأیید و شروع ثبت (${slot.label})",
                    style = MaterialTheme.typography.labelLarge,
                    textAlign = TextAlign.Center,
                )
            }
        }
        return
    }
    content {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(AppIcons.Person, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                    FlowRow(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        itemVerticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = current.supervisorName,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        ShiftBadge(current.shiftSlot)
                        if (current.isDelayed) DelayedEntryBadge("با تأخیر • ${formatShiftDate(current.shiftDateIso)}")
                    }
                    Surface(
                        onClick = { changing = true },
                        enabled = !draft.isSubmitting && !draft.restored,
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.surface,
                        contentColor = if (!draft.isSubmitting && !draft.restored) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                        },
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Text(
                            text = "تغییر",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                        )
                    }
                }
            }
            if (draft.restored) RestoredDraftNotice(current, draft.draftLines.size, vm::resumeDraft, vm::discardDraft)
        }
    }
}

@Composable
private fun DelayedEntryDatePicker(
    isDelayed: Boolean,
    today: LocalDate,
    selectedDate: LocalDate,
    onDelayedChange: (Boolean) -> Unit,
    onDateChange: (LocalDate) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val status = AppThemeTokens.statusColors
    val shape = RoundedCornerShape(12.dp)
    Surface(shape = shape, color = colors.surfaceVariant) {
        Row(
            modifier = Modifier.fillMaxWidth()
                .toggleable(value = isDelayed, role = Role.Switch, onValueChange = onDelayedChange)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("ثبت با تأخیر (تاریخ یا شیفت قبلی)", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
            Switch(checked = isDelayed, onCheckedChange = null)
        }
    }
    if (isDelayed) {
        Surface(
            shape = shape,
            color = status.lowContainer,
            border = BorderStroke(1.dp, status.lowContent.copy(alpha = 0.3f)),
        ) {
            Column(Modifier.fillMaxWidth().padding(12.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("دیروز" to today.minus(1, DateTimeUnit.DAY),
                        "پریروز" to today.minus(2, DateTimeUnit.DAY), "امروز" to today).forEach { (label, target) ->
                        FilterChip(
                            selected = selectedDate == target,
                            onClick = { onDateChange(target) },
                            label = { Text(label) },
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { onDateChange(selectedDate.minus(1, DateTimeUnit.DAY)) }) {
                        Text("روز قبل")
                    }
                    Text(
                        text = formatShiftDate(selectedDate.toString()),
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.titleSmall,
                        textAlign = TextAlign.Center,
                    )
                    TextButton(
                        onClick = { onDateChange(selectedDate.plus(1, DateTimeUnit.DAY)) },
                        enabled = selectedDate < today,
                    ) { Text("روز بعد") }
                }
                Metadata(
                    AppIcons.Warning,
                    "این حواله با برچسب «ثبت با تأخیر» در پنل مدیر ثبت می‌شود.",
                    color = status.lowContent,
                )
            }
        }
    }
}

@Composable
private fun GateCanvas(content: @Composable ColumnScope.() -> Unit) {
    Box(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
            .safeDrawingPadding().imePadding().padding(16.dp),
        contentAlignment = Alignment.Center,
    ) {
        RasadCard(
            Modifier.widthIn(max = 480.dp).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 24.dp),
            content = content,
        )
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
    name: String, selected: Boolean, modifier: Modifier, tonal: Boolean = false, onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        selected = selected,
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = when {
            selected -> colors.primaryContainer
            tonal -> colors.surfaceVariant.copy(alpha = 0.55f)
            else -> colors.surface
        },
        contentColor = if (selected) colors.primary else colors.onSurface,
        border = BorderStroke(1.dp, if (selected) colors.outline else colors.outlineVariant),
    ) {
        Row(
            Modifier.heightIn(min = 48.dp).padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(if (selected) AppIcons.Check else AppIcons.Person, null, Modifier.size(18.dp))
            Text(name, style = MaterialTheme.typography.labelLarge, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium)
        }
    }
}

@Composable
private fun RestoredDraftNotice(context: ActiveShiftContext, itemCount: Int, onResume: () -> Unit, onDiscard: () -> Unit) {
    val status = AppThemeTokens.statusColors
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = status.lowContainer,
        contentColor = status.lowContent,
        border = BorderStroke(1.dp, status.lowContent.copy(alpha = 0.3f)),
    ) {
        Box {
            Spacer(Modifier.matchParentSize().wrapContentWidth(Alignment.Start).width(3.dp).background(status.lowContent))
            FlowRow(
                modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 6.dp, top = 2.dp, bottom = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(AppIcons.Warning, null, Modifier.size(16.dp))
                    Column {
                        Text("پیش‌نویس بازیابی شد", style = MaterialTheme.typography.labelLarge)
                        Text("${toPersianDigits(itemCount.toString())} قلم • ${context.shiftSlot.label}",
                            style = MaterialTheme.typography.bodySmall, color = status.lowContent.copy(alpha = 0.8f))
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Button(onClick = onResume, shape = RoundedCornerShape(50),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp)) { Text("ادامه") }
                    TextButton(onClick = onDiscard, contentPadding = PaddingValues(horizontal = 8.dp),
                        colors = ButtonDefaults.textButtonColors(contentColor = status.lowContent)) { Text("حذف") }
                }
            }
        }
    }
}

@Composable
internal fun SupervisorDirectory(repository: InventoryRepository, branch: String) {
    var expanded by rememberSaveable(branch) { mutableStateOf(false) }
    var names by remember(branch) { mutableStateOf<List<ShiftSupervisor>?>(null) }
    var name by rememberSaveable(branch) { mutableStateOf("") }
    var revision by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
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

    RasadCard(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("سرشیفت‌های شعبه", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                names?.let { ShiftPill(toPersianDigits(it.size.toString()) + " سرشیفت فعال") }
            }
            TextButton(onClick = { expanded = !expanded }, shape = RoundedCornerShape(8.dp)) {
                Text(if (expanded) "بستن" else "باز کردن")
                Spacer(Modifier.width(4.dp))
                Icon(if (expanded) AppIcons.ChevronUp else AppIcons.ChevronDown, null, Modifier.size(16.dp))
            }
        }
        if (expanded) {
            Spacer(Modifier.height(8.dp))
            if (names == null && error == null) ShiftSkeleton()
            if (names?.isEmpty() == true) {
                Text(
                    text = "هنوز سرشیفتی برای این شعبه ثبت نشده است.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 4.dp),
                )
            }
            names.orEmpty().forEach { person ->
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(AppIcons.Person, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                    Text(person.fullName, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    TextButton(
                        enabled = !busy,
                        onClick = { change { repository.deactivateSupervisor(branch, person.id) } },
                        shape = RoundedCornerShape(8.dp),
                    ) { Text("غیرفعال") }
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = name, onValueChange = { name = it }, singleLine = true,
                    label = { Text("نام سرشیفت") }, shape = RoundedCornerShape(12.dp),
                    colors = rasadFieldColors(), modifier = Modifier.weight(1f),
                )
                Button(
                    enabled = name.isNotBlank() && !busy,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                    onClick = {
                        val value = name.trim()
                        change { repository.addSupervisor(branch, value) }
                    },
                ) { Text("افزودن") }
            }
            error?.let {
                Spacer(Modifier.height(6.dp))
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                TextButton(onClick = { revision++ }, shape = RoundedCornerShape(8.dp)) { Text("تلاش دوباره") }
            }
        }
    }
}

@Composable
internal fun ConsolidatedFeed(repository: InventoryRepository, branch: String, refreshing: Boolean) {
    var lists by remember(branch) { mutableStateOf(emptyList<ShiftList>()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    LaunchedEffect(branch, refreshing, retry) {
        loading = true
        val result = repository.shiftLists(branch)
        result.onSuccess { lists = it }
        error = result.isFailure
        loading = false
    }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (loading && lists.isEmpty()) {
            items(3) { RasadCard(Modifier.fillMaxWidth()) { ShiftSkeleton() } }
        } else if (error || (!loading && lists.isEmpty())) {
            item {
                RasadCard(Modifier.fillMaxWidth()) {
                    if (error) {
                        Text("دریافت فهرست ناموفق بود.", style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error)
                        TextButton(onClick = { retry++ }, shape = RoundedCornerShape(8.dp)) { Text("تلاش دوباره") }
                    } else {
                        Text("هنوز حواله‌ای ثبت نشده است.", style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        items(lists, key = { it.date + it.slot.name }) { list -> ConsolidatedShiftCard(list, repository) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ConsolidatedShiftCard(list: ShiftList, repository: InventoryRepository) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    RasadClickableCard(onClick = { expanded = !expanded }, modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowRow(
                    Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    ShiftBadge(list.slot)
                    if (list.hasDelayedEntry) DelayedEntryBadge()
                    ShiftPill(formatShiftDate(list.date))
                    ShiftPill(toPersianDigits(list.submissions.toString()) + " حواله • " +
                        toPersianDigits(list.itemCount.toString()) + " کالا")
                }
                Icon(if (expanded) AppIcons.ChevronUp else AppIcons.ChevronDown,
                    if (expanded) "بستن اقلام" else "نمایش اقلام", Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Metadata(AppIcons.Person, "نام سرشیفت: " + list.supervisorName.ifBlank { "ثبت نشده" })
                val updated = remember(list.lastUpdated) { parseInstantOrNull(list.lastUpdated)?.let { localShiftTime(it) } }
                updated?.let {
                    Metadata(AppIcons.History, "آخرین بروزرسانی: " + formatShiftDate(it.date.toString()) + " • " + formatShiftTime(it))
                }
            }
            if (expanded) {
                HorizontalDivider(thickness = Dp.Hairline, color = MaterialTheme.colorScheme.outlineVariant)
                ConsolidatedItems(list, repository)
            }
        }
    }
}

@Composable
private fun ConsolidatedItems(list: ShiftList, repository: InventoryRepository) {
    var details by remember(list) { mutableStateOf<List<ShiftItem>?>(null) }
    var failed by remember(list) { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(list, attempt) {
        failed = false
        repository.shiftItems(list).onSuccess { details = it }.onFailure { failed = true }
    }
    when {
        failed -> TextButton(onClick = { attempt++ }, shape = RoundedCornerShape(8.dp)) { Text("تلاش دوباره") }
        details == null -> ShiftSkeleton()
        details.orEmpty().isEmpty() -> Text(
            text = "قلمی برای این شیفت ثبت نشده است.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        else -> {
            val rows = details.orEmpty()
            rows.forEachIndexed { index, item ->
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = item.name,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = toPersianDigits(formatQuantity(item.quantity)) + " " + item.unit,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                if (index < rows.lastIndex) {
                    HorizontalDivider(thickness = Dp.Hairline, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                }
            }
        }
    }
}

@Composable
private fun ShiftBadge(slot: ShiftSlot) {
    val colors = MaterialTheme.colorScheme
    val morning = slot == ShiftSlot.MORNING
    ShiftPill(slot.label, if (morning) colors.primaryContainer else colors.secondaryContainer,
        if (morning) colors.primary else colors.onSecondaryContainer)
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
private fun Metadata(icon: ImageVector, label: String, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(icon, null, Modifier.size(16.dp), tint = color)
        Text(label, style = MaterialTheme.typography.bodySmall, color = color)
    }
}

@Composable
private fun ShiftSkeleton() {
    Column(
        Modifier.fillMaxWidth().semantics { progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate },
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Surface(modifier = Modifier.fillMaxWidth(0.65f).height(24.dp), shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surfaceVariant) {}
        Surface(modifier = Modifier.fillMaxWidth(0.85f).height(16.dp), shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surfaceVariant) {}
    }
}
