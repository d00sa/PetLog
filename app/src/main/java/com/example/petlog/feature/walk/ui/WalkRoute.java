package com.example.petlog.feature.walk.ui;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.naver.maps.geometry.LatLng;

import java.util.ArrayList;
import java.util.List;

// 지도 보간을 적용하기 전의 실제 좌표를 구간별로 보관한다.
public final class WalkRoute {
    private static final WalkRoute EMPTY = new WalkRoute(List.of());
    private final List<List<LatLng>> segments;

    private WalkRoute(List<List<LatLng>> segments) {
        this.segments = List.copyOf(segments);
    }

    static WalkRoute empty() {
        return EMPTY;
    }

    public List<List<LatLng>> segments() {
        return segments;
    }

    WalkRoute append(LatLng point, boolean startsNewSegment) {
        List<List<LatLng>> updated = new ArrayList<>(segments);
        if (updated.isEmpty() || startsNewSegment) {
            updated.add(List.of(point));
        } else {
            int lastIndex = updated.size() - 1;
            List<LatLng> activeSegment = new ArrayList<>(updated.get(lastIndex));
            activeSegment.add(point);
            updated.set(lastIndex, List.copyOf(activeSegment));
        }
        return new WalkRoute(updated);
    }

    JsonArray toJson() {
        JsonArray route = new JsonArray();
        for (int index = 0; index < segments.size(); index++) {
            for (LatLng coordinates : segments.get(index)) {
                JsonObject point = new JsonObject();
                point.addProperty("latitude", coordinates.latitude);
                point.addProperty("longitude", coordinates.longitude);
                point.addProperty("segment_index", index);
                route.add(point);
            }
        }
        return route;
    }

    static WalkRoute fromJson(JsonArray route) {
        if (route == null || route.size() == 0) return empty();

        List<List<LatLng>> segments = new ArrayList<>();
        List<LatLng> currentSegment = new ArrayList<>();
        int currentIndex = 0;
        try {
            for (JsonElement element : route) {
                if (!element.isJsonObject()) return empty();

                JsonObject point = element.getAsJsonObject();
                JsonElement latitude = point.get("latitude");
                JsonElement longitude = point.get("longitude");
                if (!isNumber(latitude) || !isNumber(longitude)) return empty();

                double lat = latitude.getAsDouble();
                double lng = longitude.getAsDouble();
                // 잘못된 좌표를 건너뛰어 양쪽 구간을 연결하지 않도록 한다.
                if (!Double.isFinite(lat) || !Double.isFinite(lng)
                        || lat < -90 || lat > 90 || lng < -180 || lng > 180) {
                    return empty();
                }

                // 구간 번호 없이 저장한 기존 기록은 처음부터 끝까지 같은 구간이다.
                JsonElement index = point.get("segment_index");
                if (index != null && !index.isJsonNull()) {
                    if (!isNumber(index)) return empty();
                    int nextIndex = index.getAsBigDecimal().intValueExact();
                    if (nextIndex < 0) return empty();
                    if (nextIndex != currentIndex && !currentSegment.isEmpty()) {
                        segments.add(List.copyOf(currentSegment));
                        currentSegment.clear();
                    }
                    currentIndex = nextIndex;
                }
                currentSegment.add(new LatLng(lat, lng));
            }
        } catch (NumberFormatException | ArithmeticException error) {
            return empty();
        }
        segments.add(List.copyOf(currentSegment));
        return new WalkRoute(segments);
    }

    private static boolean isNumber(JsonElement value) {
        return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber();
    }
}
