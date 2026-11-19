-- 일기 반려견 태그 + "하루에 일기 한 편" 규칙.
--  * 일기는 한 사용자가 하루에 한 편만 쓸 수 있다 (반려견이 여러 마리여도 한 편).
--  * 한 일기에는 반려견 태그를 0개 ~ (내 반려견 수)개 붙일 수 있다.
-- 선행 조건: 202611160001_diary_photos_and_write_policies.sql
-- diaries.pet_id (NOT NULL) 는 그대로 둡니다. "소유 반려견(기준)" 역할만 하며, 태그와는 별개입니다.
-- 여러 번 실행해도 안전합니다. 기존 데이터는 지우거나 바꾸지 않습니다.
begin;

-- 1) 태그 테이블
create table if not exists public.diary_pet_tags (
    diary_id uuid not null references public.diaries(id) on delete cascade,
    pet_id uuid not null references public.pets(id) on delete cascade,
    created_at timestamptz not null default now(),
    primary key (diary_id, pet_id)
);
create index if not exists diary_pet_tags_pet_idx on public.diary_pet_tags(pet_id);

alter table public.diary_pet_tags enable row level security;
revoke all on public.diary_pet_tags from public, anon;
grant select, insert, update, delete on public.diary_pet_tags to authenticated;

-- 내 일기에, 내 반려견만 태그할 수 있음
drop policy if exists diary_pet_tags_own on public.diary_pet_tags;
create policy diary_pet_tags_own on public.diary_pet_tags
    for all to authenticated
    using (exists (
        select 1 from public.diaries d
        join public.pets p on p.id = d.pet_id
        where d.id = diary_pet_tags.diary_id and p.owner_id = (select auth.uid())
    ))
    with check (
        exists (
            select 1 from public.diaries d
            join public.pets p on p.id = d.pet_id
            where d.id = diary_pet_tags.diary_id and p.owner_id = (select auth.uid())
        )
        and exists (
            select 1 from public.pets t
            where t.id = diary_pet_tags.pet_id and t.owner_id = (select auth.uid())
        )
    );

-- 2) 예전 일기는 "그 일기의 반려견"을 태그로 옮겨 둔다 (이미 있으면 건너뜀)
insert into public.diary_pet_tags (diary_id, pet_id)
select d.id, d.pet_id from public.diaries d
on conflict do nothing;

-- 3) 하루 한 편: 같은 사용자(= 같은 주인의 반려견)가 같은 날짜에 일기를 또 만들 수 없음.
--    새로 만들거나 날짜/기준 반려견을 바꿀 때만 검사하므로, 예전에 이미 같은 날 여러 편이 있었어도 그 일기들의 수정/삭제는 영향이 없다.
create or replace function public.diaries_one_per_day()
returns trigger
language plpgsql
set search_path = public
as $$
begin
    if exists (
        select 1
        from public.diaries d
        join public.pets p on p.id = d.pet_id
        where d.entry_date = new.entry_date
          and d.id <> new.id
          and p.owner_id = (select owner_id from public.pets where id = new.pet_id)
    ) then
        raise exception 'diary_already_exists_for_day' using errcode = 'DY001';
    end if;
    return new;
end;
$$;

drop trigger if exists diaries_one_per_day_trg on public.diaries;
create trigger diaries_one_per_day_trg
    before insert or update of entry_date, pet_id on public.diaries
    for each row execute function public.diaries_one_per_day();

commit;
