package io.github.atb00ker.stargazer;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;

import java.util.HashMap;
import java.util.Map;
import java.util.Random;

/** Paints everything the drawn sky shows. Only positions, sizes and the Moon's phase are facts. */
final class SkyArt {
    private static final int LONG_SIDE = 256;
    private static final int SLICES = 12;
    private static final int DUSK_STEPS = 256;
    private static final int WHITE = 0xffe9f1ff;
    /** Stars whose color is plain to the eye. */
    private static final Map<String, Integer> TINTS = new HashMap<>();

    static {
        // Betelgeuse, Antares, Aldebaran, Arcturus, Pollux, Gacrux, Mira.
        for (String warm : new String[]{"27989", "80763", "21421", "69673", "37826", "61084", "10826"}) {
            TINTS.put(warm, 0xffffc08a);
        }
        // Rigel, Spica, Vega, Sirius, Achernar, Bellatrix, Regulus.
        for (String cool : new String[]{"24436", "65474", "91262", "32349", "7588", "25336", "49669"}) {
            TINTS.put(cool, 0xffb4d0ff);
        }
        TINTS.put("Mercury", 0xffd6cfc4);
        TINTS.put("Venus", 0xfffff6d8);
        TINTS.put("Mars", 0xffff9a62);
        TINTS.put("Jupiter", 0xffffe2b8);
        TINTS.put("Saturn", 0xfff2d795);
    }

    private final float density;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Path path = new Path();
    private final RectF oval = new RectF();
    private final RectF target = new RectF();
    private final Map<Integer, Bitmap> glows = new HashMap<>();
    private final BitmapShader dusk = dusk();
    private final LinearGradient land = new LinearGradient(0, 0, 0, 1,
            0xff0d151c, 0xff05080c, Shader.TileMode.CLAMP);
    private final Matrix slope = new Matrix();

    SkyArt(float density) { this.density = density; }

    /** Fill the screen above or below the horizon, whose outline the projection gives. */
    void fill(Canvas canvas, Path area, boolean sky, float[] fall) {
        // The gradient runs along the direction in which the sky falls to the horizon.
        slope.setScale(1, sky ? fall[3] / DUSK_STEPS : fall[3]);
        slope.postTranslate(0, sky ? -fall[3] : 0);
        slope.postRotate(fall[2]);
        slope.postTranslate(fall[0], fall[1]);
        Shader shade = sky ? dusk : land;
        shade.setLocalMatrix(slope);
        paint.setShader(shade);
        paint.setAlpha(255);
        canvas.drawPath(area, paint);
        paint.setShader(null);
    }

    /** A painted strip, because a gradient of four colors on the graphics processor crashes the Android 15 emulator. */
    private static BitmapShader dusk() {
        Bitmap strip = Bitmap.createBitmap(1, DUSK_STEPS, Bitmap.Config.ARGB_8888);
        Paint light = new Paint();
        light.setShader(new LinearGradient(0, 0, 0, DUSK_STEPS,
                new int[]{0xff030611, 0xff07102a, 0xff122448, 0xff27406a}, new float[]{0, 0.45f, 0.8f, 1},
                Shader.TileMode.CLAMP));
        new Canvas(strip).drawPaint(light);
        return new BitmapShader(strip, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
    }

    void star(Canvas canvas, String id, float x, float y, double magnitude) {
        float radius = density * (float) (2.4 + 11 * Math.pow(10, -0.16 * (magnitude + 1.5)));
        glow(canvas, TINTS.getOrDefault(id, WHITE), x, y, radius);
    }

    void planet(Canvas canvas, String id, float x, float y, double magnitude) {
        int color = TINTS.get(id);
        float radius = density * (float) Math.max(2.6, Math.min(5, 4 - magnitude * 0.4));
        glow(canvas, color, x, y, radius * 2.6f);
        paint.setColor(color);
        canvas.drawCircle(x, y, radius, paint);
        if (!id.equals("Saturn")) return;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.2f * density);
        canvas.save();
        canvas.rotate(-20, x, y);
        oval.set(x - radius * 2.1f, y - radius * 0.6f, x + radius * 2.1f, y + radius * 0.6f);
        canvas.drawOval(oval, paint);
        canvas.restore();
        paint.setStyle(Paint.Style.FILL);
    }

    void sun(Canvas canvas, float x, float y) {
        glow(canvas, 0xffffdf9e, x, y, 60 * density);
        paint.setColor(0xfffff3d0);
        canvas.drawCircle(x, y, 16 * density, paint);
    }

