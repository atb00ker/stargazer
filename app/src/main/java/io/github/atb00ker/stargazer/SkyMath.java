package io.github.atb00ker.stargazer;

import static java.lang.Math.*;

/** All angular inputs are degrees. Observer longitude increases eastward. */
final class SkyMath {
    static final class Point {
        double east, north, up;
        double right, down, depth;
        float x, y;
        boolean visible;
    }

    // Meeus, Astronomical Algorithms, chapters 12 and 21. Mean equator and
    // equinox J2000.0 to date, UTC approximates UT1. No atmospheric refraction.
    static final class Horizon {
        private final double zeta, theta, sidereal, latitude;

        Horizon(long utcMillis, double latitude, double longitude) {
            double days = utcMillis / 86400000.0 - 10957.5;
            double centuries = days / 36525;
            double greenwich = 280.46061837 + 360.98564736629 * days
                    + centuries * centuries * (0.000387933 - centuries / 38710000);
            zeta = arc(centuries, 2306.2181, 0.30188, 0.017998);
            theta = arc(centuries, 2004.3109, -0.42665, -0.041833);
            double precession = arc(centuries, 2306.2181, 1.09468, 0.018203);
            sidereal = toRadians((greenwich + longitude) % 360) - precession;
            this.latitude = toRadians(latitude);
        }

        private static double arc(double time, double linear, double quadratic, double cubic) {
            return toRadians(time * (linear + time * (quadratic + time * cubic)) / 3600);
        }

        void locate(double ra, double dec, Point point) {
            double alpha = toRadians(ra) + zeta;
            double delta = toRadians(dec);
            double equatorial = cos(delta) * cos(alpha);
            double meridian = cos(theta) * equatorial - sin(theta) * sin(delta);
            double transverse = cos(delta) * sin(alpha);
            double polar = sin(theta) * equatorial + cos(theta) * sin(delta);
            double radial = cos(sidereal) * meridian + sin(sidereal) * transverse;
            point.east = cos(sidereal) * transverse - sin(sidereal) * meridian;
            point.north = cos(latitude) * polar - sin(latitude) * radial;
            point.up = sin(latitude) * polar + cos(latitude) * radial;
        }
    }

    /** Device-to-magnetic ENU matrix, corrected to true north, then display axes. */
    static void cameraAxes(float[] device, double declination, int quarterTurns, double[] axes) {
        double sine = sin(toRadians(declination));
        double cosine = cos(toRadians(declination));
        int right = quarterTurns % 2;
        int sign = quarterTurns < 2 ? 1 : -1;
        for (int row = 0; row < 3; row++) {
            int column = row == 0 ? right : row == 1 ? 1 - right : 2;
            int direction = row == 2 ? -1 : row == 0 || right == 1 ? sign : -sign;
            double east = device[column], north = device[column + 3];
            axes[row * 3] = direction * (cosine * east + sine * north);
            axes[row * 3 + 1] = direction * (cosine * north - sine * east);
            axes[row * 3 + 2] = direction * device[column + 6];
        }
    }

    /** Reject stale poses. Filter vectors rather than angles across north. */
    static final class Pose {
        static final long MAX_AGE = 1_000_000_000L;
        private final float[] filtered = new float[9];
        final double[] axes = new double[9];
        private long lastTime;

        void reset() {
            lastTime = 0;
        }

        boolean fresh(long now) {
            return lastTime > 0 && now - lastTime < MAX_AGE;
        }

        boolean update(float[] matrix, long timestamp, double declination, int quarterTurns) {
            if (timestamp <= lastTime) return false;
            float change = 0;
            for (int index = 0; index < 9; index++) {
                change = max(change, abs(matrix[index] - filtered[index]));
            }
            // A 40 ms time constant for jitter. Bypass on abrupt turns and resume.
            float weight = !fresh(timestamp) || change > 0.1f ? 1 :
                    (float) -expm1((lastTime - timestamp) / 40_000_000.0);
            for (int index = 0; index < 9; index++) {
                filtered[index] += (matrix[index] - filtered[index]) * weight;
            }
            cameraAxes(filtered, declination, quarterTurns, axes);
            lastTime = timestamp;
            return true;
        }
    }

