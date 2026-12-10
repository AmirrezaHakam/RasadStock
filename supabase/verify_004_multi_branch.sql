-- verify_004_multi_branch.sql
-- READ-ONLY verification for supabase/migrations/004_multi_branch.sql.
-- Safe to paste into the Supabase SQL Editor: every statement is a SELECT.
--
-- The file contains detailed sections followed by a PASS/FAIL summary.
-- If the SQL Editor shows only the last result set, the final summary is the
-- one to read; it includes missing indexes/triggers, RLS failures, demo-user
-- membership mismatches, and view column details.

-- 1) Default branch -----------------------------------------------------------

select id, code, name_fa, is_active, created_at
from public.branches
where id = '00000000-0000-0000-0000-000000000001';

-- 2) Profiles must all have branch_id -----------------------------------------

select count(*) as profiles_with_null_branch
from public.profiles
where branch_id is null;

-- If the count above is not zero, these are the offending profiles:
select id, full_name, role
from public.profiles
where branch_id is null;

-- 3) Demo user -> profile -> membership -> branch mapping ---------------------

with expected(email, expected_role) as (
  values
    ('manager@demo.local', 'admin'),
    ('supervisor@demo.local', 'supervisor')
)
select
  e.email,
  e.expected_role,
  u.id as auth_user_id,
  p.id as profile_id,
  p.full_name,
  p.role as profile_role,
  p.branch_id as profile_branch_id,
  m.id as membership_id,
  m.role as membership_role,
  m.branch_id as membership_branch_id,
  b.code as branch_code,
  b.name_fa as branch_name
from expected e
left join auth.users u on lower(u.email) = e.email
left join public.profiles p on p.id = u.id
left join public.branch_memberships m on m.user_id = p.id
left join public.branches b on b.id = m.branch_id
order by e.email, m.role nulls last;

-- 4) Demo mapping issues (issues must be empty) -------------------------------

with expected(email, expected_role) as (
  values
    ('manager@demo.local', 'admin'),
    ('supervisor@demo.local', 'supervisor')
),
demo as (
  select
    e.email,
    e.expected_role,
    (u.id is not null) as auth_user_exists,
    (p.id is not null) as profile_exists,
    exists (
      select 1
      from public.branch_memberships m
      join public.branches b on b.id = m.branch_id
      where m.user_id = p.id
        and m.role = e.expected_role
    ) as expected_role_present,
    coalesce(
      (
        select array_agg(m.role::text order by m.role::text)
        from public.branch_memberships m
        where m.user_id = p.id
      ),
      array[]::text[]
    ) as membership_roles,
    coalesce(
      (
        select array_agg(b.name_fa order by b.name_fa)
        from public.branch_memberships m
        join public.branches b on b.id = m.branch_id
        where m.user_id = p.id
      ),
      array[]::text[]
    ) as branch_names
  from expected e
  left join auth.users u on lower(u.email) = e.email
  left join public.profiles p on p.id = u.id
),
reported as (
  select
    demo.*,
    array_remove(
      array[
        case when not auth_user_exists then 'auth user missing' end,
        case when not profile_exists then 'profile missing' end,
        case when not expected_role_present then 'missing or mismatched membership role' end
      ],
      null::text
    ) as issues
  from demo
)
select
  email,
  expected_role,
  auth_user_exists,
  profile_exists,
  expected_role_present,
  membership_roles,
  branch_names,
  issues
from reported
order by email;

-- 5) Ledger branch_id population ---------------------------------------------

select 'public.items' as relation_name,
       count(*) as total_rows,
       count(*) filter (where branch_id is null) as null_branch_rows
from public.items
union all
select 'public.shift_dispatches',
       count(*),
       count(*) filter (where branch_id is null)
from public.shift_dispatches
union all
select 'public.stock_movements',
       count(*),
       count(*) filter (where branch_id is null)
from public.stock_movements
order by relation_name;

-- 6) Expected indexes ---------------------------------------------------------

with expected(index_name) as (
  values
    ('ux_branch_memberships_one_supervisor'),
    ('idx_branch_memberships_branch'),
    ('idx_profiles_branch'),
    ('ux_items_branch_name'),
    ('ux_items_branch_sku'),
    ('idx_items_branch_active'),
    ('idx_dispatches_branch_submitted'),
    ('idx_movements_branch_created')
),
present as (
  select indexname, indexdef
  from pg_indexes
  where schemaname = 'public'
)
select
  e.index_name,
  (p.indexname is not null) as is_present,
  p.indexdef
from expected e
left join present p on p.indexname = e.index_name
order by e.index_name;

-- 7) Append-only triggers -----------------------------------------------------

