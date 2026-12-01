package de.anton.wannpasstes;

/** A joint planning does not exist, or the host key does not match. */
public class PlanningNotFoundException extends RuntimeException {

    public PlanningNotFoundException() {
        super("Planning not found");
    }
}
