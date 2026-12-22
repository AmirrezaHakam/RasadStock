# RasadStock (`رصد انبار`) — Application Screens & UI Contract Inventory

> **Branch:** `feat/stitch-redesign`  
> **Scope:** Code-verified audit of every user-facing screen, gate, tab, panel, modal, and shared UI primitive in `:shared` (`shared/src/commonMain/kotlin/org/example/project/`), plus the target redesign contract for Stitch.  
> **Routing:** State-driven directly inside `App()` (`shared/src/commonMain/kotlin/org/example/project/App.kt`) with no external navigation library.  
> **Status Legend:** `IMPLEMENTED` = present in current `.kt` code; `PARTIAL` = present with missing sub-feature; `PLANNED` = not yet implemented in current code (target for redesign pass).

---

## 1. Platform, RTL & Theme Baseline

- **Targets:** Android (`:androidApp`, `minSdk = 26`) and Web (`:webApp`, `wasmJs` + `js`).
- **Global RTL:** `AppTheme` (`theme/AppTheme.kt`) wraps the UI tree in `CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl)`.
- **Typography:** `Vazirmatn` loaded via `vazirmatnFamily()` from `Res.font.vazirmatn_regular`, `vazirmatn_medium`, and `vazirmatn_bold`, with `fontFeatureSettings = "tnum"` on all styles.
- **Digits & Dates:** Pure Kotlin Jalali formatting (`formatShiftDate`, `localShiftTime`) and Persian digit display (`toPersianDigits`); Persian/Arabic digits normalized to ASCII before parsing.
- **Color Palette (`theme/Color.kt`):**
  - Core: `WarmPaper` (`#F4F3EE`), `CrispSurface` (`#FFFFFF`), `SoftCanvas` (`#ECEAE3`), `Timberwolf` (`#DAD7CD`), `Sage` (`#A3B18A`), `HunterGreen` (`#3A5A40`), `FernGreen` (`#588157`), `PineForest` (`#344E41`), `MutedPine` (`#52665B`), `SageTint` (`#E6ECDF`).
  - Status (`AppStatusColors`): Critical (`#A6342E` on `#F9E2E0`), Low (`#9A5B00` on `#F8EDD6`), Healthy (`#588157` on `#E6ECDF`).
- **Dark/Light Mode:** `PLANNED` — `AppTheme.kt` currently supplies only `AppLightColorScheme` and `DefaultAppStatusColors` with no dark color scheme or runtime theme toggle state.

---

## 2. Navigation Graph

```mermaid
flowchart TD
    Launch["AuthState.Loading: RasadLaunchLoader"] -->|session == null| Login["LoginScreen"]
    Launch -->|session != null, !isAdmin| ShiftGate["ShiftWorkspace (Branch / Supervisor Gate)"]
    Launch -->|session != null, isAdmin| Manager["ManagerDashboardScreen"]

    Login -->|onSignIn success| Role{"session.isAdmin"}
    Role -->|false| ShiftGate
    Role -->|true| Manager

    ShiftGate -->|activeBranchId == null| NoBranch["No-Branch Fallback (خروج)"]
    ShiftGate -->|context == null or تغییر| GateForm["Supervisor + ShiftSlot Form"]
    GateForm -->|تأیید و شروع ثبت| Dispatch["SupervisorDispatchScreen"]
    Dispatch -->|تغییر in shiftHeader| GateForm
    Dispatch -->|Compact <900dp: مشاهده رسید| DraftSheet["ModalBottomSheet: DraftReceiptContent"]

    Manager -->|Tab 0: وضعیت موجودی| StockHealth["StockHealthTab"]
    Manager -->|Tab 1: تاریخچه حواله‌ها| Feed["ConsolidatedFeed"]
    Manager -->|Tab 2: سفارش دوهفته‌ای| Order["OrderTab"]
    Manager -->|Tab 3: مدیریت کالا| Admin["AdminInventoryTab"]

    StockHealth -->|BarChart icon| Outflow["Dialog: ItemOutflowSheetDialog"]
    StockHealth -->|شارژ / تعدیل| Adjust["AlertDialog: AdjustmentDialog"]
    Admin -->|کالای جدید / ویرایش| CatalogDlg["AlertDialog: CatalogEditorDialog"]
```

