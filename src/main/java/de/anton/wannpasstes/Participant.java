package de.anton.wannpasstes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.validation.constraints.Size;

import java.time.Instant;

/**
 * A participant of a shared planning. Only place-level start information is
 * stored: a display name, the place name, coordinates and the place ID.
 */
@Entity
@Table(name = "planning_participants")
public class Participant {

    public static final int NAME_MAX_LENGTH = 60;
    public static final int LOCATION_NAME_MAX_LENGTH = 200;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "planning_id", nullable = false)
    private Planning planning;

    @Size(max = NAME_MAX_LENGTH)
    @Column(nullable = false, length = NAME_MAX_LENGTH)
    private String name;

    @Size(max = LOCATION_NAME_MAX_LENGTH)
    @Column(nullable = false, length = LOCATION_NAME_MAX_LENGTH)
    private String locationName;

    /** Open-Meteo location ID, or 0 for a place resolved from a postal code. */
    @Column(nullable = false)
    private int locationId;

    @Column(nullable = false)
    private double latitude;

    @Column(nullable = false)
    private double longitude;

    @Column(length = 64)
    private String timezone;

    @Column(nullable = false)
    private Instant joinedAt;

    protected Participant() {
    }

    Participant(
            Planning planning,
            String name,
            String locationName,
            double latitude,
            double longitude,
            int locationId,
            String timezone,
            Instant joinedAt) {
        this.planning = planning;
        this.name = name;
        this.locationName = locationName;
        this.latitude = latitude;
        this.longitude = longitude;
        this.locationId = locationId;
        this.timezone = timezone;
        this.joinedAt = joinedAt;
    }

    public Long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getLocationName() {
        return locationName;
    }

    public int getLocationId() {
        return locationId;
    }

    public double getLatitude() {
        return latitude;
    }

    public double getLongitude() {
        return longitude;
    }

    public String getTimezone() {
        return timezone;
    }

    public Instant getJoinedAt() {
        return joinedAt;
    }
}
