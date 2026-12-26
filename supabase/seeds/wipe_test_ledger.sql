-- ============================================================================
-- WARNING: ONE-TIME MANUAL PRE-LAUNCH CUTOVER SCRIPT (NOT A MIGRATION)
-- ============================================================================
-- Purpose: Wipe pilot/demo ledger movements, shift dispatches, and item unit
--          presets for the default Velenjak branch before loading real
--          baseline inventory from velenjak-updated-inventory-v2.xlsx.
--
-- Prerequisites:
--   1. Take a full database backup (pg_dump or CSV export of all public tables)
--      BEFORE executing this script.
--   2. Run manually in the Supabase SQL Editor (service role / postgres).
--   3. Do NOT include this file in automated migrations.
--
-- Preserved tables (untouched):
--   - public.branches
--   - public.profiles
--   - public.branch_memberships
--   - public.shift_supervisors
--   - public.items
-- ============================================================================

begin;

-- 1. Temporarily disable append-only ledger triggers for this transaction.
alter table public.stock_movements disable trigger trg_stock_movements_append_only;
alter table public.stock_movements disable trigger trg_stock_movements_truncate;
alter table public.shift_dispatches disable trigger trg_shift_dispatches_append_only;
alter table public.shift_dispatches disable trigger trg_shift_dispatches_truncate;

-- 2. Delete demo ledger rows and unit presets scoped strictly to Velenjak branch.
delete from public.stock_movements
where branch_id = '00000000-0000-0000-0000-000000000001';

delete from public.shift_dispatches
where branch_id = '00000000-0000-0000-0000-000000000001';

delete from public.item_unit_presets
where item_id in (
  select id
  from public.items
  where branch_id = '00000000-0000-0000-0000-000000000001'
);

-- 3. Immediately re-enable all 4 append-only triggers before commit.
alter table public.stock_movements enable trigger trg_stock_movements_append_only;
alter table public.stock_movements enable trigger trg_stock_movements_truncate;
alter table public.shift_dispatches enable trigger trg_shift_dispatches_append_only;
alter table public.shift_dispatches enable trigger trg_shift_dispatches_truncate;

commit;

-- 4. Post-cutover verification ------------------------------------------------
-- All 4 append-only triggers must report tgenabled = 'O' (origin enabled),
-- and all 3 cleared relations must report remaining_rows = 0 for the branch.
with expected_triggers(trigger_name) as (
  values
    ('trg_stock_movements_append_only'),
    ('trg_stock_movements_truncate'),
    ('trg_shift_dispatches_append_only'),
    ('trg_shift_dispatches_truncate')
),
trigger_checks as (
  select
    'trigger: ' || e.trigger_name as check_name,
    case when t.tgenabled = 'O' then 'PASS' else 'FAIL' end as status,
    coalesce('tgenabled=' || t.tgenabled::text, 'MISSING') as details
  from expected_triggers e
  left join pg_trigger t
    on t.tgname = e.trigger_name
   and not t.tgisinternal
),
row_checks as (
  select
    'rows: public.stock_movements' as check_name,
    case when count(*) = 0 then 'PASS' else 'FAIL' end as status,
    'remaining_rows=' || count(*)::text as details
  from public.stock_movements
  where branch_id = '00000000-0000-0000-0000-000000000001'
  union all
  select
    'rows: public.shift_dispatches',
    case when count(*) = 0 then 'PASS' else 'FAIL' end,
    'remaining_rows=' || count(*)::text
  from public.shift_dispatches
  where branch_id = '00000000-0000-0000-0000-000000000001'
  union all
  select
    'rows: public.item_unit_presets',
    case when count(*) = 0 then 'PASS' else 'FAIL' end,
    'remaining_rows=' || count(*)::text
  from public.item_unit_presets p
  join public.items i on i.id = p.item_id
  where i.branch_id = '00000000-0000-0000-0000-000000000001'
)
select check_name, status, details
from trigger_checks
union all
select check_name, status, details
from row_checks
order by check_name;
