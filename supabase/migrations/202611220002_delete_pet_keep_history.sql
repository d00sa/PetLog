begin;

-- A pet must never be deleted against the old walk schema, where records depend on pets.
do $$
begin
    if to_regclass('public.walk_pets') is null or not exists (
        select 1 from pg_catalog.pg_attribute
        where attrelid = to_regclass('public.walks') and attname = 'owner_id' and not attisdropped
    ) or not exists (
        select 1 from pg_catalog.pg_constraint
        where contype = 'f' and conrelid = to_regclass('public.walks')
            and confrelid = to_regclass('public.pets') and confdeltype = 'n'
            and conkey = array[(select attnum from pg_catalog.pg_attribute
                where attrelid = to_regclass('public.walks') and attname = 'pet_id' and not attisdropped)]
    ) then
        raise exception 'Apply walk migrations 202611210001 and 202611210002 before pet deletion';
    end if;
    if to_regclass('public.care_routines') is null then
        raise exception 'Apply care routines migration 202611070001 before pet deletion';
    end if;
end;
$$;

-- Keep pre-limit diary text during both the ownership backfill and FK updates on pet deletion.
alter table public.diaries drop constraint if exists diaries_content_max_500;
create function public.check_diary_content_length()
returns trigger language plpgsql set search_path = '' as $$
begin
    if tg_op = 'UPDATE' and new.content is not distinct from old.content then
        return new;
    end if;
    if char_length(new.content) > 500 then
        raise check_violation using message = 'Diary content exceeds 500 characters',
            constraint = 'diaries_content_max_500';
    end if;
    return new;
end;
$$;
create trigger check_diary_content_length before insert or update of content on public.diaries
    for each row execute function public.check_diary_content_length();

alter table public.diaries add column owner_id uuid references auth.users(id) on delete cascade;
update public.diaries d set owner_id = p.owner_id from public.pets p where p.id = d.pet_id;

-- Replace the pet reference by its columns so an older FK name cannot leave a cascade in place.
do $$
declare fk_name text;
begin
    for fk_name in
        select conname from pg_catalog.pg_constraint
        where contype = 'f' and conrelid = 'public.diaries'::regclass and confrelid = 'public.pets'::regclass
            and conkey = array[(select attnum from pg_catalog.pg_attribute
                where attrelid = 'public.diaries'::regclass and attname = 'pet_id' and not attisdropped)]
            and confkey = array[(select attnum from pg_catalog.pg_attribute
                where attrelid = 'public.pets'::regclass and attname = 'id' and not attisdropped)]
    loop
        execute format('alter table public.diaries drop constraint %I', fk_name);
    end loop;
end;
$$;

alter table public.diaries alter column owner_id set not null,
    alter column owner_id set default auth.uid(), alter column pet_id drop not null,
    add constraint diaries_pet_id_fkey foreign key (pet_id) references public.pets(id) on delete set null;
create index diaries_owner_date_idx on public.diaries(owner_id, entry_date);

-- Existing duplicate days remain editable. Serialize competing new entries for the same day.
create or replace function public.diaries_one_per_day()
returns trigger language plpgsql set search_path = '' as $$
begin
    if tg_op = 'UPDATE' and (new.owner_id, new.entry_date) = (old.owner_id, old.entry_date) then
        return new;
    end if;
    perform pg_advisory_xact_lock(hashtextextended('diary:' || new.owner_id || ':' || new.entry_date, 0));
    if exists (select 1 from public.diaries d where d.owner_id = new.owner_id
            and d.entry_date = new.entry_date and d.id <> new.id) then
        raise exception 'diary_already_exists_for_day' using errcode = 'DY001';
    end if;
    return new;
end;
$$;
drop trigger if exists diaries_one_per_day_trg on public.diaries;
create trigger diaries_one_per_day_trg before insert or update of entry_date, owner_id on public.diaries
    for each row execute function public.diaries_one_per_day();

-- Replace the original pet-based policies, including policies from the base schema.
alter table public.diaries enable row level security;
grant select, insert, update, delete on public.diaries to authenticated;

do $$
declare policy_name text;
begin
    for policy_name in select policyname from pg_policies where schemaname = 'public' and tablename = 'diaries' loop
        execute format('drop policy %I on public.diaries', policy_name);
    end loop;
