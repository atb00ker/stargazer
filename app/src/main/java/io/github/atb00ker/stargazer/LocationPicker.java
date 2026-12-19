package io.github.atb00ker.stargazer;

import android.app.Dialog;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

final class LocationPicker extends Dialog {
    private final MainActivity activity;
    private FrameLayout stage;
    private LinearLayout places;
    private ScrollView coordinates;
    private Button device;
    private Button settings;
    private LinearLayout finding;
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
        stage = new FrameLayout(activity);
        stage.setBackgroundColor(MainActivity.INK);
        places = screen();
        places.addView(heading("Observing Location", "Close", this::dismiss));

        String current = activity.locationName();
        if (current != null) {
            TextView selected = activity.text(current, 15);
            selected.setTextColor(MainActivity.GOLD);
            places.addView(selected, fullWidth(6, 0));
        }

        device = activity.button("Use Device Location", activity::requestDevicePosition);
        activity.styleButton(device, true);
        places.addView(device, fullWidth(14, 0));
        finding = new LinearLayout(activity);
        finding.setGravity(Gravity.CENTER_VERTICAL);
        finding.setVisibility(View.GONE);
        ProgressBar spinner = new ProgressBar(activity, null, android.R.attr.progressBarStyleSmall);
        spinner.setIndeterminateTintList(ColorStateList.valueOf(MainActivity.GOLD));
        spinner.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        finding.addView(spinner, new LinearLayout.LayoutParams(activity.dp(22), activity.dp(22)));
        TextView findingTitle = activity.text("Finding Location…", 16);
        findingTitle.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        findingTitle.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        LinearLayout.LayoutParams findingText = new LinearLayout.LayoutParams(-2, -2);
        findingText.setMarginStart(activity.dp(10));
        finding.addView(findingTitle, findingText);
        places.addView(finding, fullWidth(12, 0));
        status = activity.text("Find your position with GPS or choose a nearby city from the offline list.", 14);
        status.setTextColor(MainActivity.MUTED);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        places.addView(status, fullWidth(8, 14));
        settings = activity.button("Location Settings", () -> { });
        settings.setVisibility(View.GONE);
        places.addView(settings, fullWidth(0, 12));

        search = input("Search for a city");
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        search.setOnEditorActionListener((view, action, event) -> {
            if (action != EditorInfo.IME_ACTION_SEARCH) return false;
            hideKeyboard(view);
            return true;
        });
        places.addView(search, fullWidth(0, 6));

        empty = activity.text("Opening offline city list…", 14);
        empty.setTextColor(MainActivity.MUTED);
        empty.setGravity(Gravity.CENTER);
        empty.setPadding(activity.dp(10), activity.dp(8), activity.dp(10), activity.dp(8));
        places.addView(empty, fullWidth(8, 0));

