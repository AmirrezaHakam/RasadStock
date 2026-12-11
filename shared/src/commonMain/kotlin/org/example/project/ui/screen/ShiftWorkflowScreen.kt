package org.example.project.ui.screen

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.example.project.data.InventoryRepository
import org.example.project.domain.model.*
import org.example.project.domain.util.*
import org.example.project.ui.state.PilotViewModel
import org.example.project.ui.state.SupervisorDraftState

@Composable
internal fun ShiftWorkspace(
    session: UserSession, repository: InventoryRepository, vm: PilotViewModel,
    draft: SupervisorDraftState, error: String?, content: @Composable () -> Unit,
) {
    val branch = session.activeBranchId
    if (branch == null) {
        Text("شعبه فعال در دسترس نیست.")
        TextButton(onClick = vm::signOut) { Text("خروج") }
        return
    }
    val now by produceState(localShiftTime()) {
        while (true) {
            value = localShiftTime()
            delay(15_000)
        }
    }
    val date = now.date.toString()
    val period = ShiftSlot.atHour(now.hour)
    var ready by remember { mutableStateOf(false) }
    var changing by remember { mutableStateOf(false) }
    LaunchedEffect(branch, date, period) {
        vm.restoreShift(session.profile.id, branch, date, period)
        ready = true
    }
    if (!ready) return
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
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Column(Modifier.widthIn(max = 540.dp).fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("ثبت سریع", style = MaterialTheme.typography.headlineSmall)
                Text(formatShiftDate(date) + " • " + formatShiftTime(now))
                Text("نام سرشیفت", style = MaterialTheme.typography.titleMedium)
                choices.forEach { supervisor ->
                    FilterChip(
                        selected = selected == supervisor.id,
                        onClick = {
                            selected = supervisor.id
                            substituteSelected = false
                        },
                        label = { Text(supervisor.fullName) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    )
                }
                FilterChip(
                    selected = substituteSelected,
                    onClick = {
                        selected = null
                        substituteSelected = true
                    },
                    label = { Text("غیبت سرشیفت (ثبت نام جایگزین)") },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                )
                if (substituteSelected) {
                    OutlinedTextField(
                        value = customName,
                        onValueChange = { customName = it },
                        label = { Text("نام و نام خانوادگی ثبت‌کننده") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (loading) CircularProgressIndicator()
                else if (choices.isEmpty()) {
                    Text(if (loadError) "دریافت نام سرشیفت‌ها ناموفق بود." else "برای این شعبه سرشیفت فعالی ثبت نشده است.")
                    TextButton(onClick = { reload++ }) { Text("تلاش دوباره") }
                }
                ShiftSegmentedSelector(slot.label) { label -> slot = ShiftSlot.entries.first { it.label == label } }
                if (changing && draft.draftLines.isNotEmpty()) Text("اقلام پیش‌نویس به شیفت انتخاب‌شده منتقل می‌شوند.")
                if (error != null) Text(error, color = MaterialTheme.colorScheme.error)
            }
            Button(onClick = {
                val name = if (substituteSelected) customName.trim() else person?.fullName.orEmpty()
                if (name.isNotBlank()) {
                    vm.confirmShift(ActiveShiftContext(branch, date, slot, person?.id, name, period))
                    changing = false
                }
            }, enabled = canConfirm, modifier = Modifier.widthIn(max = 540.dp).fillMaxWidth()) {
                Text("تأیید و شروع ثبت (${slot.label})")
            }
            TextButton(onClick = { if (changing) changing = false else vm.signOut() }) {
                Text(if (changing) "بازگشت" else "خروج")
            }
        }
        return
    }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        AssistChip(onClick = { changing = true }, enabled = !draft.isSubmitting && !draft.restored,
            modifier = Modifier.padding(horizontal = 16.dp),
            label = { Text("${current.supervisorName} • ${current.shiftSlot.label} • تغییر") })
        if (draft.restored) {
            OutlinedCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                Column(Modifier.padding(12.dp)) {
                    Text("پیش‌نویس ذخیره‌نشده بازیابی شد")
                    Text(formatShiftDate(current.shiftDateIso) + " • " + current.shiftSlot.label)
                    Row {
                        Button(onClick = vm::resumeDraft) { Text("ادامه ثبت") }
                        TextButton(onClick = vm::discardDraft) { Text("کنار گذاشتن پیش‌نویس") }
                    }
                }
            }
        }
        Box(Modifier.weight(1f)) { content() }
    }

}

