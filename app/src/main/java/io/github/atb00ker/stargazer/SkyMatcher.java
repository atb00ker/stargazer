package io.github.atb00ker.stargazer;

import java.util.ArrayList;
import java.util.List;

import static java.lang.Math.*;

/** Matches compact features in camera luma against the sensor-predicted sky. */
final class SkyMatcher {
    private static final int MAX_STARS = 18;
    private static final int MAX_SPOTS = 40;
    private static final double MAX_SHIFT = toRadians(7);
    private static final double MAX_ROLL = toRadians(9);

    static final class Match {
        final double dx, dy, roll;
        final boolean lunar;

        Match(double dx, double dy, double roll, boolean lunar) {
            this.dx = dx;
            this.dy = dy;
            this.roll = roll;
            this.lunar = lunar;
        }
    }

    /** Stars contain predicted x, y and magnitude, brightest first. The Moon contains x, y and diameter. */
    static Match find(byte[] y, int width, int height, double focal,
                      double[][] stars, double[] moon, double phase) {
        if (y == null || width < 16 || height < 16 || (long) width * height > y.length
                || !Double.isFinite(focal) || focal <= 0) return null;
        SkyMatcher frame = new SkyMatcher(y, width, height, focal);
        StarFit starFit = stars != null && stars.length >= 3 ? frame.matchStars(stars) : null;
        if (moon != null && moon.length >= 3 && phase >= 0.12 && phase <= 1
                && moon[2] >= 5 && moon[2] <= min(width, height) / 5.0
                && Double.isFinite(moon[0]) && Double.isFinite(moon[1])) {
            Match lunar = frame.matchMoon(moon, phase, starFit);
            if (lunar != null) return lunar;
        }
        return starFit == null ? null : frame.correction(starFit.rotation, false);
    }

    private final byte[] luma;
    private final int width, height;
    private final double focal, middleX, middleY;

    private SkyMatcher(byte[] luma, int width, int height, double focal) {
        this.luma = luma;
        this.width = width;
        this.height = height;
        this.focal = focal;
        middleX = width / 2.0;
        middleY = height / 2.0;
    }

    private int pixel(int x, int y) {
        return luma[y * width + x] & 255;
    }

    private double[] ray(double x, double y) {
        return unit(new double[]{(x - middleX) / focal, (y - middleY) / focal, 1});
    }

    private static double dot(double[] a, double[] b) {
        return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
    }

    private static double[] unit(double[] a) {
        double length = sqrt(dot(a, a));
        return new double[]{a[0] / length, a[1] / length, a[2] / length};
    }

