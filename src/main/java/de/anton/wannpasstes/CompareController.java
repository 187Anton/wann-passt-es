package de.anton.wannpasstes;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.constraints.Min;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.client.RestClientException;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Compares 2 to 5 places for one search and shows a common ranking of place
 * and time window. Places are entered as names or postal codes; ambiguous
 * names are offered as a choice ({@code choice0} … {@code choice4}).
 */
@Controller
public class CompareController {

    static final int MIN_PLACES = 2;
    static final int MAX_PLACES = 5;
    static final String VIEW = "compare";

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(CompareController.class);
    private static final DateTimeFormatter GERMAN_DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy");

    private final PlaceResolver placeResolver;
    private final PlaceComparisonService comparisonService;

    public CompareController(PlaceResolver placeResolver, PlaceComparisonService comparisonService) {
        this.placeResolver = placeResolver;
        this.comparisonService = comparisonService;
    }

    /**
     * One input field for a place.
     *
     * @param choices candidates if the input is ambiguous
     * @param place   the resolved place, if any
     */
    public record Slot(int index, String text, String error, List<PlaceResolver.Choice> choices, Place place) {

        public int number() {
            return index + 1;
        }

        public boolean hasError() {
            return error != null;
        }

        public boolean isAmbiguous() {
            return !choices.isEmpty();
        }

        Slot withError(String message) {
            return new Slot(index, text, message, choices, null);
        }
    }

