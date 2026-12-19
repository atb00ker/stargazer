package io.github.atb00ker.stargazer;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.location.Location;
import android.location.LocationManager;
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
    private static final int SURFACE_COLOR = 0xff20211e;
    private static final int TEXT_COLOR = 0xfff5efe4;

    private final Handler main = new Handler(Looper.getMainLooper());
    private FrameLayout root;
    private FrameLayout cameraScreen;
    private SkyView sky;
    private CameraPreview camera;
    private Button toggle;
    private Button locationButton;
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
    private Object positioning;
    private LocationManager locations;
    private android.location.LocationListener locationListener;

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        root = new FrameLayout(this);
        root.setBackgroundColor(0xff131412);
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
        top.setPadding(dp(12), dp(8), dp(12), 0);
        LinearLayout controls = new LinearLayout(this);
        toggle = button("AR off", () -> {
            augment = !augment;
            clearCard();
            updateOverlay();
            if (augment && !havingLocation) chooseLocation();
        });
        locationButton = button("Location", this::chooseLocation);
        controls.addView(toggle);
        controls.addView(locationButton);
        controls.addView(button("Field guide", () -> showGuide(null)));
        android.widget.HorizontalScrollView controlScroll = new android.widget.HorizontalScrollView(this);
        controlScroll.setHorizontalScrollBarEnabled(false);
        controlScroll.addView(controls);
        top.addView(controlScroll);
        skyStatus = text("", 14);
        skyStatus.setBackgroundColor(SURFACE_COLOR);
        skyStatus.setPadding(dp(12), dp(8), dp(12), dp(8));
        skyStatus.setVisibility(View.GONE);
        top.addView(skyStatus, new LinearLayout.LayoutParams(-1, -2));
        cameraScreen.addView(top, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));

        cameraStatus = text("Opening camera…", 16);
        cameraStatus.setPadding(dp(16), dp(14), dp(16), dp(14));
        cameraStatus.setBackgroundColor(SURFACE_COLOR);
        cameraStatus.setOnClickListener(view -> requestCamera(true));
        cameraScreen.addView(cameraStatus, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));

        card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundColor(SURFACE_COLOR);
        card.setPadding(dp(16), dp(12), dp(16), dp(8));
        card.setVisibility(View.GONE);
        cameraScreen.addView(card, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));

        var prefs = getPreferences(MODE_PRIVATE);
        cameraAsked = prefs.getBoolean("cameraAsked", false);
        if (prefs.contains("latitude")) {
            setLocation(Double.longBitsToDouble(prefs.getLong("latitude", 0)),
                    Double.longBitsToDouble(prefs.getLong("longitude", 0)));
        }
        locations = getSystemService(LocationManager.class);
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
        if (guide == null) requestCamera(false);
    }

    @Override protected void onPause() {
        resumed = false;
        cameraReady = false;
        camera.stop();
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
        if (request == REQUEST_CAMERA && resumed && guide == null) requestCamera(false);
        if (request == REQUEST_LOCATION && resumed) {
            if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                locate();
            } else {
                manualLocation();
            }
        }
    }

    private void updateOverlay() {
        toggle.setText(augment ? "AR on" : "AR off");
        boolean active = augment && havingLocation && cameraReady && resumed && guide == null && catalog != null;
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
        if (positioning != null) {
            stopPositioning();
            manualLocation();
            return;
        }
        new AlertDialog.Builder(this).setTitle("Observing location")
                .setMessage("Use device GPS or enter coordinates. GPS can take longer to find a position offline.")
                .setPositiveButton("Use GPS", (dialog, which) -> {
                    if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                        locate();
                    } else {
                        requestPermissions(new String[]{Manifest.permission.ACCESS_COARSE_LOCATION,
                                Manifest.permission.ACCESS_FINE_LOCATION}, REQUEST_LOCATION);
                    }
                })
                .setNeutralButton("Enter coordinates", (dialog, which) -> manualLocation())
                .setNegativeButton("Cancel", null).show();
    }

    private void manualLocation() {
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
            getPreferences(MODE_PRIVATE).edit().putLong("latitude", Double.doubleToLongBits(lat))
                    .putLong("longitude", Double.doubleToLongBits(lon)).apply();
            setLocation(lat, lon);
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

    @SuppressLint("MissingPermission")
    private void locate() {
        stopPositioning();
        if (!locations.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
            manualLocation();
            return;
        }
        positioning = new Object();
        locationButton.setText(R.string.enter_location);
        Object attempt = positioning;
        locationListener = new android.location.LocationListener() {
            @Override public void onLocationChanged(Location fix) {
                if (positioning == attempt && fix.getElapsedRealtimeNanos() > 0
                        && android.os.SystemClock.elapsedRealtimeNanos() - fix.getElapsedRealtimeNanos() < 120_000_000_000L) {
                    stopPositioning();
                    setLocation(fix.getLatitude(), fix.getLongitude());
                }
            }
            @Override public void onProviderEnabled(String provider) { }
            @Override public void onProviderDisabled(String provider) {
                if (positioning == attempt) {
                    stopPositioning();
                    manualLocation();
                }
            }
            @Override public void onStatusChanged(String provider, int status, Bundle extras) { }
        };
        try {
            locations.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1_000, 0, locationListener, main.getLooper());
        } catch (SecurityException | IllegalArgumentException unavailable) {
            stopPositioning();
            manualLocation();
            return;
        }
        main.postDelayed(() -> {
            if (positioning != attempt) return;
            stopPositioning();
            new AlertDialog.Builder(this).setMessage("GPS has not found a recent position.")
                    .setPositiveButton("Enter coordinates", (dialog, button) -> manualLocation())
                    .setNegativeButton("Cancel", null).show();
        }, 20_000);
    }

    private void stopPositioning() {
        if (locationListener != null) locations.removeUpdates(locationListener);
        positioning = null;
        locationListener = null;
        locationButton.setText(R.string.location);
    }

    private void setLocation(double latitude, double longitude) {
        havingLocation = true;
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
        card.addView(text(summary, 16));
        String entry = catalog.entryText(getAssets(), id);
        int end = entry.indexOf(". ");
        if (end < 0) end = entry.indexOf('\n');
        if (end > 0) card.addView(text(entry.substring(0, end + 1).trim(), 15));
        LinearLayout actions = new LinearLayout(this);
        actions.addView(button("Read entry", () -> showGuide(id)));
        actions.addView(button("Dismiss", this::clearCard));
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
        text.setTextColor(TEXT_COLOR);
        return text;
    }

    Button button(String label, Runnable action) {
        Button button = new Button(this);
        button.setText(label);
        button.setAllCaps(false);
        button.setMinHeight(dp(48));
        button.setMinimumHeight(dp(48));
        button.setOnClickListener(view -> action.run());
        return button;
    }

    private static FrameLayout.LayoutParams fill() {
        return new FrameLayout.LayoutParams(-1, -1);
    }
}
