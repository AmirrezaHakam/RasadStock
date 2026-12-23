-- Idempotent provisioning for the 4 Velenjak branch pilot users.
-- Prerequisites: create all 4 accounts first in Supabase Auth (Authentication -> Users).
-- Replace the placeholder emails below with the real emails before executing.
-- Contains ZERO passwords and ZERO DELETE statements.

do $$
declare
  v_branch_id constant uuid := '00000000-0000-0000-0000-000000000001';
  v_missing text;
begin
  drop table if exists pg_temp.velenjak_users_seed;
  create temp table pg_temp.velenjak_users_seed (
    email text primary key,
    full_name text not null,
    profile_role text not null check (profile_role in ('staff', 'manager')),
    membership_role text not null check (membership_role in ('admin', 'supervisor'))
  ) on commit drop;

  -- Editable mapping: swap placeholder emails before running in Supabase SQL Editor.
  insert into pg_temp.velenjak_users_seed (email, full_name, profile_role, membership_role)
  values
    ('nasrin.replace-me@example.com',   'نسرین یزدان پرست', 'manager', 'admin'),
    ('sadra.replace-me@example.com',    'صدرا طریقی',       'manager', 'admin'),
    ('shayan.replace-me@example.com',   'شایان جهانمنش',    'staff',   'supervisor'),
    ('alireza.replace-me@example.com',  'علیرضا میرجمالی',  'staff',   'supervisor');

  -- Abort atomically before any writes if any Auth account is missing.
  select string_agg(s.email, ', ' order by s.email)
    into v_missing
  from pg_temp.velenjak_users_seed as s
  left join auth.users as u
    on lower(u.email) = lower(s.email)
  where u.id is null;

  if v_missing is not null then
    raise exception 'Missing auth.users entries for email(s): %. Create these accounts in Supabase Auth first.', v_missing;
  end if;

  -- Upsert public.profiles with role and default branch assignment.
  insert into public.profiles as p (id, full_name, role, branch_id)
  select u.id, s.full_name, s.profile_role, v_branch_id
  from pg_temp.velenjak_users_seed as s
  join auth.users as u
    on lower(u.email) = lower(s.email)
  on conflict (id) do update
  set full_name = excluded.full_name,
      role = excluded.role,
      branch_id = excluded.branch_id
  where (p.full_name, p.role, p.branch_id)
    is distinct from
    (excluded.full_name, excluded.role, excluded.branch_id);

  -- Upsert branch_memberships for Velenjak branch.
  insert into public.branch_memberships as m (user_id, branch_id, role)
  select u.id, v_branch_id, s.membership_role
  from pg_temp.velenjak_users_seed as s
  join auth.users as u
    on lower(u.email) = lower(s.email)
  on conflict (user_id, branch_id) do update
  set role = excluded.role
  where m.role is distinct from excluded.role;

  -- Ensure all 4 names appear active in shift_supervisors (exact spelling from 006_shift_workflow.sql).
  insert into public.shift_supervisors as ss (branch_id, full_name, is_active)
  select v_branch_id, s.full_name, true
  from pg_temp.velenjak_users_seed as s
  on conflict (branch_id, full_name) do update
  set is_active = true
  where ss.is_active is distinct from true;
end $$;

-- Verification query (run separately after provisioning):
-- select
--   u.email,
--   p.id,
--   p.full_name,
--   p.role as profile_role,
--   p.branch_id as profile_branch_id,
--   m.role as membership_role,
--   ss.is_active as supervisor_active
-- from public.profiles as p
-- join auth.users as u on u.id = p.id
-- left join public.branch_memberships as m
--   on m.user_id = p.id
--  and m.branch_id = '00000000-0000-0000-0000-000000000001'
-- left join public.shift_supervisors as ss
--   on ss.branch_id = '00000000-0000-0000-0000-000000000001'
--  and ss.full_name = p.full_name
-- where p.branch_id = '00000000-0000-0000-0000-000000000001'
-- order by m.role, p.full_name;
