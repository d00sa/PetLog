alter table public.care_schedules
    add column if not exists shared_group_id uuid;

create unique index if not exists care_schedules_shared_group_pet
    on public.care_schedules (shared_group_id, pet_id)
    where shared_group_id is not null;
