package de.anton.wannpasstes;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class WeatherClientTests {

    @Test
    void convertsApiResponseToWeatherHours() {
        RestClient.Builder builder = RestClient.builder()
                .baseUrl("https://api.open-meteo.com");

        MockRestServiceServer server =
                MockRestServiceServer.bindTo(builder).build();

        WeatherClient client = new WeatherClient(builder.build());

        OffsetDateTime expectedTime =
                OffsetDateTime.parse("2026-10-25T14:00:00+01:00");

        String json = """
                {
                  "hourly": {
                    "time": [%d],
                    "temperature_2m": [18.0],
                    "wind_speed_10m": [12.0],
                    "precipitation": [0.2],
                    "weather_code": [3]
                  }
                }
                """.formatted(expectedTime.toEpochSecond());

        server.expect(queryParam(
                        "hourly",
                        "temperature_2m,wind_speed_10m,precipitation,weather_code"))
                .andExpect(queryParam("forecast_days", "7"))
                .andRespond(withSuccess(json, MediaType.APPLICATION_JSON));

        List<WeatherHour> hours = client.fetchForecast(
                52.52,
                13.405,
                ZoneId.of("Europe/Berlin"));

        assertEquals(1, hours.size());

        WeatherHour hour = hours.get(0);

        assertEquals(expectedTime, hour.getTime());
        assertEquals(18.0, hour.getTemperatureCelsius());
        assertEquals(12.0, hour.getWindKmh());
        assertEquals(0.2, hour.getPrecipitationMm());
        assertEquals(3, hour.getWeatherCode());

        server.verify();
    }

    @Test
    void fetchesSeveralCoordinatesInOneRequest() {
        RestClient.Builder builder = RestClient.builder()
                .baseUrl("https://api.open-meteo.com");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        WeatherClient client = new WeatherClient(builder.build());

        OffsetDateTime time = OffsetDateTime.parse("2026-10-25T14:00:00+01:00");
        long epoch = time.toEpochSecond();
        String json = """
                [
                  {"hourly": {"time": [%d], "temperature_2m": [18.0],
                              "wind_speed_10m": [12.0], "precipitation": [0.2], "weather_code": [3]}},
                  {"hourly": {"time": [%d], "temperature_2m": [21.0],
                              "wind_speed_10m": [8.0], "precipitation": [0.0], "weather_code": [1]}}
                ]
                """.formatted(epoch, epoch);

        server.expect(queryParam("latitude", "52.52,48.14"))
                .andExpect(queryParam("longitude", "13.405,11.58"))
                .andRespond(withSuccess(json, MediaType.APPLICATION_JSON));

        List<List<WeatherHour>> forecasts = client.fetchForecasts(
                List.of(new WeatherClient.Coordinates(52.52, 13.405),
                        new WeatherClient.Coordinates(48.14, 11.58)),
                ZoneId.of("Europe/Berlin"));

        assertEquals(2, forecasts.size());
        assertEquals(1, forecasts.get(0).size());
        assertEquals(1, forecasts.get(1).size());
        assertEquals(18.0, forecasts.get(0).getFirst().getTemperatureCelsius());
        assertEquals(21.0, forecasts.get(1).getFirst().getTemperatureCelsius());

        server.verify();
    }

    @Test
    void fetchesASingleCoordinateFromAnObjectResponse() {
        RestClient.Builder builder = RestClient.builder()
                .baseUrl("https://api.open-meteo.com");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        WeatherClient client = new WeatherClient(builder.build());

        OffsetDateTime time = OffsetDateTime.parse("2026-10-25T14:00:00+01:00");
        String json = """
                {"hourly": {"time": [%d], "temperature_2m": [18.0],
                            "wind_speed_10m": [12.0], "precipitation": [0.2], "weather_code": [3]}}
                """.formatted(time.toEpochSecond());

        server.expect(queryParam("latitude", "52.52"))
                .andRespond(withSuccess(json, MediaType.APPLICATION_JSON));

        List<List<WeatherHour>> forecasts = client.fetchForecasts(
                List.of(new WeatherClient.Coordinates(52.52, 13.405)), ZoneId.of("Europe/Berlin"));

        assertEquals(1, forecasts.size());
        assertEquals(1, forecasts.getFirst().size());
        server.verify();
    }
}
