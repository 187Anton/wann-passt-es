package de.anton.wannpasstes;

/**
 * Great-circle distance ("Luftlinie") between two coordinates using the
 * haversine formula on a sphere with the mean earth radius.
 */
public final class GeoDistance {

    static final double EARTH_RADIUS_KM = 6371.0088;

    private GeoDistance() {
    }

    public static double kilometers(double latitude1, double longitude1, double latitude2, double longitude2) {
        double phi1 = Math.toRadians(latitude1);
        double phi2 = Math.toRadians(latitude2);
        double deltaPhi = Math.toRadians(latitude2 - latitude1);
        double deltaLambda = Math.toRadians(longitude2 - longitude1);
        double a = Math.sin(deltaPhi / 2) * Math.sin(deltaPhi / 2)
                + Math.cos(phi1) * Math.cos(phi2) * Math.sin(deltaLambda / 2) * Math.sin(deltaLambda / 2);
        return 2 * EARTH_RADIUS_KM * Math.asin(Math.min(1, Math.sqrt(a)));
    }

    /** Rounded distance for display, e.g. "23 km" or "unter 1 km". */
    public static String label(double kilometers) {
        if (kilometers < 1) {
            return "unter 1 km";
        }
        return Math.round(kilometers) + " km";
    }
}
