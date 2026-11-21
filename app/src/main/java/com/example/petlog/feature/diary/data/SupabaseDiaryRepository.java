package com.example.petlog.feature.diary.data;

import android.content.Context;

import com.example.petlog.BuildConfig;
import com.example.petlog.feature.auth.data.AuthRepository;
import com.example.petlog.feature.diary.data.DiaryRows.CareRecordRow;
import com.example.petlog.feature.diary.data.DiaryRows.DiaryRow;
import com.example.petlog.feature.diary.data.DiaryRows.PetRow;
import com.example.petlog.feature.diary.data.DiaryRows.ScheduleRow;
import com.example.petlog.feature.diary.data.DiaryRows.SignedRow;
import com.example.petlog.feature.diary.data.DiaryRows.WalkRow;
import com.example.petlog.feature.diary.model.DayDiary;
import com.example.petlog.feature.diary.model.DayRecord;
import com.example.petlog.feature.diary.model.DiaryDetail;
import com.example.petlog.feature.diary.model.DiaryDraft;
import com.example.petlog.feature.diary.model.DiaryPhoto;
import com.example.petlog.feature.diary.model.MonthData;
import com.example.petlog.feature.diary.model.PetInfo;
import com.example.petlog.feature.diary.model.SaveResult;
import com.example.petlog.feature.diary.util.DiaryPlan;
import com.example.petlog.feature.diary.util.DiaryRules;
import com.google.gson.JsonArray;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;

import java.io.File;
import java.io.IOException;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import okhttp3.MediaType;
import okhttp3.RequestBody;

/**
 * Supabase 에서 한 달치 일기/산책/케어를 읽고, 일기(+사진 3장)를 저장한다.
 * 로그인한 사용자의 권한으로 호출하며 RLS 가 본인 반려견 데이터만 허용한다.
 *
 * 읽기: ① 내 첫 반려견 → ② diaries, walks, care_records, care_schedules 를 동시에 → ③ 대표 사진 주소 만들기
 *   일기 외의 조회가 실패해도 나머지는 보여주고, 실패 사실은 MonthData.warning 으로 알린다.
 * 쓰기: 사진 업로드 → diaries 저장 → diary_photos 교체 → 빠진 사진 파일 삭제 (순서 이유는 save() 주석)
 */
public final class SupabaseDiaryRepository implements DiaryRepository {

    /** 일기 사진이 들어 있는 Storage 버킷 이름. 마이그레이션 SQL 의 버킷 이름과 같아야 한다. */
    public static final String DIARY_PHOTO_BUCKET = "diary-photos";

    private static final int SIGNED_URL_SECONDS = 3600;
    private static final MediaType JSON = MediaType.get("application/json");
    private static final MediaType JPEG = MediaType.get("image/jpeg");

    private final DiaryApi api;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final ExecutorService fan = Executors.newFixedThreadPool(4);
    private String ownerId; // 한 번 찾으면 재사용 (worker 스레드에서만 접근)
    private volatile List<PetInfo> knownPets = Collections.emptyList(); // 마지막으로 확인한 내 반려견들
    private volatile boolean photoEmbedWorks = true;  // diary_photos 테이블이 없으면 false
    private volatile boolean tagEmbedWorks = true;    // diary_pet_tags 테이블이 없으면 false
    private volatile boolean elapsedColumnWorks = true; // walks.elapsed_ms 가 없으면 false

    public SupabaseDiaryRepository(Context context) {
        api = new AuthRepository(context.getApplicationContext())
                .createAuthenticatedService(DiaryApi.class);
    }

    // ------------------------------------------------------------------ 읽기

    @Override
    public void loadMonth(final YearMonth month, final Callback<MonthData> callback) {
        worker.execute(() -> {
            try {
                callback.onSuccess(loadMonthBlocking(month));
            } catch (IOException | RuntimeException e) {
                callback.onError(e);
            }
        });
    }

    @Override
    public void loadDetail(final LocalDate date, final Callback<DiaryDetail> callback) {
        loadDetail(date, null, callback);
    }

    @Override
    public void loadDetail(LocalDate date, String walkPetId, Callback<DiaryDetail> callback) {
        worker.execute(() -> {
            try {
                callback.onSuccess(loadDetailBlocking(date, walkPetId));
            } catch (IOException | RuntimeException e) {
                callback.onError(e);
            }
        });
    }

