package de.anton.wannpasstes;

import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClientException;

import java.time.DateTimeException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Resolves what a user typed as a place: a place name ("Potsdam"), a name with
 * a region ("Neustadt, Sachsen"), a postal code ("14467") or a postal code
 * with a name ("14467 Potsdam"). Names are looked up with the geocoding API,
 * postal codes in the local {@link PostalCodeCatalog}.
 * <p>
 * An input without qualifier is only taken directly if it is unambiguous:
 * exactly one result, or exactly one result in Germany, Austria or Switzerland
 * whose name matches the input. Otherwise the candidates are returned so the
 * user can choose; each candidate's {@link Place#canonicalText()} (or postal
 * code with name) resolves directly when submitted again.
 */
@Component
public class PlaceResolver {

    static final int MAX_INPUT_LENGTH = 100;
    static final int MAX_CHOICES = 6;

    private static final int SEARCH_COUNT = 10;
    private static final Set<String> HOME_COUNTRIES = Set.of("DE", "AT", "CH");
    private static final Pattern POSTAL_CODE = Pattern.compile("(\\d{4,5})(?:\\s+(.+))?");
    /** A postal place counts as the same town as a geocoding result within this distance. */
    private static final double SAME_TOWN_KM = 15;

    public sealed interface Resolution permits Found, Ambiguous, NotFound {
    }

    public record Found(Place place) implements Resolution {
    }

    /** Several candidates; {@code value} is the text that selects the candidate directly. */
    public record Ambiguous(List<Choice> choices) implements Resolution {
    }

    public record NotFound() implements Resolution {
    }

    public record Choice(String value, Place place) {
    }

    private final GeocodingClient geocodingClient;
    private final PostalCodeCatalog postalCodes;

    public PlaceResolver(GeocodingClient geocodingClient, PostalCodeCatalog postalCodes) {
        this.geocodingClient = geocodingClient;
        this.postalCodes = postalCodes;
    }

    /** Text that identifies a geocoding location in forms, e.g. "Potsdam, Brandenburg". */
    static String canonicalText(GeocodingResponse.Location location) {
        String qualifier = location.region() != null && !location.region().isBlank()
                ? location.region() : location.country();
        String name = location.name() == null ? "" : location.name();
        return qualifier == null || qualifier.isBlank() ? name : name + ", " + qualifier;
    }

    /**
     * Resolves the input.
     *
     * @param resolveLocationId for postal codes, additionally look up the
     *                          matching geocoding location (needed to open the
     *                          planning page for the place)
     * @throws RestClientException if the geocoding API is not available
     */
    public Resolution resolve(String input, boolean resolveLocationId) {
        String text = input == null ? "" : input.strip().replaceAll("\\s+", " ");
        if (text.length() < 2 || text.length() > MAX_INPUT_LENGTH) {
            return new NotFound();
        }
        Matcher postal = POSTAL_CODE.matcher(text);
        if (postal.matches()) {
            return resolvePostalCode(postal.group(1), postal.group(2), resolveLocationId);
        }
        return resolveName(text);
    }

    private Resolution resolvePostalCode(String code, String name, boolean resolveLocationId) {
        List<Place> places = postalCodes.find(code);
        if (name != null) {
            String wanted = name.toLowerCase(Locale.GERMAN);
            places = places.stream()
                    .filter(place -> place.name().toLowerCase(Locale.GERMAN).contains(wanted))
                    .toList();
        }
        if (places.isEmpty()) {
            return new NotFound();
        }
        if (places.size() == 1 || name != null) {
            Place place = places.getFirst();
            return new Found(resolveLocationId ? withLocationId(place) : place);
        }
        return new Ambiguous(places.stream()
                .limit(MAX_CHOICES)
                .map(place -> new Choice(code + " " + place.name(), place))
                .toList());
    }

    private Resolution resolveName(String text) {
        String name = text;
        String qualifier = null;
        int comma = text.indexOf(',');
        if (comma > 0) {
            name = text.substring(0, comma).strip();
            qualifier = text.substring(comma + 1).strip().toLowerCase(Locale.GERMAN);
        }

        List<Place> places = toPlaces(geocodingClient.search(name, SEARCH_COUNT));

        if (qualifier != null && !qualifier.isEmpty()) {
            String wanted = qualifier;
            return places.stream()
                    .filter(place -> contains(place.region(), wanted) || contains(place.country(), wanted)
                            || contains(place.countryCode(), wanted))
                    .findFirst()
                    .<Resolution>map(Found::new)
                    .orElseGet(NotFound::new);
        }

        if (places.isEmpty()) {
            return new NotFound();
        }
        if (places.size() == 1) {
            return new Found(places.getFirst());
        }
        String wanted = name.toLowerCase(Locale.GERMAN);
        List<Place> exactAtHome = places.stream()
                .filter(place -> place.name().toLowerCase(Locale.GERMAN).equals(wanted))
                .filter(place -> HOME_COUNTRIES.contains(place.countryCode()))
                .toList();
        if (exactAtHome.size() == 1) {
            return new Found(exactAtHome.getFirst());
        }

        // Candidates in Germany, Austria and Switzerland first; one choice per distinct text.
        Map<String, Choice> choices = new LinkedHashMap<>();
        places.stream()
                .sorted(Comparator.comparing((Place place) -> !HOME_COUNTRIES.contains(place.countryCode())))
                .forEach(place -> choices.putIfAbsent(place.canonicalText(), new Choice(place.canonicalText(), place)));
        return new Ambiguous(choices.values().stream().limit(MAX_CHOICES).toList());
    }

    /** Best effort: the geocoding location with the same name close to the postal place. */
    private Place withLocationId(Place postalPlace) {
        try {
            String wanted = postalPlace.name().toLowerCase(Locale.GERMAN);
            return toPlaces(geocodingClient.search(postalPlace.name(), SEARCH_COUNT)).stream()
                    .filter(place -> place.name().toLowerCase(Locale.GERMAN).equals(wanted))
                    .filter(place -> GeoDistance.kilometers(place.latitude(), place.longitude(),
                            postalPlace.latitude(), postalPlace.longitude()) <= SAME_TOWN_KM)
                    .findFirst()
                    .orElse(postalPlace);
        } catch (RestClientException exception) {
            return postalPlace;
        }
    }

    private static List<Place> toPlaces(List<GeocodingResponse.Location> locations) {
        List<Place> places = new ArrayList<>();
        for (GeocodingResponse.Location location : locations) {
            try {
                places.add(Place.of(location));
            } catch (DateTimeException | IllegalArgumentException exception) {
                // Locations without a usable time zone cannot be evaluated; skip them.
            }
        }
        return places;
    }

    private static boolean contains(String value, String wanted) {
        return value != null && value.toLowerCase(Locale.GERMAN).contains(wanted);
    }
}
