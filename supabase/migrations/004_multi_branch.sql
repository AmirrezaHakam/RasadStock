-- 004_multi_branch.sql
-- Multi-branch inventory: branch catalog, branch memberships, branch-scoped RLS,
-- admin inventory management, and append-only ledger protection.
--
-- The pilot currently has a single branch, so the default branch UUID below is a
-- fixed constant. Adding a NOT NULL DEFAULT column to the append-only ledger
-- assigns existing rows without issuing UPDATE statements against ledger history.

-- 1. Branches -----------------------------------------------------------------

create table if not exists public.branches (
  id uuid primary key default gen_random_uuid(),
  code text not null unique check (btrim(code) <> ''),
  name_fa text not null check (btrim(name_fa) <> ''),
  is_active boolean not null default true,
  created_at timestamptz not null default now()
);

insert into public.branches (id, code, name_fa, is_active)
values ('00000000-0000-0000-0000-000000000001', 'main', 'شعبه اصلی', true)
on conflict do nothing;

-- 2. Branch memberships -------------------------------------------------------

create table if not exists public.branch_memberships (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references public.profiles(id) on delete cascade,
  branch_id uuid not null references public.branches(id) on delete cascade,
  role text not null check (role in ('admin', 'supervisor')),
  created_at timestamptz not null default now(),
  unique (user_id, branch_id)
);

-- A supervisor belongs to exactly one branch; admins may belong to several.
create unique index if not exists ux_branch_memberships_one_supervisor
  on public.branch_memberships (user_id)
  where role = 'supervisor';

create index if not exists idx_branch_memberships_branch
  on public.branch_memberships (branch_id);

-- 3. Profile branch assignment ------------------------------------------------

alter table public.profiles
  add column if not exists branch_id uuid;

update public.profiles
set branch_id = '00000000-0000-0000-0000-000000000001'
where branch_id is null;

alter table public.profiles
  alter column branch_id set default '00000000-0000-0000-0000-000000000001',
  alter column branch_id set not null;

do $$
begin
  alter table public.profiles
    add constraint profiles_branch_id_fkey
    foreign key (branch_id) references public.branches(id);
exception
  when duplicate_object then null;
end $$;

create index if not exists idx_profiles_branch on public.profiles (branch_id);

-- Backfill memberships from the legacy profile role. Managers become branch
-- admins and staff become supervisors. This is metadata, not ledger history.
insert into public.branch_memberships (user_id, branch_id, role)
select
  p.id,
  p.branch_id,
  case when p.role = 'manager' then 'admin' else 'supervisor' end
from public.profiles p
on conflict do nothing;

-- 4. Branch-scoped catalog ----------------------------------------------------

alter table public.items
  add column if not exists branch_id uuid;

update public.items
set branch_id = '00000000-0000-0000-0000-000000000001'
where branch_id is null;

alter table public.items
  alter column branch_id set default '00000000-0000-0000-0000-000000000001',
  alter column branch_id set not null;

do $$
begin
  alter table public.items
    add constraint items_branch_id_fkey
    foreign key (branch_id) references public.branches(id);
exception
  when duplicate_object then null;
end $$;

alter table public.items
  add column if not exists sku text;

alter table public.items
  add column if not exists updated_at timestamptz not null default now();

alter table public.items
  drop constraint if exists items_name_key;

create unique index if not exists ux_items_branch_name
  on public.items (branch_id, name);

create unique index if not exists ux_items_branch_sku
  on public.items (branch_id, sku);

create index if not exists idx_items_branch_active
  on public.items (branch_id, is_active);

-- 5. Branch ownership for ledgers --------------------------------------------
-- ADD COLUMN with a constant DEFAULT does not rewrite or UPDATE existing rows.
-- Every pre-migration row belongs to the pilot's only branch.

alter table public.shift_dispatches
  add column if not exists branch_id uuid not null
  default '00000000-0000-0000-0000-000000000001'
  references public.branches(id);

alter table public.stock_movements
  add column if not exists branch_id uuid not null
  default '00000000-0000-0000-0000-000000000001'
  references public.branches(id);

create index if not exists idx_dispatches_branch_submitted
  on public.shift_dispatches (branch_id, submitted_at desc);

create index if not exists idx_movements_branch_created
  on public.stock_movements (branch_id, created_at desc);

-- 6. Append-only ledger guard -------------------------------------------------

create or replace function public.reject_ledger_mutation()
returns trigger
language plpgsql
as $$
begin
  raise exception 'Ledger tables are append-only; UPDATE and DELETE are forbidden.';
end $$;

drop trigger if exists trg_stock_movements_append_only on public.stock_movements;
create trigger trg_stock_movements_append_only
  before update or delete on public.stock_movements
  for each row execute function public.reject_ledger_mutation();

drop trigger if exists trg_stock_movements_truncate on public.stock_movements;
create trigger trg_stock_movements_truncate
  before truncate on public.stock_movements
  for each statement execute function public.reject_ledger_mutation();

drop trigger if exists trg_shift_dispatches_append_only on public.shift_dispatches;
create trigger trg_shift_dispatches_append_only
  before update or delete on public.shift_dispatches
  for each row execute function public.reject_ledger_mutation();

drop trigger if exists trg_shift_dispatches_truncate on public.shift_dispatches;
create trigger trg_shift_dispatches_truncate
  before truncate on public.shift_dispatches
  for each statement execute function public.reject_ledger_mutation();

-- 7. Authorization helpers ----------------------------------------------------

create or replace function public.current_user_role()
returns text
language sql
stable
security definer
set search_path = public
as $$
  select case
    when exists (
      select 1
      from public.branch_memberships m
      where m.user_id = auth.uid()
        and m.role = 'admin'
    ) then 'admin'
    else coalesce(
      (select p.role from public.profiles p where p.id = auth.uid()),
      'staff'
    )
  end
