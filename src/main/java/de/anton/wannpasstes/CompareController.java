package de.anton.wannpasstes;

import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.client.RestClientException;

import java.time.DateTimeException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

@Controller
class CompareController {

    private static final int MAX_PLACES = 5;

    private final GeocodingClient geocoding;
    private final WeatherComparison comparison;

    CompareController(GeocodingClient geocoding, WeatherComparison comparison) {
        this.geocoding = geocoding;
        this.comparison = comparison;
    }

    @GetMapping("/compare")
    String compare(@ModelAttribute("plan") PlanningForm plan, BindingResult binding,
                   @RequestParam(required = false) List<String> locationIds,
                   @RequestParam(required = false) String add,
                   @RequestParam(required = false) String remove,
                   @RequestParam(defaultValue = "") String query,
                   @RequestParam(defaultValue = "") String action,
                   Model model, HttpServletResponse response) {
        List<GeocodingResponse.Location> places = new ArrayList<>();
        model.addAttribute("selectedPlaces", places);
        model.addAttribute("query", query.strip());
        try {
            List<Integer> ids = placeIds(locationIds);
            Integer addId = add == null ? null : placeId(add);
            Integer removeId = remove == null ? null : placeId(remove);
            for (int id : ids) {
                if (removeId == null || id != removeId) {
                    addPlace(places, id);
                }
            }
            if (binding.hasErrors()) {
                throw new PlanningInputException("Bitte prüfe Datum, Aktivität und Wetterwünsche.");
            }
            if (addId != null) {
                addPlace(places, addId);
                model.addAttribute("query", "");
            } else if ("find".equals(action)) {
                if (places.size() == MAX_PLACES) {
                    throw new PlanningInputException("Wähle höchstens fünf Orte aus.");
                }
                List<GeocodingResponse.Location> matches = geocoding.searchPlaces(placeQuery(query));
                model.addAttribute("matches", matches);
            } else if ("compare".equals(action)) {
                if (places.size() < 2) {
                    throw new PlanningInputException("Wähle zwei bis fünf Orte für den Vergleich aus.");
                }
                plan.validateActivity();
                Instant now = Instant.now();
                var period = plan.period(WeatherComparison.latestLocalDate(places, now));
                var result = comparison.compare(places, period, plan.criteria(), now);
                model.addAttribute("comparison", result);
                model.addAttribute("activityLabel", plan.activityLabel());
                model.addAttribute("periodLabel", period.description());
            }
        } catch (PlanningInputException exception) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            model.addAttribute("planningError", exception.getMessage());
        } catch (RestClientException | DateTimeException exception) {
            response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
            model.addAttribute("planningError", "Orts- oder Wetterdaten konnten gerade nicht geladen werden.");
        }
        return "compare";
    }

    private static List<Integer> placeIds(List<String> values) {
        if (values == null) {
            return List.of();
        }
        if (values.size() > MAX_PLACES) {
            throw new PlanningInputException("Wähle höchstens fünf Orte aus.");
        }
        List<Integer> ids = values.stream().map(CompareController::placeId).toList();
        if (new HashSet<>(ids).size() != ids.size()) {
            throw new PlanningInputException("Wähle jeden Ort nur einmal aus.");
        }
        return ids;
    }

    private static int placeId(String value) {
        try {
            int id = Integer.parseInt(value);
            if (id > 0) {
                return id;
            }
        } catch (NumberFormatException ignored) {
            // Report the same validation message for all malformed identifiers.
        }
        throw new PlanningInputException("Wähle einen gültigen Ort aus der Ortssuche aus.");
    }

    private void addPlace(List<GeocodingResponse.Location> places, int id) {
        if (places.size() >= MAX_PLACES) {
            throw new PlanningInputException("Wähle höchstens fünf Orte aus.");
        }
        if (places.stream().anyMatch(place -> place.id() == id)) {
            throw new PlanningInputException("Dieser Ort ist bereits ausgewählt.");
        }
        var place = findPlace(geocoding, id);
        if (places.stream().anyMatch(previous -> previous.latitude() == place.latitude()
                && previous.longitude() == place.longitude())) {
            throw new PlanningInputException("Dieser Ort ist bereits ausgewählt.");
        }
        places.add(place);
    }

    static String placeQuery(String query) {
        String term = query.strip();
        if (term.length() < 2 || term.length() > 120) {
            throw new PlanningInputException("Gib einen Ortsnamen oder eine Postleitzahl mit 2 bis 120 Zeichen ein.");
        }
        return term;
    }

    static GeocodingResponse.Location findPlace(GeocodingClient geocoding, int id) {
        if (id > 0) {
            try {
                var place = geocoding.getLocation(id);
                if (place != null && place.isPopulatedPlace()) {
                    place.zone();
                    return place;
                }
            } catch (GeocodingClient.UnknownLocationException | DateTimeException ignored) {
                // Unknown or incomplete places cannot be selected.
            }
        }
        throw new PlanningInputException("Wähle einen gültigen Ort aus der Ortssuche aus.");
    }
}
