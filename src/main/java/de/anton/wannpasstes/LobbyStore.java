package de.anton.wannpasstes;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Service
class LobbyStore {

    static final Duration LIFETIME = Duration.ofHours(24);
    private static final int MAX_PARTICIPANTS = 20;
    private static final int MAX_LOBBIES = 100;

    private final ConcurrentHashMap<UUID, Lobby> lobbies = new ConcurrentHashMap<>();
    private final Clock clock;

    LobbyStore() {
        this(Clock.systemUTC());
    }

    LobbyStore(Clock clock) {
        this.clock = clock;
    }

    synchronized Lobby create(String owner, String hostName, String activity, SearchPeriod period,
                              WeatherCriteria criteria) {
        expire();
        if (lobbies.size() >= MAX_LOBBIES) {
            throw new PlanningInputException("Es sind gerade zu viele Planungen aktiv. Bitte versuche es später erneut.");
        }
        Lobby lobby = new Lobby(UUID.randomUUID(), owner, hostName, activity, period, criteria,
                clock.instant().plus(LIFETIME), List.of(), null);
        lobbies.put(lobby.id(), lobby);
        return lobby;
    }

    Lobby get(UUID id) {
        return lobbies.computeIfPresent(id, (key, lobby) -> expired(lobby) ? null : lobby);
    }

    Lobby join(UUID id, MeetingPlaces.Participant participant) {
        return lobbies.computeIfPresent(id, (key, lobby) -> {
            if (expired(lobby)) {
                return null;
            }
            for (var existing : lobby.participants()) {
                if (existing.name().equalsIgnoreCase(participant.name())) {
                    if (existing.start().id() == participant.start().id()) {
                        return lobby;
                    }
                    throw new PlanningInputException("Dieser Anzeigename ist bereits vergeben. Wähle bitte einen anderen.");
                }
            }
            if (lobby.participants().size() >= MAX_PARTICIPANTS) {
                throw new PlanningInputException("Diese Planung ist mit 20 Teilnehmenden voll.");
            }
            List<MeetingPlaces.Participant> participants = new ArrayList<>(lobby.participants());
            participants.add(participant);
            return lobby.withParticipants(List.copyOf(participants));
        });
    }

    /** Publishes only if the evaluated snapshot is still current. */
    Lobby publish(Lobby snapshot, Evaluation evaluation) {
        return lobbies.computeIfPresent(snapshot.id(), (key, lobby) -> {
            if (expired(lobby)) {
                return null;
            }
            if (lobby != snapshot) {
                throw new PlanningInputException("Die Planung wurde inzwischen geändert. Starte die Auswertung erneut.");
            }
            return lobby.withEvaluation(evaluation);
        });
    }

    @Scheduled(fixedRate = 60_000)
    void expire() {
        lobbies.values().removeIf(this::expired);
    }

    private boolean expired(Lobby lobby) {
        return !clock.instant().isBefore(lobby.expiresAt());
    }

    record Lobby(UUID id, String owner, String hostName, String activity, SearchPeriod period,
                 WeatherCriteria criteria, Instant expiresAt, List<MeetingPlaces.Participant> participants,
                 Evaluation evaluation) {

        private Lobby withParticipants(List<MeetingPlaces.Participant> participants) {
            return new Lobby(id, owner, hostName, activity, period, criteria, expiresAt, participants, null);
        }

        private Lobby withEvaluation(Evaluation evaluation) {
            return new Lobby(id, owner, hostName, activity, period, criteria, expiresAt, participants, evaluation);
        }
    }

    record Evaluation(List<MeetingPlaces.Suggestion> suggestions, WeatherComparison.Result weather, SearchPeriod period) {
    }
}
