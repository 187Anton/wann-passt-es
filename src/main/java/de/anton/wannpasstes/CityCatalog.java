package de.anton.wannpasstes;

import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Larger real places (at least 15,000 inhabitants) in Germany and its
 * neighbouring countries, from the GeoNames {@code cities15000} data
 * (CC BY 4.0, see {@code geo/README.md}). Meeting point suggestions of a joint
 * planning are chosen from these places, so they are always existing towns.
 */
@Component
public class CityCatalog {

    static final String RESOURCE = "geo/cities.csv";

    /**
     * A town of the catalog. {@code id} is the GeoNames ID, which is also the
     * location ID of the Open-Meteo geocoding API.
     */
    public record City(int id, String name, double latitude, double longitude,
                       String countryCode, long population, String timezone) {
    }

    private final List<City> cities;

    public CityCatalog() {
        this(load());
    }

    CityCatalog(List<City> cities) {
        this.cities = List.copyOf(cities);
    }

    public List<City> cities() {
        return cities;
    }

    private static List<City> load() {
        List<City> cities = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                new ClassPathResource(RESOURCE).getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isBlank() || line.startsWith("#")) {
                    continue;
                }
                String[] columns = line.split(";", -1);
                if (columns.length != 7) {
                    continue;
                }
                cities.add(new City(Integer.parseInt(columns[0]), columns[1],
                        Double.parseDouble(columns[2]), Double.parseDouble(columns[3]),
                        columns[4], Long.parseLong(columns[5]), columns[6]));
            }
        } catch (IOException exception) {
            throw new UncheckedIOException("City data could not be loaded", exception);
        }
        return cities;
    }
}