    @Override
    public void save(final DiaryDraft draft, final Callback<SaveResult> callback) {
        worker.execute(() -> {
            try {
                callback.onSuccess(saveBlocking(draft));
            } catch (IOException | RuntimeException e) {
                callback.onError(e);
            }
        });
    }

    @Override
    public void delete(final String diaryId, final Callback<Void> callback) {
        worker.execute(() -> {
            try {
                deleteBlocking(diaryId);
                callback.onSuccess(null);
            } catch (IOException | RuntimeException e) {
                callback.onError(e);
            }
        });
    }

    @Override
    public void close() {
        worker.shutdown();
        fan.shutdown();
    }

    private <T> Future<T> async(Callable<T> task) {
        return fan.submit(task);
    }

    private static <T> T await(Future<T> future) throws IOException {
        try {
            return future.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted");
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof IOException) throw (IOException) cause;
            if (cause instanceof RuntimeException) throw (RuntimeException) cause;
            throw new IOException("Request failed");
        }
    }

    private MonthData loadMonthBlocking(YearMonth month) throws IOException {
        // 반려견은 그 사이 추가/삭제될 수 있어 달을 불러올 때마다 다시 확인한다 (가벼운 조회 1건)
        List<PetRow> petRows = loadPets();
        final List<PetInfo> pets = toPets(petRows);
        knownPets = pets;
        final String petFilter = petFilter(pets); // 내 모든 반려견
        final ZoneId zone = ZoneId.systemDefault();
        final DateTimeFormatter iso = DateTimeFormatter.ISO_OFFSET_DATE_TIME;
        final List<String> dateRange = Arrays.asList(
                "gte." + month.atDay(1), "lte." + month.atEndOfMonth());
        final List<String> timeRange = Arrays.asList(
                "gte." + month.atDay(1).atStartOfDay(zone).format(iso),
                "lt." + month.plusMonths(1).atDay(1).atStartOfDay(zone).format(iso));

        Future<List<DiaryRow>> diariesF = async(() -> pets.isEmpty()
                ? Collections.emptyList() : fetchDiaries(petFilter, dateRange));
        Future<List<WalkRow>> walksF = async(() -> fetchWalks(timeRange));
        Future<List<CareRecordRow>> careF = async(() -> pets.isEmpty() ? Collections.emptyList() : DiaryHttp.execute(
                api.careRecords(petFilter, dateRange)));
        Future<List<ScheduleRow>> scheduleF = async(() -> pets.isEmpty() ? Collections.emptyList() : DiaryHttp.execute(
                api.careSchedules(petFilter, timeRange)));

        // 일기는 이 화면의 핵심이므로 실패하면 전체 실패로 처리
        List<DiaryRow> diaries = await(diariesF);

        List<String> warnings = new ArrayList<>();
        List<WalkRow> walks = Collections.emptyList();
        List<CareRecordRow> careRecords = Collections.emptyList();
        List<ScheduleRow> schedules = Collections.emptyList();
        try {
            walks = await(walksF);
        } catch (DiaryHttp.DiaryHttpException e) {
            warnings.add("산책 기록을 불러오지 못했어요. (오류 " + e.status + ")");
        }
        try {
            careRecords = await(careF);
        } catch (DiaryHttp.DiaryHttpException e) {
            warnings.add("케어 기록을 불러오지 못했어요. (오류 " + e.status + ")");
        }
        try {
            schedules = await(scheduleF);
        } catch (DiaryHttp.DiaryHttpException e) {
            if (warnings.isEmpty()) warnings.add("케어 일정을 불러오지 못했어요. (오류 " + e.status + ")");
        }

        // 달력 칸에는 대표 사진만 필요하다
        Set<String> coverPaths = new LinkedHashSet<>();
        for (DiaryRow d : diaries) {
            String cover = DiaryRowMapper.coverPath(d);
            if (cover != null) coverPaths.add(cover);
        }
        Map<String, String> photoUrls = new HashMap<>();
        if (!buildPhotoUrls(coverPaths, photoUrls)) warnings.add("일부 사진을 불러오지 못했어요.");

        return new MonthData(pets,
                DiaryRowMapper.toRecordsByPet(pets, walks, careRecords, schedules, zone),
                DiaryRowMapper.toDiaries(pets, diaries, photoUrls),
                warnings.isEmpty() ? null : joinWarnings(warnings),
                DiaryRowMapper.toCalendarWalkTotals(walks, zone));
    }

    private static String joinWarnings(List<String> warnings) {
        StringBuilder sb = new StringBuilder();
        for (String w : warnings) {
            if (sb.length() > 0) sb.append(' ');
            sb.append(w);
        }
        return sb.toString();
    }

    private static String diarySelect(boolean photos, boolean tags) {
        return "id,pet_id,entry_date,title,content,photo_path"
                + (photos ? ",diary_photos(storage_path,is_cover,sort_order)" : "")
                + (tags ? ",diary_pet_tags(pet_id)" : "");
    }

    /**
     * 일기를 사진 목록/태그와 함께 읽는다. diary_photos 나 diary_pet_tags 테이블이 아직 없으면
     * (마이그레이션 전) 없는 부분만 빼고 다시 읽는다. 태그가 없으면 일기의 pet_id 를 태그로 본다 (DiaryRowMapper).
     */
    private List<DiaryRow> fetchDiaries(String petFilter, List<String> dates) throws IOException {
        boolean p = photoEmbedWorks;
        boolean t = tagEmbedWorks;
        List<boolean[]> attempts = new ArrayList<>();
        attempts.add(new boolean[]{p, t});
        if (p && t) {
            attempts.add(new boolean[]{false, true});
            attempts.add(new boolean[]{true, false});
            attempts.add(new boolean[]{false, false});
        } else if (p || t) {
            attempts.add(new boolean[]{false, false});
        }
        IOException last = null;
        for (boolean[] a : attempts) {
            try {
                List<DiaryRow> rows = DiaryHttp.execute(
                        api.diaries(diarySelect(a[0], a[1]), petFilter, dates));
                photoEmbedWorks = a[0];
                tagEmbedWorks = a[1];
                return rows;
            } catch (IOException e) {
                if (!DiaryHttp.isMissing(e)) throw e;
                last = e;
            }
        }
        throw last;
    }

    private List<WalkRow> fetchWalks(List<String> range) throws IOException {
        String ownerFilter = "eq." + ownerId;
        if (elapsedColumnWorks) {
            try {
                return DiaryHttp.execute(api.walks(ownerFilter, range));
            } catch (IOException e) {
                if (!DiaryHttp.isMissing(e)) throw e;
                elapsedColumnWorks = false;
            }
        }
        return DiaryHttp.execute(api.walksLegacy(ownerFilter, range));
    }

    private DiaryDetail loadDetailBlocking(LocalDate date, String walkPetId) throws IOException {
        List<PetInfo> pets = petsNow();
        DiaryRow row = pets.isEmpty() ? null : latestOnDate(petFilter(pets), date);
        DayRecord walkSummary = loadWalkSummary(date, walkPetId);
        if (row == null) {
            return new DiaryDetail(null, date, "", "", Collections.<DiaryPhoto>emptyList(),
                    Collections.<String>emptyList(), walkSummary);
        }
        Map<String, String> urls = new HashMap<>();
        buildPhotoUrls(new LinkedHashSet<>(DiaryRowMapper.allPhotoPaths(row)), urls);
        return new DiaryDetail(row.id, date, row.title, row.content,
                DiaryRowMapper.detailPhotos(row, urls), DiaryRowMapper.tagPetIds(pets, row), walkSummary);
    }

    private DayRecord loadWalkSummary(LocalDate date, String walkPetId) {
        ZoneId zone = ZoneId.systemDefault();
        DateTimeFormatter iso = DateTimeFormatter.ISO_OFFSET_DATE_TIME;
        List<String> range = Arrays.asList(
                "gte." + date.atStartOfDay(zone).format(iso),
                "lt." + date.plusDays(1).atStartOfDay(zone).format(iso));
        try {
            return DiaryRowMapper.toWalkTotals(fetchWalks(range), walkPetId, zone).get(date);
        } catch (IOException e) {
            // 산책 조회가 실패해도 일기 작성과 편집은 가능해야 한다.
            android.util.Log.w("DiaryRepository", "Could not load daily walk summary");
            return null;
        }
    }

    /** 그날의 일기 (사용자당 하루 한 편. 예전 데이터에 여러 편이 있으면 가장 나중 것). */
    private DiaryRow latestOnDate(String petFilter, LocalDate date) throws IOException {
        List<DiaryRow> rows = fetchDiaries(petFilter,
                Arrays.asList("gte." + date, "lte." + date));
        return rows.isEmpty() ? null : rows.get(rows.size() - 1);
    }

    /** 내 반려견들 (서버에서 다시 확인). */
    private List<PetInfo> petsNow() throws IOException {
        List<PetInfo> pets = toPets(loadPets());
        knownPets = pets;
        return pets;
    }

    private static List<PetInfo> toPets(List<PetRow> rows) {
        List<PetInfo> pets = new ArrayList<>();
        for (int i = 0; i < rows.size(); i++) {
            PetRow p = rows.get(i);
            pets.add(new PetInfo(DiaryHttp.requireUuid(p.id), p.name, i));
        }
        return pets;
    }

    /** PostgREST 필터: 내 모든 반려견 "in.(a,b,c)". */
    private static String petFilter(List<PetInfo> pets) {
        StringBuilder ids = new StringBuilder();
        for (int i = 0; i < pets.size(); i++) {
            if (i > 0) ids.append(',');
            ids.append(pets.get(i).getId());
        }
        return "in.(" + ids + ")";
    }

    private List<PetRow> loadPets() throws IOException {
        if (ownerId == null) {
            JsonObject user = DiaryHttp.execute(api.user());
            if (user == null || !user.has("id")) throw new IOException("User ID is missing");
            ownerId = DiaryHttp.requireUuid(user.get("id").getAsString());
        }
        return DiaryHttp.execute(api.pets("eq." + ownerId));
    }

    /**
     * 경로 → 열 수 있는 주소를 채운다. 우선 서명 주소를 받고, 못 받으면 공개 버킷 주소로 대신한다.
     * @return 서명까지 모두 성공했으면 true
     */
    private boolean buildPhotoUrls(Set<String> candidates, Map<String, String> out) throws IOException {
        Set<String> paths = new LinkedHashSet<>();
        for (String p : candidates) {
            if (p == null || p.isEmpty()) continue;
            if (p.startsWith("http://") || p.startsWith("https://")) {
                out.put(p, p); // 이미 전체 주소로 저장돼 있으면 그대로 사용
            } else {
                paths.add(p);
            }
        }
        if (paths.isEmpty()) return true;

        for (String p : paths) { // 대비책: 공개 버킷이면 이 주소로 열린다
            out.put(p, DiaryRowMapper.publicUrl(BuildConfig.SUPABASE_URL, DIARY_PHOTO_BUCKET, p));
        }

        JsonArray array = new JsonArray();
        for (String p : paths) array.add(p);
        JsonObject body = new JsonObject();
        body.addProperty("expiresIn", SIGNED_URL_SECONDS);
        body.add("paths", array);

        boolean allSigned = true;
        try {
            for (SignedRow signed : DiaryHttp.execute(api.signPhotos(DIARY_PHOTO_BUCKET, body))) {
                String url = (signed == null || signed.error != null || signed.path == null)
                        ? null : DiaryRowMapper.absoluteSignedUrl(BuildConfig.SUPABASE_URL, signed.signedURL);
                if (url != null) out.put(signed.path, url);
                else allSigned = false;
            }
        } catch (DiaryHttp.DiaryHttpException e) {
            allSigned = false; // 서명 실패 → 공개 주소 대비책으로 계속 진행
        }
        return allSigned;
    }

    // ------------------------------------------------------------------ 쓰기

    /**
     * 저장 순서와 이유:
     * 1) 새 사진을 먼저 올린다 — 여기서 실패하면 DB 는 그대로라 일기가 반쯤 저장되는 일이 없다.
     * 2) diaries 행을 저장한다 (새 일기의 id 는 화면이 미리 만든 값이라 재시도해도 중복 행이 안 생긴다).
     *    하루 한 편 규칙은 DB(diaries_one_per_day 트리거)가 지켜 주며, 어기면 DY001 오류가 난다.
     * 3) diary_photos 를 통째로 교체한다. 이 테이블이 없거나 실패하면 대표 사진 1장만 diaries.photo_path 로 남긴다.
     * 4) diary_pet_tags 를 통째로 교체한다 (태그 0개면 지우기만). 실패하면 안내만 하고 일기는 저장된 채로 둔다.
     * 5) 화면에서 뺀 예전 사진 파일을 지운다 (실패해도 저장 결과에는 영향 없음).
     * 2)에서 실패하면 1)에서 올린 파일을 되돌려 지운다.
     *
     * diaries.pet_id(NOT NULL)는 일기의 "기준 반려견"이다: 고치는 일기는 원래 값 그대로, 새 일기는 첫 번째 태그
     * (태그가 없으면 첫 번째 반려견). 태그와는 별개이며, 사진 저장 폴더({pet_id}/…)도 이 반려견을 쓴다.
     */
    private SaveResult saveBlocking(DiaryDraft draft) throws IOException {
        DiaryRules.Problem problem = DiaryRules.validate(draft.getTitle(), draft.getContent(),
                draft.getSlots().size());
        if (problem != DiaryRules.Problem.NONE) {
            throw new IllegalArgumentException("Invalid diary: " + problem);
        }
        List<PetInfo> pets = petsNow();
        if (pets.isEmpty()) throw new IllegalStateException("No pets");
        String diaryId = DiaryHttp.requireUuid(draft.getDiaryId());
        LocalDate date = draft.getDate();

        // 태그: 내 반려견만, 등록 순서대로, 중복 없이 (0개 ~ 반려견 수)
        List<String> tags = new ArrayList<>();
        for (PetInfo p : pets) if (draft.getTagPetIds().contains(p.getId())) tags.add(p.getId());

        DiaryRow current = latestOnDate(petFilter(pets), date); // 그날의 일기
        boolean update = draft.isExisting() && current != null && diaryId.equals(current.id);
        String anchorPetId = update && current.petId != null ? current.petId
                : (tags.isEmpty() ? pets.get(0).getId() : tags.get(0));
        List<String> serverPaths = new ArrayList<>();
        if (update) serverPaths.addAll(DiaryRowMapper.allPhotoPaths(current));

        DiaryPlan plan = DiaryPlan.build(anchorPetId, date, serverPaths, draft.getSlots(),
                () -> UUID.randomUUID().toString());

        List<String> uploaded = new ArrayList<>();
        try {
            for (DiaryPlan.Upload up : plan.uploads) {
                uploadPhoto(up.path, new File(up.localFile));
                uploaded.add(up.path);
            }

            JsonObject body = new JsonObject();
            body.addProperty("title", DiaryRules.resolvedTitle(draft.getTitle(), date));
            body.addProperty("content", DiaryRules.cleanContent(draft.getContent()));
            if (plan.coverPath == null) body.add("photo_path", JsonNull.INSTANCE);
            else body.addProperty("photo_path", plan.coverPath);
            writeDiaryRow(update, anchorPetId, diaryId, date, body);
        } catch (IOException | RuntimeException e) {
            removeQuietly(uploaded);
            throw e;
        }

        List<String> warnings = new ArrayList<>();
        List<String> toDelete = new ArrayList<>();
        try {
            replacePhotoRows(diaryId, plan);
            toDelete.addAll(plan.deletions);
        } catch (IOException e) {
            // 대표 사진만 남은 상태: 대표가 아닌 새 파일은 어디에도 연결되지 않으므로 지운다.
            for (String path : uploaded) if (!path.equals(plan.coverPath)) toDelete.add(path);
            if (DiaryHttp.isMissing(e)) {
                toDelete.addAll(plan.deletions); // 사진 테이블이 없으니 예전 파일도 연결돼 있지 않다
                if (plan.rows.size() > 1) {
                    warnings.add("사진 " + plan.rows.size() + "장 중 대표 사진 1장만 저장됐어요. 관리자에게 일기 사진 테이블(diary_photos) 적용을 요청해 주세요.");
                }
            } else {
                warnings.add("사진 목록을 저장하지 못해 대표 사진만 저장했어요. 잠시 후 다시 저장해 주세요.");
            }
        }
        try {
            replaceTagRows(diaryId, tags);
        } catch (IOException e) {
            warnings.add(DiaryHttp.isMissing(e)
                    ? "반려견 태그는 아직 저장되지 않았어요. 관리자에게 일기 태그 테이블(diary_pet_tags) 적용을 요청해 주세요."
                    : "반려견 태그를 저장하지 못했어요. 잠시 후 다시 저장해 주세요.");
        }
        removeQuietly(toDelete);
        return new SaveResult(diaryId, warnings.isEmpty() ? null : joinWarnings(warnings));
    }

    private void writeDiaryRow(boolean update, String anchorPetId, String diaryId, LocalDate date,
                               JsonObject body) throws IOException {
        if (update) {
            DiaryHttp.executeVoid(api.updateDiary("eq." + diaryId, json(body)));
            return;
        }
        JsonObject insert = new JsonObject();
        insert.addProperty("id", diaryId);
        insert.addProperty("pet_id", anchorPetId);
        insert.addProperty("entry_date", date.toString());
        for (Map.Entry<String, com.google.gson.JsonElement> e : body.entrySet()) {
            insert.add(e.getKey(), e.getValue());
        }
        try {
            DiaryHttp.executeVoid(api.insertDiary(json(insert)));
        } catch (IOException e) {
            if (!DiaryHttp.isDuplicate(e)) throw e;
            // 같은 id 로 이미 들어갔다면(재시도) 내용만 갱신한다.
            DiaryHttp.executeVoid(api.updateDiary("eq." + diaryId, json(body)));
        }
    }

    private void replaceTagRows(String diaryId, List<String> tags) throws IOException {
        DiaryHttp.executeVoid(api.deleteTagRows("eq." + diaryId));
        if (tags.isEmpty()) return;
        JsonArray rows = new JsonArray();
        for (String petId : tags) {
            JsonObject o = new JsonObject();
            o.addProperty("diary_id", diaryId);
            o.addProperty("pet_id", petId);
            rows.add(o);
        }
        DiaryHttp.executeVoid(api.insertTagRows(RequestBody.create(rows.toString(), JSON)));
    }

    private void replacePhotoRows(String diaryId, DiaryPlan plan) throws IOException {
        DiaryHttp.executeVoid(api.deletePhotoRows("eq." + diaryId));
        if (plan.rows.isEmpty()) return;
        JsonArray rows = new JsonArray();
        for (DiaryPlan.Row r : plan.rows) {
            JsonObject o = new JsonObject();
            o.addProperty("diary_id", diaryId);
            o.addProperty("storage_path", r.path);
            o.addProperty("sort_order", r.sortOrder);
            o.addProperty("is_cover", r.cover);
            rows.add(o);
        }
        DiaryHttp.executeVoid(api.insertPhotoRows(RequestBody.create(rows.toString(), JSON)));
    }

    private void deleteBlocking(String diaryId) throws IOException {
        String did = DiaryHttp.requireUuid(diaryId);

        // 지울 사진 파일 경로를 먼저 알아 둔다 (행을 지우고 나면 알 수 없다).
        List<String> paths = new ArrayList<>();
        try {
            List<DiaryRow> rows;
            try {
                rows = DiaryHttp.execute(api.diaryById(diarySelect(photoEmbedWorks, false), "eq." + did));
            } catch (IOException e) {
                if (!DiaryHttp.isMissing(e) || !photoEmbedWorks) throw e;
                photoEmbedWorks = false;
                rows = DiaryHttp.execute(api.diaryById(diarySelect(false, false), "eq." + did));
            }
            for (DiaryRow r : rows) paths.addAll(DiaryRowMapper.allPhotoPaths(r));
        } catch (IOException e) {
            // 서버가 거절한 경우(오류 응답)는 파일 경로를 못 알아낸 채로 일기 삭제를 계속한다. 남는 파일은 용량만 차지한다.
            // 네트워크 문제면 아무것도 지우지 않고 실패로 알린다.
            if (!(e instanceof DiaryHttp.DiaryHttpException)) throw e;
        }

        try {
            DiaryHttp.executeVoid(api.deletePhotoRows("eq." + did));
        } catch (IOException e) {
            if (!DiaryHttp.isMissing(e)) throw e; // 사진 테이블이 없으면 지울 행도 없다
        }
        // 태그 행은 일기를 지울 때 함께 지워진다 (on delete cascade).
        DiaryHttp.executeVoid(api.deleteDiary("eq." + did));
        removeQuietly(paths);
    }

    private void uploadPhoto(String path, File file) throws IOException {
        if (!file.isFile()) throw new IOException("Photo file is missing");
        DiaryHttp.executeVoid(api.uploadPhoto(DIARY_PHOTO_BUCKET, path,
                RequestBody.create(file, JPEG)));
    }

    /** Storage 파일 삭제. 실패해도 사용자 작업은 성공으로 두고(남는 파일은 용량만 차지) 조용히 넘어간다. */
    private void removeQuietly(List<String> paths) {
        if (paths == null || paths.isEmpty()) return;
        JsonArray array = new JsonArray();
        for (String p : paths) array.add(p);
        JsonObject body = new JsonObject();
        body.add("prefixes", array);
        try {
            DiaryHttp.executeVoid(api.deletePhotos(DIARY_PHOTO_BUCKET, json(body)));
        } catch (IOException ignored) {
            // 고아 파일은 다음 정리 때 지워도 된다.
        }
    }

    private static RequestBody json(JsonObject body) {
        return RequestBody.create(body.toString(), JSON);
    }
}
