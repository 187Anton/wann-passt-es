package de.anton.wannpasstes;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

import java.time.ZoneId;

/** A suggested meeting town of a joint planning, stored with the evaluation. */
@Embeddable
public class PlanningSuggestion {

    @Column(name = "location_id")
    private Integer locationId;

    @Column(nullable = false, length = 200)
    private String name;

    @Column(length = 200)
    private String region;

    @Column(length = 100)
    private String country;

    @Column(length = 2)
    private String countryCode;

    private double latitude;

    private double longitude;

    @Column(nullable = false, length = 64)
    private String timezone;

    private long population;

    protected PlanningSuggestion() {
    }

    public PlanningSuggestion(Place place, long population) {
        this.locationId = place.locationId();
        this.name = place.name();
        this.region = place.region();
        this.country = place.country();
        this.countryCode = place.countryCode();
        this.latitude = place.latitude();
        this.longitude = place.longitude();
        this.timezone = place.zone().getId();
        this.population = population;
    }

    public Place toPlace() {
        return new Place(locationId, name, region, country, countryCode, latitude, longitude, ZoneId.of(timezone));
    }

    public long getPopulation() {
        return population;
    }
}