    /**
     * A Moon large enough to show its phase.
     * @param lit the lit share of the disc
     * @param toSun where the Sun is, in degrees clockwise from the right of the screen
     * @param toNorth where celestial north is, likewise
     */
    void moon(Canvas canvas, float x, float y, double lit, float toSun, float toNorth) {
        float radius = 22 * density;
        glow(canvas, 0xffcfdcf5, x, y, radius * (float) (1.6 + 1.4 * lit));
        canvas.save();
        canvas.translate(x, y);
        paint.setColor(0xff252d3d);
        canvas.drawCircle(0, 0, radius, paint);
        canvas.save();
        canvas.rotate(toSun);
        path.rewind();
        oval.set(-radius, -radius, radius, radius);
        path.arcTo(oval, -90, 180, true);
        float bulge = radius * (float) Math.abs(1 - 2 * lit);
        oval.set(-bulge, -radius, bulge, radius);
        path.arcTo(oval, 90, lit > 0.5 ? 180 : -180);
        path.close();
        paint.setColor(0xfff1ede0);
        canvas.drawPath(path, paint);
        canvas.restore();
        // The dark plains, roughly where they are for someone facing the Moon with north up.
        canvas.rotate(toNorth + 90);
        paint.setColor(0x3a59606e);
        float[] plains = {-0.45f, -0.35f, 0.3f, -0.55f, 0.05f, 0.27f, -0.35f, 0.4f, 0.2f, 0.1f, -0.38f, 0.2f,
                0.33f, -0.15f, 0.24f, 0.58f, 0.05f, 0.2f, 0.72f, -0.3f, 0.12f, -0.15f, 0.12f, 0.16f};
        for (int index = 0; index < plains.length; index += 3) {
            canvas.drawCircle(plains[index] * radius, plains[index + 1] * radius, plains[index + 2] * radius, paint);
        }
        canvas.restore();
    }

