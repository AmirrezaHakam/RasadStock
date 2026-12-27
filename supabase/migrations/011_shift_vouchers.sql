-- 011_shift_vouchers.sql
-- Consolidated shift voucher staging tables, RLS policies, stock_movements
-- compatibility updates (batch_id + DISPATCH movement type), and atomic
-- finalize_shift_voucher RPC.
-- Zero UPDATE/DELETE statements on append-only ledger tables.

begin;

-- 1. Consolidated shift vouchers header ---------------------------------------

create table if not exists public.shift_vouchers (
  id uuid primary key default gen_random_uuid(),
  branch_id uuid not null references public.branches(id),
  shift_date date not null,
  shift_type text not null check (shift_type in ('MORNING', 'NIGHT')),
  status text not null default 'OPEN' check (status in ('OPEN', 'FINALIZED')),
  note text,
  created_by uuid not null references public.profiles(id),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  finalized_by uuid references public.profiles(id),
  finalized_at timestamptz,
  constraint uq_shift_vouchers_branch_date_type unique (branch_id, shift_date, shift_type),
  constraint chk_shift_vouchers_finalized check (
    (status = 'OPEN' and finalized_at is null and finalized_by is null)
    or (status = 'FINALIZED' and finalized_at is not null)
  )
);

create index if not exists idx_shift_vouchers_branch_date
  on public.shift_vouchers (branch_id, shift_date desc, shift_type);

-- 2. Consolidated shift voucher line items ------------------------------------

create table if not exists public.shift_voucher_items (
  id uuid primary key default gen_random_uuid(),
  voucher_id uuid not null references public.shift_vouchers(id) on delete cascade,
  item_id uuid not null references public.items(id),
  qty_base numeric not null check (qty_base > 0),
  note text,
  updated_by uuid references public.profiles(id),
  updated_at timestamptz not null default now(),
  constraint uq_shift_voucher_items_voucher_item unique (voucher_id, item_id)
);

create index if not exists idx_shift_voucher_items_voucher
  on public.shift_voucher_items (voucher_id);

create index if not exists idx_shift_voucher_items_item
  on public.shift_voucher_items (item_id);

-- 3. Additive stock_movements support for DISPATCH + batch_id -----------------
-- Preserve all existing append-only triggers and dispatch_id history.

alter table public.stock_movements
  add column if not exists batch_id uuid references public.shift_vouchers(id);

create index if not exists idx_stock_movements_batch
  on public.stock_movements (batch_id)
  where batch_id is not null;

alter table public.stock_movements
  drop constraint if exists stock_movements_movement_type_check,
  drop constraint if exists chk_movement_sign;

alter table public.stock_movements
  add constraint stock_movements_movement_type_check
    check (movement_type in ('WITHDRAWAL', 'DISPATCH', 'RESTOCK', 'AUDIT', 'OPENING_BALANCE')),
  add constraint chk_movement_sign
    check (
      (movement_type in ('WITHDRAWAL', 'DISPATCH') and delta_base < 0)
      or (movement_type = 'RESTOCK' and delta_base > 0)
      or (movement_type = 'AUDIT' and delta_base <> 0)
      or (movement_type = 'OPENING_BALANCE' and delta_base >= 0)
    );

-- 4. Include DISPATCH in v_reorder_summary burn rate --------------------------
-- Preserve exact existing column names and order from 010_inventory_v2_schema.sql.

create or replace view public.v_reorder_summary
with (security_invoker = true) as
with stats as (
  select
    m.item_id,
    count(m.id) as movement_count,
    sum(m.delta_base) as current_stock,
    coalesce(
      sum(abs(m.delta_base)) filter (
        where m.movement_type in ('WITHDRAWAL', 'DISPATCH')
          and m.created_at >= now() - interval '14 days'
      ) / 14.0,
      0
    ) as avg_daily_burn
  from public.stock_movements m
  group by m.item_id
),
computed as (
  select
    i.id as item_id,
    i.name,
    i.category,
    i.base_unit,
    i.safety_stock_base,
    s.current_stock,
    round(coalesce(s.avg_daily_burn, 0), 2) as avg_daily_burn,
    case
      when coalesce(s.avg_daily_burn, 0) > 0
        then round(greatest(coalesce(s.current_stock, 0), 0) / s.avg_daily_burn, 1)
      else null
    end as est_days_remaining,
    greatest(
      0,
      round(
        (coalesce(s.avg_daily_burn, 0) * 14) + i.safety_stock_base - coalesce(s.current_stock, 0),
        2
      )
    ) as suggested_biweekly_order,
    i.branch_id,
    coalesce(s.movement_count, 0) > 0 as is_counted
  from public.items i
  left join stats s on s.item_id = i.id
  where i.is_active = true
)
select
  item_id,
  name,
  category,
  base_unit,
  safety_stock_base,
  current_stock,
  avg_daily_burn,
  est_days_remaining,
  suggested_biweekly_order,
  case
    when est_days_remaining is not null and est_days_remaining < 5 then 'CRITICAL'
    when est_days_remaining is not null and est_days_remaining <= 10 then 'LOW'
    else 'HEALTHY'
  end as stock_status,
  branch_id,
  is_counted
from computed;

revoke all on public.v_reorder_summary from anon;
grant select on public.v_reorder_summary to authenticated;

-- 5. Row level security -------------------------------------------------------

alter table public.shift_vouchers enable row level security;
alter table public.shift_voucher_items enable row level security;

