package de.anton.wannpasstes;

/** Thrown when a shared planning has expired and is no longer available. */
public class PlanningExpiredException extends RuntimeException {

    public PlanningExpiredException(String id) {
        super("Planning " + id + " has expired");
    }
}
