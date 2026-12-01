package de.anton.wannpasstes;


import org.springframework.web.client.RestClient;
import org.springframework.stereotype.Component;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClientException;

import java.util.List;
import java.time.Duration;

@Component
public class GeocodingClient {

    private final RestClient restClient;

    public GeocodingClient() {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();

        requestFactory.setConnectTimeout(Duration.ofSeconds(5));
        requestFactory.setReadTimeout(Duration.ofSeconds(10));

        restClient = RestClient.builder().baseUrl("https://geocoding-api.open-meteo.com").requestFactory(requestFactory)
                .requestInterceptor(OpenMeteoQuota.INSTANCE).build();
    }

    GeocodingClient(RestClient restClient) {
        this.restClient = restClient;
    }

    List<GeocodingResponse.Location> searchPlaces(String name) {
        return search(name).stream().filter(GeocodingResponse.Location::isPopulatedPlace).toList();
    }

    public List<GeocodingResponse.Location> search(String name) {
        if (name == null || name.strip().length() < 2) {
            return List.of();
        }

        GeocodingResponse response = restClient.get()
                .uri(uriBuilder -> uriBuilder
                        .path("/v1/search")
                        .queryParam("name", "{name}")
                        .queryParam("count", 5)
                        .queryParam("language", "de")
                        .queryParam("format", "json")
                        .build(name.strip()))
                .retrieve().body(GeocodingResponse.class);
        if (response == null) {
            throw new RestClientException("Geocoding API returned an empty response");
        }
        return response.results();
    }

    public GeocodingResponse.Location getLocation(int id) {
        if (id <= 0) {
            throw new IllegalArgumentException(
                    "Location ID must be positive");
        }

        GeocodingResponse.Location location = restClient.get()
                .uri(uriBuilder -> uriBuilder
                        .path("/v1/get")
                        .queryParam("id", id)
                        .queryParam("language", "de")
                        .build())
                .retrieve()
                .onStatus(status -> status.value() == 400 || status.value() == 404,
                        (request, response) -> { throw new UnknownLocationException(); })
                .body(GeocodingResponse.Location.class);

        if (location == null || location.id() != id) {
            throw new UnknownLocationException();
        }
        return location;
    }

    static class UnknownLocationException extends RestClientException {

        UnknownLocationException() {
            super("Geocoding API returned no matching location");
        }
    }
}
