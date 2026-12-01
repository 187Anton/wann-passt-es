package de.anton.wannpasstes;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.client.ResourceAccessException;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Comparison of several places: ranking (B1), selecting a place (B2) and invalid input (B3). */
@WebMvcTest(CompareController.class)
@Import({PlaceComparisonService.class, TimeWindowService.class, PlaceResolver.class, PostalCodeCatalog.class})
class CompareWebMvcTests {

    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private WeatherClient weatherClient;

    @MockitoBean
    private GeocodingClient geocodingClient;

    private LocalDate tomorrow;

    private static GeocodingResponse.Location location(int id, String name, String region, double lat, double lon) {
        return new GeocodingResponse.Location(id, name, lat, lon, ZONE.getId(), "Deutschland", region, "DE", 50_000L);
    }

    @BeforeEach
    void setUp() {
        tomorrow = LocalDate.now(ZONE).plusDays(1);
        when(geocodingClient.search(anyString(), anyInt())).thenReturn(List.of());
        when(geocodingClient.search(eq("Potsdam"), anyInt())).thenReturn(List.of(
                location(2852458, "Potsdam", "Brandenburg", 52.40, 13.07)));
        when(geocodingClient.search(eq("Werder"), anyInt())).thenReturn(List.of(
                location(2811698, "Werder (Havel)", "Brandenburg", 52.38, 12.93)));
        when(geocodingClient.search(eq("Brandenburg an der Havel"), anyInt())).thenReturn(List.of(
                location(2945024, "Brandenburg an der Havel", "Brandenburg", 52.42, 12.53)));
        when(geocodingClient.search(eq("Neustadt"), anyInt())).thenReturn(List.of(
                location(1, "Neustadt", "Sachsen", 51.02, 14.21),
                location(2, "Neustadt", "Hessen", 50.85, 9.12)));
    }

    /** Forecast where the hours {@code from}–{@code to} of tomorrow are suitable. */
    private List<WeatherHour> forecast(int from, int to) {
        List<WeatherHour> hours = new ArrayList<>();
        OffsetDateTime start = LocalDate.now(ZONE).atStartOfDay(ZONE).toOffsetDateTime();
        for (int hour = 0; hour < 7 * 24; hour++) {
            OffsetDateTime time = start.plusHours(hour);
            boolean good = time.toLocalDate().equals(tomorrow) && time.getHour() >= from && time.getHour() <= to;
            hours.add(new WeatherHour(good ? 18.0 : 1.0, time, 5.0, 0.0, 0));
        }
        return hours;
    }

    @Test
    void ranksPlaceAndTimeWindowAcrossAllPlaces() throws Exception {
        when(weatherClient.fetchForecasts(anyList())).thenReturn(List.of(forecast(10, 12), forecast(9, 15)));

        mvc.perform(get("/compare")
                        .param("place", "Potsdam", "Werder", "", "", "")
                        .param("startDate", tomorrow.toString())
                        .param("endDate", tomorrow.toString())
                        .param("activity", "CUSTOM")
                        .param("activityName", "Picknick"))
                .andExpect(status().isOk())
                .andExpect(content().string(allOf(
                        containsString("Rangliste: wo und wann es passt"),
                        containsString("Platz 1: "),
                        containsString("Werder (Havel)"),
                        containsString("09:00–15:00"),
                        containsString("10:00–12:00"),
                        containsString("Picknick"),
                        // selecting a place opens the planning page for it with the same search
                        containsString("href=\"/?activity=CUSTOM&amp;activityName=Picknick&amp;minDurationMinutes=60"),
                        containsString("&amp;locationId=2811698\">Ort auswählen"))));

        // one bundled weather request for both places
        verify(weatherClient, times(1)).fetchForecasts(anyList());
    }

    @Test
    void acceptsPostalCodesAndShowsWhichPlaceWasRecognised() throws Exception {
        when(weatherClient.fetchForecasts(anyList())).thenReturn(List.of(forecast(10, 12), forecast(9, 15)));

        mvc.perform(get("/compare").param("place", "14467", "14770"))
                .andExpect(status().isOk())
                .andExpect(content().string(allOf(
                        containsString("Potsdam"),
                        containsString("Brandenburg an der Havel"),
                        containsString("Brandenburg, Deutschland"))));
    }

