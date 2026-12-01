package de.anton.wannpasstes;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.client.RestClientException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Optional;

/**
 * Host side of a shared planning: create a lobby, show the join link and QR
 * code, list participants and start the evaluation.
 */
@Controller
public class LobbyController {

    static final String VIEW_NEW = "lobby-new";
    static final String VIEW_HOST = "lobby";
    private static final DateTimeFormatter GERMAN_DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy");

    private final PlanningService planningService;
    private final PublicUrlResolver publicUrlResolver;
    private final QrCodeService qrCodeService;
    private final PlanningEvaluationService evaluationService;

    public LobbyController(
            PlanningService planningService,
            PublicUrlResolver publicUrlResolver,
            QrCodeService qrCodeService,
            PlanningEvaluationService evaluationService) {
        this.planningService = planningService;
        this.publicUrlResolver = publicUrlResolver;
        this.qrCodeService = qrCodeService;
        this.evaluationService = evaluationService;
    }

    @GetMapping("/lobby")
    public String newPlanning(Model model) {
        LocalDate today = LocalDate.now();
        prepareNewModel(model, today);
        model.addAttribute("hostName", "");
        model.addAttribute("activity", Activity.WALKING);
        model.addAttribute("customActivityName", "");
        model.addAttribute("minDurationMinutes", 60);
        model.addAttribute("temperaturePreference", TemperaturePreference.MILD);
        model.addAttribute("windPreference", WindPreference.WEAK);
        model.addAttribute("precipitationPreference", PrecipitationPreference.LIGHT_DRIZZLE);
        model.addAttribute("startDate", today.toString());
        model.addAttribute("endDate", today.toString());
        return VIEW_NEW;
    }

