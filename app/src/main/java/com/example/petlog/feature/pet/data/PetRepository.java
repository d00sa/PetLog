package com.example.petlog.feature.pet.data;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;

import androidx.annotation.Nullable;

import com.example.petlog.core.auth.SessionManager;
import com.example.petlog.feature.auth.data.AuthRepository;
import com.example.petlog.feature.care.notifications.ScheduleNotificationReceiver;
import com.example.petlog.feature.walk.ui.data.WalkApi;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.ZoneId;
import com.google.gson.JsonObject;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

import okhttp3.ResponseBody;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public final class PetRepository {
    public enum Error { NETWORK, SIGN_IN, SERVER, PHOTO, CONFLICT, WALK_PENDING }

    private static final ExecutorService PHOTO_WRITES = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());

    public interface Result {
        void onSuccess(List<PetProfile> profiles);
        void onError(Error error);
    }

    private final Context context;
    private final AuthRepository auth;
    private final SessionManager sessions;

    public PetRepository(Context context) {
        this.context = context.getApplicationContext();
        auth = new AuthRepository(context);
        sessions = new SessionManager(context);
    }

    public void load(Result result) {
        String owner = signedInOwner();
        if (owner == null) {
            result.onError(Error.SIGN_IN);
            return;
        }
        Call<List<PetProfile>> call;
        try {
            call = auth.createAuthenticatedService(PetApi.class).findMine("eq." + owner);
        } catch (IllegalArgumentException | IllegalStateException e) {
            result.onError(Error.SERVER);
            return;
        }

        call.enqueue(new Callback<List<PetProfile>>() {
            @Override
            public void onResponse(Call<List<PetProfile>> call, Response<List<PetProfile>> response) {
                // 응답이 돌아오기 전에 계정이 바뀌면 이전 계정의 데이터를 화면에 전달하지 않습니다.
                if (!owner.equals(signedInOwner())) {
                    try (ResponseBody ignored = response.errorBody()) {
                        result.onError(Error.SIGN_IN);
                    }
                    return;
                }
                if (!response.isSuccessful()) {
                    try (ResponseBody ignored = response.errorBody()) {
                        result.onError(response.code() == 401 ? Error.SIGN_IN : Error.SERVER);
                    }
                    return;
                }

                List<PetProfile> rows = response.body();
                if (rows == null || rows.stream().anyMatch(row -> !isComplete(row))) {
                    result.onError(Error.SERVER);
                } else {
                    result.onSuccess(rows);
                }
            }

            @Override
            public void onFailure(Call<List<PetProfile>> call, Throwable failure) {
                if (failure instanceof AuthRepository.SignInRequiredException) {
                    result.onError(Error.SIGN_IN);
                } else {
                    result.onError(failure instanceof IOException ? Error.NETWORK : Error.SERVER);
                }
            }
        });
    }

    public void save(PetProfile profile, boolean editing, @Nullable Uri photo, @Nullable String photoId,
                     boolean removePhoto, Result result) {
        String owner = signedInOwner();
        if (owner == null) {
            result.onError(Error.SIGN_IN);
            return;
        }
        PHOTO_WRITES.execute(() -> {
            try {
                PetApi pets = auth.createAuthenticatedService(PetApi.class);
                PetPhotoApi storage = auth.createAuthenticatedService(PetPhotoApi.class);
                PetProfile saved = new PetProfileWriter(context, pets, storage, owner, this::signedInOwner)
                        .save(profile, editing, photo, photoId, removePhoto);
                main.post(() -> {
                    if (owner.equals(signedInOwner())) result.onSuccess(Collections.singletonList(saved));
                    else result.onError(Error.SIGN_IN);
                });
            } catch (PetProfileWriter.SaveFailure failure) {
                main.post(() -> result.onError(owner.equals(signedInOwner()) ? failure.error : Error.SIGN_IN));
            } catch (IllegalArgumentException | IllegalStateException e) {
                main.post(() -> result.onError(owner.equals(signedInOwner()) ? Error.SERVER : Error.SIGN_IN));
            }
        });
    }

    public interface DeleteResult {
        void onSuccess();
        void onError(Error error);
    }

    public void delete(String petId, DeleteResult result) {
        String owner = signedInOwner();
        if (owner == null) {
            result.onError(Error.SIGN_IN);
            return;
        }
        PHOTO_WRITES.execute(() -> {
            if (!owner.equals(signedInOwner())) {
                main.post(() -> result.onError(Error.SIGN_IN));
                return;
            }
            Error error = null;
            try {
                Response<PetApi.DeletionReceipt> response = auth.createAuthenticatedService(PetApi.class)
                        .deletePet(new PetApi.DeletePet(petId)).execute();
                try (ResponseBody ignored = response.errorBody()) {
                    PetApi.DeletionReceipt receipt = response.body();
                    if (response.code() == 401) {
                        error = Error.SIGN_IN;
                    } else if (!response.isSuccessful() || receipt == null || receipt.scheduleIds == null) {
                        error = Error.SERVER;
                    } else {
                        for (String id : receipt.scheduleIds) {
                            ScheduleNotificationReceiver.cancel(context, id);
                        }
                        ScheduleNotificationReceiver.cancelPetSummaries(context, petId);
                        PetPhotoCleanupWorker.enqueue(context, owner, petId, receipt.photoPath);
                    }
                }
            } catch (AuthRepository.SignInRequiredException e) {
                error = Error.SIGN_IN;
            } catch (IOException e) {
                error = Error.NETWORK;
            } catch (IllegalArgumentException | IllegalStateException e) {
                error = Error.SERVER;
            }
            Error failure = error;
            main.post(() -> {
                if (!owner.equals(signedInOwner())) result.onError(Error.SIGN_IN);
                else if (failure != null) result.onError(failure);
                else result.onSuccess();
            });
        });
    }

    public void photoUrl(String petId, String path, Consumer<String> result) {
        String owner = signedInOwner();
        if (!PetProfileWriter.isPhotoPath(path, owner, petId)) {
            result.accept(null);
            return;
        }
        try {
            auth.createAuthenticatedService(PetPhotoApi.class).sign(path, PetProfileWriter.expiration())
                    .enqueue(new Callback<PetPhotoApi.SignedPhoto>() {
                        @Override
                        public void onResponse(Call<PetPhotoApi.SignedPhoto> call,
                                               Response<PetPhotoApi.SignedPhoto> response) {
                            try (ResponseBody ignored = response.errorBody()) {
                                result.accept(owner.equals(signedInOwner())
                                        ? PetProfileWriter.absoluteUrl(response.body(), path) : null);
                            }
                        }

                        @Override
                        public void onFailure(Call<PetPhotoApi.SignedPhoto> call, Throwable failure) {
                            result.accept(null);
                        }
                    });
        } catch (IllegalArgumentException | IllegalStateException e) {
            result.accept(null);
        }
    }

    public void loadWalkStats(String petId, WalkStats stats, ZoneId zone, Consumer<WalkStats> result) {
        String owner = signedInOwner();
        String period = "(started_at.gte." + stats.start.atStartOfDay(zone).toInstant()
                + ",started_at.lt." + stats.end.atStartOfDay(zone).toInstant() + ")";
        try {
            if (owner == null) throw new IllegalStateException("Missing session");
            WalkApi api = auth.createAuthenticatedService(WalkApi.class);
            class Pages implements Callback<List<JsonObject>> {
                void load(String cursor) {
                    // Include legacy primary pets and all participants in shared walks.
                    api.getStatsPage("eq." + owner, period, "eq." + petId,
                            "(pet_id.eq." + petId + ",participant.not.is.null)", cursor).enqueue(this);
                }

                @Override public void onResponse(Call<List<JsonObject>> call, Response<List<JsonObject>> response) {
                    try (ResponseBody ignored = response.errorBody()) {
                        List<JsonObject> rows = response.body();
                        if (!response.isSuccessful() || rows == null || !owner.equals(signedInOwner())) {
                            stats.failed = true;
                        } else if (!rows.isEmpty()) {
                            for (JsonObject row : rows) stats.add(row, zone);
                            load("gt." + rows.get(rows.size() - 1).get("id").getAsString());
                            return;
                        }
                    } catch (RuntimeException e) {
                        stats.failed = true;
                    }
                    result.accept(stats);
                }

                @Override public void onFailure(Call<List<JsonObject>> call, Throwable failure) {
                    stats.failed = true;
                    result.accept(stats);
                }
            }
            new Pages().load(null);
        } catch (RuntimeException e) {
            stats.failed = true;
            result.accept(stats);
        }
    }

    @Nullable
    String signedInOwner() {
        SessionManager.Session session = sessions.read();
        if (session == null) {
            return null;
        }
        // sub scopes the client request. PostgreSQL RLS authorizes it using the verified token.
        try {
            String[] parts = session.getAccessToken().split("\\.");
            if (parts.length != 3) {
                return null;
            }
            byte[] payload = Base64.decode(parts[1], Base64.URL_SAFE);
            JSONObject claims = new JSONObject(new String(payload, StandardCharsets.UTF_8));
            return UUID.fromString(claims.getString("sub")).toString();
        } catch (IllegalArgumentException | JSONException e) {
            return null;
        }
    }

    private static boolean isComplete(@Nullable PetProfile profile) {
        return profile != null && profile.id != null && profile.name != null && profile.species != null;
    }
}
