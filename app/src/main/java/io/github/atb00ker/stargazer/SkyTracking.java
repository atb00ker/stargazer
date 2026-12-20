package io.github.atb00ker.stargazer;

import java.util.ArrayList;
import java.util.List;

import static java.lang.Math.*;

/** Estimate an absolute world-space correction relative to the manual/sensor pose.
 * Never feed the automatic correction back into the reference star predictions. */
final class SkyTracking {
    private static final double MAX_BIAS = toRadians(6);
    private static final double AGREEMENT = toRadians(0.45);
    private final double[] candidate = new double[3], target = new double[3], current = new double[3];
    private int count;
    private long lastSample, lastLock, lastDraw;

    static final class Frame {
        final long generation, time, utc;
        final double latitude, longitude, horizontal, vertical;
        final double[] axes;
        final List<Catalog.Star> stars;

        Frame(long generation, long time, long utc, double latitude, double longitude,
                double horizontal, double vertical, int rotation, double[] screen,
                List<Catalog.Star> stars) {
            this.generation = generation;
            this.time = time;
            this.utc = utc;
            this.latitude = latitude;
            this.longitude = longitude;
            this.horizontal = horizontal;
            this.vertical = vertical;
            this.stars = stars;
            // Undo display rotation. Camera2 delivers the full, uncropped stream in sensor order.
            axes = screen.clone();
            double c = cos(toRadians(rotation)), s = sin(toRadians(rotation));
            for (int i = 0; i < 3; i++) {
                axes[i] = c * screen[i] + s * screen[i + 3];
                axes[i + 3] = -s * screen[i] + c * screen[i + 3];
            }
        }

        double[] measure(byte[] y, int width, int height) {
            SkyMath.Projection projection = new SkyMath.Projection();
            projection.configure(width, height, horizontal, vertical, 0);
            SkyMath.Horizon horizon = new SkyMath.Horizon(utc, latitude, longitude);
            SkyMath.Point point = new SkyMath.Point();
            List<double[]> predictions = new ArrayList<>();
            for (Catalog.Star star : stars) {
                horizon.locate(star.ra, star.dec, point);
                projection.project(point, axes);
                if (point.visible && point.up > 0.05) {
                    predictions.add(new double[]{point.x, point.y, star.magnitude});
                }
            }
            double focal = projection.focalPixels();
            double[] lunar = new double[2];
            LunarPosition.locate(utc, latitude, longitude, point, lunar);
            projection.project(point, axes);
            double[] moon = point.visible && point.up > 0.08 && point.up < 0.998
                    ? new double[]{point.x, point.y, focal * lunar[0] / pow(point.depth, 1.5)} : null;
            SkyMatcher.Match match = SkyMatcher.find(y, width, height, focal,
                    predictions.toArray(new double[0][]), moon, lunar[1]);
            if (match == null) return null;
            return correction(axes, focal, match.dx, match.dy, match.roll);
        }
    }

    // Right, down, forward form a right-handed camera basis. Rotate the camera
    // opposite to image motion, then express the small rotation in fixed ENU axes.
    static double[] correction(double[] axes, double focal, double dx, double dy, double roll) {
        double[] result = new double[3];
        double scale = 1 / focal;
        double radius = hypot(dx, dy);
        if (radius > 0) scale = atan2(radius, focal) / radius;
        for (int i = 0; i < 3; i++) {
            result[i] = scale * (dy * axes[i] - dx * axes[i + 3]) - roll * axes[i + 6];
        }
        return result;
    }

    void reset() {
        lastSample = lastLock = lastDraw = 0;
        count = 0;
        for (int i = 0; i < 3; i++) target[i] = current[i] = 0;
    }

    private static double length(double[] v) {
        return hypot(hypot(v[0], v[1]), v[2]);
    }

    private static double distance(double[] a, double[] b) {
        return hypot(hypot(a[0] - b[0], a[1] - b[1]), a[2] - b[2]);
    }

    // Times are monotonic milliseconds. Require independent frames and break
    // consensus immediately on ambiguity, silence or incompatible observations.
    void observe(long time, double[] bias) {
        if (time <= lastSample) return;
        if (time - lastSample > 1600) count = 0;
        lastSample = time;
        if (bias == null || !(length(bias) <= MAX_BIAS)) {
            count = 0;
            return;
        }
        if (distance(candidate, bias) > AGREEMENT) count = 0;
        count = min(count + 1, 4);
        for (int i = 0; i < 3; i++) candidate[i] += (bias[i] - candidate[i]) / count;
        if (count < 3) return;
        System.arraycopy(candidate, 0, target, 0, 3);
        lastLock = time;
    }

    boolean locked(long now) { return lastLock != 0 && now - lastLock < 5000; }

    boolean apply(long now, double[] axes, double[] output) {
        double dt = lastDraw == 0 ? 0 : min(0.1, max(0, now - lastDraw) / 1000.0);
        lastDraw = now;
        if (lastLock == 0) return false;
        boolean holding = locked(now);
        if (!holding) java.util.Arrays.fill(target, 0);
        double change = distance(target, current);
        if (change > 0) {
            double weight = min(-expm1(-dt / (holding ? 0.35 : 2)), toRadians(3) * dt / change);
            for (int i = 0; i < 3; i++) current[i] += weight * (target[i] - current[i]);
        }
        double angle = length(current);
        if (angle < 1e-6) return false;
        double c = cos(angle), s = sin(angle);
        double x = current[0] / angle, y = current[1] / angle, z = current[2] / angle;
        for (int i = 0; i < 9; i += 3) {
            double a = axes[i], b = axes[i + 1], d = axes[i + 2];
            double along = (1 - c) * (x * a + y * b + z * d);
            output[i] = c * a + s * (y * d - z * b) + x * along;
            output[i + 1] = c * b + s * (z * a - x * d) + y * along;
            output[i + 2] = c * d + s * (x * b - y * a) + z * along;
        }
        return true;
    }
}
