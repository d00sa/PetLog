-- 일기 쓰기/수정/삭제 + 사진 최대 3장 지원.
-- 기존 pets, diaries, walks, care_* 테이블의 데이터는 건드리지 않고, 없는 것만 추가합니다.
-- 여러 번 실행해도 안전합니다 (이미 있는 것은 건너뜀).
begin;

-- 1) 일기 본문 500자 제한. 이미 500자를 넘는 옛 일기가 있어도 실패하지 않도록 NOT VALID 로 추가
--    (새로 저장/수정하는 행부터 검사합니다).
do $$
begin
    if not exists (
        select 1 from pg_constraint
        where conname = 'diaries_content_max_500' and conrelid = 'public.diaries'::regclass
    ) then
        alter table public.diaries
            add constraint diaries_content_max_500 check (char_length(content) <= 500) not valid;
    end if;
end $$;

-- 2) 일기 사진 (일기 한 건당 최대 3장, 대표 1장)
create table if not exists public.diary_photos (
    id uuid primary key default gen_random_uuid(),
    diary_id uuid not null references public.diaries(id) on delete cascade,
    storage_path text not null check (length(btrim(storage_path)) > 0),
    sort_order smallint not null check (sort_order between 0 and 2),
    is_cover boolean not null default false,
    created_at timestamptz not null default now(),
    unique (diary_id, sort_order),
    unique (diary_id, storage_path)
);

-- 대표 사진은 일기당 하나만
create unique index if not exists diary_photos_one_cover_idx
    on public.diary_photos(diary_id) where is_cover;

alter table public.diary_photos enable row level security;
alter table public.diaries enable row level security;

revoke all on public.diary_photos from public, anon;
grant select, insert, update, delete on public.diary_photos to authenticated;
grant select, insert, update, delete on public.diaries to authenticated;

-- 3) 정책: 내 반려견(pets.owner_id = 나)의 일기/사진만 읽고 쓸 수 있음.
--    기존 diaries 읽기 정책은 그대로 두고, 이 마이그레이션이 만드는 정책은 diary_* 이름을 씁니다.
drop policy if exists diary_rows_insert_own on public.diaries;
drop policy if exists diary_rows_update_own on public.diaries;
drop policy if exists diary_rows_delete_own on public.diaries;
drop policy if exists diary_rows_select_own on public.diaries;
drop policy if exists diary_photos_own on public.diary_photos;

create policy diary_rows_select_own on public.diaries
    for select to authenticated using (exists (
        select 1 from public.pets p
        where p.id = diaries.pet_id and p.owner_id = (select auth.uid())
    ));

create policy diary_rows_insert_own on public.diaries
    for insert to authenticated with check (exists (
        select 1 from public.pets p
        where p.id = diaries.pet_id and p.owner_id = (select auth.uid())
    ));

create policy diary_rows_update_own on public.diaries
    for update to authenticated
    using (exists (
        select 1 from public.pets p
        where p.id = diaries.pet_id and p.owner_id = (select auth.uid())
    ))
    with check (exists (
        select 1 from public.pets p
        where p.id = diaries.pet_id and p.owner_id = (select auth.uid())
    ));

create policy diary_rows_delete_own on public.diaries
    for delete to authenticated using (exists (
        select 1 from public.pets p
        where p.id = diaries.pet_id and p.owner_id = (select auth.uid())
    ));

create policy diary_photos_own on public.diary_photos
    for all to authenticated
    using (exists (
        select 1 from public.diaries d
        join public.pets p on p.id = d.pet_id
        where d.id = diary_photos.diary_id and p.owner_id = (select auth.uid())
    ))
    with check (exists (
        select 1 from public.diaries d
        join public.pets p on p.id = d.pet_id
        where d.id = diary_photos.diary_id and p.owner_id = (select auth.uid())
    ));

-- 4) 사진 저장소(Storage): 비공개 버킷. 파일 경로는 "{pet_id}/{yyyy-MM-dd}/{uuid}.jpg"
--    첫 폴더가 내 반려견의 id 일 때만 읽기/올리기/지우기를 허용합니다. 사진 한 장 최대 5MB, 이미지 형식만.
insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
values ('diary-photos', 'diary-photos', false, 5242880, array['image/jpeg', 'image/png', 'image/webp'])
on conflict (id) do update
    set file_size_limit = excluded.file_size_limit,
        allowed_mime_types = excluded.allowed_mime_types;

drop policy if exists diary_photos_storage_select on storage.objects;
drop policy if exists diary_photos_storage_insert on storage.objects;
drop policy if exists diary_photos_storage_update on storage.objects;
drop policy if exists diary_photos_storage_delete on storage.objects;

-- 주의: 서브쿼리 안의 name 이 pets.name 으로 읽히지 않도록 objects.name 으로 명시합니다.
create policy diary_photos_storage_select on storage.objects
    for select to authenticated using (
        bucket_id = 'diary-photos' and exists (
            select 1 from public.pets p
            where p.id::text = (storage.foldername(objects.name))[1]
              and p.owner_id = (select auth.uid())
        )
    );

create policy diary_photos_storage_insert on storage.objects
    for insert to authenticated with check (
        bucket_id = 'diary-photos' and exists (
            select 1 from public.pets p
            where p.id::text = (storage.foldername(objects.name))[1]
              and p.owner_id = (select auth.uid())
        )
    );

create policy diary_photos_storage_update on storage.objects
    for update to authenticated using (
        bucket_id = 'diary-photos' and exists (
            select 1 from public.pets p
            where p.id::text = (storage.foldername(objects.name))[1]
              and p.owner_id = (select auth.uid())
        )
    ) with check (
        bucket_id = 'diary-photos' and exists (
            select 1 from public.pets p
            where p.id::text = (storage.foldername(objects.name))[1]
              and p.owner_id = (select auth.uid())
        )
    );

create policy diary_photos_storage_delete on storage.objects
    for delete to authenticated using (
        bucket_id = 'diary-photos' and exists (
            select 1 from public.pets p
            where p.id::text = (storage.foldername(objects.name))[1]
              and p.owner_id = (select auth.uid())
        )
    );

commit;
