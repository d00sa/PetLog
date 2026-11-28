package com.example.petlog.feature.walk.ui;
import com.example.petlog.feature.auth.data.AuthRepository;
import com.example.petlog.feature.walk.ui.data.WalkApi;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import android.content.Context;

import android.os.SystemClock;
import android.os.Handler;
import android.os.Looper;

import com.naver.maps.geometry.LatLng;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Instant;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

import android.util.Log;

import retrofit2.Call;
import okhttp3.MediaType;
import okhttp3.RequestBody;
import retrofit2.Callback;
import retrofit2.Response;
import java.util.UUID;

public class WalkRepository {
    // DB 저장 요청의 진행 상태를 구분합니다.
    public enum SaveState {
        IDLE,     // 아직 저장 요청을 하지 않은 상태
        SAVING,   // 저장 결과를 기다리는 상태
        SUCCESS,  // DB 저장이 성공한 상태
        ERROR     // 저장에 실패해 재시도가 필요한 상태
    }

    //싱글톤
    private static final WalkRepository INSTANCE = new WalkRepository();
    private final Executor placeWorker = Executors.newSingleThreadExecutor();
    // 장소 목록은 이 작업 스레드에서 처음 사용한 뒤 앱 프로세스 동안 재사용한다.
    private WalkPlaceCatalog placeCatalog;
    // 서비스와 화면이 함께 관찰할 산책 상태
    // ViewModel이 새로 만들어져도 같은 Repository의 상태를 읽음
    private final MutableLiveData<Boolean> _walking = new MutableLiveData<>(false);

    // 경로를 구성하는 좌표 목록
    private final MutableLiveData<List<LatLng>> _route = new MutableLiveData<>(new ArrayList<>());

    // 산책 중 누적 이동 거리, 단위는 미터(m)
    // 화면에서 거리 변화를 관찰할 수 있도록 LiveData로 보관
    private final MutableLiveData<Double> _distanceMeters = new MutableLiveData<>(0.0);

    // 실제 시작 시각, 날짜·시각 표시와 기록 저장에 사용
    private final MutableLiveData<Long> _startedAtMillis = new MutableLiveData<>(0L);

    // 가장 최근에 완료된 산책 결과
    private final MutableLiveData<WalkRecord> _completedRecord = new MutableLiveData<>();

    // 저장 상태가 바뀌면 ViewModel을 통해 화면에 알림
    private final MutableLiveData<SaveState> _saveState = new MutableLiveData<>(SaveState.IDLE);

    private List<String> activePetIds = Collections.emptyList();
    private Map<String, WalkPetMeasurements> activePetMeasurements = Collections.emptyMap();

    public List<String> getActivePetIds() {
        return activePetIds;
    }

    public Map<String, WalkPetMeasurements> getActivePetMeasurements() {
        return activePetMeasurements;
    }

    public Map<String, WalkPetEstimate> getActivePetEstimates() {
        // 거리 갱신 후 읽을 때마다 최신 누적 거리로 계산한다.
        return Collections.unmodifiableMap(estimateActivePets(_distanceMeters.getValue()));
    }

    private Map<String, WalkPetEstimate> estimateActivePets(double distanceMeters) {
        Map<String, WalkPetEstimate> estimates = new LinkedHashMap<>();
        for (String petId : activePetIds) {
            WalkPetMeasurements measurements = activePetMeasurements.get(petId);
            Integer strideCm = measurements == null ? null : measurements.strideCm;
            Double weightKg = measurements == null ? null : measurements.weightKg;
            estimates.put(petId, WalkPetEstimate.fromDistance(distanceMeters, strideCm, weightKg));
        }
        return estimates;
    }

    public boolean hasUnfinishedWalkFor(String petId) {
        WalkRecord completed = _completedRecord.getValue();
        return activePetIds.contains(petId) || (completed != null
                && _saveState.getValue() != SaveState.SUCCESS && completed.getPetIds().contains(petId));
    }

    static final class PetChoice {
        final String id;
        final String name;
        final String breed;
        final String species;
        final String size;
        final Integer strideCm;
        final Double weightKg;