@Composable
internal fun SupervisorDirectory(repository: InventoryRepository, branch: String) {
    var names by remember { mutableStateOf(emptyList<ShiftSupervisor>()) }
    var name by remember { mutableStateOf("") }
    var revision by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(revision) {
        repository.supervisors(branch).onSuccess { names = it }.onFailure { error = "دریافت فهرست ناموفق بود." }
    }
    fun change(action: suspend () -> Result<Unit>) {
        busy = true
        error = null
        scope.launch {
            action().onSuccess { name = ""; revision++ }.onFailure { error = "ذخیره تغییرات ناموفق بود." }
            busy = false
        }
    }
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("سرشیفت‌های شعبه", style = MaterialTheme.typography.titleMedium)
            names.forEach { person ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(person.fullName, Modifier.weight(1f))
                    TextButton(enabled = !busy, onClick = { change { repository.deactivateSupervisor(branch, person.id) } }) {
                        Text("غیرفعال کردن")
                    }
                }
            }
            OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("نام سرشیفت") })
            Button(enabled = name.isNotBlank() && !busy, onClick = {
                val value = name.trim()
                change { repository.addSupervisor(branch, value) }
            }) { Text("افزودن سرشیفت") }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }
}

@Composable
internal fun ConsolidatedFeed(repository: InventoryRepository, branch: String, refreshing: Boolean) {
    var lists by remember { mutableStateOf(emptyList<ShiftList>()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    LaunchedEffect(refreshing, retry) {
        loading = true
        val result = repository.shiftLists(branch)
        result.onSuccess { lists = it }
        error = result.isFailure
        loading = false
    }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            when {
                loading -> CircularProgressIndicator()
                error -> TextButton(onClick = { retry++ }) { Text("دریافت فهرست ناموفق بود • تلاش دوباره") }
                lists.isEmpty() -> Text("هنوز حواله‌ای ثبت نشده است.")
            }
        }
        items(lists, key = { it.date + it.slot.name }) { list ->
            var expanded by remember { mutableStateOf(false) }
            OutlinedCard(onClick = { expanded = !expanded }, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SuggestionChip(onClick = { expanded = !expanded }, label = { Text(list.slot.label) })
                    Text("نام سرشیفت: " + list.supervisorName.ifBlank { "ثبت نشده" })
                    Text("تاریخ شمسی: " + formatShiftDate(list.date))
                    val updated = parseInstantOrNull(list.lastUpdated)?.let { localShiftTime(it) }
                    if (updated != null) Text("آخرین بروزرسانی: " + formatShiftDate(updated.date.toString()) + " • " + formatShiftTime(updated))
                    Text(toPersianDigits(list.submissions.toString()) + " حواله • " + toPersianDigits(list.itemCount.toString()) + " کالا")
                    if (expanded) {
                        var details by remember(list) { mutableStateOf<List<ShiftItem>?>(null) }
                        var failed by remember(list) { mutableStateOf(false) }
                        var attempt by remember { mutableIntStateOf(0) }
                        LaunchedEffect(list, attempt) {
                            failed = false
                            repository.shiftItems(list).onSuccess { details = it }.onFailure { failed = true }
                        }
                        when {
                            failed -> TextButton(onClick = { attempt++ }) { Text("تلاش دوباره") }
                            details == null -> CircularProgressIndicator()
                            else -> details.orEmpty().forEach {
                                Text("${it.name} • ${toPersianDigits(formatQuantity(it.quantity))} ${it.unit}")
                            }
                        }
                    }
                }
            }
        }
    }
}
