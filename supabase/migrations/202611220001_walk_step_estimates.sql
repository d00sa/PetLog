begin;

alter table public.pets
    add column step_cm numeric,
    add constraint pets_step_cm_positive
        check (step_cm > 0 and step_cm < 'Infinity'::numeric);

alter table public.walk_pets
    add column est_steps bigint,
    add column est_kcal numeric,
    add constraint walk_pets_est_steps_nonnegative
        check (est_steps >= 0),
    add constraint walk_pets_est_kcal_nonnegative
        check (est_kcal >= 0 and est_kcal < 'Infinity'::numeric);

commit;
