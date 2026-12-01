package de.anton.wannpasstes;

/** Thrown when a shared planning does not exist. */
public class PlanningNotFoundException extends RuntimeException {

    public PlanningNotFoundException(String id) {
        super("Planning " + id + " not found");
    }
}
