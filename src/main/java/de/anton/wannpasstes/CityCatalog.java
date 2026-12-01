package de.anton.wannpasstes;

import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.ZoneId;
import java.util.List;
import java.util.zip.GZIPInputStream;

@Component
class CityCatalog {

    private final List<City> cities;

    CityCatalog() throws IOException {
        var file = new ClassPathResource("geonames/cities.tsv.gz");
        try (var reader = new BufferedReader(new InputStreamReader(
                new GZIPInputStream(file.getInputStream()), StandardCharsets.UTF_8))) {
            var availableZones = ZoneId.getAvailableZoneIds();
            cities = reader.lines().map(line -> line.split("\t", -1))
                    .filter(row -> availableZones.contains(row[6]))
                    .map(row -> new City(
                            new GeocodingResponse.Location(Integer.parseInt(row[0]), row[1],
                                    Double.parseDouble(row[2]), Double.parseDouble(row[3]),
                                    row[6], row[4], null),
                            Integer.parseInt(row[5])))
                    .toList();
        }
    }

    List<City> cities() {
        return cities;
    }

    record City(GeocodingResponse.Location place, int population) {
    }
}