---

## 3. Screen-by-Screen Audit (Verified Against Current Composables)

### 3.0 Launch Splash — `RasadLaunchLoader`
- **File:** `ui/components/DesignSystem.kt` (rendered by `App.kt` when `AuthState.Loading`)
- **Elements:** Animated `88.dp` sliding warehouse door canvas, title `رصد انبار`, subtitle `در حال بارگذاری...`.

### 3.1 Authentication — `LoginScreen`
- **File:** `ui/screen/LoginScreen.kt`
- **Role Access:** Unauthenticated (`AuthState.LoggedOut`, `AuthState.SigningIn`).
- **Layout:** Centered `RasadCard` (`maxWidth = 440.dp`, scrollable, `systemBarsPadding` + `imePadding`):
  1. Warehouse icon badge (`56.dp`), title `رصد انبار`, subtitle `سامانه پایش موجودی و ثبت حواله شیفت شعبه`.
  2. Conditional error banner (`errorContainer` + `AppIcons.Warning` + `errorMessage`).
  3. `RoleTabSwitcher` (`RasadSegmentedSelector`): **`مسئول شیفت`** (`SUPERVISOR`) | **`مدیر شعبه`** (`MANAGER`).
  4. `CredentialsForm`: helper text `ایمیل و رمز عبور حساب خود را وارد کنید.`, `OutlinedTextField` (`ایمیل یا نام کاربری`), `OutlinedTextField` (`رمز عبور`), primary `Button` (`ورود مسئول شیفت` / `ورود مدیر شعبه`) with inline spinner when `isLoading`.
- **Notes / Gaps:**
  - No quick-demo login button exists in current `LoginScreen.kt`.
  - Only `errorMessage` is passed in; `successMessage` (e.g. post-logout confirmation) is not rendered.

### 3.2 Shift Selection & Supervisor Gate — `ShiftWorkspace`
- **File:** `ui/screen/ShiftWorkflowScreen.kt`
- **Role Access:** `STAFF` / `SUPERVISOR` (`!session.isAdmin`).
- **Layout & Sub-states:**
  - No branch (`activeBranchId == null`): `GateCanvas` with `شعبه فعال در دسترس نیست.` and `خروج`.
  - Restoring (`!ready`): `GateCanvas` with `ShiftSkeleton`.
  - Gate Form (`current == null || changing`):
    - Header (`ثبت سریع حواله`) + top-end `بازگشت` (if changing) or `خروج`.
    - Live Jalali clock pill (`ShiftPill`, refreshed every 15s).
    - `SupervisorGrid` (1 col `< 280.dp`, 2 cols `>= 280.dp`) + `غیبت سرشیفت (ثبت نام جایگزین)` tonal tile + conditional `نام و نام خانوادگی ثبت‌کننده` field.
    - `ShiftSegmentedSelector`: `شیفت صبح` / `شیفت شب`.
    - Transfer notice when changing with non-empty draft lines.
    - Primary CTA: `تأیید و شروع ثبت (${slot.label})`.
  - Shift Header slot passed into `SupervisorDispatchScreen`: supervisor name, `ShiftBadge`, optional `DelayedEntryBadge`, `تغییر` pill (disabled when `isSubmitting || isPending || restored`), and conditional `RestoredDraftNotice` (`پیش‌نویس بازیابی شد`, `ادامه` / `حذف`).

