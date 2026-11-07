-- 케어 체크리스트 설정과 실제 수행 기록. 기존 일정/프로필 테이블과 데이터는 유지합니다.
begin;

create table public.care_routines (
    id uuid primary key default gen_random_uuid(),
    pet_id uuid not null references public.pets(id) on delete cascade,
    category text not null check (length(btrim(category)) > 0),
    title text not null check (length(btrim(title)) between 1 and 60),
    notes text not null default '',
    period text not null check (period in ('daily', 'weekly', 'monthly')),
    target_count integer not null check (target_count between 1 and 99),
    created_at timestamptz not null default now()
);

create index care_routines_pet_id_idx on public.care_routines(pet_id);

create table public.care_records (
    id uuid primary key default gen_random_uuid(),
    routine_id uuid not null references public.care_routines(id) on delete cascade,
    performed_on date not null,
    performed_at timestamptz not null default now()
);

create index care_records_routine_day_idx on public.care_records(routine_id, performed_on);

alter table public.care_routines enable row level security;
alter table public.care_records enable row level security;

revoke all on public.care_routines, public.care_records from public, anon, authenticated;
grant select, insert, update, delete on public.care_routines to authenticated;
grant select, insert, delete on public.care_records to authenticated;

create policy care_routines_own on public.care_routines
    for all to authenticated
    using (exists (
        select 1 from public.pets p
        where p.id = care_routines.pet_id and p.owner_id = (select auth.uid())
    ))
    with check (exists (
        select 1 from public.pets p
        where p.id = care_routines.pet_id and p.owner_id = (select auth.uid())
    ));

create policy care_records_select_own on public.care_records
    for select to authenticated using (exists (
        select 1 from public.care_routines r
        join public.pets p on p.id = r.pet_id
        where r.id = care_records.routine_id and p.owner_id = (select auth.uid())
    ));

create policy care_records_insert_own on public.care_records
    for insert to authenticated with check (exists (
        select 1 from public.care_routines r
        join public.pets p on p.id = r.pet_id
        where r.id = care_records.routine_id and p.owner_id = (select auth.uid())
    ));

create policy care_records_delete_own on public.care_records
    for delete to authenticated using (exists (
        select 1 from public.care_routines r
        join public.pets p on p.id = r.pet_id
        where r.id = care_records.routine_id and p.owner_id = (select auth.uid())
    ));

-- 동시에 완료를 눌러도 기간 목표를 초과해 기록되지 않도록 루틴별로 직렬화합니다.
create function public.care_guard_record_target()
returns trigger
language plpgsql
security invoker
set search_path = ''
as $$
declare
    routine public.care_routines%rowtype;
    period_start date;
    period_end date;
begin
    select * into routine from public.care_routines
        where id = new.routine_id for update;
    if not found then
        raise exception using errcode = '42501', message = 'Routine is not accessible';
    end if;

    -- 재시도한 같은 UUID는 기본키 충돌로 처리하고 클라이언트가 기존 값을 재확인합니다.
    if exists (select 1 from public.care_records where id = new.id) then
        return new;
    end if;

    if new.performed_on is null then
        raise exception using errcode = '23502', message = 'performed_on is required';
    end if;
    case routine.period
        when 'weekly' then
            period_start := date_trunc('week', new.performed_on::timestamp)::date;
            period_end := period_start + 7;
        when 'monthly' then
            period_start := date_trunc('month', new.performed_on::timestamp)::date;
            period_end := (period_start + interval '1 month')::date;
        else
            period_start := new.performed_on;
            period_end := period_start + 1;
    end case;

    if (select count(*) from public.care_records
        where routine_id = new.routine_id
          and performed_on >= period_start and performed_on < period_end) >= routine.target_count then
        raise exception using errcode = 'P0001', message = 'Care target already reached';
    end if;
    return new;
end;
$$;

revoke all on function public.care_guard_record_target() from public, anon;

create trigger care_records_enforce_target
    before insert on public.care_records
    for each row execute function public.care_guard_record_target();

commit;
