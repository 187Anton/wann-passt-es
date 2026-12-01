package de.anton.wannpasstes;

import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;

/**
 * Postal codes of Germany, Austria and Switzerland with the place they belong
 * to (GeoNames postal code data, CC BY 4.0, see {@code geo/README.md}). The
 * geocoding API of Open-Meteo hardly knows German postal codes, so they are
 * resolved locally.
 */
@Component
public class PostalCodeCatalog {

    static final String RESOURCE = "geo/postal-codes.csv.gz";

    private static final Map<String, String> COUNTRY_NAMES = Map.of(
            "DE", "Deutschland", "AT", "Österreich", "CH", "Schweiz");
    private static final Map<String, ZoneId> ZONES = Map.of(
            "DE", ZoneId.of("Europe/Berlin"),
            "AT", ZoneId.of("Europe/Vienna"),
            "CH", ZoneId.of("Europe/Zurich"));

    private final Map<String, List<Place>> byCode;

    public PostalCodeCatalog() {
        this(load());
    }

    PostalCodeCatalog(Map<String, List<Place>> byCode) {
        this.byCode = byCode;
    }

    /** Places with exactly this postal code, German ones first. */
    public List<Place> find(String postalCode) {
        return byCode.getOrDefault(postalCode == null ? "" : postalCode.strip(), List.of());
    }

    int size() {
        return byCode.values().stream().mapToInt(List::size).sum();
    }

    static Place place(String countryCode, String name, String region, double latitude, double longitude) {
        return new Place(null, name, region, COUNTRY_NAMES.get(countryCode), countryCode,
                latitude, longitude, ZONES.get(countryCode));
    }

    private static Map<String, List<Place>> load() {
        Map<String, List<Place>> byCode = new HashMap<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                new GZIPInputStream(new ClassPathResource(RESOURCE).getInputStream()), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                String[] columns = line.split(";", -1);
                if (columns.length != 6 || !ZONES.containsKey(columns[0])) {
                    continue;
                }
                byCode.computeIfAbsent(columns[1], ignored -> new ArrayList<>()).add(place(
                        columns[0], columns[2], columns[3],
                        Double.parseDouble(columns[4]), Double.parseDouble(columns[5])));
            }
        } catch (IOException exception) {
            throw new UncheckedIOException("Postal code data could not be loaded", exception);
        }
        byCode.replaceAll((code, places) -> places.stream()
                .sorted(java.util.Comparator.comparing((Place place) -> !"DE".equals(place.countryCode())))
                .toList());
        return Map.copyOf(byCode);
    }
}
