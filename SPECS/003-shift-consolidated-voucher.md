# Spec 003: Consolidated Shift Voucher (حواله تجمیعی شیفت)

## 1. Goal & Non-Goals

### Goal
Introduce a single consolidated voucher per shift (`branch_id`, `shift_date`, `shift_type`) so supervisors and admins can stage, revise, and remove item quantities while the shift is `OPEN`, and then atomically finalize the voucher into append-only `DISPATCH` rows in `public.stock_movements`.

### Non-Goals
- UI screen redesign or wiring (deferred to Phase 2).
- Deleting or mutating `FINALIZED` vouchers or rows in `public.stock_movements` / `public.shift_dispatches`.
- Offline Room/SQLDelight/WorkManager caching (pilot scope lock).
- Replacing legacy `shift_dispatches` history; existing `WITHDRAWAL` rows remain intact and readable.

## 2. Alignment with Existing Schema

Inspection of `supabase/migrations/001_schema.sql` through `010_inventory_v2_schema.sql` establishes:
- Shift slot convention: `('MORNING', 'NIGHT')` (matches `shift_dispatches.shift_slot` and Kotlin `ShiftSlot`).
- `public.stock_movements.id` has no column default; inserts must pass explicit UUIDs (`gen_random_uuid()`).
- `public.stock_movements` has `dispatch_id` (FK to `shift_dispatches.id`) and no `batch_id` column yet. Migration `011_shift_vouchers.sql` adds nullable `batch_id uuid references public.shift_vouchers(id)` so finalized vouchers link cleanly without breaking existing `dispatch_id` rows.
- `public.stock_movements` currently permits `('WITHDRAWAL', 'RESTOCK', 'AUDIT', 'OPENING_BALANCE')`. Migration `011_shift_vouchers.sql` adds `'DISPATCH'` with `delta_base < 0` and includes `'DISPATCH'` alongside `'WITHDRAWAL'` in `v_reorder_summary` burn-rate calculation.
- Append-only triggers (`trg_stock_movements_append_only`, `trg_stock_movements_truncate`) remain untouched.

## 3. Lifecycle & State Machine

| State | Meaning | Mutations Allowed |
| --- | --- | --- |
| `OPEN` | Draft consolidated voucher for a shift | Upsert/edit/delete `shift_voucher_items`; update header `note`; delete voucher (branch admin only); finalize via RPC |
| `FINALIZED` | Locked shift voucher committed to ledger | Read-only. No item edits, no item deletes, no status rollback, no re-finalization |

Transitions:
- `NONE -> OPEN`: `getOrCreateOpenShiftVoucher(branchId, shiftDateIso, shiftType, note?)`
- `OPEN -> FINALIZED`: `public.finalize_shift_voucher(p_voucher_id uuid)` (atomic transaction)

Uniqueness:
- `public.shift_vouchers` enforces `UNIQUE (branch_id, shift_date, shift_type)` so there is at most one consolidated voucher per shift.
- `public.shift_voucher_items` enforces `UNIQUE (voucher_id, item_id)` so each item appears at most once per voucher; updating an item's quantity replaces its line cleanly without duplicates.

## 4. Database Schema & RLS (`supabase/migrations/011_shift_vouchers.sql`)

### Tables
- `public.shift_vouchers`:
  - `id uuid primary key default gen_random_uuid()`
  - `branch_id uuid not null references public.branches(id)`
  - `shift_date date not null`
  - `shift_type text not null check (shift_type in ('MORNING', 'NIGHT'))`
  - `status text not null default 'OPEN' check (status in ('OPEN', 'FINALIZED'))`
  - `note text`
  - `created_by uuid not null references public.profiles(id)`
  - `created_at timestamptz not null default now()`
  - `updated_at timestamptz not null default now()`
  - `finalized_by uuid references public.profiles(id)`
  - `finalized_at timestamptz`
  - `constraint uq_shift_vouchers_branch_date_type unique (branch_id, shift_date, shift_type)`
  - `constraint chk_shift_vouchers_finalized check ((status = 'OPEN' and finalized_at is null and finalized_by is null) or (status = 'FINALIZED' and finalized_at is not null))`
- `public.shift_voucher_items`:
  - `id uuid primary key default gen_random_uuid()`
  - `voucher_id uuid not null references public.shift_vouchers(id) on delete cascade`
  - `item_id uuid not null references public.items(id)`
  - `qty_base numeric not null check (qty_base > 0)`
  - `note text`
  - `updated_by uuid references public.profiles(id)`
  - `updated_at timestamptz not null default now()`
  - `constraint uq_shift_voucher_items_voucher_item unique (voucher_id, item_id)`

### RLS Policies
- Branch members (supervisors and admins via `public.is_branch_member(branch_id)`) can:
  - `SELECT` all vouchers (`OPEN` and `FINALIZED`) and their items for their branch.
  - `INSERT` and `UPDATE` `OPEN` vouchers for their branch (cannot set `status = 'FINALIZED'` directly).
  - `INSERT`, `UPDATE`, and `DELETE` items belonging to `OPEN` vouchers in their branch (with item branch matching voucher branch).
