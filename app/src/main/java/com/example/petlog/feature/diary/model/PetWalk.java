package com.example.petlog.feature.diary.model;

/** 하루 동안 한 반려견이 걸은 합계. 반려견별로 나눠 보여줄 때 쓴다. */
public final class PetWalk {

    private final String petId;
    private final String petName;
    private final double km;
    private final int minutes;
    private final int count;

    public PetWalk(String petId, String petName, double km, int minutes, int count) {
        this.petId = petId;
        this.petName = petName == null ? "" : petName;
        this.km = km;
        this.minutes = minutes;
        this.count = count;
    }

    public String getPetId() { return petId; }

    public String getPetName() { return petName; }

    public double getKm() { return km; }

    public int getMinutes() { return minutes; }

    public int getCount() { return count; }
}
