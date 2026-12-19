package io.github.atb00ker.stargazer;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

final class LocationPicker extends Dialog {
    private final MainActivity activity;
    private Button device;
    private TextView status;
    private TextView empty;
    private EditText search;
    private ArrayAdapter<CitySearch.City> results;
    private CitySearch cities;
    private boolean failed;

    LocationPicker(MainActivity activity) {
        super(activity);
        this.activity = activity;
    }

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout screen = new LinearLayout(activity);
        screen.setOrientation(LinearLayout.VERTICAL);
        screen.setBackgroundColor(MainActivity.INK);
        screen.setPadding(activity.dp(18), activity.dp(8), activity.dp(18), activity.dp(8));
        screen.setFocusableInTouchMode(true);

        LinearLayout row = new LinearLayout(activity);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = activity.text("Observing location", 24);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        if (android.os.Build.VERSION.SDK_INT >= 28) title.setAccessibilityHeading(true);
        row.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        row.addView(activity.button("Close", this::dismiss));
        screen.addView(row);

        device = activity.button("Use Device Location", activity::requestDevicePosition);
        activity.styleButton(device, true);
        screen.addView(device, fullWidth(14, 0));
        status = activity.text("Find your position with GPS or choose a nearby city from the offline list.", 14);
        status.setTextColor(MainActivity.MUTED);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        screen.addView(status, fullWidth(8, 14));

        search = new EditText(activity);
        search.setSingleLine(true);
        search.setTextColor(MainActivity.PAPER);
        search.setHintTextColor(MainActivity.MUTED);
        search.setHint("Search for a city");
        search.setTextSize(17);
        search.setMinHeight(activity.dp(52));
        search.setPadding(activity.dp(14), activity.dp(8), activity.dp(14), activity.dp(8));
        search.setBackground(activity.panel(MainActivity.SURFACE, 14));
        screen.addView(search, fullWidth(0, 6));

        empty = activity.text("Opening offline city list…", 14);
        empty.setTextColor(MainActivity.MUTED);
        empty.setGravity(Gravity.CENTER);
        empty.setPadding(activity.dp(10), activity.dp(8), activity.dp(10), activity.dp(8));
        screen.addView(empty, fullWidth(8, 0));

        ListView list = new ListView(activity);
        list.setDivider(new ColorDrawable(0xff29374e));
        list.setDividerHeight(activity.dp(1));
        screen.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        results = new ArrayAdapter<>(activity, android.R.layout.simple_list_item_1, new ArrayList<>()) {
            @Override public View getView(int position, View recycled, ViewGroup parent) {
                CityRow row = recycled instanceof CityRow ? (CityRow) recycled : new CityRow();
                row.bind(getItem(position));
                return row;
            }
        };
        results.setNotifyOnChange(false);
        list.setAdapter(results);
        list.setOnItemClickListener((parent, view, position, id) -> {
            CitySearch.City city = results.getItem(position);
            if (city != null) {
                activity.getSystemService(InputMethodManager.class).hideSoftInputFromWindow(search.getWindowToken(), 0);
                activity.saveLocation(city.latitude, city.longitude, city.label);
            }
        });
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence value, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence value, int start, int before, int count) { refresh(); }
            @Override public void afterTextChanged(Editable value) { }
        });

        screen.addView(activity.button("Enter Coordinates Manually", () -> {
            dismiss();
            activity.manualLocation();
        }), fullWidth(4, 0));

        setContentView(screen);
        Window window = getWindow();
        window.setLayout(-1, -1);
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.setStatusBarColor(MainActivity.INK);
        window.setNavigationBarColor(MainActivity.INK);
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                | WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        screen.requestFocus();
        new Thread(() -> {
            CitySearch loaded = null;
            try {
                loaded = CitySearch.load(activity.getAssets());
            } catch (IOException ignored) { }
            CitySearch indexed = loaded;
            activity.runOnUiThread(() -> {
                if (!isShowing()) return;
                cities = indexed;
                failed = indexed == null;
                refresh();
            });
        }, "city-list-loader").start();
    }

    void report(String message, boolean waiting) {
        status.setText(message);
        device.setText(waiting ? "Stop GPS Search" : "Use Device Location");
    }

    private void refresh() {
        String query = search.getText().toString().trim();
        List<CitySearch.City> matches = cities == null || query.isEmpty() ? java.util.Collections.emptyList() : cities.search(query);
        results.setNotifyOnChange(false);
        results.clear();
        results.addAll(matches);
        results.notifyDataSetChanged();
        empty.setVisibility(matches.isEmpty() ? View.VISIBLE : View.GONE);
        empty.setText(failed ? "The offline city list could not be opened."
                : cities == null ? "Opening offline city list…"
                : query.isEmpty() ? "Type a city name. Add a country or region to narrow the results."
                : "No match. Try a nearby larger city or a different spelling.");
    }

    private final class CityRow extends LinearLayout {
        private final TextView name = activity.text("", 17);
        private final TextView region = activity.text("", 14);

        CityRow() {
            super(activity);
            setOrientation(VERTICAL);
            setGravity(Gravity.CENTER_VERTICAL);
            setMinimumHeight(activity.dp(60));
            setPaddingRelative(activity.dp(10), activity.dp(8), activity.dp(10), activity.dp(8));
            name.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            region.setTextColor(MainActivity.MUTED);
            name.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            region.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            addView(name);
            addView(region);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        }

        void bind(CitySearch.City city) {
            String[] parts = city.label.split(", ", 2);
            name.setText(parts[0]);
            String area = parts.length > 1 ? parts[1] : "";
            if (area.startsWith(parts[0] + ", ")) area = area.substring(parts[0].length() + 2);
            region.setText(area);
            region.setVisibility(area.isEmpty() ? GONE : VISIBLE);
            setContentDescription(city.label);
        }
    }

    private LinearLayout.LayoutParams fullWidth(int top, int bottom) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = activity.dp(top);
        params.bottomMargin = activity.dp(bottom);
        return params;
    }
}
