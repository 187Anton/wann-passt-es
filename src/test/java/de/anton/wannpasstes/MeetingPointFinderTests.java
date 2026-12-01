package de.anton.wannpasstes;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Fair meeting-point selection (round 4, criterion C3). */
class MeetingPointFinderTests {

    private static LargerPlaces.Place place(String name, double lat, double lon, int population) {
        return new LargerPlaces.Place(name, "DE", lat, lon, population, "Europe/Berlin");
    }

    private static MeetingPointFinder.StartPoint point(double lat, double lon) {
        return new MeetingPointFinder.StartPoint(lat, lon);
    }

    @Test
    void picksThePlaceWithTheShortestMaximumDistance() {
        MeetingPointFinder finder = new MeetingPointFinder(new LargerPlaces(List.of(
                place("West", 0, 0, 200_000),
                place("East", 0, 2, 200_000),
                place("Middle", 0, 1, 30_000),
                place("North", 2, 1, 400_000))));

        List<MeetingPointFinder.Candidate> candidates =
                finder.find(List.of(point(0, 0), point(0, 2)));

        assertFalse(candidates.isEmpty());
        assertEquals("Middle", candidates.getFirst().place().name());
        assertTrue(candidates.getFirst().maxDistanceKm() < 120);
        assertTrue(candidates.size() <= 3);
    }

    @Test
    void keepsSuggestionsApart() {
        MeetingPointFinder finder = new MeetingPointFinder(new LargerPlaces(List.of(
                place("Middle A", 0, 1.00, 50_000),
                place("Middle B", 0, 1.05, 50_000),
                place("Third", 0, 1.5, 50_000))));

        List<MeetingPointFinder.Candidate> candidates =
                finder.find(List.of(point(0, 0), point(0, 2)));

        assertEquals(2, candidates.size());
        for (int i = 0; i < candidates.size(); i++) {
            for (int j = i + 1; j < candidates.size(); j++) {
                double distance = GeoDistance.kilometers(
                        candidates.get(i).place().latitude(), candidates.get(i).place().longitude(),
                        candidates.get(j).place().latitude(), candidates.get(j).place().longitude());
                assertTrue(distance >= MeetingPointFinder.MIN_SEPARATION_KM, "too close: " + distance);
            }
        }
    }

    @Test
    void ignoresPlacesBelowThePopulationThreshold() {
        MeetingPointFinder finder = new MeetingPointFinder(new LargerPlaces(List.of(
                place("Tiny", 0, 1, 1_000),
                place("Larger", 0, 1.5, 50_000))));

        List<MeetingPointFinder.Candidate> candidates =
                finder.find(List.of(point(0, 0), point(0, 2)));

        assertEquals("Larger", candidates.getFirst().place().name());
    }

    @Test
    void fallsBackToTheNearestPlaceOutsideTheCoveredRegion() {
        MeetingPointFinder finder = new MeetingPointFinder(new LargerPlaces(List.of(
                place("Hamburg", 53.55, 9.99, 1_800_000),
                place("München", 48.14, 11.58, 1_500_000))));

        List<MeetingPointFinder.Candidate> candidates =
                finder.find(List.of(point(40, -100), point(41, -100)));

        assertEquals(1, candidates.size());
        assertEquals("Hamburg", candidates.getFirst().place().name());
    }

    @Test
    void needsAtLeastTwoStartPoints() {
        MeetingPointFinder finder = new MeetingPointFinder(new LargerPlaces(List.of(
                place("Berlin", 52.52, 13.4, 3_000_000))));

        assertTrue(finder.find(List.of(point(52.5, 13.4))).isEmpty());
        assertTrue(finder.find(List.of()).isEmpty());
    }
}
