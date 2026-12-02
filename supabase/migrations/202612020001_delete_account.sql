begin;

-- Storage files must be removed by the Storage API while these owner mappings still exist.
create or replace function public.account_storage_objects(account_id uuid, batch_size integer)
returns table (bucket text, path text)
language sql stable security definer set search_path = ''
as $$
    select o.bucket_id, o.name
    from storage.objects o
    where o.owner_id = account_id::text or o.owner = account_id
       or (o.bucket_id = 'diary-photos' and (
            split_part(o.name, '/', 1) = 'accounts' and split_part(o.name, '/', 2) = account_id::text
            or exists (select 1 from public.diary_legacy_folders f
                       where f.owner_id = account_id and f.folder = split_part(o.name, '/', 1))))
       or (o.bucket_id = 'pet-profile-photos' and split_part(o.name, '/', 1) = account_id::text)
    order by o.bucket_id, o.name
    limit batch_size;
$$;

create or replace function public.delete_petlog_account(account_id uuid)
returns void
language plpgsql security definer set search_path = ''
as $$
begin
    perform 1 from auth.users where id = account_id for update;
    if not found then return; end if;

    if exists (select 1 from public.account_storage_objects(account_id, 1)) then
        raise exception 'Account still owns storage objects';
    end if;

    delete from public.diaries where owner_id = account_id;
    delete from public.walks where owner_id = account_id;
    delete from public.care_schedules s using public.pets p where s.pet_id = p.id and p.owner_id = account_id;
    delete from public.care_routines r using public.pets p where r.pet_id = p.id and p.owner_id = account_id;
    delete from public.pets where owner_id = account_id;
    delete from auth.users where id = account_id;
end;
$$;

revoke all on function public.account_storage_objects(uuid, integer) from public, anon, authenticated;
revoke all on function public.delete_petlog_account(uuid) from public, anon, authenticated;
grant execute on function public.account_storage_objects(uuid, integer) to service_role;
grant execute on function public.delete_petlog_account(uuid) to service_role;

commit;
