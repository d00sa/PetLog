\set ON_ERROR_STOP off
create or replace function pg_temp.t(name text, ok boolean) returns void language plpgsql as $$ begin raise notice '% : %', case when ok then 'PASS' else 'FAIL' end, name; end $$;
-- helper: run sql as a user; returns true if it succeeded
create or replace function pg_temp.try(uid text, q text) returns boolean language plpgsql as $$
begin
  perform set_config('request.jwt.claim.sub', uid, true);
  execute 'set local role authenticated';
  execute q;
  execute 'reset role';
  return true;
exception when others then
  execute 'reset role';
  return false;
end $$;
create or replace function pg_temp.cnt(uid text, q text) returns bigint language plpgsql as $$
declare n bigint;
begin
  perform set_config('request.jwt.claim.sub', uid, true);
  execute 'set local role authenticated';
  execute q into n;
  execute 'reset role';
  return n;
end $$;
\set A '\'11111111-1111-1111-1111-111111111111\''
\set B '\'22222222-2222-2222-2222-222222222222\''
select pg_temp.t('A 내 반려견 일기 저장', pg_temp.try(:A, $q$insert into public.diaries(id,pet_id,entry_date,title,content) values ('d0000000-0000-0000-0000-000000000001','aaaaaaaa-0000-0000-0000-000000000001','2026-11-16','제목',repeat('가',500))$q$));
select pg_temp.t('A 본문 501자 거부', not pg_temp.try(:A, $q$insert into public.diaries(pet_id,entry_date,title,content) values ('aaaaaaaa-0000-0000-0000-000000000001','2026-11-17','t',repeat('가',501))$q$));
select pg_temp.t('B 남의 반려견 일기 저장 거부', not pg_temp.try(:B, $q$insert into public.diaries(pet_id,entry_date,title,content) values ('aaaaaaaa-0000-0000-0000-000000000001','2026-11-18','t','x')$q$));
select pg_temp.t('A 일기 수정', pg_temp.cnt(:A, $q$with u as (update public.diaries set content='수정' where id='d0000000-0000-0000-0000-000000000001' returning 1) select count(*) from u$q$) = 1);
select pg_temp.t('B 남의 일기 수정 0건', pg_temp.cnt(:B, $q$with u as (update public.diaries set content='해킹' where id='d0000000-0000-0000-0000-000000000001' returning 1) select count(*) from u$q$) = 0);
select pg_temp.t('B 남의 일기 안 보임', pg_temp.cnt(:B, $q$select count(*) from public.diaries where pet_id='aaaaaaaa-0000-0000-0000-000000000001'$q$) = 0);
select pg_temp.t('A 옛 700자 일기 계속 조회', pg_temp.cnt(:A, $q$select count(*) from public.diaries where id='d0000000-0000-0000-0000-000000000099'$q$) = 1);
select pg_temp.t('A 옛 700자 일기 삭제 가능', pg_temp.cnt(:A, $q$with d as (delete from public.diaries where id='d0000000-0000-0000-0000-000000000099' returning 1) select count(*) from d$q$) = 1);
-- 사진
select pg_temp.t('A 사진 3장 저장', pg_temp.try(:A, $q$insert into public.diary_photos(diary_id,storage_path,sort_order,is_cover) values
 ('d0000000-0000-0000-0000-000000000001','aaaaaaaa-0000-0000-0000-000000000001/2026-11-16/1.jpg',0,true),
 ('d0000000-0000-0000-0000-000000000001','aaaaaaaa-0000-0000-0000-000000000001/2026-11-16/2.jpg',1,false),
 ('d0000000-0000-0000-0000-000000000001','aaaaaaaa-0000-0000-0000-000000000001/2026-11-16/3.jpg',2,false)$q$));
select pg_temp.t('A 4번째 사진 거부', not pg_temp.try(:A, $q$insert into public.diary_photos(diary_id,storage_path,sort_order) values ('d0000000-0000-0000-0000-000000000001','p/4.jpg',3)$q$));
select pg_temp.t('A 대표 사진 2장 거부', not pg_temp.try(:A, $q$update public.diary_photos set is_cover=true where sort_order=1$q$));
select pg_temp.t('B 남의 일기 사진 추가 거부', not pg_temp.try(:B, $q$insert into public.diary_photos(diary_id,storage_path,sort_order) values ('d0000000-0000-0000-0000-000000000001','x.jpg',0)$q$));
select pg_temp.t('B 남의 사진 안 보임', pg_temp.cnt(:B, $q$select count(*) from public.diary_photos$q$) = 0);
select pg_temp.t('A 사진 3장 조회 + 임베드 가능', pg_temp.cnt(:A, $q$select count(*) from public.diary_photos$q$) = 3);
select pg_temp.t('A 사진 행 삭제(1단계)', pg_temp.cnt(:A, $q$with d as (delete from public.diary_photos where diary_id='d0000000-0000-0000-0000-000000000001' returning 1) select count(*) from d$q$) = 3);
select pg_temp.t('A 사진 행 재삽입(2단계)', pg_temp.try(:A, $q$insert into public.diary_photos(diary_id,storage_path,sort_order,is_cover) values ('d0000000-0000-0000-0000-000000000001','aaaaaaaa-0000-0000-0000-000000000001/2026-11-16/n.jpg',0,true)$q$));
-- Storage
select pg_temp.t('A 내 폴더에 업로드', pg_temp.try(:A, $q$insert into storage.objects(bucket_id,name) values ('diary-photos','aaaaaaaa-0000-0000-0000-000000000001/2026-11-16/n.jpg')$q$));
select pg_temp.t('A 남의 폴더 업로드 거부', not pg_temp.try(:A, $q$insert into storage.objects(bucket_id,name) values ('diary-photos','bbbbbbbb-0000-0000-0000-000000000001/2026-11-16/x.jpg')$q$));
select pg_temp.t('A 다른 버킷 업로드 거부', not pg_temp.try(:A, $q$insert into storage.objects(bucket_id,name) values ('other','aaaaaaaa-0000-0000-0000-000000000001/x.jpg')$q$) );
select pg_temp.t('B 남의 사진 파일 안 보임', pg_temp.cnt(:B, $q$select count(*) from storage.objects$q$) = 0);
select pg_temp.t('A 내 사진 파일 보임', pg_temp.cnt(:A, $q$select count(*) from storage.objects$q$) = 1);
select pg_temp.t('B 남의 파일 삭제 0건', pg_temp.cnt(:B, $q$with d as (delete from storage.objects where bucket_id='diary-photos' returning 1) select count(*) from d$q$) = 0);
select pg_temp.t('A 내 파일 삭제', pg_temp.cnt(:A, $q$with d as (delete from storage.objects where bucket_id='diary-photos' returning 1) select count(*) from d$q$) = 1);
-- 일기 삭제 시 사진 행도 함께 삭제(cascade)
select pg_temp.t('A 일기 삭제', pg_temp.cnt(:A, $q$with d as (delete from public.diaries where id='d0000000-0000-0000-0000-000000000001' returning 1) select count(*) from d$q$) = 1);
select pg_temp.t('일기 삭제 시 사진 행 cascade', (select count(*) from public.diary_photos) = 0);
select pg_temp.t('버킷 비공개/5MB', (select not public and file_size_limit = 5242880 from storage.buckets where id='diary-photos'));
select pg_temp.t('anon 은 일기 접근 불가', (select count(*) from pg_policies where tablename in ('diaries','diary_photos') and 'anon' = any(roles)) = 0);
