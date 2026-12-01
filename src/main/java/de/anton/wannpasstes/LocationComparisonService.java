package de.anton.wannpasstes;

import org.springframework.stereotype.Service;

import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Compares the same search period and weather wishes for several locations.
 * Weather data is requested in batches: all locations that share a time zone
 * are fetched with one Open-Meteo request.
 */
@Service
public class LocationComparisonService {

    private final WeatherClient weatherClient;
    private final TimeWindowService timeWindowService;

    public LocationComparisonService(WeatherClient weatherClient, TimeWindowService timeWindowService) {
        this.weatherClient = weatherClient;
        this.timeWindowService = timeWindowService;
    }

    /**
     * One location of the comparison. {@code bestWindow} is the longest
     * suitable window (or {@code null}); {@code rank} starts at 1.
     */
    public record PlaceResult(
            GeocodingResponse.Location location,
            ZoneId zone,
            ResultView view,
            List<TimeWindow> windows,
            ResultView.WindowView bestWindow,
            boolean hasData,
            int rank) {

        public boolean hasWindows() {
            return bestWindow != null;
        }
    }

    public List<PlaceResult> compare(
            List<GeocodingResponse.Location> locations,
            SearchPeriod period,
            TemperaturePreference temperaturePreference,
            WindPreference windPreference,
            PrecipitationPreference precipitationPreference,
            int minDurationMinutes) {

        Map<String, List<Integer>> groups = new LinkedHashMap<>();
        for (int i = 0; i < locations.size(); i++) {
            groups.computeIfAbsent(zoneOf(locations.get(i)).getId(), ignored -> new ArrayList<>()).add(i);
        }

        Map<Integer, List<WeatherHour>> forecasts = new LinkedHashMap<>();
        for (List<Integer> group : groups.values()) {
            ZoneId zone = zoneOf(locations.get(group.getFirst()));
            List<WeatherClient.Coordinates> coordinates = group.stream()
                    .map(index -> new WeatherClient.Coordinates(
                            locations.get(index).latitude(), locations.get(index).longitude()))
                    .toList();
            List<List<WeatherHour>> hours = weatherClient.fetchForecasts(coordinates, zone);
            for (int i = 0; i < group.size(); i++) {
                forecasts.put(group.get(i), i < hours.size() ? hours.get(i) : List.of());
            }
        }

        List<PlaceResult> results = new ArrayList<>();
        for (int i = 0; i < locations.size(); i++) {
            results.add(evaluate(locations.get(i), forecasts.getOrDefault(i, List.of()),
                    period, temperaturePreference, windPreference, precipitationPreference,
                    minDurationMinutes));
        }

        results.sort(Comparator
                .comparing((PlaceResult result) -> result.bestWindow() == null)
                .thenComparing(result -> -longestMinutes(result))
                .thenComparing(result -> -totalMinutes(result))
                .thenComparing(result -> result.location().name(), String.CASE_INSENSITIVE_ORDER));

        List<PlaceResult> ranked = new ArrayList<>();
        for (int i = 0; i < results.size(); i++) {
            PlaceResult result = results.get(i);
            ranked.add(new PlaceResult(result.location(), result.zone(), result.view(), result.windows(),
                    result.bestWindow(), result.hasData(), i + 1));
        }
        return ranked;
    }

    private PlaceResult evaluate(
            GeocodingResponse.Location location,
            List<WeatherHour> hours,
            SearchPeriod period,
            TemperaturePreference temperaturePreference,
            WindPreference windPreference,
            PrecipitationPreference precipitationPreference,
            int minDurationMinutes) {

        ZoneId zone = zoneOf(location);
        OffsetDateTime now = OffsetDateTime.now(zone);
        OffsetDateTime from = now.isAfter(period.startAt(zone)) ? now : period.startAt(zone);
        OffsetDateTime to = period.endAt(zone);

        boolean hasData = hours.stream()
                .anyMatch(hour -> hour.getTime() != null
                        && !hour.getTime().isBefore(from) && !hour.getTime().isAfter(to));

        List<TimeWindow> windows = timeWindowService.findSuitableWindows(
                hours, from, to, temperaturePreference, windPreference, precipitationPreference,
                minDurationMinutes);

        ResultView.WindowView best = windows.stream()
                .max(Comparator.comparingLong(TimeWindow::durationMinutes))
                .map(window -> ResultView.windowView(window, zone, hours))
                .orElse(null);

        return new PlaceResult(
                location,
                zone,
                ResultView.of(windows, period, zone, now, hours),
                windows,
                best,
                hasData,
                0);
    }

    static long longestMinutes(PlaceResult result) {
        return result.windows().stream().mapToLong(TimeWindow::durationMinutes).max().orElse(0);
    }

    static long totalMinutes(PlaceResult result) {
        return result.windows().stream().mapToLong(TimeWindow::durationMinutes).sum();
    }

    private static ZoneId zoneOf(GeocodingResponse.Location location) {
        return ZoneId.of(location.timezone());
    }
}
