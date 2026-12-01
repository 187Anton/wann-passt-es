package de.anton.wannpasstes;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Resolves a postal code in Germany, Austria or Switzerland to a place via
 * zippopotam.us (free, no API key). Only the postal code is sent, and only
 * place-level data is used. Successful lookups are cached in memory.
 */
@Component
public class PostalCodeClient {

    private static final Map<String, ZoneInfo> COUNTRIES = Map.of(
            "de", new ZoneInfo("Europe/Berlin"),
            "at", new ZoneInfo("Europe/Vienna"),
            "ch", new ZoneInfo("Europe/Zurich"));

    private final RestClient restClient;
    private final Map<String, Optional<StartPlace>> cache = new ConcurrentHashMap<>();

    private record ZoneInfo(String timezone) {
    }

    /** A place that can be used as a start location. */
    public record StartPlace(String name, String region, double latitude, double longitude, String timezone) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record PostalResponse(String country, List<PostalPlace> places) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record PostalPlace(
            @JsonProperty("place name") String name,
            String state,
            String latitude,
            String longitude) {
    }

    public PostalCodeClient() {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(5));
        requestFactory.setReadTimeout(Duration.ofSeconds(10));

        restClient = RestClient.builder()
                .baseUrl("https://api.zippopotam.us")
                .defaultHeader("User-Agent", "WannPasstEs/1.0 (local weather planner)")
                .requestFactory(requestFactory)
                .build();
    }

    PostalCodeClient(RestClient restClient) {
        this.restClient = restClient;
    }

    /** Looks up a German (five digits) or Austrian/Swiss (four digits) postal code. */
    public Optional<StartPlace> lookup(String postalCode) {
        String code = postalCode == null ? "" : postalCode.strip();
        List<String> countries = candidateCountries(code);
        if (countries.isEmpty()) {
            return Optional.empty();
        }

        String cacheKey = code;
        Optional<StartPlace> cached = cache.get(cacheKey);
        if (cached != null) {
            return cached;
        }

        for (String country : countries) {
            Optional<StartPlace> place = lookupIn(country, code);
            if (place.isPresent()) {
                cache.put(cacheKey, place);
                return place;
            }
        }
        return Optional.empty();
    }

    private Optional<StartPlace> lookupIn(String country, String code) {
        try {
            PostalResponse response = restClient.get()
                    .uri(uriBuilder -> uriBuilder
                            .path("/{country}/{code}")
                            .build(country, code))
                    .retrieve()
                    .body(PostalResponse.class);

            if (response == null || response.places() == null || response.places().isEmpty()) {
                return Optional.empty();
            }
            PostalPlace place = response.places().getFirst();
            if (place.name() == null || place.latitude() == null || place.longitude() == null) {
                return Optional.empty();
            }
            return Optional.of(new StartPlace(
                    place.name(),
                    place.state(),
                    Double.parseDouble(place.latitude()),
                    Double.parseDouble(place.longitude()),
                    COUNTRIES.get(country).timezone()));
        } catch (HttpClientErrorException.NotFound notFound) {
            return Optional.empty();
        } catch (RestClientException exception) {
            throw exception;
        } catch (NumberFormatException exception) {
            return Optional.empty();
        }
    }

    private static List<String> candidateCountries(String code) {
        if (code.length() == 5 && code.chars().allMatch(Character::isDigit)) {
            return List.of("de");
        }
        if (code.length() == 4 && code.chars().allMatch(Character::isDigit)) {
            return List.of("at", "ch");
        }
        return List.of();
    }
}
