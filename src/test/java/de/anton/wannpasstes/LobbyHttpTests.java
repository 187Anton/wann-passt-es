package de.anton.wannpasstes;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.matchesPattern;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.when;

/**
 * End-to-end flow over real HTTP: create a planning, join with two people,
 * start the evaluation and read the result through the join link.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.datasource.url=jdbc:h2:mem:lobby-http-demo;DB_CLOSE_ON_EXIT=FALSE")
class LobbyHttpTests {

    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");

    @LocalServerPort
    private int port;

    @Autowired
    private PlanningRepository planningRepository;

    @MockitoBean
    private StartLocationService startLocationService;

    @MockitoBean
    private WeatherClient weatherClient;

    private final HttpClient client = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5)).build();

    @Test
    void createsJoinsAndEvaluatesAPlanning() throws Exception {
        when(startLocationService.resolve("Kiel")).thenReturn(Optional.of(
                new PostalCodeClient.StartPlace("Kiel", "Schleswig-Holstein",
                        54.32133, 10.13489, ZONE.getId())));
        when(startLocationService.resolve("München")).thenReturn(Optional.of(
                new PostalCodeClient.StartPlace("München", "Bayern",
                        48.13743, 11.57549, ZONE.getId())));
        when(weatherClient.fetchForecasts(anyList(), any())).thenReturn(List.of());

        String today = LocalDate.now(ZONE).toString();
        HttpResponse<String> created = post("/lobby",
                "hostName=Grillabend+im+Park&activity=CUSTOM&customActivityName=Grillen"
                        + "&minDurationMinutes=60&temperaturePreference=MILD"
                        + "&windPreference=WEAK&precipitationPreference=LIGHT_DRIZZLE"
                        + "&startDate=" + today + "&endDate=" + today,
                "application/x-www-form-urlencoded");

        assertEquals(302, created.statusCode());
        String path = URI.create(created.headers().firstValue("location").orElseThrow()).getPath();
        String token = path.substring("/lobby/".length());
        assertThat(token, matchesPattern("[A-Za-z0-9_-]{22}"));
        assertTrue(planningRepository.existsById(token));

        Planning stored = planningRepository.findWithParticipantsById(token).orElseThrow();
        assertEquals("Grillabend im Park", stored.getHostName());
        assertEquals("Grillen", stored.getActivityLabel());

        HttpResponse<String> hostPage = get(path);
        assertEquals(200, hostPage.statusCode());
        assertThat(hostPage.body(), containsString(baseUrl() + "/join/" + token));
        assertThat(hostPage.body(), containsString("/lobby/" + token + "/qr.png"));
        assertThat(hostPage.body(), containsString("Sobald mindestens zwei Personen beigetreten sind"));

        assertEquals(302, post("/join/" + token, "participantName=Anna&place=Kiel",
                "application/x-www-form-urlencoded").statusCode());
        assertEquals(302, post("/join/" + token, "participantName=Ben&place=M%C3%BCnchen",
                "application/x-www-form-urlencoded").statusCode());

        Planning joined = planningRepository.findWithParticipantsById(token).orElseThrow();
        assertEquals(2, joined.getParticipants().size());
        assertEquals("Kiel", joined.getParticipants().get(0).getLocationName());

        HttpResponse<String> evaluate = post("/lobby/" + token + "/evaluate", "",
                "application/x-www-form-urlencoded");
        assertEquals(302, evaluate.statusCode());

        HttpResponse<String> result = get("/join/" + token);
        assertEquals(200, result.statusCode());
        assertThat(result.body(), containsString("Treffpunkt-Vorschläge"));
        assertThat(result.body(), containsString("Luftlinie ab Anna"));
        assertThat(result.body(), containsString("Luftlinie ab Ben"));
        assertThat(result.body(), containsString(" km"));
    }

    private String baseUrl() {
        return "http://localhost:" + port;
    }

    private HttpResponse<String> get(String path) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create(baseUrl() + path))
                        .timeout(Duration.ofSeconds(20)).GET().build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> post(String path, String form, String contentType) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create(baseUrl() + path))
                        .timeout(Duration.ofSeconds(20))
                        .header("Content-Type", contentType)
                        .POST(HttpRequest.BodyPublishers.ofString(form)).build(),
                HttpResponse.BodyHandlers.ofString());
    }
}
