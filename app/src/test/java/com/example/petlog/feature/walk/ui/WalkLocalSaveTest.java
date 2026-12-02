package com.example.petlog.feature.walk.ui;

import com.example.petlog.feature.walk.ui.data.WalkApi;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.naver.maps.geometry.LatLng;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Protocol;
import okhttp3.Response;
import okhttp3.ResponseBody;
import okio.Buffer;
import retrofit2.Retrofit;
import retrofit2.converter.gson.GsonConverterFactory;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

public class WalkLocalSaveTest {
    @Rule public TemporaryFolder files = new TemporaryFolder();

    private final UUID owner = UUID.randomUUID();
    private final UUID otherOwner = UUID.randomUUID();
    private final WalkRecord record = new WalkRecord(1_000L, 5_000L, 3_000L, 12.5,
            WalkRoute.empty().append(new LatLng(37.5, 127), false)
                    .append(new LatLng(37.6, 127.1), true),
            List.of("pet"), Map.of("pet", WalkPetEstimate.fromDistance(12.5, 50, 10.0)));

    @Test
    public void writesBothSegmentsBeforeSendingOnlySummaryAndRetriesWithSameId() throws IOException {
        WalkRouteLocalStore store = new WalkRouteLocalStore(files.getRoot());
        List<JsonObject> payloads = new ArrayList<>();
        WalkApi api = api(new OkHttpClient.Builder().addInterceptor(chain -> {
            assertEquals(record.getRoute().toJson(), JsonParser.parseString(new String(
                    Files.readAllBytes(savedRoute(owner)), StandardCharsets.UTF_8)));
            assertFalse(Files.exists(savedRoute(otherOwner)));
            assertEquals("/rest/v1/rpc/save_walk_with_pets_v2", chain.request().url().encodedPath());
            Buffer buffer = new Buffer();
            chain.request().body().writeTo(buffer);
            payloads.add(JsonParser.parseString(buffer.readUtf8()).getAsJsonObject());
            if (payloads.size() == 1) throw new IOException("Response was lost");
            return new Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                    .code(200).message("OK")
                    .body(ResponseBody.create("\"" + record.getId() + "\"",
                            MediaType.get("application/json"))).build();
        }).build());

        assertThrows(IOException.class, () -> WalkRepository.saveWalk(store, owner, record, api));
        assertTrue(Files.exists(savedRoute(owner)));
        assertTrue(WalkRepository.saveWalk(store, owner, record, api));

        assertEquals(2, payloads.size());
        assertEquals(payloads.get(0), payloads.get(1));
        JsonObject payload = payloads.get(1);
        assertEquals(record.getId(), payload.get("p_walk_id").getAsString());
        assertTrue(payload.getAsJsonArray("p_route").isEmpty());
        assertEquals(record.getElapsedMillis(), payload.get("p_elapsed_ms").getAsLong());
        assertEquals(record.getDistanceMeters(), payload.get("p_distance_m").getAsDouble(), 0.0);
        JsonObject pet = payload.getAsJsonArray("p_participants").get(0).getAsJsonObject();
        assertEquals("pet", pet.get("pet_id").getAsString());
        assertTrue(pet.get("est_steps").isJsonPrimitive());
        assertTrue(pet.get("est_kcal").isJsonPrimitive());
    }

    @Test
    public void doesNotSendRpcWhenLocalWriteFails() throws IOException {
        WalkRouteLocalStore store = new WalkRouteLocalStore(files.newFile("not-a-directory"));
        AtomicInteger calls = new AtomicInteger();
        WalkApi api = api(new OkHttpClient.Builder().addInterceptor(chain -> {
            calls.incrementAndGet();
            throw new IOException("Unexpected server request");
        }).build());

        assertThrows(IOException.class, () -> WalkRepository.saveWalk(store, owner, record, api));
        assertEquals(0, calls.get());
    }

    @Test
    public void reloadsSavedSegmentsForTheSameAccountAndWalkOnly() throws IOException {
        UUID walkId = UUID.fromString(record.getId());
        new WalkRouteLocalStore(files.getRoot()).save(owner, walkId, record.getRoute());

        WalkRouteLocalStore reopened = new WalkRouteLocalStore(files.getRoot());
        assertEquals(record.getRoute().segments(), reopened.load(owner, walkId).segments());
        assertTrue(reopened.load(otherOwner, walkId).segments().isEmpty());
        assertTrue(reopened.load(owner, UUID.randomUUID()).segments().isEmpty());
    }

    @Test
    public void distinguishesAnUnreadableRouteFromAMissingFile() throws IOException {
        UUID walkId = UUID.fromString(record.getId());
        WalkRouteLocalStore store = new WalkRouteLocalStore(files.getRoot());
        store.save(owner, walkId, record.getRoute());
        Files.write(savedRoute(owner), "[{\"latitude\":91,\"longitude\":127}]"
                .getBytes(StandardCharsets.UTF_8));

        assertThrows(IOException.class, () -> store.load(owner, walkId));
        assertTrue(store.load(otherOwner, walkId).segments().isEmpty());
    }

    @Test
    public void detailRequestDoesNotSelectServerRoute() {
        String columns = api(new OkHttpClient()).getWalkDetails("eq." + record.getId())
                .request().url().queryParameter("select");

        assertFalse(columns.contains("route"));
        assertTrue(columns.contains("est_steps,est_kcal"));
    }

    private Path savedRoute(UUID user) {
        return files.getRoot().toPath().resolve("walk-routes").resolve(user.toString())
                .resolve(record.getId() + ".json");
    }

    private static WalkApi api(OkHttpClient client) {
        return new Retrofit.Builder().baseUrl("https://example.test/").client(client)
                .addConverterFactory(GsonConverterFactory.create()).build().create(WalkApi.class);
    }
}
