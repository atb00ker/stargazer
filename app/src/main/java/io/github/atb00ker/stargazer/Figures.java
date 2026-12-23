package io.github.atb00ker.stargazer;

import android.content.res.AssetManager;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/** The bundled drawings of what each constellation stands for. docs/figures.md describes the table. */
final class Figures {
    static final class Shape {
        /** L tapered limb, P smooth outline, D thin line, C hole. */
        final char kind;
        /** Degrees right (west), degrees up (north) and radius for every point. */
        final float[] points;

        Shape(char kind, float[] points) {
            this.kind = kind;
            this.points = points;
        }
    }

    static final class Figure {
        final double ra, dec;
        final List<Shape> shapes = new ArrayList<>();
        /** Edges of the drawing around its center, in degrees. */
        float left = Float.MAX_VALUE, bottom = Float.MAX_VALUE, right = -Float.MAX_VALUE, top = -Float.MAX_VALUE;

        Figure(double ra, double dec) {
            this.ra = ra;
            this.dec = dec;
        }

        private void add(Shape shape) {
            shapes.add(shape);
            for (int index = 0; index < shape.points.length; index += 3) {
                float x = shape.points[index], y = shape.points[index + 1], radius = shape.points[index + 2];
                left = Math.min(left, x - radius);
                right = Math.max(right, x + radius);
                bottom = Math.min(bottom, y - radius);
                top = Math.max(top, y + radius);
            }
        }

        private void pad() {
            float margin = 0.08f * Math.max(right - left, top - bottom);
            left -= margin;
            right += margin;
            bottom -= margin;
            top += margin;
        }
    }

    private Figures() { }

    static Map<String, Figure> load(AssetManager assets) throws IOException {
        return load(new BufferedReader(new InputStreamReader(assets.open("figures.tsv"), StandardCharsets.UTF_8)));
    }

    static Map<String, Figure> load(BufferedReader source) throws IOException {
        Map<String, Figure> figures = new HashMap<>();
        try (BufferedReader reader = source) {
            for (String row; (row = reader.readLine()) != null;) {
                String[] value = row.split("\t");
                Figure figure = new Figure(Double.parseDouble(value[1]), Double.parseDouble(value[2]));
                for (String shape : value[3].split(";")) figure.add(parse(shape));
                figure.pad();
                figures.put(value[0], figure);
            }
        }
        return figures;
    }

    private static Shape parse(String text) {
        String[] words = text.split(" ");
        char kind = Character.isLetter(words[0].charAt(0)) ? words[0].charAt(0) : 'L';
        int first = kind == 'L' ? 0 : kind == 'D' ? 2 : 1;
        float width = kind == 'D' ? Float.parseFloat(words[1]) * 0.6f : 0;
        float[] points = new float[3 * (words.length - first)];
        for (int index = first; index < words.length; index++) {
            String[] numbers = words[index].split(",");
            int target = 3 * (index - first);
            points[target] = Float.parseFloat(numbers[0]);
            points[target + 1] = Float.parseFloat(numbers[1]);
            points[target + 2] = numbers.length > 2 ? Float.parseFloat(numbers[2]) : width;
        }
        return new Shape(kind, kind == 'P' ? smooth(points) : points);
    }

    /** A closed Catmull-Rom curve through the points. */
    private static float[] smooth(float[] points) {
        int count = points.length / 3, steps = 8;
        float[] curve = new float[points.length * steps];
        for (int index = 0; index < count; index++) {
            for (int step = 0; step < steps; step++) {
                float t = step / (float) steps;
                for (int axis = 0; axis < 2; axis++) {
                    float before = points[(index + count - 1) % count * 3 + axis], from = points[index * 3 + axis];
                    float to = points[(index + 1) % count * 3 + axis], after = points[(index + 2) % count * 3 + axis];
                    curve[(index * steps + step) * 3 + axis] = 0.5f * (2 * from + (to - before) * t
                            + (2 * before - 5 * from + 4 * to - after) * t * t
                            + (3 * from - before - 3 * to + after) * t * t * t);
                }
            }
        }
        return curve;
    }

    /**
     * Turn hard coverage of the body and its thin lines, 0 to 1, into a cloud: uneven inside,
     * a brighter rim and a soft glow around it.
     */
    static float[] cloud(float[] body, float[] lines, int width, int height, long seed) {
        int size = Math.max(width, height);
        float[] near = blur(body, width, height, size * 0.005f), wide = blur(body, width, height, size * 0.016f);
        float[] glow = blur(body, width, height, size * 0.02f), thin = blur(lines, width, height, size * 0.003f);
        float[] mist = mist(width, height, seed);
        float[] result = new float[body.length];
        for (int index = 0; index < result.length; index++) {
            float value = near[index] * (0.25f + 0.45f * mist[index]) + 0.18f * glow[index]
                    + 0.9f * Math.max(0, near[index] - wide[index]) + thin[index] * (0.5f - 0.15f * near[index]);
            result[index] = Math.max(0, Math.min(1, value));
        }
        return result;
    }

    private static float[] mist(int width, int height, long seed) {
        Random random = new Random(seed);
        int size = Math.max(width, height);
        float[] result = new float[width * height];
        float[] strengths = {0.5f, 0.3f, 0.2f};
        for (int octave = 0; octave < 3; octave++) {
            int cells = 4 << octave, stride = cells + 2;
            float[] lattice = new float[stride * stride];
            for (int index = 0; index < lattice.length; index++) lattice[index] = random.nextFloat();
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    result[y * width + x] += strengths[octave]
                            * between(lattice, stride, x * cells / (float) size, y * cells / (float) size);
                }
            }
        }
        return result;
    }

    /** Smoothly read a square lattice of random values. */
    static float between(float[] lattice, int stride, float x, float y) {
        int column = (int) x, row = (int) y;
        float right = x - column, down = y - row;
        right *= right * (3 - 2 * right);
        down *= down * (3 - 2 * down);
        int corner = row * stride + column;
        float upper = lattice[corner] + (lattice[corner + 1] - lattice[corner]) * right;
        float lower = lattice[corner + stride] + (lattice[corner + stride + 1] - lattice[corner + stride]) * right;
        return upper + (lower - upper) * down;
    }

    /** Three box passes, which come close to a Gaussian. */
    private static float[] blur(float[] source, int width, int height, float sigma) {
        int radius = Math.max(1, Math.round(sigma));
        float[] current = source, spare = new float[source.length];
        for (int pass = 0; pass < 3; pass++) {
            float[] across = pass == 0 ? new float[source.length] : spare;
            box(current, across, width, height, 1, width, radius);
            float[] target = pass == 0 ? spare : current;
            box(across, target, height, width, width, 1, radius);
            spare = across;
            current = target;
        }
        return current;
    }

    private static void box(float[] source, float[] target, int length, int rows, int step, int next, int radius) {
        float share = 1f / (2 * radius + 1);
        for (int row = 0; row < rows; row++) {
            int start = row * next;
            float sum = 0;
            for (int index = 0; index < Math.min(radius, length); index++) sum += source[start + index * step];
            for (int index = 0; index < length; index++) {
                if (index + radius < length) sum += source[start + (index + radius) * step];
                target[start + index * step] = sum * share;
                if (index >= radius) sum -= source[start + (index - radius) * step];
            }
        }
    }
}
