package de.anton.wannpasstes;

import org.springframework.stereotype.Service;

import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Evaluates a shared planning: finds fair meeting places between the
 * participants, compares the weather there for the planning's period and
 * calculates each participant's straight-line distance to every suggestion.
 */
@Service
public class PlanningEvaluationService {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd.MM.", Locale.GERMAN);

    private final MeetingPointFinder meetingPointFinder;
    private final WeatherClient weatherClient;
    private final TimeWindowService timeWindowService;

    public PlanningEvaluationService(
            MeetingPointFinder meetingPointFinder,
            WeatherClient weatherClient,
            TimeWindowService timeWindowService) {
        this.meetingPointFinder = meetingPointFinder;
        this.weatherClient = weatherClient;
        this.timeWindowService = timeWindowService;
    }

    public record ParticipantDistance(String participantName, double kilometers, String label) {
    }

    public record CandidateResult(
            LargerPlaces.Place place,
            ResultView view,
            ResultView.WindowView bestWindow,
            List<ParticipantDistance> distances,
            long longestMinutes,
            long totalMinutes,
            double maxDistanceKm,
            int rank) {

        public boolean hasWindows() {
            return bestWindow != null;
        }
    }

    public record Evaluation(List<CandidateResult> candidates, String periodLabel) {
    }

    public Evaluation evaluate(Planning planning) {
        List<Participant> participants = planning.getParticipants();
        if (participants.size() < 2) {
            return new Evaluation(List.of(), periodLabel(planning.period()));
        }

        List<MeetingPointFinder.StartPoint> points = participants.stream()
                .map(participant -> new MeetingPointFinder.StartPoint(
                        participant.getLatitude(), participant.getLongitude()))
                .toList();

        List<MeetingPointFinder.Candidate> candidates = meetingPointFinder.find(points);
        Map<LargerPlaces.Place, List<WeatherHour>> forecasts = fetchForecasts(candidates);

        SearchPeriod period = planning.period();
        List<CandidateResult> results = new ArrayList<>();
        for (MeetingPointFinder.Candidate candidate : candidates) {
            results.add(evaluateCandidate(candidate, participants, planning,
                    forecasts.getOrDefault(candidate.place(), List.of())));
        }

        results.sort(Comparator
                .comparing((CandidateResult result) -> result.bestWindow() == null)
                .thenComparing(result -> -result.longestMinutes())
                .thenComparing(result -> -result.totalMinutes())
                .thenComparingDouble(CandidateResult::maxDistanceKm)
                .thenComparing(result -> result.place().name(), String.CASE_INSENSITIVE_ORDER));

        List<CandidateResult> ranked = new ArrayList<>();
        for (int i = 0; i < results.size(); i++) {
            CandidateResult result = results.get(i);
            ranked.add(new CandidateResult(result.place(), result.view(), result.bestWindow(),
                    result.distances(), result.longestMinutes(), result.totalMinutes(),
                    result.maxDistanceKm(), i + 1));
        }
        return new Evaluation(ranked, periodLabel(period));
    }

    /** One batched weather request per time zone of the candidate places. */
    private Map<LargerPlaces.Place, List<WeatherHour>> fetchForecasts(
            List<MeetingPointFinder.Candidate> candidates) {

        Map<String, List<LargerPlaces.Place>> byZone = new LinkedHashMap<>();
        for (MeetingPointFinder.Candidate candidate : candidates) {
            byZone.computeIfAbsent(candidate.place().timezone(), ignored -> new ArrayList<>())
                    .add(candidate.place());
        }

        Map<LargerPlaces.Place, List<WeatherHour>> result = new LinkedHashMap<>();
        for (Map.Entry<String, List<LargerPlaces.Place>> entry : byZone.entrySet()) {
            ZoneId zone = ZoneId.of(entry.getKey());
            List<WeatherClient.Coordinates> coordinates = entry.getValue().stream()
                    .map(place -> new WeatherClient.Coordinates(place.latitude(), place.longitude()))
                    .toList();
            List<List<WeatherHour>> forecasts = weatherClient.fetchForecasts(coordinates, zone);
            for (int i = 0; i < entry.getValue().size(); i++) {
                result.put(entry.getValue().get(i), i < forecasts.size() ? forecasts.get(i) : List.of());
            }
        }
        return result;
    }

    private CandidateResult evaluateCandidate(
            MeetingPointFinder.Candidate candidate,
            List<Participant> participants,
            Planning planning,
            List<WeatherHour> hours) {

        LargerPlaces.Place place = candidate.place();
        ZoneId zone = ZoneId.of(place.timezone());
        OffsetDateTime now = OffsetDateTime.now(zone);
        SearchPeriod period = planning.period();
        OffsetDateTime from = now.isAfter(period.startAt(zone)) ? now : period.startAt(zone);
        OffsetDateTime to = period.endAt(zone);

        List<TimeWindow> windows = timeWindowService.findSuitableWindows(
                hours, from, to,
                planning.getTemperaturePreference(),
                planning.getWindPreference(),
                planning.getPrecipitationPreference(),
                planning.getMinDurationMinutes());

        ResultView.WindowView best = windows.stream()
                .max(Comparator.comparingLong(TimeWindow::durationMinutes))
                .map(window -> ResultView.windowView(window, zone, hours))
                .orElse(null);

        long longest = windows.stream().mapToLong(TimeWindow::durationMinutes).max().orElse(0);
        long total = windows.stream().mapToLong(TimeWindow::durationMinutes).sum();

        List<ParticipantDistance> distances = participants.stream()
                .map(participant -> {
                    double kilometers = GeoDistance.kilometers(
                            participant.getLatitude(), participant.getLongitude(),
                            place.latitude(), place.longitude());
                    return new ParticipantDistance(participant.getName(), kilometers,
                            String.format(Locale.GERMAN, "%.1f km", kilometers));
                })
                .toList();

        return new CandidateResult(
                place,
                ResultView.of(windows, period, zone, now, hours),
                best,
                distances,
                longest,
                total,
                candidate.maxDistanceKm(),
                0);
    }

    private static String periodLabel(SearchPeriod period) {
        if (period.isSingleDay()) {
            return "am " + DATE.format(period.startDate());
        }
        return "vom " + DATE.format(period.startDate()) + " bis " + DATE.format(period.endDate());
    }
}
