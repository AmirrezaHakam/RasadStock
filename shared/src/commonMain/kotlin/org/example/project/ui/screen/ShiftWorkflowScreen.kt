package org.example.project.ui.screen

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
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
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.minus
import org.example.project.data.InventoryRepository
import org.example.project.domain.model.*
import org.example.project.domain.util.*
import org.example.project.platform.csvExportSuccessMessage
import org.example.project.platform.exportCsvFile
import org.example.project.theme.AppThemeTokens
import org.example.project.ui.components.AppIcons
import org.example.project.ui.components.InlineFeedbackBanner
import org.example.project.ui.components.RasadCard
import org.example.project.ui.components.RasadClickableCard
import org.example.project.ui.components.RasadSegmentedSelector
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
                        vm.confirmShift(ActiveShiftContext(branch, date, slot, person?.id, name, period))
                        changing = false
                    }
                },
                enabled = canConfirm, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 14.dp),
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

private enum class SummaryPeriod(val days: Int, val label: String) {
    SEVEN_DAYS(7, "۷ روزه"),
    FOURTEEN_DAYS(14, "دوهفته‌ای"),
    THIRTY_DAYS(30, "یک‌ماهه"),
}

@Composable
internal fun ConsolidatedFeed(repository: InventoryRepository, branch: String, refreshing: Boolean) {
    var lists by remember(branch) { mutableStateOf(emptyList<ShiftList>()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    var selectedPeriod by rememberSaveable(branch) { mutableStateOf(SummaryPeriod.SEVEN_DAYS) }
    var isExportingSummary by remember(branch) { mutableStateOf(false) }
    var feedback by remember(branch) { mutableStateOf<Pair<String, Boolean>?>(null) }
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val timeline = remember(lists) { buildShiftFeedTimeline(lists) }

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
        error = result.isFailure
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
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(key = "period-summary-export") {
                PeriodSummaryExportBar(
                    selectedPeriod = selectedPeriod,
                    isExporting = isExportingSummary,
                    onSelectPeriod = { selectedPeriod = it },
                    onExport = {
                        if (isExportingSummary) return@PeriodSummaryExportBar
                        isExportingSummary = true
                        feedback = null
                        val today = localShiftTime().date
                        val fromDate = today.minus(selectedPeriod.days - 1, DateTimeUnit.DAY)
                        val fromIso = fromDate.toString()
                        val toIso = today.toString()
                        scope.launch {
                            repository.shiftItemsInRange(branch, fromIso, toIso)
                                .onSuccess { items ->
                                    if (items.isEmpty()) {
                                        feedback = "در این بازه زمانی حواله‌ای ثبت نشده است." to false
                                    } else {
                                        val rangeLabel = "${selectedPeriod.label} (${formatShiftDate(fromIso)} تا ${formatShiftDate(toIso)})"
                                        val csv = buildPeriodSummaryCsv(rangeLabel, items)
                                        val fileName = "rasad-summary-${selectedPeriod.days}d-$toIso.csv"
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
            if (loading && lists.isEmpty()) {
                items(3) { RasadCard(Modifier.fillMaxWidth()) { ShiftSkeleton() } }
            } else if (error || (!loading && lists.isEmpty())) {
                item(key = "feed-empty-or-error") {
                    RasadCard(Modifier.fillMaxWidth()) {
                        if (error) {
                            Text(
                                "دریافت فهرست ناموفق بود.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error,
                            )
                            TextButton(onClick = { retry++ }, shape = RoundedCornerShape(8.dp)) { Text("تلاش دوباره") }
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
        }
    }
}

@Composable
private fun PeriodSummaryExportBar(
    selectedPeriod: SummaryPeriod,
    isExporting: Boolean,
    onSelectPeriod: (SummaryPeriod) -> Unit,
    onExport: () -> Unit,
) {
    val today = localShiftTime().date
    val fromDate = today.minus(selectedPeriod.days - 1, DateTimeUnit.DAY)
    RasadCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "گزارش تجمیعی خروج کالا",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "بازه: ${formatShiftDate(fromDate.toString())} تا ${formatShiftDate(today.toString())}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            RasadSegmentedSelector(
                options = SummaryPeriod.entries,
                selected = selectedPeriod,
                label = { it.label },
                onSelect = onSelectPeriod,
                enabled = !isExporting,
            )
            Button(
                onClick = onExport,
                enabled = !isExporting,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (isExporting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("در حال تهیه گزارش...", style = MaterialTheme.typography.labelLarge)
                } else {
                    Icon(AppIcons.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("دانلود گزارش اکسل (CSV)", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
private fun MissingShiftGapBanner(gap: ShiftFeedEntry.MissingGap) {
    val status = AppThemeTokens.statusColors
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = status.lowContainer,
        contentColor = status.lowContent,
        border = BorderStroke(1.dp, status.lowContent.copy(alpha = 0.3f)),
    ) {
        Box {
            Spacer(
                Modifier
                    .matchParentSize()
                    .wrapContentWidth(Alignment.Start)
                    .width(3.dp)
                    .background(status.lowContent),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = AppIcons.Warning,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = status.lowContent,
                )
                Text(
                    text = gap.toPersianMessage(),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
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

    RasadClickableCard(onClick = { expanded = !expanded }, modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FlowRow(
                    Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    ShiftBadge(list.slot)
                    if (list.hasDelayedEntry) DelayedEntryBadge()
                    ShiftPill(formatShiftDate(list.date))
                    ShiftPill(
                        toPersianDigits(list.submissions.toString()) + " حواله • " +
                            toPersianDigits(list.itemCount.toString()) + " کالا",
                    )
                }
                Icon(
                    if (expanded) AppIcons.ChevronUp else AppIcons.ChevronDown,
                    if (expanded) "بستن اقلام" else "نمایش اقلام",
                    Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Metadata(AppIcons.Person, "نام سرشیفت: " + list.supervisorName.ifBlank { "ثبت نشده" })
                val updated = remember(list.lastUpdated) { parseInstantOrNull(list.lastUpdated)?.let { localShiftTime(it) } }
                updated?.let {
                    Metadata(AppIcons.History, "آخرین بروزرسانی: " + formatShiftDate(it.date.toString()) + " • " + formatShiftTime(it))
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = if (expanded) "بستن اقلام" else "مشاهده اقلام",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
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
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    if (isExporting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("در حال آماده‌سازی...", style = MaterialTheme.typography.labelMedium)
                    } else {
                        Icon(AppIcons.Download, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("دانلود اکسل", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
            if (expanded) {
                HorizontalDivider(thickness = Dp.Hairline, color = MaterialTheme.colorScheme.outlineVariant)
                ConsolidatedItems(details = details, failed = detailsFailed, onRetry = { attempt++ })
            }
        }
    }
}

@Composable
private fun ConsolidatedItems(details: List<ShiftItem>?, failed: Boolean, onRetry: () -> Unit) {
    when {
        failed -> TextButton(onClick = onRetry, shape = RoundedCornerShape(8.dp)) { Text("تلاش دوباره") }
        details == null -> ShiftSkeleton()
        details.isEmpty() -> Text(
            text = "قلمی برای این شیفت ثبت نشده است.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        else -> {
            details.forEachIndexed { index, item ->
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
                if (index < details.lastIndex) {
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
