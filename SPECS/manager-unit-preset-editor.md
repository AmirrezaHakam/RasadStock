# Manager Unit Preset Editor Spec (`item_unit_presets`)

## 1. Current State & Gaps

### Database Schema (`supabase/migrations/001_schema.sql`)

Table `public.item_unit_presets`:

| Column | Type | Constraints / Default |
|---|---|---|
| `id` | `uuid` | `primary key default gen_random_uuid()` |
| `item_id` | `uuid` | `not null references public.items(id) on delete cascade` |
| `label` | `text` | `not null` |
| `multiplier_to_base` | `numeric` | `not null check (multiplier_to_base > 0)` |
| `sort_order` | `int` | `not null default 0` |

### Grants & RLS (`002_rls.sql`, `004_multi_branch.sql`)

- **Table grants (`002_rls.sql`):** `grant select, insert, update, delete on public.items, public.item_unit_presets to authenticated;`
- **RLS status:** Enabled on `public.item_unit_presets` (`004_multi_branch.sql`).
- **Policies (`004_multi_branch.sql`):**
  - `SELECT` (`"members read branch presets"`): allowed when `exists (select 1 from public.items i where i.id = item_id and public.is_branch_member(i.branch_id))`.
  - `INSERT` (`"admins insert presets"`): `with check (public.is_admin())`.
  - `UPDATE` (`"admins update presets"`): `using (public.is_admin()) with check (public.is_admin())`.
  - `DELETE` (`"admins delete presets"`): `using (public.is_admin())`.
- **Helper (`004_multi_branch.sql`):** `public.is_admin()` evaluates `public.current_user_role() in ('admin', 'manager')` (checks `branch_memberships.role = 'admin'` or `profiles.role = 'manager'`).
- **RLS Verdict:** **No RLS blocker.** Authenticated managers/admins already have full `SELECT`, `INSERT`, `UPDATE`, and `DELETE` access on `public.item_unit_presets`. No SQL migration is required to unblock this feature.

### Schema & Query Review Notes

- **Query shape:** `loadPresets(itemIds)` issues one batched `IN` query ordered by `sort_order` (no N+1). Single-row `INSERT`, `UPDATE`, and `DELETE` filter by `(item_id, id)` (`id` is PK).
- **Uniqueness & indexing:** Postgres does not currently enforce `UNIQUE (item_id, lower(trim(label)))` or a composite index `(item_id, sort_order)`. Duplicate labels will be guarded in the repository layer; if a DB unique index is added later, existing rows must be checked for duplicates first.
- **Ledger isolation:** Neither `stock_movements` (`001_schema.sql`, `011_shift_vouchers.sql`) nor `shift_voucher_items` (`011_shift_vouchers.sql`) references `item_unit_presets`. Both store canonical `base_unit` quantities (`delta_base` / `qty_base`).

### Existing Implementation & Concrete Gaps

Currently implemented: `addUnitPreset` and `deleteUnitPreset` across `InventoryRepository`, `FakeInventoryRepository`, `SupabaseInventoryRepository`, `PilotViewModel`, and `CatalogPresetEditor` inside `AdminInventoryTab.kt`.

Gaps to close in Phases 2–3:
1. **No Edit/Update flow:** Managers can only add or delete presets; editing `label` or `multiplier_to_base` is missing in repository, ViewModel, UI state, and `CatalogPresetEditor`.
2. **No Duplicate Label Guard:** Adding (or updating) a preset does not reject duplicate labels on the same item.
3. **No Live Conversion Preview:** `CatalogPresetEditor` does not show `هر ۱ <label> = <multiplier> <base_unit>` while typing, and existing preset rows display `"در واحد پایه"` instead of the item's `baseUnit`.
4. **Swallowed Repository Errors:** `PilotViewModel.changeCatalogPresets` replaces all failures with a generic message instead of surfacing `error.userMessage(...)`.
5. **Preset Visibility on Item List:** `AdminItemCard` and `AdminItemRow` do not indicate preset count, making it harder to spot items missing quick-count presets.

---

## 2. Domain & Validation Rules

### Allowed Fields & Constraints

