package de.anton.wannpasstes;

import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Larger places in Germany, Austria and Switzerland from a bundled data file
 * (GeoNames data via Open-Meteo, see the file header). The data never changes
 * at runtime and requires no network access.
 */
@Component
public class LargerPlaces {

    static final String RESOURCE = "places/larger-places.tsv";

    /** A real, larger place with its coordinates, population and time zone. */
    public record Place(
            String name,
            String country,
            double latitude,
            double longitude,
            int population,
            String timezone) {
    }

    private final List<Place> places;

    public LargerPlaces() {
        this(load());
    }

    LargerPlaces(List<Place> places) {
        this.places = List.copyOf(places);
    }

    public List<Place> all() {
        return places;
    }

    static List<Place> load() {
        List<Place> places = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                new ClassPathResource(RESOURCE).getInputStream(), StandardCharsets.UTF_8))) {

            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isBlank() || line.startsWith("#")) {
                    continue;
                }
                String[] columns = line.split("\t");
                if (columns.length < 6) {
                    continue;
                }
                places.add(new Place(
                        columns[0],
                        columns[1],
                        Double.parseDouble(columns[2]),
                        Double.parseDouble(columns[3]),
                        Integer.parseInt(columns[4]),
                        columns[5]));
            }
        } catch (IOException | NumberFormatException exception) {
            throw new IllegalStateException("Could not load larger places", exception);
        }
        if (places.isEmpty()) {
            throw new IllegalStateException("No larger places loaded");
        }
        return places;
    }
}
