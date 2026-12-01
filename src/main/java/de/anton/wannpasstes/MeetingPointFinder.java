package de.anton.wannpasstes;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Suggests real, larger towns between the start places of a group.
 * <p>
 * Fairness means: the longest individual journey (as the crow flies) should be
 * as short as possible ("minimax"). The search therefore works in three steps:
 * <ol>
 *     <li><b>Area:</b> the point that minimises the longest distance to all start
 *     places (centre of the smallest circle around them) and a circle around it
 *     whose radius grows with the spread of the group
 *     ({@value #AREA_SHARE} of the smallest circle's radius, at least
 *     {@value #MIN_AREA_KM} km). If it contains fewer than three towns it is
 *     enlarged step by step.</li>
 *     <li><b>Candidates:</b> the towns of the {@link CityCatalog} (at least 15,000
 *     inhabitants) inside the area, so every suggestion is an existing town and
 *     never a point in a forest or a field.</li>
 *     <li><b>Order:</b> shortest longest journey first; ties are broken by the
 *     shorter total distance and then by the larger town. Up to three towns are
 *     chosen that are at least a few kilometres apart, so the suggestions are
 *     real alternatives and not neighbouring suburbs.</li>
 * </ol>
 */
@Component
public class MeetingPointFinder {

    static final int MAX_SUGGESTIONS = 3;
    static final double AREA_SHARE = 0.35;
    static final double MIN_AREA_KM = 20;
    static final double MAX_AREA_KM = 400;

    /** A start place given by its coordinates. */
    public record Origin(double latitude, double longitude) {
    }

    /**
     * A suggested town with the distance of every origin (in the order of the
     * origins), the longest and the total distance.
     */
    public record Suggestion(CityCatalog.City city, List<Double> distancesKm, double longestKm, double totalKm) {
    }

    /**
     * Result of the search: centre and radius of the searched area and the
     * suggestions, best first (empty if there is no town in reach).
     */
    public record Result(double centreLatitude, double centreLongitude, double areaRadiusKm,
                         List<Suggestion> suggestions) {
    }

    private final CityCatalog catalog;

    public MeetingPointFinder(CityCatalog catalog) {
        this.catalog = catalog;
    }

    public Result find(List<Origin> origins) {
        if (origins.isEmpty()) {
            throw new IllegalArgumentException("At least one origin is required");
        }
        double[] centre = fairCentre(origins);
        double enclosingRadius = origins.stream()
                .mapToDouble(origin -> GeoDistance.kilometers(centre[0], centre[1], origin.latitude(), origin.longitude()))
                .max().orElse(0);

        double radius = Math.max(MIN_AREA_KM, AREA_SHARE * enclosingRadius);
        List<CityCatalog.City> inArea = citiesWithin(centre, radius);
        while (inArea.size() < MAX_SUGGESTIONS && radius < MAX_AREA_KM) {
            radius = Math.min(MAX_AREA_KM, radius * 1.5);
            inArea = citiesWithin(centre, radius);
        }

        List<Suggestion> ranked = inArea.stream()
                .map(city -> suggestion(city, origins))
                .sorted(Comparator.comparingDouble(Suggestion::longestKm)
                        .thenComparingDouble(Suggestion::totalKm)
                        .thenComparing(suggestion -> -suggestion.city().population()))
                .toList();

        // Suggestions should be real alternatives, not neighbouring suburbs.
        double spacing = Math.max(5, radius / 5);
        List<Suggestion> chosen = new ArrayList<>();
        for (Suggestion candidate : ranked) {
            boolean farEnough = chosen.stream().allMatch(other -> GeoDistance.kilometers(
                    other.city().latitude(), other.city().longitude(),
                    candidate.city().latitude(), candidate.city().longitude()) >= spacing);
            if (farEnough) {
                chosen.add(candidate);
            }
            if (chosen.size() == MAX_SUGGESTIONS) {
                break;
            }
        }
        return new Result(centre[0], centre[1], radius, List.copyOf(chosen));
    }

    private List<CityCatalog.City> citiesWithin(double[] centre, double radiusKm) {
        return catalog.cities().stream()
                .filter(city -> GeoDistance.kilometers(centre[0], centre[1], city.latitude(), city.longitude()) <= radiusKm)
                .toList();
    }

    private static Suggestion suggestion(CityCatalog.City city, List<Origin> origins) {
        List<Double> distances = origins.stream()
                .map(origin -> GeoDistance.kilometers(origin.latitude(), origin.longitude(),
                        city.latitude(), city.longitude()))
                .toList();
        double longest = distances.stream().mapToDouble(Double::doubleValue).max().orElse(0);
        double total = distances.stream().mapToDouble(Double::doubleValue).sum();
        return new Suggestion(city, distances, longest, total);
    }

    /**
     * The point with the smallest maximum distance to all origins: the centre
     * of the smallest circle enclosing them. That circle is defined by two of
     * the origins (as diameter) or by three (circumcircle), so all pairs and
     * triples are checked, which is exact and fast for small groups. Works in a
     * local equirectangular projection (kilometres), which is accurate enough
     * for groups within a few hundred kilometres.
     */
    static double[] fairCentre(List<Origin> origins) {
        double referenceLatitude = origins.stream().mapToDouble(Origin::latitude).average().orElse(0);
        double kmPerDegreeLatitude = Math.toRadians(GeoDistance.EARTH_RADIUS_KM);
        double kmPerDegreeLongitude = kmPerDegreeLatitude * Math.cos(Math.toRadians(referenceLatitude));
        int n = origins.size();
        double[] xs = new double[n];
        double[] ys = new double[n];
        for (int i = 0; i < n; i++) {
            xs[i] = origins.get(i).longitude() * kmPerDegreeLongitude;
            ys[i] = origins.get(i).latitude() * kmPerDegreeLatitude;
        }

        double[] best = {xs[0], ys[0], 0};
        if (n > 1) {
            best = null;
            for (int i = 0; i < n; i++) {
                for (int j = i + 1; j < n; j++) {
                    best = smaller(best, enclosing(xs, ys,
                            (xs[i] + xs[j]) / 2, (ys[i] + ys[j]) / 2));
                    for (int k = j + 1; k < n; k++) {
                        double[] centre = circumcentre(xs[i], ys[i], xs[j], ys[j], xs[k], ys[k]);
                        if (centre != null) {
                            best = smaller(best, enclosing(xs, ys, centre[0], centre[1]));
                        }
                    }
                }
            }
        }
        double longitude = kmPerDegreeLongitude == 0 ? origins.getFirst().longitude() : best[0] / kmPerDegreeLongitude;
        return new double[] {best[1] / kmPerDegreeLatitude, longitude};
    }

    /** Centre and radius of the circle around (x, y) that just encloses all points. */
    private static double[] enclosing(double[] xs, double[] ys, double x, double y) {
        double radius = 0;
        for (int i = 0; i < xs.length; i++) {
            radius = Math.max(radius, Math.hypot(xs[i] - x, ys[i] - y));
        }
        return new double[] {x, y, radius};
    }

    private static double[] smaller(double[] current, double[] candidate) {
        return current == null || candidate[2] < current[2] - 1e-9 ? candidate : current;
    }

    /** Centre of the circle through three points, or {@code null} if they are on one line. */
    private static double[] circumcentre(double ax, double ay, double bx, double by, double cx, double cy) {
        double d = 2 * (ax * (by - cy) + bx * (cy - ay) + cx * (ay - by));
        if (Math.abs(d) < 1e-9) {
            return null;
        }
        double a2 = ax * ax + ay * ay;
        double b2 = bx * bx + by * by;
        double c2 = cx * cx + cy * cy;
        return new double[] {
                (a2 * (by - cy) + b2 * (cy - ay) + c2 * (ay - by)) / d,
                (a2 * (cx - bx) + b2 * (ax - cx) + c2 * (bx - ax)) / d};
    }
}
