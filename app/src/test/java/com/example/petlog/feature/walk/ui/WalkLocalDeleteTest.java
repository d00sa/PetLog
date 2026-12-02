package com.example.petlog.feature.walk.ui;

import com.example.petlog.feature.walk.ui.data.WalkApi;
import com.naver.maps.geometry.LatLng;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Protocol;
import okhttp3.Response;
import okhttp3.ResponseBody;
import retrofit2.Retrofit;
import retrofit2.converter.gson.GsonConverterFactory;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

public class WalkLocalDeleteTest {
    @Rule public TemporaryFolder files = new TemporaryFolder();

    private final UUID owner = UUID.randomUUID();
    private final UUID walk = UUID.randomUUID();
    private final WalkRoute route = WalkRoute.empty().append(new LatLng(37.5, 127), false);

    @Test
    public void removesOnlyTheConfirmedWalkAndAccount() throws IOException {
        UUID otherOwner = UUID.randomUUID();
        UUID otherWalk = UUID.randomUUID();
        WalkRouteLocalStore store = new WalkRouteLocalStore(files.getRoot());
        store.save(owner, walk, route);
        store.save(otherOwner, walk, route);
        store.save(owner, otherWalk, route);
        WalkApi api = deleteResponse(200, receipt(walk), () -> {
            assertTrue(Files.exists(routeFile(owner, walk)));
        });

        assertEquals(WalkRepository.DeleteResult.DELETED,
                WalkRepository.deleteWalk(store, owner, walk, api));

        assertFalse(Files.exists(routeFile(owner, walk)));
        assertEquals(route.segments(), store.load(owner, otherWalk).segments());
        assertEquals(route.segments(), store.load(otherOwner, walk).segments());
    }

    @Test
    public void keepsTheFileWhenDeletionWasRejectedOrNotConfirmed() throws IOException {
        WalkRouteLocalStore store = new WalkRouteLocalStore(files.getRoot());
        store.save(owner, walk, route);

        assertEquals(WalkRepository.DeleteResult.SERVER_REJECTED,
                WalkRepository.deleteWalk(store, owner, walk, deleteResponse(403, "{}", () -> {})));
        assertEquals(WalkRepository.DeleteResult.UNCONFIRMED,
                WalkRepository.deleteWalk(store, owner, walk, deleteResponse(200, "[]", () -> {})));
        assertEquals(WalkRepository.DeleteResult.UNCONFIRMED,
                WalkRepository.deleteWalk(store, owner, walk,
                        deleteResponse(200, receipt(UUID.randomUUID()), () -> {})));
        assertThrows(IOException.class, () -> WalkRepository.deleteWalk(store, owner, walk,
                api(new OkHttpClient.Builder().addInterceptor(chain -> {
                    throw new IOException("Response lost");
                }).build())));

        assertEquals(route.segments(), store.load(owner, walk).segments());
    }

    @Test
    public void acceptsMissingFileButDistinguishesFailedLocalCleanup() throws IOException {
        WalkRouteLocalStore store = new WalkRouteLocalStore(files.getRoot());
        WalkApi confirmed = deleteResponse(200, receipt(walk), () -> {});
        assertEquals(WalkRepository.DeleteResult.DELETED,
                WalkRepository.deleteWalk(store, owner, walk, confirmed));

        Path directory = Files.createDirectories(routeFile(owner, walk));
        Path child = Files.createFile(directory.resolve("other"));
        assertEquals(WalkRepository.DeleteResult.LOCAL_CLEANUP_FAILED,
                WalkRepository.deleteWalk(store, owner, walk, confirmed));
        assertTrue(Files.exists(child));
    }

    private WalkApi deleteResponse(int status, String body, Runnable beforeResponse) {
        return api(new OkHttpClient.Builder().addInterceptor(chain -> {
            assertEquals("DELETE", chain.request().method());
            assertEquals("eq." + walk, chain.request().url().queryParameter("id"));
            assertEquals("return=representation", chain.request().header("Prefer"));
            beforeResponse.run();
            return new Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                    .code(status).message("Test")
                    .body(ResponseBody.create(body, MediaType.get("application/json"))).build();
        }).build());
    }

    private Path routeFile(UUID user, UUID id) {
        return files.getRoot().toPath().resolve("walk-routes").resolve(user.toString())
                .resolve(id + ".json");
    }

    private static String receipt(UUID id) {
        return "[{\"id\":\"" + id + "\"}]";
    }

    private static WalkApi api(OkHttpClient client) {
        return new Retrofit.Builder().baseUrl("https://example.test/").client(client)
                .addConverterFactory(GsonConverterFactory.create()).build().create(WalkApi.class);
    }
}
