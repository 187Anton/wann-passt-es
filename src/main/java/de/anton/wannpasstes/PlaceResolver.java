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
import java.util.Optional;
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
 * exactly one result, or one result in Germany, Austria or Switzerland whose
 * name matches the input and that is the only or clearly the largest such place. Otherwise the candidates are returned so the
 * user can choose; each candidate's {@link Place#canonicalText()} (or postal
 * code with name) resolves directly when submitted again.
 */
@Component
public class PlaceResolver {

    static final int MAX_INPUT_LENGTH = 100;
    static final int MAX_CHOICES = 6;

    private static final int SEARCH_COUNT = 10;
    private static final long DOMINANCE_FACTOR = 5;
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

        List<GeocodingResponse.Location> locations = geocodingClient.search(name, SEARCH_COUNT);
        List<Place> places = toPlaces(locations);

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
        Optional<Place> dominant = dominantHomeMatch(name, locations);
        if (dominant.isPresent()) {
            return new Found(dominant.get());
        }

        // Candidates in Germany, Austria and Switzerland first; one choice per distinct text.
        Map<String, Choice> choices = new LinkedHashMap<>();
        places.stream()
                .sorted(Comparator.comparing((Place place) -> !HOME_COUNTRIES.contains(place.countryCode())))
                .forEach(place -> choices.putIfAbsent(place.canonicalText(), new Choice(place.canonicalText(), place)));
        return new Ambiguous(choices.values().stream().limit(MAX_CHOICES).toList());
    }

    /**
     * The place in Germany, Austria or Switzerland whose name equals the input,
     * if it is clearly the largest of all places there whose name contains the
     * input (at least {@value #DOMINANCE_FACTOR} times the population of the
     * next one): "Rostock" means Rostock in Mecklenburg-Vorpommern, not the
     * village in Styria, but "Neustadt" stays ambiguous because of places such
     * as "Neustadt (Eichsfeld)" or "Bad Neustadt an der Saale".
     */
    private static Optional<Place> dominantHomeMatch(String name, List<GeocodingResponse.Location> locations) {
        String wanted = name.toLowerCase(Locale.GERMAN);
        List<GeocodingResponse.Location> similar = locations.stream()
                .filter(location -> location.name() != null && location.name().toLowerCase(Locale.GERMAN).contains(wanted))
                .filter(location -> HOME_COUNTRIES.contains(location.countryCode()))
                .sorted(Comparator.comparingLong(PlaceResolver::population).reversed())
                .toList();
        if (similar.isEmpty() || !similar.getFirst().name().toLowerCase(Locale.GERMAN).equals(wanted)) {
            return Optional.empty();
        }
        if (similar.size() > 1 && population(similar.get(0)) < DOMINANCE_FACTOR * population(similar.get(1))) {
            return Optional.empty();
        }
        return toPlaces(List.of(similar.getFirst())).stream().findFirst();
    }

    private static long population(GeocodingResponse.Location location) {
        return location.population() == null ? 0 : location.population();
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
