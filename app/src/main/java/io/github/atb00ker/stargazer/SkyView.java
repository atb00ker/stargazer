package io.github.atb00ker.stargazer;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** Transparent sibling of the camera preview. Only drawn marks participate in picking. */
final class SkyView extends View {
    private static final int SELECTED = 0xffffca79;
    private static final int MAX_LABELS = 8;
    private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint lettering = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float density = getResources().getDisplayMetrics().density;
    private final int slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
    private final Pointing pointing;
    private final SkyMath.Projection projection = new SkyMath.Projection();
    private final List<Mark> marks = new ArrayList<>();
    private final List<Pattern> patterns = new ArrayList<>();
    private final Map<String, String> names = new HashMap<>();
    private final Label[] labels = new Label[MAX_LABELS];
    private int labelCount;
    private Consumer<String> onSelect = id -> {};
    private Consumer<String> onStatus = message -> {};
    private double latitude, longitude, horizontal, vertical;
    private int rotation = 90;
    private long computedAt;
    private boolean hasLocation, active, displayed;
    private String selection;
    private List<String> touch;
    private float touchX, touchY;
    private AlertDialog chooser;

    private final class Mark {
        final Catalog.Star star;
        final String id;
        final float radius;
        final SkyMath.Point point = new SkyMath.Point();

        Mark(Catalog.Star star) {
            this.star = star;
            id = Integer.toString(star.hip);
            radius = density * (float) Math.max(2, Math.min(5, 4.8 - star.magnitude * 0.55));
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

    SkyView(Context context) {
        super(context);
        pointing = new Pointing(context, this::getDisplay, this::postInvalidateOnAnimation,
                message -> onStatus.accept(message));
        ink.setStyle(Paint.Style.STROKE);
        lettering.setTextSize(14 * getResources().getDisplayMetrics().scaledDensity);
        lettering.setShadowLayer(2 * density, 0, density, 0xff000000);
        for (int index = 0; index < labels.length; index++) labels[index] = new Label();
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    void setCatalog(Catalog catalog) {
        names.clear();
        marks.clear();
        patterns.clear();
        Map<Integer, Mark> byHip = new HashMap<>();
        for (Catalog.Star star : catalog.stars) {
            Mark mark = new Mark(star);
            marks.add(mark);
            byHip.put(star.hip, mark);
            names.put(mark.id, star.name);
        }
        marks.sort(Comparator.comparingDouble(mark -> mark.star.magnitude));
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
        rotation = degrees;
        resetFrame();
    }

    void setCameraFov(double horizontal, double vertical) {
        this.horizontal = horizontal;
        this.vertical = vertical;
        resetFrame();
    }

    void setOnSelectionListener(Consumer<String> listener) { onSelect = listener; }
    void setStatusListener(Consumer<String> listener) { onStatus = listener; }

    void setSelection(String id) {
        selection = id;
        invalidate();
    }

    void setLocation(double latitude, double longitude) {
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
        active = false;
        pointing.stop();
        if (chooser != null) chooser.dismiss();
        selection = null;
        resetFrame();
    }

    private void resetFrame() {
        displayed = false;
        touch = null;
        invalidate();
    }

    @Override protected void onDetachedFromWindow() {
        stop();
        super.onDetachedFromWindow();
    }

    @Override protected void onDraw(Canvas canvas) {
        displayed = false;
        if (!active || !hasLocation || !pointing.ready()) return;
        long now = System.currentTimeMillis();
        // Sidereal drift is under 0.042 degrees in ten seconds.
        if (now < computedAt || now - computedAt >= 10000) {
            SkyMath.Horizon horizon = new SkyMath.Horizon(now, latitude, longitude);
            for (Mark mark : marks) horizon.locate(mark.star.ra, mark.star.dec, mark.point);
            pointing.updateLocation(latitude, longitude, now);
            computedAt = now;
        }
        projection.configure(getWidth(), getHeight(), horizontal, vertical, rotation);
        for (Mark mark : marks) projection.project(mark.point, pointing.axes);
        labelCount = 0;
        for (Pattern pattern : patterns) drawLines(canvas, pattern);
        for (Mark mark : marks) {
            if (!mark.point.visible) continue;
            boolean selected = mark.id.equals(selection);
            ink.setColor(selected ? SELECTED : 0xd5f2f8ff);
            ink.setStrokeWidth((selected ? 1.8f : 1f) * density);
            canvas.drawCircle(mark.point.x, mark.point.y, mark.radius, ink);
            if (selected) label(canvas, mark.id, mark.point.x, mark.point.y);
        }
        for (Pattern pattern : patterns) {
            if (pattern.count != 0 && !pattern.id.equals(selection)) {
                label(canvas, pattern.id, pattern.x / pattern.count, pattern.y / pattern.count);
            }
        }
        for (Mark mark : marks) {
            if (labelCount == MAX_LABELS || mark.star.magnitude > 1.8) break;
            if (mark.point.visible && !mark.id.equals(selection)) {
                label(canvas, mark.id, mark.point.x, mark.point.y);
            }
        }
        displayed = true;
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
            touch = pick(x, y);
            return true;
        }
        if (event.getActionMasked() == MotionEvent.ACTION_CANCEL || event.getPointerCount() > 1
                || Math.hypot(x - touchX, y - touchY) > slop) {
            touch = null;
        } else if (event.getActionMasked() == MotionEvent.ACTION_UP && touch != null) {
            performClick();
            touch = null;
        }
        return true;
    }

    @Override public boolean performClick() {
        super.performClick();
        if (touch == null) return false;
        List<String> choices = touch;
        if (choices.size() <= 1) {
            select(choices.isEmpty() ? null : choices.get(0));
        } else {
            String[] options = new String[choices.size()];
            for (int index = 0; index < options.length; index++) {
                options[index] = names.get(choices.get(index));
            }
            chooser = new AlertDialog.Builder(getContext()).setTitle("Identify")
                    .setItems(options, (dialog, index) -> select(choices.get(index)))
                    .setOnDismissListener(dialog -> chooser = null).create();
            chooser.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            chooser.show();
        }
        return true;
    }

    private void select(String id) {
        setSelection(id);
        onSelect.accept(id);
    }
}
