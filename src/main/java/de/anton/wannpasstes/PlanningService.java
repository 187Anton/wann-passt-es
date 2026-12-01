package de.anton.wannpasstes;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Optional;

/** Creates, finds and updates shared plannings (lobbies). */
@Service
public class PlanningService {

    static final int MAX_PARTICIPANTS = 20;

    private final PlanningRepository repository;

    public PlanningService(PlanningRepository repository) {
        this.repository = repository;
    }

    @Transactional
    public Planning create(
            String hostName,
            Activity activity,
            String customActivityName,
            int minDurationMinutes,
            TemperaturePreference temperaturePreference,
            WindPreference windPreference,
            PrecipitationPreference precipitationPreference,
            SearchPeriod period,
            Instant now) {

        String token = PlanningTokens.newToken();
        while (repository.existsById(token)) {
            token = PlanningTokens.newToken();
        }

        Planning planning = new Planning(
                token,
                hostName,
                activity,
                customActivityName,
                minDurationMinutes,
                temperaturePreference,
                windPreference,
                precipitationPreference,
                period,
                now);
        return repository.save(planning);
    }

    /** Finds a planning including its participants and rejects expired ones. */
    @Transactional(readOnly = true)
    public Planning find(String id) {
        Planning planning = repository.findWithParticipantsById(id)
                .orElseThrow(() -> new PlanningNotFoundException(id));
        if (planning.isExpired(Instant.now())) {
            throw new PlanningExpiredException(id);
        }
        return planning;
    }

    @Transactional
    public Planning addParticipant(String id, String name, PostalCodeClient.StartPlace place, Instant now) {
        Planning planning = repository.findWithParticipantsById(id)
                .orElseThrow(() -> new PlanningNotFoundException(id));
        if (planning.isExpired(now)) {
            throw new PlanningExpiredException(id);
        }
        if (planning.getParticipants().size() >= MAX_PARTICIPANTS) {
            throw new IllegalStateException("Planning is full");
        }
        planning.addParticipant(
                name,
                place.name(),
                place.latitude(),
                place.longitude(),
                0,
                place.timezone(),
                now);
        return repository.save(planning);
    }

    @Transactional
    public void startEvaluation(String id, Instant now) {
        Planning planning = repository.findWithParticipantsById(id)
                .orElseThrow(() -> new PlanningNotFoundException(id));
        if (planning.isExpired(now)) {
            throw new PlanningExpiredException(id);
        }
        planning.startEvaluation(now);
        repository.save(planning);
    }

    /** True if the planning exists and has not expired. */
    public Optional<Planning> findIfActive(String id) {
        return repository.findWithParticipantsById(id)
                .filter(planning -> !planning.isExpired(Instant.now()));
    }

    /** Deletes expired plannings together with their participants. */
    @Transactional
    public int deleteExpired(Instant now) {
        var expired = repository.findByExpiresAtBefore(now);
        repository.deleteAll(expired);
        return expired.size();
    }
}
