package com.example.petlog.feature.pet.data;

import android.content.Context;
import android.net.Uri;

import androidx.annotation.Nullable;

import com.example.petlog.BuildConfig;
import com.example.petlog.core.media.JpegPhotoProcessor;
import com.example.petlog.feature.auth.data.AuthRepository;
import com.example.petlog.feature.pet.data.PetRepository.Error;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;

import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;
import java.util.regex.Pattern;

import okhttp3.HttpUrl;
import okhttp3.MediaType;
import okhttp3.RequestBody;
import okhttp3.ResponseBody;
import retrofit2.Call;
import retrofit2.Response;

final class PetProfileWriter {
    private static final String UUID_PATTERN = "[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}";
    private static final Pattern PHOTO_NAME = Pattern.compile(UUID_PATTERN + "[.]jpg");
    private static final MediaType JPEG = MediaType.get("image/jpeg");
    private static final MediaType JSON = MediaType.get("application/json");
    private static final long MAX_BYTES = 5 * 1024 * 1024;

    private final Context context;
    private final PetApi pets;
    private final PetPhotoApi storage;
    private final String owner;
    private final Supplier<String> currentOwner;

    PetProfileWriter(Context context, PetApi pets, PetPhotoApi storage, String owner,
                     Supplier<String> currentOwner) {
        this.context = context;
        this.pets = pets;
        this.storage = storage;
        this.owner = owner;
        this.currentOwner = currentOwner;
    }

    PetProfile save(PetProfile draft, boolean editing, @Nullable Uri photo, @Nullable String photoId,
                    boolean removePhoto) throws SaveFailure {
        try {
            String previous = draft.profileImagePath;
            String path = photo != null ? owner + "/" + draft.id + "/" + photoId + ".jpg"
                    : removePhoto ? null : previous;
            boolean changePhoto = photo != null || removePhoto;
            boolean uploaded = photo != null && upload(draft.id, path, photo);
            String ownerFilter = "eq." + owner;
            String petFilter = "eq." + draft.id;

            Call<List<PetProfile>> write;
            if (!editing) {
                PetProfile registration = new PetProfile(draft.id, draft.name, draft.species, draft.breed,
                        draft.birthDate, draft.breedSize, draft.weightKg, draft.adoptionDate, path, draft.strideLengthCm);
                write = pets.insert(new PetApi.NewPet(owner, registration));
            } else if (changePhoto) {
                write = pets.updatePhoto(petFilter, ownerFilter, photoFilter(previous), photoUpdate(draft, path));
            } else {
                write = pets.update(petFilter, ownerFilter, profileUpdate(draft));
            }

            SaveFailure failure;
            boolean rejected = false;
            try {
                Response<List<PetProfile>> response = execute(write);
                PetProfile saved = singleRow(response.body(), draft.id);
                if (response.isSuccessful() && saved != null) {
                    if (changePhoto) deleteQuietly(draft.id, previous);
                    return saved;
                }
                rejected = response.isSuccessful() && response.body() != null && response.body().isEmpty();
                failure = new SaveFailure(response.code() == 401 ? Error.SIGN_IN
                        : response.isSuccessful() && (changePhoto || !editing) ? Error.CONFLICT : Error.SERVER);
            } catch (IOException | RuntimeException e) {
                failure = classify(e);
            }

            // A timeout can arrive after the write committed. Re-read before reporting failure or deleting files.
            Response<List<PetProfile>> lookup = execute(pets.findOne(petFilter, ownerFilter));
            if (!lookup.isSuccessful() || lookup.body() == null) throw failure;
            PetProfile current = singleRow(lookup.body(), draft.id);
            if (current != null && sameFields(current, draft)
                    && ((!changePhoto && editing) || Objects.equals(path, current.profileImagePath))) {
                if (changePhoto) deleteQuietly(draft.id, previous);
                return current;
            }
            if (uploaded && rejected && (current == null || !Objects.equals(path, current.profileImagePath))) {
                deleteQuietly(draft.id, path);
            }
            if (editing && changePhoto && current != null
                    && !Objects.equals(current.profileImagePath, previous)
                    && !Objects.equals(current.profileImagePath, path)) {
                throw new SaveFailure(Error.CONFLICT);
            }
            throw failure;
        } catch (IOException | RuntimeException e) {
            throw classify(e);
        }
    }

    private boolean upload(String petId, String path, Uri photo) throws IOException, SaveFailure {
        if (!isPhotoPath(path, owner, petId)) throw new SaveFailure(Error.PHOTO);
        // If an earlier upload response was lost, the original object is still usable for this draft.
        if (sign(storage, path) != null) return false;

        File jpeg;
        try {
            jpeg = JpegPhotoProcessor.compress(context, photo, "pet_profile_upload");
        } catch (IOException | RuntimeException e) {
            throw new SaveFailure(Error.PHOTO);
        }
        try {
            if (jpeg.length() > MAX_BYTES) throw new SaveFailure(Error.PHOTO);
            Response<ResponseBody> response = execute(storage.upload(path, RequestBody.create(jpeg, JPEG)));
            try (ResponseBody ignored = response.body()) {
                if (response.isSuccessful()) return true;
            }
            if (response.code() == 401) throw new SaveFailure(Error.SIGN_IN);
            if ((response.code() == 400 || response.code() == 409) && sign(storage, path) != null) return false;
            throw new SaveFailure(Error.SERVER);
        } finally {
            jpeg.delete();
        }
    }

