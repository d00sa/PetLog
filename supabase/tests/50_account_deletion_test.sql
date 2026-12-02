\set ON_ERROR_STOP on

create role anon;
create role authenticated;
create role service_role;
create schema auth;
create schema storage;
create table auth.users (id uuid primary key);
create table storage.objects (bucket_id text, name text, owner uuid, owner_id text);
create table public.pets (id uuid primary key, owner_id uuid references auth.users);
create table public.diaries (owner_id uuid references auth.users);
create table public.walks (owner_id uuid references auth.users);
create table public.diary_legacy_folders (folder text, owner_id uuid references auth.users on delete cascade);
create table public.care_schedules (pet_id uuid references public.pets);
create table public.care_routines (id bigint primary key, pet_id uuid references public.pets);
create table public.care_records (routine_id bigint references public.care_routines on delete cascade);

\ir ../migrations/202612020001_delete_account.sql

insert into auth.users values ('11111111-1111-1111-1111-111111111111'), ('22222222-2222-2222-2222-222222222222');
insert into public.pets values
  ('aaaaaaaa-0000-0000-0000-000000000001', '11111111-1111-1111-1111-111111111111'),
  ('bbbbbbbb-0000-0000-0000-000000000001', '22222222-2222-2222-2222-222222222222');
insert into public.diaries select id from auth.users;
insert into public.walks select id from auth.users;
insert into public.care_schedules select id from public.pets;
insert into public.care_routines values
  (1, 'aaaaaaaa-0000-0000-0000-000000000001'), (2, 'bbbbbbbb-0000-0000-0000-000000000001');
insert into public.care_records values (1), (2);
insert into public.diary_legacy_folders values ('retired-pet', '11111111-1111-1111-1111-111111111111');
insert into storage.objects values
  ('diary-photos', 'retired-pet/diary.jpg', null, null),
  ('diary-photos', 'accounts/11111111-1111-1111-1111-111111111111/diary.jpg', null, null),
  ('pet-profile-photos', '11111111-1111-1111-1111-111111111111/profile.jpg', null, null),
  ('diary-photos', 'owned-object.jpg', null, '11111111-1111-1111-1111-111111111111'),
  ('diary-photos', 'accounts/22222222-2222-2222-2222-222222222222/diary.jpg', null, null);

do $$
declare
    account_id uuid := '11111111-1111-1111-1111-111111111111';
begin
    if has_function_privilege('authenticated', 'public.delete_petlog_account(uuid)', 'EXECUTE')
        or has_function_privilege('anon', 'public.account_storage_objects(uuid,integer)', 'EXECUTE') then
        raise exception 'Client roles must not be able to invoke account deletion RPCs';
    end if;
    if (select count(*) from public.account_storage_objects(account_id, 100)) <> 4 then
        raise exception 'Current, legacy, and uploader-owned objects should be found';
    end if;
    begin
        perform public.delete_petlog_account(account_id);
        raise exception 'Expected a storage guard failure';
    exception when raise_exception then
        if sqlerrm <> 'Account still owns storage objects' then raise; end if;
    end;
    if (select count(*) from public.diaries) <> 2 then
        raise exception 'A failed deletion must keep database records';
    end if;
    -- Simulate the separate Storage API completing object removal.
    delete from storage.objects o using public.account_storage_objects(account_id, 100) a
      where o.bucket_id = a.bucket and o.name = a.path;
end;
$$;

set role service_role;
select public.delete_petlog_account('11111111-1111-1111-1111-111111111111');
select public.delete_petlog_account('11111111-1111-1111-1111-111111111111');
reset role;

do $$
declare
    other_account uuid := '22222222-2222-2222-2222-222222222222';
    other_pet uuid := 'bbbbbbbb-0000-0000-0000-000000000001';
begin
    if (select array_agg(id) from auth.users) is distinct from array[other_account]
        or (select array_agg(owner_id) from public.diaries) is distinct from array[other_account]
        or (select array_agg(owner_id) from public.walks) is distinct from array[other_account]
        or (select array_agg(id) from public.pets) is distinct from array[other_pet]
        or (select array_agg(pet_id) from public.care_schedules) is distinct from array[other_pet]
        or (select array_agg(pet_id) from public.care_routines) is distinct from array[other_pet]
        or (select array_agg(routine_id) from public.care_records) is distinct from array[2::bigint]
        or (select array_agg(name) from storage.objects) is distinct from array['accounts/' || other_account::text || '/diary.jpg']
        or exists (select 1 from public.diary_legacy_folders) then
        raise exception 'Only the target account and its data should have been deleted';
    end if;
end;
$$;