### 3.3 Supervisor Dispatch Workspace — `SupervisorDispatchScreen`
- **File:** `ui/screen/SupervisorDispatchScreen.kt`
- **Role Access:** `STAFF` / `SUPERVISOR` (`!session.isAdmin`).
- **Layout:**
  - `AppTopBar` (`roleLabel = null`, refresh, logout guarded by `!draft.isSubmitting`).
  - `shiftHeader` slot + conditional `InlineFeedbackBanner`.
  - Responsive breakpoint at `900.dp`:
    - Wide (`>= 900.dp`): `64%` `CatalogWorkspaceColumn` (2-col grid) + `36%` sticky `RasadCard` with `DraftReceiptContent`.
    - Compact (`< 900.dp`): 1-col `CatalogWorkspaceColumn` + bottom `MobileStickyDraftBar` opening `ModalBottomSheet` (`DraftReceiptContent`).
  - `CatalogItemCard`: title, base unit, category pill, conditional green `در رسید: <qty> <unit>` pill + delete button, unit preset chips (`FlowRow`), and `−` / decimal `OutlinedTextField` / `+` action row.
  - All mutating controls are disabled when `draft.isSubmitting || draft.isPending`.
- **Modal 3A — `DraftReceiptContent` & `DelayedEntryDatePicker`:**
  - Header (`رسید حواله شیفت`, shift label, optional `DelayedEntryBadge`, `<N> قلم` pill).
  - Scrollable lines list (`heightIn(max = 260.dp)`) or empty box (`هنوز کالایی به حواله اضافه نشده است.`).
  - Optional note (`یادداشت شیفت (اختیاری)`).
  - Delayed entry toggle (`ثبت با تأخیر (تاریخ یا شیفت قبلی)`) with quick chips (`دیروز`, `پریروز`, `امروز`), day stepper (`روز قبل` / `روز بعد`), `ShiftSlot` segmented selector, and warning footer.
  - Primary CTA text: `ثبت نهایی حواله شیفت` | `ثبت نهایی با تأخیر` | `پیگیری ثبت حواله` (when `isPending`) | `در حال ثبت حواله...` (when `isSubmitting`).

### 3.4 Manager Dashboard Shell — `ManagerDashboardScreen`
- **File:** `ui/screen/ManagerDashboardScreen.kt`
- **Role Access:** `MANAGER` / `ADMIN` (`session.isAdmin`).
- **Layout:**
  - `AppTopBar` (`roleLabel = "مدیر شعبه"`, `userName = managerName`, refresh, logout).
  - `BranchSelector` (shown only when `branches.size > 1`; disabled while `isBranchSwitching || isAdjusting || admin.bulkStock.isPreviewing`).
  - `ManagerTabBar` (4 tabs):
    - `0`: `وضعیت موجودی` (`StockHealthTab`)
    - `1`: `تاریخچه حواله‌ها` (`ConsolidatedFeed`)
    - `2`: `سفارش دوهفته‌ای` (`OrderTab`)
    - `3`: `مدیریت کالا` (`AdminInventoryTab`)
  - Shared `InlineFeedbackBanner` + `SnackbarHost` (used by `OrderTab` copy/CSV feedback).

#### Tab 0 — Stock Health Board (`StockHealthTab`)
- **File:** `ui/screen/ManagerDashboardScreen.kt`
- **Elements:**
  - 3 tappable KPI filter cards (`بحرانی`, `رو به اتمام`, `مطلوب`) toggling `StockStatusFilter`.
  - Search box (`جستجوی نام کالا یا دسته‌بندی...`) + `InventoryCategoryTags`.
  - Responsive at `840.dp`: `MobileStockCard` list (`< 840.dp`) or 6-column table (`>= 840.dp`: `کالا`, `وضعیت`, `موجودی`, `مصرف روزانه`, `روز باقی‌مانده`, `عملیات`).
  - Each row/card includes `StockDaysBar`, BarChart button (`نمودار خروج کالا`), and `شارژ / تعدیل` button.
