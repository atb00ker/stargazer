package io.github.atb00ker.stargazer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Map;

import org.junit.Test;

public class FiguresTest {
    private static final Path ASSETS = Paths.get("src/main/assets");

    @Test public void everyConstellationHasAFigureOverItsStars() throws IOException {
        Map<String, Figures.Figure> figures = Figures.load(Files.newBufferedReader(ASSETS.resolve("figures.tsv")));
        Catalog catalog = Catalog.load(Files.newBufferedReader(ASSETS.resolve("stars.tsv")),
                Files.newBufferedReader(ASSETS.resolve("constellations.tsv")));
        assertEquals(catalog.constellationIndex.keySet(), figures.keySet());
        double[] position = new double[2];
        for (Catalog.Constellation constellation : catalog.constellations) {
            Figures.Figure figure = figures.get(constellation.abbreviation);
            double[] frame = SkyArt.tangent(figure.ra, figure.dec);
            double reach = Math.hypot(figure.right - figure.left, figure.top - figure.bottom) / 2;
            int near = 0;
            for (Catalog.Edge edge : constellation.edges) {
                Catalog.Star star = catalog.starIndex.get(edge.first);
                SkyArt.locate(frame, (figure.left + figure.right) / 2, (figure.top + figure.bottom) / 2, position);
                if (separation(star.ra, star.dec, position[0], position[1]) <= reach) near++;
            }
            assertTrue(constellation.latin, near * 4 >= constellation.edges.size() * 3);
        }
    }

    @Test public void walksWestAndNorthFromTheCenter() {
        double[] position = new double[2];
        double[] frame = SkyArt.tangent(80, 0);
        SkyArt.locate(frame, 10, 0, position);
        assertEquals(70, position[0], 1e-9);
        SkyArt.locate(frame, 0, 10, position);
        assertEquals(80, position[0], 1e-9);
        assertEquals(10, position[1], 1e-9);
    }

    @Test public void placesTheMilkyWay() {
        double[] position = new double[2];
        SkyArt.galactic(0, 0, position);
        assertEquals(266.405, position[0], 0.01);
        assertEquals(-28.936, position[1], 0.01);
        SkyArt.galactic(90, 0, position);
        assertEquals(318.004, position[0], 0.01);
        assertEquals(48.330, position[1], 0.01);
    }

    @Test public void cloudIsDenseInsideAndClearFarAway() {
        int width = 60, height = 40;
        float[] body = new float[width * height], lines = new float[width * height];
        for (int y = 15; y < 25; y++) for (int x = 10; x < 25; x++) body[y * width + x] = 1;
        float[] cloud = Figures.cloud(body, lines, width, height, 3);
        for (float value : cloud) assertTrue(value >= 0 && value <= 1);
        assertTrue(cloud[20 * width + 17] > 0.3f);
        assertEquals(0, cloud[20 * width + 55], 1e-3);
    }

    private static double separation(double ra, double dec, double otherRa, double otherDec) {
        double a = Math.toRadians(ra - otherRa), first = Math.toRadians(dec), second = Math.toRadians(otherDec);
        return Math.toDegrees(Math.acos(Math.min(1, Math.sin(first) * Math.sin(second)
                + Math.cos(first) * Math.cos(second) * Math.cos(a))));
    }
}
