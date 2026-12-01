package de.anton.wannpasstes;

import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

@Service
class MeetingPlaces {

    private static final double EARTH_RADIUS_KM = 6371;
    private static final double MIN_CITY_SEPARATION_KM = 12;
    private static final int MAX_SUGGESTIONS = 3;

    private final CityCatalog catalog;

    MeetingPlaces(CityCatalog catalog) {
        this.catalog = catalog;
    }

    List<Suggestion> suggest(List<Participant> participants) {
        double diameter = 0;
        for (int i = 0; i < participants.size(); i++) {
            for (int j = 0; j < i; j++) {
                diameter = Math.max(diameter, distance(participants.get(i).start(), participants.get(j).start()));
            }
        }

        List<ScoredCity> ranked = catalog.cities().stream()
                .map(city -> score(city, participants))
                .sorted(Comparator.comparingDouble(ScoredCity::maximum)
                        .thenComparingDouble(ScoredCity::total)
                        .thenComparing(Comparator.comparingInt((ScoredCity city) -> city.city().population()).reversed())
                        .thenComparingInt(city -> city.city().place().id()))
                .toList();
        if (ranked.isEmpty()) {
            return List.of();
        }

        // A shared radius defines the compromise area around the starting places.
        // In sparse areas expand just enough to include the best available city.
        double best = ranked.getFirst().maximum();
        double radius = Math.max(diameter * 0.60, best + Math.clamp(diameter * 0.10, 10, 35));
        List<Suggestion> suggestions = new ArrayList<>();
        for (ScoredCity candidate : ranked) {
            if (candidate.maximum() > radius || suggestions.size() == MAX_SUGGESTIONS) {
                break;
            }
            var place = candidate.city().place();
            if (suggestions.stream().noneMatch(previous -> distance(previous.place(), place) < MIN_CITY_SEPARATION_KM)) {
                suggestions.add(new Suggestion(place, candidate.distances()));
            }
        }
        return List.copyOf(suggestions);
    }

    private static ScoredCity score(CityCatalog.City city, List<Participant> participants) {
        List<Distance> distances = participants.stream()
                .map(participant -> new Distance(participant.name(), distance(participant.start(), city.place())))
                .toList();
        return new ScoredCity(city, distances,
                distances.stream().mapToDouble(Distance::kilometers).max().orElseThrow(),
                distances.stream().mapToDouble(Distance::kilometers).sum());
    }

    static double distance(GeocodingResponse.Location start, GeocodingResponse.Location end) {
        double a = Math.toRadians(start.latitude());
        double b = Math.toRadians(end.latitude());
        double sinLatitude = Math.sin((b - a) / 2);
        double sinLongitude = Math.sin(Math.toRadians(end.longitude() - start.longitude()) / 2);
        double haversine = sinLatitude * sinLatitude + Math.cos(a) * Math.cos(b) * sinLongitude * sinLongitude;
        return 2 * EARTH_RADIUS_KM * Math.asin(Math.sqrt(Math.clamp(haversine, 0, 1)));
    }

    record Participant(String name, GeocodingResponse.Location start) {
    }

    record Distance(String participantName, double kilometers) {
        public String label() {
            if (kilometers > 0 && kilometers < 1) {
                return "< 1 km";
            }
            return Math.round(kilometers) + " km";
        }
    }

    record Suggestion(GeocodingResponse.Location place, List<Distance> distances) {
    }

    private record ScoredCity(CityCatalog.City city, List<Distance> distances, double maximum, double total) {
    }
}
