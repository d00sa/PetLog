package com.example.petlog.feature.pet.ui;

import android.content.Context;

import androidx.annotation.Nullable;

import com.example.petlog.R;

import java.util.Arrays;
import java.util.Locale;

public final class PetCatalog {
    enum Species {
        DOG("dog", R.string.pet_species_dog), CAT("cat", R.string.pet_species_cat);

        final String key;
        final int label;

        Species(String key, int label) {
            this.key = key;
            this.label = label;
        }

        @Nullable
        static Species fromValue(String value) {
            if (value == null) return null;
            switch (value.trim().toLowerCase(Locale.ROOT)) {
                case "dog":
                case "개":
                case "강아지":
                case "반려견":
                    return DOG;
                case "cat":
                case "고양이":
                case "반려묘":
                    return CAT;
                default:
                    return null;
            }
        }
    }

    enum Size {
        SMALL("small", R.string.pet_size_small, R.array.pet_dog_small, R.array.pet_cat_small, 50),
        MEDIUM("medium", R.string.pet_size_medium, R.array.pet_dog_medium, R.array.pet_cat_medium, 75),
        LARGE("large", R.string.pet_size_large, R.array.pet_dog_large, R.array.pet_cat_large, 90);

        final String key;
        final int label;
        private final int dogBreeds;
        private final int catBreeds;
        final int defaultDogStrideCm;

        Size(String key, int label, int dogBreeds, int catBreeds, int defaultDogStrideCm) {
            this.key = key;
            this.label = label;
            this.dogBreeds = dogBreeds;
            this.catBreeds = catBreeds;
            this.defaultDogStrideCm = defaultDogStrideCm;
        }

        String[] breeds(Context context, Species species) {
            return context.getResources().getStringArray(species == Species.DOG ? dogBreeds : catBreeds);
        }
    }

    @Nullable
    static Size sizeFor(Context context, String storedSize, String speciesValue, String breed) {
        Species species = Species.fromValue(speciesValue);
        for (Size size : Size.values()) {
            if (size.key.equals(storedSize)) return size;
        }
        if (species != null && breed != null) {
            for (Size size : Size.values()) {
                if (Arrays.asList(size.breeds(context, species)).contains(breed.trim())) return size;
            }
        }
        return null;
    }

    @Nullable
    public static Integer defaultDogStrideCm(
            Context context, String storedSize, String speciesValue, String breed) {
        if (Species.fromValue(speciesValue) != Species.DOG) return null;
        Size size = sizeFor(context, storedSize, speciesValue, breed);
        return size == null ? null : size.defaultDogStrideCm;
    }

    private PetCatalog() {}
}
