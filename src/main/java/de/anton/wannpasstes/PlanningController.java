package de.anton.wannpasstes;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.constraints.Min;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.client.RestClientException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;
import org.springframework.web.util.UriComponents;

import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Joint planning ("lobby"): the host creates a planning and shares the join
 * link (also as QR code); participants join with name and start place; the
 * host starts the evaluation, which suggests 1 to 3 towns between the start
 * places and compares the weather there. The result is visible to the host and
 * through the join link.
 * <p>
 * URLs: {@code /plans/new} (create), {@code /plans/{id}} (join and result for
 * participants), {@code /plans/{id}/host/{hostKey}} (host view).
 */
@Controller
public class PlanningController {

    private static final DateTimeFormatter EXPIRY = DateTimeFormatter.ofPattern("EEEE, d. MMMM, HH:mm 'Uhr'", Locale.GERMAN);
    private static final Set<String> LOCAL_HOSTS = Set.of("localhost", "127.0.0.1", "[::1]", "::1", "0:0:0:0:0:0:0:1");

    private final PlanningService planningService;
    private final PlaceResolver placeResolver;

    public PlanningController(PlanningService planningService, PlaceResolver placeResolver) {
        this.planningService = planningService;
        this.placeResolver = placeResolver;
    }

    /** Distance of one participant to a suggested town. */
    public record DistanceView(String participantName, String distanceLabel, boolean longest) {
    }

    /** A suggested town with the distances of all participants. */
    public record SuggestionView(int number, Place place, String populationLabel, List<DistanceView> distances,
                                 String longestLabel, String totalLabel) {
    }

    // ---------- Create ----------

    @GetMapping("/plans/new")
    public String newPlanning(
            @RequestParam(name = "hostName", required = false) String hostName,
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
            Model model) {

        if (template != null) {
            activity = Activity.CUSTOM;
            activityName = template.getActivityName();
            temperaturePreference = template.getTemperaturePreference();
            windPreference = template.getWindPreference();
            precipitationPreference = template.getPrecipitationPreference();
        }
        LocalDate today = planningService.today();
        prepareCreateForm(model, hostName, activity, activityName, minDurationMinutes, temperaturePreference,
                windPreference, precipitationPreference,
                startDate == null ? today : startDate,
                endDate == null ? (startDate == null ? today.plusDays(2) : startDate) : endDate);
        return "plan-new";
    }

    @PostMapping("/plans")
    public String createPlanning(
            @RequestParam(name = "hostName", defaultValue = "") String hostName,
            @RequestParam(name = "activity", defaultValue = "WALKING") Activity activity,
            @RequestParam(name = "activityName", required = false) String activityName,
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

        LocalDate today = planningService.today();
        SearchPeriod period = SearchPeriod.resolve(null, startDate, endDate, today);

        String hostNameError = PlanningService.nameError(PlanningService.normalizeName(hostName));
        String activityNameError = Activity.customNameError(activity, activityName);
        String dateError = period.validate(today)
                .map(problem -> CompareController.dateErrorMessage(problem, today, SearchPeriod.lastForecastDate(today)))
                .orElse(null);

        if (hostNameError != null || activityNameError != null || dateError != null) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            prepareCreateForm(model, hostName, activity, activityName, minDurationMinutes, temperaturePreference,
                    windPreference, precipitationPreference, period.startDate(), period.endDate());
            model.addAttribute("hostNameError", hostNameError);
            model.addAttribute("activityNameError", activityNameError);
            model.addAttribute("dateError", dateError);
            model.addAttribute("formHasErrors", true);
            return "plan-new";
        }

