package io.github.atb00ker.stargazer;

import android.app.Dialog;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/** The same target identity appears in the picker and on the live sky. */
final class SkyDetails {
    private SkyDetails() { }

    /** The Moon and planets move, so the bundled guide has no entry for them. */
    static boolean hasEntry(Catalog catalog, String id) {
        return catalog.constellationIndex.containsKey(id) || Character.isDigit(id.charAt(0));
    }

    static String title(Catalog catalog, String id) {
        return hasEntry(catalog, id) ? catalog.title(id) : id;
    }

    static LinearLayout heading(MainActivity activity, Catalog catalog, String id) {
        Catalog.Constellation constellation = catalog.constellationIndex.get(id);
        boolean moon = SkyView.MOON.equals(id);
        String detail;
        if (!hasEntry(catalog, id)) {
            detail = "Predicted from your location and time";
        } else if (constellation != null) {
            detail = constellation.name + " · " + constellation.abbreviation;
        } else {
            Catalog.Star star = catalog.starIndex.get(Integer.parseInt(id));
            String identification = star.identification();
            detail = (identification.isEmpty() ? "" : identification + " · ")
                    + catalog.constellationIndex.get(star.abbreviation).latin
                    + String.format(Locale.ROOT, " · Mag %.2f", star.magnitude);
        }
        LinearLayout row = new LinearLayout(activity);
        row.setGravity(Gravity.CENTER_VERTICAL);
        ImageView symbol = new ImageView(activity);
        symbol.setImageDrawable(Ui.icon(activity, moon ? "moon" : constellation == null ? "star" : "constellation",
                Ui.ACCENT, 25));
        row.addView(symbol);
        LinearLayout labels = new LinearLayout(activity);
        labels.setOrientation(LinearLayout.VERTICAL);
        labels.setPaddingRelative(activity.dp(12), 0, activity.dp(8), 0);
        TextView title = activity.text(title(catalog, id), 18);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        labels.addView(title);
        TextView subtitle = activity.text(detail, 14);
        subtitle.setTextColor(MainActivity.MUTED);
        labels.addView(subtitle);
        row.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
        return row;
    }

    static Dialog identify(MainActivity activity, Catalog catalog, List<String> ids,
                           Consumer<String> choose) {
        ScrollView scroll = new ScrollView(activity);
        LinearLayout rows = new LinearLayout(activity);
        rows.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(rows);
        Dialog sheet = Ui.sheet(activity, "Identify", scroll);
        int inset = activity.dp(12);
        for (String id : ids) {
            LinearLayout row = heading(activity, catalog, id);
            row.setBackground(new RippleDrawable(ColorStateList.valueOf(0x4478b6f2),
                    activity.panel(Ui.CONTROL, 12), null));
            row.setPadding(inset, inset, inset, inset);
            ImageView arrow = new ImageView(activity);
            arrow.setImageDrawable(Ui.icon(activity, "right", Ui.ACCENT, 18));
            row.addView(arrow);
            row.setFocusable(true);
            row.setOnClickListener(view -> {
                sheet.dismiss();
                choose.accept(id);
            });
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
            if (rows.getChildCount() > 0) params.topMargin = activity.dp(6);
            rows.addView(row, params);
        }
        return sheet;
    }
}
