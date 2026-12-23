package io.github.atb00ker.stargazer;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.view.View;

/** A strip of compass directions that slides past a fixed pointer, with the height above the horizon. */
final class SkyDial extends View {
    private static final String[] WINDS = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};
    private static final int REACH = 60;
    private final Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path pointer = new Path();
    private final float density = getResources().getDisplayMetrics().density;
    private final float letters = 14 * getResources().getDisplayMetrics().scaledDensity;
    private double heading, altitude;
    private final double[] spoken = new double[3];
    private boolean known;
    private String readout = "";

    SkyDial(Context context) {
        super(context);
        pen.setTextAlign(Paint.Align.CENTER);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        setContentDescription("Direction Unknown");
    }

    /** Follow the camera axes of the sky overlay. The third row points out of the lens. */
    void point(double[] axes) {
        double turned = Math.toDegrees(Math.atan2(axes[6], axes[7]));
        double raised = Math.toDegrees(Math.asin(Math.max(-1, Math.min(1, axes[8]))));
        if (known && Math.abs(turned - heading) < 0.1 && Math.abs(raised - altitude) < 0.1) return;
        heading = turned;
        altitude = raised;
        readout = describe(turned, raised);
        // Screen readers hear about real movement, not about every degree of sensor noise.
        // Straight up or down the heading alone swings wildly, so compare whole directions.
        double cosine = axes[6] * spoken[0] + axes[7] * spoken[1] + axes[8] * spoken[2];
        if (!known || cosine < Math.cos(Math.toRadians(5))) {
            System.arraycopy(axes, 6, spoken, 0, 3);
            setContentDescription("Pointing " + readout);
        }
        known = true;
        invalidate();
    }

    void clear() {
        if (!known) return;
        known = false;
        readout = "";
        setContentDescription("Direction Unknown");
        invalidate();
    }

    static String describe(double heading, double altitude) {
        long degrees = Math.floorMod(Math.round(heading), 360L);
        long height = Math.round(altitude);
        return WINDS[(int) (Math.round(degrees / 45.0) % 8)] + " " + degrees + "° · "
                + Math.abs(height) + (height < 0 ? "° down" : "° up");
    }

    @Override protected void onMeasure(int width, int height) {
        setMeasuredDimension(getDefaultSize(0, width), Math.round(letters * 2.7f + 12 * density));
    }

    @Override protected void onDraw(Canvas canvas) {
        if (!known) return;
        float middle = getWidth() / 2f, scale = middle / REACH, base = letters + 2 * density;
        pen.setStrokeWidth(density);
        pen.setTextSize(letters);
        for (int mark = (int) Math.ceil((heading - REACH) / 15) * 15; mark <= heading + REACH; mark += 15) {
            float offset = (float) (mark - heading);
            // Fade toward both ends of the strip.
            int alpha = Math.round(255 * Math.min(1, 2 - 2 * Math.abs(offset) / REACH));
            int direction = Math.floorMod(mark, 360);
            float x = middle + offset * scale;
            if (direction % 45 == 0) {
                pen.setColor(direction == 0 ? Ui.ACCENT : MainActivity.PAPER);
                pen.setTypeface(direction % 90 == 0 ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
                pen.setAlpha(alpha);
                canvas.drawText(WINDS[direction / 45], x, base - 3 * density, pen);
            } else {
                pen.setColor(MainActivity.MUTED);
                pen.setAlpha(alpha);
                canvas.drawLine(x, base - 9 * density, x, base - 4 * density, pen);
            }
        }
        pointer.rewind();
        pointer.moveTo(middle, base);
        pointer.lineTo(middle - 4 * density, base + 6 * density);
        pointer.lineTo(middle + 4 * density, base + 6 * density);
        pointer.close();
        pen.setColor(Ui.ACCENT);
        canvas.drawPath(pointer, pen);
        pen.setColor(MainActivity.PAPER);
        pen.setTypeface(Typeface.DEFAULT);
        canvas.drawText(readout, middle, base + 6 * density + letters * 1.15f, pen);
    }
}