    private void glow(Canvas canvas, int color, float x, float y, float radius) {
        Bitmap bitmap = glows.get(color);
        if (bitmap == null) {
            bitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888);
            Paint light = new Paint(Paint.ANTI_ALIAS_FLAG);
            int clear = color & 0xffffff;
            light.setShader(new RadialGradient(32, 32, 32, new int[]{0xffffffff, color, 0x50000000 | clear, clear},
                    new float[]{0, 0.22f, 0.42f, 1}, Shader.TileMode.CLAMP));
            new Canvas(bitmap).drawCircle(32, 32, 32, light);
            glows.put(color, bitmap);
        }
        paint.setColor(Color.WHITE);
        target.set(x - radius, y - radius, x + radius, y + radius);
        canvas.drawBitmap(bitmap, null, target, paint);
    }

    /** Runs on a worker, because a figure takes tens of milliseconds. */
    static Patch figure(Figures.Figure figure, long seed) {
        float across = figure.right - figure.left, tall = figure.top - figure.bottom;
        float scale = LONG_SIDE / Math.max(across, tall);
        int width = Math.max(1, Math.round(across * scale)), height = Math.max(1, Math.round(tall * scale));
        float[] body = coverage(figure, false, scale, width, height);
        float[] lines = coverage(figure, true, scale, width, height);
        float[] cloud = Figures.cloud(body, lines, width, height, seed);
        int[] pixels = new int[cloud.length];
        for (int index = 0; index < pixels.length; index++) {
            pixels[index] = Math.round(cloud[index] * 255) << 24 | 0xa9c8f2;
        }
        double[] frame = tangent(figure.ra, figure.dec);
        return new Patch(Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888),
                (right, down, position) -> locate(frame, figure.left + right * across,
                        figure.top - down * tall, position));
    }

    private static float[] coverage(Figures.Figure figure, boolean thin, float scale, int width, int height) {
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        canvas.scale(scale, -scale);
        canvas.translate(-figure.left, -figure.top);
        Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        Path outline = new Path();
        for (Figures.Shape shape : figure.shapes) {
            if (thin != (shape.kind == 'D')) continue;
            fill.setColor(shape.kind == 'C' ? Color.BLACK : Color.WHITE);
            float[] points = shape.points;
            if (shape.kind == 'P') {
                outline.rewind();
                for (int index = 0; index < points.length; index += 3) {
                    if (index == 0) outline.moveTo(points[0], points[1]);
                    else outline.lineTo(points[index], points[index + 1]);
                }
                canvas.drawPath(outline, fill);
                continue;
            }
            for (int index = 0; index < points.length; index += 3) {
                canvas.drawCircle(points[index], points[index + 1], points[index + 2], fill);
                if (index > 0) limb(canvas, points, index, outline, fill);
            }
        }
        int[] pixels = new int[width * height];
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height);
        bitmap.recycle();
        float[] result = new float[pixels.length];
        for (int index = 0; index < pixels.length; index++) result[index] = (pixels[index] & 255) / 255f;
        return result;
    }

    /** The tapered part between two circles. */
    private static void limb(Canvas canvas, float[] points, int index, Path outline, Paint fill) {
        float dx = points[index] - points[index - 3], dy = points[index + 1] - points[index - 2];
        float length = (float) Math.hypot(dx, dy);
        if (length == 0) return;
        dx /= length;
        dy /= length;
        float from = points[index - 1], to = points[index + 2];
        outline.rewind();
        outline.moveTo(points[index - 3] - dy * from, points[index - 2] + dx * from);
        outline.lineTo(points[index] - dy * to, points[index + 1] + dx * to);
        outline.lineTo(points[index] + dy * to, points[index + 1] - dx * to);
        outline.lineTo(points[index - 3] + dy * from, points[index - 2] - dx * from);
        outline.close();
        canvas.drawPath(outline, fill);
    }

    /** Center, west and north of a figure as equatorial unit vectors. */
    static double[] tangent(double ra, double dec) {
        double a = Math.toRadians(ra), d = Math.toRadians(dec);
        return new double[]{Math.cos(d) * Math.cos(a), Math.cos(d) * Math.sin(a), Math.sin(d),
                Math.sin(a), -Math.cos(a), 0,
                -Math.sin(d) * Math.cos(a), -Math.sin(d) * Math.sin(a), Math.cos(d)};
    }

    /** Walk the given degrees west and north from the center along a great circle. */
    static void locate(double[] frame, double west, double north, double[] position) {
        double distance = Math.hypot(west, north), angle = Math.toRadians(distance);
        double share = distance == 0 ? 0 : Math.sin(angle) / distance;
        double[] vector = new double[3];
        for (int axis = 0; axis < 3; axis++) {
            vector[axis] = Math.cos(angle) * frame[axis] + share * (west * frame[3 + axis] + north * frame[6 + axis]);
        }
        position[0] = Math.toDegrees(Math.atan2(vector[1], vector[0]));
        position[1] = Math.toDegrees(Math.asin(Math.max(-1, Math.min(1, vector[2]))));
    }

    /** The band in twelve pieces. Its shape is right, its texture is invented. */
    static Patch[] milkyWay() {
        Patch[] slices = new Patch[SLICES];
        int width = 128, height = 96, cells = 96, rows = 26;
        Random random = new Random(7);
        float[] coarse = lattice(random, cells / 4, rows), fine = lattice(random, cells, rows);
        for (int slice = 0; slice < SLICES; slice++) {
            int[] pixels = new int[width * height];
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    double longitude = (slice + x / (double) (width - 1)) * 360 / SLICES;
                    double latitude = 16 - 32.0 * y / (height - 1);
                    float along = (float) (longitude / 360 * cells);
                    float mist = 0.6f * Figures.between(coarse, cells / 4 + 2, along / 4, y * 5f / height)
                            + 0.4f * Figures.between(fine, cells + 2, along, y * 20f / height);
                    float light = band(longitude, latitude, mist);
                    pixels[y * width + x] = Math.round(255 * Math.min(1, light * 0.5f)) << 24 | 0xc3d2f4;
                }
            }
            int first = slice;
            slices[slice] = new Patch(Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888),
                    (across, down, position) -> galactic((first + across) * 360 / SLICES, 16 - 32 * down, position));
        }
        return slices;
    }

    private static float[] lattice(Random random, int around, int rows) {
        int stride = around + 2;
        float[] values = new float[stride * rows];
        for (int index = 0; index < values.length; index++) {
            // Repeat the first columns, so that the band closes without a seam.
            values[index] = index % stride >= around ? values[index - around] : random.nextFloat();
        }
        return values;
    }

    /** Brightest and widest toward Sagittarius, split by the dark rift up to Cygnus. */
    private static float band(double longitude, double latitude, float mist) {
        double center = Math.min(longitude, 360 - longitude);
        double spread = 4.5 + 4.5 * Math.exp(-Math.pow(center / 28, 2));
        double light = Math.exp(-Math.pow(latitude / spread, 2)) * (0.45 + 0.55 * Math.exp(-Math.pow(center / 70, 2)));
        if (longitude < 90 || longitude > 330) {
            double turned = longitude > 180 ? longitude - 360 : longitude;
            double fade = Math.min(1, (90 - turned) / 25) * Math.min(1, (turned + 30) / 20);
            light *= 1 - 0.75 * fade * Math.exp(-Math.pow((latitude - 0.03 * turned) / (1.2 + 2 * mist), 2));
        }
        double edge = Math.min(1, (16 - Math.abs(latitude)) / 4);
        return (float) (light * edge * (0.25 + 1.3 * mist));
    }

    /** Galactic to J2000.0 equatorial degrees. */
    static void galactic(double longitude, double latitude, double[] position) {
        double pole = Math.toRadians(27.12825), turn = Math.toRadians(122.93192 - longitude);
        double b = Math.toRadians(latitude);
        position[0] = (192.85948 + Math.toDegrees(Math.atan2(Math.cos(b) * Math.sin(turn),
                Math.sin(b) * Math.cos(pole) - Math.cos(b) * Math.sin(pole) * Math.cos(turn))) + 360) % 360;
        position[1] = Math.toDegrees(Math.asin(Math.sin(b) * Math.sin(pole)
                + Math.cos(b) * Math.cos(pole) * Math.cos(turn)));
    }
}
