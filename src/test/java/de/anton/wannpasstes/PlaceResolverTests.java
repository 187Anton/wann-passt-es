package de.anton.wannpasstes;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Start places as place name or postal code (C2) and places of the comparison (B3). */
class PlaceResolverTests {

    private static final PostalCodeCatalog POSTAL_CODES = new PostalCodeCatalog();

    private final GeocodingClient geocodingClient = mock(GeocodingClient.class);
    private final PlaceResolver resolver = new PlaceResolver(geocodingClient, POSTAL_CODES);

    private static GeocodingResponse.Location location(int id, String name, String region, String country,
                                                       String countryCode, double latitude, double longitude) {
        return new GeocodingResponse.Location(id, name, latitude, longitude, "Europe/Berlin", country, region,
                countryCode, 10_000L);
    }

    @Test
    void germanPostalCodeIsResolvedLocallyOnTownLevel() {
        PlaceResolver.Found found = assertInstanceOf(PlaceResolver.Found.class, resolver.resolve("14467", false));

        assertEquals("Potsdam", found.place().name());
        assertEquals("Brandenburg", found.place().region());
        assertEquals("Deutschland", found.place().country());
        assertEquals(52.40, found.place().latitude(), 0.05);
        assertNull(found.place().locationId());
        verifyNoInteractions(geocodingClient);
    }

    @Test
    void postalCodeOfSeveralPlacesOffersAChoiceThatResolvesDirectly() {
        // 8010 exists in Austria (Graz and neighbouring villages) and Switzerland (Zürich).
        PlaceResolver.Ambiguous ambiguous = assertInstanceOf(PlaceResolver.Ambiguous.class,
                resolver.resolve("8010", false));
        assertTrue(ambiguous.choices().size() > 1);
        assertTrue(ambiguous.choices().stream().anyMatch(choice -> choice.place().name().equals("Zürich")));

        PlaceResolver.Choice zurich = ambiguous.choices().stream()
                .filter(choice -> choice.place().name().equals("Zürich")).findFirst().orElseThrow();
        PlaceResolver.Found found = assertInstanceOf(PlaceResolver.Found.class, resolver.resolve(zurich.value(), false));
        assertEquals("Zürich", found.place().name());
        assertEquals("Schweiz", found.place().country());
    }

    @Test
    void unknownPostalCodeIsNotFound() {
        assertInstanceOf(PlaceResolver.NotFound.class, resolver.resolve("00000", false));
    }

    @Test
    void postalCodeCanBeLinkedToTheGeocodingLocationForThePlanningPage() {
        when(geocodingClient.search("Potsdam", 10)).thenReturn(List.of(
                location(5134295, "Potsdam", "New York", "Vereinigte Staaten", "US", 44.67, -74.98),
                location(2852458, "Potsdam", "Brandenburg", "Deutschland", "DE", 52.40, 13.07)));

        PlaceResolver.Found found = assertInstanceOf(PlaceResolver.Found.class, resolver.resolve("14467", true));

        assertEquals(2852458, found.place().locationId());
    }

    @Test
    void uniqueNameInGermanyAustriaOrSwitzerlandIsTakenDirectly() {
        when(geocodingClient.search("Potsdam", 10)).thenReturn(List.of(
                location(2852458, "Potsdam", "Brandenburg", "Deutschland", "DE", 52.40, 13.07),
                location(5134295, "Potsdam", "New York", "Vereinigte Staaten", "US", 44.67, -74.98)));

        PlaceResolver.Found found = assertInstanceOf(PlaceResolver.Found.class, resolver.resolve(" Potsdam ", false));

        assertEquals(2852458, found.place().locationId());
        assertEquals("Potsdam, Brandenburg", found.place().canonicalText());
    }

    @Test
    void clearlyLargestPlaceWithTheNameIsTakenDirectly() {
        when(geocodingClient.search("Rostock", 10)).thenReturn(List.of(
                new GeocodingResponse.Location(2844588, "Rostock", 54.09, 12.13, "Europe/Berlin", "Deutschland",
                        "Mecklenburg-Vorpommern", "DE", 198_293L),
                new GeocodingResponse.Location(7, "Rostock", 47.2, 15.4, "Europe/Vienna", "Österreich",
                        "Steiermark", "AT", 300L)));

        PlaceResolver.Found found = assertInstanceOf(PlaceResolver.Found.class, resolver.resolve("Rostock", false));
        assertEquals(2844588, found.place().locationId());
    }

    @Test
    void onlyExactMatchAtHomeIsNotTakenIfSimilarlyNamedPlacesExist() {
        when(geocodingClient.search("Neustadt", 10)).thenReturn(List.of(
                new GeocodingResponse.Location(1, "Wejherowo", 54.6, 18.2, "Europe/Warsaw", "Polen", "Pommern", "PL", 47_000L),
                new GeocodingResponse.Location(2, "Neustadt (Eichsfeld)", 51.5, 10.4, "Europe/Berlin", "Deutschland",
                        "Thüringen", "DE", 1_000L),
                new GeocodingResponse.Location(3, "Neustadt", 47.8, 16.2, "Europe/Vienna", "Österreich",
                        "Niederösterreich", "AT", 1_500L)));

        assertInstanceOf(PlaceResolver.Ambiguous.class, resolver.resolve("Neustadt", false));
    }

    @Test
    void ambiguousNameOffersChoicesWithHomeCountriesFirst() {
        when(geocodingClient.search("Neustadt", 10)).thenReturn(List.of(
                location(1, "Wejherowo", "Pommern", "Polen", "PL", 54.6, 18.2),
                location(2, "Neustadt", "Sachsen", "Deutschland", "DE", 51.02, 14.21),
                location(3, "Neustadt", "Hessen", "Deutschland", "DE", 50.85, 9.12)));

        PlaceResolver.Ambiguous ambiguous = assertInstanceOf(PlaceResolver.Ambiguous.class,
                resolver.resolve("Neustadt", false));

        assertEquals(List.of("Neustadt, Sachsen", "Neustadt, Hessen", "Wejherowo, Pommern"),
                ambiguous.choices().stream().map(PlaceResolver.Choice::value).toList());
    }

    @Test
    void regionAfterACommaSelectsThePlace() {
        when(geocodingClient.search("Neustadt", 10)).thenReturn(List.of(
                location(2, "Neustadt", "Sachsen", "Deutschland", "DE", 51.02, 14.21),
                location(3, "Neustadt", "Hessen", "Deutschland", "DE", 50.85, 9.12)));

        PlaceResolver.Found found = assertInstanceOf(PlaceResolver.Found.class,
                resolver.resolve("Neustadt, hessen", false));

        assertEquals(3, found.place().locationId());
        verify(geocodingClient).search("Neustadt", 10);
    }

    @Test
    void unknownOrTooShortNamesAreNotFound() {
        when(geocodingClient.search(anyString(), anyInt())).thenReturn(List.of());

        assertInstanceOf(PlaceResolver.NotFound.class, resolver.resolve("Xyzzyborg", false));
        assertInstanceOf(PlaceResolver.NotFound.class, resolver.resolve("x", false));
        assertInstanceOf(PlaceResolver.NotFound.class, resolver.resolve("a".repeat(101), false));
    }
}
