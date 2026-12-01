package de.anton.wannpasstes;

import java.util.List;

/**
 * Result of comparing the weather at several places: a common ranking of
 * (place, time window) pairs and a summary per place.
 *
 * @param ranking all suitable windows of all places, best first
 * @param places  one entry per compared place, in the order of the input
 */
public record PlaceComparison(List<Entry> ranking, List<PlaceResult> places, String periodLabel) {

    /** How many ranking entries are shown at most. */
    public static final int SHOWN_ENTRIES = 10;

    /**
     * One time window at one place.
     *
     * @param rank       1-based position in the common ranking
     * @param placeIndex index of the place in the input
     * @param dayLabel   start day, e.g. "Sa 06.12."
     */
    public record Entry(
            int rank,
            int placeIndex,
            Place place,
            String dayLabel,
            ResultView.WindowView window,
            long durationMinutes) {
    }

    /**
     * Summary for one place.
     *
     * @param hasData  whether usable forecast data exists in the period
     * @param bestRank rank of the place's best window, {@code null} without windows
     */
    public record PlaceResult(
            int index,
            Place place,
            boolean hasData,
            int windowCount,
            String longestLabel,
            String totalLabel,
            Integer bestRank) {

        public boolean hasWindows() {
            return windowCount > 0;
        }
    }

    public boolean hasWindows() {
        return !ranking.isEmpty();
    }

    /** The first {@link #SHOWN_ENTRIES} entries of the ranking. */
    public List<Entry> shownEntries() {
        return ranking.stream().limit(SHOWN_ENTRIES).toList();
    }

    public int hiddenEntryCount() {
        return Math.max(0, ranking.size() - SHOWN_ENTRIES);
    }

    /** Places ordered by their best window (places without windows last, in input order). */
    public List<PlaceResult> placesByRank() {
        return places.stream()
                .sorted(java.util.Comparator.comparing(
                        (PlaceResult result) -> result.bestRank() == null ? Integer.MAX_VALUE : result.bestRank()))
                .toList();
    }
}
