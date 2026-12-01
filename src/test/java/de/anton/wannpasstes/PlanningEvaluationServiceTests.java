package de.anton.wannpasstes;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Lobby evaluation: fair candidates, weather ranking and distances (C3). */
class PlanningEvaluationServiceTests {

    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");

    private Planning planning() {
        LocalDate today = LocalDate.now(ZONE);
        Planning planning = new Planning(
                "token",
                "Grillabend",
                Activity.WALKING,
                null,
                60,
                TemperaturePreference.MILD,
                WindPreference.WEAK,
                PrecipitationPreference.LIGHT_DRIZZLE,
                new SearchPeriod(today, today.plusDays(1)),
                NOW);
        planning.addParticipant("Anna", "Kiel", 54.32133, 10.13489, 2891122, ZONE.getId(), NOW);
        planning.addParticipant("Ben", "München", 48.13743, 11.57549, 2867714, ZONE.getId(), NOW);
        return planning;
    }

    private List<WeatherHour> forecast(int suitableHours) {
        LocalDate today = LocalDate.now(ZONE);
        List<WeatherHour> hours = new ArrayList<>();
        OffsetDateTime start = today.atStartOfDay(ZONE).toOffsetDateTime();
        OffsetDateTime tomorrow = today.plusDays(1).atStartOfDay(ZONE).toOffsetDateTime();
        for (int offset = 0; offset < 72; offset++) {
            OffsetDateTime time = start.plusHours(offset);
            boolean suitable = !time.isBefore(tomorrow) && offset < 24 + suitableHours;
            hours.add(new WeatherHour(suitable ? 18.0 : 0.0, time, 5.0, 0.0, 0));
        }
        return hours;
    }

    @Test
    void ranksCandidatesAndShowsEveryParticipantsDistance() {
        WeatherClient weatherClient = mock(WeatherClient.class);
        LargerPlaces places = new LargerPlaces(List.of(
                new LargerPlaces.Place("Mitte", "DE", 51.0, 10.5, 50_000, ZONE.getId()),
                new LargerPlaces.Place("Nord", "DE", 53.0, 10.5, 50_000, ZONE.getId()),
                new LargerPlaces.Place("Süd", "DE", 49.0, 10.5, 50_000, ZONE.getId())));
        when(weatherClient.fetchForecasts(anyList(), any()))
                .thenReturn(List.of(forecast(6), forecast(2), forecast(1)));

        PlanningEvaluationService service = new PlanningEvaluationService(
                new MeetingPointFinder(places), weatherClient, new TimeWindowService());

        PlanningEvaluationService.Evaluation evaluation = service.evaluate(planning());

        assertEquals(3, evaluation.candidates().size());
        assertTrue(evaluation.candidates().getFirst().hasWindows());
        assertEquals(300, evaluation.candidates().getFirst().longestMinutes());
        assertEquals(1, evaluation.candidates().getFirst().rank());
        assertEquals(60, evaluation.candidates().get(1).longestMinutes());
        assertFalse(evaluation.candidates().get(2).hasWindows());

        PlanningEvaluationService.CandidateResult first = evaluation.candidates().getFirst();
        assertEquals(2, first.distances().size());
        assertEquals("Anna", first.distances().get(0).participantName());
        assertEquals("Ben", first.distances().get(1).participantName());
        assertTrue(first.distances().get(0).label().endsWith("km"));
        assertTrue(first.distances().get(0).kilometers() > 0);

        verify(weatherClient, times(1)).fetchForecasts(anyList(), any());
    }

    @Test
    void keepsCandidatesWithoutWindowsInTheRanking() {
        WeatherClient weatherClient = mock(WeatherClient.class);
        LargerPlaces places = new LargerPlaces(List.of(
                new LargerPlaces.Place("Mitte", "DE", 51.0, 10.5, 50_000, ZONE.getId()),
                new LargerPlaces.Place("Nord", "DE", 53.0, 10.5, 50_000, ZONE.getId())));
        when(weatherClient.fetchForecasts(anyList(), any()))
                .thenReturn(List.of(List.of(), List.of()));

        PlanningEvaluationService service = new PlanningEvaluationService(
                new MeetingPointFinder(places), weatherClient, new TimeWindowService());

        PlanningEvaluationService.Evaluation evaluation = service.evaluate(planning());

        assertEquals(2, evaluation.candidates().size());
        assertFalse(evaluation.candidates().getFirst().hasWindows());
        assertEquals(0, evaluation.candidates().getFirst().view().windowCount());
        assertEquals(2, evaluation.candidates().getFirst().distances().size());
    }

    @Test
    void breaksWeatherTiesByTheFairerDistance() {
        WeatherClient weatherClient = mock(WeatherClient.class);
        LargerPlaces places = new LargerPlaces(List.of(
                new LargerPlaces.Place("Nord", "DE", 52.5, 10.3, 50_000, ZONE.getId()),
                new LargerPlaces.Place("Mitte", "DE", 51.2, 10.8, 50_000, ZONE.getId()),
                new LargerPlaces.Place("Süd", "DE", 49.8, 11.2, 50_000, ZONE.getId())));
        when(weatherClient.fetchForecasts(anyList(), any()))
                .thenReturn(List.of(forecast(3), forecast(3), forecast(3)));

        PlanningEvaluationService service = new PlanningEvaluationService(
                new MeetingPointFinder(places), weatherClient, new TimeWindowService());

        PlanningEvaluationService.Evaluation evaluation = service.evaluate(planning());

        for (int i = 1; i < evaluation.candidates().size(); i++) {
            assertTrue(evaluation.candidates().get(i - 1).maxDistanceKm()
                            <= evaluation.candidates().get(i).maxDistanceKm(),
                    "candidates should be ordered by their longest individual distance");
        }
    }

    @Test
    void needsTwoParticipantsForAnEvaluation() {
        WeatherClient weatherClient = mock(WeatherClient.class);
        LocalDate today = LocalDate.now(ZONE);
        Planning single = new Planning(
                "token", "Grillabend", Activity.WALKING, null, 60,
                TemperaturePreference.MILD, WindPreference.WEAK,
                PrecipitationPreference.LIGHT_DRIZZLE,
                new SearchPeriod(today, today), NOW);
        single.addParticipant("Anna", "Kiel", 54.32133, 10.13489, 2891122, ZONE.getId(), NOW);

        PlanningEvaluationService service = new PlanningEvaluationService(
                new MeetingPointFinder(new LargerPlaces(List.of())), weatherClient, new TimeWindowService());

        PlanningEvaluationService.Evaluation evaluation = service.evaluate(single);

        assertTrue(evaluation.candidates().isEmpty());
        assertEquals("am " + today.format(java.time.format.DateTimeFormatter.ofPattern("dd.MM.")),
                evaluation.periodLabel());
    }
}
