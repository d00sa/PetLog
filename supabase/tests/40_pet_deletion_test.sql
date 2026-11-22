\set ON_ERROR_STOP on
-- Run with psql -X -f supabase/tests/40_pet_deletion_test.sql against a fresh test PostgreSQL instance.
-- Use a separate fresh instance with -v legacy_diary_schema=1 to replay the older deployed schema.
\ir 00_stub_supabase.sql
\ir 10_legacy_data.sql

create table auth.users(id uuid primary key);
insert into auth.users values ('11111111-1111-1111-1111-111111111111'),
    ('22222222-2222-2222-2222-222222222222');
alter table public.pets add column profile_image_path text;
grant insert, delete on public.pets to authenticated;
create policy pets_insert_own on public.pets for insert to authenticated
    with check (owner_id = auth.uid());

create table public.care_schedules(id uuid primary key, pet_id uuid not null references public.pets(id),
    shared_group_id uuid);
create table public.walks(id uuid primary key, pet_id uuid not null references public.pets(id));
alter table public.walks enable row level security;
grant select on public.walks to authenticated;
create policy walks_select_own on public.walks for select to authenticated using (true);
create policy walks_insert_own on public.walks for insert to authenticated with check (true);
create policy walks_update_own on public.walks for update to authenticated using (true);
create policy walks_delete_own on public.walks for delete to authenticated using (true);
update public.diaries set photo_path = 'aaaaaaaa-0000-0000-0000-000000000001/2026-01-01/legacy.jpg';

\ir ../migrations/202611070001_care_routines_records.sql
\ir ../migrations/202611160001_diary_photos_and_write_policies.sql
\ir ../migrations/202611180001_diary_pet_tags.sql
\ir ../migrations/202611210001_walk_pets.sql
\ir ../migrations/202611210002_walk_ownership.sql

insert into public.pets(id, owner_id, name) values
    ('aaaaaaaa-0000-0000-0000-000000000002','11111111-1111-1111-1111-111111111111','초코');
update public.pets set profile_image_path =
    '11111111-1111-1111-1111-111111111111/aaaaaaaa-0000-0000-0000-000000000001/profile.jpg'
    where id = 'aaaaaaaa-0000-0000-0000-000000000001';
insert into public.diary_photos(diary_id, storage_path, sort_order, is_cover)
    select id, photo_path, 0, true from public.diaries;
insert into public.diary_pet_tags values ('d0000000-0000-0000-0000-000000000099',
    'aaaaaaaa-0000-0000-0000-000000000002');
insert into public.care_schedules values
    ('c0000000-0000-0000-0000-000000000001', 'aaaaaaaa-0000-0000-0000-000000000001', 'c0000000-0000-0000-0000-000000000099'),
    ('c0000000-0000-0000-0000-000000000002', 'aaaaaaaa-0000-0000-0000-000000000002', 'c0000000-0000-0000-0000-000000000099');
insert into public.care_routines(id, pet_id, category, title, period, target_count) values
    ('c0000000-0000-0000-0000-000000000003', 'aaaaaaaa-0000-0000-0000-000000000001', 'care', 'Care', 'daily', 1);
insert into public.care_records(routine_id, performed_on) values
    ('c0000000-0000-0000-0000-000000000003', '2026-01-01');
insert into public.walks values ('f0000000-0000-0000-0000-000000000001',
    'aaaaaaaa-0000-0000-0000-000000000001', '11111111-1111-1111-1111-111111111111');
insert into public.walk_pets values
    ('f0000000-0000-0000-0000-000000000001','aaaaaaaa-0000-0000-0000-000000000001'),
    ('f0000000-0000-0000-0000-000000000001','aaaaaaaa-0000-0000-0000-000000000002');
insert into storage.buckets(id, name) values ('pet-profile-photos', 'pet-profile-photos');
insert into storage.objects(bucket_id, name)
    select 'diary-photos', photo_path from public.diaries union all
    select 'pet-profile-photos', profile_image_path from public.pets where profile_image_path is not null;

\if :{?legacy_diary_schema}
alter table public.diaries drop constraint diaries_content_max_500;
drop trigger diaries_one_per_day_trg on public.diaries;
drop table public.diary_photos, public.diary_pet_tags;
alter table public.care_schedules drop column shared_group_id;
\endif

\ir ../migrations/202611220002_delete_pet_keep_history.sql

\if :{?legacy_diary_schema}
do $$
begin
    if (select count(*) from public.diary_photos p join public.diaries d on d.id = p.diary_id
        where p.is_cover and p.storage_path = d.photo_path) <> 1 then
        raise exception 'Legacy cover path was not backfilled';
    end if;
    if (select count(*) from public.diary_pet_tags t join public.diaries d on d.id = t.diary_id
        where t.pet_id = d.pet_id) <> 1 then
        raise exception 'Legacy pet tag was not backfilled';
    end if;
