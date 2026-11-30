package com.example.petlog.feature.walk.ui;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class WalkPetPhotoPathTest {
    @Test
    public void keepsTheStoragePathForTheCorrespondingPet() {
        List<WalkRepository.PetChoice> pets = WalkRepository.petChoices(List.of(
                pet("{\"id\":\"a\",\"name\":\"콩이\",\"profile_image_path\":\"owner/a/photo.webp\"}"),
                pet("{\"id\":\"b\",\"name\":\"보리\",\"profile_image_path\":\"owner/b/photo.webp\"}")));

        assertEquals("a", pets.get(0).id);
        assertEquals("owner/a/photo.webp", pets.get(0).photoPath);
        assertEquals("b", pets.get(1).id);
        assertEquals("owner/b/photo.webp", pets.get(1).photoPath);
    }

    @Test
    public void treatsMissingNullBlankAndNonStringValuesAsNoPhoto() {
        List<WalkRepository.PetChoice> pets = WalkRepository.petChoices(List.of(
                pet("{\"id\":\"a\",\"name\":\"콩이\"}"),
                pet("{\"id\":\"b\",\"name\":\"보리\",\"profile_image_path\":null}"),
                pet("{\"id\":\"c\",\"name\":\"두부\",\"profile_image_path\":\" \"}"),
                pet("{\"id\":\"d\",\"name\":\"구름\",\"profile_image_path\":10}")));

        assertEquals(4, pets.size());
        for (WalkRepository.PetChoice pet : pets) assertNull(pet.photoPath);
    }

    private JsonObject pet(String json) {
        return JsonParser.parseString(json).getAsJsonObject();
    }
}
