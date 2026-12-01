package de.anton.wannpasstes;

import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

@Service
class WeatherComparison {

    private final WeatherClient client;
    private final TimeWindowService timeWindows;

    WeatherComparison(WeatherClient client, TimeWindowService timeWindows) {
        this.client = client;
        this.timeWindows = timeWindows;
    }

    static LocalDate latestLocalDate(List<GeocodingResponse.Location> places, Instant now) {
        return places.stream()
                .map(place -> now.atZone(place.zone()).toLocalDate())
                .max(LocalDate::compareTo).orElseThrow();
    }

    Result compare(List<GeocodingResponse.Location> places, SearchPeriod period,
                   WeatherCriteria criteria, Instant now) {
        for (var place : places) {
            LocalDate today = now.atZone(place.zone()).toLocalDate();
            period.validate(today).ifPresent(problem -> {
                throw new PlanningInputException(place.name() + " · "
                        + SearchPeriod.describeProblem(problem, today));
            });
        }

        List<List<WeatherHour>> forecasts = client.fetchForecasts(places);
        List<PlaceResult> results = new ArrayList<>();
        List<RankedWindow> ranking = new ArrayList<>();
        for (int i = 0; i < places.size(); i++) {
            var place = places.get(i);
            var zone = place.zone();
            var evaluation = criteria.evaluate(timeWindows, forecasts.get(i), period, zone,
                    OffsetDateTime.ofInstant(now, zone));
            results.add(new PlaceResult(place, evaluation.view(), evaluation.hasData()));
            for (ResultView.DayGroup group : evaluation.view().groups()) {
                for (ResultView.WindowView window : group.windows()) {
                    Instant start = OffsetDateTime.parse(window.startIso()).toInstant();
                    Instant end = OffsetDateTime.parse(window.endIso()).toInstant();
                    long duration = Duration.between(start, end).toMinutes();
                    ranking.add(new RankedWindow(place, group.label(), window, duration, start));
                }
            }
        }
        ranking.sort(Comparator.comparingLong(RankedWindow::duration).reversed()
                .thenComparing(RankedWindow::start)
                .thenComparingInt(entry -> entry.place().id()));
        return new Result(List.copyOf(results), List.copyOf(ranking));
    }

    record Result(List<PlaceResult> places, List<RankedWindow> ranking) {
    }

    record PlaceResult(GeocodingResponse.Location place, ResultView timeline, boolean hasData) {
    }

    record RankedWindow(GeocodingResponse.Location place, String dayLabel, ResultView.WindowView window,
                        long duration, Instant start) {
    }
}
