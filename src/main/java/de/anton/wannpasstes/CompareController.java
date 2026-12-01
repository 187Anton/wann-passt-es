package de.anton.wannpasstes;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.constraints.Min;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriComponentsBuilder;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Compares two to five locations: resolves the selected places, validates the
 * search parameters and shows one ranked list of place and time window.
 */
@Controller
public class CompareController {

    static final String VIEW = "compare";
    static final int MIN_LOCATIONS = 2;
    static final int MAX_LOCATIONS = 5;

    private static final DateTimeFormatter GERMAN_DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy");

    private final GeocodingClient geocodingClient;
    private final LocationComparisonService comparisonService;

    public CompareController(GeocodingClient geocodingClient, LocationComparisonService comparisonService) {
        this.geocodingClient = geocodingClient;
        this.comparisonService = comparisonService;
    }

    /** A selected place with its link to remove it from the comparison. */
    public record SelectedPlace(GeocodingResponse.Location location, String details, String removeHref) {
    }

    @GetMapping("/compare")
    public String compare(
            @RequestParam(name = "locationIds", required = false) String locationIds,
            @RequestParam(name = "query", defaultValue = "") String query,
            @RequestParam(name = "selected", required = false) Integer selected,
            @RequestParam(name = "minDurationMinutes", defaultValue = "60")
            @Min(1) int minDurationMinutes,
            @RequestParam(name = "precipitationPreference", defaultValue = "LIGHT_DRIZZLE")
            PrecipitationPreference precipitationPreference,
            @RequestParam(name = "temperaturePreference", defaultValue = "MILD")
            TemperaturePreference temperaturePreference,
            @RequestParam(name = "windPreference", defaultValue = "WEAK")
            WindPreference windPreference,
            @RequestParam(name = "activity", defaultValue = "WALKING") Activity activity,
            @RequestParam(name = "customActivityName", required = false) String customActivityName,
            @RequestParam(name = "startDate", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(name = "endDate", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            Model model,
            HttpServletResponse response) {

        SearchSelection selection = new SearchSelection(activity, customActivityName, minDurationMinutes,
                temperaturePreference, windPreference, precipitationPreference, startDate, endDate);

        List<Integer> parsedIds = List.of();
        if (locationIds != null) {
            Optional<String> error = validateIds(locationIds);
            if (error.isPresent()) {
                model.addAttribute("compareError", error.get());
                setStatus(response, HttpServletResponse.SC_BAD_REQUEST);
            } else {
                parsedIds = parseIds(locationIds);
            }
        }

        List<GeocodingResponse.Location> locations = List.of();
        final List<Integer> chosenIds = parsedIds;
        if (parsedIds.size() >= MIN_LOCATIONS && parsedIds.size() <= MAX_LOCATIONS) {
            try {
                locations = parsedIds.stream().map(geocodingClient::getLocation).toList();
            } catch (RestClientException | IllegalArgumentException | DateTimeException exception) {
                model.addAttribute("weatherError",
                        "Die Orte oder die Wetterdaten konnten nicht geladen werden. "
                                + "Bitte versuche es später erneut.");
                setStatus(response, HttpServletResponse.SC_SERVICE_UNAVAILABLE);
                locations = List.of();
            }
        }

        model.addAttribute("locationIds", locationIds == null ? "" : locationIds);
        model.addAttribute("locations", locations);
        model.addAttribute("selectedPlaces", locations.stream()
                .map(location -> new SelectedPlace(
                        location,
                        details(location),
                        compareUrl(without(chosenIds, location.id()), selection.context(), null)))
                .toList());
        model.addAttribute("selected", selected);
        model.addAttribute("query", query.strip());
        model.addAttribute("minDurationMinutes", minDurationMinutes);
        model.addAttribute("activity", activity);
        model.addAttribute("activities", Activity.values());
        model.addAttribute("activityLabel", ActivityNames.label(activity, customActivityName));
        model.addAttribute("customActivityName",
                activity.isCustom() ? ActivityNames.normalize(customActivityName) : "");
        model.addAttribute("temperaturePreference", temperaturePreference);
        model.addAttribute("temperaturePreferences", TemperaturePreference.values());
        model.addAttribute("windPreference", windPreference);
        model.addAttribute("windPreferences", WindPreference.values());
        model.addAttribute("precipitationPreference", precipitationPreference);
        model.addAttribute("precipitationPreferences", PrecipitationPreference.values());
        model.addAttribute("startDate", startDate == null ? "" : startDate.toString());
        model.addAttribute("endDate", endDate == null ? "" : endDate.toString());
        model.addAttribute("context", selection.context());

        addSearchChoices(model, selection, query, parsedIds);

        if (locations.size() < MIN_LOCATIONS || model.containsAttribute("weatherError")
                || model.containsAttribute("compareError")) {
            return VIEW;
        }

        GeocodingResponse.Location first = locations.getFirst();
        if (first.timezone() == null || first.timezone().isBlank()) {
            model.addAttribute("weatherError",
                    "Die Orte oder die Wetterdaten konnten nicht geladen werden. "
                            + "Bitte versuche es später erneut.");
            setStatus(response, HttpServletResponse.SC_SERVICE_UNAVAILABLE);
            return VIEW;
        }
        ZoneId zone = ZoneId.of(first.timezone());
        OffsetDateTime now = OffsetDateTime.now(zone);
        LocalDate today = now.toLocalDate();
        LocalDate lastDate = SearchPeriod.lastForecastDate(today);
        SearchPeriod period = SearchPeriod.resolve(null, startDate, endDate, today);

        model.addAttribute("minSearchDate", today.toString());
        model.addAttribute("maxSearchDate", lastDate.toString());
        model.addAttribute("startDate", period.startDate().toString());
        model.addAttribute("endDate", period.endDate().toString());
        model.addAttribute("periodLabel", periodLabel(period));

        Optional<SearchPeriod.Problem> dateProblem = period.validate(today);
        if (dateProblem.isPresent()) {
            model.addAttribute("dateError", dateErrorMessage(dateProblem.get(), today, lastDate));
            setStatus(response, HttpServletResponse.SC_BAD_REQUEST);
            return VIEW;
        }
        Optional<String> activityProblem = ActivityNames.validate(activity, customActivityName);
        if (activityProblem.isPresent()) {
            model.addAttribute("activityError", activityProblem.get());
            setStatus(response, HttpServletResponse.SC_BAD_REQUEST);
            return VIEW;
        }

        try {
            List<LocationComparisonService.PlaceResult> results = comparisonService.compare(
                    locations, period, temperaturePreference, windPreference,
                    precipitationPreference, minDurationMinutes);
            model.addAttribute("results", results);
            model.addAttribute("searchPerformed", true);
            model.addAttribute("selectLinks", results.stream()
                    .collect(java.util.stream.Collectors.toMap(
                            result -> result.location().id(),
                            result -> compareUrl(chosenIds, selection.context(), result.location().id()))));

            if (selected != null) {
                results.stream()
                        .filter(result -> result.location().id() == selected)
                        .findFirst()
                        .ifPresent(result -> {
                            model.addAttribute("selectedResult", result);
                            model.addAttribute("selectedName", result.location().name());
                        });
            }
        } catch (RestClientException | DateTimeException exception) {
            model.addAttribute("weatherError",
                    "Die Wetterdaten konnten nicht geladen werden. Bitte versuche es später erneut.");
            setStatus(response, HttpServletResponse.SC_SERVICE_UNAVAILABLE);
        }

        return VIEW;
    }

    private void addSearchChoices(
            Model model, SearchSelection selection, String query, List<Integer> parsedIds) {

        String searchTerm = query.strip();
        List<LocationSearchController.LocationChoice> choices = List.of();
        if (searchTerm.length() >= 2) {
            try {
                List<GeocodingResponse.Location> found = geocodingClient.search(searchTerm);
                choices = found.stream()
                        .filter(location -> !parsedIds.contains(location.id()))
                        .map(location -> new LocationSearchController.LocationChoice(
                                location,
                                details(location),
                                compareUrl(append(parsedIds, location.id()), selection.context(), null)))
                        .toList();
            } catch (RestClientException exception) {
                model.addAttribute("locationError",
                        "Die Ortssuche ist gerade nicht verfügbar. Bitte versuche es später noch einmal.");
            }
        }
        model.addAttribute("choices", choices);
        model.addAttribute("searchPerformed", searchTerm.length() >= 2);
    }

    static List<Integer> parseIds(String locationIds) {
        if (locationIds == null || locationIds.isBlank()) {
            return List.of();
        }
        Set<Integer> ids = new LinkedHashSet<>();
        for (String part : locationIds.split(",")) {
            String trimmed = part.strip();
            if (trimmed.isEmpty()) {
                continue;
            }
            ids.add(Integer.parseInt(trimmed));
        }
        return List.copyOf(ids);
    }

    /** Returns a German message for invalid, duplicate or too many locations. */
    static Optional<String> validateIds(String rawIds) {
        List<String> parts = new ArrayList<>();
        if (rawIds != null) {
            for (String part : rawIds.split(",")) {
                if (!part.isBlank()) {
                    parts.add(part.strip());
                }
            }
        }
        if (parts.size() < MIN_LOCATIONS) {
            return Optional.of("Bitte wähle mindestens zwei Orte aus.");
        }
        if (parts.size() > MAX_LOCATIONS) {
            return Optional.of("Es lassen sich höchstens fünf Orte vergleichen.");
        }
        if (new LinkedHashSet<>(parts).size() != parts.size()) {
            return Optional.of("Jeder Ort darf in einem Vergleich nur einmal vorkommen.");
        }
        for (String part : parts) {
            try {
                if (Integer.parseInt(part) < 1) {
                    return Optional.of("Mindestens ein ausgewählter Ort ist ungültig. Bitte wähle ihn neu aus.");
                }
            } catch (NumberFormatException exception) {
                return Optional.of("Mindestens ein ausgewählter Ort ist ungültig. Bitte wähle ihn neu aus.");
            }
        }
        return Optional.empty();
    }

    static Optional<String> validateIds(List<Integer> ids) {
        return validateIds(ids.stream().map(String::valueOf)
                .collect(java.util.stream.Collectors.joining(",")));
    }

    private static String compareUrl(List<Integer> ids, Map<String, String> context, Integer selected) {
        String joined = ids.stream().map(String::valueOf)
                .collect(java.util.stream.Collectors.joining(","));
        Map<String, String> params = new LinkedHashMap<>();
        if (!joined.isEmpty()) {
            params.put("locationIds", joined);
        }
        context.forEach((name, value) -> {
            if (value != null && !value.isBlank()) {
                params.put(name, value);
            }
        });
        if (selected != null) {
            params.put("selected", String.valueOf(selected));
        }

        UriComponentsBuilder builder = UriComponentsBuilder.fromPath("/compare");
        List<String> values = new ArrayList<>();
        params.forEach((name, value) -> {
            builder.queryParam(name, "{v" + values.size() + "}");
            values.add(value);
        });
        return builder.encode().buildAndExpand(values.toArray()).toUriString();
    }

    private static List<Integer> append(List<Integer> ids, int id) {
        List<Integer> result = new ArrayList<>(ids);
        result.add(id);
        return result;
    }

    private static List<Integer> without(List<Integer> ids, int id) {
        return ids.stream().filter(existing -> existing != id).toList();
    }

    private static String details(GeocodingResponse.Location location) {
        return java.util.stream.Stream.of(location.region(), location.country())
                .filter(part -> part != null && !part.isBlank())
                .collect(java.util.stream.Collectors.joining(", "));
    }

    private static String dateErrorMessage(SearchPeriod.Problem problem, LocalDate today, LocalDate lastDate) {
        return switch (problem) {
            case END_BEFORE_START -> "Das Enddatum liegt vor dem Startdatum. "
                    + "Bitte wähle ein Enddatum, das gleich oder später als das Startdatum ist.";
            case OUTSIDE_FORECAST -> "Bitte wähle Daten zwischen dem " + GERMAN_DATE.format(today)
                    + " und dem " + GERMAN_DATE.format(lastDate)
                    + ". Für andere Tage liegt keine Vorhersage vor.";
        };
    }

    private static String periodLabel(SearchPeriod period) {
        if (period.isSingleDay()) {
            return "am " + GERMAN_DATE.format(period.startDate());
        }
        return "vom " + GERMAN_DATE.format(period.startDate()) + " bis " + GERMAN_DATE.format(period.endDate());
    }

    private static void setStatus(HttpServletResponse response, int status) {
        if (response != null) {
            response.setStatus(status);
        }
    }

    /** Search parameters carried through links. */
    record SearchSelection(
            Activity activity,
            String customActivityName,
            int minDurationMinutes,
            TemperaturePreference temperaturePreference,
            WindPreference windPreference,
            PrecipitationPreference precipitationPreference,
            LocalDate startDate,
            LocalDate endDate) {

        Map<String, String> context() {
            Map<String, String> context = new LinkedHashMap<>();
            context.put("activity", activity.name());
            context.put("customActivityName",
                    activity.isCustom() ? ActivityNames.normalize(customActivityName) : "");
            context.put("minDurationMinutes", String.valueOf(minDurationMinutes));
            context.put("temperaturePreference", temperaturePreference.name());
            context.put("windPreference", windPreference.name());
            context.put("precipitationPreference", precipitationPreference.name());
            if (startDate != null) {
                context.put("startDate", startDate.toString());
            }
            if (endDate != null) {
                context.put("endDate", endDate.toString());
            }
            return context;
        }
    }
}
