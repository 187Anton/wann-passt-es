package de.anton.wannpasstes;

public enum Activity {

    WALKING("Spazieren gehen"),
    RUNNING("Laufen"),
    CYCLING("Radfahren"),
    HIKING("Wandern"),
    /** Free activity; the name is stored separately in {@code customActivityName}. */
    CUSTOM("Eigene Aktivität");

    private final String label;

    Activity(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }

    public boolean isCustom() {
        return this == CUSTOM;
    }
}
