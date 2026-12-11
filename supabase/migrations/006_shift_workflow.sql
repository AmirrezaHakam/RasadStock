begin;

create table if not exists public.shift_supervisors (
  id uuid primary key default gen_random_uuid(),
  branch_id uuid not null references public.branches(id) on delete cascade,
  full_name text not null check (btrim(full_name) <> ''),
  is_active boolean not null default true,
  created_at timestamptz not null default now()
);
create unique index if not exists ux_shift_supervisors_branch_name on public.shift_supervisors(branch_id, full_name);
create index if not exists ix_shift_supervisors_branch_active on public.shift_supervisors(branch_id, is_active);
alter table public.shift_supervisors enable row level security;
revoke all on public.shift_supervisors from anon;
grant select, insert, update, delete on public.shift_supervisors to authenticated;
drop policy if exists supervisor_directory on public.shift_supervisors;
create policy supervisor_directory on public.shift_supervisors for select to authenticated
  using (is_active and public.is_branch_member(branch_id));
drop policy if exists supervisor_management on public.shift_supervisors;
create policy supervisor_management on public.shift_supervisors for all to authenticated
  using (public.is_admin()) with check (public.is_admin());

insert into public.shift_supervisors(branch_id, full_name) values
  ('00000000-0000-0000-0000-000000000001', 'نسرین یزدان پرست'),
  ('00000000-0000-0000-0000-000000000001', 'صدرا طریقی'),
  ('00000000-0000-0000-0000-000000000001', 'علیرضا میرجمالی'),
  ('00000000-0000-0000-0000-000000000001', 'شایان جهانمنش')
on conflict (branch_id, full_name) do update set is_active = true;

-- A constant marks historical rows. Their real shift date is derived in the views.
alter table public.shift_dispatches
  add column if not exists shift_date date not null default '-infinity'::date,
  add column if not exists shift_slot text not null default 'MORNING' check (shift_slot in ('MORNING','NIGHT')),
  add column if not exists supervisor_id uuid references public.shift_supervisors(id),
  add column if not exists supervisor_name text not null default '';
alter table public.shift_dispatches alter column shift_date set default current_date;

-- Keep directory records that still identify historical dispatches.
update public.shift_supervisors as s
set is_active = false
where s.branch_id = '00000000-0000-0000-0000-000000000001'
  and s.full_name in ('سرشیفت یک', 'سرشیفت دو')
  and s.is_active
  and exists (select 1 from public.shift_dispatches d where d.supervisor_id = s.id);

delete from public.shift_supervisors as s
where s.branch_id = '00000000-0000-0000-0000-000000000001'
  and s.full_name in ('سرشیفت یک', 'سرشیفت دو')
  and not exists (select 1 from public.shift_dispatches d where d.supervisor_id = s.id);

create index if not exists ix_dispatches_branch_date_slot on public.shift_dispatches(branch_id, shift_date desc, shift_slot);

-- Validate the branch and snapshot even for direct authenticated inserts.
drop policy if exists confirmed_dispatch_supervisor on public.shift_dispatches;
create policy confirmed_dispatch_supervisor on public.shift_dispatches as restrictive
  for insert to authenticated with check (
    (supervisor_id is null and (supervisor_name = '' or btrim(supervisor_name) <> ''))
    or (
      supervisor_id is not null and exists (
        select 1 from public.shift_supervisors s
        where s.id = shift_dispatches.supervisor_id and s.branch_id = shift_dispatches.branch_id
          and s.is_active and s.full_name = shift_dispatches.supervisor_name
      )
    )
  );

create or replace view public.v_shift_consolidated_items with (security_invoker = true) as
select d.branch_id, case when d.shift_date = '-infinity'::date then (d.submitted_at at time zone 'Asia/Tehran')::date else d.shift_date end as shift_date,
  case when d.supervisor_id is null and d.supervisor_name = '' and d.shift_label in ('شیفت شب', 'شیفت عصر') then 'NIGHT' else d.shift_slot end as shift_slot,
  i.id as item_id, i.name, i.base_unit, sum(-m.delta_base) as quantity
