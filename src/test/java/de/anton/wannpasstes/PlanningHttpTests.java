package de.anton.wannpasstes;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.client.ResourceAccessException;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.when;

/**
 * Joint planning over real HTTP with simulated external APIs: creating with
 * join link and QR code (C1), joining with name and postal code (C2), the
 * evaluation with towns, weather ranking and distances (C3), the address
 * behind a proxy or tunnel (D1) and the pages that stay local.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.datasource.url=jdbc:h2:mem:planning-http;DB_CLOSE_ON_EXIT=FALSE")
class PlanningHttpTests {

    private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");
    private static final Pattern HOST_PATH = Pattern.compile("/plans/([A-Za-z0-9_-]{22})/host/([A-Za-z0-9_-]{22})");

    @LocalServerPort
    private int port;

    @MockitoBean
    private GeocodingClient geocodingClient;

    @MockitoBean
    private WeatherClient weatherClient;

    private final HttpClient client = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    @BeforeEach
    void simulateApis() {
        // Town details from the local catalog (the geocoding API is "offline").
        when(geocodingClient.getLocation(anyInt())).thenThrow(new ResourceAccessException("offline"));
        // Every suggested town gets a suitable window tomorrow from 10 to 14 o'clock.
        when(weatherClient.fetchForecasts(anyList())).thenAnswer(invocation -> {
            List<?> places = invocation.getArgument(0);
            List<List<WeatherHour>> forecasts = new ArrayList<>();
            for (int i = 0; i < places.size(); i++) {
                forecasts.add(forecast());
            }
            return forecasts;
        });
    }

    private static List<WeatherHour> forecast() {
        LocalDate tomorrow = LocalDate.now(BERLIN).plusDays(1);
        OffsetDateTime start = LocalDate.now(BERLIN).atStartOfDay(BERLIN).toOffsetDateTime();
        List<WeatherHour> hours = new ArrayList<>();
        for (int hour = 0; hour < 7 * 24; hour++) {
            OffsetDateTime time = start.plusHours(hour);
            boolean good = time.toLocalDate().equals(tomorrow) && time.getHour() >= 10 && time.getHour() <= 14;
            hours.add(new WeatherHour(good ? 18.0 : 1.0, time, 5.0, 0.0, 0));
        }
        return hours;
    }

    private String baseUrl() {
        return "http://localhost:" + port;
    }

    private HttpResponse<String> get(String path, String... headers) throws Exception {
        // Like a browser: error pages are rendered as HTML.
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(baseUrl() + path))
                .header("Accept", "text/html")
                .timeout(Duration.ofSeconds(10)).GET();
        if (headers.length > 0) {
            request.headers(headers);
        }
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> post(String path, Map<String, String> form) throws Exception {
        String body = form.entrySet().stream()
                .map(entry -> URLEncoder.encode(entry.getKey(), StandardCharsets.UTF_8) + "="
                        + URLEncoder.encode(entry.getValue(), StandardCharsets.UTF_8))
                .collect(Collectors.joining("&"));
        return client.send(HttpRequest.newBuilder(URI.create(baseUrl() + path))
                        .timeout(Duration.ofSeconds(10))
                        .header("Content-Type", "application/x-www-form-urlencoded")
                        .POST(HttpRequest.BodyPublishers.ofString(body)).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private static String location(HttpResponse<?> response) {
        // A first redirect may carry a servlet session ID before cookies exist.
        return URI.create(response.headers().firstValue("location").orElseThrow()).getPath().split(";", 2)[0];
    }

    /** Creates a planning and returns its host path. */
    private String createPlanning() throws Exception {
        LocalDate today = LocalDate.now(BERLIN);
        Map<String, String> form = new LinkedHashMap<>();
        form.put("hostName", "Anna");
        form.put("activity", "CUSTOM");
        form.put("activityName", "Grillen");
        form.put("minDurationMinutes", "120");
        form.put("temperaturePreference", "MILD");
        form.put("windPreference", "WEAK");
        form.put("precipitationPreference", "DRY");
        form.put("startDate", today.toString());
        form.put("endDate", today.plusDays(2).toString());
        HttpResponse<String> created = post("/plans", form);
        assertEquals(302, created.statusCode());
        String hostPath = location(created);
        assertTrue(HOST_PATH.matcher(hostPath).matches(), hostPath);
        return hostPath;
    }

    private static String planningId(String hostPath) {
        Matcher matcher = HOST_PATH.matcher(hostPath);
        assertTrue(matcher.matches());
        return matcher.group(1);
    }

    private HttpResponse<String> join(String planningId, String name, String place) throws Exception {
        return post("/plans/" + planningId + "/join", Map.of("name", name, "place", place));
    }

    @Test
    void createJoinAndEvaluateAJointPlanning() throws Exception {
        String hostPath = createPlanning();
        String id = planningId(hostPath);
        String joinUrl = baseUrl() + "/plans/" + id;

        // C1: join link and QR code with this link
        HttpResponse<String> host = get(hostPath);
        assertEquals(200, host.statusCode());
        assertTrue(host.body().contains("value=\"" + joinUrl + "\""));
        assertTrue(host.body().contains(QrCodeSvg.render(joinUrl)));
        assertTrue(host.body().contains("Dieser Link funktioniert nur auf diesem Rechner"));
        assertTrue(host.body().contains("disabled"), "evaluation not possible yet");

        // C2: joining without account, with name and postal code or place name, usable on phones
        HttpResponse<String> guest = get("/plans/" + id);
        assertEquals(200, guest.statusCode());
        assertTrue(guest.body().contains("<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">"));
        assertTrue(guest.body().contains("Anna</span> lädt dich ein"));
        assertTrue(guest.body().contains("Ortsname oder Postleitzahl genügt"));
        assertFalse(guest.body().contains("Hauptnavigation"), "guests see no navigation to local pages");

        HttpResponse<String> ben = join(id, "Ben", "14467");
        assertEquals(302, ben.statusCode());
        assertEquals("/plans/" + id, location(ben));
        assertEquals(302, join(id, "Cem", "04109").statusCode());

        HttpResponse<String> duplicate = join(id, "ben", "04109");
        assertEquals(400, duplicate.statusCode());
        assertTrue(duplicate.body().contains("Den Namen „ben“ gibt es in dieser Planung schon"));
        assertEquals(400, join(id, "Dora", "00000").statusCode());

        host = get(hostPath);
        assertTrue(host.body().contains("Potsdam, Brandenburg"));
        assertTrue(host.body().contains("Leipzig, Sachsen"));
        assertTrue(host.body().contains("2 von höchstens 20"));

        // C3: evaluation with 1 to 3 real towns, weather ranking and distances per participant
        HttpResponse<String> evaluated = post(hostPath + "/evaluate", Map.of());
        assertEquals(302, evaluated.statusCode());

        for (String page : List.of(hostPath, "/plans/" + id)) {
            String body = get(page).body();
            assertTrue(body.contains("Vorschläge zwischen euren Startorten"), page);
            int suggestions = body.split("class=\"suggestion\"", -1).length - 1;
            assertTrue(suggestions >= 1 && suggestions <= 3, page + ": " + suggestions);
            assertTrue(body.contains("Weiteste Anreise"));
            assertTrue(body.matches("(?s).*distances__name\">Ben</span>\\s*<span class=\"distances__value\">\\d+ km.*"));
            assertTrue(body.matches("(?s).*distances__name\">Cem</span>\\s*<span class=\"distances__value\">\\d+ km.*"));
            assertTrue(body.contains("Rangliste: wo und wann es passt"));
            assertTrue(body.contains("10:00–14:00"));
        }
    }

    @Test
    void joinLinkAndQrCodeFollowTheForwardedAddress() throws Exception {
        String hostPath = createPlanning();
        String id = planningId(hostPath);
        String tunnelUrl = "https://lobby-test.trycloudflare.com/plans/" + id;

        // As sent by a tunnel such as cloudflared: public host and https in X-Forwarded-* headers.
        HttpResponse<String> host = get(hostPath,
                "X-Forwarded-Host", "lobby-test.trycloudflare.com",
                "X-Forwarded-Proto", "https",
                "X-Forwarded-For", "203.0.113.7");

        assertEquals(200, host.statusCode());
        assertTrue(host.body().contains("value=\"" + tunnelUrl + "\""), "join link uses the tunnel address");
        assertTrue(host.body().contains(QrCodeSvg.render(tunnelUrl)), "QR code contains the tunnel address");
        assertFalse(host.body().contains("http://localhost:" + port + "/plans/"));
        assertFalse(host.body().contains("Dieser Link funktioniert nur auf diesem Rechner"));

        // Port and path prefix of the proxy are respected as well.
        String withPort = get(hostPath,
                "X-Forwarded-Host", "planer.example.org",
                "X-Forwarded-Proto", "https",
                "X-Forwarded-Port", "8443",
                "X-Forwarded-Prefix", "/wetter").body();
        assertTrue(withPort.contains("value=\"https://planer.example.org:8443/wetter/plans/" + id + "\""));

        // Standard "Forwarded" header (RFC 7239).
        String forwarded = get(hostPath, "Forwarded", "proto=https;host=rfc.example.net").body();
        assertTrue(forwarded.contains("value=\"https://rfc.example.net/plans/" + id + "\""));

        // Without proxy headers the link is the local address.
        assertTrue(get(hostPath).body().contains("value=\"http://localhost:" + port + "/plans/" + id + "\""));
    }

    @Test
    void otherDevicesOnlyReachTheJointPlanning() throws Exception {
        String hostPath = createPlanning();
        String id = planningId(hostPath);
        String[] tunnel = {"X-Forwarded-For", "203.0.113.7", "X-Forwarded-Proto", "https"};

        HttpResponse<String> planning = get("/", tunnel);
        assertEquals(403, planning.statusCode());
        assertTrue(planning.body().contains("Nur auf dem Rechner des Hosts verfügbar"));
        assertEquals(403, get("/profiles", "Cf-Connecting-Ip", "203.0.113.8").statusCode());
        assertEquals(403, get("/compare", tunnel).statusCode());

        assertEquals(200, get("/plans/" + id, tunnel).statusCode());
        assertEquals(200, get("/plans/new", tunnel).statusCode());
        assertEquals(200, get(hostPath, tunnel).statusCode());
        assertEquals(200, get("/css/app.css", tunnel).statusCode());

        assertEquals(404, get("/plans/AAAAAAAAAAAAAAAAAAAAAA", tunnel).statusCode());
        assertEquals(404, get("/plans/" + id + "/host/AAAAAAAAAAAAAAAAAAAAAA", tunnel).statusCode());
        assertEquals(200, get("/compare").statusCode(), "local requests are not restricted");
    }

    @Test
    void creatingRejectsMissingNameAndInvalidPeriod() throws Exception {
        LocalDate today = LocalDate.now(BERLIN);
        Map<String, String> form = new LinkedHashMap<>();
        form.put("hostName", " ");
        form.put("activity", "CUSTOM");
        form.put("activityName", "");
        form.put("startDate", today.plusDays(3).toString());
        form.put("endDate", today.plusDays(1).toString());

        HttpResponse<String> response = post("/plans", form);
        assertEquals(400, response.statusCode());
        assertTrue(response.body().contains("Bitte gib deinen Namen ein."));
        assertTrue(response.body().contains("Bitte gib einen Namen für deine eigene Aktivität ein"));
        assertTrue(response.body().contains("Das Enddatum liegt vor dem Startdatum."));
    }
}
