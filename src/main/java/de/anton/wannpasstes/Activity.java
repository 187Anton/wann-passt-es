package de.anton.wannpasstes;

public enum Activity {

    WALKING("Spazieren gehen"),
    RUNNING("Laufen"),
    CYCLING("Radfahren"),
    HIKING("Wandern");

    public static final int CUSTOM_NAME_LIMIT = 80;
    static final String CUSTOM_NAME_ERROR = "Der eigene Aktivitätsname darf höchstens 80 Zeichen lang sein.";

    private final String label;

    Activity(String label) {
        this.label = label;
    }

    static String normalizeCustomName(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String name = value.strip();
        if (name.length() > CUSTOM_NAME_LIMIT) {
            throw new PlanningInputException(CUSTOM_NAME_ERROR);
        }
        return name;
    }

    String labelWith(String customName) {
        return customName == null || customName.isBlank() ? label : customName;
    }

    public String getLabel() {
        return label;
    }
}