        PetChoice(String id, String name, String breed, String species, String size,
                  Integer strideCm, Double weightKg) {
            this.id = id;
            this.name = name;
            this.breed = breed;
            this.species = species;
            this.size = size;
            this.strideCm = strideCm;
            this.weightKg = weightKg;
        }
    }

    // DB에서 조회한 산책 기록 목록
    // 초기값 null은 아직 조회 결과가 없다는 의미
    private final MutableLiveData<List<JsonObject>> _savedRecords = new MutableLiveData<>();

    // 목록에서 선택한 산책 기록의 경로 조회 결과
    // 현재 산책 중인 _route와 별도로 보관
    private final MutableLiveData<JsonObject> _selectedRecordRoute = new MutableLiveData<>();

    // 조회 실패를 화면에 전달하기 위한 메시지
    // 저장 상태와 조회 상태는 별도로 관리
    private final MutableLiveData<String> _recordsError = new MutableLiveData<>();
    // 경과 시간 계산의 기준값
    private long _startedAtElapsedRealtime;
    // 현재 시간 측정 중인지 구분
    private boolean _timeRecording = false;
    // 산책 종료 시 확정한 경과 시간, 나중에 DB에 저장할 값
    private long _finalElapsedMillis = 0L;

    //외부에서 객체를 만들지 못하도록 설정
    private WalkRepository() {}

    public static WalkRepository getInstance() {return INSTANCE;}

    void findNearbyPlaces(Context context, WalkPlaceCatalog.Filter filter, double latitude,
                          double longitude, Consumer<List<WalkPlaceCatalog.Place>> onResult) {
        Context appContext = context.getApplicationContext();
        Handler mainThread = new Handler(Looper.getMainLooper());
        placeWorker.execute(() -> {
            try {
                if (placeCatalog == null) {
                    try (InputStreamReader reader = new InputStreamReader(
                            appContext.getAssets().open("walk_places.json"), StandardCharsets.UTF_8)) {
                        placeCatalog = WalkPlaceCatalog.read(reader);
                    }
                }
                List<WalkPlaceCatalog.Place> places = placeCatalog.findNearby(filter, latitude, longitude);
                mainThread.post(() -> onResult.accept(places));
            } catch (IOException | JsonParseException error) {
                Log.w("WalkRepository", "Could not load nearby places", error);
                mainThread.post(() -> onResult.accept(null));
            }
        });
    }

    // 화면에서는 상태를 직접 변경하지 않고 관찰만 함
    public LiveData<Boolean> getWalking() {return _walking;}

    // ViewModel이 좌표 목록의 변화를 관찰할 수 있도록 제공
    public LiveData<List<LatLng>> getRoute() {return _route;}

    // ViewModel에서 선택한 기록의 경로 조회 결과를 관찰하도록 제공
    public LiveData<JsonObject> getSelectedRecordRoute() {return _selectedRecordRoute;}

    // ViewModel이 누적 이동 거리의 변화를 관찰할 수 있도록 제공
    public LiveData<Double> getDistanceMeters() {return _distanceMeters;}


    // ViewModel이 완료된 산책 결과를 화면에 전달할 때 사용
    public LiveData<WalkRecord> getCompletedRecord() {return _completedRecord;}

    // 외부에서는 상태를 관찰만 할 수 있도록 제공
    public LiveData<SaveState> getSaveState() {return _saveState;}

    // ViewModel에서는 조회 결과를 관찰만 할 수 있도록 제공
    public LiveData<List<JsonObject>> getSavedRecords() {return _savedRecords;}

    // 조회 실패 메시지도 ViewModel을 통해 화면에 전달
    public LiveData<String> getRecordsError() {return _recordsError;}

    // 수신한 위도·경도를 경로 목록에 추가
    public void addLocation(double latitude, double longitude) {

        // 기존 목록 복사
        List<LatLng> updatedRoute = new ArrayList<>(_route.getValue());
        // 새 위치를 목록 끝에 추가해 이동 순서를 유지
        updatedRoute.add(new LatLng(latitude, longitude));
        // 변경된 목록을 저장하고 관찰자에게 전달
        _route.setValue(updatedRoute);
    }

