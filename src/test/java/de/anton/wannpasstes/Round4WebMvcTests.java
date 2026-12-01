package de.anton.wannpasstes;

import com.google.zxing.BinaryBitmap;
import com.google.zxing.RGBLuminanceSource;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import javax.imageio.ImageIO;
import java.io.ByteArrayInputStream;
import java.time.LocalDate;
import java.util.Base64;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.IntStream;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:round4-web",
        "server.forward-headers-strategy=framework"
})
@AutoConfigureMockMvc
class Round4WebMvcTests {

    private static final GeocodingResponse.Location BERLIN = place(2950159, "Berlin", 52.52, 13.41);
    private static final GeocodingResponse.Location LEIPZIG = place(2879139, "Leipzig", 51.34, 12.37);

    @Autowired
    private MockMvc mvc;

    @Autowired
    private SearchProfileRepository profiles;

    @MockitoBean
    private WeatherClient weather;

    @MockitoBean
    private GeocodingClient geocoding;

    private LocalDate tomorrow;

    @BeforeEach
    void prepareForecast() {
        tomorrow = LocalDate.now(BERLIN.zone()).plusDays(1);
        when(geocoding.getLocation(BERLIN.id())).thenReturn(BERLIN);
        when(geocoding.getLocation(LEIPZIG.id())).thenReturn(LEIPZIG);
        when(geocoding.searchPlaces("Berlin")).thenReturn(List.of(BERLIN));
        when(geocoding.searchPlaces("04109")).thenReturn(List.of(LEIPZIG));
        when(weather.fetchForecast(anyDouble(), anyDouble(), any())).thenReturn(hours(BERLIN, 4));
        when(weather.fetchForecasts(anyList())).thenAnswer(call -> {
            List<GeocodingResponse.Location> places = call.getArgument(0);
            return IntStream.range(0, places.size()).mapToObj(index -> hours(places.get(index), index + 3)).toList();
        });
    }

