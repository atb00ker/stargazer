package io.github.atb00ker.stargazer;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@android.annotation.SuppressLint("ViewConstructor") // Programmatic screen with required host and catalog.
final class GuideView extends LinearLayout {
    private final MainActivity activity;
    private final Catalog catalog;
    private final Runnable close;
    private final FrameLayout content;
    private final TextView heading;
    private final ArrayDeque<Page> history = new ArrayDeque<>();
    private Page current;

    private static final class Page {
        final String title;
        final View view;

        Page(String title, View view) {
            this.title = title;
            this.view = view;
        }
    }

    GuideView(MainActivity activity, Catalog catalog, String id, Runnable close) {
        super(activity);
        this.activity = activity;
        this.catalog = catalog;
        this.close = close;
        setOrientation(VERTICAL);
        setBackgroundColor(0xff171815);
        LinearLayout bar = new LinearLayout(activity);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(activity.dp(8), activity.dp(6), activity.dp(8), activity.dp(6));
        bar.addView(activity.button("Back", this::back));
        heading = activity.text("Field guide", 22);
        if (android.os.Build.VERSION.SDK_INT >= 28) heading.setAccessibilityHeading(true);
        heading.setPadding(activity.dp(12), 0, 0, 0);
        bar.addView(heading, new LayoutParams(0, -2, 1));
        addView(bar, new LayoutParams(-1, -2));
        content = new FrameLayout(activity);
        addView(content, new LayoutParams(-1, 0, 1));
        if (id == null) browse();
        else openEntry(id);
    }

    void back() {
        hideKeyboard();
        if (history.isEmpty()) close.run();
        else show(history.removeLast(), false);
    }

    private void hideKeyboard() {
        activity.getSystemService(InputMethodManager.class).hideSoftInputFromWindow(getWindowToken(), 0);
    }

    private void show(Page page, boolean remember) {
        if (remember && current != null) {
            if (history.size() == 24) history.removeFirst();
            history.addLast(current);
        }
        content.removeAllViews();
        current = page;
        heading.setText(page.title);
        content.addView(page.view, new FrameLayout.LayoutParams(-1, -1));
        announceForAccessibility(page.title);
    }