    // Service에서 전달한 구간 거리를 미터 단위로 누적
    public void addDistance(double distanceMeters) {
        // 잘못된 값이나 0 이하의 거리는 누적하지 않음
        if (Double.isNaN(distanceMeters) ||
            Double.isInfinite(distanceMeters) ||
            distanceMeters <= 0.0) {
            return;
        }

        // 지금까지 누적된 거리를 가져옴
        Double currentDistance = _distanceMeters.getValue();
        double total = currentDistance == null ? 0.0 : currentDistance;

        // 새 구간 거리를 더하고 관찰자에게 변경을 전달
        _distanceMeters.setValue(total + distanceMeters);
    }

    // 이전 경로를 빈 목록으로 교체, 화면에도 변경을 전달하도록 함
    public void clearRoute() {
        _route.setValue(new ArrayList<>());
    }

    // 새 산책의 시간 측정 기준을 기록
    public void startTimeRecording(List<String> petIds) {
        startTimeRecording(petIds, Collections.emptyMap());
    }

    public void startTimeRecording(List<String> petIds, Map<String, WalkPetMeasurements> measurements) {
        // 선택창의 변경과 무관하게 현재 산책 참여 목록을 유지한다.
        activePetIds = Collections.unmodifiableList(new ArrayList<>(petIds));
        activePetMeasurements = Collections.unmodifiableMap(new LinkedHashMap<>(measurements));
        // 새 산책이므로 이전 결과를 초기화
        _finalElapsedMillis = 0L;

        // 새 산책은 이전 산책의 누적 거리와 분리해서 0m부터 측정
        _distanceMeters.setValue(0.0);

        //경과 시간을 계산할 기준값을 기록하고 측정 시작
        _startedAtElapsedRealtime = SystemClock.elapsedRealtime();
        _timeRecording = true;

        // 실제 시작 시각을 기록하고 옵저버에게 전달
        _startedAtMillis.setValue(System.currentTimeMillis());

        // 서비스가 산책 측정을 시작했음을 화면에 알림
        _walking.setValue(true);
    }

    // 산책 시작 후 얼마나 지났는지 밀리초 단위로 반환
    public long getElapsedMillis() {
        // 측정 중이 아니면 확정된 경과 시간을 반환, 산책 시작 전에는 초기값인 0 리턴
        if (!_timeRecording)
            return _finalElapsedMillis;

        // 현재 기준값에서 시작할 때 보관한 기준값을 뺌
        return SystemClock.elapsedRealtime() - _startedAtElapsedRealtime;
    }

    // 종료 순간의 경과 시간을 확정
    public void stopTimeRecording() {
        // 중복 호출해도 이미 확정한 값은 변경X
        if (!_timeRecording)
            return;

        //산책 측정을 끄기 전에 최종 경과 시간을 계산해 보관
        //종료 순간의 시각과 최종 경과 시간을 확정
        long endedAtMillis = System.currentTimeMillis();
        _finalElapsedMillis = getElapsedMillis();
        _timeRecording = false;
        List<String> completedPetIds = activePetIds;
        double finalDistanceMeters = _distanceMeters.getValue();
        // 산책 상태를 비우기 전에 반려견마다 최종 거리로 추정값을 확정한다.
        Map<String, WalkPetEstimate> completedPetEstimates = estimateActivePets(finalDistanceMeters);
        activePetIds = Collections.emptyList();
        activePetMeasurements = Collections.emptyMap();

        // 정상 종료나 서비스 오류로 측정이 끝나면 화면 상태도 함께 변경
        _walking.setValue(false);

        // DB 저장과 화면 표시에서 함께 사용할 완료 기록을 만듦
        WalkRecord record = new WalkRecord(
                _startedAtMillis.getValue(),
                endedAtMillis,
                _finalElapsedMillis,
                finalDistanceMeters,
                _route.getValue(),
                completedPetIds,
                completedPetEstimates
        );

        // 새 기록에는 이전 기록의 성공·실패 상태를 적용X
        _saveState.setValue(SaveState.IDLE);
        // 완료 결과를 보관하고 관찰자에게 전달
        _completedRecord.setValue(record);
    }

