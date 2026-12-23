package io.github.atb00ker.stargazer;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static java.lang.Math.*;

/** Turn camera frames into sightings, and accept a sighting only after several frames agree. */
final class SkyTracking {
    private static final double AGREEMENT = toRadians(0.45);
    static final double SEARCH = toRadians(8);
    private List<SkyAlignment.Sighting> previous = Collections.emptyList();
    private int count;
    private long lastSample, lastLock;
    private String lastBody;

    static final class Frame {
        final long generation, time, utc;
        final double latitude, longitude, horizontal, vertical;
        /** Camera sensor axes from the phone, then with the alignment known so far. */
        final double[] raw, expected;
        final List<Catalog.Star> stars;

        Frame(long generation, long time, long utc, double latitude, double longitude,
                double horizontal, double vertical, double[] raw, double[] expected, List<Catalog.Star> stars) {
            this.generation = generation;
            this.time = time;
            this.utc = utc;
            this.latitude = latitude;
            this.longitude = longitude;
            this.horizontal = horizontal;
            this.vertical = vertical;
            this.raw = raw;
            this.expected = expected;
            this.stars = stars;
        }

        List<SkyAlignment.Sighting> measure(byte[] y, int width, int height) {
            SkyMath.Projection projection = new SkyMath.Projection();
            projection.configure(width, height, horizontal, vertical, 0);
            double focal = projection.focalPixels();
            SkyMath.Horizon horizon = new SkyMath.Horizon(utc, latitude, longitude);
            SkyMath.Point point = new SkyMath.Point();
            List<Target> targets = new ArrayList<>();
            // An object just outside the predicted view may be inside the real one.
            double margin = focal * tan(SEARCH);
            Planets planets = new Planets();
            planets.update(utc);
            for (Planets.Body planet : planets.bodies) {
                horizon.locate(planet.ra, planet.dec, point);
                add(targets, planet.name, planet.magnitude, point, projection, width, height, margin);
            }
            for (Catalog.Star star : stars) {
                horizon.locate(star.ra, star.dec, point);
                add(targets, Integer.toString(star.hip), star.magnitude, point, projection, width, height, margin);
            }
            targets.sort((first, second) -> Double.compare(first.image[2], second.image[2]));
            double[][] images = new double[targets.size()][];
            for (int index = 0; index < images.length; index++) images[index] = targets.get(index).image;
            double[] lunar = new double[2], moon = null;
            LunarPosition.locate(utc, latitude, longitude, point, lunar);
            projection.project(point, expected);
            double[] lunarTruth = {point.east, point.north, point.up};
            if (point.up > 0.08 && point.up < 0.998 && near(point, width, height, margin)) {
                moon = new double[]{width / 2.0 + point.right / point.depth, height / 2.0 + point.down / point.depth,
                        focal * lunar[0] / pow(point.depth, 1.5)};
            }
            SkyMatcher.Match match = SkyMatcher.find(y, width, height, focal, images, moon, lunar[1]);
            if (match == null) return Collections.emptyList();
            List<SkyAlignment.Sighting> result = new ArrayList<>();
            for (double[] seen : match.seen) {
                int index = (int) seen[0];
                double x = (seen[1] - width / 2.0) / focal, down = (seen[2] - height / 2.0) / focal;
                double length = sqrt(x * x + down * down + 1);
                result.add(new SkyAlignment.Sighting(index < 0 ? LunarPosition.NAME : targets.get(index).body, time, false,
                        raw, new double[]{x / length, down / length, 1 / length},
                        index < 0 ? lunarTruth : targets.get(index).truth));
            }
            return result;
        }

        private void add(List<Target> targets, String body, double magnitude, SkyMath.Point point,
                         SkyMath.Projection projection, int width, int height, double margin) {
            if (point.up <= 0.05) return;
            projection.project(point, expected);
            if (!near(point, width, height, margin)) return;
            targets.add(new Target(body, new double[]{point.east, point.north, point.up},
                    new double[]{width / 2.0 + point.right / point.depth,
                            height / 2.0 + point.down / point.depth, magnitude}));
        }

        private static boolean near(SkyMath.Point point, int width, int height, double margin) {
            return point.depth > 0.2 && abs(point.right / point.depth) < width / 2.0 + margin
                    && abs(point.down / point.depth) < height / 2.0 + margin;
        }
    }

    private static final class Target {
        final String body;
        final double[] truth, image;

        Target(String body, double[] truth, double[] image) {
            this.body = body;
            this.truth = truth;
            this.image = image;
        }
    }

    void reset() {
        lastSample = lastLock = 0;
        count = 0;
        previous = Collections.emptyList();
    }

    /** Times are monotonic milliseconds. Returns sightings once enough separate frames agree. */
    List<SkyAlignment.Sighting> observe(long time, List<SkyAlignment.Sighting> seen) {
        if (time <= lastSample) return Collections.emptyList();
        boolean recent = time - lastSample <= 1600;
        lastSample = time;
        if (seen.isEmpty()) {
            // One noisy frame may hide a star. A second one in a row starts over.
            if (count > 0) count--;
            else previous = Collections.emptyList();
            return seen;
        }
        count = recent && agree(previous, seen) ? count + 1 : 1;
        previous = seen;
        // A lone light carries less proof than a pattern, so watch it for longer.
        if (count < (seen.size() > 1 ? 3 : 5)) return Collections.emptyList();
        lastLock = time;
        lastBody = seen.get(0).body;
        return seen;
    }

    private static boolean agree(List<SkyAlignment.Sighting> before, List<SkyAlignment.Sighting> after) {
        for (SkyAlignment.Sighting first : before) {
            for (SkyAlignment.Sighting second : after) {
                if (!first.body.equals(second.body)) continue;
                double[] a = direction(first), b = direction(second);
                return hypot(hypot(a[0] - b[0], a[1] - b[1]), a[2] - b[2]) < AGREEMENT;
            }
        }
        return false;
    }

    private static double[] direction(SkyAlignment.Sighting sighting) {
        double[] result = new double[3];
        for (int column = 0; column < 3; column++) {
            result[column] = sighting.ray[0] * sighting.axes[column] + sighting.ray[1] * sighting.axes[3 + column]
                    + sighting.ray[2] * sighting.axes[6 + column];
        }
        return result;
    }

    boolean locked(long now) { return lastLock != 0 && now - lastLock < 5000; }

    /** The object that last confirmed the alignment, or null. */
    String lastBody() { return lastLock == 0 ? null : lastBody; }
}
