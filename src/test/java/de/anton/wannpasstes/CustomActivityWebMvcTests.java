package de.anton.wannpasstes;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Sort;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** A custom activity can be used for a search and saved in a search profile (A1). */
@WebMvcTest({MainpageController.class, SearchProfileController.class, SearchProfileEditController.class})
@Import(TimeWindowService.class)
class CustomActivityWebMvcTests {

    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private WeatherClient weatherClient;

    @MockitoBean
    private GeocodingClient geocodingClient;

    @MockitoBean
    private SearchProfileRepository repository;

    @BeforeEach
    void setUp() {
        when(geocodingClient.getLocation(anyInt())).thenReturn(new GeocodingResponse.Location(
                2852458, "Potsdam", 52.4, 13.07, ZONE.getId(), "Deutschland", "Brandenburg"));
        when(weatherClient.fetchForecast(anyDouble(), anyDouble(), any())).thenReturn(List.of());
    }

    @Test
    void searchUsesTheCustomActivityName() throws Exception {
        mvc.perform(get("/")
                        .param("locationId", "2852458")
                        .param("activity", "CUSTOM")
                        .param("activityName", "Essen gehen")
                        .param("temperaturePreference", "WARM"))
                .andExpect(status().isOk())
                .andExpect(model().attribute("activity", Activity.CUSTOM))
                .andExpect(model().attribute("activityName", "Essen gehen"))
                .andExpect(model().attribute("temperaturePreference", TemperaturePreference.WARM))
                .andExpect(content().string(allOf(
                        containsString("Essen gehen in Potsdam"),
                        containsString("<option value=\"CUSTOM\" selected=\"selected\">Eigene Aktivität …</option>"),
                        containsString("name=\"activityName\" maxlength=\"60\""),
                        // the location search keeps the custom activity
                        containsString("<input type=\"hidden\" name=\"activityName\" value=\"Essen gehen\">"))));
    }

    @Test
    void templateSelectsCustomActivityWithPresetWishes() throws Exception {
        mvc.perform(get("/").param("template", "BARBECUE").param("windPreference", "ANY"))
                .andExpect(status().isOk())
                .andExpect(model().attribute("activity", Activity.CUSTOM))
                .andExpect(model().attribute("activityName", "Grillen"))
                .andExpect(model().attribute("temperaturePreference", TemperaturePreference.MILD))
                .andExpect(model().attribute("windPreference", WindPreference.WEAK))
                .andExpect(model().attribute("precipitationPreference", PrecipitationPreference.DRY))
                .andExpect(content().string(containsString("Grillen in Potsdam")));
    }

    @Test
    void customActivityWithoutNameShowsAHintButStillSearches() throws Exception {
        mvc.perform(get("/").param("activity", "CUSTOM"))
                .andExpect(status().isOk())
                .andExpect(content().string(allOf(
                        containsString("Eigene Aktivität in Potsdam"),
                        containsString("Bitte gib einen Namen für deine eigene Aktivität ein"))));
        verify(weatherClient).fetchForecast(anyDouble(), anyDouble(), any());
    }

    @Test
    void savesProfileWithCustomActivity() throws Exception {
        mvc.perform(post("/profiles")
                        .param("profileName", "Grillabend")
                        .param("locationId", "2852458")
                        .param("locationName", "Potsdam")
                        .param("activity", "CUSTOM")
                        .param("activityName", " Grillen ")
                        .param("minDurationMinutes", "120")
                        .param("temperaturePreference", "WARM")
                        .param("windPreference", "WEAK")
                        .param("precipitationPreference", "DRY"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/profiles"));

        ArgumentCaptor<SearchProfile> saved = ArgumentCaptor.forClass(SearchProfile.class);
        verify(repository).save(saved.capture());
        assertEquals(Activity.CUSTOM, saved.getValue().getActivity());
        assertEquals("Grillen", saved.getValue().getCustomActivityName());
    }

    @Test
    void rejectsCustomActivityProfileWithoutName() throws Exception {
        mvc.perform(post("/profiles")
                        .param("profileName", "Ohne Namen")
                        .param("locationId", "2852458")
                        .param("activity", "CUSTOM")
                        .param("activityName", "  ")
                        .param("minDurationMinutes", "60")
                        .param("temperaturePreference", "MILD")
                        .param("windPreference", "WEAK")
                        .param("precipitationPreference", "DRY"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("profileError",
                        "Bitte gib einen Namen für deine eigene Aktivität ein, z. B. „Grillen“."));
        verify(repository, never()).save(any());
    }

    @Test
    void profileListShowsAndUsesTheCustomActivity() throws Exception {
        SearchProfile profile = new SearchProfile("Grillabend", 2852458, "Potsdam", Activity.CUSTOM, "Grillen",
                120, TemperaturePreference.WARM, WindPreference.WEAK, PrecipitationPreference.DRY);
        ReflectionTestUtils.setField(profile, "id", 3L);
        when(repository.findAll(any(Sort.class))).thenReturn(List.of(profile));

        mvc.perform(get("/profiles"))
                .andExpect(status().isOk())
                .andExpect(content().string(allOf(
                        containsString("<dd>Grillen</dd>"),
                        containsString("href=\"/?locationId=2852458&amp;activity=CUSTOM&amp;activityName=Grillen"
                                + "&amp;minDurationMinutes=120&amp;temperaturePreference=WARM"))));
    }

    @Test
    void editingKeepsAndValidatesTheCustomActivity() throws Exception {
        SearchProfile profile = new SearchProfile("Grillabend", 2852458, "Potsdam", Activity.CUSTOM, "Grillen",
                120, TemperaturePreference.WARM, WindPreference.WEAK, PrecipitationPreference.DRY);
        ReflectionTestUtils.setField(profile, "id", 3L);
        when(repository.findById(3L)).thenReturn(Optional.of(profile));

        mvc.perform(get("/profiles/3/edit"))
                .andExpect(status().isOk())
                .andExpect(content().string(allOf(
                        containsString("<option value=\"CUSTOM\" selected=\"selected\">"),
                        containsString("value=\"Grillen\""))));

        mvc.perform(post("/profiles/3/edit")
                        .param("profileName", "Grillabend")
                        .param("locationId", "2852458")
                        .param("locationName", "Potsdam")
                        .param("activity", "CUSTOM")
                        .param("activityName", "")
                        .param("minDurationMinutes", "120")
                        .param("temperaturePreference", "WARM")
                        .param("windPreference", "WEAK")
                        .param("precipitationPreference", "DRY"))
                .andExpect(status().isBadRequest())
                .andExpect(content().string(containsString("Bitte gib einen Namen für deine eigene Aktivität ein")));
        verify(repository, never()).save(any());

        mvc.perform(post("/profiles/3/edit")
                        .param("profileName", "Grillabend")
                        .param("locationId", "2852458")
                        .param("locationName", "Potsdam")
                        .param("activity", "CUSTOM")
                        .param("activityName", "Picknick")
                        .param("minDurationMinutes", "90")
                        .param("temperaturePreference", "WARM")
                        .param("windPreference", "WEAK")
                        .param("precipitationPreference", "DRY"))
                .andExpect(status().is3xxRedirection());
        assertEquals("Picknick", profile.getCustomActivityName());
        assertEquals(90, profile.getMinDurationMinutes());
    }
}
