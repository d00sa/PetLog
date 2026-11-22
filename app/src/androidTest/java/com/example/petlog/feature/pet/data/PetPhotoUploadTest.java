package com.example.petlog.feature.pet.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.net.Uri;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.ArrayDeque;
import java.util.Queue;

import okhttp3.Interceptor;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Protocol;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;
import okio.Buffer;
import retrofit2.Retrofit;
import retrofit2.converter.gson.GsonConverterFactory;

@RunWith(AndroidJUnit4.class)
public class PetPhotoUploadTest {
    private static final String OWNER_ID = "cf0db4b5-1879-49da-9d80-5dac50556512";
    private static final String PET_ID = "7cd0fdd8-4b09-42df-b60e-9eec853f77ef";
    private static final String PHOTO_ID = "ce172203-303b-4965-93fc-c4e82bc36ffc";
    private static final String FOLDER = OWNER_ID + "/" + PET_ID + "/";
    private static final String NEW_PHOTO = FOLDER + PHOTO_ID + ".jpg";
    private static final String OLD_PHOTO = FOLDER + "aaaaaaaa-0000-4000-8000-000000000001.jpg";
    private static final String OTHER_PHOTO = FOLDER + "aaaaaaaa-0000-4000-8000-000000000002.jpg";
    private static final String STORAGE = "/storage/v1/object/pet-profile-photos";
    private static final String SIGN = "/storage/v1/object/sign/pet-profile-photos";
    private static final String PETS = "/rest/v1/pets";
    private static final MediaType JSON = MediaType.get("application/json");

    private Context context;
    private File source;

