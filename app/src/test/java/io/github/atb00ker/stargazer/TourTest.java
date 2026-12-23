package io.github.atb00ker.stargazer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

import org.junit.Test;

public class TourTest {
    private static final long EVENING = 1767294000000L;  // 2026-01-01 19:00 UTC

    @Test public void visitsOnlyWhatIsUpAndStartsNearby() throws IOException {
        Catalog catalog = Catalog.load(Files.newBufferedReader(Paths.get("src/main/assets/stars.tsv")),
                Files.newBufferedReader(Paths.get("src/main/assets/constellations.tsv")));
        Map<String, Figures.Figure> figures = Figures.load(
                Files.newBufferedReader(Paths.get("src/main/assets/figures.tsv")));
        for (double latitude : new double[]{-60, -20, 15, 50, 80}) {
            SkyMath.Horizon horizon = new SkyMath.Horizon(EVENING, latitude, 0);
            Planets planets = new Planets();
            planets.update(EVENING);
            Tour.Sky sky = id -> {
                SkyMath.Point point = new SkyMath.Point();
                if (figures.containsKey(id)) horizon.locate(figures.get(id).ra, figures.get(id).dec, point);
                else if (id.equals(LunarPosition.NAME)) LunarPosition.locate(EVENING, latitude, 0, point);
                else if (Character.isDigit(id.charAt(0))) {
                    Catalog.Star star = catalog.starIndex.get(Integer.parseInt(id));
                    horizon.locate(star.ra, star.dec, point);
                } else for (Planets.Body body : planets.bodies) {
                    if (body.name.equals(id)) horizon.locate(body.ra, body.dec, point);
                }
                return point;
            };
            SkyMath.Point north = new SkyMath.Point();
            north.north = 1;
            List<Tour> tours = Tour.available(catalog, Arrays.asList(planets.bodies), sky, north);
            assertFalse(tours.isEmpty());
            for (Tour tour : tours) {
                assertTrue(tour.title, tour.stops.size() <= 8);
                assertEquals(tour.stops.size(), new HashSet<>(tour.stops).size());
                double first = sky.find(tour.stops.get(0)).north;
                for (String id : tour.stops) {
                    assertTrue(id, sky.find(id).up > 0.25);
                    assertTrue(first >= sky.find(id).north - 1e-9);
                }
            }
        }
    }

    @Test public void leadsAlongTheShorterWay() {
        assertEquals("Turn right and look up", Tour.directions(350, 10, 20, 40));
        assertEquals("Turn left and look down", Tour.directions(10, 60, 330, 20));
        assertEquals("Turn around", Tour.directions(0, 30, 178, 32));
        assertEquals("Look up", Tour.directions(0, 10, 90, 85));
        assertEquals("Turn right", Tour.directions(-170, 30, -140, 30));
        assertEquals("Almost there", Tour.directions(100, 30, 103, 33));
    }

    @Test public void introducesWithTheFirstParagraph() {
        assertEquals("Find three stars.", Tour.introduction("Ori", "Find three stars.\n\nMore."));
        assertEquals("Bright.", Tour.introduction("27989", "Bright."));
        assertTrue(Tour.introduction("Jupiter", "").startsWith("The largest planet"));
    }
}
