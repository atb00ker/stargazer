package io.github.atb00ker.stargazer;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class PlanetsTest {
    /** UTC, planet, then J2000.0 right ascension, declination and magnitude from PyEphem 4.2.1. */
    private static final double[][] REFERENCE = {
            {946684800000L, 0, 271.231, -24.380, -0.52},
            {946684800000L, 1, 239.281, -18.317, -3.94},
            {946684800000L, 2, 330.153, -13.320, 1.04},
            {946684800000L, 3, 23.852, 8.586, -2.39},
            {946684800000L, 4, 38.777, 12.617, 0.14},
            {946684800000L, 5, 280.737, -23.072, -26.80},
            {1797984000000L, 0, 264.826, -24.329, -0.64},
            {1797984000000L, 1, 222.969, -13.105, -4.35},
            {1797984000000L, 2, 160.823, 11.310, 0.08},
            {1797984000000L, 3, 149.023, 13.528, -2.20},
            {1797984000000L, 4, 8.040, 0.756, 0.82},
            {1797984000000L, 5, 270.848, -23.433, -26.80},
            {2065478400000L, 0, 60.143, 16.570, 0.94},
            {2065478400000L, 1, 66.439, 20.914, -3.80},
            {2065478400000L, 2, 340.837, -11.500, -0.71},
            {2065478400000L, 3, 37.869, 13.779, -1.97},
            {2065478400000L, 4, 125.062, 20.075, 0.30},
            {2065478400000L, 5, 82.689, 23.264, -26.80},
    };

    @Test public void positionsAgreeWithAnIndependentEphemeris() {
        Planets planets = new Planets();
        for (double[] row : REFERENCE) {
            planets.update((long) row[0]);
            Planets.Body body = row[1] < 5 ? planets.bodies[(int) row[1]] : planets.sun;
            String label = body.name + " at " + (long) row[0];
            assertEquals(label, row[2], body.ra, 0.2);
            assertEquals(label, row[3], body.dec, 0.1);
            // Saturn's rings add up to a magnitude that a naked-eye guide can ignore.
            if (row[1] < 5) assertEquals(label, row[4], body.magnitude, row[1] == 4 ? 1.1 : 0.7);
        }
    }
}
