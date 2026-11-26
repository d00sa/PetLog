package com.example.petlog.feature.pet.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;

import androidx.work.ListenableWorker.Result;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import org.junit.Test;

import java.io.IOException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.ResponseBody;
import okio.Buffer;
import retrofit2.Response;
import retrofit2.Retrofit;
import retrofit2.converter.gson.GsonConverterFactory;

public class PetRegistrationApiTest {
    private static final String OWNER_ID = "cf0db4b5-1879-49da-9d80-5dac50556512";
    private static final String DOG_ID = "7cd0fdd8-4b09-42df-b60e-9eec853f77ef";
    private static final String CAT_ID = "ce172203-303b-4965-93fc-c4e82bc36ffc";
    private static final String PHOTO_PATH = OWNER_ID + "/" + DOG_ID + "/" + CAT_ID + ".jpg";

    @Test
    public void deletionSendsOnlyPetIdAndReadsCleanupReceipt() throws IOException {
        String receiptJson = "{\"schedule_ids\":[\"" + CAT_ID + "\"],\"profile_image_path\":\"" + PHOTO_PATH + "\"}";
        OkHttpClient client = new OkHttpClient.Builder().addInterceptor(chain -> {
            Request request = chain.request();
            assertEquals("POST", request.method());
            assertEquals("/rest/v1/rpc/delete_pet", request.url().encodedPath());
            Buffer body = new Buffer();
            assertNotNull(request.body());
            request.body().writeTo(body);
            JsonObject fields = JsonParser.parseString(body.readUtf8()).getAsJsonObject();
            assertEquals(1, fields.size());
            assertEquals(DOG_ID, fields.get("p_pet_id").getAsString());
            return new okhttp3.Response.Builder()
                    .request(request)
                    .protocol(okhttp3.Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(ResponseBody.create(receiptJson, MediaType.get("application/json")))
                    .build();
        }).build();

        Response<PetApi.DeletionReceipt> response = api(client).deletePet(new PetApi.DeletePet(DOG_ID)).execute();
        assertTrue(response.isSuccessful());
        PetApi.DeletionReceipt receipt = response.body();
        assertNotNull(receipt);
        assertEquals(Collections.singletonList(CAT_ID), receipt.scheduleIds);
        assertEquals(PHOTO_PATH, receipt.photoPath);
    }

    @Test
    public void deletingProfileRetriesStorageFailureAndAcceptsAlreadyMissingFile() {
        List<Integer> statuses = new ArrayList<>(Arrays.asList(503, 404));
        OkHttpClient client = new OkHttpClient.Builder().addInterceptor(chain -> {
            Request request = chain.request();
            assertEquals("DELETE", request.method());
            assertEquals("/storage/v1/object/" + PetPhotoApi.BUCKET, request.url().encodedPath());
            Buffer body = new Buffer();
            request.body().writeTo(body);
            assertEquals(PHOTO_PATH, JsonParser.parseString(body.readUtf8()).getAsJsonObject()
                    .getAsJsonArray("prefixes").get(0).getAsString());
            return new okhttp3.Response.Builder()
                    .request(request)
                    .protocol(okhttp3.Protocol.HTTP_1_1)
                    .code(statuses.remove(0))
                    .message("Storage response")
                    .body(ResponseBody.create("{}", MediaType.get("application/json")))
                    .build();
        }).build();
        PetPhotoApi storage = new Retrofit.Builder().baseUrl("https://example.test/")
                .client(client).addConverterFactory(GsonConverterFactory.create()).build()
                .create(PetPhotoApi.class);
        assertEquals(Result.retry(), PetPhotoCleanupWorker.removePhoto(storage, PHOTO_PATH));
        assertEquals(Result.success(), PetPhotoCleanupWorker.removePhoto(storage, PHOTO_PATH));
    }

    @Test
    public void registrationSendsOwnerAndAllProfileFields() throws IOException {
        PetProfile profile = new PetProfile(DOG_ID, "보리", "dog", "골든 리트리버",
                "2020-02-29", "large", new BigDecimal("24.80"), "2020-03-01", PHOTO_PATH, 83);
        Request request = api(new OkHttpClient()).insert(new PetApi.NewPet(OWNER_ID, profile)).request();

        assertEquals("POST", request.method());
        assertEquals("/rest/v1/pets", request.url().encodedPath());
        assertEquals("id", request.url().queryParameter("on_conflict"));
        assertEquals("resolution=ignore-duplicates,return=representation", request.header("Prefer"));

        Buffer buffer = new Buffer();
        assertNotNull(request.body());
        request.body().writeTo(buffer);
        JsonObject body = JsonParser.parseString(buffer.readUtf8()).getAsJsonObject();
        assertEquals(DOG_ID, body.get("id").getAsString());
        assertEquals(OWNER_ID, body.get("owner_id").getAsString());
        assertEquals("보리", body.get("name").getAsString());
        assertEquals("dog", body.get("species").getAsString());
        assertEquals("골든 리트리버", body.get("breed").getAsString());
        assertEquals("large", body.get("breed_size").getAsString());
        assertEquals(new BigDecimal("24.80"), body.get("weight_kg").getAsBigDecimal());
        assertEquals(83, body.get("stride_length_cm").getAsInt());
        assertEquals("2020-02-29", body.get("birth_date").getAsString());
        assertEquals("2020-03-01", body.get("adoption_date").getAsString());
        assertEquals(PHOTO_PATH, body.get("profile_image_path").getAsString());
    }

    @Test
    public void photoChangeChecksOriginalPathAndRemovalSendsExplicitNull() throws IOException {
        PetProfile profile = new PetProfile(DOG_ID, "보리", "dog", "골든 리트리버",
                "2020-02-29", "large", new BigDecimal("24.80"), "2020-03-01", PHOTO_PATH);
        PetApi api = api(new OkHttpClient());
        Request remove = api.updatePhoto("eq." + DOG_ID, "eq." + OWNER_ID,
                PetProfileWriter.photoFilter(profile.profileImagePath),
                PetProfileWriter.photoUpdate(profile, null)).request();

        assertEquals("PATCH", remove.method());
        assertEquals("eq." + DOG_ID, remove.url().queryParameter("id"));
        assertEquals("eq." + OWNER_ID, remove.url().queryParameter("owner_id"));
        assertEquals("eq." + PHOTO_PATH, remove.url().queryParameter("profile_image_path"));
        Buffer removal = new Buffer();
        remove.body().writeTo(removal);
        JsonObject removalFields = JsonParser.parseString(removal.readUtf8()).getAsJsonObject();
        assertTrue(removalFields.get("profile_image_path").isJsonNull());
        assertTrue(removalFields.get("stride_length_cm").isJsonNull());
        assertEquals("is.null", PetProfileWriter.photoFilter(null));

        Request editOnly = api.update("eq." + DOG_ID, "eq." + OWNER_ID, PetProfileWriter.profileUpdate(profile)).request();
        Buffer oldFields = new Buffer();
        editOnly.body().writeTo(oldFields);
        JsonObject editFields = JsonParser.parseString(oldFields.readUtf8()).getAsJsonObject();
        assertFalse(editFields.has("profile_image_path"));
        assertTrue(editFields.get("stride_length_cm").isJsonNull());
    }

    @Test
    public void storagePathMustBelongToTheCurrentOwnerAndPet() {
        assertTrue(PetProfileWriter.isPhotoPath(PHOTO_PATH, OWNER_ID, DOG_ID));
        assertFalse(PetProfileWriter.isPhotoPath(PHOTO_PATH, DOG_ID, DOG_ID));
        assertFalse(PetProfileWriter.isPhotoPath(PHOTO_PATH, OWNER_ID, CAT_ID));
        assertFalse(PetProfileWriter.isPhotoPath(PHOTO_PATH + "?token=private", OWNER_ID, DOG_ID));
        assertFalse(PetProfileWriter.isPhotoPath(OWNER_ID + "/" + DOG_ID + "/../file.jpg", OWNER_ID, DOG_ID));
    }

    @Test
    public void ownerLookupReadsMultipleRegisteredProfiles() throws IOException {
        String profiles = "["
                + "{\"id\":\"" + DOG_ID + "\",\"name\":\"보리\",\"species\":\"dog\","
                + "\"breed_size\":\"large\",\"weight_kg\":24.8,\"stride_length_cm\":83,\"adoption_date\":\"2020-03-01\"},"
                + "{\"id\":\"" + CAT_ID + "\",\"name\":\"라떼\",\"species\":\"cat\","
                + "\"breed_size\":\"small\",\"weight_kg\":3.2,\"adoption_date\":\"2021-04-15\"}]";

        OkHttpClient client = new OkHttpClient.Builder().addInterceptor(chain -> {
            Request request = chain.request();
            assertEquals("GET", request.method());
            assertEquals("/rest/v1/pets", request.url().encodedPath());
            assertEquals("eq." + OWNER_ID, request.url().queryParameter("owner_id"));
            assertEquals("created_at.asc,id.asc", request.url().queryParameter("order"));
            assertTrue(request.url().queryParameter("select").contains("profile_image_path"));
            assertTrue(request.url().queryParameter("select").contains("stride_length_cm"));
            return new okhttp3.Response.Builder()
                    .request(request)
                    .protocol(okhttp3.Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(ResponseBody.create(profiles, MediaType.get("application/json")))
                    .build();
        }).build();

        Response<List<PetProfile>> response = api(client).findMine("eq." + OWNER_ID).execute();
        List<PetProfile> rows = response.body();
        assertNotNull(rows);
        assertEquals(2, rows.size());
        assertEquals(DOG_ID, rows.get(0).id);
        assertEquals(Integer.valueOf(83), rows.get(0).strideLengthCm);
        assertEquals(CAT_ID, rows.get(1).id);
        assertNull(rows.get(1).strideLengthCm);
        assertEquals("라떼", rows.get(1).name);
        assertEquals("cat", rows.get(1).species);
        assertEquals("small", rows.get(1).breedSize);
        assertEquals(new BigDecimal("3.2"), rows.get(1).weightKg);
        assertEquals("2021-04-15", rows.get(1).adoptionDate);
    }

    @Test
    public void lostSaveResponseIsRecoveredBeforeDeletingOldPhoto() throws Exception {
        List<String> calls = new ArrayList<>();
        PetProfileWriter writer = removalWriter(calls, true, true, null);
        PetProfile saved = writer.save(removalDraft(), true, null, null, true);
        assertEquals(DOG_ID, saved.id);
        assertNull(saved.profileImagePath);
        assertEquals(Arrays.asList("PATCH", "GET", "DELETE"), calls);
    }

    @Test
    public void staleEditAndUnconfirmedWriteDoNotDeleteOldPhoto() {
        List<String> staleCalls = new ArrayList<>();
        PetProfileWriter stale = removalWriter(staleCalls, false, true, PHOTO_PATH.replace(CAT_ID, DOG_ID));
        PetProfileWriter.SaveFailure conflict = assertThrows(PetProfileWriter.SaveFailure.class,
                () -> stale.save(removalDraft(), true, null, null, true));
        assertEquals(PetRepository.Error.CONFLICT, conflict.error);
        assertEquals(Arrays.asList("PATCH", "GET"), staleCalls);

        List<String> unknownCalls = new ArrayList<>();
        PetProfileWriter unknown = removalWriter(unknownCalls, true, false, null);
        PetProfileWriter.SaveFailure offline = assertThrows(PetProfileWriter.SaveFailure.class,
                () -> unknown.save(removalDraft(), true, null, null, true));
        assertEquals(PetRepository.Error.NETWORK, offline.error);
        assertEquals(Arrays.asList("PATCH", "GET"), unknownCalls);
    }

    private static PetProfile removalDraft() {
        return new PetProfile(DOG_ID, "보리", "dog", "골든 리트리버",
                "2020-02-29", "large", new BigDecimal("24.80"), "2020-03-01", PHOTO_PATH);
    }

    private static PetProfileWriter removalWriter(List<String> calls, boolean lostWrite,
                                                 boolean canRead, String currentPath) {
        OkHttpClient client = new OkHttpClient.Builder().addInterceptor(chain -> {
            Request request = chain.request();
            calls.add(request.method());
            String body;
            switch (request.method()) {
                case "PATCH":
                    if (lostWrite) throw new IOException("Response lost");
                    body = "[]";
                    break;
                case "GET":
                    if (!canRead) throw new IOException("Read failed");
                    JsonObject row = new Gson().toJsonTree(removalDraft()).getAsJsonObject();
                    row.addProperty("profile_image_path", currentPath);
                    body = "[" + row + "]";
                    break;
                case "DELETE":
                    assertEquals("/storage/v1/object/pet-profile-photos", request.url().encodedPath());
                    Buffer deletion = new Buffer();
                    request.body().writeTo(deletion);
                    assertEquals(PHOTO_PATH, JsonParser.parseString(deletion.readUtf8()).getAsJsonObject()
                            .getAsJsonArray("prefixes").get(0).getAsString());
                    body = "[]";
                    break;
                default:
                    throw new AssertionError(request.method());
            }
            return new okhttp3.Response.Builder().request(request).protocol(okhttp3.Protocol.HTTP_1_1)
                    .code(200).message("OK").body(ResponseBody.create(body, MediaType.get("application/json")))
                    .build();
        }).build();
        Retrofit retrofit = retrofit(client);
        return new PetProfileWriter(null, retrofit.create(PetApi.class), retrofit.create(PetPhotoApi.class),
                OWNER_ID, () -> OWNER_ID);
    }

    private static PetApi api(OkHttpClient client) {
        return retrofit(client).create(PetApi.class);
    }

    private static Retrofit retrofit(OkHttpClient client) {
        return new Retrofit.Builder()
                .baseUrl("https://example.supabase.co/")
                .client(client)
                .addConverterFactory(GsonConverterFactory.create())
                .build();
    }
}
