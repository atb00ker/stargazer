package io.github.atb00ker.stargazer;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class FixQualityTest {
    private static final long NOW = 2_000_000_000_000L;

    @Test public void acceptsRecentGpsAndApproximateFixes() {
        assertTrue(FixQuality.usable(10, -20, 10, NOW, NOW));
        assertTrue(FixQuality.usable(-41, 174, 18_000, NOW - 120_000_000_000L, NOW));
    }

    @Test public void reportsTheAgeOfAnOldFix() {
        long hour = 3_600_000_000_000L;
        assertEquals("", FixQuality.age(NOW, NOW + hour - 1));
        assertEquals("1 hour ago", FixQuality.age(NOW, NOW + hour));
        assertEquals("5 hours ago", FixQuality.age(NOW, NOW + 5 * hour + 1));
    }

    @Test public void rejectsStaleFutureAndInvalidFixes() {
        assertFalse(FixQuality.usable(10, 20, 10, NOW - 901_000_000_000L, NOW));
        assertFalse(FixQuality.usable(10, 20, 10, NOW + 1, NOW));
        assertFalse(FixQuality.usable(91, 20, 10, NOW, NOW));
        assertFalse(FixQuality.usable(10, 20, Float.NaN, NOW, NOW));
        assertFalse(FixQuality.usable(10, 20, 100_000, NOW, NOW));
    }
}
