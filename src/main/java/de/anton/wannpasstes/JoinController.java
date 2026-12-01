package de.anton.wannpasstes;

import jakarta.servlet.http.HttpServletResponse;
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
import java.util.Optional;

/**
 * Participant side of a shared planning. Joining needs no account: a display
 * name and a place name or postal code are enough. The page is optimised for
 * narrow phone screens.
 */
@Controller
public class JoinController {

    static final String VIEW = "join";

    private final PlanningService planningService;
    private final StartLocationService startLocationService;
    private final PlanningEvaluationService evaluationService;

    public JoinController(
            PlanningService planningService,
            StartLocationService startLocationService,
            PlanningEvaluationService evaluationService) {
        this.planningService = planningService;
        this.startLocationService = startLocationService;
        this.evaluationService = evaluationService;
    }

    @GetMapping("/join/{id}")
    public String joinPage(@PathVariable("id") String id, Model model) {
        Planning planning = planningService.find(id);
        prepareModel(model, planning);
        model.addAttribute("participantName", "");
        model.addAttribute("place", "");
        return VIEW;
    }

    @PostMapping("/join/{id}")
    public String join(
            @PathVariable("id") String id,
            @RequestParam(name = "participantName", defaultValue = "") String participantName,
            @RequestParam(name = "place", defaultValue = "") String place,
            Model model,
            RedirectAttributes redirectAttributes,
            HttpServletResponse response) {

        Planning planning = planningService.find(id);
        prepareModel(model, planning);

        String name = participantName.strip();
        String placeTerm = place.strip();
        boolean invalid = false;

        if (name.isEmpty() || name.length() > Participant.NAME_MAX_LENGTH) {
            model.addAttribute("nameError",
                    "Bitte gib einen Namen mit 1 bis " + Participant.NAME_MAX_LENGTH + " Zeichen ein.");
            invalid = true;
        }
        if (placeTerm.length() < 2 || placeTerm.length() > 120) {
            model.addAttribute("placeError",
                    "Bitte gib einen Ortsnamen oder eine Postleitzahl ein.");
            invalid = true;
        }
        model.addAttribute("participantName", name);
        model.addAttribute("place", placeTerm);

        if (invalid) {
            setStatus(response, HttpServletResponse.SC_BAD_REQUEST);
            return VIEW;
        }

        Optional<PostalCodeClient.StartPlace> startPlace;
        try {
            startPlace = startLocationService.resolve(placeTerm);
        } catch (RestClientException exception) {
            model.addAttribute("placeError",
                    "Der Ort konnte gerade nicht geprüft werden. Bitte versuche es später erneut.");
            setStatus(response, HttpServletResponse.SC_SERVICE_UNAVAILABLE);
            return VIEW;
        }

        if (startPlace.isEmpty()) {
            model.addAttribute("placeError",
                    "Zu „" + placeTerm + "“ wurde kein Ort gefunden. "
                            + "Bitte gib einen Ortsnamen oder eine Postleitzahl ein.");
            setStatus(response, HttpServletResponse.SC_BAD_REQUEST);
            return VIEW;
        }

        if (planning.getParticipants().size() >= PlanningService.MAX_PARTICIPANTS) {
            model.addAttribute("joinError",
                    "Diese Planung hat bereits die maximale Zahl an Teilnehmenden erreicht.");
            setStatus(response, HttpServletResponse.SC_BAD_REQUEST);
            return VIEW;
        }

        Planning updated = planningService.addParticipant(id, name, startPlace.get(), Instant.now());
        redirectAttributes.addFlashAttribute("joinedMessage",
                "Du bist dabei: " + name + " aus " + startPlace.get().name() + ".");
        return "redirect:/join/" + updated.getId();
    }

    private void prepareModel(Model model, Planning planning) {
        model.addAttribute("planning", planning);
        model.addAttribute("periodLabel", LobbyController.periodLabel(planning));
        model.addAttribute("participants", planning.getParticipants());

        if (planning.getParticipants().size() >= 2 && planning.hasEvaluationStarted()) {
            try {
                model.addAttribute("evaluation", evaluationService.evaluate(planning));
            } catch (RestClientException | DateTimeException exception) {
                model.addAttribute("evaluationError",
                        "Die Wetterdaten konnten nicht geladen werden. Bitte versuche es später erneut.");
            }
        }
    }

    private static void setStatus(HttpServletResponse response, int status) {
        if (response != null) {
            response.setStatus(status);
        }
    }
}
