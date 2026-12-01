package de.anton.wannpasstes;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Common ranking of place and time window over several places (B1). */
class PlaceComparisonServiceTests {

    private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");
    private static final LocalDate DAY = LocalDate.of(2026, 12, 5);
    private static final SearchPeriod PERIOD = new SearchPeriod(DAY, DAY.plusDays(1));
    private static final OffsetDateTime NOW = DAY.minusDays(1).atStartOfDay(BERLIN).toOffsetDateTime();

    private final WeatherClient weatherClient = mock(WeatherClient.class);
    private final PlaceComparisonService service = new PlaceComparisonService(weatherClient, new TimeWindowService());

    private static Place place(int id, String name) {
        return new Place(id, name, "Brandenburg", "Deutschland", "DE", 52.4, 13.0, BERLIN);
    }

    /** Hourly forecast of the period; hours (offset from DAY 00:00) in {@code good} are mild, dry and calm. */
    private static List<WeatherHour> forecast(Set<Integer> good) {
        List<WeatherHour> hours = new ArrayList<>();
        OffsetDateTime start = DAY.atStartOfDay(BERLIN).toOffsetDateTime();
        for (int hour = 0; hour <= 48; hour++) {
            boolean suitable = good.contains(hour);
            hours.add(new WeatherHour(suitable ? 18.0 : 2.0, start.plusHours(hour), 5.0, 0.0, 0));
        }
        return hours;
    }

    private static Set<Integer> range(int from, int to) {
        Set<Integer> hours = new java.util.HashSet<>();
        for (int hour = from; hour <= to; hour++) {
            hours.add(hour);
        }
        return hours;
    }

    private PlaceComparison rank(List<Place> places, List<List<WeatherHour>> forecasts) {
        return service.rank(places, forecasts, PERIOD, TemperaturePreference.MILD, WindPreference.WEAK,
                PrecipitationPreference.DRY, 60, NOW);
    }

    @Test
    void ranksWindowsOfAllPlacesInOneListLongestFirst() {
        Place potsdam = place(1, "Potsdam");
        Place werder = place(2, "Werder");
        Place beelitz = place(3, "Beelitz");

        // Potsdam: 10–13 (3 h) and next day 34–36 (2 h); Werder: 12–17 (5 h); Beelitz: nothing.
        Set<Integer> potsdamHours = range(10, 13);
        potsdamHours.addAll(range(34, 36));
        PlaceComparison comparison = rank(List.of(potsdam, werder, beelitz), List.of(
                forecast(potsdamHours), forecast(range(12, 17)), forecast(Set.of())));

        List<String> order = comparison.ranking().stream()
                .map(entry -> entry.place().name() + " " + entry.window().rangeLabel()).toList();
        assertEquals(List.of("Werder 12:00–17:00", "Potsdam 10:00–13:00", "Potsdam 10:00–12:00"), order);
        assertEquals(List.of(1, 2, 3), comparison.ranking().stream().map(PlaceComparison.Entry::rank).toList());
        assertEquals("Sa 05.12.", comparison.ranking().getFirst().dayLabel());
        assertTrue(comparison.ranking().getFirst().window().hasWeather());

        PlaceComparison.PlaceResult beelitzResult = comparison.places().get(2);
        assertFalse(beelitzResult.hasWindows());
        assertTrue(beelitzResult.hasData());
        assertNull(beelitzResult.bestRank());
        assertEquals(List.of("Werder", "Potsdam", "Beelitz"),
                comparison.placesByRank().stream().map(result -> result.place().name()).toList());
        assertEquals(2, comparison.places().get(0).windowCount());
        assertEquals("3 Std.", comparison.places().get(0).longestLabel());
    }

    @Test
    void equalWindowsAreOrderedByStartAndThenByInputOrder() {
        Place first = place(1, "Erster Ort");
        Place second = place(2, "Zweiter Ort");

        PlaceComparison comparison = rank(List.of(first, second), List.of(
                forecast(range(14, 16)), forecast(range(9, 11))));
        assertEquals(List.of("Zweiter Ort", "Erster Ort"),
                comparison.ranking().stream().map(entry -> entry.place().name()).toList());

        PlaceComparison sameTime = rank(List.of(first, second), List.of(
                forecast(range(9, 11)), forecast(range(9, 11))));
        assertEquals(List.of("Erster Ort", "Zweiter Ort"),
                sameTime.ranking().stream().map(entry -> entry.place().name()).toList());
    }

    @Test
    void marksPlacesWithoutForecastData() {
        PlaceComparison comparison = rank(List.of(place(1, "Mit Daten"), place(2, "Ohne Daten")),
                List.of(forecast(range(9, 11)), List.of()));

        assertTrue(comparison.places().get(0).hasData());
        assertFalse(comparison.places().get(1).hasData());
        assertEquals(1, comparison.ranking().size());
    }

    @Test
    void loadsTheForecastOfAllPlacesWithOneRequest() {
        List<Place> places = List.of(place(1, "A"), place(2, "B"), place(3, "C"));
        when(weatherClient.fetchForecasts(places)).thenReturn(List.of(
                forecast(range(9, 11)), forecast(range(9, 12)), forecast(Set.of())));

        PlaceComparison comparison = service.compare(places, PERIOD, TemperaturePreference.MILD,
                WindPreference.WEAK, PrecipitationPreference.DRY, 60, NOW);

        assertEquals("B", comparison.ranking().getFirst().place().name());
        verify(weatherClient).fetchForecasts(places);
        verify(weatherClient, never()).fetchForecast(org.mockito.ArgumentMatchers.anyDouble(),
                org.mockito.ArgumentMatchers.anyDouble(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    void showsAtMostTenEntriesAndCountsTheRest() {
        List<Place> places = new ArrayList<>();
        List<List<WeatherHour>> forecasts = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            places.add(place(i + 1, "Ort " + i));
            // three separate windows per place
            Set<Integer> good = range(2, 4);
            good.addAll(range(8, 10));
            good.addAll(range(14, 16));
            forecasts.add(forecast(good));
        }
        PlaceComparison comparison = rank(places, forecasts);
        assertEquals(12, comparison.ranking().size());
        assertEquals(PlaceComparison.SHOWN_ENTRIES, comparison.shownEntries().size());
        assertEquals(2, comparison.hiddenEntryCount());
        verify(weatherClient, never()).fetchForecasts(anyList());
    }
}