    // 저장하지 않을 임시 완료 기록을 비움
    public void discardCompletedRecord() {
        _completedRecord.setValue(null);
    }

    // 현재 임시 완료 기록의 저장을 요청
    public void saveCompletedRecord(Context context) {
        if (_saveState.getValue() == SaveState.SAVING) return;
        WalkRecord record = _completedRecord.getValue();
        if (record == null || record.getPetIds().isEmpty()) {
            _saveState.setValue(SaveState.ERROR);
            return;
        }

        _saveState.setValue(SaveState.SAVING);
        try {
            createWalkApi(context).saveWalkWithPetsV2(createWalkBody(record))
                    .enqueue(new Callback<JsonPrimitive>() {
                        @Override
                        public void onResponse(Call<JsonPrimitive> call, Response<JsonPrimitive> response) {
                            JsonPrimitive id = response.body();
                            // 저장 응답의 ID가 완료 기록과 일치할 때만 성공으로 처리한다.
                            if (response.isSuccessful() && id != null && id.isString()
                                    && record.getId().equalsIgnoreCase(id.getAsString())) {
                                changedWalkId.setValue(record.getId());
                                _saveState.setValue(SaveState.SUCCESS);
                                return;
                            }
                            if (response.errorBody() != null) response.errorBody().close();
                            Log.w("WalkSave", "산책 저장 확인 실패. HTTP: " + response.code());
                            _saveState.setValue(SaveState.ERROR);
                        }

                        @Override
                        public void onFailure(Call<JsonPrimitive> call, Throwable error) {
                            _saveState.setValue(SaveState.ERROR);
                        }
                    });
        } catch (IllegalStateException error) {
            _saveState.setValue(SaveState.ERROR);
        }
    }

    // 전달받은 반려견 ID로 저장된 산책 기록을 조회
    // Fragment에서 직접 통신하지 않고 Repository에서 처리
    public void loadSavedRecords(Context context, String petId) {
        long requestVersion = ++walkListRequestVersion;
        if (petId == null || petId.trim().isEmpty()) {
            _savedRecords.setValue(null);
            _recordsError.setValue("반려동물을 먼저 선택해주세요.");
            return;
        }
        loadRecords(context, "eq." + petId, requestVersion);
    }

    private long walkListRequestVersion;

    private void loadRecords(Context context, String petFilter, long requestVersion) {
        _savedRecords.setValue(null);
        _recordsError.setValue(null);

        try {
            // 저장할 때와 동일한 인증 API 생성 코드를 재사용
            WalkApi api = createWalkApi(context);

            loadWalkList(api.getWalks(petFilter), requestVersion);
        } catch (IllegalStateException error) {
            // API 설정 누락 등으로 요청을 준비하지 못한 경우
            _recordsError.setValue("서버 연결 설정을 확인해주세요.");
        }
    }

    private void loadWalkList(Call<List<JsonObject>> request, long requestVersion) {
        // enqueue()를 호출하면 비동기로 서버에 조회 요청을 보냄
        request.enqueue(
                new Callback<List<JsonObject>>() {
                    @Override
                    public void onResponse(
                            Call<List<JsonObject>> call,
                            Response<List<JsonObject>> response) {

                        if (requestVersion != walkListRequestVersion) {
                            if (response.errorBody() != null) response.errorBody().close();
                            return;
                        }
                        List<JsonObject> records = response.body();

                        // HTTP 오류나 응답 누락은 빈 목록과 구분해서 처리
                        if (!response.isSuccessful() || records == null) {
                            if (response.errorBody() != null) {
                                response.errorBody().close();
                            }

                            Log.w("WalkLoad", "산책 기록 조회 실패. HTTP: " + response.code());

                            _recordsError.setValue("산책 기록을 불러오지 못했습니다.");
                            return;
                        }

                        // 정상 응답은 목록이 비어 있어도 조회 성공
                        // LiveData를 관찰하는 화면에 결과를 전달
                        _savedRecords.setValue(records);

                        Log.d("WalkLoad", "조회된 산책 기록 수: " + records.size());
                    }

                    @Override
                    public void onFailure(
                            Call<List<JsonObject>> call,
                            Throwable error) {

                        if (requestVersion != walkListRequestVersion) return;
                        // 네트워크 또는 인증 처리 실패를 화면에 전달
                        Log.w("WalkLoad", "산책 기록 조회 중 통신 또는 인증 오류");

                        _recordsError.setValue("연결 상태와 로그인을 확인해주세요.");
                    }
                });
    }

