grant usage on schema public to anon, authenticated;

grant select, insert, update, delete on public.items, public.item_unit_presets to authenticated;
grant select on public.profiles to authenticated;
grant select, insert on public.shift_dispatches, public.stock_movements to authenticated;
grant select on public.v_reorder_summary to authenticated;
grant execute on function public.current_user_role() to authenticated;
