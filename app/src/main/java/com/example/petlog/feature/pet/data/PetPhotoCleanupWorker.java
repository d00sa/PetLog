package com.example.petlog.feature.pet.data;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.work.Constraints;
import androidx.work.Data;
import androidx.work.ExistingWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.OneTimeWorkRequest;
import androidx.work.WorkManager;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import com.example.petlog.feature.auth.data.AuthRepository;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.io.IOException;

import okhttp3.ResponseBody;
import retrofit2.Response;

public final class PetPhotoCleanupWorker extends Worker {
    private static final String OWNER = "owner";
    private static final String PET = "pet";
    private static final String PATH = "path";

    public PetPhotoCleanupWorker(@NonNull Context context, @NonNull WorkerParameters params) {
        super(context, params);
    }

    static void enqueue(Context context, String owner, String petId, @Nullable String path) {
        if (!PetProfileWriter.isPhotoPath(path, owner, petId)) return;
        Data input = new Data.Builder().putString(OWNER, owner).putString(PET, petId)
                .putString(PATH, path).build();
        OneTimeWorkRequest request = new OneTimeWorkRequest.Builder(PetPhotoCleanupWorker.class)
                .setInputData(input)
                .setConstraints(new Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build();
        WorkManager.getInstance(context).enqueueUniqueWork("pet-photo-cleanup:" + owner + ":" + petId,
                ExistingWorkPolicy.KEEP, request);
    }

    @NonNull
    @Override
    public Result doWork() {
        String owner = getInputData().getString(OWNER);
        String petId = getInputData().getString(PET);
        String path = getInputData().getString(PATH);
        if (petId == null || !PetProfileWriter.isPhotoPath(path, owner, petId)) return Result.failure();
        Context context = getApplicationContext();
        if (!owner.equals(new PetRepository(context).signedInOwner())) return Result.retry();

        try {
            PetPhotoApi storage = new AuthRepository(context).createAuthenticatedService(PetPhotoApi.class);
            return removePhoto(storage, path);
        } catch (IllegalArgumentException | IllegalStateException e) {
            return Result.failure();
        }
    }

    static Result removePhoto(PetPhotoApi storage, String path) {
        JsonArray prefixes = new JsonArray();
        prefixes.add(path);
        JsonObject body = new JsonObject();
        body.add("prefixes", prefixes);
        try {
            Response<ResponseBody> response = storage.delete(body).execute();
            try (ResponseBody ignored = response.isSuccessful() ? response.body() : response.errorBody()) {
                if (response.isSuccessful() || response.code() == 404) return Result.success();
                if (response.code() == 401 || response.code() == 403 || response.code() == 429
                        || response.code() >= 500) return Result.retry();
                return Result.failure();
            }
        } catch (IOException e) {
            return Result.retry();
        }
    }
}
