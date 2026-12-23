package io.github.atb00ker.stargazer;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;

/** A picture that is stretched over part of the sky and follows it through the projection. */
final class Patch {
    interface Place {
        /** Right ascension and declination in degrees, for a fraction across and down the picture. */
        void at(double across, double down, double[] position);
    }

    private static final int CELLS = 8;
    private final Bitmap picture;
    private final double[] places = new double[2 * (CELLS + 1) * (CELLS + 1)];
    private final SkyMath.Point[] points = new SkyMath.Point[places.length / 2];
    private final float[] corners = new float[places.length];
    private long located;

    Patch(Bitmap picture, Place place) {
        this.picture = picture;
        double[] position = new double[2];
        for (int index = 0; index < points.length; index++) {
            place.at(index % (CELLS + 1) / (double) CELLS, index / (CELLS + 1) / (double) CELLS, position);
            places[2 * index] = position[0];
            places[2 * index + 1] = position[1];
            points[index] = new SkyMath.Point();
        }
    }

    /** @param computed changes whenever the horizon moved. */
    void draw(Canvas canvas, SkyMath.Projection projection, SkyMath.Horizon horizon, long computed,
              double[] axes, Paint paint) {
        if (located != computed) {
            for (int index = 0; index < points.length; index++) {
                horizon.locate(places[2 * index], places[2 * index + 1], points[index]);
            }
            located = computed;
        }
        boolean raised = false, ahead = false;
        for (int index = 0; index < points.length; index++) {
            ahead |= projection.place(points[index], axes, corners, 2 * index);
            raised |= points[index].up > 0;
        }
        if (raised && ahead && onScreen(canvas)) canvas.drawBitmapMesh(picture, CELLS, CELLS, corners, 0, null, 0, paint);
    }

    private boolean onScreen(Canvas canvas) {
        float left = Float.MAX_VALUE, top = Float.MAX_VALUE, right = -Float.MAX_VALUE, bottom = -Float.MAX_VALUE;
        for (int index = 0; index < corners.length; index += 2) {
            left = Math.min(left, corners[index]);
            right = Math.max(right, corners[index]);
            top = Math.min(top, corners[index + 1]);
            bottom = Math.max(bottom, corners[index + 1]);
        }
        return right > 0 && bottom > 0 && left < canvas.getWidth() && top < canvas.getHeight();
    }
}