- Branch admins (`public.is_branch_admin(branch_id)`) may `DELETE` an `OPEN` voucher if needed.
- `anon` has no access.

## 5. Atomic Finalization RPC

`public.finalize_shift_voucher(p_voucher_id uuid) returns uuid` (`SECURITY DEFINER`, `set search_path = public, pg_temp`):
1. Requires authenticated caller (`auth.uid() is not null`).
2. Locks the voucher row with `SELECT ... FOR UPDATE` to prevent concurrent double-finalization.
3. Rejects if voucher does not exist (`P0002`).
4. Rejects if caller is not a member of `v_voucher.branch_id` (`42501`).
5. Rejects if `v_voucher.status <> 'OPEN'` (`22023`).
6. Counts `shift_voucher_items` for `p_voucher_id`; rejects if count is `0` (`22023`).
7. Inserts one row per voucher item into `public.stock_movements`:
   - `id = gen_random_uuid()`
   - `branch_id = v_voucher.branch_id`
   - `item_id = vi.item_id`
   - `dispatch_id = null`
   - `batch_id = v_voucher.id`
   - `delta_base = -vi.qty_base`
   - `movement_type = 'DISPATCH'`
   - `reported_by = auth.uid()`
   - `note = coalesce(nullif(btrim(vi.note), ''), v_voucher.note)`
8. Updates `shift_vouchers` to `status = 'FINALIZED'`, `finalized_by = auth.uid()`, `finalized_at = now()`, `updated_at = now()`.
9. Returns `p_voucher_id`.

All steps execute in a single database transaction; any failure rolls back completely.

## 6. Shared Kotlin Layer Contract

### Models (`org.example.project.domain.model`)
- `ShiftVoucherStatus`: `OPEN`, `FINALIZED`
- `ShiftVoucher`: `id`, `branchId`, `shiftDateIso`, `shiftType` (`ShiftSlot`), `status`, `note`, `createdBy`, `createdAtIso`, `updatedAtIso`, `finalizedBy`, `finalizedAtIso`, `items: List<ShiftVoucherItem>`
- `ShiftVoucherItem`: `id`, `voucherId`, `itemId`, `qtyBase`, `note`, `updatedBy`, `updatedAtIso`
- `MovementType.DISPATCH` and `StockMovementRecord.batchId: String? = null`

### Repository Methods (`InventoryRepository`)
- `getOrCreateOpenShiftVoucher(branchId: String, shiftDateIso: String, shiftType: ShiftSlot, note: String? = null): Result<ShiftVoucher>`
  - Returns existing `OPEN` voucher with its items, or creates a new `OPEN` voucher.
  - Fails explicitly if the shift's voucher is already `FINALIZED` or `branchId` is not active.
- `upsertVoucherItem(voucherId: String, itemId: String, qtyBase: Double, note: String? = null): Result<ShiftVoucherItem>`
  - Validates `qtyBase.isFinite() && qtyBase > 0`.
  - Replaces the line for `(voucherId, itemId)` if present, otherwise inserts it.
  - Fails if voucher is missing or `FINALIZED`.
- `removeVoucherItem(voucherId: String, itemId: String): Result<Unit>`
  - Removes the line for `(voucherId, itemId)` while `OPEN`.
  - Fails if voucher is missing or `FINALIZED`.
- `finalizeShiftVoucher(voucherId: String): Result<ShiftVoucher>`
  - Atomically commits `DISPATCH` movements and returns the `FINALIZED` voucher.
  - Fails if voucher is missing, already `FINALIZED`, or has no items.

## 7. File Tree & Build Order

Phase 1 (this change):
- `SPECS/003-shift-consolidated-voucher.md`
- `supabase/migrations/011_shift_vouchers.sql`
- `shared/src/commonMain/kotlin/org/example/project/domain/model/ShiftVoucherModels.kt`
- `shared/src/commonMain/kotlin/org/example/project/domain/model/DispatchModels.kt`
- `shared/src/commonMain/kotlin/org/example/project/data/InventoryRepository.kt`
- `shared/src/commonMain/kotlin/org/example/project/data/FakeInventoryRepository.kt`
- `shared/src/commonMain/kotlin/org/example/project/data/SupabaseInventoryRepository.kt`
- `shared/src/commonTest/kotlin/org/example/project/data/ShiftVoucherRepositoryTest.kt`
- `shared/src/commonTest/kotlin/org/example/project/domain/model/SerializationTest.kt`

Phase 2 (future):
- Wire `SupervisorDispatchScreen` / `ManagerDashboardScreen` to the consolidated voucher repository methods.
- Add UI states for `OPEN` draft editing and `FINALIZED` read-only summary.
