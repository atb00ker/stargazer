package io.github.atb00ker.stargazer;

import android.app.Dialog;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.ExecutionException;

/** Transparent sibling of the camera preview. Only drawn marks participate in picking. */
final class SkyView extends View {
    static final String MOON = LunarPosition.NAME;
    private static final int SELECTED = Ui.ACCENT;
    private static final int MAX_LABELS = 8;
    private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint lettering = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float density = getResources().getDisplayMetrics().density;
    private final int slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
    private final Pointing pointing;
    private final SkyMath.Projection projection = new SkyMath.Projection();
    private final SkyAlignment alignment = new SkyAlignment();
    private final SkyMath.Point moon = new SkyMath.Point();
    private final double[] frameAxes = new double[9];
    private final double[] drawnAxes = new double[9];
    private final double[] sensorAxes = new double[9];
    private final double[] alignedAxes = new double[9];
    private final Planets planets = new Planets();
    private final List<Mark> wanderers = new ArrayList<>();
    private final List<Mark> marks = new ArrayList<>();
    private final List<Pattern> patterns = new ArrayList<>();
    private final Map<String, String> names = new HashMap<>();
    private final Label[] labels = new Label[MAX_LABELS];
    private int labelCount;
    private Consumer<String> onSelect = id -> {};
    private Consumer<String> onStatus = message -> {};
    private Runnable onAligned = () -> {};
    private SkyDial dial;
    private double latitude, longitude, horizontal, vertical;
    private int rotation = 90;
    private long computedAt;
    private long cameraFrameTime;
    private boolean hasLocation, active, displayed;
    private String aligning;
    private SkyAlignment.Sighting alignmentTouch;
    private String selection;
    private List<String> touch;
    private float touchX, touchY;
    private final MainActivity activity;
    private Dialog chooser;
    private Catalog catalog;
    private final SkyTracking tracking = new SkyTracking();
    private List<Catalog.Star> references;
    private boolean automatic;
    private volatile long generation;

    private final class Mark {
        final String id;
        double ra, dec, magnitude;
        float radius;
        final SkyMath.Point point = new SkyMath.Point();

        Mark(String id) { this.id = id; }

        void place(double ra, double dec, double magnitude) {
            this.ra = ra;
            this.dec = dec;
            this.magnitude = magnitude;
            radius = density * (float) Math.max(2, Math.min(5, 4.8 - magnitude * 0.55));
        }
    }

    private static final class Line {
        final Mark first, second;
        final float[] ends = new float[4];
        boolean drawn;

        Line(Mark first, Mark second) {
            this.first = first;
            this.second = second;
        }
    }

    private static final class Pattern {
        final String id;
        final List<Line> lines = new ArrayList<>();
        float x, y;
        int count;

        Pattern(String abbreviation) {
            id = abbreviation;
        }
    }

    private static final class Label {
        final RectF bounds = new RectF();
        String id;
    }

