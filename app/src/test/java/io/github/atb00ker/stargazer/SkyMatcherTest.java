package io.github.atb00ker.stargazer;

import java.util.Random;
import org.junit.Test;

import static java.lang.Math.*;
import static org.junit.Assert.*;

public class SkyMatcherTest {
    private static final int WIDTH = 960;
    private static final int HEIGHT = 540;
    private static final double FOCAL = 780;
    private static final double[][] STARS = {
            {156, 145, 0.1}, {747, 152, 0.6}, {504, 409, 0.9},
            {208, 385, 1.7}, {577, 91, 2.3}, {698, 380, 2.7}
    };

    @Test public void fitsPerspectiveAndRollWithMissingStarsAndAnOutlier() {
        byte[] frame = sky();
        double yaw = 0.052, pitch = -0.024, roll = 0.046;
        placeStars(frame, yaw, pitch, roll, 4);
        spot(frame, 452, 226);
        spot(frame, 615, 276);
        SkyMatcher.Match result = match(frame, STARS, null, 0);
        assertNotNull(result);
        assertFalse(result.lunar);
        assertEquals(FOCAL * tan(yaw), result.dx, 1.4);
        assertEquals(FOCAL * tan(pitch) / cos(yaw), result.dy, 1.4);
        assertEquals(roll, result.roll, 0.003);
    }

    @Test public void acceptsThreeIndependentStars() {
        byte[] frame = sky();
        placeStars(frame, 0.025, 0.015, -0.021, 3);
        SkyMatcher.Match result = match(frame, STARS, null, 0);
        assertNotNull(result);
        assertEquals(FOCAL * tan(0.025), result.dx, 1.3);
        assertEquals(-0.021, result.roll, 0.003);
    }

    @Test public void crowdedStreetLightsNeedMoreThanACoincidentalTriangle() {
        byte[] frame = sky();
        placeStars(frame, 0.025, 0.015, -0.021, 3);
        for (int i = 0; i < 8; i++) spot(frame, 100 + 86 * i, 280 + 11 * (i % 3));
        SkyMatcher.Match cautious = match(frame, STARS, null, 0);
        assertTrue(cautious == null || abs(cautious.dx - FOCAL * tan(0.025)) < 12);
        placeStars(frame, 0.025, 0.015, -0.021, 4);
        assertNotNull(match(frame, STARS, null, 0));
    }

    @Test public void twoBrightStarsGiveAShiftWithoutInventingRoll() {
        byte[] frame = sky();
        placeStars(frame, 0.025, 0.015, -0.021, 2);
        SkyMatcher.Match result = match(frame, STARS, null, 0);
        assertEquals(2, result.seen.length);
        assertEquals(0, result.roll, 0);
    }

    @Test public void rejectsEvenlySpacedCollinearLights() {
        byte[] frame = sky();
        double[][] line = {{130, 300, 1.7}, {290, 300, 2}, {450, 300, 3}, {610, 300, 4}};
        for (double[] point : line) spot(frame, point[0] + 15, point[1]);
        assertNull(match(frame, line, null, 0));
    }

    @Test public void rejectsTwoEquallySupportedAlignments() {
        byte[] frame = sky();
        placeStars(frame, -0.04, 0.01, 0.02, 4);
        placeStars(frame, 0.04, -0.01, -0.02, 4);
        assertNull(match(frame, STARS, null, 0));
    }

    @Test public void rejectsWindowReflectionsAndHotPixelsOnPredictions() {
        byte[] frame = sky();
        for (double[] star : STARS) {
            int x = (int) star[0], y = (int) star[1];
            for (int row = y - 4; row <= y + 4; row++) {
                for (int column = x - 5; column <= x + 5; column++) set(frame, column, row, 245);
            }
        }
        assertNull(match(frame, STARS, new double[]{504, 409, 11}, 0.5));
        frame = sky();
        for (double[] star : STARS) set(frame, (int) star[0], (int) star[1], 255);
        Random noise = new Random(9);
        for (int index = 0; index < 3000; index++) frame[noise.nextInt(frame.length)] = (byte) 245;
        assertNull(match(frame, STARS, null, 0));
    }

    @Test public void resolvesCrescentGeometryAtAnUnknownOrientation() {
        byte[] frame = sky();
        disk(frame, 513, 255, 7, 0.32, 1.4, false);
        SkyMatcher.Match result = match(frame, STARS, new double[]{486, 270, 14}, 0.32);
        assertNotNull(result);
        assertTrue(result.lunar);
        assertEquals(27, result.dx, 1.6);
        assertEquals(-15, result.dy, 1.6);
        assertEquals(0, result.roll, 0);
    }

