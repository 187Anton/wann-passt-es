package de.anton.wannpasstes;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Start locations come from a postal code or a place name, never from an address. */
class StartLocationServiceTests {

    private final PostalCodeClient postalCodeClient = mock(PostalCodeClient.class);
    private final GeocodingClient geocodingClient = mock(GeocodingClient.class);
    private final StartLocationService service = new StartLocationService(postalCodeClient, geocodingClient);

    @Test
    void numericInputIsTreatedAsAPostalCodeOnly() {
        when(postalCodeClient.lookup("10115")).thenReturn(Optional.of(
                new PostalCodeClient.StartPlace("Berlin", "Berlin", 52.53, 13.39, "Europe/Berlin")));

        Optional<PostalCodeClient.StartPlace> place = service.resolve("10115");

        assertTrue(place.isPresent());
        assertEquals("Berlin", place.get().name());
        verifyNoInteractions(geocodingClient);
    }

    @Test
    void unknownPostalCodeDoesNotFallBackToANameSearch() {
        when(postalCodeClient.lookup("10115")).thenReturn(Optional.empty());

        assertTrue(service.resolve("10115").isEmpty());
        verifyNoInteractions(geocodingClient);
    }

    @Test
    void placeNamesUseTheGeocodingSearch() {
        when(geocodingClient.search("Potsdam")).thenReturn(List.of(
                new GeocodingResponse.Location(2852458, "Potsdam", 52.4, 13.07,
                        "Europe/Berlin", "Deutschland", "Brandenburg")));

        Optional<PostalCodeClient.StartPlace> place = service.resolve(" Potsdam ");

        assertTrue(place.isPresent());
        assertEquals("Potsdam", place.get().name());
        assertEquals("Europe/Berlin", place.get().timezone());
        verify(geocodingClient).search("Potsdam");
    }
}
