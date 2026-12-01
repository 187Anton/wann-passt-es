package de.anton.wannpasstes;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Candidate selection of the joint planning (C3): suggestions lie between the
 * start places, are towns of the catalog, are ordered by the longest single
 * journey and are real alternatives.
 */
class MeetingPointFinderTests {

    private static final MeetingPointFinder.Origin WEST = new MeetingPointFinder.Origin(52.0, 12.0);
    private static final MeetingPointFinder.Origin EAST = new MeetingPointFinder.Origin(52.0, 14.0);

    private static CityCatalog.City city(int id, String name, double latitude, double longitude, long population) {
        return new CityCatalog.City(id, name, latitude, longitude, "DE", population, "Europe/Berlin");
    }

    @Test
    void distanceIsGreatCircleDistance() {
        // Berlin – Munich is about 504 km as the crow flies.
        double distance = GeoDistance.kilometers(52.5200, 13.4050, 48.1374, 11.5755);
        assertEquals(504, distance, 3);
        assertEquals("unter 1 km", GeoDistance.label(0.4));
        assertEquals("42 km", GeoDistance.label(41.6));
    }

    @Test
    void fairCentreOfTwoPlacesIsTheMidpoint() {
        double[] centre = MeetingPointFinder.fairCentre(List.of(WEST, EAST));
        assertEquals(52.0, centre[0], 0.02);
        assertEquals(13.0, centre[1], 0.02);
    }

    @Test
    void fairCentreIgnoresAPlaceThatIsAlreadyInside() {
        // The third person lives close to the middle: the fairest point stays in the middle
        // instead of moving towards the "crowd" like an average would.
        MeetingPointFinder.Origin middle = new MeetingPointFinder.Origin(52.0, 12.9);
        MeetingPointFinder.Origin nearMiddle = new MeetingPointFinder.Origin(52.0, 13.1);
        double[] centre = MeetingPointFinder.fairCentre(List.of(WEST, EAST, middle, nearMiddle, middle));
        assertEquals(13.0, centre[1], 0.02);
    }

    @Test
    void suggestsTownsBetweenTheStartPlacesOrderedByLongestJourney() {
        CityCatalog catalog = new CityCatalog(List.of(
                city(1, "Westdorf", 52.0, 12.0, 50_000),       // at the first start place: unfair
                city(2, "Mittelstadt", 52.0, 13.0, 40_000),    // exactly in the middle
                city(3, "Nordheim", 52.15, 13.0, 90_000),      // in the middle, a bit to the north
                city(4, "Ostburg", 52.0, 13.4, 200_000),       // closer to the second place
                city(5, "Fernstadt", 54.0, 13.0, 500_000)));   // big, but far away

        MeetingPointFinder.Result result = new MeetingPointFinder(catalog).find(List.of(WEST, EAST));

        List<String> names = result.suggestions().stream().map(suggestion -> suggestion.city().name()).toList();
        assertEquals(List.of("Mittelstadt", "Nordheim", "Ostburg"), names);

        MeetingPointFinder.Suggestion best = result.suggestions().getFirst();
        assertEquals(2, best.distancesKm().size());
        assertEquals(best.longestKm(), best.distancesKm().stream().mapToDouble(Double::doubleValue).max().orElseThrow());
        // the longest journey to the best suggestion is barely more than half the distance between the places
        double between = GeoDistance.kilometers(52.0, 12.0, 52.0, 14.0);
        assertTrue(best.longestKm() < between / 2 + 2, "longest journey " + best.longestKm());
        // ordered by the longest single journey
        for (int i = 1; i < result.suggestions().size(); i++) {
            assertTrue(result.suggestions().get(i - 1).longestKm() <= result.suggestions().get(i).longestKm());
        }
    }

    @Test
    void suggestsAtMostThreeTownsThatAreRealAlternatives() {
        CityCatalog catalog = new CityCatalog(List.of(
                city(1, "Mitte A", 52.0, 13.00, 20_000),
                city(2, "Mitte B", 52.0, 13.01, 20_000),   // 700 m from Mitte A: same area, skipped
                city(3, "Süd", 51.85, 13.0, 20_000),
                city(4, "Nord", 52.15, 13.0, 20_000),
                city(5, "Noch weiter Nord", 52.3, 13.0, 20_000)));

        List<MeetingPointFinder.Suggestion> suggestions =
                new MeetingPointFinder(catalog).find(List.of(WEST, EAST)).suggestions();

        assertEquals(MeetingPointFinder.MAX_SUGGESTIONS, suggestions.size());
        List<String> names = suggestions.stream().map(suggestion -> suggestion.city().name()).toList();
        assertTrue(names.contains("Mitte A"));
        assertFalse(names.contains("Mitte B"));
    }

    @Test
    void enlargesTheAreaUntilTownsAreFoundAndReturnsNothingOutsideTheData() {
        CityCatalog catalog = new CityCatalog(List.of(city(1, "Einzige Stadt", 52.6, 13.0, 30_000)));
        MeetingPointFinder finder = new MeetingPointFinder(catalog);

        MeetingPointFinder.Result result = finder.find(List.of(WEST, EAST));
        assertEquals(List.of("Einzige Stadt"), result.suggestions().stream().map(s -> s.city().name()).toList());
        assertTrue(result.areaRadiusKm() > MeetingPointFinder.MIN_AREA_KM);

        // Start places far outside the covered countries: no invented point, just no suggestion.
        MeetingPointFinder.Result none = finder.find(List.of(
                new MeetingPointFinder.Origin(40.7, -74.0), new MeetingPointFinder.Origin(42.4, -71.1)));
        assertTrue(none.suggestions().isEmpty());
    }

    @Test
    void realCatalogSuggestsExistingTownsBetweenBerlinAndLeipzig() {
        CityCatalog catalog = new CityCatalog();
        assertTrue(catalog.cities().size() > 2000, "catalog loaded");

        MeetingPointFinder.Origin berlin = new MeetingPointFinder.Origin(52.5244, 13.4105);
        MeetingPointFinder.Origin leipzig = new MeetingPointFinder.Origin(51.3396, 12.3713);
        MeetingPointFinder.Result result = new MeetingPointFinder(catalog).find(List.of(berlin, leipzig));

        double between = GeoDistance.kilometers(52.5244, 13.4105, 51.3396, 12.3713);
        assertFalse(result.suggestions().isEmpty());
        assertTrue(result.suggestions().size() <= 3);
        for (MeetingPointFinder.Suggestion suggestion : result.suggestions()) {
            assertTrue(catalog.cities().contains(suggestion.city()), "town from the catalog");
            assertTrue(suggestion.city().population() >= 15_000);
            // clearly closer to both than the other start place
            assertTrue(suggestion.longestKm() < between * 0.75,
                    suggestion.city().name() + ": " + suggestion.longestKm());
        }
    }
}
