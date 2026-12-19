package io.github.atb00ker.stargazer;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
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
import android.view.Gravity;
import android.view.TextureView;
import android.view.View;
import android.view.WindowInsets;
import android.widget.Button;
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
    private SetupView setup;
    private SkyView sky;
    private CameraPreview camera;
    private Button toggle;
    private String locationName;
    private LinearLayout cameraNotice;
    private Button cameraAction;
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
    private boolean cameraMode;
    private boolean cameraPermissionBlocked;
    private String selection;
    private DeviceLocation deviceLocation;
    private LocationPicker locationPicker;
    private boolean findingLocation;
    private boolean resumeLocation;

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
        cameraScreen.setVisibility(View.GONE);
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
            @Override public void status(String message, boolean retry) {
                cameraReady = message.isEmpty();
                cameraStatus.setText(message);
                cameraNotice.setVisibility(cameraReady ? View.GONE : View.VISIBLE);
                cameraAction.setVisibility(retry ? View.VISIBLE : View.GONE);
                updateOverlay();
            }
        });

        skyStatus = text("", 14);
        skyStatus.setTextColor(PAPER);
        skyStatus.setBackground(panel(0xeb192338, 14));
        skyStatus.setPadding(dp(12), dp(9), dp(12), dp(9));
        skyStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        skyStatus.setVisibility(View.GONE);
        FrameLayout.LayoutParams statusParams = new FrameLayout.LayoutParams(-1, -2, Gravity.TOP);
        statusParams.setMargins(dp(16), dp(12), dp(16), 0);
        cameraScreen.addView(skyStatus, statusParams);

        cameraNotice = new LinearLayout(this);
        cameraNotice.setOrientation(LinearLayout.VERTICAL);
        cameraNotice.setBackground(panel(SURFACE, 16));
        cameraNotice.setPadding(dp(16), dp(14), dp(16), dp(12));
        cameraStatus = text("Opening camera…", 16);
        cameraStatus.setGravity(Gravity.CENTER);
        cameraStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        cameraNotice.addView(cameraStatus, new LinearLayout.LayoutParams(-1, -2));
        cameraAction = button(getString(R.string.retry_camera), this::resumeCameraIfReady);
        styleButton(cameraAction, true);
        LinearLayout.LayoutParams retryRow = new LinearLayout.LayoutParams(-1, -2);
        retryRow.topMargin = dp(8);
        cameraNotice.addView(cameraAction, retryRow);
        cameraAction.setVisibility(View.GONE);
        FrameLayout.LayoutParams cameraMessage = new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER);
        cameraMessage.setMargins(dp(24), 0, dp(24), 0);
        cameraScreen.addView(cameraNotice, cameraMessage);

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

        setup = new SetupView(this, this::requestCameraPermission, this::chooseLocation,
                this::openCamera, () -> showGuide(null));
        root.addView(setup, fill());
        deviceLocation = new DeviceLocation(this, main);
        var prefs = getPreferences(MODE_PRIVATE);
        if (prefs.contains("latitude")) {
            setLocation(Double.longBitsToDouble(prefs.getLong("latitude", 0)),
                    Double.longBitsToDouble(prefs.getLong("longitude", 0)),
                    prefs.getString("locationName", "Saved Coordinates"));
        }
        refreshSetup();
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
        refreshSetup();
        resumeCameraIfReady();
        if (resumeLocation) {
            resumeLocation = false;
            requestDevicePosition();
        }
    }

    @Override protected void onPause() {
        resumed = false;
        cameraReady = false;
        camera.stop();
        if (guide != null) guide.pauseNarration();
        pauseLocationSearch();
        updateOverlay();
        super.onPause();
    }

    @Override public void onConfigurationChanged(Configuration configuration) {
        super.onConfigurationChanged(configuration);
        cameraScreen.post(camera::transform);
    }

    private boolean cameraGranted() {
        return checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED;
    }

    private void requestCameraPermission() {
        if (cameraGranted()) {
            refreshSetup();
        } else {
            requestPermissions(new String[]{Manifest.permission.CAMERA}, REQUEST_CAMERA);
        }
    }

    private void refreshSetup() {
        boolean granted = cameraGranted();
        if (granted) cameraPermissionBlocked = false;
        setup.render(granted, locationName, cameraPermissionBlocked);
    }

    private void openCamera() {
        if (!cameraGranted() || !havingLocation) {
            refreshSetup();
            return;
        }
        cameraMode = true;
        setup.setVisibility(View.GONE);
        cameraScreen.setVisibility(View.VISIBLE);
        resumeCameraIfReady();
        updateOverlay();
    }

    private void resumeCameraIfReady() {
        if (!resumed || !cameraMode || guide != null || locationPicker != null) return;
        if (cameraGranted() && havingLocation) camera.start();
        else returnToSetup();
    }

    private void returnToSetup() {
        cameraMode = false;
        cameraReady = false;
        camera.stop();
        clearCard();
        cameraScreen.setVisibility(View.GONE);
        setup.setVisibility(View.VISIBLE);
        refreshSetup();
        updateOverlay();
    }

    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] grants) {
        super.onRequestPermissionsResult(request, permissions, grants);
        if (request == REQUEST_CAMERA) {
            cameraPermissionBlocked = grants.length > 0 && grants[0] != PackageManager.PERMISSION_GRANTED
                    && !shouldShowRequestPermissionRationale(Manifest.permission.CAMERA);
            refreshSetup();
        }
        if (request == REQUEST_LOCATION && locationPicker != null) {
            if (!coarseGranted()) {
                locationPicker.report("Location access is off. Try again or choose a nearby city.", false);
                if (grants.length > 0 && !shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_COARSE_LOCATION)) {
                    locationPicker.offerSettings("Location Permission Settings", this::openAppSettings);
                }
            } else if (resumed) useGrantedLocation();
            else resumeLocation = true;
        }
    }

    private void updateOverlay() {
        toggle.setText(augment ? "AR On" : "AR Off");
        toggle.setSelected(augment);
        styleButton(toggle, augment);
        boolean active = cameraMode && augment && havingLocation && cameraReady && resumed && guide == null && locationPicker == null && catalog != null;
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
        if (cameraMode) camera.park();
        locationPicker = new LocationPicker(this);
        updateOverlay();
        locationPicker.setOnDismissListener(dialog -> {
            stopPositioning();
            resumeLocation = false;
            locationPicker = null;
            updateOverlay();
            refreshSetup();
            resumeCameraIfReady();
        });
        locationPicker.show();
        String problem = deviceLocation.settingsProblem();
        if (problem != null) requireDeviceSettings(problem);
    }

    void requestDevicePosition() {
        if (locationPicker == null) return;
        if (findingLocation) {
            stopPositioning();
            locationPicker.report("GPS search stopped. Try again or choose a city.", false);
            return;
        }
        String problem = deviceLocation.settingsProblem();
        if (problem != null) {
            requireDeviceSettings(problem);
            return;
        }
        if (!deviceLocation.supported()) {
            locationPicker.report("Device location is unavailable. Choose a nearby city.", false);
            return;
        }
        if (coarseGranted()) {
            useGrantedLocation();
        } else {
            requestPermissions(new String[]{Manifest.permission.ACCESS_COARSE_LOCATION,
                    Manifest.permission.ACCESS_FINE_LOCATION}, REQUEST_LOCATION);
        }
    }

    private boolean coarseGranted() {
        return checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    void openAppSettings() {
        startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", getPackageName(), null)));
    }

    private void useGrantedLocation() {
        if (locationPicker == null) return;
        if (!coarseGranted()) {
            locationPicker.report("Location access was declined. Search for a nearby city below.", false);
            return;
        }
        boolean precise = checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
        deviceLocation.start(precise, new DeviceLocation.Result() {
            @Override public void found(Location location) {
                if (locationPicker == null) return;
                String name = precise && location.getAccuracy() < 1_000
                        ? "Device Location" : "Approximate Device Location";
                getPreferences(MODE_PRIVATE).edit().remove("latitude").remove("longitude")
                        .remove("locationName").apply();
                setLocation(location.getLatitude(), location.getLongitude(), name);
                locationPicker.dismiss();
            }

            @Override public void status(String message, boolean waiting) {
                findingLocation = waiting;
                if (locationPicker != null) locationPicker.report(message, waiting);
            }

            @Override public void settingsRequired(String message) {
                requireDeviceSettings(message);
            }
        });
    }

    private void requireDeviceSettings(String message) {
        findingLocation = false;
        if (locationPicker == null) return;
        locationPicker.requireDeviceSettings(message, () -> {
            if (deviceLocation.settingsProblem() == null) {
                requestDevicePosition();
                return;
            }
            resumeLocation = true;
            try {
                startActivity(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS));
            } catch (ActivityNotFoundException unavailable) {
                resumeLocation = false;
                locationPicker.report("Open Location in Android Settings, or choose a city here.", false);
            }
        });
    }

    void pauseLocationSearch() {
        if (findingLocation && locationPicker != null) {
            locationPicker.report("GPS search paused. Tap to try again.", false);
        }
        stopPositioning();
    }

    String locationName() {
        return locationName;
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
        locationName = name;
        sky.setLocation(latitude, longitude);
        refreshSetup();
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
        if (cameraMode) camera.park();
        setup.setVisibility(View.GONE);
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
        if (cameraMode) resumeCameraIfReady();
        else {
            setup.setVisibility(View.VISIBLE);
            refreshSetup();
        }
    }

    @Override public void onBackPressed() {
        if (guide != null) guide.back();
        else if (selection != null) clearCard();
        else if (cameraMode) returnToSetup();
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
