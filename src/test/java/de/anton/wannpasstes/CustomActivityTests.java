package de.anton.wannpasstes;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;

import jakarta.persistence.EntityManager;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/** Rules of custom activities and their storage in search profiles (A1). */
@DataJpaTest
class CustomActivityTests {

    @Autowired
    private SearchProfileRepository repository;

    @Autowired
    private EntityManager entityManager;

    @Test
    void customNameIsNormalizedAndOnlyUsedForCustomActivities() {
        assertEquals("Essen gehen", Activity.CUSTOM.displayName("  Essen   gehen "));
        assertEquals("Eigene Aktivität", Activity.CUSTOM.displayName("   "));
        assertEquals("Radfahren", Activity.CYCLING.displayName("Grillen"));
        assertNull(Activity.CYCLING.customNameOrNull("Grillen"));
        assertEquals(60, Activity.CUSTOM.customNameOrNull("x".repeat(80)).length());
    }

    @Test
    void customActivityNeedsAShortName() {
        assertNotNull(Activity.customNameError(Activity.CUSTOM, " "));
        assertNotNull(Activity.customNameError(Activity.CUSTOM, "x".repeat(61)));
        assertNull(Activity.customNameError(Activity.CUSTOM, "Grillen"));
        assertNull(Activity.customNameError(Activity.WALKING, null));
    }

    @Test
    void templatesPresetNameAndWeatherWishes() {
        assertEquals("Grillen", ActivityTemplate.BARBECUE.getActivityName());
        assertEquals(PrecipitationPreference.DRY, ActivityTemplate.BARBECUE.getPrecipitationPreference());
        ActivityTemplate.Link link = ActivityTemplate.links(Links.params().add("locationId", 1), "/").getFirst();
        assertEquals("/?locationId=1&template=BARBECUE", link.href());
    }

    @Test
    void profileStoresTheCustomActivityTogetherWithItsWeatherWishes() {
        SearchProfile saved = repository.saveAndFlush(new SearchProfile("Grillabend", 2852458, "Potsdam",
                Activity.CUSTOM, " Grillen ", 120, TemperaturePreference.WARM, WindPreference.WEAK,
                PrecipitationPreference.DRY));
        entityManager.clear();

        SearchProfile loaded = repository.findById(saved.getId()).orElseThrow();
        assertEquals(Activity.CUSTOM, loaded.getActivity());
        assertEquals("Grillen", loaded.getCustomActivityName());
        assertEquals("Grillen", loaded.getActivityLabel());
        assertEquals(TemperaturePreference.WARM, loaded.getTemperaturePreference());
        assertEquals("/?locationId=2852458&activity=CUSTOM&activityName=Grillen&minDurationMinutes=120"
                + "&temperaturePreference=WARM&windPreference=WEAK&precipitationPreference=DRY",
                SearchProfileController.useHref(loaded));
    }

    @Test
    void predefinedActivitiesKeepNoCustomName() {
        SearchProfile saved = repository.saveAndFlush(new SearchProfile("Runde", 2852458, "Potsdam",
                Activity.CYCLING, "Grillen", 60, TemperaturePreference.MILD, WindPreference.WEAK,
                PrecipitationPreference.DRY));
        entityManager.clear();

        SearchProfile loaded = repository.findById(saved.getId()).orElseThrow();
        assertNull(loaded.getCustomActivityName());
        assertEquals("Radfahren", loaded.getActivityLabel());
    }
}
