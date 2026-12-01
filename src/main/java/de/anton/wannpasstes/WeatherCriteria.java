package de.anton.wannpasstes;

import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;

record WeatherCriteria(TemperaturePreference temperature, WindPreference wind,
                       PrecipitationPreference precipitation, int minDurationMinutes) {

    Evaluation evaluate(TimeWindowService timeWindows, List<WeatherHour> hours,
                        SearchPeriod period, ZoneId zone, OffsetDateTime now) {
        OffsetDateTime start = period.startAt(zone);
        OffsetDateTime from = now.isAfter(start) ? now : start;
        OffsetDateTime to = period.endAt(zone);
        List<TimeWindow> windows = timeWindows.findSuitableWindows(hours, from, to,
                temperature, wind, precipitation, minDurationMinutes);
        boolean hasData = hours.stream().anyMatch(hour -> !hour.getTime().isBefore(from)
                && !hour.getTime().isAfter(to));
        return new Evaluation(windows, ResultView.of(windows, period, zone, now, hours), hasData);
    }

    record Evaluation(List<TimeWindow> windows, ResultView view, boolean hasData) {
    }
}
