package de.anton.wannpasstes;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.client.ResourceAccessException;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Host and participant pages of a shared planning (round 4, part C and D1).
 */
@WebMvcTest({LobbyController.class, JoinController.class})
@Import({PublicUrlResolver.class, QrCodeService.class})
class LobbyWebMvcTests {

    private static final String TOKEN = "AbCdEfGhIjKlMnOpQrStUv";
    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private PlanningService planningService;

    @MockitoBean
    private PlanningEvaluationService evaluationService;

    @MockitoBean
    private StartLocationService startLocationService;

    private Planning planning;

    @BeforeEach
    void setUp() {
        planning = planning(0);
        when(planningService.find(TOKEN)).thenReturn(planning);
    }

    private Planning planning(int participants) {
        LocalDate today = LocalDate.now(ZONE);
        Planning planning = new Planning(
                TOKEN, "Grillabend im Park", Activity.WALKING, null, 60,
                TemperaturePreference.MILD, WindPreference.WEAK,
                PrecipitationPreference.LIGHT_DRIZZLE,
                new SearchPeriod(today, today.plusDays(1)), Instant.now());
        if (participants >= 1) {
            planning.addParticipant("Anna", "Kiel", 54.32, 10.13, 1, ZONE.getId(), Instant.now());
        }
        if (participants >= 2) {
            planning.addParticipant("Ben", "München", 48.14, 11.58, 2, ZONE.getId(), Instant.now());
        }
        return planning;
    }

    @Test
    void createsAPlanningAndRedirectsToTheHostView() throws Exception {
        Planning created = planning(0);
        when(planningService.create(any(), any(), any(), anyInt(), any(), any(), any(), any(), any()))
                .thenReturn(created);

        mvc.perform(post("/lobby")
                        .param("hostName", "  Grillabend im Park  ")
                        .param("activity", "WALKING")
                        .param("minDurationMinutes", "90")
                        .param("temperaturePreference", "WARM")
                        .param("windPreference", "MODERATE")
                        .param("precipitationPreference", "DRY"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/lobby/" + TOKEN));
    }

    @Test
    void rejectsAnEmptyHostName() throws Exception {
        mvc.perform(post("/lobby").param("hostName", "  "))
                .andExpect(status().isBadRequest())
                .andExpect(content().string(containsString("Namen mit 1 bis 60 Zeichen")));

        verify(planningService, never()).create(any(), any(), any(), anyInt(), any(), any(), any(), any(), any());
    }

    @Test
    void rejectsABlankCustomActivityName() throws Exception {
        mvc.perform(post("/lobby")
                        .param("hostName", "Grillabend")
                        .param("activity", "CUSTOM")
                        .param("customActivityName", " "))
                .andExpect(status().isBadRequest())
                .andExpect(content().string(containsString("Namen für deine eigene Aktivität")));
    }

    @Test
    void rejectsAnEndDateBeforeTheStartDate() throws Exception {
        mvc.perform(post("/lobby")
                        .param("hostName", "Grillabend")
                        .param("startDate", LocalDate.now(ZONE).plusDays(2).toString())
                        .param("endDate", LocalDate.now(ZONE).toString()))
                .andExpect(status().isBadRequest())
                .andExpect(content().string(containsString("Enddatum liegt vor dem Startdatum")));
    }

    @Test
    void joinLinkFollowsForwardedHeaders() throws Exception {
        mvc.perform(get("/lobby/" + TOKEN)
                        .header("X-Forwarded-Proto", "https")
                        .header("X-Forwarded-Host", "random-words.trycloudflare.com"))
                .andExpect(status().isOk())
                .andExpect(model().attribute("joinUrl",
                        "https://random-words.trycloudflare.com/join/" + TOKEN))
                .andExpect(content().string(containsString(
                        "https://random-words.trycloudflare.com/join/" + TOKEN)))
                .andExpect(content().string(containsString("/lobby/" + TOKEN + "/qr.png")))
                .andExpect(content().string(containsString("Teilnehmende")));
    }

    @Test
    void joinLinkFollowsStandardForwardedHeader() throws Exception {
        mvc.perform(get("/lobby/" + TOKEN)
                        .header("Forwarded", "for=192.0.2.60;proto=https;host=meet.example.com:8443"))
                .andExpect(status().isOk())
                .andExpect(model().attribute("joinUrl",
                        "https://meet.example.com:8443/join/" + TOKEN));
    }

    @Test
    void servesTheQrCodeAsPng() throws Exception {
        MvcResult result = mvc.perform(get("/lobby/" + TOKEN + "/qr.png"))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_PNG))
                .andReturn();

        MockHttpServletResponse response = result.getResponse();
        byte[] png = response.getContentAsByteArray();
        assertTrue(png.length > 100);
        assertEquals((byte) 0x89, png[0]);
    }