    @Test public void resolvesCrescentAtTypicalWideCameraScale() {
        byte[] frame = sky();
        disk(frame, 516.3, 256.4, 4, 0.47, 2.4, false);
        byte[] sharp = frame.clone();
        int[] kernel = {1, 2, 1};
        for (int row = 247; row <= 265; row++) {
            for (int column = 507; column <= 525; column++) {
                int sum = 0;
                for (int y = -1; y <= 1; y++) {
                    for (int x = -1; x <= 1; x++) {
                        sum += kernel[x + 1] * kernel[y + 1] * (sharp[(row + y) * WIDTH + column + x] & 255);
                    }
                }
                set(frame, column, row, sum / 16);
            }
        }
        SkyMatcher.Match result = match(frame, STARS, new double[]{480, 270, 8}, 0.47);
        assertNotNull(result);
        assertTrue(result.lunar);
        assertEquals(36, result.dx, 1.8);
        assertEquals(-14, result.dy, 1.8);
    }

    @Test public void distinguishesResolvedLunarDetailFromAnUntexturedLamp() {
        byte[] frame = sky();
        double[] prediction = {490, 260, 18};
        disk(frame, 511, 268, 9, 1, 0, false);
        assertNull(match(frame, STARS, prediction, 1));
        assertNull(match(frame, STARS, prediction, 0.6));
        disk(frame, 511, 268, 9, 1, 0, true);
        SkyMatcher.Match result = match(frame, STARS, prediction, 1);
        assertNotNull(result);
        assertTrue(result.lunar);
        assertEquals(21, result.dx, 1.0);
        assertEquals(8, result.dy, 1.0);
    }

    @Test public void allowsAnUntexturedDiskWithIndependentStarSupport() {
        byte[] frame = sky();
        placeStars(frame, 0.025, 0, 0, 4);
        disk(frame, 500, 270, 4, 1, 0, false);
        SkyMatcher.Match result = match(frame, STARS, new double[]{480, 270, 8}, 1);
        assertNotNull(result);
        assertTrue(result.lunar);
        assertEquals(FOCAL * tan(0.025), result.dx, 1.0);
    }

    @Test public void rejectsLunarGlareOversizedLightsAndAmbiguousCrescents() {
        double[] prediction = {480, 270, 16};
        byte[] frame = sky();
        for (int row = 210; row <= 305; row++) {
            for (int column = 440; column <= 520; column++) {
                double radius = hypot(column - 480, row - 270);
                set(frame, column, row, (int) max(11, 235 - 5 * radius));
            }
        }
        assertNull(match(frame, STARS, prediction, 0.5));
        frame = sky();
        disk(frame, 480, 270, 22, 0.5, 0, false);
        assertNull(match(frame, STARS, prediction, 0.5));
        frame = sky();
        disk(frame, 480, 250, 8, 0.5, 0.3, false);
        disk(frame, 480, 290, 8, 0.5, 0.3, false);
        assertNull(match(frame, STARS, prediction, 0.5));
    }

    @Test public void oneBrilliantPlanetIsEnoughAndIsNotMistakenForItsNeighbor() {
        // Jupiter stands beside Regulus and outshines it. Only one of them shows in the picture.
        double[][] stars = {{400, 250, -2.2}, {446, 262, 1.36}, {410, 395, 0.9}};
        byte[] frame = grainySky(48, 6);
        spot(frame, 478, 300, 48, 170);
        SkyMatcher.Match result = match(frame, stars, null, 0);
        assertNotNull(result);
        assertEquals(1, result.seen.length);
        assertEquals("Jupiter", 0, (int) result.seen[0][0]);
        assertEquals(78, result.dx, 1);
        assertEquals(50, result.dy, 1);
    }

    @Test public void aLoneLightNeedsABrightObjectWithinReachAndOpenSky() {
        byte[] frame = grainySky(48, 6);
        spot(frame, 478, 300, 48, 170);
        assertNull("Too faint for a phone", match(frame, new double[][]{{470, 290, 2.1}}, null, 0));
        assertNull("Too far away", match(frame, new double[][]{{700, 290, -1.4}}, null, 0));
        assertNull("Two equal candidates", match(frame, new double[][]{{440, 300, 0.4}, {520, 300, 0.5}}, null, 0));
        assertNotNull(match(frame, new double[][]{{440, 300, 0.4}}, null, 0));
        for (int y = 310; y < HEIGHT; y++) for (int x = 0; x < WIDTH; x++) set(frame, x, y, 110);
        assertNull("A lamp above a roof", match(frame, new double[][]{{440, 300, 0.4}}, null, 0));
    }

    @Test public void grainAloneIsNeverTakenForAStar() {
        for (int seed = 0; seed < 25; seed++) assertNull(match(grainySky(55, 7, seed), STARS, null, 0));
    }