| Field | Editable | Validation Rule |
|---|---|---|
| `id` | No | Client-generated `kotlin.uuid.Uuid` on create; immutable on update. |
| `itemId` | No | Must belong to the authenticated manager's active branch; immutable on update. |
| `label` | Yes | `label.trim()` must be non-blank and `<= 60` characters. |
| `multiplierToBase` | Yes | Parsed via `parsePositiveNumber(rawInput)` (normalizes Persian `۰-۹`, Arabic `٠-٩`, Arabic decimal `٫`, strips `,`/`٬`/spaces). Must satisfy `isFinite() && value > 0.0`. |
| `sortOrder` | Optional | Non-negative `Int` (`>= 0`). Create assigns `(existing.maxOfOrNull { it.sortOrder } ?: 0) + 1`. Update preserves existing `sortOrder` when `null`. |

### Duplicate Label Rule

- Compare labels using `normalizeSearchText(label)` (trims whitespace, normalizes Persian/Arabic digits to ASCII, unifies Arabic `ي`/`ك` to Persian `ی`/`ک`, lowercases).
- **Add:** Reject if any existing preset on `itemId` matches the normalized label.
- **Update:** Reject if any *other* preset (`id != presetId`) on `itemId` matches the normalized label.
- **Error message:** `"پریست با نام «${trimmedLabel}» قبلاً برای این کالا ثبت شده است."`

### Historical Ledger Immutability (Hard Guarantee)

- Adding, editing, or deleting a preset in `item_unit_presets` **MUST NEVER** issue any `INSERT`, `UPDATE`, or `DELETE` on `stock_movements`, `shift_dispatches`, or `shift_voucher_items`.
- Historical quantities remain stored in canonical `base_unit`; preset edits affect future shift entries and UI conversion labels only.

### Explicit Exclusions

- No changes to supervisor dispatch conversion math or `shift_vouchers` / `stock_movements`.
- No drag-and-drop reordering UI in this phase (`sortOrder` is preserved on edit).
- No SQL schema migration or RLS modification.

---

## 3. Repository & ViewModel Contract

### `InventoryRepository`

Keep existing `addUnitPreset` and `deleteUnitPreset`; add `updateUnitPreset`:

```kotlin
suspend fun addUnitPreset(
    itemId: String,
    label: String,
    multiplierToBase: Double,
): Result<UnitPreset>

suspend fun updateUnitPreset(
    itemId: String,
    presetId: String,
    label: String,
    multiplierToBase: Double,
    sortOrder: Int? = null,
): Result<UnitPreset>

suspend fun deleteUnitPreset(
    itemId: String,
    presetId: String,
): Result<Unit>
```

### `FakeInventoryRepository`

- `addUnitPreset`: Enforce admin + active branch item (`requirePresetItemIndex`), non-blank `<= 60` char trimmed label, `multiplierToBase.isFinite() && multiplierToBase > 0`, and no duplicate normalized label on `itemId`. Append and keep `item.presets` sorted by `sortOrder`.
- `updateUnitPreset`: Enforce admin + active branch item, verify `presetId` exists on `itemId` (else fail `"پریست مورد نظر پیدا نشد."`), validate `label`, `multiplierToBase`, `sortOrder?.let { require(it >= 0) }`, and duplicate normalized label excluding `presetId`. Replace preset, sort by `sortOrder`, return updated `UnitPreset`.
- `deleteUnitPreset`: Unchanged (admin + active branch item check, remove by `presetId`).

### `SupabaseInventoryRepository`

- `addUnitPreset`: Keep `requirePresetItem(itemId)` and `loadPresets(listOf(itemId))`; add `<= 60` char and duplicate normalized-label check before `insert(preset)`.
- `updateUnitPreset`:
  1. `requirePresetItem(itemId)` (verifies admin session + item belongs to active branch).
  2. Validate trimmed `label` (non-blank, `<= 60`), `multiplierToBase.isFinite() && multiplierToBase > 0`, and `sortOrder == null || sortOrder >= 0`.
  3. Load `existing = loadPresets(listOf(itemId))[itemId].orEmpty()`, find `target = existing.firstOrNull { it.id == presetId }` (else fail `"پریست مورد نظر پیدا نشد."`), check `existing.none { it.id != presetId && normalizeSearchText(it.label) == normalizeSearchText(trimmed) }`.
  4. Execute `client.from(TABLE_ITEM_UNIT_PRESETS).update({ set("label", trimmed); set("multiplier_to_base", multiplierToBase); set("sort_order", nextSortOrder) }) { filter { eq("item_id", itemId); eq("id", presetId) } }`.
  5. Return `target.copy(label = trimmed, multiplierToBase = multiplierToBase, sortOrder = nextSortOrder)`.

