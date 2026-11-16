package com.example.petlog.feature.pet.data;

import com.google.gson.annotations.SerializedName;

import java.math.BigDecimal;

public final class PetProfile {
    public final String id;
    public final String name;
    public final String species;
    public final String breed;
    @SerializedName("birth_date")
    public final String birthDate;
    @SerializedName("breed_size")
    public final String breedSize;
    @SerializedName("weight_kg")
    public final BigDecimal weightKg;
    @SerializedName("adoption_date")
    public final String adoptionDate;

    public PetProfile(String id, String name, String species, String breed, String birthDate,
                      String breedSize, BigDecimal weightKg, String adoptionDate) {
        this.id = id;
        this.name = name;
        this.species = species;
        this.breed = breed;
        this.birthDate = birthDate;
        this.breedSize = breedSize;
        this.weightKg = weightKg;
        this.adoptionDate = adoptionDate;
    }
}
