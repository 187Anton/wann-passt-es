package de.anton.wannpasstes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * A participant of a joint planning. The start place is stored on town level
 * only: name, region, country and the coordinates of the town (from GeoNames),
 * never an address or the text the participant typed.
 */
@Entity
@Table(name = "planning_participants", indexes = @Index(columnList = "planning_id"))
public class PlanningParticipant {

    public static final int NAME_MAX_LENGTH = 40;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "planning_id", nullable = false, length = 32)
    private String planningId;

    @Column(nullable = false, length = NAME_MAX_LENGTH)
    private String name;

    @Column(nullable = false, length = 200)
    private String placeName;

    @Column(length = 200)
    private String placeRegion;

    @Column(length = 100)
    private String placeCountry;

    private double latitude;

    private double longitude;

    @Column(nullable = false)
    private Instant joinedAt;

    protected PlanningParticipant() {
    }

    public PlanningParticipant(String planningId, String name, Place place, Instant joinedAt) {
        this.planningId = planningId;
        this.name = name;
        this.placeName = place.name();
        this.placeRegion = place.region();
        this.placeCountry = place.country();
        this.latitude = place.latitude();
        this.longitude = place.longitude();
        this.joinedAt = joinedAt;
    }

    public Long getId() {
        return id;
    }

    public String getPlanningId() {
        return planningId;
    }

    public String getName() {
        return name;
    }

    public String getPlaceName() {
        return placeName;
    }

    public String getPlaceRegion() {
        return placeRegion;
    }

    public String getPlaceCountry() {
        return placeCountry;
    }

    public double getLatitude() {
        return latitude;
    }

    public double getLongitude() {
        return longitude;
    }

    public Instant getJoinedAt() {
        return joinedAt;
    }

    /** Town with region, e.g. "Potsdam, Brandenburg". */
    public String getPlaceLabel() {
        return placeRegion == null || placeRegion.isBlank() ? placeName : placeName + ", " + placeRegion;
    }
}