### `PilotUiState` & `PilotViewModel`

- **`CatalogEditorState` additions:**
  - `val editingPresetId: String? = null` (`null` = add mode, non-null = editing that preset).
- **`AdminInventoryActions` additions:**
  - `val onBeginEditPreset: (UnitPreset) -> Unit`
  - `val onCancelEditPreset: () -> Unit`
  - `val onSavePreset: () -> Unit` (kept alongside `onAddPreset` or `onAddPreset` delegates to `saveCatalogPreset()`).
- **`PilotViewModel` methods:**
  - `fun beginEditCatalogPreset(preset: UnitPreset)`: sets `editingPresetId = preset.id`, `presetLabel = preset.label`, `presetMultiplier = formatConversionQuantity(preset.multiplierToBase)`, `presetError = null`.
  - `fun cancelEditCatalogPreset()`: clears `editingPresetId = null`, `presetLabel = ""`, `presetMultiplier = ""`, `presetError = null`.
  - `fun saveCatalogPreset()`: validates trimmed label (`<= 60`), `parsePositiveNumber(editor.presetMultiplier)`, and client-side duplicate normalized label (excluding `editingPresetId`). Calls `repository.addUnitPreset(...)` when `editingPresetId == null` or `repository.updateUnitPreset(...)` when non-null.
  - Keep `fun addCatalogPreset()` delegating to `saveCatalogPreset()` (or add path) for test compatibility.
  - `fun deleteCatalogPreset(presetId: String)`: if `editingPresetId == presetId`, clears edit fields on success.
- **State update policy (Confirmed Write, Non-Optimistic):**
  - While in-flight: `isChangingPresets = true`, `presetError = null` (blocks duplicate taps via `editor.isBusy`).
  - On success: updates `state.catalog`, `state.admin.items`, and `state.admin.editor.presets` (sorted via `sortedPresets()`) in memory without a redundant full-catalog network reload; resets `editingPresetId = null`, `presetLabel = ""`, `presetMultiplier = ""`.
  - On failure: leaves `catalog`, `admin.items`, and `editor.presets` untouched; preserves `presetLabel`, `presetMultiplier`, and `editingPresetId` for retry; sets `presetError = error.userMessage("ذخیره تغییرات پریست ناموفق بود.")`.

---

## 4. Minimal RTL UI Contract

### Entry Point (`AdminInventoryTab.kt`)

- Existing `CatalogEditorDialog` launched via `ویرایش` on `AdminItemCard` (compact) and `AdminItemRow` (wide table).
- Display preset count in item metadata on `AdminItemCard` / `AdminItemRow` (e.g., `"۲ پریست"` when non-empty) so managers can identify items with/without presets at a glance.
- Inside `CatalogEditorDialog`:
  - When `editor.isEditing`: render `CatalogPresetEditor`.
  - When creating a new item (`!editor.isEditing`): render a concise muted helper note (`"پس از ذخیره کالا می‌توانید واحدهای شمارش سریع تعریف کنید."`).

### `CatalogPresetEditor` Fields & Live Preview

- **Preset list rows:**
  - Show `preset.label` and subtitle `"هر ۱ ${preset.label} = ${toPersianDigits(formatConversionQuantity(preset.multiplierToBase))} ${editor.unit}"`.
  - Highlight the active row with `colors.primary` border when `editor.editingPresetId == preset.id`.
  - Row actions (`heightIn(min = 44.dp)`): `ویرایش` (`onBeginEditPreset`) and `حذف` (`onDeletePreset`, `status.criticalContent`).
- **Input fields:**
  - `نام پریست`: RTL `OutlinedTextField`, `singleLine = true`, placeholder `"مثلاً کارتن یا بسته"`.
  - `ضریب تبدیل`: LTR-wrapped `OutlinedTextField` (`KeyboardType.Decimal`), `singleLine = true`, suffix `editor.unit`.
- **Live preview string:**
  - Visible whenever `editor.presetLabel.isNotBlank()` and `parsePositiveNumber(editor.presetMultiplier) != null`:
  - Exact format: `"هر ۱ ${editor.presetLabel.trim()} = ${toPersianDigits(formatConversionQuantity(multiplier))} ${editor.unit}"` (using `formatConversionQuantity` + `toPersianDigits` consistent with `UnitConversion.kt`).