$$;

create or replace function public.is_admin()
returns boolean
language sql
stable
security definer
set search_path = public
as $$
  select public.current_user_role() in ('admin', 'manager')
$$;

create or replace function public.is_branch_member(target_branch_id uuid)
returns boolean
language sql
stable
security definer
set search_path = public
as $$
  select public.is_admin()
    or exists (
      select 1
      from public.branch_memberships m
      where m.user_id = auth.uid()
        and m.branch_id = target_branch_id
    )
$$;

grant execute on function public.current_user_role() to authenticated;
grant execute on function public.is_admin() to authenticated;
grant execute on function public.is_branch_member(uuid) to authenticated;

-- 8. Row level security -------------------------------------------------------

alter table public.branches enable row level security;
alter table public.branch_memberships enable row level security;
alter table public.profiles enable row level security;
alter table public.items enable row level security;
alter table public.item_unit_presets enable row level security;
alter table public.shift_dispatches enable row level security;
alter table public.stock_movements enable row level security;

drop policy if exists "members read branches" on public.branches;
create policy "members read branches"
  on public.branches for select
  to authenticated
  using (public.is_branch_member(id));

drop policy if exists "admins write branches" on public.branches;
create policy "admins write branches"
  on public.branches for insert
  to authenticated
  with check (public.is_admin());

drop policy if exists "admins update branches" on public.branches;
create policy "admins update branches"
  on public.branches for update
  to authenticated
  using (public.is_admin())
  with check (public.is_admin());

drop policy if exists "admins delete branches" on public.branches;
create policy "admins delete branches"
  on public.branches for delete
  to authenticated
  using (public.is_admin());

drop policy if exists "users read own memberships" on public.branch_memberships;
create policy "users read own memberships"
  on public.branch_memberships for select
  to authenticated
  using (user_id = auth.uid() or public.is_admin());

drop policy if exists "admins insert memberships" on public.branch_memberships;
create policy "admins insert memberships"
  on public.branch_memberships for insert
  to authenticated
  with check (public.is_admin());

drop policy if exists "admins update memberships" on public.branch_memberships;
create policy "admins update memberships"
  on public.branch_memberships for update
  to authenticated
  using (public.is_admin())
  with check (public.is_admin());

drop policy if exists "admins delete memberships" on public.branch_memberships;
create policy "admins delete memberships"
  on public.branch_memberships for delete
  to authenticated
  using (public.is_admin());

drop policy if exists "users read own profile" on public.profiles;
create policy "users read own profile"
  on public.profiles for select
  to authenticated
  using (id = auth.uid() or public.is_admin());

drop policy if exists "members read branch items" on public.items;
create policy "members read branch items"
  on public.items for select
  to authenticated
  using (public.is_branch_member(branch_id));

drop policy if exists "admins insert items" on public.items;
create policy "admins insert items"
  on public.items for insert
  to authenticated
  with check (public.is_admin());

drop policy if exists "admins update items" on public.items;
create policy "admins update items"
  on public.items for update
  to authenticated
  using (public.is_admin())
  with check (public.is_admin());

drop policy if exists "admins delete items" on public.items;
create policy "admins delete items"
  on public.items for delete
  to authenticated
  using (public.is_admin());

drop policy if exists "members read branch presets" on public.item_unit_presets;
create policy "members read branch presets"
  on public.item_unit_presets for select
  to authenticated
  using (
    exists (
      select 1
      from public.items i
      where i.id = item_id
        and public.is_branch_member(i.branch_id)
    )
  );

drop policy if exists "admins insert presets" on public.item_unit_presets;
create policy "admins insert presets"
  on public.item_unit_presets for insert
  to authenticated
  with check (public.is_admin());

drop policy if exists "admins update presets" on public.item_unit_presets;
create policy "admins update presets"
  on public.item_unit_presets for update
  to authenticated
  using (public.is_admin())
  with check (public.is_admin());

drop policy if exists "admins delete presets" on public.item_unit_presets;
create policy "admins delete presets"
  on public.item_unit_presets for delete
  to authenticated
  using (public.is_admin());

drop policy if exists "members read branch dispatches" on public.shift_dispatches;
create policy "members read branch dispatches"
  on public.shift_dispatches for select
  to authenticated
  using (public.is_branch_member(branch_id));

drop policy if exists "members insert own dispatches" on public.shift_dispatches;
create policy "members insert own dispatches"
  on public.shift_dispatches for insert
  to authenticated
  with check (
    public.is_branch_member(branch_id)
    and submitted_by = auth.uid()
  );

drop policy if exists "members read branch movements" on public.stock_movements;
create policy "members read branch movements"
  on public.stock_movements for select
  to authenticated
  using (public.is_branch_member(branch_id));

drop policy if exists "members insert own movements" on public.stock_movements;
create policy "members insert own movements"
  on public.stock_movements for insert
  to authenticated
  with check (
    public.is_branch_member(branch_id)
    and reported_by = auth.uid()
    and exists (
      select 1
      from public.items i
      where i.id = item_id
        and i.branch_id = stock_movements.branch_id
    )
    and (
      dispatch_id is null
      or exists (
        select 1
        from public.shift_dispatches d
        where d.id = dispatch_id
          and d.branch_id = stock_movements.branch_id
      )
    )
  );

grant select, insert, update, delete on public.branches, public.branch_memberships
  to authenticated;

-- 9. Branch-aware reorder view ------------------------------------------------
-- Keep the existing column order and append branch_id at the end so that
-- create or replace view remains valid.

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
    ) as suggested_biweekly_order,
    i.branch_id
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
  branch_id
from computed;

revoke all on public.v_reorder_summary from anon;
grant select on public.v_reorder_summary to authenticated;
