package com.example.petlog.feature.walk.ui;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import com.google.gson.annotations.SerializedName;

import java.io.Reader;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

final class WalkPlaceCatalog {
    private static final double EARTH_RADIUS_METERS = 6_371_008.8;
    private static final double SEARCH_RADIUS_METERS = 1_000;
    private static final double REFRESH_DISTANCE_METERS = 100;
    private static final int MAX_RESULTS = 10;

    enum Filter { HOSPITAL, STORE, FACILITY, PHARMACY, GROOMING, CAFE, LODGING }

    enum Type {
        @SerializedName("veterinary_hospital") HOSPITAL(Filter.HOSPITAL),
        @SerializedName("pet_supply_store") STORE(Filter.STORE),
        @SerializedName("dog_playground") PLAYGROUND(Filter.FACILITY),
        @SerializedName("pet_friendly_park") PARK(Filter.FACILITY),
        @SerializedName("animal_pharmacy") PHARMACY(Filter.PHARMACY),
        @SerializedName("pet_grooming") GROOMING(Filter.GROOMING),
        @SerializedName("pet_friendly_cafe") CAFE(Filter.CAFE),
        @SerializedName("pet_friendly_lodging") LODGING(Filter.LODGING);

        final Filter filter;

        Type(Filter filter) {
            this.filter = filter;
        }

        boolean showsAdmissionConditions() {
            return filter == Filter.FACILITY || this == CAFE || this == LODGING;
        }
    }

    static final class Place {
        Type type;
        String name;
        double latitude;
        double longitude;
        String address;
        String phone;
        String conditions;
        String dataAsOf;

        double distanceFrom(double latitude, double longitude) {
            return distanceMeters(latitude, longitude, this.latitude, this.longitude);
        }

        String mapSearchQuery() {
            String streetAddress = address == null ? "" : address.trim();
            return streetAddress.isEmpty() ? name.trim() : name.trim() + " " + streetAddress;
        }
    }

    private static final class NearbyPlace {
        final Place place;
        final double distanceMeters;

        NearbyPlace(Place place, double distanceMeters) {
            this.place = place;
            this.distanceMeters = distanceMeters;
        }
    }

    private static final class Asset {
        List<Place> places;
    }

    private final List<Place> places;

    private WalkPlaceCatalog(List<Place> places) {
        this.places = places;
    }

    static WalkPlaceCatalog read(Reader reader) {
        Asset asset = new Gson().fromJson(reader, Asset.class);
        if (asset == null || asset.places == null) {
            throw new JsonParseException("Missing walk places list");
        }
        return new WalkPlaceCatalog(asset.places);
    }

    List<Place> findNearby(Set<Filter> filters, double latitude, double longitude) {
        List<NearbyPlace> nearby = new ArrayList<>();
        for (Place place : places) {
            if (place == null || place.type == null || !filters.contains(place.type.filter)) continue;
            double distance = place.distanceFrom(latitude, longitude);
            if (distance <= SEARCH_RADIUS_METERS) nearby.add(new NearbyPlace(place, distance));
        }
        nearby.sort(Comparator.comparingDouble(place -> place.distanceMeters));

        List<Place> results = new ArrayList<>(MAX_RESULTS);
        List<Place> remaining = new ArrayList<>(MAX_RESULTS);
        Set<Filter> represented = EnumSet.noneOf(Filter.class);
        for (NearbyPlace candidate : nearby) {
            // 선택한 종류마다 가장 가까운 장소 한 곳을 먼저 확보한다.
            if (represented.add(candidate.place.type.filter)) {
                results.add(candidate.place);
                if (results.size() == MAX_RESULTS) return results;
            } else if (remaining.size() < MAX_RESULTS) {
                remaining.add(candidate.place);
            }
        }
        results.addAll(remaining.subList(0, Math.min(remaining.size(), MAX_RESULTS - results.size())));
        return results;
    }

    static boolean shouldRefresh(double previousLat, double previousLon, double lat, double lon) {
        return distanceMeters(previousLat, previousLon, lat, lon) >= REFRESH_DISTANCE_METERS;
    }

    // 두 좌표 사이의 거리를 미터로 계산해 검색 반경과 갱신 기준에 함께 사용한다.
    private static double distanceMeters(double fromLat, double fromLon, double toLat, double toLon) {
        double latSine = Math.sin(Math.toRadians(toLat - fromLat) / 2);
        double lonSine = Math.sin(Math.toRadians(toLon - fromLon) / 2);
        double a = latSine * latSine + Math.cos(Math.toRadians(fromLat))
                * Math.cos(Math.toRadians(toLat)) * lonSine * lonSine;
        return 2 * EARTH_RADIUS_METERS * Math.asin(Math.min(1, Math.sqrt(a)));
    }
}
