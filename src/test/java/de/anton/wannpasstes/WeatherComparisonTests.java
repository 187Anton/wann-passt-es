package de.anton.wannpasstes;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.headerDoesNotExist;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class WeatherComparisonTests {

    private static final GeocodingResponse.Location BERLIN =
            new GeocodingResponse.Location(2950159, "Berlin", 52.52, 13.41, "Europe/Berlin", "DE", null);
    private static final GeocodingResponse.Location LISBON =
            new GeocodingResponse.Location(2267057, "Lisbon", 38.72, -9.14, "Europe/Lisbon", "PT", null);
    private static final Instant NOW = Instant.parse("2026-03-10T09:00:00Z");
    private static final LocalDate DATE = LocalDate.of(2026, 3, 10);
    private static final WeatherCriteria CRITERIA = new WeatherCriteria(
            TemperaturePreference.MILD, WindPreference.WEAK, PrecipitationPreference.DRY, 60);

    @Test
    void sendsOneForecastRequestAndDecodesInPlaceOrderWithLocalTimes() {
        var builder = RestClient.builder().baseUrl("https://weather.example")
                .requestInterceptor(OpenMeteoQuota.INSTANCE);
        var server = MockRestServiceServer.bindTo(builder).build();
        var client = new WeatherClient(builder.build());

        String forecast = """
                {"hourly":{"time":[1773133200],"temperature_2m":[%s],"wind_speed_10m":[5],"precipitation":[0]}}
                """;
        server.expect(queryParam("latitude", "52.52,38.72"))
                .andExpect(queryParam("longitude", "13.41,-9.14"))
                .andExpect(queryParam("timezone", "Europe/Berlin,Europe/Lisbon"))
                .andExpect(queryParam("forecast_days", "7"))
                .andExpect(headerDoesNotExist(OpenMeteoQuota.REQUEST_COST))
                .andRespond(withSuccess("[" + forecast.formatted(17) + "," + forecast.formatted(24) + "]",
                        MediaType.APPLICATION_JSON));

        var hours = client.fetchForecasts(List.of(BERLIN, LISBON));
        assertEquals(17, hours.getFirst().getFirst().getTemperatureCelsius());
        assertEquals(24, hours.getLast().getFirst().getTemperatureCelsius());
        assertEquals(10, hours.getFirst().getFirst().getTime().getHour());
        assertEquals(9, hours.getLast().getFirst().getTime().getHour());
        server.verify();
    }

    @Test
    void ranksAllWindowsByDurationAndThenByStartInstant() {
        var client = mock(WeatherClient.class);
        var places = List.of(BERLIN, LISBON);
        when(client.fetchForecasts(places)).thenReturn(List.of(
                List.of(hour(1, BERLIN), hour(2, BERLIN), hour(3, BERLIN), hour(10, BERLIN), hour(11, BERLIN)),
                IntStream.rangeClosed(0, 3).mapToObj(index -> hour(index, LISBON)).toList()));

        var result = new WeatherComparison(client, new TimeWindowService())
                .compare(places, new SearchPeriod(DATE, DATE), CRITERIA, NOW);

        assertEquals(List.of(LISBON, BERLIN, BERLIN),
                result.ranking().stream().map(WeatherComparison.RankedWindow::place).toList());
        assertEquals(List.of(180L, 120L, 60L),
                result.ranking().stream().map(WeatherComparison.RankedWindow::duration).toList());
        assertEquals("09:00–12:00", result.ranking().getFirst().window().rangeLabel());
        assertEquals(2, result.places().getFirst().timeline().windowCount());

        when(client.fetchForecasts(places)).thenReturn(List.of(
                List.of(hour(2, BERLIN), hour(3, BERLIN)),
                List.of(hour(0, LISBON), hour(1, LISBON))));
        assertEquals(LISBON, new WeatherComparison(client, new TimeWindowService())
                .compare(places, new SearchPeriod(DATE, DATE), CRITERIA, NOW).ranking().getFirst().place());
    }

    @Test
    void keepsPlaceWithNoForecastVisible() {
        var client = mock(WeatherClient.class);
        var places = List.of(BERLIN, LISBON);
        when(client.fetchForecasts(places)).thenReturn(List.of(List.of(hour(1, BERLIN), hour(2, BERLIN)), List.of()));

        var result = new WeatherComparison(client, new TimeWindowService())
                .compare(places, new SearchPeriod(DATE, DATE), CRITERIA, NOW);

        assertEquals(1, result.ranking().size());
        assertEquals(LISBON, result.places().getLast().place());
        assertFalse(result.places().getLast().hasData());
    }

    @Test
    void incompatibleDateDoesNotMakeWeatherRequest() {
        var client = mock(WeatherClient.class);
        var comparison = new WeatherComparison(client, new TimeWindowService());
        var invalid = new SearchPeriod(DATE.minusDays(1), DATE);
        assertThrows(PlanningInputException.class, () -> comparison.compare(List.of(BERLIN, LISBON), invalid, CRITERIA, NOW));
        verifyNoInteractions(client);
    }

    private static WeatherHour hour(int offset, GeocodingResponse.Location place) {
        return new WeatherHour(18, OffsetDateTime.ofInstant(NOW.plusSeconds(offset * 3600L), place.zone()), 5, 0, 0);
    }
}
