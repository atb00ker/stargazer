package io.github.atb00ker.stargazer;

/** An offset of 50 km changes the local sky by less than half a degree. */
final class FixQuality {
    private static final long MAX_AGE = 15 * 60 * 1_000_000_000L;

    static boolean usable(double latitude, double longitude, float accuracy, long timestamp, long now) {
        return Double.isFinite(latitude) && Math.abs(latitude) <= 90
                && Double.isFinite(longitude) && Math.abs(longitude) <= 180
                && Float.isFinite(accuracy) && accuracy > 0 && accuracy <= 50_000
                && timestamp > 0 && timestamp <= now && now - timestamp <= MAX_AGE;
    }

    /** How long ago a device fix was taken, once the observer may have moved on. Empty for a recent fix. */
    static String age(long timestamp, long now) {
        long hours = (now - timestamp) / (60 * 60 * 1_000_000_000L);
        return hours < 1 ? "" : hours == 1 ? "1 hour ago" : hours + " hours ago";
    }

    private FixQuality() { }
}
