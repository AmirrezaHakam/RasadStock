-- 010_inventory_v2_schema.sql
-- Idempotent schema updates for Velenjak v2 real inventory baseline:
--   1. Searchable item aliases (text[] + GIN index)
--   2. OPENING_BALANCE movement type (delta_base >= 0) and branch-admin RLS insert
--   3. Uncounted (NULL) vs. out-of-stock (0) distinction in v_reorder_summary
-- Zero UPDATE/DELETE statements on append-only ledger tables.

begin;

-- 1. Searchable item aliases --------------------------------------------------

alter table public.items
  add column if not exists aliases text[] not null default '{}';

create index if not exists idx_items_aliases_gin
  on public.items using gin (aliases);

-- 2. OPENING_BALANCE movement type & constraints ------------------------------
-- Drop the original column-level delta_base check (delta_base <> 0) so
-- OPENING_BALANCE may record an explicit 0 baseline, while chk_movement_sign
-- continues to enforce non-zero/signed deltas for WITHDRAWAL, RESTOCK, AUDIT.

alter table public.stock_movements
  drop constraint if exists stock_movements_delta_base_check,
  drop constraint if exists stock_movements_movement_type_check,
  drop constraint if exists chk_movement_sign;

alter table public.stock_movements
  add constraint stock_movements_movement_type_check
    check (movement_type in ('WITHDRAWAL', 'RESTOCK', 'AUDIT', 'OPENING_BALANCE')),
  add constraint chk_movement_sign
    check (
      (movement_type = 'WITHDRAWAL' and delta_base < 0)
      or (movement_type = 'RESTOCK' and delta_base > 0)
      or (movement_type = 'AUDIT' and delta_base <> 0)
      or (movement_type = 'OPENING_BALANCE' and delta_base >= 0)
    );

-- 3. Harden stock_movements insert RLS for OPENING_BALANCE --------------------
-- Supervisors remain restricted to WITHDRAWAL linked to a same-branch dispatch.
-- Branch admins may insert RESTOCK, AUDIT, and OPENING_BALANCE (dispatch_id null).

drop policy if exists "members insert own movements" on public.stock_movements;
create policy "members insert own movements"
  on public.stock_movements for insert
  to authenticated
  with check (
    public.is_branch_member(branch_id)
    and reported_by = auth.uid()
    and exists (
      select 1 from public.items i
      where i.id = stock_movements.item_id
        and i.branch_id = stock_movements.branch_id
    )
    and (
      (
        movement_type = 'WITHDRAWAL'
        and dispatch_id is not null
        and exists (
          select 1 from public.shift_dispatches d
          where d.id = stock_movements.dispatch_id
            and d.branch_id = stock_movements.branch_id
        )
      )
      or (
        movement_type in ('RESTOCK', 'AUDIT', 'OPENING_BALANCE')
        and dispatch_id is null
        and public.is_branch_admin(branch_id)
      )
    )
  );

-- 4. Uncounted (NULL) vs. out-of-stock (0) in v_reorder_summary ---------------
-- Preserve exact existing column names and order, returning NULL current_stock
-- when an item has zero stock_movements rows, and append is_counted at the end.

create or replace view public.v_reorder_summary
with (security_invoker = true) as
with stats as (
  select
    m.item_id,
    count(m.id) as movement_count,
    sum(m.delta_base) as current_stock,
    coalesce(
      sum(abs(m.delta_base)) filter (
        where m.movement_type = 'WITHDRAWAL'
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

commit;