    @PostMapping("/lobby")
    public String createPlanning(
            @RequestParam(name = "hostName", defaultValue = "") String hostName,
            @RequestParam(name = "activity", defaultValue = "WALKING") Activity activity,
            @RequestParam(name = "customActivityName", required = false) String customActivityName,
            @RequestParam(name = "minDurationMinutes", defaultValue = "60")
            int minDurationMinutes,
            @RequestParam(name = "temperaturePreference", defaultValue = "MILD")
            TemperaturePreference temperaturePreference,
            @RequestParam(name = "windPreference", defaultValue = "WEAK")
            WindPreference windPreference,
            @RequestParam(name = "precipitationPreference", defaultValue = "LIGHT_DRIZZLE")
            PrecipitationPreference precipitationPreference,
            @RequestParam(name = "startDate", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(name = "endDate", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            Model model,
            HttpServletResponse response) {

        LocalDate today = LocalDate.now();
        prepareNewModel(model, today);

        String normalizedHostName = hostName == null ? "" : hostName.strip();
        SearchPeriod period = SearchPeriod.resolve(null, startDate, endDate, today);

        boolean invalid = false;
        if (normalizedHostName.isEmpty() || normalizedHostName.length() > Planning.HOST_NAME_MAX_LENGTH) {
            model.addAttribute("hostNameError",
                    "Bitte gib einen Namen mit 1 bis " + Planning.HOST_NAME_MAX_LENGTH + " Zeichen ein.");
            invalid = true;
        }
        Optional<String> activityError = ActivityNames.validate(activity, customActivityName);
        if (activityError.isPresent()) {
            model.addAttribute("activityError", activityError.get());
            invalid = true;
        }
        Optional<SearchPeriod.Problem> dateProblem = period.validate(today);
        if (dateProblem.isPresent()) {
            model.addAttribute("dateError", dateMessage(dateProblem.get(), today));
            invalid = true;
        }
        if (minDurationMinutes < 1) {
            model.addAttribute("minDurationError", "Bitte gib eine Mindestdauer von mindestens 1 Minute ein.");
            invalid = true;
        }

        model.addAttribute("hostName", normalizedHostName);
        model.addAttribute("activity", activity);
        model.addAttribute("customActivityName", ActivityNames.normalize(customActivityName));
        model.addAttribute("minDurationMinutes", minDurationMinutes);
        model.addAttribute("temperaturePreference", temperaturePreference);
        model.addAttribute("windPreference", windPreference);
        model.addAttribute("precipitationPreference", precipitationPreference);
        model.addAttribute("startDate", period.startDate().toString());
        model.addAttribute("endDate", period.endDate().toString());

        if (invalid) {
            setStatus(response, HttpServletResponse.SC_BAD_REQUEST);
            return VIEW_NEW;
        }

        Planning planning = planningService.create(
                normalizedHostName, activity, customActivityName, minDurationMinutes,
                temperaturePreference, windPreference, precipitationPreference, period, Instant.now());

        return "redirect:/lobby/" + planning.getId();
    }

    @GetMapping("/lobby/{id}")
    public String hostView(@PathVariable("id") String id, Model model,
                           HttpServletRequest request, HttpServletResponse response) {

        Planning planning = planningService.find(id);
        model.addAttribute("planning", planning);
        model.addAttribute("joinUrl", publicUrlResolver.joinUrl(request, planning.getId()));
        model.addAttribute("qrPath", "/lobby/" + planning.getId() + "/qr.png");
        model.addAttribute("expiresLabel", GERMAN_DATE.format(
                planning.getExpiresAt().atZone(ZoneId.systemDefault()).toLocalDate()));
        model.addAttribute("periodLabel", periodLabel(planning));

        boolean canEvaluate = planning.getParticipants().size() >= 2;
        model.addAttribute("canEvaluate", canEvaluate);

        if (canEvaluate && planning.hasEvaluationStarted()) {
            try {
                model.addAttribute("evaluation", evaluationService.evaluate(planning));
            } catch (RestClientException | DateTimeException exception) {
                model.addAttribute("evaluationError",
                        "Die Wetterdaten konnten nicht geladen werden. Bitte versuche es später erneut.");
                setStatus(response, HttpServletResponse.SC_SERVICE_UNAVAILABLE);
            }
        }
        return VIEW_HOST;
    }

    @PostMapping("/lobby/{id}/evaluate")
    public String startEvaluation(@PathVariable("id") String id,
                                  RedirectAttributes redirectAttributes) {
        Planning planning = planningService.find(id);
        if (planning.getParticipants().size() < 2) {
            redirectAttributes.addFlashAttribute("hostError",
                    "Für die Auswertung braucht es mindestens zwei Teilnehmende.");
            return "redirect:/lobby/" + id;
        }
        planningService.startEvaluation(id, Instant.now());
        return "redirect:/lobby/" + id + "#auswertung";
    }

    @GetMapping("/lobby/{id}/qr.png")
    public ResponseEntity<byte[]> qrCode(@PathVariable("id") String id,
                                         HttpServletRequest request) {
        Planning planning = planningService.find(id);
        String joinUrl = publicUrlResolver.joinUrl(request, planning.getId());
        byte[] png = qrCodeService.png(joinUrl);

        return ResponseEntity.ok()
                .contentType(MediaType.IMAGE_PNG)
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(png);
    }

    private static void prepareNewModel(Model model, LocalDate today) {
        model.addAttribute("minSearchDate", today.toString());
        model.addAttribute("maxSearchDate", SearchPeriod.lastForecastDate(today).toString());
        model.addAttribute("activities", Activity.values());
        model.addAttribute("temperaturePreferences", TemperaturePreference.values());
        model.addAttribute("windPreferences", WindPreference.values());
        model.addAttribute("precipitationPreferences", PrecipitationPreference.values());
    }

    private static String dateMessage(SearchPeriod.Problem problem, LocalDate today) {
        LocalDate lastDate = SearchPeriod.lastForecastDate(today);
        return switch (problem) {
            case END_BEFORE_START -> "Das Enddatum liegt vor dem Startdatum. "
                    + "Bitte wähle ein Enddatum, das gleich oder später als das Startdatum ist.";
            case OUTSIDE_FORECAST -> "Bitte wähle Daten zwischen dem " + GERMAN_DATE.format(today)
                    + " und dem " + GERMAN_DATE.format(lastDate)
                    + ". Für andere Tage liegt keine Vorhersage vor.";
        };
    }

    static String periodLabel(Planning planning) {
        if (planning.getStartDate().equals(planning.getEndDate())) {
            return "am " + GERMAN_DATE.format(planning.getStartDate());
        }
        return "vom " + GERMAN_DATE.format(planning.getStartDate())
                + " bis " + GERMAN_DATE.format(planning.getEndDate());
    }

    private static void setStatus(HttpServletResponse response, int status) {
        if (response != null) {
            response.setStatus(status);
        }
    }
}
