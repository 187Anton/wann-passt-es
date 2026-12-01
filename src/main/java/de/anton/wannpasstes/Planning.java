package de.anton.wannpasstes;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * A joint planning ("lobby"). Its ID is a random, unguessable token that is
 * part of the join link; the separate host key is only part of the host's
 * link. A planning expires {@link PlanningService#LIFETIME} after creation.
 */
@Entity
@Table(name = "plannings", indexes = @Index(columnList = "expiresAt"))
public class Planning {

    public static final int HOST_NAME_MAX_LENGTH = 40;

    @Id
    @Column(length = 32)
    private String id;

    @Column(nullable = false, length = 32)
    private String hostKey;

    @Column(nullable = false, length = HOST_NAME_MAX_LENGTH)
    private String hostName;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Activity activity;

    @Column(length = Activity.CUSTOM_NAME_MAX_LENGTH)
    private String customActivityName;

    @Column(nullable = false)
    private int minDurationMinutes;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TemperaturePreference temperaturePreference;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private WindPreference windPreference;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PrecipitationPreference precipitationPreference;

    @Column(nullable = false)
    private LocalDate startDate;

    @Column(nullable = false)
    private LocalDate endDate;

    @Column(nullable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant expiresAt;

    /** Time of the last evaluation, {@code null} before the first one. */
    private Instant evaluatedAt;

    /** Number of participants at the last evaluation. */
    private Integer evaluatedParticipantCount;

    private Double areaLatitude;

    private Double areaLongitude;

    private Double areaRadiusKm;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "planning_suggestions", joinColumns = @JoinColumn(name = "planning_id"))
    @OrderColumn(name = "position")
    private List<PlanningSuggestion> suggestions = new ArrayList<>();

    protected Planning() {
    }

    public Planning(String id, String hostKey, String hostName, Activity activity, String customActivityName,
                    int minDurationMinutes, TemperaturePreference temperaturePreference,
                    WindPreference windPreference, PrecipitationPreference precipitationPreference,
                    LocalDate startDate, LocalDate endDate, Instant createdAt, Instant expiresAt) {
        this.id = id;
        this.hostKey = hostKey;
        this.hostName = hostName;
        this.activity = activity;
        this.customActivityName = activity.customNameOrNull(customActivityName);
        this.minDurationMinutes = minDurationMinutes;
        this.temperaturePreference = temperaturePreference;
        this.windPreference = windPreference;
        this.precipitationPreference = precipitationPreference;
        this.startDate = startDate;
        this.endDate = endDate;
        this.createdAt = createdAt;
        this.expiresAt = expiresAt;
    }

    /** Stores the result of an evaluation. */
    public void evaluated(Instant time, int participantCount, double latitude, double longitude,
                          double radiusKm, List<PlanningSuggestion> newSuggestions) {
        this.evaluatedAt = time;
        this.evaluatedParticipantCount = participantCount;
        this.areaLatitude = latitude;
        this.areaLongitude = longitude;
        this.areaRadiusKm = radiusKm;
        this.suggestions.clear();
        this.suggestions.addAll(newSuggestions);
    }

    public boolean isExpired(Instant now) {
        return !expiresAt.isAfter(now);
    }

    public boolean isEvaluated() {
        return evaluatedAt != null;
    }

    public String getActivityLabel() {
        return activity.displayName(customActivityName);
    }

    public SearchPeriod getPeriod() {
        return new SearchPeriod(startDate, endDate);
    }

    public String getId() {
        return id;
    }

    public String getHostKey() {
        return hostKey;
    }

    public String getHostName() {
        return hostName;
    }

    public Activity getActivity() {
        return activity;
    }

    public String getCustomActivityName() {
        return customActivityName;
    }

    public int getMinDurationMinutes() {
        return minDurationMinutes;
    }

    public TemperaturePreference getTemperaturePreference() {
        return temperaturePreference;
    }

    public WindPreference getWindPreference() {
        return windPreference;
    }

    public PrecipitationPreference getPrecipitationPreference() {
        return precipitationPreference;
    }

    public LocalDate getStartDate() {
        return startDate;
    }

    public LocalDate getEndDate() {
        return endDate;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public Instant getEvaluatedAt() {
        return evaluatedAt;
    }

    public Integer getEvaluatedParticipantCount() {
        return evaluatedParticipantCount;
    }

    public Double getAreaLatitude() {
        return areaLatitude;
    }

    public Double getAreaLongitude() {
        return areaLongitude;
    }

    public Double getAreaRadiusKm() {
        return areaRadiusKm;
    }

    public List<PlanningSuggestion> getSuggestions() {
        return List.copyOf(suggestions);
    }
}
