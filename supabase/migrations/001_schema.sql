create extension if not exists pgcrypto;

-- 1. Staff & manager profiles linked to Supabase Auth
create table if not exists public.profiles (
  id uuid primary key references auth.users(id) on delete cascade,
  full_name text not null,
  role text not null check (role in ('staff', 'manager')),
  created_at timestamptz not null default now()
);

-- 2. Branch item catalog (one canonical base unit per item)
create table if not exists public.items (
  id uuid primary key default gen_random_uuid(),
  name text not null unique,
  category text not null,
  base_unit text not null, -- e.g. 'گرم', 'میلی‌لیتر', 'عدد', 'بسته'
  safety_stock_base numeric not null default 0 check (safety_stock_base >= 0),
  is_active boolean not null default true,
  created_at timestamptz not null default now()
);

-- 3. Quick-tap conversion presets per item
create table if not exists public.item_unit_presets (
  id uuid primary key default gen_random_uuid(),
  item_id uuid not null references public.items(id) on delete cascade,
  label text not null, -- e.g. '۱ بسته (۱ کیلو)', '۱ کارتن (۱۲ عددی)'
  multiplier_to_base numeric not null check (multiplier_to_base > 0),
  sort_order int not null default 0
);

-- 4. Shift warehouse dispatch list header (batch submission)
create table if not exists public.shift_dispatches (
  id uuid primary key,
  shift_label text not null, -- e.g. 'شیفت صبح', 'شیفت عصر'
  submitted_by uuid not null references public.profiles(id),
  note text,
  submitted_at timestamptz not null default now()
);

-- 5. Append-only inventory ledger
create table if not exists public.stock_movements (
  id uuid primary key,
  item_id uuid not null references public.items(id),
  dispatch_id uuid references public.shift_dispatches(id),
  delta_base numeric not null check (delta_base <> 0),
  movement_type text not null check (movement_type in ('WITHDRAWAL', 'RESTOCK', 'AUDIT')),
  reported_by uuid not null references public.profiles(id),
  note text,
  created_at timestamptz not null default now(),
  constraint chk_movement_sign check (
    (movement_type = 'WITHDRAWAL' and delta_base < 0)
    or (movement_type = 'RESTOCK' and delta_base > 0)
    or (movement_type = 'AUDIT' and delta_base <> 0)
  )
);

create index if not exists idx_movements_item_created
  on public.stock_movements (item_id, created_at desc);
create index if not exists idx_movements_dispatch
  on public.stock_movements (dispatch_id);
create index if not exists idx_dispatches_submitted_at
  on public.shift_dispatches (submitted_at desc);

-- 6. Manager stock health & bi-weekly reorder view
create or replace view public.v_reorder_summary
with (security_invoker = true) as
with stats as (
  select
    item_id,
    coalesce(sum(delta_base), 0) as current_stock,
    coalesce(
      sum(abs(delta_base)) filter (
        where movement_type = 'WITHDRAWAL'
          and created_at >= now() - interval '14 days'
      ) / 14.0,
      0
    ) as avg_daily_burn
  from public.stock_movements
  group by item_id
),
computed as (
  select
    i.id as item_id,
    i.name,
    i.category,
    i.base_unit,
    i.safety_stock_base,
    coalesce(s.current_stock, 0) as current_stock,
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
    ) as suggested_biweekly_order
  from public.items i
  left join stats s on s.item_id = i.id
  where i.is_active = true
)
select
  *,
  case
    when est_days_remaining is not null and est_days_remaining < 5 then 'CRITICAL'
    when est_days_remaining is not null and est_days_remaining <= 10 then 'LOW'
    else 'HEALTHY'
  end as stock_status
from computed;

revoke all on public.v_reorder_summary from anon;
grant select on public.v_reorder_summary to authenticated;