with expected(trigger_name) as (
  values
    ('trg_stock_movements_append_only'),
    ('trg_stock_movements_truncate'),
    ('trg_shift_dispatches_append_only'),
    ('trg_shift_dispatches_truncate')
),
present as (
  select
    t.tgname,
    t.tgrelid::regclass::text as table_name,
    t.tgenabled::text as enabled,
    p.proname as function_name
  from pg_trigger t
  join pg_proc p on p.oid = t.tgfoid
  where not t.tgisinternal
)
select
  e.trigger_name,
  (p.tgname is not null) as is_present,
  p.table_name,
  p.function_name,
  p.enabled
from expected e
left join present p on p.tgname = e.trigger_name
order by e.trigger_name;

-- 8) RLS enabled on the required tables ---------------------------------------

with expected(relname) as (
  values
    ('branches'),
    ('branch_memberships'),
    ('profiles'),
    ('items'),
    ('item_unit_presets'),
    ('shift_dispatches'),
    ('stock_movements')
),
present as (
  select c.relname, c.relrowsecurity, c.relforcerowsecurity
  from pg_class c
  join pg_namespace n on n.oid = c.relnamespace
  where n.nspname = 'public'
    and c.relkind in ('r', 'p')
)
select
  e.relname,
  (p.relname is not null) as table_exists,
  coalesce(p.relrowsecurity, false) as rls_enabled,
  coalesce(p.relforcerowsecurity, false) as force_rls
from expected e
left join present p on p.relname = e.relname
order by e.relname;

-- 9) Reorder view shape and contents ------------------------------------------

with cols as (
  select a.attname::text as attname, a.attnum, pg_catalog.format_type(a.atttypid, a.atttypmod) as data_type
  from pg_attribute a
  join pg_class c on c.oid = a.attrelid
  join pg_namespace n on n.oid = c.relnamespace
  where n.nspname = 'public'
    and c.relname = 'v_reorder_summary'
    and a.attnum > 0
    and not a.attisdropped
),
last_col as (
  select attname from cols order by attnum desc limit 1
),
view_stats as (
  select count(*) as row_count from public.v_reorder_summary
)
select
  (select attname from last_col) as last_column,
  (select attname from last_col) = 'branch_id' as branch_id_is_last,
  (select array_agg(attname order by attnum) from cols) as view_columns,
  (select row_count from view_stats) as view_row_count;

-- Sample rows: branch_id must be the last column.
select *
from public.v_reorder_summary
order by branch_id, item_id
limit 20;

-- 10) PASS/FAIL SUMMARY -------------------------------------------------------