    @Test
    void startsTheEvaluationOnlyWithTwoParticipants() throws Exception {
        mvc.perform(post("/lobby/" + TOKEN + "/evaluate"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/lobby/" + TOKEN))
                .andExpect(flash().attributeExists("hostError"));

        verify(planningService, never()).startEvaluation(any(), any());

        Planning withTwo = planning(2);
        when(planningService.find(TOKEN)).thenReturn(withTwo);

        mvc.perform(post("/lobby/" + TOKEN + "/evaluate"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/lobby/" + TOKEN + "#auswertung"));

        verify(planningService).startEvaluation(eq(TOKEN), any(Instant.class));
    }

    @Test
    void showsAnExpiredPlanningAsGone() throws Exception {
        when(planningService.find(TOKEN)).thenThrow(new PlanningExpiredException(TOKEN));

        mvc.perform(get("/lobby/" + TOKEN))
                .andExpect(status().isGone())
                .andExpect(content().string(containsString("Planung abgelaufen")));
    }

    @Test
    void showsAnUnknownPlanningAsNotFound() throws Exception {
        when(planningService.find("unknown")).thenThrow(new PlanningNotFoundException("unknown"));

        mvc.perform(get("/join/unknown"))
                .andExpect(status().isNotFound())
                .andExpect(content().string(containsString("Planung nicht gefunden")));
    }

    @Test
    void joinPageNeedsOnlyNameAndPlace() throws Exception {
        mvc.perform(get("/join/" + TOKEN))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Beitreten")))
                .andExpect(content().string(containsString("Ortsname oder Postleitzahl")))
                .andExpect(content().string(containsString("Ein Konto brauchst du nicht")));
    }

    @Test
    void joiningStoresTheParticipantAndRedirects() throws Exception {
        when(startLocationService.resolve("Potsdam")).thenReturn(Optional.of(
                new PostalCodeClient.StartPlace("Potsdam", "Brandenburg", 52.4, 13.07, ZONE.getId())));
        when(planningService.addParticipant(eq(TOKEN), eq("Anna"), any(), any())).thenReturn(planning);

        mvc.perform(post("/join/" + TOKEN)
                        .param("participantName", "  Anna ")
                        .param("place", "Potsdam"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/join/" + TOKEN))
                .andExpect(flash().attributeExists("joinedMessage"));

        verify(planningService).addParticipant(eq(TOKEN), eq("Anna"), any(PostalCodeClient.StartPlace.class),
                any(Instant.class));
    }

    @Test
    void joinRejectsAnEmptyNameWithoutResolvingThePlace() throws Exception {
        mvc.perform(post("/join/" + TOKEN)
                        .param("participantName", " ")
                        .param("place", "Potsdam"))
                .andExpect(status().isBadRequest())
                .andExpect(content().string(containsString("Bitte gib einen Namen")));

        verifyNoInteractions(startLocationService);
    }

    @Test
    void joinExplainsAnUnknownPlace() throws Exception {
        when(startLocationService.resolve("Xyzzy")).thenReturn(Optional.empty());

        mvc.perform(post("/join/" + TOKEN)
                        .param("participantName", "Anna")
                        .param("place", "Xyzzy"))
                .andExpect(status().isBadRequest())
                .andExpect(content().string(containsString("wurde kein Ort gefunden")));
    }

    @Test
    void joinReportsAnUnavailablePlaceService() throws Exception {
        when(startLocationService.resolve("Potsdam")).thenThrow(new ResourceAccessException("timeout"));

        mvc.perform(post("/join/" + TOKEN)
                        .param("participantName", "Anna")
                        .param("place", "Potsdam"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(content().string(containsString("Ort konnte gerade nicht geprüft werden")));
    }

    @Test
    void joinLinkShowsTheEvaluationWhenStarted() throws Exception {
        Planning withTwo = planning(2);
        withTwo.startEvaluation(Instant.now());
        when(planningService.find(TOKEN)).thenReturn(withTwo);

        ResultView view = ResultView.of(List.of(), withTwo.period(), ZONE, OffsetDateTime.now(ZONE));
        PlanningEvaluationService.CandidateResult candidate =
                new PlanningEvaluationService.CandidateResult(
                        new LargerPlaces.Place("Erfurt", "DE", 50.98, 11.03, 214_000, ZONE.getId()),
                        view, null,
                        List.of(new PlanningEvaluationService.ParticipantDistance("Anna", 240.2, "240,2 km")),
                        0, 0, 240.2, 1);
        when(evaluationService.evaluate(withTwo)).thenReturn(
                new PlanningEvaluationService.Evaluation(List.of(candidate), "am 01.12."));

        mvc.perform(get("/join/" + TOKEN))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Treffpunkt-Vorschläge")))
                .andExpect(content().string(containsString("Erfurt")))
                .andExpect(content().string(containsString("240,2 km")))
                .andExpect(content().string(containsString("Luftlinie ab Anna")));
    }
}