- **Modal 0A — `AdjustmentDialog` (`AlertDialog`):** `شارژ انبار` (`RESTOCK`) / `شمارش انبار` (`AUDIT`), current stock readout, live-validated quantity field, optional note, `انصراف` / `ثبت`.
- **Modal 0B — `ItemOutflowSheetDialog` (`Dialog`, `ui/screen/ItemOutflowSheetDialog.kt`):**
  - Range selector (`۷ روز`, `۱۴ روز`, `۳۰ روز`).
  - 2×2 metrics (`مجموع خروج`, `میانگین روزانه`, `بیشترین مصرف`, `موجودی فعلی`).
  - Selected-day detail card + interactive RTL `Canvas` bar chart (`OutflowChart`) with dashed average line and tap selection.
  - Day stepper (`روز قبل` / `روز بعد`) + morning/night split progress bar.

#### Tab 1 — Dispatch History & Consolidated Shift Feed (`ConsolidatedFeed`)
- **File:** `ui/screen/ShiftWorkflowScreen.kt`
- **Elements:**
  - `InlineFeedbackBanner` above the `LazyColumn` for export/clipboard/empty-range messages.
  - **`PeriodSummaryExportBar`** (`PARTIAL`):
    - Header `گزارش تجمیعی خروج کالا` + dynamic Jalali range subtitle.
    - `RasadSegmentedSelector` with **3 presets currently implemented**: `۷ روزه` (7d), `دوهفته‌ای` (14d), `یک‌ماهه` (30d).
    - **Gap:** Custom Jalali date range (`دلخواه` with start/end Jalali inputs and validation) is **NOT** yet implemented in `ShiftWorkflowScreen.kt`.
    - Primary button: `دانلود گزارش اکسل (CSV)` (filename `rasad-summary-<days>d-<toIso>.csv`, clipboard fallback if direct download fails).
  - **`MissingShiftGapBanner`** (`IMPLEMENTED`): amber warning banner with left accent bar and `AppIcons.Warning` rendered inline in `buildShiftFeedTimeline` whenever shift slots are skipped.
  - **`ConsolidatedShiftCard`** (`IMPLEMENTED`): expandable card showing `ShiftBadge`, optional `DelayedEntryBadge`, Jalali date pill, `<N> حواله • <M> کالا` pill, supervisor name, last updated timestamp, expand/collapse items list (`ConsolidatedItems`), and **per-shift export `OutlinedButton` (`دانلود اکسل`)** (`rasad-shift-<date>-<slot>.csv`).

#### Tab 2 — Bi-Weekly Order Generator (`OrderTab`)
- **File:** `ui/screen/ManagerDashboardScreen.kt`
- **Elements:**
  - Summary header card (`سفارش دوهفته‌ای`, `<N> قلم نیازمند تأمین`), `کپی متن سفارش` (`OutlinedButton`), `دانلود اکسل (CSV)` (`Button`, filename `velenjak-order.csv`).
  - Responsive at `840.dp`: `MobileOrderCard` (`< 840.dp`) or 5-column table (`>= 840.dp`: `کالا`, `وضعیت`, `موجودی`, `مصرف ۱۴ روزه`, `مقدار سفارش`).
  - Override `OutlinedTextField` + `ResetOrderButton` (`AppIcons.Undo`). Note: invalid override text falls back silently to `suggestedBiweeklyOrder` without an inline error message.