    @Test public void recognizesTheMoonAsABurntOutGlowButNotTwoLamps() {
        byte[] frame = grainySky(40, 4);
        glow(frame, 530, 300);
        SkyMatcher.Match result = match(frame, new double[0][], new double[]{480, 270, 8}, 0.99);
        assertNotNull(result);
        assertTrue(result.lunar);
        assertEquals(50, result.dx, 1.5);
        assertEquals(30, result.dy, 1.5);
        assertNull("New Moon", match(frame, new double[0][], new double[]{480, 270, 8}, 0.05));
        glow(frame, 430, 260);
        assertNull(match(frame, new double[0][], new double[]{480, 270, 8}, 0.99));
    }

    @Test public void rejectsInvalidFramesAndAbsentSkyFeatures() {
        assertNull(SkyMatcher.find(new byte[15], WIDTH, HEIGHT, FOCAL, STARS, null, 0));
        assertNull(SkyMatcher.find(sky(), WIDTH, HEIGHT, Double.NaN, STARS, null, 0));
        assertNull(match(sky(), STARS, new double[]{480, 270, 8}, 0.5));
    }

    private static byte[] sky() {
        byte[] luma = new byte[WIDTH * HEIGHT];
        Random random = new Random(17);
        for (int i = 0; i < luma.length; i++) luma[i] = (byte) (9 + random.nextInt(5));
        return luma;
    }

    private static SkyMatcher.Match match(byte[] frame, double[][] stars, double[] moon, double phase) {
        return SkyMatcher.find(frame, WIDTH, HEIGHT, FOCAL, stars, moon, phase);
    }

    private static void placeStars(byte[] frame, double yaw, double pitch, double roll, int count) {
        for (int index = 0; index < count; index++) {
            double x = (STARS[index][0] - WIDTH / 2.0) / FOCAL;
            double y = (STARS[index][1] - HEIGHT / 2.0) / FOCAL;
            double right = x * cos(roll) - y * sin(roll);
            double down = x * sin(roll) + y * cos(roll);
            double forward = cos(pitch) - down * sin(pitch);
            down = down * cos(pitch) + sin(pitch);
            double depth = forward * cos(yaw) - right * sin(yaw);
            right = right * cos(yaw) + forward * sin(yaw);
            spot(frame, WIDTH / 2.0 + FOCAL * right / depth, HEIGHT / 2.0 + FOCAL * down / depth);
        }
    }

    private static byte[] grainySky(int background, double grain) { return grainySky(background, grain, 3); }

    private static byte[] grainySky(int background, double grain, int seed) {
        byte[] luma = new byte[WIDTH * HEIGHT];
        Random random = new Random(seed);
        for (int i = 0; i < luma.length; i++) {
            luma[i] = (byte) max(0, min(255, round(background + grain * random.nextGaussian())));
        }
        return luma;
    }

    private static void spot(byte[] frame, int x, int y, int background, int signal) {
        for (int row = -4; row <= 4; row++) {
            for (int column = -4; column <= 4; column++) {
                int light = (int) (signal * exp(-(row * row + column * column) / 2.5));
                if (light > 4) set(frame, x + column, y + row, min(255, background + light));
            }
        }
    }

    private static void glow(byte[] frame, int x, int y) {
        for (int row = y - 40; row <= y + 40; row++) {
            for (int column = x - 40; column <= x + 40; column++) {
                double radius = hypot(column - x, row - y);
                int light = radius < 9 ? 255 : (int) (240 - 6 * (radius - 9));
                if (light > (frame[row * WIDTH + column] & 255)) set(frame, column, row, light);
            }
        }
    }

    private static void spot(byte[] frame, double x, double y) {
        for (int row = (int) y - 3; row <= y + 3; row++) {
            for (int column = (int) x - 3; column <= x + 3; column++) {
                double radius = hypot(column - x, row - y);
                int signal = (int) round(92 * exp(-radius * radius / 1.1));
                if (signal > 2) set(frame, column, row, 11 + signal);
            }
        }
    }

    private static void disk(byte[] frame, double x, double y, double radius, double phase, double angle, boolean texture) {
        for (int row = (int) ceil(y - radius); row <= y + radius; row++) {
            for (int column = (int) ceil(x - radius); column <= x + radius; column++) {
                double side = column - x, vertical = row - y;
                double along = side * cos(angle) + vertical * sin(angle);
                double across = -side * sin(angle) + vertical * cos(angle);
                if (hypot(side, vertical) > radius + 1e-8
                        || along < (1 - 2 * phase) * sqrt(max(0, radius * radius - across * across)) - 1e-8) continue;
                boolean mare = texture && hypot(side - 0.5, vertical + 1) <= 1.6;
                set(frame, column, row, mare ? 132 : 232);
            }
        }
    }

    private static void set(byte[] frame, int x, int y, int value) {
        frame[y * WIDTH + x] = (byte) value;
    }
}
