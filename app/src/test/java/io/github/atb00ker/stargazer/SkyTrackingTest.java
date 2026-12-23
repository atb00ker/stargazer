package io.github.atb00ker.stargazer;

import org.junit.Test;
import java.util.Collections;
import static java.lang.Math.*;
import static org.junit.Assert.*;

public class SkyTrackingTest {
    private static final double[] BASIS = {1,0,0, 0,1,0, 0,0,1};

    @Test public void correctsInWorldSpaceAcrossPanAndReturnWithoutAccumulating() {
        SkyTracking tracker = new SkyTracking();
        double[] corrected = new double[9];
        double[] bias = SkyTracking.correction(BASIS, 1000, 35, 0, 0);
        for (long t = 400; t <= 4000; t += 20) {
            if (t % 400 == 0) tracker.observe(t, bias);
            boolean moved = tracker.apply(t, BASIS, corrected);
            if (t < 1200) assertFalse(moved);
            if (t == 1200) assertEquals(sin(toRadians(0.06)), corrected[2], 1e-10);
        }
        assertTrue(tracker.locked(4000));
        assertEquals(35, 1000 * corrected[2] / corrected[8], 0.1);
        double[] turned = {0,0,-1, 0,1,0, 1,0,0};
        double[] pan = new double[9];
        tracker.apply(4020, turned, pan);
        assertEquals(corrected[2], pan[8], 0.0001);
        tracker.apply(4040, BASIS, corrected);
        assertEquals(35, 1000 * corrected[2] / corrected[8], 0.1);
        for (long t = 4100; t <= 25000; t += 100) tracker.apply(t, BASIS, corrected);
        assertFalse(tracker.locked(25000));
        assertTrue(abs(corrected[2]) < 0.0001);
    }

    @Test public void rejectsOutliersStaleDuplicateAndInterruptedEvidence() {
        SkyTracking tracker = new SkyTracking();
        double[] a = {0,0.02,0};
        tracker.observe(400, a);
        tracker.observe(800, a);
        tracker.observe(800, a);
        tracker.observe(500, a);
        assertFalse(tracker.locked(800));
        tracker.observe(1200, null);
        tracker.observe(1600, a);
        tracker.observe(2000, a);
        tracker.observe(2400, new double[]{0,0.05,0});
        tracker.observe(2800, a);
        tracker.observe(3200, a);
        tracker.observe(5500, a);
        assertFalse(tracker.locked(5500));
        for (int i = 6; i <= 8; i++) tracker.observe(i * 1000, new double[]{0,0,0.16});
        assertFalse(tracker.locked(8000));
        for (int i = 9; i <= 11; i++) tracker.observe(i * 1000, a);
        assertTrue(tracker.locked(11000));
        tracker.reset();
        assertFalse(tracker.locked(11000));
        assertFalse(tracker.apply(11001, BASIS, new double[9]));
    }

    @Test public void sensorLumaAndRotatedPreviewAgree() {
        for (int rotation : new int[]{0,90,180,270}) {
            SkyTracking.Frame frame = new SkyTracking.Frame(1,1,1,0,0,60,45,
                    rotation,BASIS,Collections.emptyList());
            double[] v = SkyTracking.correction(frame.axes, 900, 12, 8, 0.01);
            double c = cos(toRadians(rotation)), s = sin(toRadians(rotation));
            assertArrayEquals(SkyTracking.correction(BASIS, 900, 12*c-8*s, 12*s+8*c, 0.01), v, 1e-10);
        }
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
            stars.add(new Catalog.Star(1,"",star[0],star[1],1,"","",""));
            double hour = toRadians(star[0] - 99.9678);
            double x = sin(hour), y = tan(toRadians(star[1])), z = cos(hour);
            int px = (int) round(480 + 800 * (c*x + s*z) / (c*z - s*x));
            int py = (int) round(360 + 800 * y / (c*z - s*x));
            int index = py * 960 + px;
            image[index] = (byte) 180;
            for (int d : new int[]{-1,1,-960,960}) image[index+d] = 90;
        }
        SkyTracking.Frame frame = new SkyTracking.Frame(1,1,utc,0,0,
                toDegrees(2*atan(0.6)),toDegrees(2*atan(0.45)),0,BASIS,stars);
        double[] bias = frame.measure(image,960,720);
        assertNotNull(bias);
        SkyTracking tracker = new SkyTracking();
        double[] output = new double[9];
        for (int t = 400; t <= 4800; t += 20) {
            if (t % 400 == 0) tracker.observe(t,bias);
            tracker.apply(t,BASIS,output);
        }
        assertEquals(2, toDegrees(atan2(output[2],output[8])), 0.1);
        assertEquals(0, toDegrees(atan2(output[5],output[8])), 0.1);
    }
}