#### Tab 3 — Branch Inventory & Catalog Administration (`AdminInventoryTab`)
- **File:** `ui/screen/AdminInventoryTab.kt` + `ui/screen/BulkStockPanel.kt` + `ui/screen/ShiftWorkflowScreen.kt`
- **Elements (single `LazyColumn`):**
  1. **`SupervisorDirectory`** (collapsible card: active count pill, list with `غیرفعال` buttons, `نام سرشیفت` + `افزودن`, loading/empty/error with retry).
  2. **`BulkStockPanel` (`bulkStockSection`)** (`IMPLEMENTED`):
     - `BulkStockControls`: `RasadSegmentedSelector` (`شمارش انبار` / `شارژ گروهی`), `انتخاب فایل` (`pickTextFile`), `دانلود فایل نمونه شمارش` (`stock-count-template.csv` with clipboard fallback), multiline data `OutlinedTextField` (`داده‌های Excel یا Google Sheets`), preview counters (`تغییر قابل ثبت` / `سطر دارای خطا`), `پیش‌نمایش`, `ثبت نهایی تغییرات`.
     - `BulkStockPreviewRow` cards: row number, item name, SKU, current/new stock, directional delta (`+` green, `-` red, `بدون تغییر`), or red-bordered error message.
  3. **Catalog Header & `ImportPanel`:** `مدیریت کالاهای شعبه`, `کالای جدید` button, collapsible CSV/TSV import panel (`محتوای فایل`, `انتخاب فایل`, `بررسی فایل`, `راهنمای ستون‌ها`, `ImportPreviewSummary`, `ثبت <N> کالا`).
  4. **Catalog Items List / Table (responsive at `640.dp`):** `AdminItemCard` (`< 640.dp`) or 6-column `AdminItemsTable` (`>= 640.dp`), with `ویرایش` and `غیرفعال`/`فعال` buttons.
- **Modal 3A — `CatalogEditorDialog` (`AlertDialog`):**
  - Fields: `کد کالا (SKU)`, `نام کالا`, `واحد`, `دسته‌بندی`, `حداقل موجودی`, `کالا فعال باشد` (`Switch`).
  - When `editor.isEditing`: `CatalogPresetEditor` (list + `حذف`, `نام پریست`, `ضریب تبدیل به واحد پایه`, inline `presetError`, `افزودن پریست`).
  - Buttons: `انصراف`, `ذخیره` (with spinner when `isSaving`).

---

## 4. Required Post-Stitch Feature & Contract Checklist

| Feature / Component | Current Status | Code Location | Notes / Redesign Requirement |
| :--- | :--- | :--- | :--- |
| `MissingShiftGapBanner` | `IMPLEMENTED` | `ui/screen/ShiftWorkflowScreen.kt:604` | Amber left-accented alert rendered between shift cards for skipped slots; preserve exact visibility and copy. |
| `PeriodSummaryExportBar` (7d / 14d / 30d) | `PARTIAL` | `ui/screen/ShiftWorkflowScreen.kt:543` | 7d (`۷ روزه`), 14d (`دوهفته‌ای`), and 30d (`یک‌ماهه`) are live. **Custom Jalali range (`دلخواه`) is `PLANNED`** — design compact-safe selector + validated start/end Jalali fields (`YYYY/MM/DD`). |
| Per-shift Excel/CSV export button | `IMPLEMENTED` | `ui/screen/ShiftWorkflowScreen.kt:718` | `دانلود اکسل` `OutlinedButton` on each `ConsolidatedShiftCard` with loading spinner and clipboard fallback. |
| `BulkStockPanel` | `IMPLEMENTED` | `ui/screen/BulkStockPanel.kt:44` | `BulkStockControls` + `BulkStockPreviewRow` cards. Redesign should apply `rasadFieldColors()` and `RoundedCornerShape(12.dp)` for consistency. |
| Runtime Dark/Light mode toggle in `AppTopBar` | `PLANNED` | `ui/components/DesignSystem.kt:302`, `theme/AppTheme.kt` | Not yet implemented. Redesign must specify Light/Dark icon toggle placement inside `AppTopBar` plus full dark `ColorScheme` and `AppStatusColors` tokens. |
| Explicit Loading / Empty / Error (Retry) / Offline states | `PARTIAL` | All data screens | See Section 5 State Matrix below; several tabs currently lack in-body Error+Retry and Offline state banners/cards. |

---

## 5. Data-Screen State Matrix (Loading / Empty / Error + Retry / Offline)

Every data screen must explicitly support all four states during the Stitch redesign pass.

