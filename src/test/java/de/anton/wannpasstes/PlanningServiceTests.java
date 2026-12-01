package de.anton.wannpasstes;

import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.web.client.ResourceAccessException;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Joining (C2), evaluation (C3), unguessable IDs, expiry and town-level storage (C4). */
@DataJpaTest
class PlanningServiceTests {

    private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");
    private static final Place POTSDAM = new Place(2852458, "Potsdam", "Brandenburg", "Deutschland", "DE",
            52.39886, 13.06566, BERLIN);
    private static final Place LEIPZIG = new Place(2879139, "Leipzig", "Sachsen", "Deutschland", "DE",
            51.33962, 12.37129, BERLIN);

    @Autowired
    private PlanningRepository plannings;

    @Autowired
    private PlanningParticipantRepository participants;

    @Autowired
    private EntityManager entityManager;

    private final GeocodingClient geocodingClient = mock(GeocodingClient.class);
    private final MutableClock clock = new MutableClock(Instant.parse("2026-12-01T10:00:00Z"));
    private PlanningService service;

    /** Clock that tests can move forward. */
    static final class MutableClock extends Clock {
        private Instant now;

        MutableClock(Instant now) {
            this.now = now;
        }

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return Clock.fixed(now, zone);
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    @BeforeEach
    void setUp() {
        service = new PlanningService(plannings, participants, new MeetingPointFinder(new CityCatalog()),
                geocodingClient, mock(PlaceComparisonService.class), clock);
    }

    private Planning create() {
        LocalDate today = LocalDate.of(2026, 12, 1);
        return service.create(" Anna ", Activity.CUSTOM, "Grillen", 120, TemperaturePreference.MILD,
                WindPreference.WEAK, PrecipitationPreference.DRY, new SearchPeriod(today, today.plusDays(2)));
    }

    @Test
    void idsAndHostKeysAreLongRandomTokens() {
        Set<String> tokens = new HashSet<>();
        for (int i = 0; i < 50; i++) {
            Planning planning = create();
            assertTrue(planning.getId().matches("[A-Za-z0-9_-]{22}"), planning.getId());
            assertTrue(planning.getHostKey().matches("[A-Za-z0-9_-]{22}"));
            tokens.add(planning.getId());
            tokens.add(planning.getHostKey());
        }
        assertEquals(100, tokens.size(), "no token repeats");
    }

    @Test
    void storesTheHostSettings() {
        Planning planning = create();
        entityManager.flush();
        entityManager.clear();

        Planning loaded = service.find(planning.getId());
        assertEquals("Anna", loaded.getHostName());
        assertEquals("Grillen", loaded.getActivityLabel());
        assertEquals(LocalDate.of(2026, 12, 3), loaded.getEndDate());
        assertEquals(loaded.getCreatedAt().plus(PlanningService.LIFETIME), loaded.getExpiresAt());
    }

    @Test
    void wrongHostKeyOrUnknownIdLookLikeAMissingPlanning() {
        Planning planning = create();
        assertThrows(PlanningNotFoundException.class, () -> service.findForHost(planning.getId(), "guess"));
        assertThrows(PlanningNotFoundException.class, () -> service.find("AAAAAAAAAAAAAAAAAAAAAA"));
        assertEquals(planning.getId(), service.findForHost(planning.getId(), planning.getHostKey()).getId());
    }

    @Test
    void joiningStoresNameAndTownOnly() {
        Planning planning = create();
        service.join(planning.getId(), "  Ben  ", POTSDAM);
        entityManager.flush();
        entityManager.clear();

        PlanningParticipant ben = service.participants(planning.getId()).getFirst();
        assertEquals("Ben", ben.getName());
        assertEquals("Potsdam", ben.getPlaceName());
        assertEquals("Potsdam, Brandenburg", ben.getPlaceLabel());
        assertEquals(POTSDAM.latitude(), ben.getLatitude());
    }

    @Test
    void rejectsMissingAndDuplicateNamesAndFullPlannings() {
        Planning planning = create();
        service.join(planning.getId(), "Ben", POTSDAM);

        assertEquals("Bitte gib deinen Namen ein.", assertThrows(PlanningService.PlanningException.class,
                () -> service.join(planning.getId(), "  ", POTSDAM)).getMessage());
        assertTrue(assertThrows(PlanningService.PlanningException.class,
                () -> service.join(planning.getId(), "BEN", LEIPZIG)).getMessage().contains("gibt es in dieser Planung schon"));

        for (int i = 2; i <= PlanningService.MAX_PARTICIPANTS; i++) {
            service.join(planning.getId(), "Person " + i, LEIPZIG);
        }
        assertTrue(assertThrows(PlanningService.PlanningException.class,
                () -> service.join(planning.getId(), "Zu viel", LEIPZIG)).getMessage().contains("voll"));
    }

    @Test
    void evaluationNeedsTwoStartPlaces() {
        Planning planning = create();
        service.join(planning.getId(), "Ben", POTSDAM);

        assertThrows(PlanningService.PlanningException.class,
                () -> service.evaluate(planning.getId(), planning.getHostKey()));
    }

    @Test
    void evaluationSuggestsRealTownsBetweenTheStartPlaces() {
        // Without the geocoding API the catalog data is used.
        when(geocodingClient.getLocation(anyInt())).thenThrow(new ResourceAccessException("offline"));
        Planning planning = create();
        service.join(planning.getId(), "Ben", POTSDAM);
        service.join(planning.getId(), "Cem", LEIPZIG);

        service.evaluate(planning.getId(), planning.getHostKey());
        entityManager.flush();
        entityManager.clear();

        Planning evaluated = service.find(planning.getId());
        assertTrue(evaluated.isEvaluated());
        assertEquals(2, evaluated.getEvaluatedParticipantCount());
        List<Place> suggestions = evaluated.getSuggestions().stream().map(PlanningSuggestion::toPlace).toList();
        assertFalse(suggestions.isEmpty());
        assertTrue(suggestions.size() <= 3);
        double between = GeoDistance.kilometers(POTSDAM.latitude(), POTSDAM.longitude(),
                LEIPZIG.latitude(), LEIPZIG.longitude());
        for (Place place : suggestions) {
            assertTrue(place.hasLocationId());
            assertTrue(GeoDistance.kilometers(place.latitude(), place.longitude(), POTSDAM.latitude(), POTSDAM.longitude()) < between);
            assertTrue(GeoDistance.kilometers(place.latitude(), place.longitude(), LEIPZIG.latitude(), LEIPZIG.longitude()) < between);
            assertEquals("Deutschland", place.country());
        }
    }

    @Test
    void planningsExpireAfterAWeekAndAreDeletedWithTheirParticipants() {
        Planning planning = create();
        service.join(planning.getId(), "Ben", POTSDAM);
        Planning other = create();

        clock.advance(PlanningService.LIFETIME.minusMinutes(1));
        assertEquals(planning.getId(), service.find(planning.getId()).getId());

        clock.advance(Duration.ofMinutes(1));
        assertThrows(PlanningExpiredException.class, () -> service.find(planning.getId()));
        assertThrows(PlanningExpiredException.class, () -> service.join(planning.getId(), "Cem", LEIPZIG));

        assertEquals(2, service.deleteExpired());
        entityManager.flush();
        assertFalse(plannings.existsById(planning.getId()));
        assertFalse(plannings.existsById(other.getId()));
        assertEquals(0, participants.countByPlanningId(planning.getId()));
    }
}
