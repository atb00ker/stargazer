package io.github.atb00ker.stargazer;

import android.content.Context;
import android.hardware.GeomagneticField;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Display;

import java.util.function.Consumer;
import java.util.function.Supplier;

/** Main-thread listener for a rear camera aligned with the negative device Z axis. */
final class Pointing implements SensorEventListener {
    private static final String CALIBRATE =
            "Move away from metal and slowly trace a figure eight to calibrate the compass.";
    private static final String UNAVAILABLE =
            "Pointing unavailable. You can still use the camera and guide.";
    private final SkyMath.Pose pose = new SkyMath.Pose();
    private final SkyMath.PoseHistory history = new SkyMath.PoseHistory();
    private final SensorManager manager;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Supplier<Display> display;
    private final Consumer<String> status;
    private final Runnable redraw;
    private final Runnable timeout = () -> suppress(UNAVAILABLE);
    private final float[] gravity = new float[3], magnetic = new float[3];
    private final float[] matrix = new float[9];
    final double[] axes = pose.axes;
    private long gravityTime, magneticTime;
    private boolean running;
    private double declination;
    private String message = "";

    Pointing(Context context, Supplier<Display> display, Runnable redraw, Consumer<String> status) {
        manager = context.getSystemService(SensorManager.class);
        this.display = display;
        this.redraw = redraw;
        this.status = status;
    }

    void updateLocation(double latitude, double longitude, long utcMillis) {
        declination = new GeomagneticField((float) latitude, (float) longitude, 0, utcMillis)
                .getDeclination();
    }

    void start() {
        if (running) return;
        running = true;
        suppress("Finding north…");
        if (manager == null || !(listen(Sensor.TYPE_ROTATION_VECTOR)
                || listen(Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR)
                || (listen(Sensor.TYPE_ACCELEROMETER) && listen(Sensor.TYPE_MAGNETIC_FIELD)))) {
            if (manager != null) manager.unregisterListener(this);
            suppress(UNAVAILABLE);
            return;
        }
        handler.postDelayed(timeout, 2000);
    }

    private boolean listen(int type) {
        Sensor sensor = manager.getDefaultSensor(type);
        return sensor != null && manager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_GAME);
    }

    void stop() {
        running = false;
        if (manager != null) manager.unregisterListener(this);
        suppress("");
    }

    boolean ready() {
        return running && pose.fresh(SystemClock.elapsedRealtimeNanos());
    }

    boolean cameraAxesAt(long frameTime, double[] frameAxes) {
        Display screen = display.get();
        return screen != null && history.cameraAxesAt(frameTime, declination, screen.getRotation(), frameAxes);
    }

    boolean stationaryAxes(long now, double[] result) {
        Display screen = display.get();
        return screen != null && history.stationaryAxes(now, declination, screen.getRotation(), result);
    }

    private void suppress(String reason) {
        handler.removeCallbacks(timeout);
        gravityTime = magneticTime = 0;
        pose.reset();
        history.clear();
        report(reason);
        redraw.run();
    }

    private void report(String reason) {
        if (!message.equals(reason)) {
            message = reason;
            status.accept(reason);
        }
    }

    @Override public void onAccuracyChanged(Sensor sensor, int accuracy) {
        if (running && sensor.getType() != Sensor.TYPE_ACCELEROMETER
                && accuracy < SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM) suppress(CALIBRATE);
    }

    @Override public void onSensorChanged(SensorEvent event) {
        if (!running || SystemClock.elapsedRealtimeNanos() - event.timestamp >= SkyMath.Pose.MAX_AGE) return;
        int type = event.sensor.getType();
        if (type != Sensor.TYPE_ACCELEROMETER &&
                event.accuracy < SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM) {
            suppress(CALIBRATE);
            return;
        }
        if (type == Sensor.TYPE_ACCELEROMETER || type == Sensor.TYPE_MAGNETIC_FIELD) {
            if (type == Sensor.TYPE_ACCELEROMETER) {
                System.arraycopy(event.values, 0, gravity, 0, 3);
                gravityTime = event.timestamp;
            } else {
                System.arraycopy(event.values, 0, magnetic, 0, 3);
                magneticTime = event.timestamp;
                float strength = 0;
                for (float component : magnetic) strength += component * component;
                if (strength < 15 * 15 || strength > 85 * 85) {
                    suppress(CALIBRATE);
                    return;
                }
            }
            if (gravityTime == 0 || magneticTime == 0
                    || Math.abs(gravityTime - magneticTime) > SkyMath.Pose.MAX_AGE) return;
            if (!SensorManager.getRotationMatrix(matrix, null, gravity, magnetic)) {
                suppress(CALIBRATE);
                return;
            }
        } else {
            if (event.values.length >= 5 && event.values[4] > Math.toRadians(25)) {
                suppress(CALIBRATE);
                return;
            }
            SensorManager.getRotationMatrixFromVector(matrix, event.values);
        }

        Display screen = display.get();
        if (screen == null || !pose.update(matrix, event.timestamp, declination, screen.getRotation())) {
            return;
        }
        history.add(matrix, event.timestamp);
        handler.removeCallbacks(timeout);
        handler.postDelayed(timeout, 1000);
        report("");
        redraw.run();
    }
}