        Planning planning = planningService.create(hostName, activity, activityName, minDurationMinutes,
                temperaturePreference, windPreference, precipitationPreference, period);
        return "redirect:" + hostPath(planning);
    }

    private void prepareCreateForm(Model model, String hostName, Activity activity, String activityName,
                                   int minDurationMinutes, TemperaturePreference temperaturePreference,
                                   WindPreference windPreference, PrecipitationPreference precipitationPreference,
                                   LocalDate startDate, LocalDate endDate) {
        LocalDate today = planningService.today();
        String customName = activity.customNameOrNull(activityName);
        model.addAttribute("hostName", hostName);
        model.addAttribute("activity", activity);
        model.addAttribute("activities", Activity.values());
        model.addAttribute("activityName", customName);
        model.addAttribute("activityNameError", null);
        model.addAttribute("templateLinks", ActivityTemplate.links(Links.params()
                .add("hostName", hostName)
                .add("minDurationMinutes", minDurationMinutes)
                .add("startDate", startDate)
                .add("endDate", endDate), "/plans/new"));
        model.addAttribute("minDurationMinutes", minDurationMinutes);
        model.addAttribute("temperaturePreference", temperaturePreference);
        model.addAttribute("temperaturePreferences", TemperaturePreference.values());
        model.addAttribute("windPreference", windPreference);
        model.addAttribute("windPreferences", WindPreference.values());
        model.addAttribute("precipitationPreference", precipitationPreference);
        model.addAttribute("precipitationPreferences", PrecipitationPreference.values());
        model.addAttribute("startDate", startDate.toString());
        model.addAttribute("endDate", endDate.toString());
        model.addAttribute("minSearchDate", today.toString());
        model.addAttribute("maxSearchDate", SearchPeriod.lastForecastDate(today).toString());
    }

    // ---------- Host ----------

    @GetMapping("/plans/{id}/host/{hostKey}")
    public String host(@PathVariable("id") String id, @PathVariable("hostKey") String hostKey, Model model) {
        Planning planning = planningService.findForHost(id, hostKey);
        List<PlanningParticipant> participants = planningService.participants(id);
        String joinUrl = joinUrl(planning);

        addPlanningModel(model, planning, participants, true);
        model.addAttribute("hostPath", hostPath(planning));
        model.addAttribute("joinUrl", joinUrl);
        model.addAttribute("joinUrlIsLocal", isLocalAddress(joinUrl));
        model.addAttribute("qrSvg", QrCodeSvg.render(joinUrl));
        model.addAttribute("canEvaluate", participants.size() >= PlanningService.MIN_PARTICIPANTS_FOR_EVALUATION);
        return "plan-host";
    }

    @PostMapping("/plans/{id}/host/{hostKey}/evaluate")
    public String evaluate(@PathVariable("id") String id, @PathVariable("hostKey") String hostKey,
                           RedirectAttributes redirectAttributes) {
        Planning planning = planningService.findForHost(id, hostKey);
        try {
            planningService.evaluate(id, hostKey);
        } catch (PlanningService.PlanningException exception) {
            redirectAttributes.addFlashAttribute("evaluationError", exception.getMessage());
            return "redirect:" + hostPath(planning);
        }
        return "redirect:" + hostPath(planning) + "#auswertung";
    }

    @PostMapping("/plans/{id}/host/{hostKey}/participants/{participantId}/delete")
    public String removeParticipant(@PathVariable("id") String id, @PathVariable("hostKey") String hostKey,
                                    @PathVariable("participantId") long participantId,
                                    RedirectAttributes redirectAttributes) {
        Planning planning = planningService.findForHost(id, hostKey);
        planningService.removeParticipant(id, hostKey, participantId);
        redirectAttributes.addFlashAttribute("hostNotice", "Die Person wurde aus der Planung entfernt.");
        return "redirect:" + hostPath(planning) + "#teilnehmende";
    }

    // ---------- Participants ----------

    @GetMapping("/plans/{id}")
    public String guest(@PathVariable("id") String id, Model model) {
        Planning planning = planningService.find(id);
        addPlanningModel(model, planning, planningService.participants(id), false);
        model.addAttribute("name", "");
        model.addAttribute("place", "");
        model.addAttribute("choices", List.of());
        return "plan-guest";
    }

    @PostMapping("/plans/{id}/join")
    public String join(
            @PathVariable("id") String id,
            @RequestParam(name = "name", defaultValue = "") String name,
            @RequestParam(name = "place", defaultValue = "") String place,
            @RequestParam(name = "choice", required = false) String choice,
            Model model,
            RedirectAttributes redirectAttributes,
            HttpServletResponse response) {

        Planning planning = planningService.find(id);
        String placeText = choice != null && !choice.isBlank() ? choice.strip() : place.strip();
        String nameError = PlanningService.nameError(PlanningService.normalizeName(name));
        String placeError = null;
        List<PlaceResolver.Choice> choices = List.of();
        Place resolved = null;

        if (placeText.length() < 2) {
            placeError = "Bitte gib deinen Startort ein: einen Ortsnamen oder eine Postleitzahl.";
        } else {
            try {
                switch (placeResolver.resolve(placeText, false)) {
                    case PlaceResolver.Found found -> resolved = found.place();
                    case PlaceResolver.Ambiguous ambiguous -> choices = ambiguous.choices();
                    case PlaceResolver.NotFound ignored -> placeError = "Zu „" + placeText + "“ wurde kein Ort "
                            + "gefunden. Prüfe die Schreibweise oder gib die Postleitzahl ein.";
                }
            } catch (RestClientException exception) {
                placeError = "Die Ortssuche ist gerade nicht verfügbar. Bitte versuche es gleich noch einmal "
                        + "oder gib die Postleitzahl ein.";
            }
        }

        if (nameError == null && resolved != null) {
            try {
                PlanningParticipant participant = planningService.join(id, name, resolved);
                redirectAttributes.addFlashAttribute("joinedName", participant.getName());
                redirectAttributes.addFlashAttribute("joinedPlace", participant.getPlaceLabel());
                return "redirect:/plans/" + planning.getId() + "#beigetreten";
            } catch (PlanningService.PlanningException exception) {
                nameError = exception.getMessage();
            }
        }

        // Show the form again: with errors (400) or with a choice of places (200).
        if (nameError != null || placeError != null) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
        }
        addPlanningModel(model, planning, planningService.participants(id), false);
        model.addAttribute("name", name);
        model.addAttribute("place", placeText);
        model.addAttribute("nameError", nameError);
        model.addAttribute("placeError", placeError);
        model.addAttribute("choices", choices);
        return "plan-guest";
    }

    // ---------- Shared ----------

    private void addPlanningModel(Model model, Planning planning, List<PlanningParticipant> participants,
                                  boolean forHost) {
        model.addAttribute("planning", planning);
        model.addAttribute("participants", participants);
        model.addAttribute("periodLabel", ResultView.dayLabel(planning.getStartDate())
                + (planning.getStartDate().equals(planning.getEndDate()) ? ""
                : " – " + ResultView.dayLabel(planning.getEndDate())));
        model.addAttribute("wishesLabel", planning.getTemperaturePreference().getLabel() + " · "
                + planning.getWindPreference().getLabel() + " · " + planning.getPrecipitationPreference().getLabel());
        model.addAttribute("expiresLabel", EXPIRY.format(planning.getExpiresAt().atZone(PlanningService.ZONE)));
        model.addAttribute("periodOver", planning.getEndDate().isBefore(planningService.today()));
        model.addAttribute("maxParticipants", PlanningService.MAX_PARTICIPANTS);

        boolean evaluated = planning.isEvaluated() && !planning.getSuggestions().isEmpty();
        model.addAttribute("evaluated", evaluated);
        if (!evaluated) {
            return;
        }
        model.addAttribute("evaluationOutdated",
                !Integer.valueOf(participants.size()).equals(planning.getEvaluatedParticipantCount()));
        model.addAttribute("suggestions", suggestionViews(planning, participants));
        model.addAttribute("areaRadiusLabel", GeoDistance.label(planning.getAreaRadiusKm()));

        Map<Integer, String> selectHrefs = new HashMap<>();
        try {
            Optional<PlaceComparison> comparison = planningService.weather(planning);
            comparison.ifPresent(result -> model.addAttribute("comparison", result));
            // Only the host can open the planning page; it is not reachable through the tunnel.
            if (forHost && comparison.isPresent()) {
                for (PlaceComparison.PlaceResult result : comparison.get().places()) {
                    if (result.place().hasLocationId()) {
                        selectHrefs.put(result.index(), selectHref(planning, result.place()));
                    }
                }
            }
        } catch (RestClientException exception) {
            model.addAttribute("weatherError",
                    "Die Wetterdaten konnten gerade nicht geladen werden. Die Orte und Entfernungen stimmen trotzdem.");
        }
        model.addAttribute("selectHrefs", selectHrefs);
    }

    private static List<SuggestionView> suggestionViews(Planning planning, List<PlanningParticipant> participants) {
        NumberFormat numbers = NumberFormat.getIntegerInstance(Locale.GERMAN);
        List<SuggestionView> views = new ArrayList<>();
        List<PlanningSuggestion> suggestions = planning.getSuggestions();
        for (int i = 0; i < suggestions.size(); i++) {
            Place place = suggestions.get(i).toPlace();
            List<Double> distances = participants.stream()
                    .map(participant -> GeoDistance.kilometers(participant.getLatitude(), participant.getLongitude(),
                            place.latitude(), place.longitude()))
                    .toList();
            double longest = distances.stream().mapToDouble(Double::doubleValue).max().orElse(0);
            double total = distances.stream().mapToDouble(Double::doubleValue).sum();
            List<DistanceView> distanceViews = new ArrayList<>();
            for (int p = 0; p < participants.size(); p++) {
                distanceViews.add(new DistanceView(participants.get(p).getName(),
                        GeoDistance.label(distances.get(p)), distances.get(p) == longest));
            }
            long population = suggestions.get(i).getPopulation();
            views.add(new SuggestionView(i + 1, place,
                    population > 0 ? "rund " + numbers.format(roundPopulation(population)) + " Einwohner" : "",
                    distanceViews, GeoDistance.label(longest), GeoDistance.label(total)));
        }
        return views;
    }

    private static long roundPopulation(long population) {
        long step = population >= 100_000 ? 10_000 : 1_000;
        return Math.max(step, Math.round((double) population / step) * step);
    }

    private static String selectHref(Planning planning, Place place) {
        return Links.params()
                .add("locationId", place.locationId())
                .add("activity", planning.getActivity())
                .add("activityName", planning.getCustomActivityName())
                .add("minDurationMinutes", planning.getMinDurationMinutes())
                .add("temperaturePreference", planning.getTemperaturePreference())
                .add("windPreference", planning.getWindPreference())
                .add("precipitationPreference", planning.getPrecipitationPreference())
                .add("startDate", planning.getStartDate())
                .add("endDate", planning.getEndDate())
                .toLink("/");
    }

    static String hostPath(Planning planning) {
        return "/plans/" + planning.getId() + "/host/" + planning.getHostKey();
    }

    /**
     * Absolute join link based on the address of the current request. Behind a
     * proxy or tunnel, {@code X-Forwarded-Host/-Proto/-Port/-Prefix} are
     * applied by Spring's {@code ForwardedHeaderFilter}
     * ({@code server.forward-headers-strategy=framework}), so the link uses the
     * address the host's browser used. No address is configured anywhere.
     */
    static String joinUrl(Planning planning) {
        return ServletUriComponentsBuilder.fromCurrentContextPath()
                .path("/plans/{id}")
                .buildAndExpand(planning.getId())
                .toUriString();
    }

    static boolean isLocalAddress(String url) {
        UriComponents components = org.springframework.web.util.UriComponentsBuilder.fromUriString(url).build();
        return components.getHost() != null && LOCAL_HOSTS.contains(components.getHost().toLowerCase(Locale.ROOT));
    }
}