| Screen / Modal | Loading | Empty | Error (with Retry) | Offline |
| :--- | :--- | :--- | :--- | :--- |
| `LoginScreen` | `IMPLEMENTED` (button spinner + disabled inputs) | N/A | `PARTIAL` (`errorMessage` banner; no inline Retry action) | `PLANNED` (explicit offline hint when auth host unreachable) |
| `ShiftWorkspace` (Gate) | `IMPLEMENTED` (`ShiftSkeleton`) | `IMPLEMENTED` (no supervisors message + substitute option) | `IMPLEMENTED` (`دریافت نام سرشیفت‌ها ناموفق بود.` + `تلاش دوباره`) | `PLANNED` (dedicated offline badge; substitute entry still allowed) |
| `SupervisorDispatchScreen` | `IMPLEMENTED` (3 skeleton cards) | `IMPLEMENTED` (`کالایی مطابق فیلتر انتخاب‌شده یافت نشد.`) | `PARTIAL` (top `InlineFeedbackBanner` only; no in-body Retry card for failed catalog load) | `PARTIAL` (`isPending` draft replay & `پیگیری ثبت حواله` CTA implemented; add explicit offline connectivity banner) |
| `StockHealthTab` | `IMPLEMENTED` (3 skeleton cards) | `IMPLEMENTED` (`کالایی مطابق فیلتر انتخاب‌شده یافت نشد.`) | `PARTIAL` (top `InlineFeedbackBanner` only; add in-body Error + Retry card) | `PLANNED` (explicit offline banner + stale-data indicator) |
| `ItemOutflowSheetDialog` | `IMPLEMENTED` (skeleton + `LinearProgressIndicator`) | `IMPLEMENTED` (`در این بازه زمانی خروجی ثبت نشده است.`) | `IMPLEMENTED` (`دریافت آمار خروج کالا ممکن نشد.` + `تلاش دوباره`) | `PLANNED` (distinguish offline failure from server error) |
| `ConsolidatedFeed` | `IMPLEMENTED` (3 skeleton cards + item skeleton) | `IMPLEMENTED` (`هنوز حواله‌ای ثبت نشده است.`) | `IMPLEMENTED` (`دریافت فهرست ناموفق بود.` + `تلاش دوباره`, per-shift retry too) | `PLANNED` (explicit offline banner; disable remote export or show cached notice) |
| `OrderTab` | `PLANNED` (no loading skeleton inside tab) | `IMPLEMENTED` (`کالایی برای سفارش وجود ندارد.`) | `PLANNED` (no in-body Error + Retry card) | `PLANNED` (explicit offline banner; keep copy/CSV working for loaded rows) |
| `AdminInventoryTab` | `IMPLEMENTED` (3 skeleton cards) | `IMPLEMENTED` (empty catalog prompt) | `PARTIAL` (`SupervisorDirectory` has Error + Retry; catalog list relies on top banner only) | `PLANNED` (explicit offline banner; guard mutations when offline) |

---

## 6. Key Redesign Pain Points to Address in Stitch

1. **In-dialog validation (`CatalogEditorDialog`):** Move item validation errors inside the dialog instead of only writing to background `errorMessage`.
2. **`BulkStockPanel` field styling:** Apply `rasadFieldColors()` and `RoundedCornerShape(12.dp)` to the multiline `OutlinedTextField`.
3. **Custom Jalali range UX (`PeriodSummaryExportBar`):** Avoid cramming 4 equal-width buttons on `< 360.dp` screens when adding `دلخواه`.
4. **Compact crowding (`ManagerTabBar` & `AdminInventoryTab`):** Prevent tab label truncation on narrow phones; add search/filter for the catalog table in `AdminInventoryTab`.
5. **Dark mode contrast:** Define verified WCAG-readable dark palette tokens for `AppStatusColors`, `MissingShiftGapBanner`, `DelayedEntryBadge`, and `OutlinedTextField` containers.
6. **Complete offline/error feedback:** Close every `PARTIAL` / `PLANNED` cell in Section 5 with explicit Loading, Empty, Error (with Retry), and Offline states.