    private void browse() {
        LinearLayout column = new LinearLayout(activity);
        column.setOrientation(VERTICAL);
        column.setPadding(activity.dp(16), 0, activity.dp(16), 0);
        column.setFocusableInTouchMode(true);

        EditText search = new EditText(activity);
        search.setHint("Find a constellation or star");
        search.setSingleLine();
        search.setMinHeight(activity.dp(48));
        column.addView(search, new LayoutParams(-1, -2));

        TextView empty = activity.text("No matching stars or constellations.", 16);
        empty.setVisibility(GONE);
        column.addView(empty);
        ListView list = new ListView(activity);
        list.setEmptyView(empty);
        column.addView(list, new LayoutParams(-1, 0, 1));
        column.addView(activity.button("Observing tips and sources", this::tips), new LayoutParams(-1, -2));

        List<String> ids = new ArrayList<>();
        ArrayAdapter<String> labels = new ArrayAdapter<>(activity, android.R.layout.simple_list_item_1);
        labels.setNotifyOnChange(false);
        list.setAdapter(labels);
        list.setOnItemClickListener((parent, row, position, rowId) -> {
            hideKeyboard();
            openEntry(ids.get(position));
        });
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence value, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence value, int start, int before, int count) {
                filter(value.toString(), ids, labels);
            }
            @Override public void afterTextChanged(Editable value) { }
        });
        filter("", ids, labels);
        show(new Page("Field guide", column), false);
        column.requestFocus();
    }

    private void filter(String text, List<String> ids, ArrayAdapter<String> labels) {
        String query = text.trim().toLowerCase(Locale.ROOT);
        ids.clear();
        labels.clear();
        for (Catalog.Constellation item : catalog.constellations) {
            if ((item.latin + " " + item.name + " " + item.abbreviation).toLowerCase(Locale.ROOT).contains(query)) {
                ids.add(item.abbreviation);
                labels.add(item.latin + " · " + item.name);
            }
        }
        if (!query.isEmpty()) {
            for (Catalog.Star star : catalog.stars) {
                if ((star.name + " HIP " + star.hip).toLowerCase(Locale.ROOT).contains(query)) {
                    ids.add(Integer.toString(star.hip));
                    labels.add(star.name.equals("HIP " + star.hip) ? star.name : star.name + " · HIP " + star.hip);
                }
            }
        }
        labels.notifyDataSetChanged();
    }

    private void openEntry(String id) {
        LinearLayout article = articleLayout();
        Catalog.Constellation constellation = catalog.constellationIndex.get(id);
        if (constellation != null) {
            paragraph(article, constellation.name + " · " + constellation.abbreviation, 17);
            Diagram diagram = new Diagram(activity, catalog, constellation);
            diagram.setContentDescription("Line figure of " + constellation.latin);
            diagram.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
            article.addView(diagram, new LayoutParams(-1, activity.dp(170)));
            paragraph(article, catalog.entryText(activity.getAssets(), id), 17);
            if (!constellation.notable.isEmpty()) paragraph(article, "Stars to look for", 21);
            for (int hip : constellation.notable) link(article, Integer.toString(hip));
            if (!constellation.related.isEmpty()) paragraph(article, "Nearby patterns", 21);
            for (String related : constellation.related) link(article, related);
        } else {
            Catalog.Star star = catalog.starIndex.get(Integer.parseInt(id));
            if (!star.name.equals("HIP " + star.hip)) paragraph(article, "HIP " + star.hip, 17);
            paragraph(article, catalog.entryText(activity.getAssets(), id), 17);
            link(article, star.abbreviation);
        }
        article.addView(activity.button("Sources and credits", this::tips));
        showArticle(catalog.title(id), article);
    }

    private void tips() {
        LinearLayout article = articleLayout();
        paragraph(article, "Point the rear camera at the sky. Switch on AR and set an observing location. "
                + "Keep clear of magnets and metal while the compass settles. Tap a mark or line to learn what it represents.", 17);
        paragraph(article, "Marks predict where stars are. Clouds, daylight, light pollution and camera sensitivity can hide them. "
                + "A bright star near the middle of the view is a good first match.", 17);
        paragraph(article, "Sources and credits", 22);
        paragraph(article, Catalog.readText(activity.getAssets(), "credits.txt"), 16);
        article.addView(activity.button("Read content license", () -> {
            LinearLayout license = articleLayout();
            paragraph(license, Catalog.readText(activity.getAssets(), "CC-BY-SA-4.0.txt"), 16);
            showArticle("Content license", license);
        }));
        showArticle("Observing tips", article);
    }

    private void link(LinearLayout article, String id) {
        article.addView(activity.button(catalog.title(id), () -> openEntry(id)), new LayoutParams(-1, -2));
    }

    private void showArticle(String title, LinearLayout article) {
        ScrollView scroll = new ScrollView(activity);
        scroll.addView(article, new ScrollView.LayoutParams(-1, -2));
        show(new Page(title, scroll), true);
    }

    private LinearLayout articleLayout() {
        LinearLayout article = new LinearLayout(activity);
        article.setOrientation(VERTICAL);
        article.setPadding(activity.dp(20), activity.dp(8), activity.dp(20), activity.dp(24));
        return article;
    }

    private void paragraph(LinearLayout article, String value, int size) {
        TextView text = activity.text(value, size);
        text.setLineSpacing(activity.dp(4), 1);
        text.setPadding(0, activity.dp(8), 0, activity.dp(8));
        article.addView(text, new LayoutParams(-1, -2));
    }

    private static final class Diagram extends View {
        private final Catalog.Constellation constellation;
        private final Map<Integer, double[]> points = new LinkedHashMap<>();
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private double left = Double.POSITIVE_INFINITY;
        private double right = Double.NEGATIVE_INFINITY;
        private double bottom = Double.POSITIVE_INFINITY;
        private double top = Double.NEGATIVE_INFINITY;

        Diagram(Context context, Catalog catalog, Catalog.Constellation constellation) {
            super(context);
            this.constellation = constellation;
            Map<Integer, Catalog.Star> members = new LinkedHashMap<>();
            for (Catalog.Edge edge : constellation.edges) {
                members.put(edge.first, catalog.starIndex.get(edge.first));
                members.put(edge.second, catalog.starIndex.get(edge.second));
            }
            double sumX = 0;
            double sumY = 0;
            double sumZ = 0;
            for (Catalog.Star star : members.values()) {
                double ra = Math.toRadians(star.ra);
                double dec = Math.toRadians(star.dec);
                sumX += Math.cos(dec) * Math.cos(ra);
                sumY += Math.cos(dec) * Math.sin(ra);
                sumZ += Math.sin(dec);
            }
            double raCenter = Math.atan2(sumY, sumX);
            double decCenter = Math.atan2(sumZ, Math.hypot(sumX, sumY));
            for (Catalog.Star star : members.values()) {
                double dec = Math.toRadians(star.dec);
                double delta = Math.toRadians(star.ra) - raCenter;
                double x = -Math.cos(dec) * Math.sin(delta);
                double y = Math.sin(dec) * Math.cos(decCenter) - Math.cos(dec) * Math.cos(delta) * Math.sin(decCenter);
                points.put(star.hip, new double[]{x, y});
                left = Math.min(left, x);
                right = Math.max(right, x);
                bottom = Math.min(bottom, y);
                top = Math.max(top, y);
            }
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (points.isEmpty()) return;
            canvas.drawColor(0xff20211e);
            float density = getResources().getDisplayMetrics().density;
            double margin = 16 * density;
            double scale = Math.max(0, Math.min((getWidth() - margin * 2) / Math.max(0.01, right - left),
                    (getHeight() - margin * 2) / Math.max(0.01, top - bottom)));
            double offsetX = getWidth() / 2.0 - scale * (left + right) / 2;
            double offsetY = getHeight() / 2.0 + scale * (top + bottom) / 2;
            paint.setColor(0xffaaa492);
            paint.setStrokeWidth(density);
            for (Catalog.Edge edge : constellation.edges) {
                double[] first = points.get(edge.first);
                double[] second = points.get(edge.second);
                canvas.drawLine((float) (offsetX + scale * first[0]), (float) (offsetY - scale * first[1]),
                        (float) (offsetX + scale * second[0]), (float) (offsetY - scale * second[1]), paint);
            }
            paint.setColor(0xfff2d6a6);
            for (double[] position : points.values()) {
                canvas.drawCircle((float) (offsetX + scale * position[0]),
                        (float) (offsetY - scale * position[1]), 2.5f * density, paint);
            }
        }
    }
}
