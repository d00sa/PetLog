package com.example.petlog.feature.walk.ui;

import com.google.gson.JsonArray;
import com.google.gson.JsonParser;
import com.naver.maps.geometry.LatLng;

import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class WalkRouteTest {
    @Test
    public void encodesSegmentsAndRestoresTheSameBoundaries() {
        LatLng first = new LatLng(37.5, 127.0);
        LatLng beforePause = new LatLng(37.5, 127.001);
        LatLng afterResume = new LatLng(37.5, 127.02);
        LatLng last = new LatLng(37.5, 127.021);
        WalkRoute route = WalkRoute.empty().append(first, false).append(beforePause, false)
                .append(afterResume, true).append(last, false);

        JsonArray saved = route.toJson();
        for (int i = 0; i < saved.size(); i++) {
            assertEquals(i / 2, saved.get(i).getAsJsonObject().get("segment_index").getAsInt());
        }
        assertEquals(List.of(List.of(first, beforePause), List.of(afterResume, last)),
                WalkRoute.fromJson(saved).segments());
    }

    @Test
    public void readsLegacyCoordinatesAsOneSegment() {
        JsonArray saved = JsonParser.parseString("["
                + "{\"latitude\":37.5,\"longitude\":127},"
                + "{\"latitude\":37.6,\"longitude\":127.1}"
                + "]").getAsJsonArray();

        assertEquals(List.of(List.of(new LatLng(37.5, 127), new LatLng(37.6, 127.1))),
                WalkRoute.fromJson(saved).segments());
    }

    @Test
    public void firstFixAfterEmptySegmentStartsAtZeroAndKeepsEarlierSnapshots() {
        LatLng first = new LatLng(37.5, 127);
        WalkRoute singleFix = WalkRoute.empty().append(first, true);
        WalkRoute resumed = singleFix.append(new LatLng(37.6, 127.1), true);

        assertEquals(0, singleFix.toJson().get(0).getAsJsonObject().get("segment_index").getAsInt());
        assertEquals(List.of(List.of(first)), singleFix.segments());
        assertEquals(2, resumed.segments().size());
    }

    @Test
    public void malformedCoordinateDoesNotConnectEitherSide() {
        JsonArray saved = JsonParser.parseString("["
                + "{\"latitude\":37.5,\"longitude\":127},"
                + "{\"latitude\":91,\"longitude\":127},"
                + "{\"latitude\":37.6,\"longitude\":127.1}"
                + "]").getAsJsonArray();

        assertTrue(WalkRoute.fromJson(saved).segments().isEmpty());
    }
}
