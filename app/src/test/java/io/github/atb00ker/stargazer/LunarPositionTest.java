package io.github.atb00ker.stargazer;

import java.time.Instant;
import org.junit.Test;

import static java.lang.Math.*;
import static org.junit.Assert.*;

public class LunarPositionTest {
    // PyEphem 4.2.1, ephem.Moon(observer), pressure=0, sea level, UTC.
    // Compare angular separation rather than azimuth alone near the zenith.
    private static void check(String utc, double latitude, double longitude, double azimuth, double altitude) {
        SkyMath.Point moon = new SkyMath.Point();
        LunarPosition.locate(Instant.parse(utc).toEpochMilli(), latitude, longitude, moon);
        assertEquals(1, moon.east * moon.east + moon.north * moon.north + moon.up * moon.up, 1e-12);
        double bearing = toRadians(azimuth);
        double elevation = toRadians(altitude);
        double dot = cos(elevation) * (moon.east * sin(bearing) + moon.north * cos(bearing))
                + moon.up * sin(elevation);
        double error = toDegrees(acos(min(1, dot)));
        assertTrue(utc + " separation in degrees: " + error, error < 0.1);
    }

    @Test public void moonriseIncludesParallax() {
        check("2025-07-15T19:41:25Z", -1.2921, 36.8219, 91.576629, -0.003317);
    }

    @Test public void visibleMoonAcrossDatesAndLongitudes() {
        check("2000-01-01T12:00:00Z", 0, 0, 257.206455, 30.569608);
        check("2024-04-08T18:40:00Z", 32.7767, -96.797, 186.508656, 64.668518);
        check("2026-01-01T00:00:00Z", 51.4779, 0, 242.030267, 52.029598);
    }

    @Test public void belowHorizonAtHighAndSouthernLatitudes() {
        check("2030-09-01T12:00:00Z", 89.9, -179.99, 319.578186, -13.903190);
        check("2050-06-01T00:00:00Z", -33.869, 151.209, 145.912798, -40.834744);
    }
}