    private static double[] cross(double[] a, double[] b) {
        return new double[]{a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2],
                a[0] * b[1] - a[1] * b[0]};
    }

    private static final class Spot {
        final double x, y;
        final double[] ray;

        Spot(double x, double y, double[] ray) {
            this.x = x;
            this.y = y;
            this.ray = ray;
        }
    }

    private List<Spot> compactSpots() {
        List<Spot> spots = new ArrayList<>();
        for (int y = 4; y < height - 4; y++) {
            for (int x = 4; x < width - 4; x++) {
                int peak = pixel(x, y);
                if (peak < 20 || peak <= pixel(x - 1, y) || peak < pixel(x + 1, y)
                        || peak <= pixel(x, y - 1) || peak < pixel(x, y + 1)) continue;
                Spot spot = compactSpot(x, y, peak);
                if (spot == null) continue;
                spots.add(spot);
                if (spots.size() > MAX_SPOTS) return spots;
            }
        }
        return spots;
    }

    private Spot compactSpot(int x, int y, int peak) {
        double sum = 0, squares = 0;
        int brightestEdge = 0;
        for (int offset = -3; offset <= 3; offset++) {
            for (int side = 0; side < 4; side++) {
                int value = side < 2 ? pixel(x + offset, y + (side == 0 ? -4 : 4))
                        : pixel(x + (side == 2 ? -4 : 4), y + offset);
                sum += value;
                squares += value * value;
                brightestEdge = max(brightestEdge, value);
            }
        }
        double background = sum / 28;
        double contrast = peak - background;
        if (contrast < max(11, 4 * sqrt(max(0, squares / 28 - background * background)))
                || brightestEdge > background + 0.4 * contrast) return null;
        double total = 0, weightedX = 0, weightedY = 0, xx = 0, yy = 0, xy = 0;
        int footprint = 0;
        for (int row = -3; row <= 3; row++) {
            for (int column = -3; column <= 3; column++) {
                int value = pixel(x + column, y + row);
                double signal = value - background;
                if (value > peak || (value == peak && (row < 0 || row == 0 && column < 0))) return null;
                if (signal < max(5, 0.28 * contrast)) continue;
                footprint++;
                total += signal;
                weightedX += signal * column;
                weightedY += signal * row;
                xx += signal * column * column;
                yy += signal * row * row;
                xy += signal * column * row;
            }
        }
        if (footprint < 3 || footprint > 22 || total < contrast * 1.8) return null;
        double offsetX = weightedX / total, offsetY = weightedY / total;
        xx = xx / total - offsetX * offsetX;
        yy = yy / total - offsetY * offsetY;
        xy = xy / total - offsetX * offsetY;
        // Both axes need a footprint. Linear reflections and one-pixel defects fail here.
        if (hypot(xx - yy, 2 * xy) > 0.74 * (xx + yy)) return null;
        double centerX = x + offsetX, centerY = y + offsetY;
        return new Spot(centerX, centerY, ray(centerX, centerY));
    }

    private static final class StarFit {
        final double[] rotation;
        final int count;
        final double error;

        StarFit(double[] rotation, int count, double error) {
            this.rotation = rotation;
            this.count = count;
            this.error = error;
        }

        boolean betterThan(StarFit other) {
            return count > other.count || count == other.count && error < other.error;
        }
    }

    private StarFit matchStars(double[][] stars) {
        List<Spot> predicted = new ArrayList<>();
        for (double[] star : stars) {
            if (star != null && star.length >= 3 && star[0] >= 0 && star[0] < width
                    && star[1] >= 0 && star[1] < height) {
                predicted.add(new Spot(star[0], star[1], ray(star[0], star[1])));
                if (predicted.size() == MAX_STARS) break;
            }
        }
        if (predicted.size() < 3) return null;
        List<Spot> observed = compactSpots();
        if (observed.size() < 3 || observed.size() > MAX_SPOTS) return null;
        double tolerance = max(2.4, min(5, focal * 0.0035));
        double angularTolerance = tolerance / focal;
        double maximumCosine = cos(MAX_SHIFT + MAX_ROLL * 0.68);
        long[] near = new long[predicted.size()];
        for (int index = 0; index < predicted.size(); index++) {
            for (int spot = 0; spot < observed.size(); spot++) {
                if (dot(predicted.get(index).ray, observed.get(spot).ray) >= maximumCosine) {
                    near[index] |= 1L << spot;
                }
            }
        }
        double[][] separations = new double[observed.size()][observed.size()];
        for (int first = 0; first < observed.size(); first++) {
            for (int second = 0; second < first; second++) {
                separations[first][second] = separations[second][first] =
                        dot(observed.get(first).ray, observed.get(second).ray);
            }
        }
        List<StarFit> fits = new ArrayList<>();
        int[] matched = new int[predicted.size()];
        for (int first = 0; first < predicted.size(); first++) {
            for (int second = first + 1; second < predicted.size(); second++) {
                double[] a = predicted.get(first).ray, b = predicted.get(second).ray;
                double separation = dot(a, b);
                if (separation > cos(0.055)) continue;
                double pairTolerance = 2 * angularTolerance * sqrt(max(0, 1 - separation * separation));
                double[][] source = basis(a, b);
                for (long left = near[first]; left != 0; left &= left - 1) {
                    int leftIndex = Long.numberOfTrailingZeros(left);
                    for (long right = near[second] & ~(1L << leftIndex); right != 0; right &= right - 1) {
                        int rightIndex = Long.numberOfTrailingZeros(right);
                        if (abs(separations[leftIndex][rightIndex] - separation) > pairTolerance) continue;
                        double[][] target = basis(observed.get(leftIndex).ray, observed.get(rightIndex).ray);
                        double[] rotation = rotate(source, target);
                        if (rotation[8] < cos(MAX_SHIFT) || abs(roll(rotation)) > MAX_ROLL) continue;
                        StarFit fit = evaluate(rotation, predicted, observed, matched, tolerance);
                        if (fit != null) remember(fits, fit, angularTolerance);
                    }
                }
            }
        }
        if (fits.isEmpty()) return null;
        fits.sort((first, second) -> first.betterThan(second) ? -1 : second.betterThan(first) ? 1 : 0);
        StarFit best = fits.get(0);
        if (fits.size() > 1 && fits.get(1).count == best.count) return null;
        return best;
    }

    private static double[][] basis(double[] first, double[] second) {
        double[] center = unit(new double[]{first[0] + second[0], first[1] + second[1], first[2] + second[2]});
        double[] normal = unit(cross(first, second));
        return new double[][]{center, cross(normal, center), normal};
    }

    private static double[] rotate(double[][] source, double[][] target) {
        double[] rotation = new double[9];
        for (int row = 0; row < 3; row++) {
            for (int column = 0; column < 3; column++) {
                rotation[row * 3 + column] = target[0][row] * source[0][column]
                        + target[1][row] * source[1][column] + target[2][row] * source[2][column];
            }
        }
        return rotation;
    }

    private StarFit evaluate(double[] rotation, List<Spot> predicted, List<Spot> observed,
                             int[] matched, double tolerance) {
        long used = 0;
        int count = 0;
        double error = 0;
        for (int index = 0; index < predicted.size(); index++) {
            double[] star = predicted.get(index).ray;
            double depth = project(rotation, 6, star);
            if (depth <= 0) continue;
            double x = middleX + focal * project(rotation, 0, star) / depth;
            double y = middleY + focal * project(rotation, 3, star) / depth;
            int nearest = -1;
            double best = tolerance * tolerance;
            for (int candidate = 0; candidate < observed.size(); candidate++) {
                if ((used & (1L << candidate)) != 0) continue;
                Spot spot = observed.get(candidate);
                double distance = square(spot.x - x) + square(spot.y - y);
                if (distance < best) {
                    best = distance;
                    nearest = candidate;
                }
            }
            if (nearest >= 0) {
                used |= 1L << nearest;
                matched[count++] = index;
                error += best;
            }
        }
        // Chance triangles become common among unrelated lights. A static
        // street scene can repeat across frames, so reject weak fits here.
        int required = observed.size() > 9 ? 4 : 3;
        if (count == 3 && error > 3 * square(tolerance * 0.35)) return null;
        return count >= required && spansTriangle(predicted, matched, count, focal * 0.03)
                ? new StarFit(rotation, count, error) : null;
    }

    private static boolean spansTriangle(List<Spot> predicted, int[] matched, int count, double baseline) {
        Spot first = predicted.get(matched[0]), second = first;
        double longest = 0;
        for (int index = 1; index < count; index++) {
            Spot star = predicted.get(matched[index]);
            double distance = hypot(star.x - first.x, star.y - first.y);
            if (distance > longest) {
                longest = distance;
                second = star;
            }
        }
        if (longest < baseline * 1.7) return false;
        for (int index = 1; index < count; index++) {
            Spot star = predicted.get(matched[index]);
            double area = (star.x - first.x) * (second.y - first.y) - (star.y - first.y) * (second.x - first.x);
            if (abs(area) > longest * baseline) return true;
        }
        return false;
    }

    private static void remember(List<StarFit> fits, StarFit fit, double tolerance) {
        for (int index = 0; index < fits.size(); index++) {
            StarFit previous = fits.get(index);
            double distance = hypot(fit.rotation[2] - previous.rotation[2], fit.rotation[5] - previous.rotation[5]);
            if (distance > 2.1 * tolerance || abs(roll(fit.rotation) - roll(previous.rotation)) > 0.025) continue;
            if (fit.betterThan(previous)) fits.set(index, fit);
            return;
        }
        if (fits.size() < 12) {
            fits.add(fit);
            return;
        }
        int worst = 0;
        for (int index = 1; index < fits.size(); index++) {
            if (fits.get(worst).betterThan(fits.get(index))) worst = index;
        }
        if (fit.betterThan(fits.get(worst))) fits.set(worst, fit);
    }

    private static double project(double[] rotation, int index, double[] ray) {
        return rotation[index] * ray[0] + rotation[index + 1] * ray[1] + rotation[index + 2] * ray[2];
    }

    private static double roll(double[] rotation) {
        return atan2(rotation[3] * rotation[8] - rotation[5] * rotation[6],
                rotation[0] * rotation[8] - rotation[2] * rotation[6]);
    }

    private Match correction(double[] rotation, boolean lunar) {
        return new Match(focal * rotation[2] / rotation[8], focal * rotation[5] / rotation[8], roll(rotation), lunar);
    }

    private static double square(double value) {
        return value * value;
    }

    private Match matchMoon(double[] moon, double phase, StarFit stars) {
        double expectedX = moon[0], expectedY = moon[1];
        double radius = moon[2] / 2;
        double search = min(min(width, height) * 0.26, max(10, focal * tan(toRadians(5))));
        if (stars != null) {
            double[] reference = ray(expectedX, expectedY);
            double depth = project(stars.rotation, 6, reference);
            if (depth <= 0) return null;
            expectedX = middleX + focal * project(stars.rotation, 0, reference) / depth;
            expectedY = middleY + focal * project(stars.rotation, 3, reference) / depth;
            search = max(4, radius * 0.4);
        }
        if (expectedX < -search || expectedX >= width + search
                || expectedY < -search || expectedY >= height + search) return null;
        MoonRegion region = new MoonRegion(expectedX, expectedY, search + radius * 2.4);
        int background = region.median();
        int threshold = background + 24;
        if (background > 75) return null;
        MoonFit best = null;
        int label = 0;
        for (int index = 0; index < region.labels.length; index++) {
            if (region.labels[index] != 0 || region.value(index) < threshold) continue;
            MoonFit candidate = region.moonFit(index, ++label, background, threshold, radius, phase, stars != null);
            if (candidate == null || hypot(candidate.x - expectedX, candidate.y - expectedY) > search
                    || !darkSurroundings(candidate, background)) continue;
            if (best != null) return null;
            best = candidate;
        }
        if (best == null) return null;
        if (stars != null) return correction(stars.rotation, true);

        // Invert the small-rotation pinhole Jacobian at the Moon to report the shift at center.
        double right = (moon[0] - middleX) / focal;
        double down = (moon[1] - middleY) / focal;
        double x = best.x - moon[0], y = best.y - moon[1];
        double projection = (right * x + down * y) / (1 + right * right + down * down);
        return new Match(x - right * projection, y - down * projection, 0, true);
    }

    private static final class MoonFit {
        final double x, y, radius, overlap;

        MoonFit(double x, double y, double radius, double overlap) {
            this.x = x;
            this.y = y;
            this.radius = radius;
            this.overlap = overlap;
        }
    }

    private final class MoonRegion {
        final int left, top, columns, rows;
        final int[] labels, queue;

        MoonRegion(double x, double y, double radius) {
            left = max(0, (int) floor(x - radius));
            top = max(0, (int) floor(y - radius));
            columns = max(0, min(width, (int) ceil(x + radius)) - left);
            rows = max(0, min(height, (int) ceil(y + radius)) - top);
            labels = new int[columns * rows];
            queue = new int[labels.length];
        }

        int value(int index) {
            return pixel(left + index % columns, top + index / columns);
        }

        int median() {
            int[] histogram = new int[256];
            for (int index = 0; index < labels.length; index++) histogram[value(index)]++;
            int sum = 0;
            for (int level = 0; level < histogram.length; level++) {
                sum += histogram[level];
                if (sum > labels.length / 2) return level;
            }
            return 255;
        }

        MoonFit moonFit(int start, int label, int background, int threshold, double radius, double phase,
                        boolean hasStars) {
            labels[start] = label;
            queue[0] = start;
            int tail = 1, peak = 0;
            boolean clipped = false;
            for (int head = 0; head < tail; head++) {
                int index = queue[head], x = index % columns, y = index / columns;
                peak = max(peak, value(index));
                if (x == 0 || y == 0 || x == columns - 1 || y == rows - 1) clipped = true;
                for (int row = max(0, y - 1); row <= min(rows - 1, y + 1); row++) {
                    for (int column = max(0, x - 1); column <= min(columns - 1, x + 1); column++) {
                        int neighbor = row * columns + column;
                        if (labels[neighbor] != 0) continue;
                        if (value(neighbor) < threshold) {
                            labels[neighbor] = -1;
                            continue;
                        }
                        labels[neighbor] = label;
                        queue[tail++] = neighbor;
                    }
                }
            }
            if (clipped || peak < threshold + 18) return null;
            // Fit the brighter core where blur has softened a small disk's boundary.
            double boundary = max(threshold, background + 0.42 * (peak - background));
            double sumX = 0, sumY = 0;
            int bright = 0;
            for (int position = 0; position < tail; position++) {
                int index = queue[position];
                if (value(index) < boundary) {
                    labels[index] = -1;
                    continue;
                }
                sumX += index % columns;
                sumY += index / columns;
                bright++;
            }
            double area = PI * radius * radius * phase;
            if (bright < max(7, area * 0.56) || bright > area * 1.65) return null;
            double centroidX = sumX / bright, centroidY = sumY / bright;
            double areaRadius = sqrt(bright / (PI * phase));
            double roundOverlap = overlap(centroidX, centroidY, sqrt(bright / PI), 1, 1, 0, label, bright);
            if (phase <= 0.76 && roundOverlap > 0.86) return null;
            MoonFit best = null;
            int directions = phase >= 0.98 ? 1 : 24;
            for (int direction = 0; direction < directions; direction++) {
                double angle = 2 * PI * direction / directions;
                double cosine = cos(angle), sine = sin(angle);
                for (int scale = -1; scale <= 1; scale++) {
                    double fitRadius = areaRadius + scale * 0.45;
                    if (fitRadius < radius * 0.72 || fitRadius > radius * 1.3) continue;
                    // The illuminated portion's centroid moves toward the Sun as phase decreases.
                    double offset = 8 * (1 - phase) * fitRadius / (3 * PI);
                    double centerX = centroidX - offset * cosine;
                    double centerY = centroidY - offset * sine;
                    double score = overlap(centerX, centerY, fitRadius, phase, cosine, sine, label, bright);
                    if (best == null || score > best.overlap) {
                        best = new MoonFit(left + centerX, top + centerY, fitRadius, score);
                    }
                }
            }
            if (best == null || best.overlap < (hasStars ? 0.68 : 0.77)) return null;
            boolean phaseVisible = phase <= 0.76 && roundOverlap + 0.075 < best.overlap;
            return hasStars || phaseVisible || lunarDetail(best) ? best : null;
        }

        double overlap(double x, double y, double radius, double phase, double cosine, double sine,
                       int label, int observed) {
            if (x - radius < 0 || x + radius >= columns || y - radius < 0 || y + radius >= rows) return 0;
            int expected = 0, shared = 0;
            double radiusSquared = radius * radius;
            for (int row = (int) ceil(y - radius); row <= y + radius; row++) {
                for (int column = (int) ceil(x - radius); column <= x + radius; column++) {
                    double side = column - x, vertical = row - y;
                    if (side * side + vertical * vertical > radiusSquared) continue;
                    if (phase < 1) {
                        double along = side * cosine + vertical * sine;
                        double across = -side * sine + vertical * cosine;
                        if (along < (1 - 2 * phase) * sqrt(max(0, radiusSquared - across * across))) continue;
                    }
                    expected++;
                    if (labels[row * columns + column] == label) shared++;
                }
            }
            return (double) shared / (observed + expected - shared);
        }
    }

    private boolean darkSurroundings(MoonFit fit, int background) {
        int bright = 0;
        for (int direction = 0; direction < 24; direction++) {
            double angle = direction * PI / 12;
            for (int ring = 0; ring < 2; ring++) {
                double scale = 1.35 + ring * 0.35;
                int x = (int) round(fit.x + fit.radius * scale * cos(angle));
                int y = (int) round(fit.y + fit.radius * scale * sin(angle));
                if (x < 0 || x >= width || y < 0 || y >= height) return false;
                if (pixel(x, y) > background + 20) bright++;
            }
        }
        return bright <= 3;
    }

    private boolean lunarDetail(MoonFit fit) {
        if (fit.radius < 4.5) return false;
        int step = max(2, (int) round(fit.radius * 0.32));
        double interior = fit.radius * 0.72;
        int textured = 0;
        for (int y = (int) ceil(fit.y - interior); y <= fit.y + interior; y++) {
            for (int x = (int) ceil(fit.x - interior); x <= fit.x + interior; x++) {
                int dark = pixel(x, y);
                if (hypot(abs(x - fit.x) + step, abs(y - fit.y) + step) > fit.radius * 0.9
                        || dark > 215 || pixel(x + 1, y) > dark + 10) continue;
                int brighter = 0;
                if (pixel(x - step, y) >= dark + 21) brighter++;
                if (pixel(x + step, y) >= dark + 21) brighter++;
                if (pixel(x, y - step) >= dark + 21) brighter++;
                if (pixel(x, y + step) >= dark + 21) brighter++;
                if (brighter >= 3 && ++textured >= 2) return true;
            }
        }
        return false;
    }
}
