package de.anton.wannpasstes;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

/**
 * A shared planning (lobby). The ID is a random, unguessable token that is
 * also used in the join link. All data is intentionally minimal: a display
 * name, the search settings and participants with place-level start locations.
 */
@Entity
@Table(name = "plannings")
public class Planning {

    public static final int EXPIRY_DAYS = 7;
    public static final int NAME_MAX_LENGTH = 60;
    public static final int HOST_NAME_MAX_LENGTH = 60;

    @Id
    @Column(length = 32, nullable = false)
    private String id;

    /** Display name of the planning, chosen by the host. */
    @NotBlank
    @Size(max = HOST_NAME_MAX_LENGTH)
    @Column(nullable = false, length = HOST_NAME_MAX_LENGTH)
    private String hostName;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Activity activity;

    @Size(max = ActivityNames.CUSTOM_NAME_MAX_LENGTH)
    @Column(length = ActivityNames.CUSTOM_NAME_MAX_LENGTH)
    private String customActivityName;

    @Min(1)
    @Column(nullable = false)
    private int minDurationMinutes;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TemperaturePreference temperaturePreference;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private WindPreference windPreference;

    @NotNull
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

    private Instant evaluationStartedAt;

    @OneToMany(mappedBy = "planning", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("joinedAt ASC")
    private List<Participant> participants = new ArrayList<>();

    protected Planning() {
    }

    Planning(
            String id,
            String hostName,
            Activity activity,
            String customActivityName,
            int minDurationMinutes,
            TemperaturePreference temperaturePreference,
            WindPreference windPreference,
            PrecipitationPreference precipitationPreference,
            SearchPeriod period,
            Instant now) {
        this.id = id;
        this.hostName = hostName;
        this.activity = activity;
        this.customActivityName = SearchProfile.normalizeCustomActivityName(activity, customActivityName);
        this.minDurationMinutes = minDurationMinutes;
        this.temperaturePreference = temperaturePreference;
        this.windPreference = windPreference;
        this.precipitationPreference = precipitationPreference;
        this.startDate = period.startDate();
        this.endDate = period.endDate();
        this.createdAt = now;
        this.expiresAt = now.plus(EXPIRY_DAYS, ChronoUnit.DAYS);
    }

    public boolean isExpired(Instant now) {
        return !expiresAt.isAfter(now);
    }

    public boolean hasEvaluationStarted() {
        return evaluationStartedAt != null;
    }

    public void startEvaluation(Instant now) {
        if (evaluationStartedAt == null) {
            evaluationStartedAt = now;
        }
    }

    public Participant addParticipant(
            String name,
            String locationName,
            double latitude,
            double longitude,
            int locationId,
            String timezone,
            Instant now) {
        Participant participant = new Participant(
                this, name, locationName, latitude, longitude, locationId, timezone, now);
        participants.add(participant);
        return participant;
    }

    public SearchPeriod period() {
        return new SearchPeriod(startDate, endDate);
    }

    public String getActivityLabel() {
        return ActivityNames.label(activity, customActivityName);
    }

    public String getId() {
        return id;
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

    public Instant getEvaluationStartedAt() {
        return evaluationStartedAt;
    }

    public List<Participant> getParticipants() {
        return List.copyOf(participants);
    }
}
