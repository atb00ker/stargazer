package io.github.atb00ker.stargazer;

import static java.lang.Math.*;

/** Geometric direction to the Moon's center from sea level, without atmospheric refraction. */
final class LunarPosition {
    static final String NAME = "Moon";

    private LunarPosition() { }

    // Meeus, Astronomical Algorithms (2nd ed.), ch. 47, leading terms of tables 47.A/B.
    // Arguments are mean ecliptic coordinates of date, unlike the J2000 star catalog.
    static void locate(long utcMillis, double latitude, double longitude, SkyMath.Point point) {
        locate(utcMillis, latitude, longitude, point, null);
    }

    static void locate(long utcMillis, double latitude, double longitude, SkyMath.Point point,
                       double[] appearance) {
        double days = utcMillis / 86400000.0 - 10957.5;
        // Approximate TT - UTC for contemporary dates. Use UTC for Earth rotation.
        double centuries = (days + 69.184 / 86400) / 36525;
        double squared = centuries * centuries;
        double mean = toRadians(218.3164477 + 481267.88123421 * centuries - 0.0015786 * squared);
        double elongation = toRadians(297.8501921 + 445267.1114034 * centuries - 0.0018819 * squared);
        double solar = toRadians(357.5291092 + 35999.0502909 * centuries - 0.0001536 * squared);
        double lunar = toRadians(134.9633964 + 477198.8675055 * centuries + 0.0087414 * squared);
        double argument = toRadians(93.2720950 + 483202.0175233 * centuries - 0.0036539 * squared);
        double twice = 2 * elongation;
        double eccentricity = 1 - 0.002516 * centuries - 0.0000074 * squared;

        double ecliptic = mean + toRadians(
                6.288774 * sin(lunar) + 1.274027 * sin(twice - lunar)
                + 0.658314 * sin(twice) + 0.213618 * sin(2 * lunar)
                - 0.185116 * eccentricity * sin(solar) - 0.114332 * sin(2 * argument)
                + 0.058793 * sin(twice - 2 * lunar)
                + 0.057066 * eccentricity * sin(twice - solar - lunar)
                + 0.053322 * sin(twice + lunar) + 0.045758 * eccentricity * sin(twice - solar)
                - 0.040923 * eccentricity * sin(solar - lunar) - 0.034720 * sin(elongation)
                - 0.030383 * eccentricity * sin(solar + lunar) + 0.015327 * sin(twice - 2 * argument));
        double elevation = toRadians(
                5.128122 * sin(argument) + 0.280602 * sin(lunar + argument)
                + 0.277693 * sin(lunar - argument) + 0.173237 * sin(twice - argument)
                + 0.055413 * sin(twice - lunar + argument) + 0.046271 * sin(twice - lunar - argument)
                + 0.032573 * sin(twice + argument) + 0.017198 * sin(2 * lunar + argument)
                + 0.009266 * sin(twice + lunar - argument) + 0.008822 * sin(2 * lunar - argument));
        double distance = 385000.56 - 20905.355 * cos(lunar) - 3699.111 * cos(twice - lunar)
                - 2955.968 * cos(twice) - 569.925 * cos(2 * lunar)
                + 246.158 * cos(2 * lunar - twice) - 204.586 * eccentricity * cos(twice - solar)
                - 170.733 * cos(twice + lunar) - 152.138 * eccentricity * cos(twice - solar - lunar);

        // Rotate ecliptic coordinates to equatorial, then into the observer's meridian.
        double tilt = toRadians(23.4392911 - 0.0130042 * centuries);
        double first = distance * cos(elevation) * cos(ecliptic);
        double second = distance * cos(elevation) * sin(ecliptic);
        double third = distance * sin(elevation);
        double equatorial = second * cos(tilt) - third * sin(tilt);
        double polar = second * sin(tilt) + third * cos(tilt);
        double sidereal = toRadians(280.46061837 + 360.98564736629 * days + 0.000387933 * squared + longitude);
        double east = equatorial * cos(sidereal) - first * sin(sidereal);
        double radial = first * cos(sidereal) + equatorial * sin(sidereal);

        // Diurnal parallax can approach a degree. Subtract the WGS84 observer in km.
        double sine = sin(toRadians(latitude));
        double cosine = cos(toRadians(latitude));
        double flatteningTerm = 0.00669437999014;
        double radius = 6378.137 / sqrt(1 - flatteningTerm * sine * sine);
        radial -= radius * cosine;
        polar -= radius * (1 - flatteningTerm) * sine;
        double length = sqrt(east * east + radial * radial + polar * polar);
        if (appearance != null) {
            // Angular diameter in radians and illuminated fraction (Meeus ch. 48).
            appearance[0] = 2 * asin(1737.4 / length);
            double phase = PI - elongation + toRadians(-6.289 * sin(lunar) + 2.100 * sin(solar)
                    - 1.274 * sin(twice - lunar) - 0.658 * sin(twice)
                    - 0.214 * sin(2 * lunar) - 0.110 * sin(elongation));
            appearance[1] = (1 + cos(phase)) / 2;
        }
        point.east = east / length;
        point.north = (polar * cosine - radial * sine) / length;
        point.up = (radial * cosine + polar * sine) / length;
    }
}
