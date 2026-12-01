package de.anton.wannpasstes;

import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Persistence of shared plannings, participants and expiry (C4). */
@DataJpaTest
class PlanningJpaTests {

    @Autowired
    private PlanningRepository repository;

    @Autowired
    private EntityManager entityManager;

    private Planning planning(String token) {
        LocalDate today = LocalDate.now();
        Planning planning = new Planning(
                token, "Grillabend", Activity.CUSTOM, "Grillen", 60,
                TemperaturePreference.MILD, WindPreference.WEAK,
                PrecipitationPreference.LIGHT_DRIZZLE,
                new SearchPeriod(today, today.plusDays(1)), Instant.parse("2026-12-01T10:00:00Z"));
        planning.addParticipant("Anna", "Kiel", 54.32, 10.13, 2891122, "Europe/Berlin",
                Instant.parse("2026-12-01T10:01:00Z"));
        planning.addParticipant("Ben", "München", 48.14, 11.58, 2867714, "Europe/Berlin",
                Instant.parse("2026-12-01T10:02:00Z"));
        return planning;
    }

    @Test
    void storesParticipantsAndKeepsPlaceLevelInformation() {
        repository.saveAndFlush(planning("token-one"));
        entityManager.clear();

        Planning loaded = repository.findWithParticipantsById("token-one").orElseThrow();

        assertEquals("Grillen", loaded.getActivityLabel());
        assertEquals(2, loaded.getParticipants().size());
        assertEquals("Kiel", loaded.getParticipants().get(0).getLocationName());
        assertEquals(2891122, loaded.getParticipants().get(0).getLocationId());
        assertEquals(0, loaded.getParticipants().get(0).getJoinedAt()
                .compareTo(Instant.parse("2026-12-01T10:01:00Z")));
    }

    @Test
    void reportsExpiryAndDeletesExpiredPlannings() {
        Planning planning = planning("token-two");
        repository.saveAndFlush(planning);
        entityManager.clear();

        Planning loaded = repository.findWithParticipantsById("token-two").orElseThrow();
        assertFalse(loaded.isExpired(Instant.parse("2026-12-07T10:00:00Z")));
        assertTrue(loaded.isExpired(Instant.parse("2026-12-08T10:00:01Z")));

        assertEquals(1, repository.findByExpiresAtBefore(Instant.parse("2026-12-08T10:00:01Z")).size());
        repository.deleteAll(repository.findByExpiresAtBefore(Instant.parse("2026-12-08T10:00:01Z")));
        entityManager.flush();
        entityManager.clear();

        assertTrue(repository.findById("token-two").isEmpty());
        assertEquals(List.of(), repository.findAll());
    }
}
