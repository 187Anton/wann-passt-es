package de.anton.wannpasstes;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClientException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Joint plannings: creating, joining, evaluating and expiring them.
 * <ul>
 *     <li>IDs and host keys are 128-bit random values from {@link SecureRandom}
 *     (URL-safe Base64, 22 characters), so they cannot be guessed.</li>
 *     <li>Plannings expire {@link #LIFETIME} after creation; expired plannings
 *     are no longer shown and are deleted together with their participants by
 *     a scheduled cleanup.</li>
 *     <li>Start places are stored on town level (see {@link PlanningParticipant}).</li>
 * </ul>
 */
@Service
public class PlanningService {

    /** Zone used for "today" as long as no place is known (the app is German). */
    public static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    /** A planning covers at most the seven forecast days, so a week is enough. */
    public static final Duration LIFETIME = Duration.ofDays(7);
    public static final int MAX_PARTICIPANTS = 20;
    static final int MIN_PARTICIPANTS_FOR_EVALUATION = 2;
    private static final Duration WEATHER_CACHE_TIME = Duration.ofMinutes(10);

    private static final Logger log = LoggerFactory.getLogger(PlanningService.class);
    private static final SecureRandom RANDOM = new SecureRandom();

    private final PlanningRepository plannings;
    private final PlanningParticipantRepository participants;
    private final MeetingPointFinder meetingPointFinder;
    private final GeocodingClient geocodingClient;
    private final PlaceComparisonService comparisonService;
    private final Clock clock;
    private final Map<String, CachedWeather> weatherCache = new ConcurrentHashMap<>();

    private record CachedWeather(Instant evaluatedAt, Instant loadedAt, PlaceComparison comparison) {
    }

    /** Validation problem shown to the user (German message). */
    public static class PlanningException extends RuntimeException {
        public PlanningException(String message) {
            super(message);
        }
    }

    @Autowired
    public PlanningService(PlanningRepository plannings, PlanningParticipantRepository participants,
                           MeetingPointFinder meetingPointFinder, GeocodingClient geocodingClient,
                           PlaceComparisonService comparisonService) {
        this(plannings, participants, meetingPointFinder, geocodingClient, comparisonService, Clock.systemUTC());
    }

    PlanningService(PlanningRepository plannings, PlanningParticipantRepository participants,
                    MeetingPointFinder meetingPointFinder, GeocodingClient geocodingClient,
                    PlaceComparisonService comparisonService, Clock clock) {
        this.plannings = plannings;
        this.participants = participants;
        this.meetingPointFinder = meetingPointFinder;
        this.geocodingClient = geocodingClient;
        this.comparisonService = comparisonService;
        this.clock = clock;
    }

    /** 128 random bits, URL-safe Base64 without padding (22 characters). */
    static String newToken() {
        byte[] bytes = new byte[16];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    public LocalDate today() {
        return LocalDate.now(clock.withZone(ZONE));
    }

    /** Normalises a display name; {@code null} if blank. */
    static String normalizeName(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        return name.strip().replaceAll("\\s+", " ");
    }

    @Transactional
    public Planning create(String hostName, Activity activity, String activityName, int minDurationMinutes,
                           TemperaturePreference temperaturePreference, WindPreference windPreference,
                           PrecipitationPreference precipitationPreference, SearchPeriod period) {
        Instant now = clock.instant();
        Planning planning = new Planning(newToken(), newToken(), normalizeName(hostName), activity, activityName,
                minDurationMinutes, temperaturePreference, windPreference, precipitationPreference,
                period.startDate(), period.endDate(), now, now.plus(LIFETIME));
        return plannings.save(planning);
    }

    /**
     * The planning with this ID.
     *
     * @throws PlanningNotFoundException if it does not exist
     * @throws PlanningExpiredException  if it has expired
     */
    @Transactional(readOnly = true)
    public Planning find(String id) {
        Planning planning = id == null ? null : plannings.findById(id).orElse(null);
        if (planning == null) {
            throw new PlanningNotFoundException();
        }
        if (planning.isExpired(clock.instant())) {
            throw new PlanningExpiredException();
        }
        return planning;
    }

    /** Like {@link #find(String)}, but also checks the host key (a wrong key looks like a missing planning). */
    @Transactional(readOnly = true)
    public Planning findForHost(String id, String hostKey) {
        Planning planning = find(id);
        if (hostKey == null || !MessageDigest.isEqual(
                planning.getHostKey().getBytes(StandardCharsets.UTF_8), hostKey.getBytes(StandardCharsets.UTF_8))) {
            throw new PlanningNotFoundException();
        }
        return planning;
    }

    @Transactional(readOnly = true)
    public List<PlanningParticipant> participants(String planningId) {
        return participants.findByPlanningIdOrderByJoinedAtAscIdAsc(planningId);
    }

    /**
     * Adds a participant.
     *
     * @throws PlanningException with a German message if the name is invalid or taken or the planning is full
     */
    @Transactional
    public PlanningParticipant join(String planningId, String name, Place place) {
        find(planningId);
        String normalized = normalizeName(name);
        String nameError = nameError(normalized);
        if (nameError != null) {
            throw new PlanningException(nameError);
        }
        if (participants.existsByPlanningIdAndNameIgnoreCase(planningId, normalized)) {
            throw new PlanningException("Den Namen „" + normalized + "“ gibt es in dieser Planung schon. "
                    + "Ergänze zum Beispiel einen Buchstaben des Nachnamens.");
        }
        if (participants.countByPlanningId(planningId) >= MAX_PARTICIPANTS) {
            throw new PlanningException("Diese Planung ist voll: Es können höchstens " + MAX_PARTICIPANTS
                    + " Personen teilnehmen.");
        }
        return participants.save(new PlanningParticipant(planningId, normalized, place, clock.instant()));
    }

    /** German message for an invalid display name, or {@code null}. */
    static String nameError(String normalizedName) {
        if (normalizedName == null) {
            return "Bitte gib deinen Namen ein.";
        }
        if (normalizedName.length() > PlanningParticipant.NAME_MAX_LENGTH) {
            return "Bitte gib einen Namen mit höchstens " + PlanningParticipant.NAME_MAX_LENGTH + " Zeichen ein.";
        }
        return null;
    }

    @Transactional
    public void removeParticipant(String planningId, String hostKey, long participantId) {
        findForHost(planningId, hostKey);
        participants.findById(participantId)
                .filter(participant -> participant.getPlanningId().equals(planningId))
                .ifPresent(participants::delete);
    }

    /**
     * Determines 1 to 3 meeting towns between the start places and stores them.
     *
     * @throws PlanningException if there are fewer than two participants or no town in reach
     */
    @Transactional
    public Planning evaluate(String planningId, String hostKey) {
        Planning planning = findForHost(planningId, hostKey);
        List<PlanningParticipant> joined = participants(planningId);
        if (joined.size() < MIN_PARTICIPANTS_FOR_EVALUATION) {
            throw new PlanningException("Für die Auswertung braucht es mindestens "
                    + MIN_PARTICIPANTS_FOR_EVALUATION + " Startorte.");
        }

        MeetingPointFinder.Result result = meetingPointFinder.find(joined.stream()
                .map(participant -> new MeetingPointFinder.Origin(participant.getLatitude(), participant.getLongitude()))
                .toList());
        if (result.suggestions().isEmpty()) {
            throw new PlanningException("Zwischen den Startorten wurde kein größerer Ort gefunden. Die Ortsdaten "
                    + "umfassen Deutschland und seine Nachbarländer.");
        }

        List<PlanningSuggestion> suggestions = new ArrayList<>();
        for (MeetingPointFinder.Suggestion suggestion : result.suggestions()) {
            suggestions.add(new PlanningSuggestion(toPlace(suggestion.city()), suggestion.city().population()));
        }
        planning.evaluated(clock.instant(), joined.size(), result.centreLatitude(), result.centreLongitude(),
                result.areaRadiusKm(), suggestions);
        weatherCache.remove(planningId);
        return plannings.save(planning);
    }

    /**
     * German name, region and time zone of a catalog town from the geocoding
     * API; falls back to the catalog data if the API is not available.
     */
    private Place toPlace(CityCatalog.City city) {
        try {
            return Place.of(geocodingClient.getLocation(city.id()));
        } catch (RestClientException | DateTimeException | IllegalArgumentException exception) {
            log.warn("Could not load details of location {}, using catalog data", city.id());
            String country = Locale.of("", city.countryCode()).getDisplayCountry(Locale.GERMAN);
            return new Place(city.id(), city.name(), null, country, city.countryCode(),
                    city.latitude(), city.longitude(), ZoneId.of(city.timezone()));
        }
    }

    /**
     * Weather ranking of the suggestions, loaded with one bundled request and
     * cached for a few minutes, because host and participants open the same
     * result repeatedly.
     *
     * @throws RestClientException if the weather API is not available
     */
    public Optional<PlaceComparison> weather(Planning planning) {
        if (!planning.isEvaluated() || planning.getSuggestions().isEmpty()) {
            return Optional.empty();
        }
        Instant now = clock.instant();
        CachedWeather cached = weatherCache.get(planning.getId());
        if (cached != null && cached.evaluatedAt().equals(planning.getEvaluatedAt())
                && cached.loadedAt().plus(WEATHER_CACHE_TIME).isAfter(now)) {
            return Optional.of(cached.comparison());
        }
        List<Place> places = planning.getSuggestions().stream().map(PlanningSuggestion::toPlace).toList();
        PlaceComparison comparison = comparisonService.compare(places, planning.getPeriod(),
                planning.getTemperaturePreference(), planning.getWindPreference(),
                planning.getPrecipitationPreference(), planning.getMinDurationMinutes(),
                OffsetDateTime.now(clock.withZone(places.getFirst().zone())));
        weatherCache.put(planning.getId(), new CachedWeather(planning.getEvaluatedAt(), now, comparison));
        return Optional.of(comparison);
    }

    /** Deletes expired plannings with their participants and suggestions (hourly). */
    @Scheduled(fixedDelayString = "PT1H", initialDelayString = "PT1M")
    @Transactional
    public int deleteExpired() {
        List<Planning> expired = plannings.findByExpiresAtLessThanEqual(clock.instant());
        if (expired.isEmpty()) {
            return 0;
        }
        List<String> ids = expired.stream().map(Planning::getId).toList();
        participants.deleteByPlanningIdIn(ids);
        plannings.deleteAll(expired);
        ids.forEach(weatherCache::remove);
        log.info("Deleted {} expired planning(s)", ids.size());
        return ids.size();
    }
}
