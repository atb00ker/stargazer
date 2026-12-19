package io.github.atb00ker.stargazer;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public final class CoordinatesTest {
    @Test public void acceptsSignedAndLocalizedDecimalDegrees() {
        assertEquals(-33.87, Coordinates.parse(" −33,87 ", 90), 0);
        assertEquals(151.21, Coordinates.parse("+151.21", 180), 0);
        assertEquals(-180, Coordinates.parse("-180", 180), 0);
    }

    @Test public void rejectsInvalidOrOutOfRangeCoordinates() {
        for (String value : new String[]{"", "city", "90.1", "Infinity", "0x1.0p1", "1e1", "1,2.3"}) {
            assertTrue(value, Double.isNaN(Coordinates.parse(value, 90)));
        }
    }
}
