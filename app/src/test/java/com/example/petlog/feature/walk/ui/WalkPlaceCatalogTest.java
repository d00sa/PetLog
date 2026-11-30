package com.example.petlog.feature.walk.ui;

import org.junit.Test;

import java.io.StringReader;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class WalkPlaceCatalogTest {
    @Test
    public void searchesOneCategoryAndLimitsResultsToTenClosestPlaces() {
        StringBuilder json = new StringBuilder("{\"places\":[");
        for (int i = 11; i >= 1; i--) {
            json.append(place("veterinary_hospital", "병원 " + i, i * 0.0005)).append(',');
        }
        json.append(place("veterinary_hospital", "1km 밖 병원", 0.01)).append(',');
        json.append(place("pet_supply_store", "가장 가까운 용품점", 0.0001)).append("]}");

        WalkPlaceCatalog catalog = WalkPlaceCatalog.read(new StringReader(json.toString()));
        List<WalkPlaceCatalog.Place> nearby = catalog.findNearby(
                EnumSet.of(WalkPlaceCatalog.Filter.HOSPITAL), 0, 0);

        assertEquals(10, nearby.size());
        assertEquals("병원 1", nearby.get(0).name);
        assertEquals("병원 10", nearby.get(9).name);
    }

    @Test
    public void facilityFilterIncludesPlaygroundsAndParksWithinRadius() {
        String json = "{\"places\":[" + place("dog_playground", "놀이터", 0.00899) + ","
                + place("pet_friendly_park", "동반 공원", 0.008) + ","
                + place("pet_friendly_park", "1km 밖 공원", 0.00901) + "]}";
        WalkPlaceCatalog catalog = WalkPlaceCatalog.read(new StringReader(json));

        List<WalkPlaceCatalog.Place> nearby = catalog.findNearby(
                EnumSet.of(WalkPlaceCatalog.Filter.FACILITY), 0, 0);

        assertEquals(2, nearby.size());
        assertEquals("동반 공원", nearby.get(0).name);
        assertEquals("놀이터", nearby.get(1).name);
        assertTrue(catalog.findNearby(EnumSet.of(WalkPlaceCatalog.Filter.STORE), 0, 0).isEmpty());
    }

    @Test
    public void refreshesOnlyAtOrBeyondOneHundredMeters() {
        assertFalse(WalkPlaceCatalog.shouldRefresh(0, 0, 0, 0.000899));
        assertTrue(WalkPlaceCatalog.shouldRefresh(0, 0, 0, 0.0009));
    }

    @Test
    public void nearbyPlaceRetainsDetailsFromTheCatalog() {
        String json = "{\"places\":[{\"type\":\"pet_friendly_park\",\"name\":\"공원\","
                + "\"latitude\":37.55,\"longitude\":126.9,\"address\":\"공원로 1\","
                + "\"phone\":\"02-123-4567\",\"conditions\":\"목줄 착용\",\"dataAsOf\":\"2025-03-24\"}]}";
        WalkPlaceCatalog catalog = WalkPlaceCatalog.read(new StringReader(json));
        WalkPlaceCatalog.Place park = catalog.findNearby(
                EnumSet.of(WalkPlaceCatalog.Filter.FACILITY), 37.55, 126.9).get(0);

        assertEquals("공원로 1", park.address);
        assertEquals("02-123-4567", park.phone);
        assertEquals("목줄 착용", park.conditions);
        assertEquals("2025-03-24", park.dataAsOf);
        assertEquals(88, Math.round(park.distanceFrom(37.55, 126.901)));
    }

    @Test
    public void mapSearchUsesAddressToDistinguishPlacesWithTheSameName() {
        WalkPlaceCatalog.Place place = new WalkPlaceCatalog.Place();
        place.name = " 동물사랑동물병원 ";
        place.address = " 서울특별시 마포구 월드컵로 73 ";
        assertEquals("동물사랑동물병원 서울특별시 마포구 월드컵로 73", place.mapSearchQuery());
        place.address = " ";
        assertEquals("동물사랑동물병원", place.mapSearchQuery());
    }

    @Test
    public void eachAddedFilterReturnsOnlyItsOwnPlaceType() {
        String json = "{\"places\":[" + place("animal_pharmacy", "약국", 0.0001) + ","
                + place("pet_grooming", "미용실", 0.0002) + ","
                + place("pet_friendly_cafe", "카페", 0.0003) + ","
                + place("pet_friendly_lodging", "숙소", 0.0004) + "]}";
        WalkPlaceCatalog catalog = WalkPlaceCatalog.read(new StringReader(json));
        Map<WalkPlaceCatalog.Filter, String> expectedNames = Map.of(
                WalkPlaceCatalog.Filter.PHARMACY, "약국", WalkPlaceCatalog.Filter.GROOMING, "미용실",
                WalkPlaceCatalog.Filter.CAFE, "카페", WalkPlaceCatalog.Filter.LODGING, "숙소");

        expectedNames.forEach((filter, name) -> {
            List<WalkPlaceCatalog.Place> results = catalog.findNearby(EnumSet.of(filter), 0, 0);
            assertEquals(filter.name(), 1, results.size());
            assertEquals(name, results.get(0).name);
        });
        assertTrue(catalog.findNearby(EnumSet.of(WalkPlaceCatalog.Filter.FACILITY), 0, 0).isEmpty());
    }

    @Test
    public void keepsNearestPlacePerSelectedFilterBeforeFillingTenSlotsByDistance() {
        StringBuilder json = new StringBuilder("{\"places\":[");
        for (int i = 11; i >= 1; i--) {
            json.append(place("veterinary_hospital", "병원 " + i, i * 0.0004)).append(',');
        }
        json.append(place("animal_pharmacy", "약국 2", 0.007)).append(',');
        json.append(place("animal_pharmacy", "약국 1", 0.006)).append(',');
        json.append(place("pet_friendly_lodging", "반경 밖 숙소", 0.01)).append(',');
        json.append(place("pet_friendly_cafe", "선택하지 않은 카페", 0.0001)).append("]}");
        WalkPlaceCatalog catalog = WalkPlaceCatalog.read(new StringReader(json.toString()));

        List<WalkPlaceCatalog.Place> nearby = catalog.findNearby(EnumSet.of(
                WalkPlaceCatalog.Filter.HOSPITAL, WalkPlaceCatalog.Filter.PHARMACY,
                WalkPlaceCatalog.Filter.LODGING), 0, 0);

        assertEquals(List.of("병원 1", "약국 1", "병원 2", "병원 3", "병원 4",
                        "병원 5", "병원 6", "병원 7", "병원 8", "병원 9"),
                nearby.stream().map(place -> place.name).collect(Collectors.toList()));
        assertTrue(catalog.findNearby(EnumSet.noneOf(WalkPlaceCatalog.Filter.class), 0, 0).isEmpty());
    }

    @Test
    public void cafeAndLodgingShowAdmissionConditions() {
        assertTrue(WalkPlaceCatalog.Type.CAFE.showsAdmissionConditions());
        assertTrue(WalkPlaceCatalog.Type.LODGING.showsAdmissionConditions());
        assertFalse(WalkPlaceCatalog.Type.PHARMACY.showsAdmissionConditions());
        assertFalse(WalkPlaceCatalog.Type.GROOMING.showsAdmissionConditions());
    }

    private String place(String type, String name, double longitude) {
        return "{\"type\":\"" + type + "\",\"name\":\"" + name
                + "\",\"latitude\":0,\"longitude\":" + longitude + "}";
    }
}
