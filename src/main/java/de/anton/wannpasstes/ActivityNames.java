package de.anton.wannpasstes;

import java.util.Optional;

/**
 * Rules for free activities: a trimmed name of 1 to 60 characters is required
 * when {@link Activity#CUSTOM} is selected and ignored otherwise.
 */
final class ActivityNames {

    static final int CUSTOM_NAME_MAX_LENGTH = 60;

    private ActivityNames() {
    }

    static String normalize(String rawName) {
        return rawName == null ? "" : rawName.strip();
    }

    /** Returns a German error message if the selection is incomplete or invalid. */
    static Optional<String> validate(Activity activity, String rawCustomName) {
        if (activity == null || !activity.isCustom()) {
            return Optional.empty();
        }
        String name = normalize(rawCustomName);
        if (name.isEmpty()) {
            return Optional.of("Bitte gib einen Namen für deine eigene Aktivität ein.");
        }
        if (name.length() > CUSTOM_NAME_MAX_LENGTH) {
            return Optional.of("Der Name der eigenen Aktivität darf höchstens "
                    + CUSTOM_NAME_MAX_LENGTH + " Zeichen lang sein.");
        }
        return Optional.empty();
    }

    /** Display label, e.g. "Grillen" for a free activity or "Laufen" for a preset. */
    static String label(Activity activity, String rawCustomName) {
        if (activity == null) {
            return "Aktivität";
        }
        String name = normalize(rawCustomName);
        return activity.isCustom() && !name.isEmpty() ? name : activity.getLabel();
    }
}
