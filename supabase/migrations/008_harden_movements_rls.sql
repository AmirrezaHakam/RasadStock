begin;

-- Branch-scoped admin check: global managers, or an explicit admin membership on the branch.
create or replace function public.is_branch_admin(target_branch_id uuid)
returns boolean
language sql
stable
security definer
set search_path = public, pg_temp
as $$
  select exists (
      select 1 from public.profiles p
      where p.id = auth.uid() and p.role = 'manager'
    )
    or exists (
      select 1 from public.branch_memberships m
      where m.user_id = auth.uid()
        and m.branch_id = target_branch_id
        and m.role = 'admin'
    );
$$;
revoke all on function public.is_branch_admin(uuid) from public, anon;
grant execute on function public.is_branch_admin(uuid) to authenticated;

-- Direct inserts: withdrawals must belong to a dispatch of the same branch;
-- restock/audit movements are restricted to branch admins. Append-only triggers are untouched.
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
        movement_type in ('RESTOCK', 'AUDIT')
        and dispatch_id is null
        and public.is_branch_admin(branch_id)
      )
    )
  );

commit;
