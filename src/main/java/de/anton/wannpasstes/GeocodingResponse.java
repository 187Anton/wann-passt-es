package de.anton.wannpasstes;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.time.DateTimeException;
import java.time.ZoneId;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@JsonIgnoreProperties(ignoreUnknown = true)
public record GeocodingResponse(List<Location> results) {

    public GeocodingResponse {
        results = results == null ? List.of() : List.copyOf(results);
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Location(int id, String name, double latitude, double longitude, String timezone,
                           String country, @JsonProperty("admin1") String region,
                           @JsonProperty("feature_code") String featureCode) {

        public Location(int id, String name, double latitude, double longitude, String timezone,
                        String country, String region) {
            this(id, name, latitude, longitude, timezone, country, region, null);
        }

        ZoneId zone() {
            if (timezone == null || timezone.isBlank()) {
                throw new DateTimeException("Location has no time zone");
            }
            return ZoneId.of(timezone);
        }

        public String details() {
            return Stream.of(region, country)
                    .filter(part -> part != null && !part.isBlank())
                    .collect(Collectors.joining(", "));
        }

        boolean isPopulatedPlace() {
            return featureCode != null && featureCode.startsWith("PPL")
                    && !List.of("PPLQ", "PPLW", "PPLH").contains(featureCode)
                    && hasValidCoordinates() && id > 0 && name != null && !name.isBlank();
        }

        boolean hasValidCoordinates() {
            return Double.isFinite(latitude) && Math.abs(latitude) <= 90
                    && Double.isFinite(longitude) && Math.abs(longitude) <= 180;
        }
    }
}
