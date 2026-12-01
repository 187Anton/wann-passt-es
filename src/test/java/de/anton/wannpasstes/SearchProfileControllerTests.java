package de.anton.wannpasstes;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class SearchProfileControllerTests {

    private final SearchProfileRepository repository =
            mock(SearchProfileRepository.class);

    private final SearchProfileController controller =
            new SearchProfileController(repository); //Controller selbst wird erzeugt

    @Test
    void savesProfileAndRedirectsToOverview() {
        RedirectAttributesModelMap redirect =
                new RedirectAttributesModelMap();

        String view = controller.saveProfile(
                "  Evening bike ride  ",
                2950159,
                Activity.CYCLING,
                90,
                TemperaturePreference.MILD,
                WindPreference.WEAK,
                PrecipitationPreference.DRY,
                "2026-10-28",
                redirect);

        ArgumentCaptor<SearchProfile> captor =
                ArgumentCaptor.forClass(SearchProfile.class);

        verify(repository).save(captor.capture());

        SearchProfile saved = captor.getValue();

        assertEquals("Evening bike ride", saved.getName());
        assertEquals(2950159, saved.getLocationId());
        assertEquals(Activity.CYCLING, saved.getActivity());
        assertEquals(90, saved.getMinDurationMinutes());
        assertEquals(TemperaturePreference.MILD,
                saved.getTemperaturePreference());
        assertEquals(WindPreference.WEAK,
                saved.getWindPreference());
        assertEquals(PrecipitationPreference.DRY,
                saved.getPrecipitationPreference());

        assertEquals("redirect:/profiles", view);
        assertTrue(
                redirect.getFlashAttributes().containsKey("profileSuccess"));
    }

    @Test
    void rejectsBlankNameAndPreservesSelection() {
        RedirectAttributesModelMap redirect =
                new RedirectAttributesModelMap();

        String view = controller.saveProfile(
                "   ",
                2950159,
                Activity.CYCLING,
                90,
                TemperaturePreference.MILD,
                WindPreference.WEAK,
                PrecipitationPreference.DRY,
                "2026-10-28",
                redirect);

        verifyNoInteractions(repository);

        assertEquals("redirect:/", view);
        assertTrue(
                redirect.getFlashAttributes().containsKey("profileError"));

        assertEquals("2950159", redirect.get("locationId"));
        assertEquals("CYCLING", redirect.get("activity"));
        assertEquals("90", redirect.get("minDurationMinutes"));
        assertEquals("MILD", redirect.get("temperaturePreference"));
        assertEquals("WEAK", redirect.get("windPreference"));
        assertEquals("DRY", redirect.get("precipitationPreference"));
        assertEquals("2026-10-28", redirect.get("searchDate"));
    }

    @Test
    void savesAFreeActivityWithItsName() {
        RedirectAttributesModelMap redirect = new RedirectAttributesModelMap();

        String view = controller.saveProfile(
                "Grillabend",
                2950159,
                "Berlin",
                Activity.CUSTOM,
                "  Grillen  ",
                60,
                TemperaturePreference.ANY,
                WindPreference.ANY,
                PrecipitationPreference.ANY,
                null,
                null,
                null,
                redirect);

        ArgumentCaptor<SearchProfile> captor = ArgumentCaptor.forClass(SearchProfile.class);
        verify(repository).save(captor.capture());

        SearchProfile saved = captor.getValue();
        assertEquals(Activity.CUSTOM, saved.getActivity());
        assertEquals("Grillen", saved.getCustomActivityName());
        assertEquals("Grillen", saved.getActivityLabel());
        assertEquals("redirect:/profiles", view);
    }

    @Test
    void rejectsAFreeActivityWithoutAName() {
        RedirectAttributesModelMap redirect = new RedirectAttributesModelMap();

        String view = controller.saveProfile(
                "Grillabend",
                2950159,
                "Berlin",
                Activity.CUSTOM,
                "  ",
                60,
                TemperaturePreference.ANY,
                WindPreference.ANY,
                PrecipitationPreference.ANY,
                null,
                null,
                null,
                redirect);

        verify(repository, never()).save(any());
        assertEquals("redirect:/", view);
        assertTrue(redirect.getFlashAttributes().containsKey("activityError"));
        assertEquals("CUSTOM", redirect.get("activity"));
        assertEquals("  ", redirect.get("customActivityName"));
    }
}