-- Supabase 환경 흉내: 역할, auth.uid(), storage 스키마, 기존 테이블(pets, diaries)
create role anon nologin; create role authenticated nologin; create role service_role nologin;
create schema auth; create schema storage;
create function auth.uid() returns uuid language sql stable as $$ select nullif(current_setting('request.jwt.claim.sub', true), '')::uuid $$;
grant usage on schema auth, storage, public to anon, authenticated;
grant execute on function auth.uid() to authenticated, anon;
create table public.pets (id uuid primary key default gen_random_uuid(), owner_id uuid not null, name text not null, created_at timestamptz default now());
create table public.diaries (id uuid primary key default gen_random_uuid(), pet_id uuid not null references public.pets(id) on delete cascade,
  entry_date date not null, title text not null, content text not null, photo_path text, created_at timestamptz default now());
alter table public.pets enable row level security;
create policy pets_own on public.pets for select to authenticated using (owner_id = auth.uid());
grant select on public.pets to authenticated;
create table storage.buckets (id text primary key, name text not null, public boolean default false, file_size_limit bigint, allowed_mime_types text[]);
create table storage.objects (id uuid primary key default gen_random_uuid(), bucket_id text references storage.buckets(id), name text, owner uuid);
create function storage.foldername(name text) returns text[] language sql immutable as $$ select string_to_array(name, '/') $$;
alter table storage.objects enable row level security;
grant select, insert, update, delete on storage.objects to authenticated;
grant usage on schema storage to authenticated;
