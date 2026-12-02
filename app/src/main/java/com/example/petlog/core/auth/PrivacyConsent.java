package com.example.petlog.core.auth;

import android.content.Context;
import android.content.SharedPreferences;

/** 이 기기에서 현재 개인정보 수집·이용 안내에 동의했는지 관리합니다. */
public final class PrivacyConsent {
    private static final String PREFERENCES = "privacy_consent";
    private static final String VERSION = "notice_version";
    private static final String WALK_LOCATION = "walk_location";
    private static final int CURRENT_VERSION = 2;

    private PrivacyConsent() {}

    public static boolean isAccepted(Context context) {
        return preferences(context).getInt(VERSION, 0) == CURRENT_VERSION;
    }

    public static void accept(Context context) {
        preferences(context).edit().putInt(VERSION, CURRENT_VERSION).apply();
    }

    public static void clear(Context context) {
        preferences(context).edit().remove(VERSION).remove(WALK_LOCATION).apply();
    }

    public static boolean hasWalkLocationChoice(Context context) {
        return preferences(context).contains(WALK_LOCATION);
    }

    public static boolean allowsWalkLocation(Context context) {
        return preferences(context).getBoolean(WALK_LOCATION, false);
    }

    public static void setWalkLocationChoice(Context context, boolean accepted) {
        preferences(context).edit().putBoolean(WALK_LOCATION, accepted).apply();
    }

    private static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE);
    }
}
