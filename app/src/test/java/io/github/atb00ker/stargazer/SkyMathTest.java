package io.github.atb00ker.stargazer;

import org.junit.Test;
import java.time.Instant;
import java.util.List;

import static java.lang.Math.*;
import static org.junit.Assert.*;

public class SkyMathTest {
    private static final float[] NORTH = {1,0,0, 0,0,-1, 0,1,0};
    private final SkyMath.Projection projection = new SkyMath.Projection();
    private final double[] axes = new double[9];

    // PyEphem 4.2.1, https://rhodesmill.org/pyephem/quick.html
    // Observer pressure=0, elevation=0. FixedBody at epoch J2000.0 using
    // ephem.star(name)._ra and ._dec. No proper motion or refraction.
    @Test public void independentStarFixtures() {
        check("2026-01-01T02:30:00Z", 40, -74, 101.28715455, -16.71611569, 23.466109, 140.735256);
        check("2025-06-01T00:00:00Z", -33, 18, 186.64956585, -63.09909168, 33.174649, 212.060052);
        check("2024-12-31T23:59:00Z", 60, 15, 37.954515, 89.26410949, 60.214927, 358.820354);
        check("2020-02-29T03:00:00Z", 0, 0, 88.7929386, 7.40706274, -24.114529, 278.120440);
    }

    private void check(String date, double latitude, double longitude,
                       double ra, double dec, double altitude, double azimuth) {
        SkyMath.Point point = new SkyMath.Point();
        new SkyMath.Horizon(Instant.parse(date).toEpochMilli(), latitude, longitude)
                .locate(ra, dec, point);
        assertEquals(altitude, toDegrees(asin(point.up)), 0.03);
        assertEquals(azimuth, (360 + toDegrees(atan2(point.east, point.north))) % 360, 0.03);
    }

    @Test public void settingAcrossUtcMidnight() {
        SkyMath.Point point = new SkyMath.Point();
        long midnight = Instant.parse("2000-01-02T00:00:00Z").toEpochMilli();
        new SkyMath.Horizon(midnight - 60000, 0, 0).locate(10.95, 0, point);
        assertTrue(point.up > 0);
        new SkyMath.Horizon(midnight + 60000, 0, 0).locate(10.95, 0, point);
        assertTrue(point.up < 0);
    }

    private SkyMath.Point project(double east, double north, double up) {
        SkyMath.Point point = new SkyMath.Point();
        point.east = east;
        point.north = north;
        point.up = up;
        projection.project(point, axes);
        return point;
    }

    @Test public void centerCornerBehindAndRoll() {
        projection.configure(400, 400, 90, 90, 0);
        SkyMath.cameraAxes(NORTH, 0, 0, axes);
        SkyMath.Point center = project(0, 1, 0);
        assertTrue(center.visible);
        assertEquals(200, center.x, 0.001);
        assertEquals(200, center.y, 0.001);
        SkyMath.Point corner = project(0.999, 1, 0.999);
        assertTrue(corner.visible);
        assertEquals(399.8, corner.x, 0.001);
        assertEquals(0.2, corner.y, 0.001);
        assertFalse(project(1.01, 1, 0).visible);
        assertFalse(project(0, -1, 0).visible);
        assertFalse(project(0, 1, -0.01).visible);
        SkyMath.cameraAxes(NORTH, 0, 1, axes);
        assertEquals(300, project(0, 1, 0.5).x, 0.001);
        assertEquals(300, project(0.5, 1, 0).y, 0.001);
        SkyMath.cameraAxes(NORTH, 0, 3, axes);
        assertEquals(100, project(0, 1, 0.5).x, 0.001);
    }

    @Test public void declinationAcrossNorth() {
        projection.configure(200, 200, 90, 90, 0);
        SkyMath.cameraAxes(NORTH, 359, 0, axes);
        assertEquals(101.7455, project(0, 1, 0).x, 0.001);
        SkyMath.cameraAxes(NORTH, 1, 0, axes);
        assertEquals(98.2545, project(0, 1, 0).x, 0.001);
    }

    @Test public void rotatedCenterCropAndMissingMetadata() {
        SkyMath.cameraAxes(NORTH, 0, 0, axes);
        projection.configure(300, 600, 90, 60, 90);
        assertEquals(225, project(0.25, 1, 0).x, 0.001);
        projection.configure(300, 600, Double.NaN, 0, 90);
        assertEquals(279.9038, project(0.25, 1, 0).x, 0.001);
    }

    @Test public void clipsAtHorizonAndBothEdges() {
        SkyMath.cameraAxes(NORTH, 0, 0, axes);
        projection.configure(400, 400, 90, 90, 0);
        float[] line = new float[4];
        assertTrue(projection.clip(project(-2,1,0.5), project(2,1,0.5), line));
        assertArrayEquals(new float[]{0,100,400,100}, line, 0.001f);
        assertTrue(projection.clip(project(0,1,-1), project(0,1,0.5), line));
        assertArrayEquals(new float[]{200,200,200,100}, line, 0.001f);
        assertFalse(projection.clip(project(0,1,-1), project(1,1,-1), line));
        assertFalse(projection.clip(project(0,-1,1), project(1,-1,1), line));
    }

