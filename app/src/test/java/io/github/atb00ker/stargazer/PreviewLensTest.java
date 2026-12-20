package io.github.atb00ker.stargazer;

import org.junit.Test;

import static org.junit.Assert.*;

public class PreviewLensTest {
    @Test public void activeFocalAndSensorCropScaleProjectedMotion() {
        PreviewLens lens = new PreviewLens(16.0 / 9, 6, 4.5, 4000, 3000, 3);
        assertEquals(90, lens.horizontal, 1e-6);
        assertEquals(9.0 / 16, Math.tan(Math.toRadians(lens.vertical / 2)), 1e-6);
        assertEquals(150, displacement(lens, 1200, 600, 0), 0.001);
        assertEquals(150, displacement(lens, 600, 1200, 90), 0.001);
        assertTrue(lens.update(4, 4000, 3000));
        assertEquals(200, displacement(lens, 600, 1200, 270), 0.001);
        assertTrue(lens.update(4, 2000, 1500));
        assertEquals(400, displacement(lens, 1200, 600, 180), 0.001);
    }

    private static double displacement(PreviewLens lens, int width, int height, int rotation) {
        SkyMath.Projection projection = new SkyMath.Projection();
        projection.configure(width, height, lens.horizontal, lens.vertical, rotation);
        SkyMath.Point point = new SkyMath.Point();
        point.north = 1;
        point.east = 0.25;
        projection.project(point, new double[] {1, 0, 0, 0, 0, -1, 0, 1, 0});
        assertTrue(point.visible);
        return point.x - width / 2.0;
    }

    @Test public void streamAspectCropIsAppliedOnlyOnce() {
        PreviewLens lens = new PreviewLens(16.0 / 9, 6, 4.5, 4000, 3000, 3);
        lens.update(3, 4000, 2250);
        assertEquals(90, lens.horizontal, 1e-6);
        assertFalse(lens.update(3, 4000, 2250));
        assertFalse(lens.update(Double.NaN, 0, 0));
        assertFalse(lens.update(0, 5000, 4000));
        assertEquals(90, lens.horizontal, 1e-6);
    }

    @Test public void missingMetadataUsesFallbackUntilFirstResult() {
        PreviewLens lens = new PreviewLens(4.0 / 3, 6, 4.5, 0, 0, 0);
        assertEquals(60, lens.horizontal, 1e-6);
        assertTrue(lens.update(3, 4000, 3000));
        assertEquals(90, lens.horizontal, 1e-6);
    }
}
