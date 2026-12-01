package de.anton.wannpasstes;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class MeetingPlacesTests {

    @Test
    void selectsARealLargeCityBetweenBerlinAndLeipzigAndListsBothDistances() throws Exception {
        var catalog = new CityCatalog();
        var berlin = startsAt(2950159, "Berlin", 52.52, 13.41);
        var leipzig = startsAt(2879139, "Leipzig", 51.34, 12.37);

        var suggestions = new MeetingPlaces(catalog).suggest(List.of(berlin, leipzig));

        assertFalse(suggestions.isEmpty());
        assertTrue(suggestions.size() <= 3);
        assertEquals("Wittenberg", suggestions.getFirst().place().name());
        for (var suggestion : suggestions) {
            assertTrue(catalog.cities().stream().anyMatch(city -> city.place().equals(suggestion.place())
                    && city.population() >= 15_000));
            assertEquals(List.of("Berlin", "Leipzig"),
                    suggestion.distances().stream().map(MeetingPlaces.Distance::participantName).toList());
        }
        var distances = suggestions.getFirst().distances();
        assertTrue(distances.getFirst().kilometers() > 75 && distances.getFirst().kilometers() < 100);
        assertTrue(distances.getLast().kilometers() > 50 && distances.getLast().kilometers() < 75);
    }

    @Test
    void measuresAcrossTheDateLineAndPrefersShorterLongestTrip() {
        var catalog = mock(CityCatalog.class);
        var west = startsAt(1, "West", 0, 179);
        var east = startsAt(2, "Ost", 0, -179);
        var center = startsAt(3, "Mitte", 0, 180).start();
        var far = startsAt(4, "Fern", 0, 0).start();
        when(catalog.cities()).thenReturn(List.of(new CityCatalog.City(far, 1_000_000),
                new CityCatalog.City(center, 20_000)));

        var result = new MeetingPlaces(catalog).suggest(List.of(west, east));

        assertEquals(List.of(center), result.stream().map(MeetingPlaces.Suggestion::place).toList());
        assertEquals(111.2, result.getFirst().distances().getFirst().kilometers(), 0.1);
        assertEquals(111.2, result.getFirst().distances().getLast().kilometers(), 0.1);
    }

    private static MeetingPlaces.Participant startsAt(int id, String name, double lat, double lon) {
        return new MeetingPlaces.Participant(name,
                new GeocodingResponse.Location(id, name, lat, lon, "Europe/Berlin", "DE", null));
    }
}