        ListView list = new ListView(activity);
        list.setDivider(new ColorDrawable(0xff29374e));
        list.setDividerHeight(activity.dp(1));
        places.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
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
                hideKeyboard(search);
                activity.saveLocation(city.latitude, city.longitude, city.label);
            }
        });
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence value, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence value, int start, int before, int count) { refresh(); }
            @Override public void afterTextChanged(Editable value) { }
        });

        places.addView(activity.button("Enter Coordinates Manually", this::showCoordinates), fullWidth(4, 0));
        stage.addView(places, new FrameLayout.LayoutParams(-1, -1));
        setContentView(stage);
        Window window = getWindow();
        window.setLayout(-1, -1);
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.setStatusBarColor(MainActivity.INK);
        window.setNavigationBarColor(MainActivity.INK);
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                | WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        places.requestFocus();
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

    private LinearLayout screen() {
        LinearLayout content = new LinearLayout(activity);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setBackgroundColor(MainActivity.INK);
        content.setPadding(activity.dp(18), activity.dp(8), activity.dp(18), activity.dp(12));
        content.setFocusableInTouchMode(true);
        return content;
    }

    private LinearLayout heading(String name, String action, Runnable callback) {
        LinearLayout row = new LinearLayout(activity);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = activity.text(name, 24);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        if (android.os.Build.VERSION.SDK_INT >= 28) title.setAccessibilityHeading(true);
        row.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        row.addView(activity.button(action, callback));
        return row;
    }

    private EditText input(String hint) {
        EditText field = new EditText(activity);
        field.setId(View.generateViewId());
        field.setSingleLine(true);
        field.setTextColor(MainActivity.PAPER);
        field.setHintTextColor(MainActivity.MUTED);
        field.setHint(hint);
        field.setTextSize(17);
        field.setMinHeight(activity.dp(52));
        field.setPadding(activity.dp(14), activity.dp(8), activity.dp(14), activity.dp(8));
        field.setBackground(activity.panel(MainActivity.SURFACE, 14));
        return field;
    }

    private void showCoordinates() {
        hideKeyboard(search);
        activity.pauseLocationSearch();
        LinearLayout form = screen();
        form.addView(heading("Enter Coordinates", "Back", this::closeCoordinates));
        TextView intro = activity.text("Use decimal degrees to set the sky for a specific location.", 15);
        intro.setTextColor(MainActivity.MUTED);
        form.addView(intro, fullWidth(10, 8));
        EditText latitude = coordinateField(form, "Latitude", "e.g. −33.87", "South is negative.");
        EditText longitude = coordinateField(form, "Longitude", "e.g. 151.21", "West is negative.");
        latitude.setImeOptions(EditorInfo.IME_ACTION_NEXT);
        latitude.setNextFocusForwardId(longitude.getId());
        longitude.setImeOptions(EditorInfo.IME_ACTION_DONE);
        Runnable save = () -> {
            double lat = Coordinates.parse(latitude.getText().toString(), 90);
            double lon = Coordinates.parse(longitude.getText().toString(), 180);
            if (!Double.isFinite(lat)) latitude.setError("Enter a latitude from −90 to 90.");
            if (!Double.isFinite(lon)) longitude.setError("Enter a longitude from −180 to 180.");
            if (!Double.isFinite(lat) || !Double.isFinite(lon)) return;
            hideKeyboard(longitude);
            activity.saveLocation(lat, lon, "Saved Coordinates");
        };
        longitude.setOnEditorActionListener((view, action, event) -> {
            if (action != EditorInfo.IME_ACTION_DONE) return false;
            save.run();
            return true;
        });
        Button use = activity.button("Use Location", save);
        activity.styleButton(use, true);
        form.addView(use, fullWidth(22, 12));

        coordinates = new ScrollView(activity);
        coordinates.setFillViewport(true);
        coordinates.addView(form, new ScrollView.LayoutParams(-1, -2));
        places.setVisibility(View.GONE);
        stage.addView(coordinates, new FrameLayout.LayoutParams(-1, -1));
        form.requestFocus();
    }

    private EditText coordinateField(LinearLayout form, String name, String example, String hint) {
        EditText field = input(example);
        field.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL | InputType.TYPE_NUMBER_FLAG_SIGNED);
        TextView label = activity.text(name, 16);
        label.setLabelFor(field.getId());
        form.addView(label, fullWidth(16, 6));
        form.addView(field, fullWidth(0, 3));
        TextView help = activity.text(hint, 14);
        help.setTextColor(MainActivity.MUTED);
        form.addView(help, fullWidth(2, 0));
        return field;
    }

    private void closeCoordinates() {
        hideKeyboard(coordinates);
        stage.removeView(coordinates);
        coordinates = null;
        places.setVisibility(View.VISIBLE);
        places.requestFocus();
    }

    @Override public void onBackPressed() {
        if (coordinates != null) closeCoordinates();
        else super.onBackPressed();
    }

    private void hideKeyboard(View view) {
        activity.getSystemService(InputMethodManager.class).hideSoftInputFromWindow(view.getWindowToken(), 0);
    }

    void report(String message, boolean waiting) {
        status.setText(message);
        finding.setVisibility(waiting ? View.VISIBLE : View.GONE);
        settings.setVisibility(View.GONE);
        device.setText(waiting ? R.string.stop_gps_search : R.string.use_device_location);
        device.setOnClickListener(view -> activity.requestDevicePosition());
    }

    void requireDeviceSettings(String message, Runnable action) {
        report(message + " You can also select a city below.", false);
        device.setText(R.string.enable_device_location);
        device.setOnClickListener(view -> action.run());
    }

    void offerSettings(String label, Runnable action) {
        settings.setText(label);
        settings.setOnClickListener(view -> action.run());
        settings.setVisibility(View.VISIBLE);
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