from public.shift_dispatches d
join public.stock_movements m on m.dispatch_id = d.id and m.branch_id = d.branch_id
join public.items i on i.id = m.item_id and i.branch_id = d.branch_id
where m.movement_type = 'WITHDRAWAL'
group by 1, 2, 3, i.id, i.name, i.base_unit;

create or replace view public.v_shift_consolidated_lists with (security_invoker = true) as
with headers as (
  select d.branch_id, case when d.shift_date = '-infinity'::date then (d.submitted_at at time zone 'Asia/Tehran')::date else d.shift_date end as shift_date,
    case when d.supervisor_id is null and d.supervisor_name = '' and d.shift_label in ('شیفت شب', 'شیفت عصر') then 'NIGHT' else d.shift_slot end as shift_slot,
    coalesce((array_agg(nullif(d.supervisor_name,'') order by d.submitted_at desc,d.id desc)
      filter (where d.supervisor_name <> ''))[1], '') as supervisor_name,
    max(d.submitted_at) as last_updated_at, count(*) as submission_count
  from public.shift_dispatches d group by 1, 2, 3
)
select h.*, count(i.item_id) as total_distinct_items, coalesce(sum(i.quantity),0) as total_quantity
from headers h left join public.v_shift_consolidated_items i using (branch_id,shift_date,shift_slot)
group by h.branch_id,h.shift_date,h.shift_slot,h.supervisor_name,h.last_updated_at,h.submission_count;

revoke all on public.v_shift_consolidated_lists, public.v_shift_consolidated_items from anon;
grant select on public.v_shift_consolidated_lists, public.v_shift_consolidated_items to authenticated;

-- One transaction per draft. A retry of a confirmed submission returns its original ID.
drop function if exists public.submit_shift_batch(uuid,uuid,date,text,uuid,text,jsonb);
create or replace function public.submit_shift_batch(
  p_id uuid, p_branch uuid, p_date date, p_slot text, p_supervisor uuid, p_supervisor_name text,
  p_note text, p_lines jsonb
) returns uuid language plpgsql security invoker set search_path = public, pg_temp as $$
declare
  chosen_name text;
begin
  if not public.is_branch_member(p_branch) or p_date is null or not isfinite(p_date)
     or jsonb_typeof(p_lines) is distinct from 'array' or jsonb_array_length(p_lines) = 0 then
    raise exception 'Invalid shift batch';
  end if;
  if p_supervisor is not null then
    select s.full_name into strict chosen_name
    from public.shift_supervisors s
    where s.id = p_supervisor and s.branch_id = p_branch and s.is_active;
  else
    chosen_name := nullif(btrim(p_supervisor_name), '');
    if chosen_name is null then
      raise exception 'Substitute name is required';
    end if;
  end if;

  perform pg_advisory_xact_lock(hashtextextended(p_id::text, 0));
  if exists (
    select 1 from public.shift_dispatches
    where id = p_id and submitted_by = auth.uid()
      and branch_id = p_branch and shift_date = p_date and shift_slot = p_slot
      and supervisor_id is not distinct from p_supervisor and supervisor_name = chosen_name
  ) then
    return p_id;
  end if;
  insert into public.shift_dispatches(id,branch_id,submitted_by,shift_date,shift_slot,shift_label,supervisor_id,supervisor_name,note)
  values (p_id,p_branch,auth.uid(),p_date,p_slot,case p_slot when 'MORNING' then 'شیفت صبح' else 'شیفت شب' end,
          p_supervisor,chosen_name,p_note);
  insert into public.stock_movements(id,branch_id,dispatch_id,item_id,reported_by,delta_base,movement_type,note)
  select x.id,p_branch,p_id,x.item_id,auth.uid(),-x.quantity,'WITHDRAWAL',x.note
  from jsonb_to_recordset(p_lines) as x(id uuid,item_id uuid,quantity numeric,note text);
  return p_id;
end $$;
revoke all on function public.submit_shift_batch(uuid,uuid,date,text,uuid,text,text,jsonb) from public, anon;
grant execute on function public.submit_shift_batch(uuid,uuid,date,text,uuid,text,text,jsonb) to authenticated;
commit;
