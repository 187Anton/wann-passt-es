package de.anton.wannpasstes;

import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;

/** Shared inputs for a comparison or a group plan. */
public class PlanningForm {

    private Activity activity = Activity.WALKING;
    private String customActivity;
    private TemperaturePreference temperaturePreference = TemperaturePreference.MILD;
    private WindPreference windPreference = WindPreference.WEAK;
    private PrecipitationPreference precipitationPreference = PrecipitationPreference.LIGHT_DRIZZLE;
    private Integer minDurationMinutes = 60;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate startDate;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate endDate;

    String activityLabel() {
        return activity.labelWith(Activity.normalizeCustomName(customActivity));
    }

    WeatherCriteria criteria() {
        if (minDurationMinutes == null || minDurationMinutes < 1) {
            throw new PlanningInputException("Bitte gib eine Mindestdauer von mindestens 1 Minute ein.");
        }
        if (temperaturePreference == null || windPreference == null || precipitationPreference == null) {
            throw new PlanningInputException("Bitte wähle für jedes Wetterkriterium einen Wert.");
        }
        return new WeatherCriteria(temperaturePreference, windPreference, precipitationPreference, minDurationMinutes);
    }

    SearchPeriod period(LocalDate today) {
        return SearchPeriod.resolve(null, startDate, endDate, today);
    }

    void validateActivity() {
        Activity.normalizeCustomName(customActivity);
        if (activity == null) {
            throw new PlanningInputException("Bitte wähle eine Aktivität.");
        }
    }

    public Activity getActivity() {
        return activity;
    }

    public void setActivity(Activity activity) {
        this.activity = activity;
    }

    public String getCustomActivity() {
        return customActivity;
    }

    public void setCustomActivity(String customActivity) {
        this.customActivity = customActivity;
    }

    public TemperaturePreference getTemperaturePreference() {
        return temperaturePreference;
    }

    public void setTemperaturePreference(TemperaturePreference temperaturePreference) {
        this.temperaturePreference = temperaturePreference;
    }

    public WindPreference getWindPreference() {
        return windPreference;
    }

    public void setWindPreference(WindPreference windPreference) {
        this.windPreference = windPreference;
    }

    public PrecipitationPreference getPrecipitationPreference() {
        return precipitationPreference;
    }

    public void setPrecipitationPreference(PrecipitationPreference precipitationPreference) {
        this.precipitationPreference = precipitationPreference;
    }

    public Integer getMinDurationMinutes() {
        return minDurationMinutes;
    }

    public void setMinDurationMinutes(Integer minDurationMinutes) {
        this.minDurationMinutes = minDurationMinutes;
    }

    public LocalDate getStartDate() {
        return startDate;
    }

    public void setStartDate(LocalDate startDate) {
        this.startDate = startDate;
    }

    public LocalDate getEndDate() {
        return endDate;
    }

    public void setEndDate(LocalDate endDate) {
        this.endDate = endDate;
    }
}
