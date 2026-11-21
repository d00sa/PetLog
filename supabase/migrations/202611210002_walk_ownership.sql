begin;

-- 기존 산책의 소유자를 연결된 반려견의 소유자로 채운다.
alter table public.walks add column owner_id uuid;

update public.walks w
set owner_id = p.owner_id
from public.pets p
where p.id = w.pet_id;

-- 채우지 못한 행이 있으면 전체 변경이 롤백된다.
-- 기존 앱이 owner_id를 생략하면 인증된 사용자의 ID를 기본값으로 쓴다.
alter table public.walks
    alter column owner_id set not null,
    alter column owner_id set default auth.uid(),
    add constraint walks_owner_id_fkey
        foreign key (owner_id) references auth.users(id) on delete cascade;

create index walks_owner_id_idx on public.walks (owner_id);

-- 반려견 프로필을 삭제하면 기존 대표 반려견 참조만 비운다.
alter table public.walks
    drop constraint walks_pet_id_fkey,
    alter column pet_id drop not null,
    add constraint walks_pet_id_fkey
        foreign key (pet_id) references public.pets(id) on delete set null;

drop policy walks_select_own on public.walks;
drop policy walks_insert_own on public.walks;
drop policy walks_update_own on public.walks;
drop policy walks_delete_own on public.walks;

create policy walks_select_own on public.walks
for select to authenticated
using (owner_id = (select auth.uid()));

create policy walks_insert_own on public.walks
for insert to authenticated
with check (
    owner_id = (select auth.uid())
    and (
        pet_id is null or exists (
            select 1 from public.pets p
            where p.id = walks.pet_id
              and p.owner_id = (select auth.uid())
        )
    )
);

create policy walks_update_own on public.walks
for update to authenticated
using (owner_id = (select auth.uid()))
with check (
    owner_id = (select auth.uid())
    and (
        pet_id is null or exists (
            select 1 from public.pets p
            where p.id = walks.pet_id
              and p.owner_id = (select auth.uid())
        )
    )
);

create policy walks_delete_own on public.walks
for delete to authenticated
using (owner_id = (select auth.uid()));

commit;