revoke all on public.shift_vouchers, public.shift_voucher_items from anon;
grant select, insert, update, delete on public.shift_vouchers, public.shift_voucher_items to authenticated;

drop policy if exists "members read branch shift vouchers" on public.shift_vouchers;
create policy "members read branch shift vouchers"
  on public.shift_vouchers for select
  to authenticated
  using (public.is_branch_member(branch_id));

drop policy if exists "members insert open shift vouchers" on public.shift_vouchers;
create policy "members insert open shift vouchers"
  on public.shift_vouchers for insert
  to authenticated
  with check (
    public.is_branch_member(branch_id)
    and status = 'OPEN'
    and created_by = auth.uid()
    and finalized_by is null
    and finalized_at is null
  );

drop policy if exists "members update open shift vouchers" on public.shift_vouchers;
create policy "members update open shift vouchers"
  on public.shift_vouchers for update
  to authenticated
  using (
    public.is_branch_member(branch_id)
    and status = 'OPEN'
  )
  with check (
    public.is_branch_member(branch_id)
    and status = 'OPEN'
    and finalized_by is null
    and finalized_at is null
  );

drop policy if exists "admins delete open shift vouchers" on public.shift_vouchers;
create policy "admins delete open shift vouchers"
  on public.shift_vouchers for delete
  to authenticated
  using (
    public.is_branch_admin(branch_id)
    and status = 'OPEN'
  );

drop policy if exists "members read branch shift voucher items" on public.shift_voucher_items;
create policy "members read branch shift voucher items"
  on public.shift_voucher_items for select
  to authenticated
  using (
    exists (
      select 1
      from public.shift_vouchers v
      where v.id = shift_voucher_items.voucher_id
        and public.is_branch_member(v.branch_id)
    )
  );

drop policy if exists "members insert open shift voucher items" on public.shift_voucher_items;
create policy "members insert open shift voucher items"
  on public.shift_voucher_items for insert
  to authenticated
  with check (
    exists (
      select 1
      from public.shift_vouchers v
      join public.items i on i.id = shift_voucher_items.item_id
      where v.id = shift_voucher_items.voucher_id
        and v.status = 'OPEN'
        and public.is_branch_member(v.branch_id)
        and i.branch_id = v.branch_id
    )
  );

drop policy if exists "members update open shift voucher items" on public.shift_voucher_items;
create policy "members update open shift voucher items"
  on public.shift_voucher_items for update
  to authenticated
  using (
    exists (
      select 1
      from public.shift_vouchers v
      where v.id = shift_voucher_items.voucher_id
        and v.status = 'OPEN'
        and public.is_branch_member(v.branch_id)
    )
  )
  with check (
    exists (
      select 1
      from public.shift_vouchers v
      join public.items i on i.id = shift_voucher_items.item_id
      where v.id = shift_voucher_items.voucher_id
        and v.status = 'OPEN'
        and public.is_branch_member(v.branch_id)
        and i.branch_id = v.branch_id
    )
  );

drop policy if exists "members delete open shift voucher items" on public.shift_voucher_items;
create policy "members delete open shift voucher items"
  on public.shift_voucher_items for delete
  to authenticated
  using (
    exists (
      select 1
      from public.shift_vouchers v
      where v.id = shift_voucher_items.voucher_id
        and v.status = 'OPEN'
        and public.is_branch_member(v.branch_id)
    )
  );

-- 6. Atomic finalization RPC --------------------------------------------------

create or replace function public.finalize_shift_voucher(p_voucher_id uuid)
returns uuid
language plpgsql
security definer
set search_path = public, pg_temp
as $$
declare
  v_caller uuid := auth.uid();
  v_voucher public.shift_vouchers%rowtype;
  v_item_count integer;
begin
  if v_caller is null then
    raise exception 'Authentication required' using errcode = '42501';
  end if;

  select *
    into v_voucher
  from public.shift_vouchers
  where id = p_voucher_id
  for update;

  if not found then
    raise exception 'Shift voucher not found: %', p_voucher_id using errcode = 'P0002';
  end if;

  if not public.is_branch_member(v_voucher.branch_id) then
    raise exception 'Forbidden: caller is not a member of voucher branch' using errcode = '42501';
  end if;

  if v_voucher.status <> 'OPEN' then
    raise exception 'Shift voucher is already finalized' using errcode = '22023';
  end if;

  select count(*)
    into v_item_count
  from public.shift_voucher_items
  where voucher_id = v_voucher.id;

  if v_item_count = 0 then
    raise exception 'Cannot finalize an empty shift voucher' using errcode = '22023';
  end if;

  insert into public.stock_movements (
    id,
    branch_id,
    item_id,
    dispatch_id,
    batch_id,
    delta_base,
    movement_type,
    reported_by,
    note
  )
  select
    gen_random_uuid(),
    v_voucher.branch_id,
    vi.item_id,
    null,
    v_voucher.id,
    -vi.qty_base,
    'DISPATCH',
    v_caller,
    coalesce(nullif(btrim(vi.note), ''), v_voucher.note)
  from public.shift_voucher_items vi
  where vi.voucher_id = v_voucher.id;

  update public.shift_vouchers
  set status = 'FINALIZED',
      finalized_by = v_caller,
      finalized_at = now(),
      updated_at = now()
  where id = v_voucher.id;

  return v_voucher.id;
end $$;

revoke all on function public.finalize_shift_voucher(uuid) from public, anon;
grant execute on function public.finalize_shift_voucher(uuid) to authenticated;

commit;
