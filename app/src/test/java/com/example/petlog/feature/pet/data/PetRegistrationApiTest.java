package com.example.petlog.feature.pet.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import org.junit.Test;

import java.io.IOException;
import java.math.BigDecimal;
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

    @Test
    public void registrationSendsOwnerAndAllProfileFields() throws IOException {
        PetProfile profile = new PetProfile(DOG_ID, "보리", "dog", "골든 리트리버",
                "2020-02-29", "large", new BigDecimal("24.80"), "2020-03-01");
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
        assertEquals("2020-02-29", body.get("birth_date").getAsString());
        assertEquals("2020-03-01", body.get("adoption_date").getAsString());
    }

    @Test
    public void ownerLookupReadsMultipleRegisteredProfiles() throws IOException {
        String profiles = "["
                + "{\"id\":\"" + DOG_ID + "\",\"name\":\"보리\",\"species\":\"dog\","
                + "\"breed_size\":\"large\",\"weight_kg\":24.8,\"adoption_date\":\"2020-03-01\"},"
                + "{\"id\":\"" + CAT_ID + "\",\"name\":\"라떼\",\"species\":\"cat\","
                + "\"breed_size\":\"small\",\"weight_kg\":3.2,\"adoption_date\":\"2021-04-15\"}]";

        OkHttpClient client = new OkHttpClient.Builder().addInterceptor(chain -> {
            Request request = chain.request();
            assertEquals("GET", request.method());
            assertEquals("/rest/v1/pets", request.url().encodedPath());
            assertEquals("eq." + OWNER_ID, request.url().queryParameter("owner_id"));
            assertEquals("created_at.asc,id.asc", request.url().queryParameter("order"));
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
        assertEquals(CAT_ID, rows.get(1).id);
        assertEquals("라떼", rows.get(1).name);
        assertEquals("cat", rows.get(1).species);
        assertEquals("small", rows.get(1).breedSize);
        assertEquals(new BigDecimal("3.2"), rows.get(1).weightKg);
        assertEquals("2021-04-15", rows.get(1).adoptionDate);
    }

    private static PetApi api(OkHttpClient client) {
        return new Retrofit.Builder()
                .baseUrl("https://example.supabase.co/")
                .client(client)
                .addConverterFactory(GsonConverterFactory.create())
                .build()
                .create(PetApi.class);
    }
}
