begin;

-- 호출자의 권한으로 참여 관계를 저장하므로 INSERT 정책이 필요하다.
grant insert on table public.walk_pets to authenticated;

create policy walk_pets_insert_owned
on public.walk_pets
for insert to authenticated
with check (
    exists (
        select 1
        from public.walks w
        where w.id = walk_pets.walk_id
          and w.owner_id = (select auth.uid())
    )
    and exists (
        select 1
        from public.pets p
        where p.id = walk_pets.pet_id
          and p.owner_id = (select auth.uid())
    )
);

create function public.save_walk_with_pets(
    p_walk_id uuid,
    p_pet_ids uuid[],
    p_started_at timestamptz,
    p_ended_at timestamptz,
    p_elapsed_ms bigint,
    p_distance_m numeric,
    p_route jsonb
)
returns uuid
language plpgsql
security invoker
set search_path = ''
as $$
declare
    v_owner_id uuid := auth.uid();
begin
    if v_owner_id is null then
        raise exception 'Login required' using errcode = '42501';
    end if;

    if coalesce(cardinality(p_pet_ids), 0) = 0
        or array_ndims(p_pet_ids) <> 1
        or array_lower(p_pet_ids, 1) <> 1 then
        raise exception 'Select at least one pet' using errcode = '22023';
    end if;

    -- NULL, 중복, 존재하지 않는 ID, 다른 사용자의 반려견을 거부한다.
    if (
        select count(*)
        from public.pets p
        where p.id = any(p_pet_ids)
          and p.owner_id = v_owner_id
    ) <> cardinality(p_pet_ids) then
        raise exception 'Invalid pet selection' using errcode = '22023';
    end if;

    -- 소유자는 로그인 세션에서 가져오고, pet_id는 기존 조회 호환에 쓴다.
    insert into public.walks (
        id, owner_id, pet_id, started_at, ended_at,
        elapsed_ms, distance_m, route, created_at
    ) values (
        p_walk_id, v_owner_id, p_pet_ids[1], p_started_at, p_ended_at,
        p_elapsed_ms, p_distance_m, p_route, now()
    );

    -- 이 저장이 실패하면 앞의 walks INSERT도 함께 롤백된다.
    insert into public.walk_pets (walk_id, pet_id)
    select p_walk_id, selected.pet_id
    from unnest(p_pet_ids) as selected(pet_id);

    return p_walk_id;
end;
$$;

revoke execute on function public.save_walk_with_pets(
    uuid, uuid[], timestamptz, timestamptz, bigint, numeric, jsonb
) from public, anon;

grant execute on function public.save_walk_with_pets(
    uuid, uuid[], timestamptz, timestamptz, bigint, numeric, jsonb
) to authenticated;

commit;
