package io.github.atb00ker.stargazer;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class SkyDialTest {
    @Test public void namesTheNearestDirectionAcrossNorth() {
        assertEquals("N 0° · 0° up", SkyDial.describe(-0.4, 0.2));
        assertEquals("N 340° · 12° up", SkyDial.describe(-20, 12.4));
        assertEquals("NW 315° · 90° up", SkyDial.describe(-45, 89.8));
        assertEquals("SE 142° · 38° up", SkyDial.describe(142.3, 38));
        assertEquals("S 180° · 7° down", SkyDial.describe(-180, -7));
    }
}
