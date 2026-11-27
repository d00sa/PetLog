package com.example.petlog.feature.walk.ui;

import android.os.Bundle;

import androidx.annotation.Nullable;

/** 산책 시작 시 반려견 한 마리의 보폭과 몸무게를 확정한다. */
public final class WalkPetMeasurements {
    public enum StrideSource { PROFILE, SIZE_DEFAULT, UNAVAILABLE }

    @Nullable public final Integer strideCm;
    @Nullable public final Double weightKg;
    public final StrideSource strideSource;

    private WalkPetMeasurements(
            @Nullable Integer strideCm, @Nullable Double weightKg, StrideSource strideSource) {
        this.strideCm = strideCm;
        this.weightKg = weightKg;
        this.strideSource = strideSource;
    }

    static WalkPetMeasurements resolve(
            @Nullable Integer profileStrideCm, @Nullable Integer sizeStrideCm,
            @Nullable Double weightKg) {
        Double validWeight = weightKg != null && Double.isFinite(weightKg) && weightKg > 0
                ? weightKg : null;
        if (profileStrideCm != null && profileStrideCm > 0) {
            return new WalkPetMeasurements(profileStrideCm, validWeight, StrideSource.PROFILE);
        }
        // 견종별 측정 자료가 확보되기 전에는 크기별 기본 보폭으로 넘어간다.
        if (sizeStrideCm != null && sizeStrideCm > 0) {
            return new WalkPetMeasurements(sizeStrideCm, validWeight, StrideSource.SIZE_DEFAULT);
        }
        return new WalkPetMeasurements(null, validWeight, StrideSource.UNAVAILABLE);
    }

    Bundle toBundle() {
        Bundle values = new Bundle();
        if (strideCm != null) values.putInt("stride_cm", strideCm);
        if (weightKg != null) values.putDouble("weight_kg", weightKg);
        values.putBoolean("profile_stride", strideSource == StrideSource.PROFILE);
        return values;
    }

    public static WalkPetMeasurements fromBundle(@Nullable Bundle values) {
        if (values == null) return resolve(null, null, null);
        int stride = values.getInt("stride_cm");
        double weight = values.getDouble("weight_kg");
        return values.getBoolean("profile_stride")
                ? resolve(stride, null, weight)
                : resolve(null, stride, weight);
    }
}