    @GetMapping("/compare")
    public String compare(
            @RequestParam(name = "place", required = false) List<String> placeTexts,
            @RequestParam Map<String, String> parameters,
            @RequestParam(name = "activity", defaultValue = "WALKING") Activity activity,
            @RequestParam(name = "activityName", required = false) String activityName,
            @RequestParam(name = "template", required = false) ActivityTemplate template,
            @RequestParam(name = "minDurationMinutes", defaultValue = "60") @Min(1) int minDurationMinutes,
            @RequestParam(name = "temperaturePreference", defaultValue = "MILD")
            TemperaturePreference temperaturePreference,
            @RequestParam(name = "windPreference", defaultValue = "WEAK") WindPreference windPreference,
            @RequestParam(name = "precipitationPreference", defaultValue = "LIGHT_DRIZZLE")
            PrecipitationPreference precipitationPreference,
            @RequestParam(name = "startDate", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(name = "endDate", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            Model model,
            HttpServletResponse response) {

        if (template != null) {
            activity = Activity.CUSTOM;
            activityName = template.getActivityName();
            temperaturePreference = template.getTemperaturePreference();
            windPreference = template.getWindPreference();
            precipitationPreference = template.getPrecipitationPreference();
        }
        String customName = activity.customNameOrNull(activityName);

        // A chosen candidate replaces the ambiguous text of its field.
        List<String> texts = new ArrayList<>();
        if (placeTexts != null) {
            for (int i = 0; i < placeTexts.size(); i++) {
                String choice = parameters.get("choice" + i);
                String text = choice != null && !choice.isBlank() ? choice : placeTexts.get(i);
                texts.add(text == null ? "" : text.strip().replaceAll("\\s+", " "));
            }
        }
        boolean submitted = placeTexts != null;
        int status = HttpServletResponse.SC_OK;

        List<Slot> slots = new ArrayList<>();
        for (int i = 0; i < Math.max(MAX_PLACES, texts.size()); i++) {
            slots.add(new Slot(i, i < texts.size() ? texts.get(i) : "", null, List.of(), null));
        }

        String formError = null;
        String geocodingError = null;
        long filled = texts.stream().filter(text -> !text.isEmpty()).count();

        if (submitted && filled > MAX_PLACES) {
            formError = "Bitte vergleiche höchstens " + MAX_PLACES + " Orte. Du hast " + filled + " angegeben.";
        } else if (submitted && filled < MIN_PLACES) {
            formError = "Bitte gib mindestens " + MIN_PLACES + " Orte an, um sie zu vergleichen.";
        } else if (submitted) {
            try {
                resolveSlots(slots);
            } catch (RestClientException exception) {
                geocodingError = "Die Ortssuche ist gerade nicht verfügbar. Bitte versuche es später noch einmal.";
            }
        }

        boolean slotErrors = slots.stream().anyMatch(slot -> slot.hasError() && !slot.isAmbiguous());
        boolean ambiguous = slots.stream().anyMatch(Slot::isAmbiguous);
        if (formError != null || slotErrors) {
            status = HttpServletResponse.SC_BAD_REQUEST;
        }
        if (geocodingError != null) {
            status = HttpServletResponse.SC_SERVICE_UNAVAILABLE;
        }

        List<Place> places = slots.stream().map(Slot::place).filter(java.util.Objects::nonNull).toList();
        boolean readyToCompare = submitted && formError == null && geocodingError == null
                && !slotErrors && !ambiguous && places.size() >= MIN_PLACES;

        // "Today" and the forecast range follow the first place (or Germany before any place is known).
        java.time.ZoneId zone = places.isEmpty() ? PlanningService.ZONE : places.getFirst().zone();
        OffsetDateTime now = OffsetDateTime.now(zone);
        LocalDate today = now.toLocalDate();
        LocalDate lastDate = SearchPeriod.lastForecastDate(today);
        SearchPeriod period = SearchPeriod.resolve(null, startDate, endDate, today);

        PlaceComparison comparison = null;
        String dateError = null;
        String weatherError = null;
        if (readyToCompare) {
            Optional<SearchPeriod.Problem> problem = period.validate(today);
            if (problem.isPresent()) {
                dateError = dateErrorMessage(problem.get(), today, lastDate);
                status = HttpServletResponse.SC_BAD_REQUEST;
            } else {
                try {
                    comparison = comparisonService.compare(places, period, temperaturePreference,
                            windPreference, precipitationPreference, minDurationMinutes, now);
                } catch (RestClientException exception) {
                    log.warn("Weather comparison failed: {}", exception.getMessage());
                    weatherError = "Die Wetterdaten konnten nicht geladen werden. Bitte versuche es später erneut.";
                    status = HttpServletResponse.SC_SERVICE_UNAVAILABLE;
                }
            }
        }

        if (response != null) {
            response.setStatus(status);
        }

        Links.Params selection = Links.params()
                .add("activity", activity)
                .add("activityName", customName)
                .add("minDurationMinutes", minDurationMinutes)
                .add("temperaturePreference", temperaturePreference)
                .add("windPreference", windPreference)
                .add("precipitationPreference", precipitationPreference)
                .add("startDate", period.startDate())
                .add("endDate", period.endDate());

        Map<Integer, String> selectHrefs = new HashMap<>();
        slots.stream().filter(slot -> slot.place() != null && slot.place().hasLocationId())
                .forEach(slot -> selectHrefs.put(slot.index(),
                        selection.copy().add("locationId", slot.place().locationId()).toLink("/")));

        model.addAttribute("slots", slots);
        model.addAttribute("submitted", submitted);
        model.addAttribute("formError", formError);
        model.addAttribute("geocodingError", geocodingError);
        model.addAttribute("hasSlotProblems", slotErrors || ambiguous);
        model.addAttribute("dateError", dateError);
        model.addAttribute("weatherError", weatherError);
        model.addAttribute("comparison", comparison);
        model.addAttribute("selectHrefs", selectHrefs);
        model.addAttribute("activity", activity);
        model.addAttribute("activities", Activity.values());
        model.addAttribute("activityName", customName);
        model.addAttribute("activityLabel", activity.displayName(customName));
        model.addAttribute("activityNameError", activity.isCustom() && customName == null
                ? Activity.customNameError(activity, customName) : null);
        model.addAttribute("templateLinks", ActivityTemplate.links(
                Links.params().addAll("place", texts.stream().filter(text -> !text.isEmpty()).toList())
                        .add("minDurationMinutes", minDurationMinutes)
                        .add("startDate", startDate == null ? null : period.startDate())
                        .add("endDate", endDate == null ? null : period.endDate()),
                "/compare"));
        model.addAttribute("minDurationMinutes", minDurationMinutes);
        model.addAttribute("temperaturePreference", temperaturePreference);
        model.addAttribute("temperaturePreferences", TemperaturePreference.values());
        model.addAttribute("windPreference", windPreference);
        model.addAttribute("windPreferences", WindPreference.values());
        model.addAttribute("precipitationPreference", precipitationPreference);
        model.addAttribute("precipitationPreferences", PrecipitationPreference.values());
        model.addAttribute("startDate", startDate == null ? period.startDate().toString() : startDate.toString());
        model.addAttribute("endDate", endDate == null ? period.endDate().toString() : endDate.toString());
        model.addAttribute("minSearchDate", today.toString());
        model.addAttribute("maxSearchDate", lastDate.toString());
        return VIEW;
    }

    /** Checks duplicates and resolves every filled slot (in place). */
    private void resolveSlots(List<Slot> slots) {
        Map<String, Integer> seenTexts = new HashMap<>();
        for (int i = 0; i < slots.size(); i++) {
            Slot slot = slots.get(i);
            if (slot.text().isEmpty()) {
                continue;
            }
            String key = slot.text().toLowerCase(Locale.GERMAN);
            Integer earlier = seenTexts.putIfAbsent(key, slot.number());
            if (earlier != null) {
                slots.set(i, slot.withError("Dieser Ort steht schon in Feld " + earlier + "."));
                continue;
            }
            if (slot.text().length() > PlaceResolver.MAX_INPUT_LENGTH) {
                slots.set(i, slot.withError("Bitte gib höchstens " + PlaceResolver.MAX_INPUT_LENGTH + " Zeichen ein."));
                continue;
            }

            PlaceResolver.Resolution resolution = placeResolver.resolve(slot.text(), true);
            switch (resolution) {
                case PlaceResolver.Found found -> {
                    Optional<Slot> same = slots.subList(0, i).stream()
                            .filter(other -> other.place() != null && other.place().sameAs(found.place()))
                            .findFirst();
                    slots.set(i, same
                            .map(other -> slot.withError("„" + found.place().name() + "“ ist schon in Feld "
                                    + other.number() + " enthalten."))
                            .orElseGet(() -> new Slot(slot.index(), slot.text(), null, List.of(), found.place())));
                }
                case PlaceResolver.Ambiguous ambiguous -> slots.set(i, new Slot(slot.index(), slot.text(),
                        "Mehrere Orte passen zu „" + slot.text() + "“. Bitte wähle einen aus.",
                        ambiguous.choices(), null));
                case PlaceResolver.NotFound ignored -> slots.set(i, slot.withError(
                        "Zu „" + slot.text() + "“ wurde kein Ort gefunden. Prüfe die Schreibweise, ergänze das "
                                + "Bundesland (z. B. „Neustadt, Sachsen“) oder gib eine Postleitzahl ein."));
            }
        }
    }

    static String dateErrorMessage(SearchPeriod.Problem problem, LocalDate today, LocalDate lastDate) {
        return switch (problem) {
            case END_BEFORE_START -> "Das Enddatum liegt vor dem Startdatum. "
                    + "Bitte wähle ein Enddatum, das gleich oder später als das Startdatum ist.";
            case OUTSIDE_FORECAST -> "Bitte wähle Daten zwischen dem " + GERMAN_DATE.format(today)
                    + " und dem " + GERMAN_DATE.format(lastDate)
                    + ". Für andere Tage liegt keine Vorhersage vor.";
        };
    }
}
