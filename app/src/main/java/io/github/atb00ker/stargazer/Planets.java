package io.github.atb00ker.stargazer;

import static java.lang.Math.*;

/** Positions of the naked-eye planets and the Sun, good to about 0.1° between 1800 and 2050. */
final class Planets {
    static final String[] NAMES = {"Mercury", "Venus", "Mars", "Jupiter", "Saturn"};

    // E. M. Standish, Keplerian Elements for Approximate Positions of the Major Planets, table 1.
    // Semi-major axis, eccentricity, inclination, mean longitude, perihelion, node, then their
    // change per Julian century. Mean ecliptic and equinox of J2000.0.
    private static final double[][] ELEMENTS = {
            {0.38709927, 0.20563593, 7.00497902, 252.25032350, 77.45779628, 48.33076593,
                    0.00000037, 0.00001906, -0.00594749, 149472.67411175, 0.16047689, -0.12534081},
            {0.72333566, 0.00677672, 3.39467605, 181.97909950, 131.60246718, 76.67984255,
                    0.00000390, -0.00004107, -0.00078890, 58517.81538729, 0.00268329, -0.27769418},
            {1.52371034, 0.09339410, 1.84969142, -4.55343205, -23.94362959, 49.55953891,
                    0.00001847, 0.00007882, -0.00813131, 19140.30268499, 0.44441088, -0.29257343},
            {5.20288700, 0.04838624, 1.30439695, 34.39644051, 14.72847983, 100.47390909,
                    -0.00011607, -0.00013253, -0.00183714, 3034.74612775, 0.21252668, 0.20469106},
            {9.53667594, 0.05386179, 2.48599187, 49.95424423, 92.59887831, 113.66242448,
                    -0.00125060, -0.00050991, 0.00193609, 1222.49362201, -0.41897216, -0.28867794}};
    private static final double[] EARTH = {1.00000261, 0.01671123, -0.00001531, 100.46457166, 102.93768193, 0,
            0.00000562, -0.00004392, -0.01294668, 35999.37244981, 0.32327364, 0};
    /** Magnitude at one astronomical unit from both the Sun and Earth, then change per degree of phase. */
    private static final double[][] BRIGHTNESS = {{-0.42, 0.038}, {-4.34, 0.013}, {-1.52, 0.016},
            {-9.40, 0.005}, {-8.88, 0.044}};
    private static final double TILT = toRadians(23.43928);

    static final class Body {
        final String name;
        /** J2000.0 degrees, like the star catalog. */
        double ra, dec;
        double magnitude;

        Body(String name) { this.name = name; }
    }

    final Body[] bodies = new Body[NAMES.length];
    final Body sun = new Body("Sun");
    private final double[] earth = new double[3], planet = new double[3];

    Planets() {
        for (int index = 0; index < bodies.length; index++) bodies[index] = new Body(NAMES[index]);
    }

    void update(long utcMillis) {
        double centuries = (utcMillis / 86400000.0 - 10957.5 + 69.184 / 86400) / 36525;
        orbit(EARTH, centuries, earth);
        place(sun, -earth[0], -earth[1], -earth[2]);
        double solar = length(earth[0], earth[1], earth[2]);
        for (int index = 0; index < bodies.length; index++) {
            orbit(ELEMENTS[index], centuries, planet);
            double x = planet[0] - earth[0], y = planet[1] - earth[1], z = planet[2] - earth[2];
            place(bodies[index], x, y, z);
            double range = length(x, y, z), orbit = length(planet[0], planet[1], planet[2]);
            double phase = toDegrees(acos(max(-1, min(1,
                    (range * range + orbit * orbit - solar * solar) / (2 * range * orbit)))));
            bodies[index].magnitude = BRIGHTNESS[index][0] + 5 * log10(range * orbit) + BRIGHTNESS[index][1] * phase;
            // A thin Venus fades faster than the line above.
            if (index == 1) bodies[index].magnitude += 4.2e-7 * phase * phase * phase;
        }
    }

    private static void orbit(double[] table, double centuries, double[] result) {
        double axis = table[0] + table[6] * centuries, eccentricity = table[1] + table[7] * centuries;
        double inclination = toRadians(table[2] + table[8] * centuries);
        double perihelion = table[4] + table[10] * centuries, node = table[5] + table[11] * centuries;
        double mean = toRadians((table[3] + table[9] * centuries - perihelion) % 360);
        double anomaly = mean + eccentricity * sin(mean);
        for (int step = 0; step < 6; step++) {
            anomaly -= (anomaly - eccentricity * sin(anomaly) - mean) / (1 - eccentricity * cos(anomaly));
        }
        double along = axis * (cos(anomaly) - eccentricity);
        double across = axis * sqrt(1 - eccentricity * eccentricity) * sin(anomaly);
        double angle = toRadians(perihelion - node), rising = toRadians(node);
        double first = along * cos(angle) - across * sin(angle), second = along * sin(angle) + across * cos(angle);
        result[0] = first * cos(rising) - second * cos(inclination) * sin(rising);
        result[1] = first * sin(rising) + second * cos(inclination) * cos(rising);
        result[2] = second * sin(inclination);
    }

    private static void place(Body body, double x, double y, double z) {
        double equatorial = y * cos(TILT) - z * sin(TILT);
        body.ra = (toDegrees(atan2(equatorial, x)) + 360) % 360;
        body.dec = toDegrees(atan2(y * sin(TILT) + z * cos(TILT), hypot(x, equatorial)));
    }

    private static double length(double x, double y, double z) {
        return sqrt(x * x + y * y + z * z);
    }
}
