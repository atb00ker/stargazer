package io.github.atb00ker.stargazer;

import org.junit.Test;
import java.util.Collections;
import java.util.List;
import static java.lang.Math.*;
import static org.junit.Assert.*;

public class SkyTrackingTest {
    private static final double[] BASIS = {1,0,0, 0,1,0, 0,0,1};

    private static List<SkyAlignment.Sighting> seen(String body, long time, double sideways) {
        double[] ray = {sin(sideways), 0, cos(sideways)};
        return Collections.singletonList(new SkyAlignment.Sighting(body, time, false, BASIS, ray, new double[]{0, 0, 1}));
    }

    private static boolean feed(SkyTracking tracker, long from, int samples, String body, double sideways) {
        boolean accepted = false;
        for (int i = 0; i < samples; i++) {
            long time = from + i * 400L;
            accepted = !tracker.observe(time, seen(body, time, sideways)).isEmpty();
        }
        return accepted;
    }

    @Test public void aLoneLightNeedsFiveFramesThatAgree() {
        SkyTracking tracker = new SkyTracking();
        assertFalse(feed(tracker, 400, 4, "Jupiter", 0.05));
        assertTrue(feed(tracker, 2000, 1, "Jupiter", 0.05));
        assertTrue(tracker.locked(2000));
        assertEquals("Jupiter", tracker.lastBody());
        assertFalse(tracker.locked(7100));
        tracker.reset();
        assertNull(tracker.lastBody());
        assertFalse(tracker.locked(2000));
    }

    @Test public void rejectsOutliersStaleDuplicateAndInterruptedEvidence() {
        SkyTracking tracker = new SkyTracking();
        assertFalse(feed(tracker, 400, 4, "Jupiter", 0.05));
        assertTrue(tracker.observe(1600, seen("Jupiter", 1600, 0.05)).isEmpty());
        assertFalse("A light that moved is another light", feed(tracker, 2000, 4, "Jupiter", 0.08));
        assertFalse("Another name starts over", feed(tracker, 3600, 4, "Mars", 0.08));
        assertFalse("A long pause starts over", feed(tracker, 9000, 4, "Mars", 0.08));
        assertTrue("One frame without a star is forgiven",
                tracker.observe(10600, Collections.emptyList()).isEmpty());
        assertTrue(feed(tracker, 11000, 2, "Mars", 0.08));
        for (int i = 0; i < 6; i++) tracker.observe(12000 + i * 400, Collections.emptyList());
        assertFalse(feed(tracker, 14400, 4, "Mars", 0.08));
    }

    @Test public void unknownCameraClockRequiresRecentContinuousStillness() {
        SkyMath.PoseHistory history = new SkyMath.PoseHistory();
        float[] pose = {1,0,0, 0,1,0, 0,0,1};
        double[] result = new double[9];
        for (int i = 1; i <= 40; i++) {
            pose[1] = i == 15 ? 0.02f : 0;
            history.add(pose, i * 20_000_000L);
            assertEquals(i >= 31, history.stationaryAxes(i * 20_000_000L, 0, 0, result));
        }
        assertFalse(history.stationaryAxes(900_000_000L, 0, 0, result));
        history.clear();
        assertFalse(history.stationaryAxes(800_000_000L, 0, 0, result));
    }

    @Test public void eclipseAndFullMoonPredictLunarAppearance() {
        double[] appearance = new double[2];
        LunarPosition.locate(1712600280000L, 32, -96, new SkyMath.Point(), appearance);
        assertTrue(appearance[1] < 0.01);
        assertEquals(0.55, toDegrees(appearance[0]), 0.025);
        LunarPosition.locate(1713916140000L, 32, -96, new SkyMath.Point(), appearance);
        assertTrue(appearance[1] > 0.99);
    }

    @Test public void actualCatalogFieldReducesPointingErrorAgainstWithheldCenter() {
        // J2000, equator at Greenwich. Project four stars around Orion plus Procyon
        // through a camera with a two-degree horizontal error. Keep center out of the fit.
        long utc = 946684800000L;
        double[][] coordinates = {{78.63447,-8.20164}, {81.282765,6.349702},
                {86.939115,-9.669605}, {88.792935,7.407063}, {114.825495,5.224993}};
        java.util.List<Catalog.Star> stars = new java.util.ArrayList<>();
        byte[] image = new byte[960 * 720];
        double c = cos(toRadians(2)), s = sin(toRadians(2));
        for (double[] star : coordinates) {
            stars.add(new Catalog.Star(stars.size() + 1,"",star[0],star[1],1,"","",""));
            double hour = toRadians(star[0] - 99.9678);
            double x = sin(hour), y = tan(toRadians(star[1])), z = cos(hour);
            int px = (int) round(480 + 800 * (c*x + s*z) / (c*z - s*x));
            int py = (int) round(360 + 800 * y / (c*z - s*x));
            int index = py * 960 + px;
            image[index] = (byte) 180;
            for (int d : new int[]{-1,1,-960,960}) image[index+d] = 90;
        }
        SkyTracking.Frame frame = new SkyTracking.Frame(1,1,utc,0,0,
                toDegrees(2*atan(0.6)),toDegrees(2*atan(0.45)),BASIS,BASIS,stars);
        List<SkyAlignment.Sighting> sightings = frame.measure(image,960,720);
        assertTrue(sightings.size() >= 4);
        SkyAlignment alignment = new SkyAlignment();
        alignment.add(sightings);
        double[] output = new double[9];
        alignment.target(1, BASIS, output);
        assertEquals(2, toDegrees(atan2(output[2],output[8])), 0.1);
        assertEquals(0, toDegrees(atan2(output[5],output[8])), 0.1);
    }
}