    // 로그인 사용자의 반려견을 찾아 산책 기록 조회를 시작
    void loadWalkPetChoices(Context context, Consumer<List<PetChoice>> result,
                            Runnable failure, Consumer<String> avatarResult) {
        try {
            WalkApi api = createWalkApi(context);
            api.getCurrentUser().enqueue(new Callback<JsonObject>() {
                @Override
                public void onResponse(Call<JsonObject> call, Response<JsonObject> response) {
                    JsonObject user = response.body();
                    if (!response.isSuccessful() || user == null || !user.has("id")
                            || !user.get("id").isJsonPrimitive()) {
                        if (response.errorBody() != null) response.errorBody().close();
                        if (avatarResult != null) avatarResult.accept(null);
                        failure.run();
                        return;
                    }
                    if (avatarResult != null) avatarResult.accept(readCurrentUserAvatarUrl(user));
                    // 현재 로그인 사용자가 소유한 반려견만 선택창에 표시한다.
                    api.getPets("eq." + user.get("id").getAsString())
                            .enqueue(new Callback<List<JsonObject>>() {
                                @Override
                                public void onResponse(Call<List<JsonObject>> call,
                                                       Response<List<JsonObject>> response) {
                                    if (!response.isSuccessful() || response.body() == null) {
                                        if (response.errorBody() != null) response.errorBody().close();
                                        failure.run();
                                        return;
                                    }
                                    result.accept(petChoices(response.body()));
                                }

                                @Override
                                public void onFailure(Call<List<JsonObject>> call, Throwable error) {
                                    failure.run();
                                }
                            });
                }

                @Override
                public void onFailure(Call<JsonObject> call, Throwable error) {
                    if (avatarResult != null) avatarResult.accept(null);
                    failure.run();
                }
            });
        } catch (IllegalStateException error) {
            if (avatarResult != null) avatarResult.accept(null);
            failure.run();
        }
    }

    static String readCurrentUserAvatarUrl(JsonObject user) {
        JsonElement metadata = user.get("user_metadata");
        if (metadata == null || !metadata.isJsonObject()) return null;
        JsonObject profile = metadata.getAsJsonObject();
        String avatar = readHttpsUrl(profile.get("avatar_url"));
        return avatar != null ? avatar : readHttpsUrl(profile.get("picture"));
    }

