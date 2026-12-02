package com.example.petlog.feature.walk.ui;

import com.google.gson.JsonElement;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.UUID;

final class WalkRouteLocalStore {
    private final Path root;

    WalkRouteLocalStore(File noBackupDirectory) {
        root = noBackupDirectory.toPath().resolve("walk-routes");
    }

    void save(UUID ownerId, UUID walkId, WalkRoute route) throws IOException {
        Path directory = Files.createDirectories(root.resolve(ownerId.toString()));
        Path destination = routeFile(ownerId, walkId);
        Path pending = Files.createTempFile(directory, walkId + "-", ".tmp");
        try {
            try (FileOutputStream output = new FileOutputStream(pending.toFile())) {
                output.write(route.toJson().toString().getBytes(StandardCharsets.UTF_8));
                output.getFD().sync();
            }
            // 기록이 완전히 저장된 뒤 같은 ID의 파일을 한 번에 교체한다.
            Files.move(pending, destination, StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(pending);
        }
    }

    WalkRoute load(UUID ownerId, UUID walkId) throws IOException {
        byte[] contents;
        try {
            contents = Files.readAllBytes(routeFile(ownerId, walkId));
        } catch (NoSuchFileException missing) {
            return WalkRoute.empty();
        }

        try {
            JsonElement json = JsonParser.parseString(new String(contents, StandardCharsets.UTF_8));
            if (json.isJsonArray()) {
                WalkRoute route = WalkRoute.fromJson(json.getAsJsonArray());
                if (json.getAsJsonArray().isEmpty() || !route.segments().isEmpty()) return route;
            }
        } catch (JsonParseException error) {
            throw new IOException("Invalid local walk route", error);
        }
        throw new IOException("Invalid local walk route");
    }

    void delete(UUID ownerId, UUID walkId) throws IOException {
        Files.deleteIfExists(routeFile(ownerId, walkId));
    }

    void deleteAccountRoutes(UUID ownerId) throws IOException {
        Path directory = root.resolve(ownerId.toString());
        try (DirectoryStream<Path> files = Files.newDirectoryStream(directory)) {
            for (Path file : files) {
                Files.deleteIfExists(file);
            }
        } catch (NoSuchFileException ignored) {
            return;
        }
        Files.deleteIfExists(directory);
    }

    private Path routeFile(UUID ownerId, UUID walkId) {
        return root.resolve(ownerId.toString()).resolve(walkId + ".json");
    }
}