    @Before
    public void createSourceImage() throws IOException {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        source = File.createTempFile("pet-photo-test-", ".png", context.getCacheDir());
        Bitmap bitmap = Bitmap.createBitmap(2400, 1200, Bitmap.Config.ARGB_8888);
        bitmap.eraseColor(Color.BLUE);
        try (FileOutputStream stream = new FileOutputStream(source)) {
            assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream));
        } finally {
            bitmap.recycle();
        }
    }

    @After
    public void removeSourceImage() {
        if (source != null) source.delete();
    }

    @Test
    public void registrationUploadsResizedJpegBeforeSavingItsPath() throws Exception {
        FakeSupabase supabase = new FakeSupabase();
        expectPhotoMissing(supabase);
        supabase.expect("POST", STORAGE + "/" + NEW_PHOTO, request -> {
            RequestBody photo = request.body();
            assertNotNull(photo);
            assertEquals("image/jpeg", String.valueOf(photo.contentType()));
            assertFalse("true".equalsIgnoreCase(request.header("x-upsert")));
            Buffer content = new Buffer();
            photo.writeTo(content);
            byte[] jpeg = content.readByteArray();
            assertTrue(jpeg.length > 0 && jpeg.length <= 5 * 1024 * 1024);
            BitmapFactory.Options size = new BitmapFactory.Options();
            size.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length, size);
            assertEquals("image/jpeg", size.outMimeType);
            assertEquals(1600, size.outWidth);
            assertEquals(800, size.outHeight);
            return response(request, 200, "{}");
        });
        supabase.expect("POST", PETS, request -> {
            JsonObject fields = json(request);
            assertEquals(OWNER_ID, fields.get("owner_id").getAsString());
            assertEquals(PET_ID, fields.get("id").getAsString());
            assertEquals(NEW_PHOTO, fields.get("profile_image_path").getAsString());
            return response(request, 201, petRow(NEW_PHOTO));
        });

        PetProfile saved = save(supabase, null, false);

        assertEquals(NEW_PHOTO, saved.profileImagePath);
        supabase.assertFinished();
    }

    @Test
    public void rejectedUploadDoesNotWritePetProfile() throws Exception {
        FakeSupabase supabase = new FakeSupabase();
        expectPhotoMissing(supabase);
        supabase.expect("POST", STORAGE + "/" + NEW_PHOTO, request -> response(request, 503, "{}"));

        PetProfileWriter.SaveFailure error = assertThrows(PetProfileWriter.SaveFailure.class,
                () -> save(supabase, null, false));

        assertEquals(PetRepository.Error.SERVER, error.error);
        supabase.assertFinished();
    }

    @Test
    public void lostReplacementResponseConfirmsNewPathBeforeDeletingOldPhoto() throws Exception {
        FakeSupabase supabase = new FakeSupabase();
        expectPhotoMissing(supabase);
        expectUploadSuccess(supabase);
        supabase.expect("PATCH", PETS, request -> {
            assertReplacement(request);
            throw new IOException("Profile save response lost");
        });
        supabase.expect("GET", PETS, request -> {
            assertEquals("eq." + PET_ID, request.url().queryParameter("id"));
            assertEquals("eq." + OWNER_ID, request.url().queryParameter("owner_id"));
            return response(request, 200, petRow(NEW_PHOTO));
        });
        expectDelete(supabase, OLD_PHOTO);

        PetProfile saved = save(supabase, OLD_PHOTO, true);

        assertEquals(NEW_PHOTO, saved.profileImagePath);
        supabase.assertFinished();
    }

    @Test
    public void conflictingReplacementDeletesOnlyTheNewUnreferencedUpload() throws Exception {
        FakeSupabase supabase = new FakeSupabase();
        expectPhotoMissing(supabase);
        expectUploadSuccess(supabase);
        supabase.expect("PATCH", PETS, request -> {
            assertReplacement(request);
            return response(request, 200, "[]");
        });
        supabase.expect("GET", PETS, request -> response(request, 200, petRow(OTHER_PHOTO)));
        expectDelete(supabase, NEW_PHOTO);

        PetProfileWriter.SaveFailure error = assertThrows(PetProfileWriter.SaveFailure.class,
                () -> save(supabase, OLD_PHOTO, true));

        assertEquals(PetRepository.Error.CONFLICT, error.error);
        supabase.assertFinished();
    }

    private PetProfile save(FakeSupabase supabase, String oldPath, boolean editing)
            throws PetProfileWriter.SaveFailure {
        Retrofit retrofit = new Retrofit.Builder()
                .baseUrl("https://petlog.test.invalid/")
                .client(new OkHttpClient.Builder().addInterceptor(supabase).build())
                .addConverterFactory(GsonConverterFactory.create())
                .build();
        PetProfileWriter writer = new PetProfileWriter(context, retrofit.create(PetApi.class),
                retrofit.create(PetPhotoApi.class), OWNER_ID, () -> OWNER_ID);
        return writer.save(profile(oldPath), editing, Uri.fromFile(source), PHOTO_ID, false);
    }

    private static PetProfile profile(String path) {
        return new PetProfile(PET_ID, "보리", "dog", "골든 리트리버", "2020-02-29",
                "large", new BigDecimal("24.80"), "2020-03-01", path);
    }

    private static String petRow(String path) {
        return "[" + new Gson().toJson(profile(path)) + "]";
    }

    private static void expectPhotoMissing(FakeSupabase supabase) {
        supabase.expect("POST", SIGN + "/" + NEW_PHOTO, request -> {
            assertEquals(300, json(request).get("expiresIn").getAsInt());
            return response(request, 404, "{}");
        });
    }

    private static void expectUploadSuccess(FakeSupabase supabase) {
        supabase.expect("POST", STORAGE + "/" + NEW_PHOTO, request -> response(request, 200, "{}"));
    }

    private static void assertReplacement(Request request) throws IOException {
        assertEquals("eq." + OLD_PHOTO, request.url().queryParameter("profile_image_path"));
        assertEquals(NEW_PHOTO, json(request).get("profile_image_path").getAsString());
    }

    private static void expectDelete(FakeSupabase supabase, String path) {
        supabase.expect("DELETE", STORAGE, request -> {
            JsonArray paths = json(request).getAsJsonArray("prefixes");
            assertEquals(1, paths.size());
            assertEquals(path, paths.get(0).getAsString());
            return response(request, 200, "[]");
        });
    }

    private static JsonObject json(Request request) throws IOException {
        Buffer buffer = new Buffer();
        RequestBody body = request.body();
        assertNotNull(body);
        body.writeTo(buffer);
        return JsonParser.parseString(buffer.readUtf8()).getAsJsonObject();
    }

    private static Response response(Request request, int status, String body) {
        return new Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                .code(status).message("Test response").body(ResponseBody.create(body, JSON)).build();
    }

    private interface Reply {
        Response respond(Request request) throws IOException;
    }

    private static final class FakeSupabase implements Interceptor {
        private final Queue<Reply> expected = new ArrayDeque<>();

        void expect(String method, String path, Reply reply) {
            expected.add(request -> {
                assertEquals(method, request.method());
                assertEquals(path, request.url().encodedPath());
                return reply.respond(request);
            });
        }

        @Override
        public Response intercept(Chain chain) throws IOException {
            Request request = chain.request();
            Reply next = expected.poll();
            assertNotNull("Unexpected request: " + request.method() + " " + request.url(), next);
            return next.respond(request);
        }

        void assertFinished() {
            assertTrue("Expected requests did not arrive", expected.isEmpty());
        }
    }
}

