package de.anton.wannpasstes;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Location comparison (round 4, part B): ranking, selecting a place,
 * validation and the batched weather request.
 */
@WebMvcTest(CompareController.class)
@Import({LocationComparisonService.class, TimeWindowService.class})
class CompareWebMvcTests {

    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    private static final int BERLIN_ID = 2950159;
    private static final int POTSDAM_ID = 2852458;

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private WeatherClient weatherClient;

    @MockitoBean
    private GeocodingClient geocodingClient;

    private LocalDate today;

    @BeforeEach
    void setUp() {
        today = LocalDate.now(ZONE);
        when(geocodingClient.getLocation(BERLIN_ID)).thenReturn(new GeocodingResponse.Location(
                BERLIN_ID, "Berlin", 52.52, 13.405, ZONE.getId(), "Deutschland", "Land Berlin"));
        when(geocodingClient.getLocation(POTSDAM_ID)).thenReturn(new GeocodingResponse.Location(
                POTSDAM_ID, "Potsdam", 52.4, 13.07, ZONE.getId(), "Deutschland", "Brandenburg"));
    }

    /** Hours from tomorrow 00:00 with the given hourly offsets suitable. */
    private List<WeatherHour> forecast(Set<Integer> good) {
        List<WeatherHour> hours = new ArrayList<>();
        OffsetDateTime first = today.plusDays(1).atStartOfDay(ZONE).toOffsetDateTime();
        for (int offset = 0; offset < 48; offset++) {
            OffsetDateTime time = first.plusHours(offset);
            boolean suitable = good.contains(offset);
            hours.add(new WeatherHour(suitable ? 18.0 : 0.0, time, 5.0, 0.0, 0));
        }
        return hours;
    }

    private String tomorrow() {
        return today.plusDays(1).toString();
    }

    @Test
    void showsEmptyStateWithoutSelectedLocations() throws Exception {
        mvc.perform(get("/compare"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Wo passt es am besten?")))
                .andExpect(content().string(containsString("Noch keine Orte ausgewählt")));

        verifyNoInteractions(weatherClient);
    }

    @Test
    void ranksLocationsByLongestWindow() throws Exception {
        when(weatherClient.fetchForecasts(anyList(), any()))
                .thenReturn(List.of(
                        forecast(Set.of(10, 11, 12, 13, 14, 15)),
                        forecast(Set.of(10, 11, 12))));

        MvcResult result = mvc.perform(get("/compare")
                        .param("locationIds", BERLIN_ID + "," + POTSDAM_ID)
                        .param("startDate", tomorrow())
                        .param("endDate", tomorrow()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Bestes Zeitfenster")))
                .andExpect(content().string(containsString("Zeitfenster ansehen")))
                .andReturn();

        @SuppressWarnings("unchecked")
        List<LocationComparisonService.PlaceResult> results =
                (List<LocationComparisonService.PlaceResult>) result.getModelAndView().getModel().get("results");
        assertEquals(2, results.size());
        assertEquals("Berlin", results.get(0).location().name());
        assertEquals(1, results.get(0).rank());
        assertEquals("Potsdam", results.get(1).location().name());
        assertEquals(2, results.get(1).rank());

        // Two locations, one shared time zone: one batched request.
        verify(weatherClient, times(1)).fetchForecasts(anyList(), any());
        verify(weatherClient, never()).fetchForecast(any(Double.class), any(Double.class), any());
    }

    @Test
    void selectingAPlaceShowsItsTimeline() throws Exception {
        when(weatherClient.fetchForecasts(anyList(), any()))
                .thenReturn(List.of(forecast(Set.of(10, 11, 12, 13)), forecast(Set.of(10, 11))));

        MvcResult result = mvc.perform(get("/compare")
                        .param("locationIds", BERLIN_ID + "," + POTSDAM_ID)
                        .param("selected", String.valueOf(POTSDAM_ID))
                        .param("startDate", tomorrow())
                        .param("endDate", tomorrow()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Zeitfenster in Potsdam")))
                .andExpect(model().attributeExists("selectedResult"))
                .andReturn();

        LocationComparisonService.PlaceResult selected =
                (LocationComparisonService.PlaceResult) result.getModelAndView().getModel().get("selectedResult");
        assertEquals(POTSDAM_ID, selected.location().id());
        assertEquals(1, selected.view().windowCount());
    }

    @Test
    void rejectsFewerThanTwoLocations() throws Exception {
        mvc.perform(get("/compare").param("locationIds", String.valueOf(BERLIN_ID)))
                .andExpect(status().isBadRequest())
                .andExpect(content().string(containsString("mindestens zwei Orte")));

        verifyNoInteractions(weatherClient);
    }

    @Test
    void rejectsDuplicateLocations() throws Exception {
        mvc.perform(get("/compare").param("locationIds", BERLIN_ID + "," + BERLIN_ID))
                .andExpect(status().isBadRequest())
                .andExpect(content().string(containsString("nur einmal vorkommen")));

        verifyNoInteractions(weatherClient);
    }

    @Test
    void rejectsMoreThanFiveLocations() throws Exception {
        mvc.perform(get("/compare").param("locationIds", "1,2,3,4,5,6"))
                .andExpect(status().isBadRequest())
                .andExpect(content().string(containsString("höchstens fünf Orte")));

        verifyNoInteractions(weatherClient);
    }

    @Test
    void rejectsInvalidLocationIds() throws Exception {
        mvc.perform(get("/compare").param("locationIds", BERLIN_ID + ",abc"))
                .andExpect(status().isBadRequest())
                .andExpect(content().string(containsString("ungültig")))
                .andExpect(content().string(not(containsString("Whitelabel"))));

        verifyNoInteractions(weatherClient);
    }

    @Test
    void rejectsUnknownActivityValueAndBlankCustomName() throws Exception {
        when(weatherClient.fetchForecasts(anyList(), any()))
                .thenReturn(List.of(forecast(Set.of()), forecast(Set.of())));

        mvc.perform(get("/compare")
                        .param("locationIds", BERLIN_ID + "," + POTSDAM_ID)
                        .param("activity", "FLYING"))
                .andExpect(status().isBadRequest())
                .andExpect(content().string(containsString("Ungültige Eingabe")));

        mvc.perform(get("/compare")
                        .param("locationIds", BERLIN_ID + "," + POTSDAM_ID)
                        .param("activity", "CUSTOM")
                        .param("customActivityName", "  "))
                .andExpect(status().isBadRequest())
                .andExpect(content().string(containsString("Namen für deine eigene Aktivität")));
    }

    @Test
    void usesFreeActivityNameInTheComparison() throws Exception {
        when(weatherClient.fetchForecasts(anyList(), any()))
                .thenReturn(List.of(forecast(Set.of(10, 11)), forecast(Set.of())));

        mvc.perform(get("/compare")
                        .param("locationIds", BERLIN_ID + "," + POTSDAM_ID)
                        .param("activity", "CUSTOM")
                        .param("customActivityName", "Grillen")
                        .param("startDate", tomorrow()))
                .andExpect(status().isOk())
                .andExpect(model().attribute("activityLabel", "Grillen"))
                .andExpect(content().string(containsString("Grillen")));
    }
}
