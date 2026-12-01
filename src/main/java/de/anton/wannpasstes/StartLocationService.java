package de.anton.wannpasstes;

import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

/**
 * Resolves the start location of a lobby participant. A postal code is tried
 * first (place-level only), then a place name via the Open-Meteo geocoding API.
 */
@Service
public class StartLocationService {

    private final PostalCodeClient postalCodeClient;
    private final GeocodingClient geocodingClient;

    public StartLocationService(PostalCodeClient postalCodeClient, GeocodingClient geocodingClient) {
        this.postalCodeClient = postalCodeClient;
        this.geocodingClient = geocodingClient;
    }

    /** Returns the resolved place, or empty if the term cannot be resolved. */
    public Optional<PostalCodeClient.StartPlace> resolve(String term) {
        String input = term == null ? "" : term.strip();
        if (input.length() < 2) {
            return Optional.empty();
        }

        if (input.chars().allMatch(Character::isDigit) && (input.length() == 4 || input.length() == 5)) {
            // Numeric input is a postal code. Do not fall back to a name search:
            // numeric searches can match unrelated places in other countries.
            return postalCodeClient.lookup(input);
        }

        List<GeocodingResponse.Location> results = geocodingClient.search(input);
        if (results.isEmpty()) {
            return Optional.empty();
        }
        GeocodingResponse.Location location = results.getFirst();
        if (location.name() == null || location.timezone() == null || location.timezone().isBlank()) {
            return Optional.empty();
        }
        return Optional.of(new PostalCodeClient.StartPlace(
                location.name(),
                location.region(),
                location.latitude(),
                location.longitude(),
                location.timezone()));
    }
}
