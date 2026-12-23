package io.github.atb00ker.stargazer;

import org.junit.Test;

import java.util.Collections;

import static java.lang.Math.*;
import static org.junit.Assert.*;

public class SkyAlignmentTest {
    /** Camera sensor axes for an upright view toward a true direction, in degrees. */
    private static double[] facing(double azimuth, double altitude) {
        double a = toRadians(azimuth), h = toRadians(altitude);
        return new double[]{cos(a), -sin(a), 0,
                sin(a) * sin(h), cos(a) * sin(h), -cos(h),
                sin(a) * cos(h), cos(a) * cos(h), sin(h)};
    }

    /** What the phone reports: a lens tilt that stays with the phone and a compass error for this heading. */
    private static double[] reported(double azimuth, double altitude, double compass, double tilt) {
        return facing(azimuth + compass, altitude + tilt);
    }

    private static SkyAlignment.Sighting sighting(String body, long time, boolean manual,
                                                  double azimuth, double altitude, double compass, double tilt) {
        double[] truth = new double[3];
        System.arraycopy(facing(azimuth, altitude), 6, truth, 0, 3);
        return new SkyAlignment.Sighting(body, time, manual, reported(azimuth, altitude, compass, tilt),
                new double[]{0, 0, 1}, truth);
    }

    private static double error(SkyAlignment alignment, long now, double azimuth, double altitude,
                                double compass, double tilt) {
        double[] corrected = new double[9];
        alignment.target(now, reported(azimuth, altitude, compass, tilt), corrected);
        double[] truth = new double[3];
        System.arraycopy(facing(azimuth, altitude), 6, truth, 0, 3);
        return toDegrees(acos(min(1, SkyAlignment.dot(corrected, 6, truth))));
    }

    @Test public void aligningOnOneObjectHelpsTheOppositeSideOfTheSky() {
        SkyAlignment alignment = new SkyAlignment();
        assertEquals(4.1, error(alignment, 0, 140, 30, 1, 4), 0.1);
        alignment.align(sighting("Moon", 0, true, 320, 40, 1, 4));
        assertTrue(error(alignment, 0, 320, 40, 1, 4) < 0.5);
        // A lens tilt corrected in sky coordinates would leave eight degrees here.
        assertTrue(error(alignment, 0, 140, 30, 1, 4) < 1.6);
    }

    @Test public void theObjectInViewWinsWhenTheCompassErrorChangesWithHeading() {
        SkyAlignment alignment = new SkyAlignment();
        alignment.add(Collections.singletonList(sighting("Sirius", 0, false, 172, 54, 6.6, -3)));
        alignment.add(Collections.singletonList(sighting("Jupiter", 60_000, false, 88, 40, -5.8, -3)));
        assertTrue(error(alignment, 60_000, 88, 40, -5.8, -3) < 0.5);
        assertTrue(error(alignment, 60_000, 172, 54, 6.6, -3) < 2);
    }

    @Test public void aRecentDisagreementReplacesAnOldMistakeNearby() {
        SkyAlignment alignment = new SkyAlignment();
        alignment.add(Collections.singletonList(sighting("Rigel", 0, false, 180, 40, -6, 0)));
        alignment.add(Collections.singletonList(sighting("Betelgeuse", 5_000, false, 188, 48, 2, 0)));
        assertTrue(error(alignment, 5_000, 180, 40, 2, 0) < 0.5);
    }

    @Test public void movesSmoothlyThenKeepsTheCorrectionAfterTheStarLeavesTheView() {
        SkyAlignment alignment = new SkyAlignment();
        double[] raw = reported(100, 35, 4, 1), corrected = new double[9], last = new double[9];
        alignment.add(Collections.singletonList(sighting("Vega", 0, false, 100, 35, 4, 1)));
        alignment.apply(0, raw, last);
        for (long time = 16; time < 4000; time += 16) {
            alignment.apply(time, raw, corrected);
            assertTrue("jump", acos(min(1, corrected[6] * last[6] + corrected[7] * last[7] + corrected[8] * last[8]))
                    < toRadians(0.1));
            System.arraycopy(corrected, 0, last, 0, 9);
        }
        assertTrue(error(alignment, 120_000, 100, 35, 4, 1) < 0.5);
        alignment.apply(700_000, raw, corrected);
        assertFalse("Ten minutes later the compass has moved on", alignment.applied());
    }

    @Test public void aTapOutlivesAutomaticSightingsAndCanBeReset() {
        SkyAlignment alignment = new SkyAlignment();
        alignment.align(sighting("Moon", 0, true, 210, 50, 7, 2));
        alignment.add(Collections.singletonList(sighting("Moon", 100, false, 210, 50, 7, 2)));
        alignment.forgetAutomatic();
        alignment.apply(3_600_000, reported(210, 50, 7, 2), new double[9]);
        assertTrue(alignment.applied());
        assertTrue(error(alignment, 3_600_000, 210, 50, 7, 2) < 1);
        alignment.reset();
        assertFalse(alignment.applied());
        assertEquals(error(alignment, 0, 210, 50, 7, 2), error(new SkyAlignment(), 0, 210, 50, 7, 2), 0);
    }

    @Test public void turningTheAxesBackRestoresThem() {
        double[] axes = facing(70, 25), sensor = new double[9];
        for (int angle : new int[]{0, 90, 180, 270}) {
            SkyAlignment.turn(axes, angle, sensor);
            SkyAlignment.turn(sensor, -angle, sensor);
            assertArrayEquals(axes, sensor, 1e-12);
        }
    }
}