    @Test
    void customActivitySurvivesSearchLocationChangeProfileSaveAndEdit() throws Exception {
        mvc.perform(get("/").param("customActivity", "  Grillen & Essen + Musik  ")
                        .param("startDate", tomorrow.toString()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Grillen &amp; Essen + Musik in Berlin")));

        when(geocoding.search("Leipzig")).thenReturn(List.of(LEIPZIG));
        mvc.perform(get("/locations").param("query", "Leipzig").param("customActivity", "Grillen + Essen"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("customActivity=Grillen%20%2B%20Essen")));

        mvc.perform(post("/profiles")
                        .param("locationId", Integer.toString(BERLIN.id())).param("locationName", "Berlin")
                        .param("activity", "WALKING").param("customActivity", " Grillen & Essen ")
                        .param("minDurationMinutes", "60").param("profileName", "R4 Abendplan")
                        .param("temperaturePreference", "MILD").param("windPreference", "WEAK")
                        .param("precipitationPreference", "DRY"))
                .andExpect(status().is3xxRedirection());
        var profile = profiles.findAll().stream()
                .filter(row -> row.getName().equals("R4 Abendplan")).findFirst().orElseThrow();
        try {
            assertEquals("Grillen & Essen", profile.getActivityLabel());
            assertEquals(Activity.WALKING, profile.getActivity());
            mvc.perform(get("/profiles"))
                    .andExpect(status().isOk())
                    .andExpect(content().string(containsString("Grillen &amp; Essen")))
                    .andExpect(content().string(containsString("customActivity=Grillen")));
            mvc.perform(get("/profiles/{id}/edit", profile.getId()))
                    .andExpect(status().isOk())
                    .andExpect(content().string(containsString("value=\"Grillen &amp; Essen\"")));
            mvc.perform(post("/profiles/{id}/edit", profile.getId())
                            .param("locationId", Integer.toString(LEIPZIG.id())).param("locationName", "Leipzig")
                            .param("activity", "HIKING").param("customActivity", "")
                            .param("minDurationMinutes", "60").param("profileName", "R4 Abendplan")
                            .param("temperaturePreference", "MILD").param("windPreference", "WEAK")
                            .param("precipitationPreference", "DRY"))
                    .andExpect(status().is3xxRedirection());
            assertEquals("Wandern", profiles.findById(profile.getId()).orElseThrow().getActivityLabel());
        } finally {
            profiles.deleteById(profile.getId());
        }
    }

    @Test
    void compareRendersRankingAndSelectableTimelines() throws Exception {
        var result = mvc.perform(get("/compare").param("locationIds", "2950159", "2879139")
                        .param("action", "compare").param("customActivity", "Wetterrunde")
                        .param("startDate", tomorrow.toString()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Wetterrunde")))
                .andExpect(content().string(containsString("href=\"#place-2879139\"")))
                .andExpect(content().string(containsString("id=\"place-2950159\"")))
                .andExpect(content().string(containsString("id=\"place-2879139\"")))
                .andReturn();
        var comparison = (WeatherComparison.Result) result.getModelAndView().getModel().get("comparison");
        assertEquals(LEIPZIG, comparison.ranking().getFirst().place());
    }

    @Test
    void refusesInvalidDuplicateAndExcessPlacesBeforeWeatherRequest() throws Exception {
        mvc.perform(get("/compare").param("action", "compare").param("locationIds", "2950159", "x"))
                .andExpect(status().isBadRequest())
                .andExpect(content().string(containsString("gültigen Ort")));
        mvc.perform(get("/compare").param("action", "compare").param("locationIds", "2950159", "2950159"))
                .andExpect(status().isBadRequest())
                .andExpect(content().string(containsString("jeden Ort nur einmal")));
        mvc.perform(get("/compare").param("action", "compare").param("locationIds", "1", "2", "3", "4", "5", "6"))
                .andExpect(status().isBadRequest())
                .andExpect(content().string(containsString("höchstens fünf")));
        mvc.perform(get("/compare").param("action", "compare").param("locationIds", "2950159", "99999999"))
                .andExpect(status().isBadRequest())
                .andExpect(content().string(containsString("gültigen Ort")));
        verifyNoInteractions(weather);
    }

    @Test
    void guestsJoinWithNameAndCityOrPostalCodeAndSeePublishedResult() throws Exception {
        var host = createLobby();
        String invite = host.path().replace("/host", "/join");
        String evaluate = host.path().replace("/host", "/evaluate");
        mvc.perform(get(host.path()))
                .andExpect(status().isNotFound());
        mvc.perform(post(evaluate))
                .andExpect(status().isNotFound());

        String token = hostToken(host);
        mvc.perform(post(evaluate).session(host.session()).param("ownerToken", token))
                .andExpect(status().isBadRequest())
                .andExpect(content().string(containsString("mindestens zwei Personen")));

        join(invite, "Kim", "Berlin", BERLIN);
        join(invite, "Robin", "04109", LEIPZIG);
        mvc.perform(get(host.path()).session(host.session()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Teilnehmende (2)")))
                .andExpect(content().string(containsString("Kim")))
                .andExpect(content().string(containsString("Leipzig")));

        mvc.perform(post(evaluate).session(host.session()).param("ownerToken", token))
                .andExpect(status().is3xxRedirection());
        mvc.perform(get(invite))
                .andExpect(status().isOk())
                .andExpect(header().string("Referrer-Policy", "no-referrer"))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(content().string(containsString("Vorgeschlagene Treffpunkte")))
                .andExpect(content().string(containsString("Wittenberg")))
                .andExpect(content().string(containsString("Passende Zeitfenster im Vergleich")))
                .andExpect(content().string(containsString(">Kim</dt>")))
                .andExpect(content().string(containsString(">Robin</dt>")))
                .andExpect(content().string(containsString(" km</dd>")))
                .andExpect(content().string(not(containsString("04109"))))
                .andExpect(content().string(not(containsString(token))));
    }

    @Test
    void localAndForwardedUrlsMatchTheDecodedQrCode() throws Exception {
        var host = createLobby();
        String local = mvc.perform(get("http://localhost:8081" + host.path()).session(host.session()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String forwarded = mvc.perform(get("http://localhost:8081" + host.path()).session(host.session())
                        .header("X-Forwarded-Host", "planung.example")
                        .header("X-Forwarded-Proto", "https")
                        .header("X-Forwarded-Port", "443")
                        .header("X-Forwarded-Prefix", "/wetter"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String invite = host.path().replace("/host", "/join");
        assertInvite(local, "http://localhost:8081" + invite);
        assertInvite(forwarded, "https://planung.example/wetter" + invite);
    }

    private Host createLobby() throws Exception {
        MvcResult result = mvc.perform(post("/groups")
                        .param("hostName", "Alex").param("customActivity", "Grillen")
                        .param("startDate", tomorrow.toString()).param("endDate", tomorrow.toString()))
                .andExpect(status().is3xxRedirection()).andReturn();
        String path = result.getResponse().getRedirectedUrl();
        assertNotNull(path);
        assertTrue(path.matches("/groups/[a-f0-9-]{36}/host"));
        return new Host(path, (MockHttpSession) result.getRequest().getSession(false));
    }

    private String hostToken(Host host) throws Exception {
        String html = mvc.perform(get(host.path()).session(host.session()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        var matcher = Pattern.compile("name=\"ownerToken\" value=\"([^\"]+)\"").matcher(html);
        assertTrue(matcher.find());
        return matcher.group(1);
    }

    private void join(String invite, String name, String query, GeocodingResponse.Location place) throws Exception {
        mvc.perform(post(invite).param("name", name).param("query", query))
                .andExpect(status().isOk())
                .andExpect(model().attribute("matches", List.of(place)))
                .andExpect(content().string(containsString("Startort auswählen")));
        mvc.perform(post(invite).param("name", name).param("query", query)
                        .param("placeId", Integer.toString(place.id())))
                .andExpect(status().is3xxRedirection())
                .andExpect(header().string("Location", invite));
    }

    private static void assertInvite(String html, String expected) throws Exception {
        assertTrue(Pattern.compile("id=\"invite-link\"[^>]*>" + Pattern.quote(expected) + "</textarea>")
                .matcher(html).find(), html);
        var match = Pattern.compile("src=\"data:image/png;base64,([^\"]+)\"").matcher(html);
        assertTrue(match.find());
        var image = ImageIO.read(new ByteArrayInputStream(Base64.getDecoder().decode(match.group(1))));
        int width = image.getWidth();
        int height = image.getHeight();
        var luminance = new RGBLuminanceSource(width, height, image.getRGB(0, 0, width, height, null, 0, width));
        assertEquals(expected, new QRCodeReader().decode(new BinaryBitmap(new HybridBinarizer(luminance))).getText());
    }

    private List<WeatherHour> hours(GeocodingResponse.Location place, int points) {
        return IntStream.range(0, points)
                .mapToObj(index -> new WeatherHour(18, tomorrow.atTime(10 + index, 0)
                        .atZone(place.zone()).toOffsetDateTime(), 5, 0, 0))
                .toList();
    }

    private static GeocodingResponse.Location place(int id, String name, double lat, double lon) {
        return new GeocodingResponse.Location(id, name, lat, lon, "Europe/Berlin", "Deutschland", name, "PPLA");
    }

    private record Host(String path, MockHttpSession session) {
    }
}