    @Test public void tapThresholdsAndAmbiguity() {
        SkyMath.Hits hits = new SkyMath.Hits();
        hits.add("1", true, 25);
        assertTrue(hits.choices().isEmpty());
        hits.add("2", true, 2);
        assertEquals(List.of("2"), hits.choices());
        hits.add("Ori", false, SkyMath.distance(5,5,new float[]{0,0,10,10}));
        assertEquals(List.of("2"), hits.choices());
        List<String> snapshot = hits.choices();
        hits.add("3", true, 6);
        assertEquals(List.of("2","3"), hits.choices());
        assertEquals(List.of("2"), snapshot);
        assertEquals(5, SkyMath.distance(13,14,new float[]{0,0,10,10}), 0.001);
    }

    @Test public void poseFiltersSmallChangesAndForgetsOnStop() {
        SkyMath.Pose pose = new SkyMath.Pose();
        long start = 1_000_000_000L;
        assertFalse(pose.fresh(start));
        assertTrue(pose.update(NORTH, start, 0, 0));
        assertFalse(pose.update(NORTH, start - 1, 0, 0));
        float[] noise = NORTH.clone();
        noise[3] = 0.01f;
        assertTrue(pose.update(noise, start + 20_000_000, 0, 0));
        assertEquals(0.003935, pose.axes[1], 0.00001);
        assertTrue(pose.fresh(start + 500_000_000));
        assertFalse(pose.fresh(start + 1_020_000_000));
        pose.reset();
        assertFalse(pose.fresh(start + 30_000_000));
        assertTrue(pose.update(noise, start + 40_000_000, 0, 0));
        assertEquals(0.01, pose.axes[1], 0.00001);
        float[] turn = {0,0,-1, -1,0,0, 0,1,0};
        assertTrue(pose.update(turn, start + 60_000_000, 0, 0));
        assertEquals(1, pose.axes[6], 0.00001);
    }

    @Test public void panUsesThePoseAtCaptureTimeInsteadOfTheLatestHeading() {
        SkyMath.PoseHistory history = new SkyMath.PoseHistory();
        long firstFrame = 1_000_000_000L;
        long nextFrame = firstFrame + 120_000_000L;
        history.add(NORTH, firstFrame);
        double turn = toRadians(30);
        float[] turnedEast = {(float) cos(turn), 0, (float) -sin(turn),
                (float) -sin(turn), 0, (float) -cos(turn), 0, 1, 0};
        history.add(turnedEast, nextFrame);
        projection.configure(400, 400, 90, 90, 0);

        assertTrue(history.cameraAxesAt(firstFrame + 5_000_000L, 0, 0, axes));
        assertEquals(200, project(0, 1, 0).x, 0.001);
        assertTrue(history.cameraAxesAt(nextFrame - 5_000_000L, 0, 0, axes));
        assertEquals(200 - 200 * tan(turn), project(0, 1, 0).x, 0.001);
        assertTrue(history.cameraAxesAt(nextFrame, 0, 1, axes));
        assertEquals(200 - 200 * tan(turn), project(0, 1, 0).y, 0.001);
        assertFalse(history.cameraAxesAt(firstFrame - 100_000_000L, 0, 0, axes));
        history.clear();
        assertFalse(history.cameraAxesAt(nextFrame, 0, 0, axes));
    }

    @Test public void sensorRayPointsBackAtTheTap() {
        SkyMath.cameraAxes(NORTH, 20, 0, axes);
        for (int rotation : new int[]{0, 90, 180, 270}) {
            projection.configure(400, 300, 70, 50, rotation);
            double[] ray = projection.sensorRay(235, 146, rotation);
            double[] sensor = new double[9];
            SkyAlignment.turn(axes, rotation, sensor);
            SkyMath.Point point = new SkyMath.Point();
            point.east = ray[0] * sensor[0] + ray[1] * sensor[3] + ray[2] * sensor[6];
            point.north = ray[0] * sensor[1] + ray[1] * sensor[4] + ray[2] * sensor[7];
            point.up = Math.abs(ray[0] * sensor[2] + ray[1] * sensor[5] + ray[2] * sensor[8]);
            projection.project(point, axes);
            assertEquals(235, point.x, 0.01);
        }
    }

    @Test public void splitsTheScreenAtTheHorizon() {
        SkyMath.Projection projection = new SkyMath.Projection();
        projection.configure(1000, 1000, 90, 90, 0);
        double tilt = Math.toRadians(20);
        // Facing north and looking 20 degrees up. Rows are right, down and forward in east, north and up.
        double[] axes = {1, 0, 0, 0, Math.sin(tilt), -Math.cos(tilt), 0, Math.cos(tilt), Math.sin(tilt)};
        float horizon = (float) (500 + 500 * Math.tan(tilt));
        float[] outline = new float[16];
        assertEquals(8, projection.side(axes, true, outline));
        float lowest = 0;
        for (int index = 1; index < 8; index += 2) lowest = Math.max(lowest, outline[index]);
        assertEquals(horizon, lowest, 0.01);
        assertEquals(8, projection.side(axes, false, outline));
        float[] fall = new float[3];
        projection.fall(axes, fall);
        assertEquals(500, fall[0], 0.01);
        assertEquals(horizon, fall[1], 0.01);
        assertEquals(0, fall[2], 0.01);
        double[] zenith = {1, 0, 0, 0, 1, 0, 0, 0, 1};
        assertEquals(8, projection.side(zenith, true, outline));
        assertEquals(0, projection.side(zenith, false, outline));
    }
}