    @Test
    void needsAtLeastTwoPlaces() throws Exception {
        mvc.perform(get("/compare").param("place", "Potsdam", "", ""))
                .andExpect(status().isBadRequest())
                .andExpect(content().string(containsString("Bitte gib mindestens 2 Orte an")));
        verify(weatherClient, never()).fetchForecasts(anyList());
    }

    @Test
    void rejectsMoreThanFivePlaces() throws Exception {
        mvc.perform(get("/compare").param("place", "Potsdam", "Werder", "Berlin", "Leipzig", "Dresden", "Halle"))
                .andExpect(status().isBadRequest())
                .andExpect(content().string(containsString("Bitte vergleiche höchstens 5 Orte. Du hast 6 angegeben.")));
        verify(weatherClient, never()).fetchForecasts(anyList());
    }

    @Test
    void rejectsDuplicatePlaces() throws Exception {
        mvc.perform(get("/compare").param("place", "Potsdam", "potsdam"))
                .andExpect(status().isBadRequest())
                .andExpect(content().string(containsString("Dieser Ort steht schon in Feld 1.")));

        // the same town written differently
        mvc.perform(get("/compare").param("place", "Potsdam", "14467"))
                .andExpect(status().isBadRequest())
                .andExpect(content().string(containsString("„Potsdam“ ist schon in Feld 1 enthalten.")));
        verify(weatherClient, never()).fetchForecasts(anyList());
    }

    @Test
    void reportsUnknownPlaces() throws Exception {
        mvc.perform(get("/compare").param("place", "Potsdam", "Xyzzyborg"))
                .andExpect(status().isBadRequest())
                .andExpect(content().string(allOf(
                        containsString("Zu „Xyzzyborg“ wurde kein Ort gefunden."),
                        containsString("aria-invalid=\"true\""))));
        verify(weatherClient, never()).fetchForecasts(anyList());
    }

    @Test
    void offersAChoiceForAmbiguousNamesAndUsesTheChosenPlace() throws Exception {
        mvc.perform(get("/compare").param("place", "Potsdam", "Neustadt"))
                .andExpect(status().isOk())
                .andExpect(content().string(allOf(
                        containsString("Mehrere Orte passen zu „Neustadt“"),
                        containsString("name=\"choice1\" value=\"Neustadt, Sachsen\""),
                        containsString("name=\"choice1\" value=\"Neustadt, Hessen\""),
                        not(containsString("Platz 1: ")))));
        verify(weatherClient, never()).fetchForecasts(anyList());

        when(weatherClient.fetchForecasts(anyList())).thenReturn(List.of(forecast(10, 12), forecast(9, 15)));
        mvc.perform(get("/compare").param("place", "Potsdam", "Neustadt").param("choice1", "Neustadt, Hessen")
                        .param("startDate", tomorrow.toString()).param("endDate", tomorrow.toString()))
                .andExpect(status().isOk())
                .andExpect(content().string(allOf(
                        containsString("value=\"Neustadt, Hessen\""),
                        containsString("Platz 1: "))));
    }

    @Test
    void showsAFriendlyMessageWhenTheGeocodingApiFails() throws Exception {
        when(geocodingClient.search(eq("Potsdam"), anyInt())).thenThrow(new ResourceAccessException("offline"));

        mvc.perform(get("/compare").param("place", "Potsdam", "Werder"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(content().string(containsString("Die Ortssuche ist gerade nicht verfügbar")));
    }

    @Test
    void showsTheFormWithoutSearchingWhenNothingWasEntered() throws Exception {
        mvc.perform(get("/compare"))
                .andExpect(status().isOk())
                .andExpect(content().string(allOf(
                        containsString("Mehrere Orte auf einen Blick"),
                        containsString("id=\"place4\""))));
        verify(geocodingClient, never()).search(anyString(), anyInt());
    }
}
