package de.anton.wannpasstes;

import java.time.DateTimeException;
import java.time.ZoneId;
import java.util.Locale;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * A resolved place on town level: name, region, country and the coordinates of
 * the place itself (never an exact address).
 *
 * @param locationId Open-Meteo/GeoNames location ID, or {@code null} if the
 *                   place only comes from the postal code data
 */
public record Place(
        Integer locationId,
        String name,
        String region,
        String country,
        String countryCode,
        double latitude,
        double longitude,
        ZoneId zone) {

    public Place {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Place name must not be blank");
        }
        if (zone == null) {
            throw new IllegalArgumentException("Place zone must not be null");
        }
    }

    /**
     * Converts a location of the geocoding API.
     *
     * @throws DateTimeException if the location has no valid time zone
     */
    public static Place of(GeocodingResponse.Location location) {
        if (location.timezone() == null || location.timezone().isBlank()) {
            throw new DateTimeException("Location has no time zone");
        }
        String name = location.name() == null || location.name().isBlank()
                ? "Ort " + location.id() : location.name();
        return new Place(location.id(), name, location.region(), location.country(),
                location.countryCode(), location.latitude(), location.longitude(),
                ZoneId.of(location.timezone()));
    }

    /** Region and country, e.g. "Brandenburg, Deutschland". */
    public String details() {
        return Stream.of(region, country)
                .filter(part -> part != null && !part.isBlank())
                .collect(Collectors.joining(", "));
    }

    /** Name and region, e.g. "Potsdam, Brandenburg"; used to identify the place in forms. */
    public String canonicalText() {
        String qualifier = region != null && !region.isBlank() ? region : country;
        return qualifier == null || qualifier.isBlank() ? name : name + ", " + qualifier;
    }

    public boolean hasLocationId() {
        return locationId != null && locationId > 0;
    }

    /** Whether both places describe the same town (same ID or practically the same coordinates). */
    public boolean sameAs(Place other) {
        if (hasLocationId() && other.hasLocationId()) {
            return locationId.equals(other.locationId);
        }
        return GeoDistance.kilometers(latitude, longitude, other.latitude, other.longitude) < 0.5
                && name.toLowerCase(Locale.GERMAN).equals(other.name.toLowerCase(Locale.GERMAN));
    }
}
