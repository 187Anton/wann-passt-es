package de.anton.wannpasstes;

import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientException;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Compares the weather at several places for the same search: loads the
 * forecasts of all places with one bundled request and ranks every suitable
 * time window of every place in one common list.
 * <p>
 * Ranking: the longest window first; for equal length the earlier one; for
 * equal start the place entered first. All listed windows meet every weather
 * wish, so the length decides how well a place fits.
 */
@Service
public class PlaceComparisonService {

    static final Comparator<PlaceComparison.Entry> RANKING = Comparator
            .comparingLong(PlaceComparison.Entry::durationMinutes).reversed()
            .thenComparing(entry -> OffsetDateTime.parse(entry.window().startIso()).toInstant())
            .thenComparingInt(PlaceComparison.Entry::placeIndex);

    private final WeatherClient weatherClient;
    private final TimeWindowService timeWindowService;

    public PlaceComparisonService(WeatherClient weatherClient, TimeWindowService timeWindowService) {
        this.weatherClient = weatherClient;
        this.timeWindowService = timeWindowService;
    }

    /**
     * Loads the forecasts and ranks the windows.
     *
     * @throws RestClientException if the weather API is not available
     */
    public PlaceComparison compare(
            List<Place> places,
            SearchPeriod period,
            TemperaturePreference temperaturePreference,
            WindPreference windPreference,
            PrecipitationPreference precipitationPreference,
            int minDurationMinutes,
            OffsetDateTime now) {

        List<List<WeatherHour>> forecasts = weatherClient.fetchForecasts(places);
        return rank(places, forecasts, period, temperaturePreference, windPreference,
                precipitationPreference, minDurationMinutes, now);
    }

    /** Ranks the windows of already loaded forecasts ({@code forecasts} in the order of {@code places}). */
    public PlaceComparison rank(
            List<Place> places,
            List<List<WeatherHour>> forecasts,
            SearchPeriod period,
            TemperaturePreference temperaturePreference,
            WindPreference windPreference,
            PrecipitationPreference precipitationPreference,
            int minDurationMinutes,
            OffsetDateTime now) {

        List<PlaceComparison.Entry> entries = new ArrayList<>();
        List<List<TimeWindow>> windowsPerPlace = new ArrayList<>();
        List<Boolean> hasData = new ArrayList<>();

        for (int index = 0; index < places.size(); index++) {
            Place place = places.get(index);
            List<WeatherHour> hours = index < forecasts.size() ? forecasts.get(index) : List.of();
            OffsetDateTime start = period.startAt(place.zone());
            OffsetDateTime from = now.isAfter(start) ? now : start;
            OffsetDateTime to = period.endAt(place.zone());

            hasData.add(hours.stream().anyMatch(hour -> !hour.getTime().isBefore(from) && !hour.getTime().isAfter(to)));
            List<TimeWindow> windows = from.isBefore(to)
                    ? timeWindowService.findSuitableWindows(hours, from, to, temperaturePreference,
                            windPreference, precipitationPreference, minDurationMinutes)
                    : List.of();
            windowsPerPlace.add(windows);

            for (TimeWindow window : windows) {
                entries.add(new PlaceComparison.Entry(
                        0, index, place,
                        ResultView.dayLabel(window.start().atZoneSameInstant(place.zone()).toLocalDate()),
                        ResultView.windowView(window, place.zone(), hours),
                        window.durationMinutes()));
            }
        }

        entries.sort(RANKING);
        List<PlaceComparison.Entry> ranking = new ArrayList<>();
        for (int i = 0; i < entries.size(); i++) {
            PlaceComparison.Entry entry = entries.get(i);
            ranking.add(new PlaceComparison.Entry(i + 1, entry.placeIndex(), entry.place(), entry.dayLabel(),
                    entry.window(), entry.durationMinutes()));
        }

        List<PlaceComparison.PlaceResult> results = new ArrayList<>();
        for (int index = 0; index < places.size(); index++) {
            int placeIndex = index;
            List<TimeWindow> windows = windowsPerPlace.get(index);
            long longest = windows.stream().mapToLong(TimeWindow::durationMinutes).max().orElse(0);
            long total = windows.stream().mapToLong(TimeWindow::durationMinutes).sum();
            Integer bestRank = ranking.stream()
                    .filter(entry -> entry.placeIndex() == placeIndex)
                    .map(PlaceComparison.Entry::rank)
                    .findFirst()
                    .orElse(null);
            results.add(new PlaceComparison.PlaceResult(
                    index, places.get(index), hasData.get(index), windows.size(),
                    windows.isEmpty() ? "" : ResultView.formatDuration(longest),
                    windows.isEmpty() ? "" : ResultView.formatDuration(total),
                    bestRank));
        }

        String periodLabel = ResultView.dayLabel(period.startDate())
                + (period.isSingleDay() ? "" : " – " + ResultView.dayLabel(period.endDate()));
        return new PlaceComparison(List.copyOf(ranking), List.copyOf(results), periodLabel);
    }
}
