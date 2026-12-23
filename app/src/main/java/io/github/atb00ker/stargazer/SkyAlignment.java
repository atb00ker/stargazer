package io.github.atb00ker.stargazer;

import java.util.ArrayList;
import java.util.List;

import static java.lang.Math.*;

/** What the phone's own sensors get wrong, learned from objects seen in the camera.
 *
 * <p>Two different things are off. The compass turns the whole sky about the vertical, by an amount
 * that changes with the direction faced. The lens and gravity sensor differ by a small tilt that
 * stays with the phone. Correcting that tilt in sky coordinates would align one object
 * and push the opposite side of the sky twice as far away, so each part has its own term here. */
final class SkyAlignment {
    /** One recognized object. Axes and ray belong to the camera sensor, before any correction. */
    static final class Sighting {
        final String body;
        final long time;
        final boolean manual;
        final double[] axes, ray, truth;

        Sighting(String body, long time, boolean manual, double[] axes, double[] ray, double[] truth) {
            this.body = body;
            this.time = time;
            this.manual = manual;
            this.axes = axes;
            this.ray = ray;
            this.truth = truth;
        }
    }

    private static final int YAW = 0, PITCH = 1, TURN = 2, ROLL = 3, TERMS = 4;
    // One standard deviation, in radians, of each term before anything has been seen.
    private static final double[] EXPECTED = {toRadians(12), toRadians(3), toRadians(1), toRadians(1)};
    private static final int CAPACITY = 16;
    private static final long LIFETIME = 600_000;
    private final List<Sighting> sightings = new ArrayList<>();
    private final double[] solution = new double[TERMS], current = new double[TERMS];
    private long lastDraw;

    boolean applied() { return !sightings.isEmpty(); }

    void reset() {
        sightings.clear();
        java.util.Arrays.fill(current, 0);
        lastDraw = 0;
    }

    void forgetAutomatic() {
        sightings.removeIf(sighting -> !sighting.manual);
    }

    /** A tap by the observer outranks everything seen before it. */
    void align(Sighting sighting) {
        reset();
        sightings.add(sighting);
        solve(sighting.axes, sighting.time);
        System.arraycopy(solution, 0, current, 0, TERMS);
    }

    void add(List<Sighting> seen) {
        for (Sighting sighting : seen) {
            sightings.removeIf(old -> !old.manual
                    && (old.body.equals(sighting.body) || conflicts(old, sighting)));
            sightings.add(sighting);
        }
        while (sightings.size() > CAPACITY) {
            int oldest = 0;
            while (sightings.get(oldest).manual) oldest++;
            sightings.remove(oldest);
        }
    }

    // Two objects in the same part of the sky share one error. When they disagree, trust the new one.
    private static boolean conflicts(Sighting old, Sighting recent) {
        if (dot(old.truth, 0, recent.truth) < cos(toRadians(20))) return false;
        double[] before = errors(old, new double[TERMS]), after = errors(recent, new double[TERMS]);
        return hypot(before[0] - after[0], before[1] - after[1]) > toRadians(2.5);
    }

    /** Correct camera sensor axes. Movement is eased so that the overlay never jumps. */
    boolean apply(long now, double[] axes, double[] corrected) {
        sightings.removeIf(sighting -> !sighting.manual && now - sighting.time > LIFETIME);
        double seconds = lastDraw == 0 ? 0 : min(0.1, max(0, now - lastDraw) / 1000.0);
        lastDraw = now;
        solve(axes, now);
        double change = 0;
        for (int term = 0; term < TERMS; term++) change += square(solution[term] - current[term]);
        change = sqrt(change);
        if (change > 0) {
            double weight = min(-expm1(-seconds / 0.35), toRadians(4) * seconds / change);
            for (int term = 0; term < TERMS; term++) current[term] += weight * (solution[term] - current[term]);
        }
        correct(axes, current, corrected);
        return abs(current[YAW]) + abs(current[PITCH]) + abs(current[TURN]) + abs(current[ROLL]) > 1e-6;
    }

    /** The full correction for this pose, without easing. Used to predict where to look next. */
    void target(long now, double[] axes, double[] corrected) {
        solve(axes, now);
        correct(axes, solution, corrected);
    }

    private static void correct(double[] axes, double[] terms, double[] result) {
        double sine = sin(terms[YAW]), cosine = cos(terms[YAW]);
        double[] turned = new double[9];
        for (int row = 0; row < 9; row += 3) {
            turned[row] = cosine * axes[row] + sine * axes[row + 1];
            turned[row + 1] = cosine * axes[row + 1] - sine * axes[row];
            turned[row + 2] = axes[row + 2];
        }
        rotate(turned, 3, 6, terms[PITCH]);
        rotate(turned, 6, 0, terms[TURN]);
        rotate(turned, 0, 3, terms[ROLL]);
        System.arraycopy(turned, 0, result, 0, 9);
    }

