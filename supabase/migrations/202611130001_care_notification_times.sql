alter table public.care_schedules
    add column if not exists has_time boolean not null default false,
    add column if not exists reminder_kind text
        check (reminder_kind in ('week', 'day', 'hour', 'ten_minutes', 'custom'));

alter table public.care_routines
    add column if not exists preferred_time time without time zone;