    /** Raw sensor poses for camera frames that share the sensor's monotonic clock. */
    static final class PoseHistory {
        private static final int CAPACITY = 64;
        private static final long MAX_FRAME_OFFSET = 60_000_000L;
        private final long[] times = new long[CAPACITY];
        private final float[][] matrices = new float[CAPACITY][9];
        private int next, size;

        void clear() {
            next = size = 0;
        }

        void add(float[] matrix, long timestamp) {
            times[next] = timestamp;
            System.arraycopy(matrix, 0, matrices[next], 0, 9);
            next = (next + 1) % CAPACITY;
            size = min(size + 1, CAPACITY);
        }

        boolean stationaryAxes(long now, double declination, int quarterTurns, double[] result) {
            if (size == 0) return false;
            int latest = (next + CAPACITY - 1) % CAPACITY;
            long previous = now;
            for (int age = 0; age < size; age++) {
                int index = (latest + CAPACITY - age) % CAPACITY;
                if (previous - times[index] > MAX_FRAME_OFFSET) return false;
                previous = times[index];
                for (int i = 0; i < 9; i++) {
                    if (abs(matrices[index][i] - matrices[latest][i]) > 0.006) return false;
                }
                if (now - previous >= 300_000_000L) {
                    cameraAxes(matrices[latest], declination, quarterTurns, result);
                    return true;
                }
            }
            return false;
        }

        boolean cameraAxesAt(long frame, double declination, int quarterTurns, double[] axes) {
            int closest = -1;
            long distance = MAX_FRAME_OFFSET;
            for (int age = 0; age < size; age++) {
                int index = (next + CAPACITY - 1 - age) % CAPACITY;
                long difference = abs(times[index] - frame);
                if (difference < distance) {
                    closest = index;
                    distance = difference;
                }
                if (times[index] <= frame) break;
            }
            if (closest < 0) return false;
            cameraAxes(matrices[closest], declination, quarterTurns, axes);
            return true;
        }
    }

    /** Correct yaw about gravity, then tilt along the reference object's vertical circle. */
    static final class Alignment {
        private static final double MIN_HORIZONTAL = 0.05;
        private double yawSin, yawCos, pitchSin, pitchCos, axisEast, axisNorth;
        private boolean aligned;

        boolean set(double[] observed, Point reference) {
            double observedHorizontal = hypot(observed[0], observed[1]);
            double referenceHorizontal = hypot(reference.east, reference.north);
            if (observedHorizontal < MIN_HORIZONTAL * hypot(observedHorizontal, observed[2])
                    || referenceHorizontal < MIN_HORIZONTAL) return false;
            double azimuth = atan2(reference.east, reference.north);
            double yaw = azimuth - atan2(observed[0], observed[1]);
            double tilt = atan2(reference.up, referenceHorizontal) - atan2(observed[2], observedHorizontal);
            yawSin = sin(yaw);
            yawCos = cos(yaw);
            pitchSin = sin(tilt);
            pitchCos = cos(tilt);
            axisEast = cos(azimuth);
            axisNorth = -sin(azimuth);
            aligned = true;
            return true;
        }

        boolean applied() { return aligned; }

        void reset() { aligned = false; }

        void apply(double[] axes, double[] corrected) {
            for (int row = 0; row < 9; row += 3) {
                double east = yawCos * axes[row] + yawSin * axes[row + 1];
                double north = yawCos * axes[row + 1] - yawSin * axes[row];
                double up = axes[row + 2];
                double along = (axisEast * east + axisNorth * north) * (1 - pitchCos);
                corrected[row] = pitchCos * east + pitchSin * axisNorth * up + along * axisEast;
                corrected[row + 1] = pitchCos * north - pitchSin * axisEast * up + along * axisNorth;
                corrected[row + 2] = pitchCos * up + pitchSin * (axisEast * north - axisNorth * east);
            }
        }
    }

    static final class Projection {
        private double halfWidth, halfHeight, focal;
        private double start, end;

