package com.example.petlog.feature.walk.ui;

import androidx.annotation.Nullable;

/** 반려견 한 마리의 산책 추정값. */
public final class WalkPetEstimate {
    // 평지 이동에 대한 앱의 초기 순에너지 추정 계수, 단위는 kcal/(kg·km).
    private static final double KCAL_PER_KG_KM = 0.63;

    @Nullable public final Long steps;
    @Nullable public final Double caloriesKcal;

    WalkPetEstimate(@Nullable Long steps, @Nullable Double caloriesKcal) {
        this.steps = steps;
        this.caloriesKcal = caloriesKcal;
    }

    static WalkPetEstimate fromDistance(double distanceMeters,
                                        @Nullable Integer strideCm, @Nullable Double weightKg) {
        if (!Double.isFinite(distanceMeters) || distanceMeters < 0) {
            return new WalkPetEstimate(null, null);
        }

        // 같은 앞발의 보폭 한 번에 양쪽 앞발이 각각 한 번씩 닿는다고 본다.
        Long steps = strideCm != null && strideCm > 0
                ? Math.round((distanceMeters * 100 / strideCm) * 2) : null;
        // 최종값은 원래 단위로 보관하고, 소수점 한 자리는 화면에서만 적용한다.
        Double calories = weightKg != null && Double.isFinite(weightKg) && weightKg > 0
                ? (distanceMeters / 1000.0) * weightKg * KCAL_PER_KG_KM : null;
        return new WalkPetEstimate(steps, calories);
    }
}
