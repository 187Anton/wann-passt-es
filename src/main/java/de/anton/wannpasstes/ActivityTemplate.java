package de.anton.wannpasstes;

/**
 * Templates for custom activities: a suggested name together with preset
 * weather wishes. Applying a template selects {@link Activity#CUSTOM}, fills
 * in the name and the wishes; everything can be adjusted afterwards.
 */
public enum ActivityTemplate {

    BARBECUE("Grillen", TemperaturePreference.MILD, WindPreference.WEAK, PrecipitationPreference.DRY),
    EATING_OUT("Draußen essen gehen", TemperaturePreference.MILD, WindPreference.WEAK, PrecipitationPreference.DRY),
    PICNIC("Picknick", TemperaturePreference.WARM, WindPreference.WEAK, PrecipitationPreference.DRY),
    SWIMMING("Baden gehen", TemperaturePreference.WARM, WindPreference.MODERATE, PrecipitationPreference.DRY),
    GARDENING("Gartenarbeit", TemperaturePreference.ANY, WindPreference.MODERATE, PrecipitationPreference.LIGHT_DRIZZLE);

    private final String activityName;
    private final TemperaturePreference temperaturePreference;
    private final WindPreference windPreference;
    private final PrecipitationPreference precipitationPreference;

    ActivityTemplate(
            String activityName,
            TemperaturePreference temperaturePreference,
            WindPreference windPreference,
            PrecipitationPreference precipitationPreference) {
        this.activityName = activityName;
        this.temperaturePreference = temperaturePreference;
        this.windPreference = windPreference;
        this.precipitationPreference = precipitationPreference;
    }

    public String getActivityName() {
        return activityName;
    }

    public TemperaturePreference getTemperaturePreference() {
        return temperaturePreference;
    }

    public WindPreference getWindPreference() {
        return windPreference;
    }

    public PrecipitationPreference getPrecipitationPreference() {
        return precipitationPreference;
    }

    /** Short German summary of the preset wishes, e.g. "Mild · Höchstens schwacher Wind · Trocken". */
    public String getSummary() {
        return temperaturePreference.getLabel() + " · " + windPreference.getLabel()
                + " · " + precipitationPreference.getLabel();
    }

    /** A template together with the link that applies it on the current page. */
    public record Link(ActivityTemplate template, String href) {
    }

    /**
     * Links that apply each template on the page at {@code path}, keeping the
     * other parameters of {@code base} (the {@code template} parameter overrides
     * activity, name and weather wishes on the server).
     */
    static java.util.List<Link> links(Links.Params base, String path) {
        return java.util.Arrays.stream(values())
                .map(template -> new Link(template, base.copy().replace("template", template).toLink(path)))
                .toList();
    }
}