    private static String readHttpsUrl(JsonElement value) {
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) {
            return null;
        }
        String url = value.getAsString().trim();
        try {
            URI uri = URI.create(url);
            return "https".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null
                    && uri.getUserInfo() == null ? url : null;
        } catch (IllegalArgumentException error) {
            return null;
        }
    }

    public void loadMySavedRecords(Context context) {
        long requestVersion = ++walkListRequestVersion;
        // 비동기 콜백에서는 화면 Context 대신 앱 Context를 사용
        Context appContext = context.getApplicationContext();

        // 이전 조회 결과와 오류를 초기화
        _savedRecords.setValue(null);
        _recordsError.setValue(null);

        try {
            WalkApi api = createWalkApi(appContext);

            // 로그인 토큰으로 현재 사용자 정보를 조회
            api.getCurrentUser().enqueue(new Callback<JsonObject>() {
                @Override
                public void onResponse(Call<JsonObject> call, Response<JsonObject> response) {

                    JsonObject user = response.body();

                    if (requestVersion != walkListRequestVersion) {
                        if (response.errorBody() != null) response.errorBody().close();
                        return;
                    }
                    // 정상 응답이고 사용자 ID가 있는지 확인
                    if (!response.isSuccessful()
                            || user == null
                            || !user.has("id")
                            || user.get("id").isJsonNull()) {

                        if (response.errorBody() != null) {
                            response.errorBody().close();
                        }

                        _recordsError.setValue("로그인 사용자 정보를 확인하지 못했습니다.");
                        return;
                    }

                    // 사용자 ID를 pets.owner_id 조회 조건으로 사용
                    String ownerId = user.get("id").getAsString();

                    loadWalkList(api.getWalksByOwner("eq." + ownerId), requestVersion);
                }

                @Override
                public void onFailure(Call<JsonObject> call, Throwable error) {
                    if (requestVersion != walkListRequestVersion) return;
                    _recordsError.setValue(
                            "연결 상태와 로그인을 확인해주세요.");
                }
            });
        } catch (IllegalStateException error) {
            _recordsError.setValue("서버 연결 설정을 확인해주세요.");
        }
    }

    private final MutableLiveData<String> changedWalkId = new MutableLiveData<>();

    public LiveData<String> getChangedWalkId() {
        return changedWalkId;
    }

    public void deleteWalkRecord(Context context, String recordId, Runnable onDeleted, Runnable onFailed) {
        if (recordId == null) {
            _recordsError.setValue("산책 기록 ID가 없습니다.");
            onFailed.run();
            return;
        }

        String id = recordId.trim();
        try {
            // UUID의 축약 표기도 거부해 삭제 대상을 정확히 지정한다.
            if (!UUID.fromString(id).toString().equalsIgnoreCase(id)) {
                _recordsError.setValue("산책 기록 ID가 올바르지 않습니다.");
                onFailed.run();
                return;
            }
        } catch (IllegalArgumentException error) {
            _recordsError.setValue("산책 기록 ID가 올바르지 않습니다.");
            onFailed.run();
            return;
        }

        _recordsError.setValue(null);
        try {
            createWalkApi(context).deleteWalk("eq." + id).enqueue(new Callback<List<JsonObject>>() {
                @Override
                public void onResponse(Call<List<JsonObject>> call, Response<List<JsonObject>> response) {
                    if (response.isSuccessful()) {
                        List<JsonObject> rows = response.body();
                        // 성공 응답이어도 삭제된 행이 없을 수 있다.
                        JsonObject row = rows != null && rows.size() == 1 ? rows.get(0) : null;
                        if (row != null && row.has("id") && row.get("id").isJsonPrimitive()
                                && id.equalsIgnoreCase(row.get("id").getAsString())) {
                            Log.d("WalkDelete", "선택한 산책 기록 한 건 삭제 확인");
                            // 응답에서 선택한 기록의 삭제를 확인한 뒤에만 화면에 알린다.
                            changedWalkId.setValue(id);
                            onDeleted.run();
                        } else {
                            _recordsError.setValue("산책 기록이 삭제됐는지 확인하지 못했습니다.");
                            onFailed.run();
                        }
                        return;
                    }

                    if (response.errorBody() != null) {
                        response.errorBody().close();
                    }
                    _recordsError.setValue("산책 기록 삭제 요청에 실패했습니다.");
                    onFailed.run();
                }

                @Override
                public void onFailure(Call<List<JsonObject>> call, Throwable error) {
                    _recordsError.setValue("연결 상태를 확인해 주세요.");
                    onFailed.run();
                }
            });
        } catch (IllegalStateException error) {
            _recordsError.setValue("서버 연결 설정을 확인해 주세요.");
            onFailed.run();
        }
    }

    static final class RecordPet {
        final String id;
        final String name;
        final WalkPetEstimate estimate;

        RecordPet(String id, String name, WalkPetEstimate estimate) {
            this.id = id;
            this.name = name;
            this.estimate = estimate;
        }
    }

    List<RecordPet> getRecordPets(JsonObject detail, String petId) {
        List<RecordPet> pets = new ArrayList<>();
        if (detail == null) return pets;

        JsonElement links = detail.get("walk_pets");
        if (links == null || !links.isJsonArray()) return pets;

        for (JsonElement participant : links.getAsJsonArray()) {
            if (!participant.isJsonObject()) continue;
            JsonObject link = participant.getAsJsonObject();
            JsonElement linkedId = link.get("pet_id");
            if (linkedId == null || !linkedId.isJsonPrimitive()
                    || !linkedId.getAsJsonPrimitive().isString()) continue;
            String id = linkedId.getAsString();
            if (id.isEmpty() || (petId != null && !petId.equals(id))) continue;
            String name = readPetName(link.get("pet"));
            if (name == null) continue;
            Long steps = readStoredSteps(link.get("est_steps"));
            JsonElement storedCalories = link.get("est_kcal");
            Double calories = isJsonNumber(storedCalories) ? storedCalories.getAsDouble() : null;
            if (calories != null && (!Double.isFinite(calories) || calories < 0)) calories = null;
            pets.add(new RecordPet(id, name, new WalkPetEstimate(steps, calories)));
        }
        return pets;
    }

    private static Long readStoredSteps(JsonElement value) {
        if (!isJsonNumber(value)) return null;
        try {
            BigDecimal steps = value.getAsBigDecimal();
            return steps.signum() < 0 ? null : steps.longValueExact();
        } catch (ArithmeticException | NumberFormatException error) {
            return null;
        }
    }

    private static boolean isJsonNumber(JsonElement value) {
        return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber();
    }

    private String readPetName(JsonElement pet) {
        if (pet == null || !pet.isJsonObject()) return null;

        JsonElement name = pet.getAsJsonObject().get("name");
        if (name == null || !name.isJsonPrimitive()
                || !name.getAsJsonPrimitive().isString()) return null;

        String text = name.getAsString().trim();
        return text.isEmpty() ? null : text;
    }

    // 선택한 산책 기록 ID로 경로를 조회
    public void loadWalkRoute(Context context, String recordId) {
        // 이전에 선택한 기록의 경로와 오류를 초기화
        _selectedRecordRoute.setValue(null);
        _recordsError.setValue(null);

        if (recordId == null || recordId.trim().isEmpty()) {
            _recordsError.setValue("산책 기록 ID가 없습니다.");
            return;
        }

        try {
            // 기존 로그인 세션을 사용하는 인증 API 생성
            WalkApi api = createWalkApi(context);

            // 반려견 ID가 아니라 산책 기록의 ID로 조회
            api.getWalkRoute("eq." + recordId).enqueue(
                    new Callback<List<JsonObject>>() {
                        @Override
                        public void onResponse(
                                Call<List<JsonObject>> call,
                                Response<List<JsonObject>> response) {

                            List<JsonObject> records = response.body();

                            if (!response.isSuccessful() || records == null) {
                                if (response.errorBody() != null) {
                                    response.errorBody().close();
                                }

                                _recordsError.setValue(
                                        "산책 경로를 불러오지 못했습니다.");
                                return;
                            }

                            // 삭제되었거나 조회할 수 없는 기록일 수 있음
                            if (records.isEmpty()) {
                                _recordsError.setValue("조회할 수 있는 산책 기록이 없습니다.");
                                return;
                            }

                            JsonObject result = records.get(0);

                            // 경로가 없는 기록도 참여 반려견의 추정값은 표시한다.
                            if (result == null
                                    || !result.has("id")
                                    || !result.get("id").isJsonPrimitive()
                                    || !recordId.equals(result.get("id").getAsString())) {
                                _recordsError.setValue("산책 기록을 불러오지 못했습니다.");
                                return;
                            }

                            // 경로와 참여 반려견 정보가 담긴 상세 응답을 보관
                            _selectedRecordRoute.setValue(result);
                        }

                        @Override
                        public void onFailure(
                                Call<List<JsonObject>> call,
                                Throwable error) {

                            _recordsError.setValue("경로 조회 중 연결 또는 인증 오류가 발생했습니다.");
                        }
                    });
        } catch (IllegalStateException error) {
            _recordsError.setValue("서버 연결 설정을 확인해주세요.");
        }
    }

    /******************************* Private *******************************/
    // 로그인 정보를 사용하는 산책 API 객체를 생성
    private WalkApi createWalkApi(Context context) {

        // 화면의 Context 대신 앱 Context를 사용
        // 인증 처리는 팀에서 만든 기존 코드를 재사용
        AuthRepository authRepository = new AuthRepository(context.getApplicationContext());

        // 공통 통신 설정과 사용자 토큰 처리가 적용된 API를 반환
        return authRepository.createAuthenticatedService(WalkApi.class);
    }

    // 완료 기록을 DB에 전송할 JSON으로 변환
    // 지금은 시작·종료 시각부터 구성
    private RequestBody createWalkBody(WalkRecord record) {
        JsonObject body = new JsonObject();

        // DB 기본값 유무에 의존하지 않고 기록 ID를 전달
        body.addProperty("p_walk_id", record.getId());
        JsonArray participants = new JsonArray();
        // 첫 반려견 ID는 RPC에서 기존 호환용 walks.pet_id로도 사용한다.
        for (String petId : record.getPetIds()) {
            WalkPetEstimate estimate = record.getPetEstimates().get(petId);
            JsonObject participant = new JsonObject();
            participant.addProperty("pet_id", petId);
            participant.addProperty("est_steps", estimate == null ? null : estimate.steps);
            participant.addProperty("est_kcal", estimate == null ? null : estimate.caloriesKcal);
            participants.add(participant);
        }
        body.add("p_participants", participants);

        // 밀리초로 기록한 시작 시각을 UTC 날짜·시간 문자열로 변환
        body.addProperty("p_started_at",
                Instant.ofEpochMilli(record.getStartedAtMillis()).toString()
        );

        // 종료 시각도 같은 형식으로 변환
        body.addProperty("p_ended_at",
                Instant.ofEpochMilli(record.getEndedAtMillis()).toString()
        );

        // 산책 종료 시 확정한 실제 경과 시간을 밀리초 단위로 저장
        body.addProperty("p_elapsed_ms", record.getElapsedMillis());

        // 산책 종료 시 확정한 이동 거리를 미터 단위로 DB에 저장
        body.addProperty("p_distance_m", record.getDistanceMeters());

        // 이동 순서대로 좌표를 담을 JSON 배열
        JsonArray routeArray = new JsonArray();
        // 완료 기록에 보관한 경로를 순서대로 읽음
        for (LatLng point : record.getRoute()) {

            // 좌표 한 개를 위도·경도 객체로 만듬
            JsonObject pointJson = new JsonObject();
            pointJson.addProperty("latitude", point.latitude);
            pointJson.addProperty("longitude", point.longitude);

            // 배열 끝에 추가하여 이동 순서를 유지
            routeArray.add(pointJson);
        }

        // 문자열이 아닌 JSON 배열 자체를 route에 넣기
        body.add("p_route", routeArray);

        // JSON을 그대로 보내 계산값이 없는 필드의 null도 유지한다.
        return RequestBody.create(body.toString(), MediaType.get("application/json"));
    }

    private static List<PetChoice> petChoices(List<JsonObject> pets) {
        List<PetChoice> choices = new ArrayList<>();
        for (JsonObject pet : pets) {
            if (pet != null && pet.has("id") && !pet.get("id").isJsonNull()
                    && pet.has("name") && !pet.get("name").isJsonNull()) {
                String breed = pet.has("breed") && !pet.get("breed").isJsonNull()
                        ? pet.get("breed").getAsString().trim() : "";
                JsonElement stride = pet.get("stride_length_cm");
                JsonElement weight = pet.get("weight_kg");
                JsonElement species = pet.get("species");
                JsonElement size = pet.get("breed_size");
                choices.add(new PetChoice(
                        pet.get("id").getAsString(), pet.get("name").getAsString(), breed,
                        species != null && !species.isJsonNull() ? species.getAsString() : null,
                        size != null && !size.isJsonNull() ? size.getAsString() : null,
                        stride != null && !stride.isJsonNull() ? stride.getAsInt() : null,
                        weight != null && !weight.isJsonNull() ? weight.getAsDouble() : null));
            }
        }
        return choices;
    }
}