    SkyView(MainActivity activity) {
        super(activity);
        this.activity = activity;
        pointing = new Pointing(activity, this::getDisplay, this::pointingChanged,
                message -> onStatus.accept(message));
        ink.setStyle(Paint.Style.STROKE);
        lettering.setTextSize(14 * getResources().getDisplayMetrics().scaledDensity);
        lettering.setShadowLayer(2 * density, 0, density, 0xff000000);
        for (int index = 0; index < labels.length; index++) labels[index] = new Label();
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    void setCatalog(Catalog catalog) {
        invalidateTracking();
        this.catalog = catalog;
        names.clear();
        names.put(MOON, MOON);
        marks.clear();
        patterns.clear();
        Map<Integer, Mark> byHip = new HashMap<>();
        for (Catalog.Star star : catalog.stars) {
            Mark mark = new Mark(Integer.toString(star.hip));
            mark.place(star.ra, star.dec, star.magnitude);
            marks.add(mark);
            byHip.put(star.hip, mark);
            names.put(mark.id, star.name);
        }
        marks.sort(Comparator.comparingDouble(mark -> mark.magnitude));
        references = new ArrayList<>(catalog.stars);
        wanderers.clear();
        for (Planets.Body planet : planets.bodies) {
            wanderers.add(new Mark(planet.name));
            names.put(planet.name, planet.name);
        }
        for (Catalog.Constellation constellation : catalog.constellations) {
            Pattern pattern = new Pattern(constellation.abbreviation);
            patterns.add(pattern);
            names.put(pattern.id, constellation.latin);
            for (Catalog.Edge edge : constellation.edges) {
                pattern.lines.add(new Line(byHip.get(edge.first), byHip.get(edge.second)));
            }
        }
        computedAt = 0;
        resetFrame();
    }

    void setCameraRotation(int degrees) {
        if (rotation != degrees) invalidateTracking();
        rotation = degrees;
        resetFrame();
    }

    void setCameraFov(double horizontal, double vertical) {
        if (this.horizontal != horizontal || this.vertical != vertical) invalidateTracking();
        this.horizontal = horizontal;
        this.vertical = vertical;
        resetFrame();
    }

    void setTracking(boolean enabled) {
        if (automatic == enabled) return;
        automatic = enabled;
        invalidateTracking();
        invalidate();
    }

    private void invalidateTracking() {
        generation++;
        tracking.reset();
    }

    boolean trackingLocked() { return tracking.locked(SystemClock.elapsedRealtime()); }

    // Only the camera worker waits, and only for a bounded snapshot of UI-owned state.
    // No camera bytes cross threads or survive the analysis callback.
    void analyze(byte[] y, int width, int height, long timestamp) {
        long version = generation;
        FutureTask<SkyTracking.Frame> snapshot = new FutureTask<>(() -> capture(version, timestamp));
        if (!post(snapshot)) return;
        SkyTracking.Frame frame;
        try {
            frame = snapshot.get(80, TimeUnit.MILLISECONDS);
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
            return;
        } catch (TimeoutException | ExecutionException unavailable) {
            snapshot.cancel(false);
            return;
        }
        if (frame == null || version != generation) return;
        List<SkyAlignment.Sighting> seen = frame.measure(y, width, height);
        post(() -> {
            if (generation == frame.generation && pointing.ready()
                    && SystemClock.elapsedRealtime() - frame.time < 500) {
                alignment.add(tracking.observe(frame.time, seen));
                invalidate();
            }
        });
    }

    private SkyTracking.Frame capture(long version, long timestamp) {
        if (version != generation || !automatic || !active || aligning != null || !pointing.ready()
                || references == null || horizontal <= 0 || vertical <= 0) return null;
        long now = SystemClock.elapsedRealtimeNanos();
        double[] raw = new double[9];
        if (timestamp > 0) {
            if (timestamp > now || now - timestamp > 250_000_000L
                    || !pointing.cameraAxesAt(timestamp, raw)) return null;
        } else {
            // Unknown camera clock. Only trust a stationary phone over the preview delay.
            if (!pointing.stationaryAxes(now, raw)) return null;
            timestamp = now;
        }
        double[] sensor = new double[9], expected = new double[9];
        SkyAlignment.turn(raw, rotation, sensor);
        alignment.target(timestamp / 1_000_000L, sensor, expected);
        return new SkyTracking.Frame(version, timestamp / 1_000_000L,
                System.currentTimeMillis() - (now - timestamp) / 1_000_000L,
                latitude, longitude, horizontal, vertical, sensor, expected, references);
    }

    void cameraFrame(long timestamp) {
        long now = SystemClock.elapsedRealtimeNanos();
        cameraFrameTime = timestamp > 0 && timestamp <= now && now - timestamp < SkyMath.Pose.MAX_AGE
                ? timestamp : 0;
        if (active && cameraFrameTime != 0) postInvalidateOnAnimation();
    }

    private void pointingChanged() {
        if (automatic && !pointing.ready()) {
            // A compass that lost its bearings no longer has the error that was measured.
            invalidateTracking();
            alignment.forgetAutomatic();
        }
        if (cameraFrameTime == 0 || !pointing.ready()
                || SystemClock.elapsedRealtimeNanos() - cameraFrameTime >= SkyMath.Pose.MAX_AGE) {
            postInvalidateOnAnimation();
        }
    }

    void setOnSelectionListener(Consumer<String> listener) { onSelect = listener; }
    void setStatusListener(Consumer<String> listener) { onStatus = listener; }
    void setDial(SkyDial dial) { this.dial = dial; }
    void setAlignmentListener(Runnable listener) { onAligned = listener; }

    /** Wait for a tap on the real object. Returns the reason when that is not possible now. */
    String beginAlignment(String id) {
        if (!active || !displayed || !pointing.ready()) return "Wait for the camera and compass to find your direction.";
        SkyMath.Point point = position(id);
        String name = MOON.equals(id) ? "The Moon" : names.get(id);
        if (point.up <= 0) return name + " is below the horizon at your observing location.";
        invalidateTracking();
        aligning = id;
        invalidate();
        return null;
    }

    private SkyMath.Point position(String id) {
        for (Mark mark : wanderers) if (mark.id.equals(id)) return mark.point;
        for (Mark mark : marks) if (mark.id.equals(id)) return mark.point;
        return moon;
    }

    void cancelAlignment() {
        if (aligning != null) invalidate();
        aligning = null;
        alignmentTouch = null;
    }

    /** Bright objects near the middle of the view, closest first. */
    List<String> alignmentChoices() {
        List<String> choices = new ArrayList<>();
        if (!active || !pointing.ready()) return choices;
        Map<String, Double> closeness = new HashMap<>();
        consider(closeness, MOON, moon);
        for (Mark mark : wanderers) if (mark.magnitude < 1.6) consider(closeness, mark.id, mark.point);
        for (Mark mark : marks) if (mark.magnitude < 1.6) consider(closeness, mark.id, mark.point);
        choices.addAll(closeness.keySet());
        choices.sort(Comparator.comparingDouble(id -> -closeness.get(id)));
        return choices.size() > 5 ? choices.subList(0, 5) : choices;
    }

    private void consider(Map<String, Double> closeness, String id, SkyMath.Point point) {
        double cosine = point.east * drawnAxes[6] + point.north * drawnAxes[7] + point.up * drawnAxes[8];
        if (point.up > 0.05 && cosine > Math.cos(Math.toRadians(50))) closeness.put(id, cosine);
    }

    boolean aligned() { return alignment.applied(); }

    /** The name of the object that the camera recognized most recently, or null. */
    String recognized() {
        String id = tracking.lastBody();
        return id == null ? null : names.get(id);
    }

    void resetAlignment() {
        invalidateTracking();
        alignment.reset();
        resetFrame();
    }

    void setSelection(String id) {
        selection = id;
        invalidate();
    }

    void setLocation(double latitude, double longitude) {
        if (!hasLocation || latitude != this.latitude || longitude != this.longitude) resetAlignment();
        this.latitude = latitude;
        this.longitude = longitude;
        hasLocation = true;
        computedAt = 0;
        pointing.updateLocation(latitude, longitude, System.currentTimeMillis());
        if (active) pointing.start();
        resetFrame();
    }

    void clearLocation() {
        stop();
        hasLocation = false;
        latitude = longitude = 0;
    }

    void start() {
        active = true;
        computedAt = 0;
        if (hasLocation) pointing.start();
    }

    void stop() {
        invalidateTracking();
        active = false;
        cameraFrameTime = 0;
        cancelAlignment();
        pointing.stop();
        if (chooser != null) chooser.dismiss();
        selection = null;
        resetFrame();
    }

    private void resetFrame() {
        displayed = false;
        touch = null;
        if (!active) dial.clear();
        invalidate();
    }

    @Override protected void onDetachedFromWindow() {
        stop();
        super.onDetachedFromWindow();
    }

    @Override protected void onDraw(Canvas canvas) {
        displayed = false;
        if (!active || !hasLocation || !pointing.ready()) {
            dial.clear();
            return;
        }
        double[] axes = pointing.axes;
        if (cameraFrameTime != 0) {
            if (SystemClock.elapsedRealtimeNanos() - cameraFrameTime >= SkyMath.Pose.MAX_AGE
                    || !pointing.cameraAxesAt(cameraFrameTime, frameAxes)) return;
            axes = frameAxes;
        }
        long now = System.currentTimeMillis();
        // Sidereal drift is under 0.042 degrees in ten seconds.
        if (now < computedAt || now - computedAt >= 10000) {
            SkyMath.Horizon horizon = new SkyMath.Horizon(now, latitude, longitude);
            planets.update(now);
            for (int index = 0; index < wanderers.size(); index++) {
                Planets.Body planet = planets.bodies[index];
                wanderers.get(index).place(planet.ra, planet.dec, planet.magnitude);
            }
            for (Mark mark : wanderers) horizon.locate(mark.ra, mark.dec, mark.point);
            for (Mark mark : marks) horizon.locate(mark.ra, mark.dec, mark.point);
            LunarPosition.locate(now, latitude, longitude, moon);
            pointing.updateLocation(latitude, longitude, now);
            computedAt = now;
        }
        projection.configure(getWidth(), getHeight(), horizontal, vertical, rotation);
        System.arraycopy(axes, 0, drawnAxes, 0, 9);
        if (aligning != null) {
            displayed = true;
            return;
        }
        SkyAlignment.turn(axes, rotation, sensorAxes);
        if (alignment.apply(SystemClock.elapsedRealtime(), sensorAxes, sensorAxes)) {
            SkyAlignment.turn(sensorAxes, -rotation, alignedAxes);
            axes = alignedAxes;
        }
        dial.point(axes);
        projection.project(moon, axes);
        for (Mark mark : wanderers) projection.project(mark.point, axes);
        for (Mark mark : marks) projection.project(mark.point, axes);
        labelCount = 0;
        if (moon.visible) {
            ink.setColor(MOON.equals(selection) ? SELECTED : 0xd5f2f8ff);
            ink.setStrokeWidth(1.5f * density);
            canvas.drawCircle(moon.x, moon.y, 5 * density, ink);
            label(canvas, MOON, moon.x, moon.y);
        }
        for (Pattern pattern : patterns) drawLines(canvas, pattern);
        for (Mark mark : wanderers) {
            drawMark(canvas, mark);
            if (mark.point.visible) label(canvas, mark.id, mark.point.x, mark.point.y);
        }
        for (Mark mark : marks) {
            drawMark(canvas, mark);
            if (mark.point.visible && mark.id.equals(selection)) label(canvas, mark.id, mark.point.x, mark.point.y);
        }
        for (Pattern pattern : patterns) {
            if (pattern.count != 0 && !pattern.id.equals(selection)) {
                label(canvas, pattern.id, pattern.x / pattern.count, pattern.y / pattern.count);
            }
        }
        for (Mark mark : marks) {
            if (labelCount == MAX_LABELS || mark.magnitude > 1.8) break;
            if (mark.point.visible && !mark.id.equals(selection)) {
                label(canvas, mark.id, mark.point.x, mark.point.y);
            }
        }
        displayed = true;
    }

    private void drawMark(Canvas canvas, Mark mark) {
        if (!mark.point.visible) return;
        boolean selected = mark.id.equals(selection);
        ink.setColor(selected ? SELECTED : 0xd5f2f8ff);
        ink.setStrokeWidth((selected ? 1.8f : 1f) * density);
        canvas.drawCircle(mark.point.x, mark.point.y, mark.radius, ink);
    }

    private void drawLines(Canvas canvas, Pattern pattern) {
        boolean selected = pattern.id.equals(selection);
        ink.setColor(selected ? SELECTED : 0x85abd9ef);
        ink.setStrokeWidth((selected ? 1.5f : 0.85f) * density);
        pattern.count = 0;
        pattern.x = pattern.y = 0;
        for (Line line : pattern.lines) {
            float[] ends = line.ends;
            line.drawn = false;
            if (!projection.clip(line.first.point, line.second.point, ends)) continue;
            float dx = ends[2] - ends[0], dy = ends[3] - ends[1];
            float length = (float) Math.hypot(dx, dy);
            float start = line.first.point.visible ? line.first.radius + 2 * density : 0;
            float end = line.second.point.visible ? line.second.radius + 2 * density : 0;
            if (length <= start + end) continue;
            ends[0] += dx * start / length;
            ends[1] += dy * start / length;
            ends[2] -= dx * end / length;
            ends[3] -= dy * end / length;
            canvas.drawLine(ends[0], ends[1], ends[2], ends[3], ink);
            line.drawn = true;
            pattern.x += (ends[0] + ends[2]) / 2;
            pattern.y += (ends[1] + ends[3]) / 2;
            pattern.count++;
        }
        if (selected && pattern.count != 0) {
            label(canvas, pattern.id, pattern.x / pattern.count, pattern.y / pattern.count);
        }
    }

    private void label(Canvas canvas, String id, float x, float y) {
        if (labelCount >= MAX_LABELS) return;
        Label label = labels[labelCount];
        String text = names.get(id);
        float left = x + 9 * density, baseline = y - 8 * density;
        RectF box = label.bounds;
        box.set(left, baseline + lettering.ascent(), left + lettering.measureText(text),
                baseline + lettering.descent());
        box.inset(-4 * density, -3 * density);
        if (box.left < 0 || box.top < 0 || box.right > getWidth() || box.bottom > getHeight()) return;
        for (int index = 0; index < labelCount; index++) {
            if (RectF.intersects(box, labels[index].bounds)) return;
        }
        for (Mark mark : marks) {
            if (mark.point.visible && box.contains(mark.point.x, mark.point.y)) return;
        }
        label.id = id;
        labelCount++;
        lettering.setColor(id.equals(selection) ? SELECTED : 0xe5e7f3ff);
        canvas.drawText(text, left, baseline, lettering);
    }

    private List<String> pick(float x, float y) {
        SkyMath.Hits hits = new SkyMath.Hits();
        if (moon.visible) hits.add(MOON, true, Math.hypot(x - moon.x, y - moon.y) / density);
        for (Mark mark : wanderers) {
            if (mark.point.visible) {
                hits.add(mark.id, true, Math.hypot(x - mark.point.x, y - mark.point.y) / density);
            }
        }
        for (Mark mark : marks) {
            if (mark.point.visible) {
                hits.add(mark.id, true, Math.hypot(x - mark.point.x, y - mark.point.y) / density);
            }
        }
        for (Pattern pattern : patterns) {
            for (Line line : pattern.lines) {
                if (line.drawn) hits.add(pattern.id, false, SkyMath.distance(x, y, line.ends) / density);
            }
        }
        for (int index = 0; index < labelCount; index++) {
            Label label = labels[index];
            RectF box = label.bounds;
            double dx = Math.max(0, Math.max(box.left - x, x - box.right));
            double dy = Math.max(0, Math.max(box.top - y, y - box.bottom));
            hits.add(label.id, false, Math.hypot(dx, dy) / density);
        }
        return hits.choices();
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (!displayed || !pointing.ready()) return false;
        float x = event.getX(), y = event.getY();
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            touchX = x;
            touchY = y;
            if (aligning != null) {
                double[] sensor = new double[9];
                SkyAlignment.turn(drawnAxes, rotation, sensor);
                SkyMath.Point point = position(aligning);
                alignmentTouch = new SkyAlignment.Sighting(aligning, SystemClock.elapsedRealtime(), true, sensor,
                        projection.sensorRay(x, y, rotation), new double[]{point.east, point.north, point.up});
                touch = null;
            } else {
                touch = pick(x, y);
            }
            return true;
        }
        if (event.getActionMasked() == MotionEvent.ACTION_CANCEL || event.getPointerCount() > 1
                || Math.hypot(x - touchX, y - touchY) > slop) {
            touch = null;
            alignmentTouch = null;
        } else if (event.getActionMasked() == MotionEvent.ACTION_UP && (touch != null || alignmentTouch != null)) {
            performClick();
            touch = null;
            alignmentTouch = null;
        }
        return true;
    }

    @Override public boolean performClick() {
        super.performClick();
        if (alignmentTouch != null) {
            alignment.align(alignmentTouch);
            cancelAlignment();
            onAligned.run();
            resetFrame();
            return true;
        }
        if (touch == null) return false;
        List<String> choices = touch;
        if (choices.size() <= 1) {
            select(choices.isEmpty() ? null : choices.get(0));
        } else {
            select(null);
            chooser = SkyDetails.identify(activity, catalog, choices, this::select);
            chooser.setOnDismissListener(dialog -> chooser = null);
            chooser.show();
        }
        return true;
    }

    private void select(String id) {
        setSelection(id);
        onSelect.accept(id);
    }
}
