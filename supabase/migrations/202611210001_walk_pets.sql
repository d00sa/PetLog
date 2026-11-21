begin;

create table public.walk_pets (
    walk_id uuid not null references public.walks(id) on delete cascade,
    pet_id uuid not null references public.pets(id) on delete cascade,
    primary key (walk_id, pet_id)
);

create index walk_pets_pet_id_idx on public.walk_pets (pet_id);

-- 기존 산책마다 현재 연결된 반려견을 참여자로 복사한다.
insert into public.walk_pets (walk_id, pet_id)
select id, pet_id
from public.walks;

alter table public.walk_pets enable row level security;

revoke all on table public.walk_pets from public, anon, authenticated;
grant select on table public.walk_pets to authenticated;

-- 기존 RLS로 볼 수 있는 산책이며, 연결된 반려견도 본인 소유여야 한다.
create policy walk_pets_select_owned
on public.walk_pets
for select
to authenticated
using (
    exists (
        select 1 from public.walks w
        where w.id = walk_pets.walk_id
    )
    and exists (
        select 1 from public.pets p
        where p.id = walk_pets.pet_id
          and p.owner_id = (select auth.uid())
    )
);

commit;
