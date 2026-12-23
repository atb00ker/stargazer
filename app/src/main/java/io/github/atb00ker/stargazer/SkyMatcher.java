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
    private static final double MAX_LONE_SHIFT = toRadians(8);
    private static final double LONE_MAGNITUDE = 1.6;
    private static final int TILES = 8;
    private static final int SATURATED = 245;

    static final class Match {
        final double dx, dy, roll;
        final boolean lunar;
        /** What was found, as index in the given stars or -1 for the Moon, then image x and y. */
        final double[][] seen;

        Match(double dx, double dy, double roll, boolean lunar, double[]... seen) {
            this.dx = dx;
            this.dy = dy;
            this.roll = roll;
            this.lunar = lunar;
            this.seen = seen;
        }
    }

    /** Stars contain predicted x, y and magnitude, brightest first. The Moon contains x, y and diameter. */
    static Match find(byte[] y, int width, int height, double focal,
                      double[][] stars, double[] moon, double phase) {
        if (y == null || width < 16 || height < 16 || (long) width * height > y.length
                || !Double.isFinite(focal) || focal <= 0) return null;
        SkyMatcher frame = new SkyMatcher(y, width, height, focal);
        List<Spot> spots = stars == null || stars.length == 0 ? new ArrayList<>() : frame.compactSpots();
        StarFit starFit = stars != null && stars.length >= 3 ? frame.matchStars(stars, spots) : null;
        if (moon != null && moon.length >= 3 && phase >= 0.12 && phase <= 1
                && moon[2] >= 5 && moon[2] <= min(width, height) / 5.0
                && Double.isFinite(moon[0]) && Double.isFinite(moon[1])) {
            Match lunar = frame.matchMoon(moon, phase, starFit);
            if (lunar != null) return lunar;
        }
        if (starFit != null) return frame.correction(starFit, false);
        if (frame.ambiguous) return null;
        if (moon != null && phase >= 0.12) {
            Match glare = frame.matchGlare(moon);
            if (glare != null) return glare;
        }
        return stars == null ? null : frame.matchBright(stars, spots);
    }

    private final byte[] luma;
    private final int width, height;
    private final double focal, middleX, middleY;
    private boolean ambiguous;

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
        /** Position in the given stars, or the light collected from an observed spot. */
        final int index;
        final double light;
        final boolean clear;

        Spot(double x, double y, double[] ray, int index, double light, boolean clear) {
            this.x = x;
            this.y = y;
            this.ray = ray;
            this.index = index;
            this.light = light;
            this.clear = clear;
        }
    }

    private List<Spot> compactSpots() {
        List<Spot> spots = new ArrayList<>();
        double[] grain = grain();
        for (int y = 4; y < height - 4; y++) {
            for (int x = 4; x < width - 4; x++) {
                int peak = pixel(x, y);
                if (peak < 20 || peak <= pixel(x - 1, y) || peak < pixel(x + 1, y)
                        || peak <= pixel(x, y - 1) || peak < pixel(x, y + 1)) continue;
                Spot spot = compactSpot(x, y, peak, grain[y * TILES / height * TILES + x * TILES / width]);
                if (spot != null) spots.add(spot);
            }
        }
        spots.sort((first, second) -> Double.compare(second.light, first.light));
        // In a busy picture only unmistakable stars count. If those are many too, it is not the sky.
        if (spots.size() > MAX_SPOTS) spots.removeIf(spot -> !spot.clear);
        if (spots.size() > MAX_SPOTS) spots.clear();
        return spots;
    }

    /** Sensor noise in each part of the picture. A dark phone picture is far from smooth. */
    private double[] grain() {
        double[] result = new double[TILES * TILES];
        int[] differences = new int[256];
        for (int tile = 0; tile < result.length; tile++) {
            java.util.Arrays.fill(differences, 0);
            int top = tile / TILES * height / TILES, left = tile % TILES * width / TILES, count = 0;
            for (int y = top; y < (tile / TILES + 1) * height / TILES; y += 3) {
                for (int x = left; x < (tile % TILES + 1) * width / TILES - 6; x += 3) {
                    differences[abs(pixel(x, y) - pixel(x + 6, y))]++;
                    count++;
                }
            }
            int middle = 0;
            for (int seen = differences[0]; seen <= count / 2 && middle < 255; seen += differences[middle]) middle++;
            result[tile] = middle * 1.05;  // The median difference of two samples is 0.95 standard deviations.
        }
        return result;
    }

    private Spot compactSpot(int x, int y, int peak, double grain) {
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
        if (contrast < max(11, max(6.5 * grain, 4 * sqrt(max(0, squares / 28 - background * background))))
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
        return new Spot(centerX, centerY, ray(centerX, centerY), -1, total, contrast > max(24, 8 * grain)
                && spreads(x, y, background + 0.2 * contrast));
    }

    /** A lens spreads a star over its neighbors. Broken pixels and grain stand alone. */
    private boolean spreads(int x, int y, double level) {
        int lit = 0;
        if (pixel(x - 1, y) > level) lit++;
        if (pixel(x + 1, y) > level) lit++;
        if (pixel(x, y - 1) > level) lit++;
        if (pixel(x, y + 1) > level) lit++;
        return lit >= 3;
    }

    private static final class StarFit {
        final double[] rotation;
        final int count;
        final double error;
        final double[][] seen;

        StarFit(double[] rotation, int count, double error, double[][] seen) {
            this.seen = seen;
            this.rotation = rotation;
            this.count = count;
            this.error = error;
        }

        boolean betterThan(StarFit other) {
            return count > other.count || count == other.count && error < other.error;
        }
    }

    private StarFit matchStars(double[][] stars, List<Spot> observed) {
        List<Spot> predicted = new ArrayList<>();
        for (int index = 0; index < stars.length && predicted.size() < MAX_STARS; index++) {
            double[] star = stars[index];
            if (star != null && star.length >= 3 && star[0] >= 0 && star[0] < width
                    && star[1] >= 0 && star[1] < height) {
                predicted.add(new Spot(star[0], star[1], ray(star[0], star[1]), index, 0, false));
            }
        }
        if (predicted.size() < 3) return null;
        if (observed.size() < 3 ) return null;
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
        if (fits.size() > 1 && fits.get(1).count == best.count) {
            ambiguous = true;
            return null;
        }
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
        double[][] seen = new double[predicted.size()][];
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
                seen[count] = new double[]{predicted.get(index).index, observed.get(nearest).x, observed.get(nearest).y};
                matched[count++] = index;
                error += best;
            }
        }
        // Chance triangles become common among unrelated lights. A static
        // street scene can repeat across frames, so reject weak fits here.
        int required = observed.size() > 9 ? 4 : 3;
        if (count == 3 && error > 3 * square(tolerance * 0.35)) return null;
        return count >= required && spansTriangle(predicted, matched, count, focal * 0.03)
                ? new StarFit(rotation, count, error, java.util.Arrays.copyOf(seen, count)) : null;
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

    private Match correction(StarFit fit, boolean lunar) {
        double[] rotation = fit.rotation;
        return new Match(focal * rotation[2] / rotation[8], focal * rotation[5] / rotation[8], roll(rotation), lunar,
                fit.seen);
    }

    /** One hypothesis: this bright object is that spot of light. */
    private static final class Guess {
        final double score, dx, dy;
        final List<double[]> seen = new ArrayList<>();

        Guess(double score, double dx, double dy) {
            this.score = score;
            this.dx = dx;
            this.dy = dy;
        }
    }

    /**
     * A phone often records only the one or two brightest objects, so no pattern is available. Weigh every
     * nearby pairing of a very bright object and a spot in open sky. A pairing loses when it leaves a
     * brighter object without a light or a brighter light without an object, or when it needs a large
     * shift. Two pairings of similar weight mean that the picture proves nothing.
     */
    private Match matchBright(double[][] stars, List<Spot> observed) {
        List<Spot> lights = new ArrayList<>();
        for (Spot spot : observed) if (spot.clear && openSky(spot)) lights.add(spot);
        if (lights.isEmpty()) return null;
        double faintest = 0.3 * lights.get(0).light;
        lights.removeIf(spot -> spot.light < faintest);
        if (lights.size() > 12) return null;
        double reach = focal * tan(MAX_LONE_SHIFT);
        double tolerance = focal * tan(toRadians(1.2));
        Guess best = null, second = null;
        for (int index = 0; index < stars.length && stars[index][2] <= LONE_MAGNITUDE; index++) {
            for (int light = 0; light < min(3, lights.size()); light++) {
                Guess guess = weigh(stars, index, lights, light, reach, tolerance);
                if (guess == null) continue;
                if (best == null || guess.score > best.score) {
                    if (best != null && hypot(best.dx - guess.dx, best.dy - guess.dy) > tolerance) second = best;
                    best = guess;
                } else if (hypot(best.dx - guess.dx, best.dy - guess.dy) > tolerance
                        && (second == null || guess.score > second.score)) {
                    second = guess;
                }
            }
        }
        if (best == null || best.score < -2.2 || second != null && best.score - second.score < 1.5) return null;
        return new Match(best.dx, best.dy, 0, false, best.seen.toArray(new double[0][]));
    }

    private Guess weigh(double[][] stars, int index, List<Spot> lights, int light, double reach, double tolerance) {
        Spot spot = lights.get(light);
        double dx = spot.x - stars[index][0], dy = spot.y - stars[index][1];
        double distance = hypot(dx, dy);
        if (distance > reach) return null;
        double score = -0.3 * stars[index][2] - 2 * square(distance / reach);
        List<double[]> seen = new ArrayList<>();
        seen.add(new double[]{index, spot.x, spot.y});
        boolean[] explained = new boolean[lights.size()];
        explained[light] = true;
        for (int other = 0; other < stars.length && stars[other][2] <= LONE_MAGNITUDE + 0.6; other++) {
            if (other == index) continue;
            double x = stars[other][0] + dx, y = stars[other][1] + dy;
            if (x < 8 || y < 8 || x > width - 8 || y > height - 8) continue;
            int nearest = -1;
            double separation = tolerance;
            for (int candidate = 0; candidate < lights.size(); candidate++) {
                Spot place = lights.get(candidate);
                if (explained[candidate] || hypot(place.x - x, place.y - y) >= separation) continue;
                separation = hypot(place.x - x, place.y - y);
                nearest = candidate;
            }
            if (nearest >= 0) {
                explained[nearest] = true;
                seen.add(new double[]{other, lights.get(nearest).x, lights.get(nearest).y});
                score += 3;
            } else if (stars[other][2] < stars[index][2] - 0.7) {
                score -= 2.5;
            }
        }
        for (int candidate = 0; candidate < light; candidate++) {
            if (!explained[candidate]) score -= min(4, 1 + 1.5 * log(lights.get(candidate).light / spot.light));
        }
        // A second lamp of about the same strength makes the first one doubtful.
        if (light + 1 < lights.size() && !explained[light + 1]
                && lights.get(light + 1).light > 0.6 * spot.light) score -= 1;
        Guess guess = new Guess(score, dx, dy);
        guess.seen.addAll(seen);
        return guess;
    }

    // Roofs, trees and windows change the brightness around a lamp. Open sky is even in every direction.
    private boolean openSky(Spot spot) {
        double darkest = 255, brightest = 0;
        for (int direction = 0; direction < 8; direction++) {
            double angle = direction * PI / 4;
            int centerX = (int) round(spot.x + 13 * cos(angle)), centerY = (int) round(spot.y + 13 * sin(angle));
            if (centerX < 4 || centerY < 4 || centerX >= width - 4 || centerY >= height - 4) return false;
            double sum = 0;
            for (int row = -4; row <= 4; row++) {
                for (int column = -4; column <= 4; column++) sum += pixel(centerX + column, centerY + row);
            }
            darkest = min(darkest, sum / 81);
            brightest = max(brightest, sum / 81);
        }
        return brightest < 95 && brightest - darkest < 12;
    }

    /** The Moon usually burns out into a white blot with a halo. Accept a single round one near the prediction. */
    private Match matchGlare(double[] moon) {
        if (moon.length < 3 || !(moon[2] >= 3)) return null;
        double reach = focal * tan(MAX_LONE_SHIFT);
        MoonRegion region = new MoonRegion(moon[0], moon[1], reach);
        double area = 0, x = 0, y = 0;
        int blots = 0;
        for (int index = 0; index < region.labels.length; index++) {
            if (region.labels[index] != 0 || region.value(index) < SATURATED) continue;
            double[] blot = region.blot(index);
            if (blot[2] < 0.12 * moon[2] * moon[2]) continue;
            if (blot[3] == 0 || ++blots > 1) return null;
            area = blot[2];
            x = blot[0];
            y = blot[1];
        }
        double radius = sqrt(area / PI);
        if (blots == 0 || area < 0.35 * moon[2] * moon[2] || radius > 4 * moon[2]
                || hypot(x - moon[0], y - moon[1]) > reach || !fadesAway(x, y, radius)) return null;
        return new Match(x - moon[0], y - moon[1], 0, true, new double[]{-1, x, y});
    }

    // A halo gets darker step by step on every side. A lit window or a lamp shade ends at a sharp edge.
    private boolean fadesAway(double x, double y, double radius) {
        double near = 0, far = 0;
        int count = 0;
        for (int direction = 0; direction < 16; direction++) {
            double angle = direction * PI / 8;
            int nearX = (int) round(x + (radius * 1.5 + 2) * cos(angle));
            int nearY = (int) round(y + (radius * 1.5 + 2) * sin(angle));
            int farX = (int) round(x + (radius * 4 + 12) * cos(angle));
            int farY = (int) round(y + (radius * 4 + 12) * sin(angle));
            if (min(min(nearX, nearY), min(farX, farY)) < 0 || max(nearX, farX) >= width
                    || max(nearY, farY) >= height) continue;
            if (pixel(farX, farY) > 215) return false;
            near += pixel(nearX, nearY);
            far += pixel(farX, farY);
            count++;
        }
        return count >= 6 && near - far > 25 * count;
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
        if (stars != null) return correction(stars, true);

        // Invert the small-rotation pinhole Jacobian at the Moon to report the shift at center.
        double right = (moon[0] - middleX) / focal;
        double down = (moon[1] - middleY) / focal;
        double x = best.x - moon[0], y = best.y - moon[1];
        double projection = (right * x + down * y) / (1 + right * right + down * down);
        return new Match(x - right * projection, y - down * projection, 0, true,
                new double[]{-1, best.x, best.y});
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

        /** Center and area of one connected white area, then 1 if it is round and lies inside the region. */
        double[] blot(int start) {
            labels[start] = 1;
            queue[0] = start;
            int tail = 1, west = columns, east = 0, north = rows, south = 0;
            double sumX = 0, sumY = 0;
            for (int head = 0; head < tail; head++) {
                int index = queue[head], x = index % columns, y = index / columns;
                sumX += x;
                sumY += y;
                west = min(west, x);
                east = max(east, x);
                north = min(north, y);
                south = max(south, y);
                for (int step : new int[]{-1, 1, -columns, columns}) {
                    int next = index + step;
                    if (next < 0 || next >= labels.length || abs(next % columns - x) > 1
                            || labels[next] != 0 || value(next) < SATURATED) continue;
                    labels[next] = 1;
                    queue[tail++] = next;
                }
            }
            double wide = east - west + 1, high = south - north + 1;
            boolean round = max(wide, high) < 1.6 * min(wide, high) && tail > 0.55 * wide * high
                    && west > 0 && north > 0 && east < columns - 1 && south < rows - 1;
            return new double[]{left + sumX / tail, top + sumY / tail, tail, round ? 1 : 0};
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