end;
$$;
create policy diary_rows_own on public.diaries for all to authenticated
    using (owner_id = (select auth.uid()))
    with check (owner_id = (select auth.uid()) and (pet_id is null or exists (
        select 1 from public.pets p where p.id = diaries.pet_id and p.owner_id = diaries.owner_id)));

-- Older deployments may still store only diaries.photo_path and diaries.pet_id.
do $$
begin
    if to_regclass('public.diary_photos') is null then
        create table public.diary_photos (
            id uuid primary key default gen_random_uuid(),
            diary_id uuid not null references public.diaries(id) on delete cascade,
            storage_path text not null check (length(btrim(storage_path)) > 0),
            sort_order smallint not null check (sort_order between 0 and 2),
            is_cover boolean not null default false,
            created_at timestamptz not null default now(),
            unique (diary_id, sort_order),
            unique (diary_id, storage_path)
        );
        create unique index diary_photos_one_cover_idx on public.diary_photos(diary_id) where is_cover;
        insert into public.diary_photos(diary_id, storage_path, sort_order, is_cover)
            select id, photo_path, 0, true from public.diaries where length(btrim(photo_path)) > 0;
    end if;

    if to_regclass('public.diary_pet_tags') is null then
        create table public.diary_pet_tags (
            diary_id uuid not null references public.diaries(id) on delete cascade,
            pet_id uuid not null references public.pets(id) on delete cascade,
            created_at timestamptz not null default now(),
            primary key (diary_id, pet_id)
        );
        create index diary_pet_tags_pet_idx on public.diary_pet_tags(pet_id);
        insert into public.diary_pet_tags(diary_id, pet_id)
            select id, pet_id from public.diaries where pet_id is not null;
    end if;
end;
$$;

alter table public.diary_photos enable row level security;
revoke all on public.diary_photos from public, anon;
grant select, insert, update, delete on public.diary_photos to authenticated;
drop policy if exists diary_photos_own on public.diary_photos;
create policy diary_photos_own on public.diary_photos for all to authenticated
    using (exists (select 1 from public.diaries d where d.id = diary_photos.diary_id
        and d.owner_id = (select auth.uid())))
    with check (exists (select 1 from public.diaries d where d.id = diary_photos.diary_id
        and d.owner_id = (select auth.uid())));

alter table public.diary_pet_tags enable row level security;
revoke all on public.diary_pet_tags from public, anon;
grant select, insert, update, delete on public.diary_pet_tags to authenticated;
drop policy if exists diary_pet_tags_own on public.diary_pet_tags;
create policy diary_pet_tags_own on public.diary_pet_tags for all to authenticated
    using (exists (select 1 from public.diaries d where d.id = diary_pet_tags.diary_id
        and d.owner_id = (select auth.uid())))
    with check (exists (select 1 from public.diaries d where d.id = diary_pet_tags.diary_id
        and d.owner_id = (select auth.uid())) and exists (select 1 from public.pets p
        where p.id = diary_pet_tags.pet_id and p.owner_id = (select auth.uid())));

create table public.diary_legacy_folders (
    folder text primary key,
    owner_id uuid not null references auth.users(id) on delete cascade
);
alter table public.diary_legacy_folders enable row level security;
revoke all on public.diary_legacy_folders from public, anon, authenticated;
grant select on public.diary_legacy_folders to authenticated;
create policy own_diary_legacy_folders on public.diary_legacy_folders for select to authenticated
    using (owner_id = (select auth.uid()));
insert into public.diary_legacy_folders(folder, owner_id) select id::text, owner_id from public.pets;

-- Reserve the folder when a pet is registered so a deleted UUID cannot be reused.
create function public.reserve_diary_legacy_folder()
returns trigger language plpgsql security definer set search_path = '' as $$
begin
    insert into public.diary_legacy_folders(folder, owner_id) values (new.id::text, new.owner_id);
    return new;
end;
$$;
revoke all on function public.reserve_diary_legacy_folder() from public, anon, authenticated;
create trigger reserve_diary_legacy_folder after insert on public.pets
    for each row execute function public.reserve_diary_legacy_folder();

-- Older app versions can still upload to a live pet folder. Historical folders remain readable and deletable.
create function public.diary_photo_path_is_owned(path text, allow_archived boolean)
returns boolean language sql stable set search_path = '' as $$
    select (storage.foldername(path))[1] = 'accounts' and (storage.foldername(path))[2] = (select auth.uid())::text
        or exists (select 1 from public.diary_legacy_folders f where f.folder = (storage.foldername(path))[1]
            and f.owner_id = (select auth.uid()) and (allow_archived or exists (
                select 1 from public.pets p where p.id::text = f.folder and p.owner_id = f.owner_id)));