end;
$$;
-- Restore the shared-diary fixture used by the common deletion assertions below.
insert into public.diary_pet_tags(diary_id, pet_id)
    values ('d0000000-0000-0000-0000-000000000099', 'aaaaaaaa-0000-0000-0000-000000000002');
\endif

set role authenticated;
select set_config('request.jwt.claim.sub', '22222222-2222-2222-2222-222222222222', false);
do $$
begin
    begin
        perform public.delete_pet('aaaaaaaa-0000-0000-0000-000000000001');
        raise exception 'Another account deleted the pet';
    exception when insufficient_privilege then null;
    end;
end;
$$;
select set_config('request.jwt.claim.sub', '11111111-1111-1111-1111-111111111111', false);
do $$
declare receipt jsonb;
    first_pet uuid := 'aaaaaaaa-0000-0000-0000-000000000001';
    second_pet uuid := 'aaaaaaaa-0000-0000-0000-000000000002';
begin
    begin
        delete from public.pets where id = first_pet;
        raise exception 'Direct deletion bypassed the RPC';
    exception when insufficient_privilege then null;
    end;
    receipt := public.delete_pet(first_pet);
    if receipt->'schedule_ids' <> '["c0000000-0000-0000-0000-000000000001"]'::jsonb
        or receipt->>'profile_image_path' <>
            '11111111-1111-1111-1111-111111111111/aaaaaaaa-0000-0000-0000-000000000001/profile.jpg'
        or receipt is distinct from public.delete_pet(first_pet) then
        raise exception 'Inconsistent receipt: %', receipt;
    end if;
    if (select array_agg(pet_id) from public.diary_pet_tags) is distinct from array[second_pet]
        or (select array_agg(pet_id) from public.walk_pets) is distinct from array[second_pet] then
        raise exception 'Shared record lost the other pet';
    end if;
end;
$$;
reset role;
do $$
begin
    if (select count(*) from public.care_schedules where pet_id = 'aaaaaaaa-0000-0000-0000-000000000002') <> 1
        or (select count(*) from public.care_schedules) <> 1
        or exists (select 1 from public.care_routines)
        or exists (select 1 from public.care_records) then
        raise exception 'Care deletion did not preserve the other pet schedule';
    end if;
end;
$$;

set role authenticated;
select public.delete_pet('aaaaaaaa-0000-0000-0000-000000000002');
do $$
begin
    if exists (select 1 from public.pets)
        or (select count(*) from public.diaries where pet_id is null and length(content) = 700) <> 1
        or (select count(*) from public.diary_photos) <> 1
        or (select count(*) from public.walks where pet_id is null) <> 1
        or exists (select 1 from public.diary_pet_tags)
        or exists (select 1 from public.walk_pets)
        or (select count(*) from storage.objects where bucket_id = 'diary-photos') <> 1 then
        raise exception 'Account history became inaccessible after deleting its last pet';
    end if;
    update public.diaries set title = '수정';
    if not found then raise exception 'Preserved diary cannot be edited'; end if;
    insert into storage.objects(bucket_id, name) values
        ('diary-photos', 'accounts/11111111-1111-1111-1111-111111111111/2026-01-01/new.jpg');
    delete from storage.objects where bucket_id = 'pet-profile-photos';
    if not found then raise exception 'Profile photo cannot be cleaned up'; end if;
    begin
        insert into public.diaries(entry_date, title, content) values ('2026-01-01','Duplicate','Content');
        raise exception 'Diary limit per account was bypassed';
    exception when sqlstate 'DY001' then null;
    end;
    begin
        insert into public.diaries(entry_date, title, content) values ('2026-02-01','Too long',repeat('가', 501));
        raise exception 'Content limit was bypassed';
    exception when check_violation then null;
    end;
end;
$$;

select set_config('request.jwt.claim.sub', '22222222-2222-2222-2222-222222222222', false);
do $$
begin
    if exists (select 1 from public.diaries) or exists (select 1 from public.diary_photos)
        or exists (select 1 from public.walks) or exists (select 1 from public.pet_deletions)
        or exists (select 1 from storage.objects where bucket_id = 'diary-photos') then
        raise exception 'Another account gained access to retained records';
    end if;
    begin
        insert into public.pets(id, owner_id, name) values ('aaaaaaaa-0000-0000-0000-000000000001',
            '22222222-2222-2222-2222-222222222222', 'Reused ID');
        raise exception 'Deleted profile UUID could be reused by another account';
    exception when unique_violation then null;
    end;
end;
$$;
reset role;
select 'Pet deletion regression passed';
