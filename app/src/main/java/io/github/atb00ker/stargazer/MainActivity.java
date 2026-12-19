package io.github.atb00ker.stargazer;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.location.Location;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.TextureView;
import android.view.View;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.IOException;

public final class MainActivity extends Activity {
    private static final int REQUEST_CAMERA = 1;
    private static final int REQUEST_LOCATION = 2;
    static final int INK = 0xff0e1422;
    static final int SURFACE = 0xff192338;
    static final int PAPER = 0xfff2efe8;
    static final int MUTED = 0xffb7c2d6;
    static final int GOLD = 0xfff5cc88;

    private final Handler main = new Handler(Looper.getMainLooper());
    private FrameLayout root;
    private FrameLayout cameraScreen;
    private SkyView sky;
    private CameraPreview camera;
    private Button toggle;
    private TextView locationLabel;
    private TextView cameraStatus;
    private TextView skyStatus;
    private LinearLayout card;
    private GuideView guide;
    private Catalog catalog;
    private boolean catalogFailed;
    private boolean resumed;
    private boolean augment;
    private boolean cameraReady;
    private boolean havingLocation;
    private boolean cameraAsked;
    private String selection;
    private DeviceLocation deviceLocation;
    private LocationPicker locationPicker;
    private boolean findingLocation;
    private boolean resumeLocation;
    private boolean locationAsked;

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        root = new FrameLayout(this);
        root.setBackgroundColor(INK);
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            } else {
                applyLegacyInsets(view, insets);
            }
            return insets;
        });
        cameraScreen = new FrameLayout(this);
        root.addView(cameraScreen, fill());
        setContentView(root);

        TextureView preview = new TextureView(this);
        cameraScreen.addView(preview, fill());
        sky = new SkyView(this);
        sky.setVisibility(View.GONE);
        sky.setOnSelectionListener(this::showCard);
        sky.setStatusListener(message -> {
            skyStatus.setText(message);
            skyStatus.setVisibility(message.isEmpty() || !augment || !havingLocation ? View.GONE : View.VISIBLE);
        });
        cameraScreen.addView(sky, fill());
        camera = new CameraPreview(this, preview, new CameraPreview.Listener() {
            @Override public void lens(double horizontal, double vertical, int rotation) {
                sky.setCameraFov(horizontal, vertical);
                sky.setCameraRotation(rotation);
            }
            @Override public void status(String message) {
                cameraReady = message.isEmpty();
                cameraStatus.setText(message);
                cameraStatus.setVisibility(cameraReady ? View.GONE : View.VISIBLE);
                updateOverlay();
            }
        });

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.VERTICAL);
        top.setPadding(dp(16), dp(12), dp(16), 0);
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setPadding(dp(14), dp(10), dp(14), dp(10));
        header.setBackground(panel(0xeb0e1422, 16));
        TextView title = text("Stargazer", 23);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        header.addView(title);
        locationLabel = text("Choose an observing location", 13);
        locationLabel.setTextColor(MUTED);
        locationLabel.setMaxLines(2);
        locationLabel.setEllipsize(TextUtils.TruncateAt.END);
        header.addView(locationLabel);
        top.addView(header, new LinearLayout.LayoutParams(-1, -2));
        skyStatus = text("", 14);
        skyStatus.setTextColor(PAPER);
        skyStatus.setBackground(panel(0xeb192338, 14));
        skyStatus.setPadding(dp(12), dp(9), dp(12), dp(9));
        skyStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        skyStatus.setVisibility(View.GONE);
        LinearLayout.LayoutParams statusParams = new LinearLayout.LayoutParams(-1, -2);
        statusParams.topMargin = dp(8);
        top.addView(skyStatus, statusParams);
        cameraScreen.addView(top, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));

        cameraStatus = text("Opening camera…", 16);
        cameraStatus.setGravity(Gravity.CENTER);
        cameraStatus.setMinHeight(dp(48));
        cameraStatus.setPadding(dp(16), dp(14), dp(16), dp(14));
        cameraStatus.setBackground(panel(SURFACE, 16));
        cameraStatus.setOnClickListener(view -> requestCamera(true));
        FrameLayout.LayoutParams cameraMessage = new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER);
        cameraMessage.setMargins(dp(24), 0, dp(24), 0);
        cameraScreen.addView(cameraStatus, cameraMessage);

        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.VERTICAL);
        bottom.setPadding(dp(16), 0, dp(16), dp(12));
        card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(panel(SURFACE, 20));
        card.setPadding(dp(16), dp(14), dp(16), dp(10));
        card.setVisibility(View.GONE);
        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(-1, -2);
        cardParams.bottomMargin = dp(8);
        bottom.addView(card, cardParams);

        LinearLayout controls = new LinearLayout(this);
        controls.setBaselineAligned(false);
        controls.setPadding(dp(6), dp(6), dp(6), dp(6));
        controls.setBackground(panel(0xf2192338, 20));
        toggle = button("AR Off", () -> {
            augment = !augment;
            clearCard();
            updateOverlay();
            if (augment && !havingLocation) chooseLocation();
        });
        addControl(controls, toggle, 0);
        addControl(controls, button("Location", this::chooseLocation), 5);
        addControl(controls, button("Field Guide", () -> showGuide(null)), 5);
        bottom.addView(controls, new LinearLayout.LayoutParams(-1, -2));
        cameraScreen.addView(bottom, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));

        deviceLocation = new DeviceLocation(this, main);
        var prefs = getPreferences(MODE_PRIVATE);
        cameraAsked = prefs.getBoolean("cameraAsked", false);
        locationAsked = prefs.getBoolean("locationAsked", false);
        if (prefs.contains("latitude")) {
            setLocation(Double.longBitsToDouble(prefs.getLong("latitude", 0)),
                    Double.longBitsToDouble(prefs.getLong("longitude", 0)),
                    prefs.getString("locationName", "Saved coordinates"));
        }
        new Thread(() -> {
            try {
                Catalog loaded = Catalog.load(getAssets());
                runOnUiThread(() -> {
                    if (isDestroyed()) return;
                    catalog = loaded;
                    sky.setCatalog(loaded);
                    updateOverlay();
                });
            } catch (IOException | RuntimeException failure) {
                runOnUiThread(() -> {
                    if (isDestroyed()) return;
                    catalogFailed = true;
                    updateOverlay();
                });
            }
        }, "catalog-loader").start();
    }

    @SuppressWarnings("deprecation")
    private static void applyLegacyInsets(View view, WindowInsets insets) {
        view.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
    }

    @Override protected void onResume() {
        super.onResume();
        resumed = true;
        if (guide == null && locationPicker == null) requestCamera(false);
        if (resumeLocation) {
            resumeLocation = false;
            useGrantedLocation();
        }
    }

    @Override protected void onPause() {
        resumed = false;
        cameraReady = false;
        camera.stop();
        if (findingLocation && locationPicker != null) {
            locationPicker.report("GPS search paused. Tap to try again.", false);
        }
        stopPositioning();
        updateOverlay();
        super.onPause();
    }

    @Override public void onConfigurationChanged(Configuration configuration) {
        super.onConfigurationChanged(configuration);
        cameraScreen.post(camera::transform);
    }

    private void requestCamera(boolean explicit) {
        if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            camera.start();
        } else if (!cameraAsked || explicit && shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)) {
            cameraAsked = true;
            getPreferences(MODE_PRIVATE).edit().putBoolean("cameraAsked", true).apply();
            requestPermissions(new String[]{Manifest.permission.CAMERA}, REQUEST_CAMERA);
        } else if (explicit) {
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", getPackageName(), null)));
        } else {
            cameraStatus.setText(R.string.camera_required);
            cameraStatus.setVisibility(View.VISIBLE);
        }
    }

    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] grants) {
        super.onRequestPermissionsResult(request, permissions, grants);
        if (request == REQUEST_CAMERA && resumed && guide == null && locationPicker == null) requestCamera(false);
        if (request == REQUEST_LOCATION && locationPicker != null) {
            if (resumed) useGrantedLocation();
            else resumeLocation = true;
        }
    }

    private void updateOverlay() {
        toggle.setText(augment ? "AR On" : "AR Off");
        toggle.setSelected(augment);
        styleButton(toggle, augment);
        boolean active = augment && havingLocation && cameraReady && resumed && guide == null && locationPicker == null && catalog != null;
        sky.setVisibility(active ? View.VISIBLE : View.GONE);
        if (active) {
            sky.start();
            sky.setSelection(selection);
        } else {
            sky.stop();
            String message = !augment ? "" : catalogFailed ? "The bundled sky catalog could not be opened."
                    : !havingLocation ? "Set an observing location to align the sky."
                    : catalog == null ? "Opening sky catalog…" : "";
            skyStatus.setText(message);
            skyStatus.setVisibility(message.isEmpty() ? View.GONE : View.VISIBLE);
        }
    }

    private void chooseLocation() {
        if (locationPicker != null) return;
        cameraReady = false;
        camera.park();
        locationPicker = new LocationPicker(this);
        updateOverlay();
        locationPicker.setOnDismissListener(dialog -> {
            stopPositioning();
            resumeLocation = false;
            locationPicker = null;
            updateOverlay();
            if (resumed && guide == null) requestCamera(false);
        });
        locationPicker.show();
    }

    void requestDevicePosition() {
        if (findingLocation) {
            stopPositioning();
            locationPicker.report("GPS search stopped. Try again or choose a city.", false);
            return;
        }
        if (coarseGranted()) {
            useGrantedLocation();
        } else if (locationAsked
                && !shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_COARSE_LOCATION)) {
            showLocationAccess();
        } else {
            locationAsked = true;
            getPreferences(MODE_PRIVATE).edit().putBoolean("locationAsked", true).apply();
            requestPermissions(new String[]{Manifest.permission.ACCESS_COARSE_LOCATION,
                    Manifest.permission.ACCESS_FINE_LOCATION}, REQUEST_LOCATION);
        }
    }

    private boolean coarseGranted() {
        return checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    private void showLocationAccess() {
        new AlertDialog.Builder(this).setTitle("Location access")
                .setMessage("Enable location access for Stargazer in Android Settings, or choose a city.")
                .setPositiveButton("Open Settings", (dialog, button) ->
                        startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.fromParts("package", getPackageName(), null))))
                .setNegativeButton("Cancel", null).show();
    }

    private void useGrantedLocation() {
        if (locationPicker == null) return;
        if (!coarseGranted()) {
            locationPicker.report("Location access was declined. Search for a nearby city below.", false);
            return;
        }
        if (!deviceLocation.available()) {
            new AlertDialog.Builder(this).setTitle("Turn on device location")
                    .setMessage("Enable location in Android Settings to use GPS.")
                    .setPositiveButton("Open Settings", (dialog, button) ->
                            startActivity(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)))
                    .setNegativeButton("Cancel", null).show();
            return;
        }
        boolean precise = checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
        deviceLocation.start(precise, new DeviceLocation.Result() {
            @Override public void found(Location location) {
                if (locationPicker == null) return;
                String name = precise && location.getAccuracy() < 1_000
                        ? "Device location" : "Approximate device location";
                getPreferences(MODE_PRIVATE).edit().remove("latitude").remove("longitude")
                        .remove("locationName").apply();
                setLocation(location.getLatitude(), location.getLongitude(), name);
                locationPicker.dismiss();
            }

            @Override public void status(String message, boolean waiting) {
                findingLocation = waiting;
                if (locationPicker != null) locationPicker.report(message, waiting);
            }
        });
    }

    void manualLocation() {
        LinearLayout fields = new LinearLayout(this);
        fields.setOrientation(LinearLayout.VERTICAL);
        fields.setPadding(dp(20), 0, dp(20), 0);
        EditText latitude = coordinate("Latitude in degrees (south is negative)");
        EditText longitude = coordinate("Longitude in degrees (west is negative)");
        fields.addView(latitude);
        fields.addView(longitude);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Enter coordinates").setView(fields)
                .setPositiveButton("Use location", null).setNegativeButton("Cancel", null).create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            double lat = parseCoordinate(latitude, 90);
            double lon = parseCoordinate(longitude, 180);
            if (!Double.isFinite(lat) || !Double.isFinite(lon)) return;
            saveLocation(lat, lon, "Saved coordinates");
            dialog.dismiss();
        }));
        dialog.show();
    }

    private EditText coordinate(String hint) {
        EditText input = new EditText(this);
        input.setHint(hint);
        input.setSingleLine();
        input.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL | InputType.TYPE_NUMBER_FLAG_SIGNED);
        return input;
    }

    private static double parseCoordinate(EditText input, int maximum) {
        try {
            double value = Double.parseDouble(input.getText().toString().trim().replace(',', '.'));
            if (Double.isFinite(value) && Math.abs(value) <= maximum) return value;
        } catch (NumberFormatException ignored) { }
        input.setError("Enter a number from −" + maximum + " to " + maximum);
        return Double.NaN;
    }

    private void stopPositioning() {
        deviceLocation.stop();
        findingLocation = false;
    }

    void saveLocation(double latitude, double longitude, String name) {
        getPreferences(MODE_PRIVATE).edit().putLong("latitude", Double.doubleToLongBits(latitude))
                .putLong("longitude", Double.doubleToLongBits(longitude)).putString("locationName", name).apply();
        setLocation(latitude, longitude, name);
        if (locationPicker != null) locationPicker.dismiss();
    }

    private void setLocation(double latitude, double longitude, String name) {
        havingLocation = true;
        locationLabel.setText(name);
        sky.setLocation(latitude, longitude);
        updateOverlay();
    }

    private void showCard(String id) {
        if (id == null) {
            clearCard();
            return;
        }
        if (catalog == null || !augment) return;
        selection = id;
        sky.setSelection(id);
        card.removeAllViews();
        TextView heading = text(catalog.title(id), 22);
        if (android.os.Build.VERSION.SDK_INT >= 28) heading.setAccessibilityHeading(true);
        card.addView(heading);
        Catalog.Constellation constellation = catalog.constellationIndex.get(id);
        String summary;
        if (constellation != null) {
            summary = constellation.name + " · " + constellation.abbreviation;
        } else {
            Catalog.Star star = catalog.starIndex.get(Integer.parseInt(id));
            summary = "HIP " + star.hip + " · " + catalog.constellationIndex.get(star.abbreviation).latin;
        }
        TextView detail = text(summary, 15);
        detail.setTextColor(MUTED);
        card.addView(detail);
        String entry = catalog.entryText(getAssets(), id);
        int end = entry.indexOf(". ");
        if (end < 0) end = entry.indexOf('\n');
        if (end > 0) {
            TextView excerpt = text(entry.substring(0, end + 1).trim(), 15);
            excerpt.setPadding(0, dp(8), 0, dp(6));
            excerpt.setMaxLines(3);
            excerpt.setEllipsize(TextUtils.TruncateAt.END);
            card.addView(excerpt);
        }
        LinearLayout actions = new LinearLayout(this);
        Button read = button("Read Entry", () -> showGuide(id));
        styleButton(read, true);
        addControl(actions, read, 0);
        addControl(actions, button("Dismiss", this::clearCard), 6);
        card.addView(actions);
        card.setVisibility(View.VISIBLE);
        card.announceForAccessibility(heading.getText());
    }

    private void clearCard() {
        selection = null;
        sky.setSelection(null);
        card.setVisibility(View.GONE);
    }

    private void showGuide(String id) {
        if (catalog == null) {
            new AlertDialog.Builder(this).setMessage(catalogFailed ? "The bundled field guide could not be opened."
                    : "The field guide is opening.").setPositiveButton("OK", null).show();
            return;
        }
        stopPositioning();
        cameraReady = false;
        camera.park();
        cameraScreen.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        guide = new GuideView(this, catalog, id, this::closeGuide);
        root.addView(guide, fill());
        updateOverlay();
    }

    private void closeGuide() {
        root.removeView(guide);
        guide = null;
        cameraScreen.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);
        updateOverlay();
        if (resumed) requestCamera(false);
    }

    @Override public void onBackPressed() {
        if (guide != null) guide.back();
        else if (selection != null) clearCard();
        else super.onBackPressed();
    }

    int dp(int pixels) {
        return Math.round(pixels * getResources().getDisplayMetrics().density);
    }

    TextView text(String value, int size) {
        TextView text = new TextView(this);
        text.setText(value);
        text.setTextSize(size);
        text.setTextColor(PAPER);
        text.setGravity(Gravity.START);
        return text;
    }

    Button button(String label, Runnable action) {
        Button button = new Button(this);
        button.setText(label);
        button.setAllCaps(false);
        button.setTextSize(14);
        button.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        button.setLetterSpacing(0);
        button.setGravity(Gravity.CENTER);
        button.setPadding(dp(7), dp(6), dp(7), dp(6));
        button.setMinWidth(dp(48));
        button.setMinimumWidth(dp(48));
        styleButton(button, false);
        button.setMinHeight(dp(48));
        button.setMinimumHeight(dp(48));
        button.setOnClickListener(view -> action.run());
        return button;
    }

    GradientDrawable panel(int color, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(radius));
        return shape;
    }

    void styleButton(Button button, boolean primary) {
        button.setTextColor(primary ? INK : PAPER);
        GradientDrawable surface = panel(primary ? GOLD : 0xff27344c, 13);
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x447e8ba0), surface, null));
    }

    private void addControl(LinearLayout row, Button button, int gap) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -1, 1);
        params.setMarginStart(dp(gap));
        row.addView(button, params);
    }

    private static FrameLayout.LayoutParams fill() {
        return new FrameLayout.LayoutParams(-1, -1);
    }
}