$$;
revoke all on function public.diary_photo_path_is_owned(text, boolean) from public, anon;
grant execute on function public.diary_photo_path_is_owned(text, boolean) to authenticated;

insert into storage.buckets(id, name, public, file_size_limit, allowed_mime_types)
values ('diary-photos', 'diary-photos', false, 5242880, array['image/jpeg', 'image/png', 'image/webp'])
on conflict (id) do nothing;

drop policy if exists diary_photos_storage_select on storage.objects;
drop policy if exists diary_photos_storage_insert on storage.objects;
drop policy if exists diary_photos_storage_update on storage.objects;
drop policy if exists diary_photos_storage_delete on storage.objects;
create policy diary_photos_storage_select on storage.objects for select to authenticated
    using (bucket_id = 'diary-photos' and public.diary_photo_path_is_owned(name, true));
create policy diary_photos_storage_insert on storage.objects for insert to authenticated
    with check (bucket_id = 'diary-photos' and public.diary_photo_path_is_owned(name, false));
create policy diary_photos_storage_update on storage.objects for update to authenticated
    using (bucket_id = 'diary-photos' and public.diary_photo_path_is_owned(name, false))
    with check (bucket_id = 'diary-photos' and public.diary_photo_path_is_owned(name, false));
create policy diary_photos_storage_delete on storage.objects for delete to authenticated
    using (bucket_id = 'diary-photos' and public.diary_photo_path_is_owned(name, true));

create table public.pet_deletions (
    pet_id uuid primary key,
    owner_id uuid not null references auth.users(id) on delete cascade,
    schedule_ids uuid[] not null,
    profile_image_path text
);
alter table public.pet_deletions enable row level security;
revoke all on public.pet_deletions from public, anon, authenticated;
grant select on public.pet_deletions to authenticated;
create index pet_deletions_owner_photo_idx on public.pet_deletions(owner_id, profile_image_path);
create policy own_pet_deletions on public.pet_deletions for select to authenticated
    using (owner_id = (select auth.uid()));

create policy deleted_pet_profile_photo_select on storage.objects for select to authenticated
    using (bucket_id = 'pet-profile-photos' and exists (select 1 from public.pet_deletions d
        where d.owner_id = (select auth.uid()) and d.profile_image_path = objects.name));
create policy deleted_pet_profile_photo_delete on storage.objects for delete to authenticated
    using (bucket_id = 'pet-profile-photos' and exists (select 1 from public.pet_deletions d
        where d.owner_id = (select auth.uid()) and d.profile_image_path = objects.name));

revoke delete on public.pets from public, anon, authenticated;
create function public.delete_pet(p_pet_id uuid)
returns jsonb language plpgsql security definer set search_path = '' as $$
declare
    caller uuid := auth.uid();
    photo text;
    schedules uuid[];
    receipt public.pet_deletions%rowtype;
begin
    if caller is null or p_pet_id is null then
        raise exception 'pet_not_found' using errcode = '42501';
    end if;

    select p.profile_image_path into photo from public.pets p
        where p.id = p_pet_id and p.owner_id = caller for update;
    if found then
        with removed as (delete from public.care_schedules where pet_id = p_pet_id returning id)
            select coalesce(array_agg(id order by id), '{}'::uuid[]) into schedules from removed;
        delete from public.care_routines where pet_id = p_pet_id;

        -- A receipt may grant Storage access only to a path inside the deleted profile's folder.
        if photo not like caller::text || '/' || p_pet_id::text || '/%' then
            photo := null;
        end if;
        insert into public.pet_deletions(pet_id, owner_id, schedule_ids, profile_image_path)
            values (p_pet_id, caller, schedules, photo) returning * into receipt;
        delete from public.pets where id = p_pet_id and owner_id = caller;
    else
        select * into receipt from public.pet_deletions d where d.pet_id = p_pet_id and d.owner_id = caller;
        if not found then
            raise exception 'pet_not_found' using errcode = '42501';
        end if;
    end if;

    return jsonb_build_object('schedule_ids', receipt.schedule_ids, 'profile_image_path', receipt.profile_image_path);
end;
$$;
revoke all on function public.delete_pet(uuid) from public, anon;
grant execute on function public.delete_pet(uuid) to authenticated;

commit;