    private static void rotate(double[] axes, int first, int second, double angle) {
        double sine = sin(angle), cosine = cos(angle);
        for (int column = 0; column < 3; column++) {
            double a = axes[first + column], b = axes[second + column];
            axes[first + column] = cosine * a - sine * b;
            axes[second + column] = sine * a + cosine * b;
        }
    }

    // Weighted least squares over the four small angles, pulled toward no correction.
    private void solve(double[] view, long now) {
        java.util.Arrays.fill(solution, 0);
        if (sightings.isEmpty()) return;
        for (int pass = 0; pass < 3; pass++) {
            double[][] normal = new double[TERMS][TERMS + 1];
            for (int term = 0; term < TERMS; term++) {
                double weight = 1 / square(EXPECTED[term]);
                normal[term][term] = weight;
                normal[term][TERMS] = -weight * solution[term];
            }
            for (Sighting sighting : sightings) accumulate(normal, sighting, view, now);
            double[] step = eliminate(normal);
            for (int term = 0; term < TERMS; term++) solution[term] += step[term];
        }
    }

    private void accumulate(double[][] normal, Sighting sighting, double[] view, long now) {
        double base = toRadians(sighting.manual ? 0.4 : 0.15);
        double age = toRadians(min(4, 0.02 * max(0, now - sighting.time) / 1000.0));
        // The compass error changes as the phone turns, so evidence counts most in the pose that gave it.
        double alike = 0;
        for (int index = 0; index < 9; index++) alike += view[index] * sighting.axes[index];
        double apart = acos(max(-1, min(1, (alike - 1) / 2)));
        double side = hypot(age, 0.09 * apart) * hypot(sighting.truth[0], sighting.truth[1]);
        double height = hypot(age / 4, 0.01 * apart);
        double[] weights = {1 / (square(base) + square(height)), 1 / (square(base) + square(side))};
        double[] start = errors(sighting, solution);
        double[][] slopes = new double[TERMS][];
        for (int term = 0; term < TERMS; term++) {
            double[] nudged = solution.clone();
            nudged[term] += 1e-5;
            slopes[term] = errors(sighting, nudged);
            for (int axis = 0; axis < 2; axis++) slopes[term][axis] = (slopes[term][axis] - start[axis]) / 1e-5;
        }
        for (int axis = 0; axis < 2; axis++) {
            for (int row = 0; row < TERMS; row++) {
                double weighted = slopes[row][axis] * weights[axis];
                for (int column = 0; column < TERMS; column++) normal[row][column] += weighted * slopes[column][axis];
                normal[row][TERMS] -= weighted * start[axis];
            }
        }
    }

    /** Height error, then sideways error on the sky, of a sighting under a correction. */
    private static double[] errors(Sighting sighting, double[] terms) {
        double[] axes = new double[9];
        correct(sighting.axes, terms, axes);
        double[] ray = sighting.ray, truth = sighting.truth, seen = new double[3];
        for (int column = 0; column < 3; column++) {
            seen[column] = ray[0] * axes[column] + ray[1] * axes[3 + column] + ray[2] * axes[6 + column];
        }
        double level = hypot(truth[0], truth[1]);
        double sideways = IEEEremainder(atan2(seen[0], seen[1]) - atan2(truth[0], truth[1]), 2 * PI);
        return new double[]{atan2(seen[2], hypot(seen[0], seen[1])) - atan2(truth[2], level), sideways * level};
    }

    private static double[] eliminate(double[][] rows) {
        for (int pivot = 0; pivot < TERMS; pivot++) {
            for (int row = pivot + 1; row < TERMS; row++) {
                double factor = rows[row][pivot] / rows[pivot][pivot];
                for (int column = pivot; column <= TERMS; column++) rows[row][column] -= factor * rows[pivot][column];
            }
        }
        double[] result = new double[TERMS];
        for (int row = TERMS - 1; row >= 0; row--) {
            double value = rows[row][TERMS];
            for (int column = row + 1; column < TERMS; column++) value -= rows[row][column] * result[column];
            result[row] = value / rows[row][row];
        }
        return result;
    }

    static double dot(double[] a, int offset, double[] b) {
        return a[offset] * b[0] + a[offset + 1] * b[1] + a[offset + 2] * b[2];
    }

    private static double square(double value) { return value * value; }

    /** Turn display axes into sensor axes. A negative angle turns them back. */
    static void turn(double[] axes, int degrees, double[] result) {
        double cosine = cos(toRadians(degrees)), sine = sin(toRadians(degrees));
        for (int column = 0; column < 3; column++) {
            double right = axes[column], down = axes[column + 3];
            result[column] = cosine * right + sine * down;
            result[column + 3] = -sine * right + cosine * down;
            result[column + 6] = axes[column + 6];
        }
    }
}
