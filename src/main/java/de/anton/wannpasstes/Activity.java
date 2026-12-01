package de.anton.wannpasstes;

/**
 * Activities offered in the forms. {@link #CUSTOM} stands for an activity with
 * a freely chosen name (e.g. "Grillen"); its weather requirements are the
 * weather wishes selected together with it. Activities are labels only and do
 * not set weather rules automatically.
 */
public enum Activity {

    WALKING("Spazieren gehen"),
    RUNNING("Laufen"),
    CYCLING("Radfahren"),
    HIKING("Wandern"),
    CUSTOM("Eigene Aktivität");

    public static final int CUSTOM_NAME_MAX_LENGTH = 60;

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

    /**
     * Trims a custom activity name and collapses inner whitespace; blank names
     * become {@code null}. The length is not capped here, see
     * {@link #customNameError(Activity, String)}.
     */
    public static String normalizeCustomName(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        return name.strip().replaceAll("\\s+", " ");
    }

    /** German validation message for the custom name, or {@code null} if it is fine. */
    public static String customNameError(Activity activity, String name) {
        if (activity == null || !activity.isCustom()) {
            return null;
        }
        String normalized = normalizeCustomName(name);
        if (normalized == null) {
            return "Bitte gib einen Namen für deine eigene Aktivität ein, z. B. „Grillen“.";
        }
        if (normalized.length() > CUSTOM_NAME_MAX_LENGTH) {
            return "Der Name der Aktivität darf höchstens " + CUSTOM_NAME_MAX_LENGTH + " Zeichen lang sein.";
        }
        return null;
    }

    /** The custom name to store or pass on: only for {@link #CUSTOM}, otherwise {@code null}. */
    public String customNameOrNull(String customName) {
        String normalized = normalizeCustomName(customName);
        if (!isCustom() || normalized == null) {
            return null;
        }
        return normalized.length() > CUSTOM_NAME_MAX_LENGTH
                ? normalized.substring(0, CUSTOM_NAME_MAX_LENGTH)
                : normalized;
    }

    /**
     * Name shown for this activity: the custom name for {@link #CUSTOM} (if
     * given), otherwise the fixed label.
     */
    public String displayName(String customName) {
        String name = customNameOrNull(customName);
        return name != null ? name : label;
    }
}