        // Pinhole focal length in screen pixels for a center-cropped stream.
        void configure(int width, int height, double horizontal, double vertical, int rotation) {
            halfWidth = width * 0.5;
            halfHeight = height * 0.5;
            if (!(horizontal > 0 && horizontal < 180 && vertical > 0 && vertical < 180)) {
                horizontal = 60;
                vertical = toDegrees(2 * atan(tan(toRadians(30)) * 0.75));
            }
            boolean swap = rotation % 180 != 0;
            focal = max(halfWidth / tan(toRadians(swap ? vertical : horizontal) / 2),
                    halfHeight / tan(toRadians(swap ? horizontal : vertical) / 2));
        }

        double focalPixels() { return focal; }

        void project(Point point, double[] axes) {
            point.right = dot(point, axes, 0) * focal;
            point.down = dot(point, axes, 3) * focal;
            point.depth = dot(point, axes, 6);
            point.visible = point.up >= 0 && point.depth > 1e-6
                    && abs(point.right) <= halfWidth * point.depth
                    && abs(point.down) <= halfHeight * point.depth;
            if (point.visible) {
                point.x = (float) (halfWidth + point.right / point.depth);
                point.y = (float) (halfHeight + point.down / point.depth);
            }
        }

        void directionAt(float x, float y, double[] axes, double[] direction) {
            double right = (x - halfWidth) / focal;
            double down = (y - halfHeight) / focal;
            for (int i = 0; i < 3; i++) {
                direction[i] = axes[6 + i] + right * axes[i] + down * axes[3 + i];
            }
        }

        private static double dot(Point point, double[] axes, int index) {
            return point.east * axes[index] + point.north * axes[index + 1]
                    + point.up * axes[index + 2];
        }

        // Intersect the 3D chord with the horizon and view frustum BEFORE dividing
        // by depth, including segments whose two stars are both outside the view.
        boolean clip(Point first, Point second, float[] line) {
            start = 0;
            end = 1;
            double widthA = halfWidth * first.depth, widthB = halfWidth * second.depth;
            double heightA = halfHeight * first.depth, heightB = halfHeight * second.depth;
            if (!plane(first.up, second.up)
                    || !plane(first.depth - 1e-6, second.depth - 1e-6)
                    || !plane(widthA + first.right, widthB + second.right)
                    || !plane(widthA - first.right, widthB - second.right)
                    || !plane(heightA + first.down, heightB + second.down)
                    || !plane(heightA - first.down, heightB - second.down)) return false;
            endpoint(first, second, start, line, 0);
            endpoint(first, second, end, line, 2);
            return true;
        }

        private boolean plane(double first, double second) {
            if (first < 0 && second < 0) return false;
            if (first < 0) start = max(start, first / (first - second));
            if (second < 0) end = min(end, first / (first - second));
            return start < end;
        }

        private void endpoint(Point first, Point second, double fraction, float[] line, int index) {
            double depth = first.depth + fraction * (second.depth - first.depth);
            line[index] = (float) (halfWidth +
                    (first.right + fraction * (second.right - first.right)) / depth);
            line[index + 1] = (float) (halfHeight +
                    (first.down + fraction * (second.down - first.down)) / depth);
        }
    }

    static double distance(float x, float y, float[] line) {
        double dx = line[2] - line[0], dy = line[3] - line[1];
        double lengthSquared = dx * dx + dy * dy;
        double fraction = lengthSquared == 0 ? 0 :
                ((x - line[0]) * dx + (y - line[1]) * dy) / lengthSquared;
        fraction = max(0, min(1, fraction));
        return hypot(x - line[0] - fraction * dx, y - line[1] - fraction * dy);
    }

    /** Distances in dp. Merge a pattern's line and label hits into a single option. */
    static final class Hits {
        private final java.util.Map<String, Double> scores = new java.util.LinkedHashMap<>();

        void add(String id, boolean star, double distance) {
            if (distance <= 24) scores.merge(id, distance - (star ? 10 : 0), Math::min);
        }

        java.util.List<String> choices() {
            java.util.List<String> ids = new java.util.ArrayList<>(scores.keySet());
            ids.sort(java.util.Comparator.comparingDouble(scores::get));
            if (!ids.isEmpty()) {
                double threshold = scores.get(ids.get(0)) + 6;
                ids.removeIf(id -> scores.get(id) > threshold);
            }
            return ids;
        }
    }
}