    private String sign(PetPhotoApi storage, String path) throws IOException, SaveFailure {
        Response<PetPhotoApi.SignedPhoto> result = execute(storage.sign(path, expiration()));
        if (result.code() == 401) throw new SaveFailure(Error.SIGN_IN);
        return absoluteUrl(result.body(), path);
    }

    private void deleteQuietly(String petId, @Nullable String path) {
        if (!isPhotoPath(path, owner, petId)) return;
        try {
            JsonArray paths = new JsonArray();
            paths.add(path);
            JsonObject body = new JsonObject();
            body.add("prefixes", paths);
            Response<ResponseBody> result = execute(storage.delete(body));
            try (ResponseBody ignored = result.body()) {
                // Deleting an unreferenced object is best effort once the profile is saved.
            }
        } catch (IOException | SaveFailure | RuntimeException ignored) {
            // Keep the confirmed profile even if Storage is temporarily unavailable.
        }
    }

    private <T> Response<T> execute(Call<T> call) throws IOException, SaveFailure {
        if (!owner.equals(currentOwner.get())) throw new SaveFailure(Error.SIGN_IN);
        Response<T> response = call.execute();
        try (ResponseBody ignored = response.errorBody()) {
            if (!owner.equals(currentOwner.get())) {
                if (response.body() instanceof ResponseBody) ((ResponseBody) response.body()).close();
                throw new SaveFailure(Error.SIGN_IN);
            }
        }
        return response;
    }

    static boolean isPhotoPath(@Nullable String path, @Nullable String owner, String petId) {
        if (path == null || owner == null || !petId.matches(UUID_PATTERN)) return false;
        String prefix = owner + "/" + petId + "/";
        return path.startsWith(prefix) && PHOTO_NAME.matcher(path.substring(prefix.length())).matches();
    }

    static JsonObject expiration() {
        JsonObject body = new JsonObject();
        body.addProperty("expiresIn", 300);
        return body;
    }

    @Nullable
    static String absoluteUrl(@Nullable PetPhotoApi.SignedPhoto signed, String path) {
        if (signed == null || signed.url == null) return null;
        HttpUrl base = HttpUrl.parse(BuildConfig.SUPABASE_URL);
        if (base == null) return null;
        String relative = signed.url;
        if (relative.startsWith("/object/")) relative = "/storage/v1" + relative;
        HttpUrl url = base.resolve(relative);
        String expectedPath = "/storage/v1/object/sign/" + PetPhotoApi.BUCKET + "/" + path;
        return url != null && url.host().equals(base.host()) && url.port() == base.port()
                && url.scheme().equals(base.scheme()) && url.encodedPath().equals(expectedPath)
                && url.queryParameter("token") != null ? url.toString() : null;
    }

    static String photoFilter(@Nullable String path) {
        return path == null ? "is.null" : "eq." + path;
    }

    private static JsonObject editableFields(PetProfile draft) {
        JsonObject fields = new Gson().toJsonTree(new PetApi.ProfileFields(draft)).getAsJsonObject();
        if (draft.strideLengthCm == null) fields.add("stride_length_cm", JsonNull.INSTANCE);
        return fields;
    }

    static RequestBody profileUpdate(PetProfile draft) {
        return RequestBody.create(editableFields(draft).toString(), JSON);
    }

    static RequestBody photoUpdate(PetProfile draft, @Nullable String path) {
        JsonObject fields = editableFields(draft);
        if (path == null) fields.add("profile_image_path", JsonNull.INSTANCE);
        else fields.addProperty("profile_image_path", path);
        return RequestBody.create(fields.toString(), JSON);
    }

    @Nullable
    private static PetProfile singleRow(@Nullable List<PetProfile> rows, String id) {
        if (rows == null || rows.size() != 1) return null;
        PetProfile row = rows.get(0);
        return row != null && id.equals(row.id) && row.name != null && row.species != null ? row : null;
    }

    private static boolean sameFields(PetProfile current, PetProfile draft) {
        return Objects.equals(current.name, draft.name) && Objects.equals(current.species, draft.species)
                && Objects.equals(current.breed, draft.breed) && Objects.equals(current.birthDate, draft.birthDate)
                && Objects.equals(current.breedSize, draft.breedSize)
                && Objects.equals(current.strideLengthCm, draft.strideLengthCm)
                && Objects.equals(current.adoptionDate, draft.adoptionDate)
                && (current.weightKg == null || draft.weightKg == null
                    ? Objects.equals(current.weightKg, draft.weightKg) : current.weightKg.compareTo(draft.weightKg) == 0);
    }

    private static SaveFailure classify(Exception failure) {
        if (failure instanceof AuthRepository.SignInRequiredException) return new SaveFailure(Error.SIGN_IN);
        return new SaveFailure(failure instanceof IOException ? Error.NETWORK : Error.SERVER);
    }

    static final class SaveFailure extends Exception {
        final Error error;

        SaveFailure(Error error) {
            this.error = error;
        }
    }
}
