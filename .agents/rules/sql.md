---
trigger: glob
globs: "*.sql"
description: Append-only ledger and Row Level Security rules for Supabase migrations.
---

# SQL Rules (Append-Only Ledger + RLS)

## Append-only ledger (non-negotiable)

- `stock_movements` and `shift_dispatches` are immutable ledgers.
- Migrations MUST NOT contain `UPDATE`, `DELETE`, `TRUNCATE`, `MERGE`, or `INSERT ... ON CONFLICT DO UPDATE` targeting these tables.
- Corrections are made by inserting a compensating row (new movement / new dispatch), never by mutating history.
- Never drop or rename columns of these tables in a way that rewrites history; add nullable columns instead.
- Enforce at the database level with a trigger, e.g.:

```sql
create or replace function public.reject_ledger_mutation()
returns trigger
language plpgsql
as $$
begin
    raise exception 'append-only ledger: % is not allowed on %', tg_op, tg_table_name;
end;
$$;

create trigger stock_movements_append_only
before update or delete on public.stock_movements
for each row execute function public.reject_ledger_mutation();

create trigger shift_dispatches_append_only
before update or delete on public.shift_dispatches
for each row execute function public.reject_ledger_mutation();
```

## Row Level Security (RLS)

- Every table created in `public` MUST have `alter table public.<table> enable row level security;` in the same migration.
- Default posture is deny: no policy means no access. Never add a `USING (true)` policy for `anon`.
- Policies MUST authorize by authenticated identity, using `auth.uid()` (and role checks), not client-supplied ids:

```sql
create policy "read own branch movements"
on public.stock_movements
for select
to authenticated
using (
    exists (
        select 1
        from public.profiles p
        where p.id = auth.uid()
          and p.branch_id = stock_movements.branch_id
    )
);
```

- `INSERT` policies must use `with check (...)`, not `using (...)`.
- Do not grant `UPDATE`/`DELETE` on `stock_movements` or `shift_dispatches` to any role; if grants are managed explicitly, keep `grant select, insert` only.
- `anon` gets no write access. If anonymous reads are required, scope them to explicitly publishable views, never base ledger tables.
- `service_role` keys MUST NOT be shipped to Android/Web clients; only the anon key is used client-side.
- `security definer` functions must set `search_path = public, pg_temp` and be schema-qualified.
- Policies must be explicit about the role: `to authenticated`, `to anon`, or `to service_role`.
- Add an index on every column used in a policy predicate (for example `branch_id`, `user_id`) to avoid full scans.
