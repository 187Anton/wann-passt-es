package de.anton.wannpasstes;

import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Suggests one to three real places between the participants' start locations.
 * "Fair" means minimising the longest individual straight-line distance
 * (minimax); ties go to the smallest total distance. Only bundled, existing
 * places with at least 20,000 inhabitants are considered.
 */
@Service
public class MeetingPointFinder {

    static final int MAX_CANDIDATES = 3;
    static final int MIN_POPULATION = 20_000;
    static final double MIN_SEPARATION_KM = 20;
    static final double MIN_RADIUS_KM = 120;

    private final LargerPlaces largerPlaces;

    public MeetingPointFinder(LargerPlaces largerPlaces) {
        this.largerPlaces = largerPlaces;
    }

    public record StartPoint(double latitude, double longitude) {
    }

    public record Candidate(LargerPlaces.Place place, double maxDistanceKm, double totalDistanceKm) {
    }

    public List<Candidate> find(List<StartPoint> participants) {
        return find(participants, MAX_CANDIDATES);
    }

    public List<Candidate> find(List<StartPoint> participants, int maxCandidates) {
        if (participants == null || participants.size() < 2 || maxCandidates < 1) {
            return List.of();
        }

        double centerLatitude = participants.stream().mapToDouble(StartPoint::latitude).average().orElse(0);
        double centerLongitude = participants.stream().mapToDouble(StartPoint::longitude).average().orElse(0);

        double radius = Math.max(MIN_RADIUS_KM, 0.6 * maxPairwiseDistance(participants));

        List<Candidate> candidates = largerPlaces.all().stream()
                .filter(place -> place.population() >= MIN_POPULATION)
                .filter(place -> GeoDistance.kilometers(centerLatitude, centerLongitude,
                        place.latitude(), place.longitude()) <= radius)
                .map(place -> toCandidate(place, participants))
                .sorted(Comparator
                        .comparingDouble(Candidate::maxDistanceKm)
                        .thenComparingDouble(Candidate::totalDistanceKm)
                        .thenComparing(candidate -> -candidate.place().population()))
                .toList();

        if (candidates.isEmpty()) {
            // Participants outside the covered region: fall back to the nearest
            // bundled place to the centre, so there is at least one suggestion.
            return largerPlaces.all().stream()
                    .min(Comparator.comparingDouble(place -> GeoDistance.kilometers(
                            centerLatitude, centerLongitude, place.latitude(), place.longitude())))
                    .map(place -> List.of(toCandidate(place, participants)))
                    .orElse(List.of());
        }

        List<Candidate> chosen = new ArrayList<>();
        for (Candidate candidate : candidates) {
            if (chosen.size() >= maxCandidates) {
                break;
            }
            boolean tooClose = chosen.stream().anyMatch(existing -> GeoDistance.kilometers(
                    existing.place().latitude(), existing.place().longitude(),
                    candidate.place().latitude(), candidate.place().longitude()) < MIN_SEPARATION_KM);
            if (!tooClose) {
                chosen.add(candidate);
            }
        }
        return List.copyOf(chosen);
    }

    private static Candidate toCandidate(LargerPlaces.Place place, List<StartPoint> participants) {
        double maximum = 0;
        double total = 0;
        for (StartPoint participant : participants) {
            double distance = GeoDistance.kilometers(
                    participant.latitude(), participant.longitude(),
                    place.latitude(), place.longitude());
            maximum = Math.max(maximum, distance);
            total += distance;
        }
        return new Candidate(place, maximum, total);
    }

    private static double maxPairwiseDistance(List<StartPoint> participants) {
        double maximum = 0;
        for (int i = 0; i < participants.size(); i++) {
            for (int j = i + 1; j < participants.size(); j++) {
                maximum = Math.max(maximum, GeoDistance.kilometers(
                        participants.get(i).latitude(), participants.get(i).longitude(),
                        participants.get(j).latitude(), participants.get(j).longitude()));
            }
        }
        return maximum;
    }
}