with expected_demo(email, expected_role) as (
  values
    ('manager@demo.local', 'admin'),
    ('supervisor@demo.local', 'supervisor')
),
expected_index(index_name) as (
  values
    ('ux_branch_memberships_one_supervisor'),
    ('idx_branch_memberships_branch'),
    ('idx_profiles_branch'),
    ('ux_items_branch_name'),
    ('ux_items_branch_sku'),
    ('idx_items_branch_active'),
    ('idx_dispatches_branch_submitted'),
    ('idx_movements_branch_created')
),
expected_trigger(trigger_name) as (
  values
    ('trg_stock_movements_append_only'),
    ('trg_stock_movements_truncate'),
    ('trg_shift_dispatches_append_only'),
    ('trg_shift_dispatches_truncate')
),
expected_rls(relname) as (
  values
    ('branches'),
    ('branch_memberships'),
    ('profiles'),
    ('items'),
    ('item_unit_presets'),
    ('shift_dispatches'),
    ('stock_movements')
),
default_branch as (
  select
    exists (
      select 1
      from public.branches
      where id = '00000000-0000-0000-0000-000000000001'
    ) as ok,
    (
      select name_fa
      from public.branches
      where id = '00000000-0000-0000-0000-000000000001'
      limit 1
    ) as name_fa
),
profile_nulls as (
  select count(*) as null_rows
  from public.profiles
  where branch_id is null
),
demo_flags as (
  select
    e.email,
    e.expected_role,
    (u.id is not null) as auth_user_exists,
    (p.id is not null) as profile_exists,
    exists (
      select 1
      from public.branch_memberships m
      join public.branches b on b.id = m.branch_id
      where m.user_id = p.id
        and m.role = e.expected_role
    ) as expected_role_present,
    coalesce(
      (
        select array_agg(m.role::text order by m.role::text)
        from public.branch_memberships m
        where m.user_id = p.id
      ),
      array[]::text[]
    ) as membership_roles,
    coalesce(
      (
        select array_agg(b.name_fa order by b.name_fa)
        from public.branch_memberships m
        join public.branches b on b.id = m.branch_id
        where m.user_id = p.id
      ),
      array[]::text[]
    ) as branch_names
  from expected_demo e
  left join auth.users u on lower(u.email) = e.email
  left join public.profiles p on p.id = u.id
),
ledger_nulls as (
  select
    (select count(*) from public.items where branch_id is null) as items_null,
    (select count(*) from public.shift_dispatches where branch_id is null) as dispatches_null,
    (select count(*) from public.stock_movements where branch_id is null) as movements_null
),
missing_indexes as (
  select coalesce(array_agg(e.index_name order by e.index_name), array[]::text[]) as missing
  from expected_index e
  where not exists (
    select 1
    from pg_indexes p
    where p.schemaname = 'public'
      and p.indexname = e.index_name
  )
),
missing_triggers as (
  select coalesce(array_agg(e.trigger_name order by e.trigger_name), array[]::text[]) as missing
  from expected_trigger e
  where not exists (
    select 1
    from pg_trigger t
    where not t.tgisinternal
      and t.tgname = e.trigger_name
  )
),
present_rls as (
  select c.relname, c.relrowsecurity
  from pg_class c
  join pg_namespace n on n.oid = c.relnamespace
  where n.nspname = 'public'
    and c.relkind in ('r', 'p')
),
rls_flags as (
  select
    count(*) as expected_tables,
    count(*) filter (where not coalesce(r.relrowsecurity, false)) as disabled_tables,
    coalesce(
      array_agg(e.relname order by e.relname)
        filter (where r.relname is null or not coalesce(r.relrowsecurity, false)),
      array[]::text[]
    ) as failing_tables
  from expected_rls e
  left join present_rls r on r.relname = e.relname
),
view_meta as (
  select
    (
      select a.attname::text
      from pg_attribute a
      join pg_class c on c.oid = a.attrelid
      join pg_namespace n on n.oid = c.relnamespace
      where n.nspname = 'public'
        and c.relname = 'v_reorder_summary'
        and a.attnum > 0
        and not a.attisdropped
      order by a.attnum desc
      limit 1
    ) as last_column,
    (
      select array_agg(a.attname::text order by a.attnum)
      from pg_attribute a
      join pg_class c on c.oid = a.attrelid
      join pg_namespace n on n.oid = c.relnamespace
      where n.nspname = 'public'
        and c.relname = 'v_reorder_summary'
        and a.attnum > 0
        and not a.attisdropped
    ) as columns,
    (select count(*) from public.v_reorder_summary) as row_count
)
select
  'default branch exists' as check_name,
  case when b.ok then 'PASS' else 'FAIL' end as status,
  jsonb_build_object(
    'id', '00000000-0000-0000-0000-000000000001',
    'name_fa', b.name_fa
  ) as details
from default_branch b
union all
select
  'profiles.branch_id populated',
  case when pn.null_rows = 0 then 'PASS' else 'FAIL' end,
  jsonb_build_object('null_rows', pn.null_rows)
from profile_nulls pn
union all
select
  'demo user: ' || d.email,
  case
    when d.auth_user_exists and d.profile_exists and d.expected_role_present then 'PASS'
    else 'FAIL'
  end,
  jsonb_build_object(
    'expected_role', d.expected_role,
    'auth_user_exists', d.auth_user_exists,
    'profile_exists', d.profile_exists,
    'expected_role_present', d.expected_role_present,
    'membership_roles', d.membership_roles,
    'branch_names', d.branch_names
  )
from demo_flags d
union all
select
  'ledger branch_id populated',
  case
    when ln.items_null = 0 and ln.dispatches_null = 0 and ln.movements_null = 0 then 'PASS'
    else 'FAIL'
  end,
  jsonb_build_object(
    'items_null', ln.items_null,
    'dispatches_null', ln.dispatches_null,
    'movements_null', ln.movements_null
  )
from ledger_nulls ln
union all
select
  'expected indexes present',
  case when cardinality(mi.missing) = 0 then 'PASS' else 'FAIL' end,
  jsonb_build_object('missing', mi.missing)
from missing_indexes mi
union all
select
  'append-only triggers present',
  case when cardinality(mt.missing) = 0 then 'PASS' else 'FAIL' end,
  jsonb_build_object('missing', mt.missing)
from missing_triggers mt
union all
select
  'RLS enabled on all tables',
  case when rl.disabled_tables = 0 and rl.expected_tables = 7 then 'PASS' else 'FAIL' end,
  jsonb_build_object(
    'expected_tables', rl.expected_tables,
    'disabled_tables', rl.disabled_tables,
    'failing_tables', rl.failing_tables
  )
from rls_flags rl
union all
select
  'v_reorder_summary.branch_id is last column',
  case
    when vm.last_column = 'branch_id' and vm.row_count > 0 then 'PASS'
    when vm.last_column = 'branch_id' then 'WARN'
    else 'FAIL'
  end,
  jsonb_build_object(
    'last_column', vm.last_column,
    'view_row_count', vm.row_count,
    'columns', vm.columns
  )
from view_meta vm
order by check_name;
