begin;

alter table public.shift_dispatches
  add column if not exists is_delayed boolean not null default false;

create or replace view public.v_shift_consolidated_lists with (security_invoker = true) as
with headers as (
  select d.branch_id, case when d.shift_date = '-infinity'::date then (d.submitted_at at time zone 'Asia/Tehran')::date else d.shift_date end as shift_date,
    case when d.supervisor_id is null and d.supervisor_name = '' and d.shift_label in ('شیفت شب', 'شیفت عصر') then 'NIGHT' else d.shift_slot end as shift_slot,
    coalesce((array_agg(nullif(d.supervisor_name,'') order by d.submitted_at desc,d.id desc)
      filter (where d.supervisor_name <> ''))[1], '') as supervisor_name,
    max(d.submitted_at) as last_updated_at, count(*) as submission_count,
    bool_or(d.is_delayed) as has_delayed_entry
  from public.shift_dispatches d group by 1, 2, 3
)
select h.branch_id,h.shift_date,h.shift_slot,h.supervisor_name,h.last_updated_at,h.submission_count,
  count(i.item_id) as total_distinct_items, coalesce(sum(i.quantity),0) as total_quantity,
  h.has_delayed_entry
from headers h left join public.v_shift_consolidated_items i using (branch_id,shift_date,shift_slot)
group by h.branch_id,h.shift_date,h.shift_slot,h.supervisor_name,h.last_updated_at,h.submission_count,h.has_delayed_entry;

revoke all on public.v_shift_consolidated_lists from anon;
grant select on public.v_shift_consolidated_lists to authenticated;

-- One transaction per draft. A retry of a confirmed submission returns its original ID.
drop function if exists public.submit_shift_batch(uuid,uuid,date,text,uuid,text,text,jsonb);
create or replace function public.submit_shift_batch(
  p_id uuid, p_branch uuid, p_date date, p_slot text, p_supervisor uuid, p_supervisor_name text,
  p_note text, p_lines jsonb, p_is_delayed boolean default false
) returns uuid language plpgsql security invoker set search_path = public, pg_temp as $$
declare
  chosen_name text;
begin
  if not public.is_branch_member(p_branch) or p_date is null or not isfinite(p_date)
     or p_date > (now() at time zone 'Asia/Tehran')::date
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
      and is_delayed = coalesce(p_is_delayed, false)
  ) then
    return p_id;
  end if;
  insert into public.shift_dispatches(id,branch_id,submitted_by,shift_date,shift_slot,shift_label,supervisor_id,supervisor_name,note,is_delayed)
  values (p_id,p_branch,auth.uid(),p_date,p_slot,case p_slot when 'MORNING' then 'شیفت صبح' else 'شیفت شب' end,
          p_supervisor,chosen_name,p_note,coalesce(p_is_delayed, false));
  insert into public.stock_movements(id,branch_id,dispatch_id,item_id,reported_by,delta_base,movement_type,note)
  select x.id,p_branch,p_id,x.item_id,auth.uid(),-x.quantity,'WITHDRAWAL',x.note
  from jsonb_to_recordset(p_lines) as x(id uuid,item_id uuid,quantity numeric,note text);
  return p_id;
end $$;
revoke all on function public.submit_shift_batch(uuid,uuid,date,text,uuid,text,text,jsonb,boolean) from public, anon;
grant execute on function public.submit_shift_batch(uuid,uuid,date,text,uuid,text,text,jsonb,boolean) to authenticated;
commit;
