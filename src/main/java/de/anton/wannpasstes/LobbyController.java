package de.anton.wannpasstes;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.client.RestClientException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Controller
@RequestMapping("/groups")
class LobbyController {

    private static final String OWNER_ATTRIBUTE = LobbyController.class.getName() + ".owner";

    private final LobbyStore lobbies;
    private final GeocodingClient geocoding;
    private final MeetingPlaces meetingPlaces;
    private final WeatherComparison comparison;

    LobbyController(LobbyStore lobbies, GeocodingClient geocoding,
                    MeetingPlaces meetingPlaces, WeatherComparison comparison) {
        this.lobbies = lobbies;
        this.geocoding = geocoding;
        this.meetingPlaces = meetingPlaces;
        this.comparison = comparison;
    }

    @ModelAttribute
    void privateResponses(HttpServletResponse response) {
        response.setHeader("Referrer-Policy", "no-referrer");
        response.setHeader("Cache-Control", "no-store");
    }

    @GetMapping
    String createForm(@ModelAttribute("plan") PlanningForm plan, Model model) {
        LocalDate today = LocalDate.now();
        plan.setStartDate(today);
        plan.setEndDate(today);
        return creationPage(model, today);
    }

    @PostMapping
    String create(@ModelAttribute("plan") PlanningForm plan, BindingResult binding,
                  @RequestParam(defaultValue = "") String hostName,
                  HttpSession session, Model model, HttpServletResponse response) {
        LocalDate today = LocalDate.now();
        try {
            if (binding.hasErrors() || plan.getStartDate() == null || plan.getEndDate() == null) {
                throw new PlanningInputException("Bitte prüfe Zeitraum, Aktivität und Wetterwünsche.");
            }
            plan.validateActivity();
            SearchPeriod period = plan.period(today);
            period.validate(today).ifPresent(problem -> {
                throw new PlanningInputException(SearchPeriod.describeProblem(problem, today));
            });
            var lobby = lobbies.create(owner(session), displayName(hostName), plan.activityLabel(), period, plan.criteria());
            return "redirect:/groups/" + lobby.id() + "/host";
        } catch (PlanningInputException exception) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            model.addAttribute("planningError", exception.getMessage());
            model.addAttribute("hostName", hostName);
            return creationPage(model, today);
        }
    }

    @GetMapping("/{id}/host")
    String host(@PathVariable UUID id, HttpServletRequest request, HttpServletResponse response, Model model) {
        var lobby = ownedLobby(id, request);
        return lobby == null ? missing(response, model) : hostPage(lobby, request, model);
    }

    @GetMapping("/{id}/join")
    String guest(@PathVariable UUID id, HttpServletResponse response, Model model) {
        var lobby = lobbies.get(id);
        return lobby == null ? missing(response, model) : lobbyPage(lobby, model);
    }

    @PostMapping("/{id}/join")
    String join(@PathVariable UUID id, @RequestParam(defaultValue = "") String name,
                @RequestParam(defaultValue = "") String query, @RequestParam(required = false) Integer placeId,
                RedirectAttributes redirect, HttpServletResponse response, Model model) {
        var lobby = lobbies.get(id);
        if (lobby == null) {
            return missing(response, model);
        }
        model.addAttribute("name", name);
        model.addAttribute("query", query);
        try {
            String participantName = displayName(name);
            if (placeId == null) {
                model.addAttribute("matches", geocoding.searchPlaces(CompareController.placeQuery(query)));
            } else {
                var start = CompareController.findPlace(geocoding, placeId);
                var participant = new MeetingPlaces.Participant(participantName, start);
                if (lobbies.join(id, participant) == null) {
                    return missing(response, model);
                }
                redirect.addFlashAttribute("joined", "Du bist mit „" + participantName + "“ beigetreten.");
                return "redirect:/groups/" + id + "/join";
            }
        } catch (PlanningInputException exception) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            model.addAttribute("planningError", exception.getMessage());
        } catch (RestClientException exception) {
            unavailable(response, model, "Die Ortssuche ist gerade nicht verfügbar. Bitte versuche es erneut.");
        }
        return lobbyPage(lobby, model);
    }

    @PostMapping("/{id}/evaluate")
    String evaluate(@PathVariable UUID id, @RequestParam(defaultValue = "") String ownerToken,
                    HttpServletRequest request, HttpServletResponse response, Model model) {
        var lobby = ownedLobby(id, request);
        if (lobby == null || !lobby.owner().equals(ownerToken)) {
            return missing(response, model);
        }
        try {
            if (lobby.participants().size() < 2) {
                throw new PlanningInputException("Für die Auswertung müssen mindestens zwei Personen beitreten.");
            }
            var suggestions = meetingPlaces.suggest(lobby.participants());
            if (suggestions.isEmpty()) {
                throw new PlanningInputException("Für diese Planung sind keine Treffpunktvorschläge verfügbar.");
            }
            var places = suggestions.stream().map(MeetingPlaces.Suggestion::place).toList();
            Instant now = Instant.now();
            LocalDate today = WeatherComparison.latestLocalDate(places, now);
            LocalDate lastForecastDay = places.stream()
                    .map(place -> SearchPeriod.lastForecastDate(now.atZone(place.zone()).toLocalDate()))
                    .min(LocalDate::compareTo).orElseThrow();
            LocalDate start = lobby.period().startDate().isBefore(today) ? today : lobby.period().startDate();
            LocalDate end = lobby.period().endDate().isAfter(lastForecastDay) ? lastForecastDay : lobby.period().endDate();
            if (end.isBefore(start)) {
                throw new PlanningInputException("Für den geplanten Zeitraum gibt es an den Treffpunkten keinen gemeinsamen Vorhersagetag.");
            }
            var period = new SearchPeriod(start, end);
            var result = new LobbyStore.Evaluation(suggestions, comparison.compare(places, period, lobby.criteria(), now), period);
            if (lobbies.publish(lobby, result) == null) {
                return missing(response, model);
            }
            return "redirect:/groups/" + id + "/host";
        } catch (PlanningInputException exception) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            model.addAttribute("planningError", exception.getMessage());
        } catch (RestClientException | DateTimeException exception) {
            unavailable(response, model, "Die Wetterdaten konnten gerade nicht geladen werden. Bitte versuche es erneut.");
        }
        var current = ownedLobby(id, request);
        return current == null ? missing(response, model) : hostPage(current, request, model);
    }

    private static String creationPage(Model model, LocalDate today) {
        model.addAttribute("minSearchDate", today);
        model.addAttribute("maxSearchDate", SearchPeriod.lastForecastDate(today));
        return "group-create";
    }

    private String hostPage(LobbyStore.Lobby lobby, HttpServletRequest request, Model model) {
        String link = ServletUriComponentsBuilder.fromContextPath(request)
                .path("/groups/{id}/join").buildAndExpand(lobby.id()).toUriString();
        model.addAttribute("host", true);
        model.addAttribute("inviteLink", link);
        model.addAttribute("inviteQr", InviteQr.pngDataUri(link));
        return lobbyPage(lobby, model);
    }

    private static String lobbyPage(LobbyStore.Lobby lobby, Model model) {
        model.addAttribute("lobby", lobby);
        model.addAttribute("activityLabel", lobby.activity());
        model.addAttribute("periodLabel", lobby.period().description());
        if (lobby.evaluation() != null) {
            model.addAttribute("evaluationPeriodLabel", lobby.evaluation().period().description());
        }
        return "group-lobby";
    }

    private LobbyStore.Lobby ownedLobby(UUID id, HttpServletRequest request) {
        var session = request.getSession(false);
        var lobby = lobbies.get(id);
        return session != null && lobby != null && lobby.owner().equals(session.getAttribute(OWNER_ATTRIBUTE))
                ? lobby : null;
    }

    private static String owner(HttpSession session) {
        synchronized (session) {
            String owner = (String) session.getAttribute(OWNER_ATTRIBUTE);
            if (owner == null) {
                owner = UUID.randomUUID().toString();
                session.setAttribute(OWNER_ATTRIBUTE, owner);
            }
            return owner;
        }
    }

    private static String displayName(String name) {
        String trimmed = name.strip();
        if (trimmed.isEmpty() || trimmed.length() > 60) {
            throw new PlanningInputException("Gib einen Anzeigenamen mit 1 bis 60 Zeichen ein.");
        }
        return trimmed;
    }

    private static String missing(HttpServletResponse response, Model model) {
        response.setStatus(HttpStatus.NOT_FOUND.value());
        model.addAttribute("status", HttpStatus.NOT_FOUND.value());
        model.addAttribute("errorTitle", "Planung nicht verfügbar");
        model.addAttribute("errorMessage", "Prüfe den Link. Gemeinsame Planungen verfallen nach 24 Stunden.");
        model.addAttribute("backHref", "/groups");
        model.addAttribute("backLabel", "Neue Planung anlegen");
        return "error";
    }

    private static void unavailable(HttpServletResponse response, Model model, String message) {
        response.setStatus(HttpStatus.SERVICE_UNAVAILABLE.value());
        model.addAttribute("planningError", message);
    }
}
