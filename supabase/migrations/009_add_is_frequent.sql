-- Add is_frequent flag for high-turnover items without altering item categories.
-- Marks the 37 Velenjak high-turnover SKUs in branch '00000000-0000-0000-0000-000000000001'.
-- Zero DELETE statements.

begin;

alter table public.items
  add column if not exists is_frequent boolean not null default false;

update public.items
set is_frequent = coalesce(
      sku = any (array[
        'PKG-009', -- هولدر شانه تخم مرغی 2 عددی
        'PKG-014', -- ظرف باگاس
        'PKG-015', -- چنگال یکبار مصرف
        'PKG-016', -- کارد یکبار مصرف
        'PKG-017', -- قاشق یکبار مصرف
        'PKG-021', -- کیسه زباله 90*70
        'TEA-003', -- چای سیاه
        'TEA-004', -- چای گل گاو زبان
        'TEA-002', -- چای سبز
        'TEA-007', -- چای ماسالا
        'TEA-008', -- چای به لیمو
        'SYR-001', -- سس کارامل
        'SYR-006', -- Syrup آناناس
        'SYR-007', -- Syrup پشن فروت
        'SYR-012', -- Syrup توت فرنگی
        'SYR-021', -- Syrup وانیل
        'CUP-001', -- لیوان سرد مشکی 500cc
        'CUP-002', -- درب لیوان سرد مشکی 500cc
        'CUP-003', -- لیوان سرد سفید
        'CUP-004', -- درب لیوان سرد سفید
        'CUP-005', -- لیوان اسپرسو
        'CUP-006', -- لیوان گرم کورتادو سایز 220
        'CUP-008', -- لیوان گرم سایز 420
        'CUP-009', -- درب لیوان گرم سایز 420
        'CUP-010', -- نی مشکی سایز 8
        'CUP-012', -- نی سفید سایز 8
        'COF-009', -- قهوه رست شده 100
        'COF-010', -- قهوه رست شده 50/50
        'CLN-018', -- دستکش یکبار مصرف
        'ING-004', -- شیر بادام
        'ING-007', -- پودر کاکائو
        'ING-011', -- شکلات چیپسی بار تلخ
        'ING-017', -- کپسول خامه
        'ING-019', -- چی پف شکلاتی
        'ING-021', -- کرن فلکس
        'ING-022', -- خامه شکلاتی
        'MSC-001'  -- رول پرینتر
      ]),
      false
    ),
    updated_at = now()
where branch_id = '00000000-0000-0000-0000-000000000001'
  and is_frequent is distinct from coalesce(
    sku = any (array[
      'PKG-009', 'PKG-014', 'PKG-015', 'PKG-016', 'PKG-017', 'PKG-021',
      'TEA-003', 'TEA-004', 'TEA-002', 'TEA-007', 'TEA-008',
      'SYR-001', 'SYR-006', 'SYR-007', 'SYR-012', 'SYR-021',
      'CUP-001', 'CUP-002', 'CUP-003', 'CUP-004', 'CUP-005', 'CUP-006',
      'CUP-008', 'CUP-009', 'CUP-010', 'CUP-012',
      'COF-009', 'COF-010', 'CLN-018',
      'ING-004', 'ING-007', 'ING-011', 'ING-017', 'ING-019', 'ING-021', 'ING-022',
      'MSC-001'
    ]),
    false
  );

commit;
