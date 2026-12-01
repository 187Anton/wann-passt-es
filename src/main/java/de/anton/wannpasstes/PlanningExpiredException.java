package de.anton.wannpasstes;

/** A joint planning exists but has expired. */
public class PlanningExpiredException extends RuntimeException {

    public PlanningExpiredException() {
        super("Planning expired");
    }
}
