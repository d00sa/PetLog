package com.example.petlog.feature.walk.ui;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class WalkAvatarUrlTest {
    @Test
    public void prefersAvatarUrlWhenBothArePresent() {
        JsonObject user = parse("{\"user_metadata\":{"
                + "\"avatar_url\":\"https://example.test/avatar.png\","
                + "\"picture\":\"https://example.test/picture.png\"}}");

        assertEquals("https://example.test/avatar.png", WalkRepository.readCurrentUserAvatarUrl(user));
    }

    @Test
    public void fallsBackToPictureWhenAvatarIsMissingOrInvalid() {
        assertEquals("https://example.test/picture.png", WalkRepository.readCurrentUserAvatarUrl(
                parse("{\"user_metadata\":{\"picture\":\"https://example.test/picture.png\"}}")));
        assertEquals("https://example.test/picture.png", WalkRepository.readCurrentUserAvatarUrl(
                parse("{\"user_metadata\":{\"avatar_url\":\"http://example.test/avatar.png\","
                        + "\"picture\":\"https://example.test/picture.png\"}}")));
    }

    @Test
    public void keepsDefaultMarkerWhenNoUsablePhotoUrlExists() {
        assertNull(WalkRepository.readCurrentUserAvatarUrl(parse("{}")));
        assertNull(WalkRepository.readCurrentUserAvatarUrl(parse("{\"user_metadata\":{"
                + "\"avatar_url\":null,\"picture\":\"https://\"}}")));
    }

    private JsonObject parse(String json) {
        return JsonParser.parseString(json).getAsJsonObject();
    }
}
