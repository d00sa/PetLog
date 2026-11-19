\set ON_ERROR_STOP off
-- 선행: 00_stub_supabase, 10_legacy_data, 202611160001 마이그레이션, 202611180001 마이그레이션 적용 후 실행 (새로 만든 DB 에서 한 번)
create or replace function pg_temp.t(name text, ok boolean) returns void language plpgsql as $$ begin raise notice '% : %', case when ok then 'PASS' else 'FAIL' end, name; end $$;
create or replace function pg_temp.try(uid text, q text) returns boolean language plpgsql as $$
begin
  perform set_config('request.jwt.claim.sub', uid, true);
  execute 'set local role authenticated'; execute q; execute 'reset role'; return true;
exception when others then execute 'reset role'; return false;
end $$;
create or replace function pg_temp.err(uid text, q text) returns text language plpgsql as $$
begin
  perform set_config('request.jwt.claim.sub', uid, true);
  execute 'set local role authenticated'; execute q; execute 'reset role'; return 'ok';
exception when others then execute 'reset role'; return sqlstate;
end $$;
create or replace function pg_temp.cnt(uid text, q text) returns bigint language plpgsql as $$
declare n bigint;
begin
  perform set_config('request.jwt.claim.sub', uid, true);
  execute 'set local role authenticated'; execute q into n; execute 'reset role'; return n;
end $$;
\set A '\'11111111-1111-1111-1111-111111111111\''
\set B '\'22222222-2222-2222-2222-222222222222\''
-- 보리(aaaa..01)와 두 번째 반려견(aaaa..02)은 A 의 반려견, 콩이(bbbb..01)는 B 의 반려견
insert into public.pets(id, owner_id, name) values ('aaaaaaaa-0000-0000-0000-000000000002','11111111-1111-1111-1111-111111111111','초코');
-- 백필: 예전 일기(옛 700자)가 그 반려견 태그로 옮겨졌는지
select pg_temp.t('예전 일기가 태그로 백필됨', (select count(*) from public.diary_pet_tags where diary_id='d0000000-0000-0000-0000-000000000099' and pet_id='aaaaaaaa-0000-0000-0000-000000000001') = 1);
-- 하루 한 편
select pg_temp.t('A 11/20 일기 저장(보리 기준)', pg_temp.try(:A, $q$insert into public.diaries(id,pet_id,entry_date,title,content) values ('d0000000-0000-0000-0000-000000000011','aaaaaaaa-0000-0000-0000-000000000001','2026-11-20','t','c')$q$));
select pg_temp.t('A 같은 날 두 번째 일기(다른 반려견 기준) 거부', pg_temp.err(:A, $q$insert into public.diaries(pet_id,entry_date,title,content) values ('aaaaaaaa-0000-0000-0000-000000000002','2026-11-20','t','c')$q$) = 'DY001');
select pg_temp.t('A 같은 날 두 번째 일기(같은 반려견 기준) 거부', pg_temp.err(:A, $q$insert into public.diaries(pet_id,entry_date,title,content) values ('aaaaaaaa-0000-0000-0000-000000000001','2026-11-20','t','c')$q$) = 'DY001');
select pg_temp.t('A 다른 날 일기는 가능', pg_temp.try(:A, $q$insert into public.diaries(id,pet_id,entry_date,title,content) values ('d0000000-0000-0000-0000-000000000012','aaaaaaaa-0000-0000-0000-000000000002','2026-11-21','t','c')$q$));
select pg_temp.t('B 는 같은 날짜에도 자기 일기 가능(사용자별)', pg_temp.try(:B, $q$insert into public.diaries(id,pet_id,entry_date,title,content) values ('d0000000-0000-0000-0000-000000000013','bbbbbbbb-0000-0000-0000-000000000001','2026-11-20','t','c')$q$));
select pg_temp.t('A 일기 날짜를 이미 일기 있는 날로 옮기기 거부', pg_temp.err(:A, $q$update public.diaries set entry_date='2026-11-20' where id='d0000000-0000-0000-0000-000000000012'$q$) = 'DY001');
select pg_temp.t('A 내용 수정은 영향 없음', pg_temp.try(:A, $q$update public.diaries set content='수정' where id='d0000000-0000-0000-0000-000000000011'$q$));
-- 태그 0~N개
select pg_temp.t('A 태그 0개(태그 없는 일기) 가능', pg_temp.cnt(:A, $q$select count(*) from public.diary_pet_tags where diary_id='d0000000-0000-0000-0000-000000000011'$q$) = 0);
select pg_temp.t('A 태그 2개(내 반려견 전부) 저장', pg_temp.try(:A, $q$insert into public.diary_pet_tags(diary_id,pet_id) values ('d0000000-0000-0000-0000-000000000011','aaaaaaaa-0000-0000-0000-000000000001'),('d0000000-0000-0000-0000-000000000011','aaaaaaaa-0000-0000-0000-000000000002')$q$));
select pg_temp.t('같은 태그 중복 거부', not pg_temp.try(:A, $q$insert into public.diary_pet_tags(diary_id,pet_id) values ('d0000000-0000-0000-0000-000000000011','aaaaaaaa-0000-0000-0000-000000000001')$q$));
select pg_temp.t('A 남의 반려견 태그 거부', not pg_temp.try(:A, $q$insert into public.diary_pet_tags(diary_id,pet_id) values ('d0000000-0000-0000-0000-000000000012','bbbbbbbb-0000-0000-0000-000000000001')$q$));
select pg_temp.t('B 남의 일기에 태그 추가 거부', not pg_temp.try(:B, $q$insert into public.diary_pet_tags(diary_id,pet_id) values ('d0000000-0000-0000-0000-000000000012','bbbbbbbb-0000-0000-0000-000000000001')$q$));
select pg_temp.t('B 남의 태그 안 보임', pg_temp.cnt(:B, $q$select count(*) from public.diary_pet_tags where diary_id='d0000000-0000-0000-0000-000000000011'$q$) = 0);
select pg_temp.t('A 태그 전부 삭제(0개로) 가능', pg_temp.cnt(:A, $q$with d as (delete from public.diary_pet_tags where diary_id='d0000000-0000-0000-0000-000000000011' returning 1) select count(*) from d$q$) = 2);
select pg_temp.t('B 남의 태그 삭제 0건', pg_temp.cnt(:B, $q$with d as (delete from public.diary_pet_tags where diary_id='d0000000-0000-0000-0000-000000000099' returning 1) select count(*) from d$q$) = 0);
select pg_temp.t('A 태그 다시 1개 저장', pg_temp.try(:A, $q$insert into public.diary_pet_tags(diary_id,pet_id) values ('d0000000-0000-0000-0000-000000000011','aaaaaaaa-0000-0000-0000-000000000002')$q$));
select pg_temp.t('A 일기 삭제', pg_temp.cnt(:A, $q$with d as (delete from public.diaries where id='d0000000-0000-0000-0000-000000000011' returning 1) select count(*) from d$q$) = 1);
select pg_temp.t('일기 삭제 시 태그 cascade', (select count(*) from public.diary_pet_tags where diary_id='d0000000-0000-0000-0000-000000000011') = 0);
select pg_temp.t('삭제 후 같은 날 다시 쓰기 가능', pg_temp.try(:A, $q$insert into public.diaries(pet_id,entry_date,title,content) values ('aaaaaaaa-0000-0000-0000-000000000001','2026-11-20','t','c')$q$));
select pg_temp.t('anon 은 태그 접근 불가', (select count(*) from pg_policies where tablename='diary_pet_tags' and 'anon' = any(roles)) = 0);
