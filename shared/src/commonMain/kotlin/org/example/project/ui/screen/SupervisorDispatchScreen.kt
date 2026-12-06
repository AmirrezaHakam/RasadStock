package org.example.project.ui.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.TextButton
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.example.project.domain.model.CatalogItem
import org.example.project.domain.model.DispatchDraftLine
import org.example.project.domain.util.formatQuantity
import org.example.project.domain.util.toPersianDigits
import org.example.project.ui.state.SupervisorDraftState

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SupervisorDispatchScreen(
    userName: String,
    catalog: List<CatalogItem>,
    categories: List<String>,
    draft: SupervisorDraftState,
    isCatalogLoading: Boolean,
    errorMessage: String?,
    successMessage: String?,
    onRefresh: () -> Unit,
    onLogout: () -> Unit,
    onShiftChange: (String) -> Unit,
    onSearchChange: (String) -> Unit,
    onCategoryChange: (String?) -> Unit,
    onAddPreset: (CatalogItem, org.example.project.domain.model.UnitPreset) -> Unit,
    onAddCustom: (CatalogItem, String) -> Unit,
    onRemoveDraftLine: (String) -> Unit,
    onNoteChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onClearMessages: () -> Unit,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val customInputs = remember { mutableStateMapOf<String, String>() }

    LaunchedEffect(errorMessage, successMessage) {
        val message = errorMessage ?: successMessage
        if (message != null) {
            snackbarHostState.showSnackbar(message)
            onClearMessages()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("ثبت حواله شیفت") },
                actions = {
                    Text(
                        text = userName,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                    TextButton(onClick = onRefresh) { Text("به‌روزرسانی") }
                    TextButton(onClick = onLogout) { Text("خروج") }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Text("انتخاب شیفت", style = MaterialTheme.typography.titleMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SupervisorDraftState.SHIFT_OPTIONS.forEach { option ->
                        FilterChip(
                            selected = draft.shiftLabel == option,
                            onClick = { onShiftChange(option) },
                            label = { Text(option) },
                        )
                    }
                }
            }

            item {
                OutlinedTextField(
                    value = draft.searchQuery,
                    onValueChange = onSearchChange,
                    label = { Text("جستجوی کالا") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )
            }

            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = draft.categoryFilter == null,
                        onClick = { onCategoryChange(null) },
                        label = { Text("همه دسته‌ها") },
                    )
                    categories.forEach { category ->
                        FilterChip(
                            selected = draft.categoryFilter == category,
                            onClick = { onCategoryChange(category) },
                            label = { Text(category) },
                        )
                    }
                }
            }

            if (isCatalogLoading) {
                item { Text("در حال بارگذاری فهرست کالا...", modifier = Modifier.padding(8.dp)) }
            }

            items(catalog, key = { it.id }) { item ->
                CatalogItemCard(
                    item = item,
                    customValue = customInputs[item.id] ?: "",
                    onCustomValueChange = { customInputs[item.id] = it },
                    onAddPreset = { preset -> onAddPreset(item, preset) },
                    onAddCustom = {
                        onAddCustom(item, customInputs[item.id] ?: "")
                        customInputs[item.id] = ""
                    },
                )
            }

            item {
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                DraftSummaryCard(
                    draftLines = draft.draftLines,
                    note = draft.note,
                    isSubmitting = draft.isSubmitting,
                    onNoteChange = onNoteChange,
                    onRemoveLine = onRemoveDraftLine,
                    onSubmit = onSubmit,
                )
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CatalogItemCard(
    item: CatalogItem,
    customValue: String,
    onCustomValueChange: (String) -> Unit,
    onAddPreset: (org.example.project.domain.model.UnitPreset) -> Unit,
    onAddCustom: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(item.name, style = MaterialTheme.typography.titleMedium)
            Text(
                "${item.category} | واحد پایه: ${item.baseUnit}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (item.presets.isNotEmpty()) {
                Text("افزودن سریع:", style = MaterialTheme.typography.bodySmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    item.presets.forEach { preset ->
                        AssistChip(
                            onClick = { onAddPreset(preset) },
                            label = { Text("+ ${preset.label}") },
                        )
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = customValue,
                    onValueChange = onCustomValueChange,
                    label = { Text("مقدار (${item.baseUnit})") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                Button(onClick = onAddCustom) {
                    Text("افزودن")
                }
            }
        }
    }
}

@Composable
private fun DraftSummaryCard(
    draftLines: List<DispatchDraftLine>,
    note: String,
    isSubmitting: Boolean,
    onNoteChange: (String) -> Unit,
    onRemoveLine: (String) -> Unit,
    onSubmit: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                "پیش‌نویس حواله (${toPersianDigits(draftLines.size.toString())} قلم)",
                style = MaterialTheme.typography.titleMedium,
            )
            if (draftLines.isEmpty()) {
                Text(
                    "هنوز کالایی به حواله اضافه نشده است.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                draftLines.forEach { line ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(line.itemName, style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "${line.displaySummary} (${toPersianDigits(formatQuantity(line.quantityBase))} ${line.baseUnit})",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        TextButton(onClick = { onRemoveLine(line.itemId) }) {
                            Text("حذف")
                        }
                    }
                    HorizontalDivider()
                }
            }

            OutlinedTextField(
                value = note,
                onValueChange = onNoteChange,
                label = { Text("یادداشت شیفت (اختیاری)") },
                modifier = Modifier.fillMaxWidth(),
            )

            Button(
                onClick = onSubmit,
                enabled = !isSubmitting && draftLines.isNotEmpty(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (isSubmitting) "در حال ثبت..." else "ثبت نهایی حواله شیفت")
            }
        }
    }
}