- **Submit / Cancel controls:**
  - Add mode: full-width `OutlinedButton` `"افزودن پریست"`.
  - Edit mode: row with `"انصراف"` (`onCancelEditPreset`) + `"ذخیره تغییرات"` (`onSavePreset`).

### Edge States

- **Empty:** Muted `surfaces.tile` card: `"هنوز پریستی برای این کالا ثبت نشده است."`
- **Loading / Busy (`editor.isChangingPresets`):** `CircularProgressIndicator` inside submit button; all inputs and row `ویرایش`/`حذف` buttons disabled.
- **Validation error:** Inline `MaterialTheme.colorScheme.error` label below inputs (blank label, non-positive/invalid multiplier, `> 60` chars, duplicate label).
- **Network / Server failure:** Inline `MaterialTheme.colorScheme.error` label with `error.userMessage(...)`; typed input and `editingPresetId` preserved for retry.

### Design System Token Compliance

- Strictly reuse `MaterialTheme.colorScheme`, `MaterialTheme.typography` (Vazirmatn + `tnum`), `AppThemeTokens.surfaceColors` (`card`, `cardPure`, `tile`, `outline`), `AppThemeTokens.statusColors`, `rasadFieldColors()`, `AppIcons.*`, `RoundedCornerShape(12.dp)` / `(8.dp)`, and `heightIn(min = 44.dp)` minimum touch targets. No hardcoded hex colors or custom font styles.

---

## 5. Phase 2 & Phase 3 File Allowlist & Verification Plan

### Phase 2 (Implementation) Allowlist

- `shared/src/commonMain/kotlin/org/example/project/data/InventoryRepository.kt`
- `shared/src/commonMain/kotlin/org/example/project/data/FakeInventoryRepository.kt`
- `shared/src/commonMain/kotlin/org/example/project/data/SupabaseInventoryRepository.kt`
- `shared/src/commonMain/kotlin/org/example/project/domain/util/UnitConversion.kt` (optional pure helper for preset preview formatting)
- `shared/src/commonMain/kotlin/org/example/project/ui/state/PilotUiState.kt`
- `shared/src/commonMain/kotlin/org/example/project/ui/state/PilotViewModel.kt`
- `shared/src/commonMain/kotlin/org/example/project/ui/screen/AdminInventoryTab.kt`
- `shared/src/commonMain/kotlin/org/example/project/App.kt`

### Phase 3 (Tests & Verification) Allowlist

- `shared/src/commonTest/kotlin/org/example/project/data/FakeInventoryRepositoryTest.kt`
- `shared/src/commonTest/kotlin/org/example/project/ui/PilotViewModelTest.kt`
- `shared/src/commonTest/kotlin/org/example/project/domain/util/UnitConversionTest.kt`

### Acceptance & Test Cases

1. **Happy path (Add + Edit + Delete):** Manager adds `"۱ کارتن"` with `"۱۲"`, edits to `"۱ کارتن بزرگ"` with `"۲۴"` (Persian digits), verifies `sortOrder` preserved and live preview string `"هر ۱ کارتن بزرگ = ۲۴ <baseUnit>"`, then deletes it.
2. **Validation rejections:** Rejects blank label, `> 60` char label, `0`, `-5`, `NaN`, `Infinity`, non-numeric input, and duplicate normalized label (including Arabic/Persian `ي`/`ی` and digit variants) on both add and edit.
3. **Edit self-label allowed:** Updating a preset's multiplier while keeping its own label succeeds.
4. **Auth & branch isolation:** Non-admin (`supervisor`) and cross-branch `itemId` fail on `addUnitPreset`, `updateUnitPreset`, and `deleteUnitPreset`.
5. **Failure preserves draft:** Simulated repository failure surfaces error message in `presetError`, preserves typed fields and `editingPresetId`, and leaves `catalog` / `admin.items` unchanged.
6. **Ledger immutability:** Existing `stock_movements` and `shift_voucher_items` remain untouched after preset add/update/delete.

### Verification Gates

```powershell
.\gradlew.bat :shared:testDebugUnitTest
.\gradlew.bat :shared:wasmJsTest
.\gradlew.bat :androidApp:assembleDebug
.\gradlew.bat :webApp:wasmJsBrowserDistribution
```
