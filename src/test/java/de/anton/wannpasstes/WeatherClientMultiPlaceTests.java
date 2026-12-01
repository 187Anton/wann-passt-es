package de.anton.wannpasstes;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.time.ZoneId;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.hamcrest.Matchers.startsWith;

/** Bundled forecast request for several places (B: "gebündelt statt einzeln pro Ort und Tag"). */
class WeatherClientMultiPlaceTests {

    private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");
    private static final ZoneId VIENNA = ZoneId.of("Europe/Vienna");

    private static Place place(String name, double latitude, double longitude, ZoneId zone) {
        return new Place(null, name, null, null, null, latitude, longitude, zone);
    }

    @Test
    void loadsAllPlacesWithOneRequestAndSplitsTheAnswer() {
        RestClient.Builder builder = RestClient.builder().baseUrl("https://api.open-meteo.com");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        WeatherClient client = new WeatherClient(builder.build());

        String json = """
                [
                  {"hourly": {"time": [1796079600, 1796083200], "temperature_2m": [18.0, 19.0],
                              "wind_speed_10m": [5.0, 6.0], "precipitation": [0.0, 0.0], "weather_code": [1, 1]}},
                  {"hourly": {"time": [1796079600], "temperature_2m": [3.0],
                              "wind_speed_10m": [20.0], "precipitation": [0.4], "weather_code": [61]}}
                ]
                """;
        server.expect(once(), requestTo(startsWith("https://api.open-meteo.com/v1/forecast")))
                .andExpect(queryParam("latitude", "52.52,48.21"))
                .andExpect(queryParam("longitude", "13.405,16.37"))
                .andExpect(queryParam("timezone", "Europe/Berlin,Europe/Vienna"))
                .andExpect(queryParam("forecast_days", "7"))
                .andRespond(withSuccess(json, MediaType.APPLICATION_JSON));

        List<List<WeatherHour>> forecasts = client.fetchForecasts(List.of(
                place("Berlin", 52.52, 13.405, BERLIN), place("Wien", 48.21, 16.37, VIENNA)));

        assertEquals(2, forecasts.size());
        assertEquals(2, forecasts.get(0).size());
        assertEquals(1, forecasts.get(1).size());
        assertEquals(3.0, forecasts.get(1).getFirst().getTemperatureCelsius());
        assertEquals(VIENNA.getRules().getOffset(forecasts.get(1).getFirst().getTime().toInstant()),
                forecasts.get(1).getFirst().getTime().getOffset());
        server.verify();
    }

    @Test
    void rejectsAnAnswerThatDoesNotCoverEveryPlace() {
        RestClient.Builder builder = RestClient.builder().baseUrl("https://api.open-meteo.com");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        WeatherClient client = new WeatherClient(builder.build());

        server.expect(requestTo(startsWith("https://api.open-meteo.com/v1/forecast")))
                .andRespond(withSuccess("[{\"hourly\": null}]", MediaType.APPLICATION_JSON));

        assertThrows(RestClientException.class, () -> client.fetchForecasts(List.of(
                place("A", 52.0, 13.0, BERLIN), place("B", 51.0, 12.0, BERLIN))));
    }

    @Test
    void emptyListNeedsNoRequest() {
        RestClient.Builder builder = RestClient.builder().baseUrl("https://api.open-meteo.com");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        assertTrue(new WeatherClient(builder.build()).fetchForecasts(List.of()).isEmpty());
        server.verify();
    }
}
