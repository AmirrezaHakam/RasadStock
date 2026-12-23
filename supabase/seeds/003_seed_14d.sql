do $$
declare
  v_staff_id uuid;
  v_manager_id uuid;
  v_d int;
  v_am_dispatch uuid;
  v_pm_dispatch uuid;
  v_am_ts timestamptz;
  v_pm_ts timestamptz;

  -- Item IDs
  id_coffee uuid;
  id_milk uuid;
  id_cup12 uuid;
  id_caramel uuid;
  id_sugar uuid;
  id_hotchoc uuid;
  id_matcha uuid;
  id_lid12 uuid;
  id_oatmilk uuid;
  id_napkin uuid;
begin
  select id into v_staff_id from auth.users where email = 'supervisor@demo.local';
  select id into v_manager_id from auth.users where email = 'manager@demo.local';

  if v_staff_id is null or v_manager_id is null then
    raise exception 'Create supervisor@demo.local and manager@demo.local in Supabase Auth first.';
  end if;

  -- Clean previous demo data for idempotent re-runs
  delete from public.stock_movements;
  delete from public.shift_dispatches;
  delete from public.item_unit_presets;
  delete from public.items;

  insert into public.profiles (id, full_name, role) values
    (v_staff_id, 'مسئول شیفت (نسخه دمو)', 'staff'),
    (v_manager_id, 'مدیر شعبه (نسخه دمو)', 'manager')
  on conflict (id) do update set full_name = excluded.full_name, role = excluded.role;

  -- Insert catalog items
  insert into public.items (name, category, base_unit, safety_stock_base)
    values ('دانه قهوه اسپرسو', 'مواد اولیه بار', 'گرم', 3000) returning id into id_coffee;
  insert into public.items (name, category, base_unit, safety_stock_base)
    values ('شیر پرچرب', 'لبنیات', 'میلی‌لیتر', 15000) returning id into id_milk;
  insert into public.items (name, category, base_unit, safety_stock_base)
    values ('لیوان بیرون‌بر ۱۲ اونس', 'ملزومات سرو', 'عدد', 500) returning id into id_cup12;
  insert into public.items (name, category, base_unit, safety_stock_base)
    values ('سیروپ کارامل', 'سیروپ و طعم‌دهنده', 'میلی‌لیتر', 1500) returning id into id_caramel;
  insert into public.items (name, category, base_unit, safety_stock_base)
    values ('شکر ساشه‌ای', 'ملزومات سرو', 'عدد', 600) returning id into id_sugar;
  insert into public.items (name, category, base_unit, safety_stock_base)
    values ('پودر هات‌چاکلت', 'مواد اولیه بار', 'گرم', 1000) returning id into id_hotchoc;
  insert into public.items (name, category, base_unit, safety_stock_base)
    values ('پودر ماچا', 'مواد اولیه بار', 'گرم', 200) returning id into id_matcha;
  insert into public.items (name, category, base_unit, safety_stock_base)
    values ('درب لیوان ۱۲ اونس', 'ملزومات سرو', 'عدد', 500) returning id into id_lid12;
  insert into public.items (name, category, base_unit, safety_stock_base)
    values ('شیر جو دوسر', 'لبنیات', 'میلی‌لیتر', 4000) returning id into id_oatmilk;
  insert into public.items (name, category, base_unit, safety_stock_base)
    values ('دستمال کاغذی بار', 'بهداشتی و مصرفی', 'بسته', 10) returning id into id_napkin;

  -- Quick-tap unit presets
  insert into public.item_unit_presets (item_id, label, multiplier_to_base, sort_order) values
    (id_coffee, '۱ بسته (۱ کیلو)', 1000, 1),
    (id_coffee, 'نصف بسته (۵۰۰ گرم)', 500, 2),
    (id_milk, '۱ پاکت (۱ لیتر)', 1000, 1),
    (id_milk, '۱ کارتن (۱۲ عددی)', 12000, 2),
    (id_cup12, '۱ رول (۵۰ عددی)', 50, 1),
    (id_cup12, '۱ کارتن (۱۰۰۰ عددی)', 1000, 2),
    (id_caramel, '۱ بطری (۷۵۰ میل)', 750, 1),
    (id_sugar, '۱ بسته (۲۰۰ عددی)', 200, 1),
    (id_hotchoc, '۱ بسته (۱ کیلو)', 1000, 1),
    (id_hotchoc, '۲۵۰ گرم', 250, 2),
    (id_matcha, '۱ قوطی (۱۰۰ گرم)', 100, 1),
    (id_lid12, '۱ رول (۱۰۰ عددی)', 100, 1),
    (id_oatmilk, '۱ پاکت (۱ لیتر)', 1000, 1),
    (id_oatmilk, '۱ کارتن (۶ عددی)', 6000, 2),
    (id_napkin, '۱ بسته', 1, 1),
    (id_napkin, '۱ باکس (۱۰ بسته)', 10, 2);

  -- Opening bi-weekly restock 14 days ago
  insert into public.stock_movements (id, item_id, delta_base, movement_type, reported_by, note, created_at) values
    (gen_random_uuid(), id_coffee,  20000,  'RESTOCK', v_manager_id, 'شارژ اولیه انبار شعبه', now() - interval '14 days' - interval '1 hour'),
    (gen_random_uuid(), id_milk,   108000,  'RESTOCK', v_manager_id, 'شارژ اولیه انبار شعبه', now() - interval '14 days' - interval '1 hour'),
    (gen_random_uuid(), id_cup12,    2500,  'RESTOCK', v_manager_id, 'شارژ اولیه انبار شعبه', now() - interval '14 days' - interval '1 hour'),
    (gen_random_uuid(), id_caramel,  6000,  'RESTOCK', v_manager_id, 'شارژ اولیه انبار شعبه', now() - interval '14 days' - interval '1 hour'),
    (gen_random_uuid(), id_sugar,    4000,  'RESTOCK', v_manager_id, 'شارژ اولیه انبار شعبه', now() - interval '14 days' - interval '1 hour'),
    (gen_random_uuid(), id_hotchoc, 10000,  'RESTOCK', v_manager_id, 'شارژ اولیه انبار شعبه', now() - interval '14 days' - interval '1 hour'),
    (gen_random_uuid(), id_matcha,   2000,  'RESTOCK', v_manager_id, 'شارژ اولیه انبار شعبه', now() - interval '14 days' - interval '1 hour'),
    (gen_random_uuid(), id_lid12,    4000,  'RESTOCK', v_manager_id, 'شارژ اولیه انبار شعبه', now() - interval '14 days' - interval '1 hour'),
    (gen_random_uuid(), id_oatmilk, 40000,  'RESTOCK', v_manager_id, 'شارژ اولیه انبار شعبه', now() - interval '14 days' - interval '1 hour'),
    (gen_random_uuid(), id_napkin,     60,  'RESTOCK', v_manager_id, 'شارژ اولیه انبار شعبه', now() - interval '14 days' - interval '1 hour');

  -- 14 days of morning & evening shift dispatches (strictly within last 14 days)
  for v_d in 0..13 loop
    v_am_dispatch := gen_random_uuid();
    v_pm_dispatch := gen_random_uuid();
    v_am_ts := now() - ((v_d || ' days')::interval) - interval '6 hours';
    v_pm_ts := now() - ((v_d || ' days')::interval) - interval '2 hours';

    insert into public.shift_dispatches (id, shift_label, submitted_by, note, submitted_at) values
      (v_am_dispatch, 'شیفت صبح', v_staff_id, case when v_d = 0 then 'تحویل اول وقت از انبار' else null end, v_am_ts),
      (v_pm_dispatch, 'شیفت عصر', v_staff_id, case when v_d = 1 then 'مصرف بالای نوشیدنی سرد' else null end, v_pm_ts);

    -- Morning shift withdrawals
    insert into public.stock_movements (id, item_id, dispatch_id, delta_base, movement_type, reported_by, created_at) values
      (gen_random_uuid(), id_coffee,  v_am_dispatch,  -700, 'WITHDRAWAL', v_staff_id, v_am_ts),
      (gen_random_uuid(), id_milk,    v_am_dispatch, -4000, 'WITHDRAWAL', v_staff_id, v_am_ts),
      (gen_random_uuid(), id_cup12,   v_am_dispatch,   -75, 'WITHDRAWAL', v_staff_id, v_am_ts),
      (gen_random_uuid(), id_sugar,   v_am_dispatch,  -200, 'WITHDRAWAL', v_staff_id, v_am_ts),
      (gen_random_uuid(), id_lid12,   v_am_dispatch,   -75, 'WITHDRAWAL', v_staff_id, v_am_ts),
      (gen_random_uuid(), id_oatmilk, v_am_dispatch, -1000, 'WITHDRAWAL', v_staff_id, v_am_ts),
      (gen_random_uuid(), id_napkin,  v_am_dispatch,    -2, 'WITHDRAWAL', v_staff_id, v_am_ts);

    -- Evening shift withdrawals
    insert into public.stock_movements (id, item_id, dispatch_id, delta_base, movement_type, reported_by, created_at) values
      (gen_random_uuid(), id_coffee,  v_pm_dispatch,  -500, 'WITHDRAWAL', v_staff_id, v_pm_ts),
      (gen_random_uuid(), id_milk,    v_pm_dispatch, -3000, 'WITHDRAWAL', v_staff_id, v_pm_ts),
      (gen_random_uuid(), id_cup12,   v_pm_dispatch,   -50, 'WITHDRAWAL', v_staff_id, v_pm_ts),
      (gen_random_uuid(), id_caramel, v_pm_dispatch,  -300, 'WITHDRAWAL', v_staff_id, v_pm_ts),
      (gen_random_uuid(), id_hotchoc, v_pm_dispatch,  -350, 'WITHDRAWAL', v_staff_id, v_pm_ts),
      (gen_random_uuid(), id_matcha,  v_pm_dispatch,   -60, 'WITHDRAWAL', v_staff_id, v_pm_ts),
      (gen_random_uuid(), id_lid12,   v_pm_dispatch,   -50, 'WITHDRAWAL', v_staff_id, v_pm_ts),
      (gen_random_uuid(), id_oatmilk, v_pm_dispatch,  -500, 'WITHDRAWAL', v_staff_id, v_pm_ts);
  end loop;
end $$;
