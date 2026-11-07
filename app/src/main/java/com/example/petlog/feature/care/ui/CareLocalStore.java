package com.example.petlog.feature.care.ui;

import android.util.AtomicFile;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.google.gson.TypeAdapter;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonWriter;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;

/** 실제 DB 연결 전 사용하는 케어 전용 기기 저장소입니다. */
final class CareLocalStore {
    static final class State {
        int version = 1;
        int selectedPet;
        List<CarePreviewViewModel.Pet> pets = new ArrayList<>();
    }

    private final AtomicFile file;
    private final Gson gson = new GsonBuilder()
            .registerTypeAdapter(LocalDate.class, new TypeAdapter<LocalDate>() {
                @Override
                public void write(JsonWriter writer, LocalDate date) throws IOException {
                    writer.value(date.toString());
                }

                @Override
                public LocalDate read(JsonReader reader) throws IOException {
                    try {
                        return LocalDate.parse(reader.nextString());
                    } catch (DateTimeParseException error) {
                        throw new IOException("Invalid care date", error);
                    }
                }
            }).create();

    CareLocalStore(File file) {
        this.file = new AtomicFile(file);
    }

    State load() throws IOException {
        try {
            return decode(new String(file.readFully(), StandardCharsets.UTF_8));
        } catch (FileNotFoundException missing) {
            return null;
        }
    }

    String encode(State state) {
        return gson.toJson(state);
    }

    State decode(String json) throws IOException {
        try {
            State state = gson.fromJson(json, State.class);
            if (state == null || state.version != 1 || state.pets == null
                    || state.pets.isEmpty() || state.selectedPet < 0
                    || state.selectedPet >= state.pets.size()) {
                throw new IOException("Invalid care storage");
            }
            for (CarePreviewViewModel.Pet pet : state.pets) {
                if (pet == null || pet.name == null || pet.routines == null || pet.schedules == null) {
                    throw new IOException("Invalid pet care storage");
                }
                for (CarePreviewViewModel.Routine routine : pet.routines) {
                    if (routine == null || routine.title == null || routine.note == null
                            || routine.category == null || routine.period == null
                            || routine.target < 1 || routine.target > 99
                            || !routine.hasValidChecks()) {
                        throw new IOException("Invalid care routine storage");
                    }
                }
                for (CarePreviewViewModel.Schedule schedule : pet.schedules) {
                    if (schedule == null || schedule.title == null || schedule.note == null
                            || schedule.category == null || schedule.date == null) {
                        throw new IOException("Invalid care schedule storage");
                    }
                }
            }
            return state;
        } catch (JsonParseException | IllegalStateException error) {
            throw new IOException("Cannot read care storage", error);
        }
    }

    void save(State state) throws IOException {
        byte[] data = encode(state).getBytes(StandardCharsets.UTF_8);
        FileOutputStream output = file.startWrite();
        try {
            output.write(data);
            file.finishWrite(output);
        } catch (IOException error) {
            file.failWrite(output);
            throw error;
        }
    }
}
