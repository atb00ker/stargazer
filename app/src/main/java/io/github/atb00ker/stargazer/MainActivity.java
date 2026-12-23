package io.github.atb00ker.stargazer;

import android.Manifest;
import android.app.Activity;
import android.app.Dialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.location.Location;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.Gravity;
import android.view.TextureView;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextClock;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.ScrollView;
import android.widget.Switch;
import android.content.res.ColorStateList;

import java.io.IOException;
import java.util.List;
import java.util.Map;

public final class MainActivity extends Activity {
    private static final int REQUEST_CAMERA = 1;
    private static final int REQUEST_LOCATION = 2;
    static final int INK = 0xff0b1220;
    static final int SURFACE = 0xff162338;
    static final int PAPER = 0xfff3f7ff;
    static final int MUTED = 0xffb1c2da;

    private final Handler main = new Handler(Looper.getMainLooper());
    /** Brightness as dim red, which spares eyes that are used to the dark. */
    private static final ColorMatrix NIGHT = new ColorMatrix(new float[]{
            0.25f, 0.5f, 0.1f, 0, 0,
            0, 0, 0, 0, 0,
            0, 0, 0, 0, 0,
            0, 0, 0, 1, 0});
    private FrameLayout root;
    /** Setup and the guide keep clear of the system bars. The camera fills the screen. */
    private FrameLayout pages;
    private FrameLayout overlay;
    private SkyDial dial;
    private Button nightAction;
    private boolean night;
    private FrameLayout cameraScreen;
    private SetupView setup;
    private SkyView sky;
    private CameraPreview camera;
    private Button toggle;
    private boolean automaticTracking, analysisUnavailable;
    /** VR: show a drawn sky instead of the camera. */
    private boolean drawn;
    private boolean figuresShown;
    private Button viewAction;
    private String locationName;
    private long fixTime;  // Elapsed realtime of a device fix, zero for a chosen place.
    private boolean staleReported;
    private LinearLayout cameraNotice;
    private Button cameraAction;
    private TextView cameraStatus;
    private TextView skyStatus;
    private LinearLayout cameraControls;
    private View revealControls;
    private Button hideControls;
    private TextView alignHint;
    private LinearLayout alignPanel;
    private LinearLayout controls;
    private LinearLayout tourPanel;
    private Tour tour;
    private int stop;
    private TextView tourText;
    private boolean aligning;
    private boolean controlsHidden;
    private LinearLayout card;
    private GuideView guide;
    private Catalog catalog;
    private boolean catalogFailed;
    private boolean resumed;
    private boolean augment;
    private boolean cameraReady;
    private boolean havingLocation;
    private boolean cameraMode;
    private boolean stayOnSetup;
    private boolean cameraPermissionBlocked;
    private String selection;
    private DeviceLocation deviceLocation;
    private LocationPicker locationPicker;
    private boolean findingLocation;
    private boolean resumeLocation;

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        stayOnSetup = saved != null && saved.getBoolean("stayOnSetup");
        root = new FrameLayout(this);
        root.setBackgroundColor(INK);
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                pages.setPadding(bars.left, bars.top, bars.right, bars.bottom);
                overlay.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            } else {
                applyLegacyInsets(pages, insets);
                applyLegacyInsets(overlay, insets);
            }
            return insets;
        });
        cameraScreen = new FrameLayout(this);
        cameraScreen.setVisibility(View.GONE);
        root.addView(cameraScreen, fill());
        pages = new FrameLayout(this);
        root.addView(pages, fill());
        overlay = new FrameLayout(this);
        setContentView(root);
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            WindowManager.LayoutParams attributes = getWindow().getAttributes();
            attributes.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            getWindow().setAttributes(attributes);
        }

        TextureView preview = new TextureView(this);
        cameraScreen.addView(preview, fill());
        sky = new SkyView(this);
        sky.setVisibility(View.GONE);
        sky.setOnSelectionListener(this::showCard);
        sky.setAlignmentListener(() -> {
            finishAlignment();
            Toast.makeText(this, "Sky aligned.", Toast.LENGTH_SHORT).show();
        });
        sky.setStatusListener(this::showSkyStatus);
        cameraScreen.addView(sky, fill());
        revealControls = new View(this);
        revealControls.setContentDescription("Show Camera Controls");
        revealControls.setFocusable(true);
        revealControls.setOnClickListener(view -> setControlsHidden(false));
        revealControls.setVisibility(View.GONE);
        cameraScreen.addView(revealControls, fill());
        cameraScreen.addView(overlay, fill());
        camera = new CameraPreview(this, preview, new CameraPreview.Listener() {
            @Override public void lens(double horizontal, double vertical, int rotation) {
                sky.setCameraFov(horizontal, vertical);
                sky.setCameraRotation(rotation);
            }
            @Override public void frame(long timestamp) {
                sky.cameraFrame(timestamp);
            }
            @Override public void analyze(byte[] y, int width, int height, long timestamp) {
                sky.analyze(y, width, height, timestamp);
            }
            @Override public void analysisUnavailable() {
                analysisUnavailable = true;
                sky.setTracking(false);
                Toast.makeText(MainActivity.this, "Automatic tracking unavailable. Using phone sensors.",
                        Toast.LENGTH_LONG).show();
            }
            @Override public void status(String message, boolean retry) {
                cameraReady = message.isEmpty();
                cameraStatus.setText(message);
                cameraNotice.setVisibility(cameraReady || drawn ? View.GONE : View.VISIBLE);
                cameraAction.setVisibility(retry ? View.VISIBLE : View.GONE);
                updateOverlay();
            }
        });

        LinearLayout heading = new LinearLayout(this);
        heading.setOrientation(LinearLayout.VERTICAL);
        heading.setPadding(dp(12), dp(8), dp(12), 0);
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackground(panel(0xc80b1220, 18));
        bar.setPadding(dp(14), dp(4), dp(4), dp(4));
        TextClock clock = new TextClock(this);
        clock.setTextColor(PAPER);
        clock.setTextSize(17);
        clock.setTypeface(Typeface.DEFAULT_BOLD);
        bar.addView(clock);
        dial = new SkyDial(this);
        sky.setDial(dial);
        LinearLayout.LayoutParams dialParams = new LinearLayout.LayoutParams(0, -2, 1);
        dialParams.setMarginStart(dp(10));
        dialParams.setMarginEnd(dp(10));
        bar.addView(dial, dialParams);
        nightAction = Ui.iconButton(this, "moon", "Turn On Night Mode", () -> {
            setNight(!night);
            getPreferences(MODE_PRIVATE).edit().putBoolean("nightMode", night).apply();
        });
        bar.addView(nightAction, new LinearLayout.LayoutParams(dp(48), dp(48)));
        heading.addView(bar, new LinearLayout.LayoutParams(-1, -2));
        overlay.addView(heading, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL));

        skyStatus = text("", 14);
        Ui.leading(skyStatus, "compass");
        skyStatus.setBackground(panel(0xeb162338, 14));
        skyStatus.setPadding(dp(12), dp(9), dp(12), dp(9));
        skyStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        skyStatus.setVisibility(View.GONE);
        LinearLayout.LayoutParams statusParams = new LinearLayout.LayoutParams(-1, -2);
        statusParams.topMargin = dp(8);
        heading.addView(skyStatus, statusParams);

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
        Ui.leading(cameraAction, "camera");
        LinearLayout.LayoutParams retryRow = new LinearLayout.LayoutParams(-1, -2);
        retryRow.topMargin = dp(8);
        cameraNotice.addView(cameraAction, retryRow);
        cameraAction.setVisibility(View.GONE);
        FrameLayout.LayoutParams cameraMessage = new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER);
        cameraMessage.setMargins(dp(24), 0, dp(24), 0);
        overlay.addView(cameraNotice, cameraMessage);

        cameraControls = new LinearLayout(this);
        cameraControls.setOrientation(LinearLayout.VERTICAL);
        cameraControls.setPadding(dp(12), 0, dp(12), dp(12));
        alignHint = text("", 15);
        alignHint.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        alignPanel = new LinearLayout(this);
        alignPanel.setGravity(Gravity.CENTER_VERTICAL);
        alignPanel.setPadding(dp(14), dp(2), dp(4), dp(2));
        alignPanel.setBackground(panel(SURFACE, 14));
        alignPanel.setVisibility(View.GONE);
        alignPanel.addView(alignHint, new LinearLayout.LayoutParams(0, -2, 1));
        alignPanel.addView(Ui.iconButton(this, "close", "Cancel Alignment", this::finishAlignment));
        LinearLayout.LayoutParams hintParams = new LinearLayout.LayoutParams(-1, -2);
        hintParams.bottomMargin = dp(8);
        cameraControls.addView(alignPanel, hintParams);
        card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(panel(SURFACE, 20));
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        card.setVisibility(View.GONE);
        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(-1, -2);
        cardParams.bottomMargin = dp(8);
        cameraControls.addView(card, cardParams);

        tourPanel = new LinearLayout(this);
        tourPanel.setOrientation(LinearLayout.VERTICAL);
        tourPanel.setBackground(panel(SURFACE, 20));
        tourPanel.setPadding(dp(16), dp(10), dp(16), dp(14));
        tourPanel.setVisibility(View.GONE);
        cameraControls.addView(tourPanel, new LinearLayout.LayoutParams(-1, -2));
        sky.setGuidanceListener((directions, arrived) -> {
            if (tour == null) return;
            String id = tour.stops.get(stop);
            tourText.setText(!arrived ? directions + "."
                    : Tour.introduction(id, SkyDetails.hasEntry(catalog, id) ? catalog.entryText(getAssets(), id) : ""));
        });

        controls = new LinearLayout(this);
        controls.setBaselineAligned(false);
        controls.setPadding(dp(6), dp(6), dp(6), dp(6));
        controls.setBackground(panel(0xf2162338, 20));
        toggle = button("AR Off", () -> {
            augment = !augment;
            clearCard();
            updateOverlay();
            if (augment && !havingLocation) chooseLocation();
        });
        addControl(controls, toggle, "compass", 0);

        viewAction = button("", () -> {
            setDrawn(!drawn);
            getPreferences(MODE_PRIVATE).edit().putBoolean("drawnSky", drawn).apply();
        });
        addControl(controls, viewAction, "camera", 6);
        addControl(controls, button("Menu", this::showMenu), "menu", 6);
        hideControls = Ui.iconButton(this, "down", "Hide Camera Controls", () -> setControlsHidden(true));
        LinearLayout.LayoutParams hideParams = new LinearLayout.LayoutParams(dp(48), -1);
        hideParams.setMarginStart(dp(6));
        controls.addView(hideControls, hideParams);
        cameraControls.addView(controls, new LinearLayout.LayoutParams(-1, -2));
        overlay.addView(cameraControls, new FrameLayout.LayoutParams(-1, -2,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL));
        cameraScreen.addOnLayoutChangeListener((view, left, top, right, bottom,
                oldLeft, oldTop, oldRight, oldBottom) -> {
            int width = right - left;
            if (width == oldRight - oldLeft) return;
            capCameraWidth(cameraControls, width, dp(520));
            capCameraWidth(cameraNotice, width, dp(440));
            capCameraWidth(heading, width, dp(520));
        });

        setup = new SetupView(this, this::requestCameraPermission, this::chooseLocation,
                this::openCamera, () -> showGuide(null));
        pages.addView(setup, fill());
        deviceLocation = new DeviceLocation(this, main);
        var prefs = getPreferences(MODE_PRIVATE);
        automaticTracking = prefs.getBoolean("automaticTracking", true);
        setNight(prefs.getBoolean("nightMode", false));
        figuresShown = prefs.getBoolean("figures", true);
        sky.showFigures(figuresShown);
        setDrawn(prefs.getBoolean("drawnSky", false));
        if (prefs.contains("latitude")) {
            setLocation(Double.longBitsToDouble(prefs.getLong("latitude", 0)),
                    Double.longBitsToDouble(prefs.getLong("longitude", 0)),
                    prefs.getString("locationName", "Saved Coordinates"), 0);
        }
        refreshSetup();
        new Thread(() -> {
            try {
                Catalog loaded = Catalog.load(getAssets());
                Map<String, Figures.Figure> figures = Figures.load(getAssets());
                runOnUiThread(() -> {
                    if (isDestroyed()) return;
                    catalog = loaded;
                    sky.setCatalog(loaded, figures);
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

    private void setDrawn(boolean enabled) {
        drawn = enabled;
        clearCard();
        sky.setDrawn(enabled);
        cameraReady = false;
        if (enabled) camera.stop();
        cameraNotice.setVisibility(View.GONE);
        toggle.setVisibility(enabled ? View.GONE : View.VISIBLE);
        viewAction.setText(enabled ? "Camera" : "VR");
        String description = enabled ? "Switch to Camera" : "Switch to VR";
        viewAction.setContentDescription(description);
        viewAction.setTooltipText(description);
        viewAction.setCompoundDrawables(null, Ui.icon(this, enabled ? "camera" : "star", PAPER, 21), null, null);
        updateOverlay();
        resumeCameraIfReady();
    }

    private void setNight(boolean enabled) {
        night = enabled;
        String description = enabled ? "Turn Off Night Mode" : "Turn On Night Mode";
        nightAction.setContentDescription(description);
        nightAction.setTooltipText(description);
        styleButton(nightAction, enabled);
        dress(getWindow());
    }

    /** Give a window the red light and the full screen that the current view asks for. */
    void dress(Window window) {
        View decor = window.getDecorView();
        if (night) {
            Paint red = new Paint();
            red.setColorFilter(new ColorMatrixColorFilter(NIGHT));
            decor.setLayerType(View.LAYER_TYPE_HARDWARE, red);
        } else {
            decor.setLayerType(View.LAYER_TYPE_NONE, null);
        }
        // White system icons would undo night mode, so it hides them everywhere.
        boolean full = night || cameraMode && guide == null;
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController bars = window.getInsetsController();
            if (bars == null) return;
            bars.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            if (full) bars.hide(WindowInsets.Type.systemBars());
            else bars.show(WindowInsets.Type.systemBars());
        } else {
            showLegacyBars(decor, !full);
        }
    }

    @SuppressWarnings("deprecation")
    private static void showLegacyBars(View decor, boolean shown) {
        decor.setSystemUiVisibility(shown ? View.SYSTEM_UI_FLAG_VISIBLE : View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (focused) dress(getWindow());
    }

    @Override protected void onResume() {
        super.onResume();
        resumed = true;
        refreshSetup();
        if (resumeLocation) {
            resumeLocation = false;
            requestDevicePosition();
        }
        resumeCameraIfReady();
        advanceSetupIfReady();
        reportStaleFix();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putBoolean("stayOnSetup", stayOnSetup);
    }

    @Override protected void onPause() {
        resumed = false;
        cameraReady = false;
        camera.stop();
        if (guide != null) guide.saveReadingPosition();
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
        setup.render(granted, locationName(), cameraPermissionBlocked);
    }

    private void advanceSetupIfReady() {
        if (resumed && !isFinishing() && !cameraMode && !stayOnSetup
                && guide == null && locationPicker == null && cameraGranted() && havingLocation) {
            openCamera();
        }
    }

    private void openCamera() {
        if (!cameraGranted() || !havingLocation) {
            refreshSetup();
            return;
        }
        stayOnSetup = false;
        cameraMode = true;
        setup.setVisibility(View.GONE);
        cameraScreen.setVisibility(View.VISIBLE);
        dress(getWindow());
        resumeCameraIfReady();
        updateOverlay();
    }

    private void resumeCameraIfReady() {
        if (!resumed || !cameraMode || guide != null || locationPicker != null) return;
        if (!cameraGranted() || !havingLocation) returnToSetup();
        else if (!drawn) camera.start();
    }

    private void returnToSetup() {
        cameraMode = false;
        cameraReady = false;
        camera.stop();
        sky.resetAlignment();
        endTour();
        setControlsHidden(false);
        cameraScreen.setVisibility(View.GONE);
        setup.setVisibility(View.VISIBLE);
        dress(getWindow());
        refreshSetup();
        updateOverlay();
    }

    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] grants) {
        super.onRequestPermissionsResult(request, permissions, grants);
        if (request == REQUEST_CAMERA) {
            cameraPermissionBlocked = grants.length > 0 && grants[0] != PackageManager.PERMISSION_GRANTED
                    && !shouldShowRequestPermissionRationale(Manifest.permission.CAMERA);
            refreshSetup();
            advanceSetupIfReady();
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
        boolean requested = cameraMode && (augment || drawn) && havingLocation && resumed && guide == null
                && locationPicker == null && catalog != null;
        boolean active = requested && (cameraReady || drawn);
        boolean tracking = requested && !drawn && automaticTracking && !analysisUnavailable;
        sky.setTracking(tracking && active);
        camera.setAnalysis(tracking);
        sky.setVisibility(active ? View.VISIBLE : View.GONE);
        if (active) {
            sky.start();
            sky.setSelection(selection);
        } else {
            finishAlignment();
            sky.stop();
            String message = !augment && !drawn ? "" : catalogFailed ? "The bundled sky catalog could not be opened."
                    : !havingLocation ? "Set an observing location to align the sky."
                    : catalog == null ? "Opening sky catalog…" : "";
            showSkyStatus(message);
        }
    }

    private void showSkyStatus(CharSequence message) {
        skyStatus.setText(message);
        skyStatus.setVisibility(controlsHidden || !augment && !drawn || message.length() == 0 ? View.GONE : View.VISIBLE);
    }

    private void setControlsHidden(boolean hidden) {
        controlsHidden = hidden;
        if (hidden) clearCard();
        cameraControls.setVisibility(hidden ? View.GONE : View.VISIBLE);
        revealControls.setVisibility(hidden ? View.VISIBLE : View.GONE);
        showSkyStatus(skyStatus.getText());
    }

    private void alignmentAction() {
        if (alignmentPaused()) return;
        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.VERTICAL);
        Dialog sheet = Ui.sheet(this, "Align the Sky", actions);
        List<String> choices = sky.alignmentChoices();
        TextView detail = text(choices.isEmpty()
                ? "Point the camera at the Moon, a planet or a bright star, then try again."
                : "What bright object can you see? Choose it, then tap it in the camera view.", 14);
        detail.setTextColor(MUTED);
        actions.addView(detail);
        for (String id : choices) {
            boolean moon = SkyView.MOON.equals(id);
            menuLink(actions, SkyDetails.title(catalog, id), moon ? "moon" : "star", () -> {
                sheet.dismiss();
                selectInPreview(id);
            });
        }
        if (sky.aligned()) {
            menuLink(actions, "Reset Alignment", "close", () -> {
                sheet.dismiss();
                sky.resetAlignment();
            });
        }
        sheet.show();
    }

    private boolean alignmentPaused() {
        if (sky.getVisibility() == View.VISIBLE) return false;
        Toast.makeText(this, "Turn on AR first.", Toast.LENGTH_LONG).show();
        return true;
    }

    private void chooseTour() {
        finishAlignment();
        List<Tour> tours = sky.tours();
        ScrollView scroll = new ScrollView(this);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list);
        Dialog sheet = Ui.sheet(this, "Tours", scroll);
        TextView intro = text(tours.isEmpty() ? "The sky catalog is still opening. Try again in a moment."
                : "Everything here is above the horizon now. An arrow shows where to point the phone.", 14);
        intro.setTextColor(MUTED);
        list.addView(intro);
        for (Tour choice : tours) {
            int count = choice.stops.size();
            menuLink(list, choice.title + "\n" + choice.detail + " · " + count + (count == 1 ? " stop" : " stops"),
                    "constellation", () -> {
                        sheet.dismiss();
                        startTour(choice);
                    });
        }
        sheet.show();
    }

    private void startTour(Tour chosen) {
        clearCard();
        tour = chosen;
        controls.setVisibility(View.GONE);
        tourPanel.setVisibility(View.VISIBLE);
        // Nobody touches the screen while they search the sky.
        root.setKeepScreenOn(true);
        if (!drawn) augment = true;
        showStop(0);
        updateOverlay();
    }

    private void showStop(int index) {
        stop = index;
        String id = tour.stops.get(index);
        selection = id;
        sky.setSelection(id);
        tourPanel.removeAllViews();
        LinearLayout heading = SkyDetails.heading(this, catalog, id);
        heading.addView(Ui.iconButton(this, "close", "End Tour", this::endTour));
        tourPanel.addView(heading, new LinearLayout.LayoutParams(-1, -2));
        tourText = text("Finding your direction…", 17);
        tourText.setLineSpacing(dp(2), 1);
        tourText.setPadding(0, dp(8), 0, dp(12));
        tourText.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        tourPanel.addView(tourText, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout actions = new LinearLayout(this);
        actions.setBaselineAligned(false);
        int count = tour.stops.size();
        if (index > 0) addStep(actions, button("Previous", () -> showStop(index - 1)));
        if (SkyDetails.hasEntry(catalog, id)) addStep(actions, button("Read Entry", () -> showGuide(id)));
        Button next = index + 1 < count ? button("Next", () -> showStop(index + 1)) : button("Finish", this::endTour);
        next.setContentDescription(index + 1 < count ? "Next, stop " + (index + 2) + " of " + count : "Finish Tour");
        styleButton(next, true);
        addStep(actions, next);
        tourPanel.addView(actions, new LinearLayout.LayoutParams(-1, -2));
        if (count > 1) {
            TextView progress = text(tour.title + " · " + (index + 1) + " of " + count, 13);
            progress.setTextColor(MUTED);
            tourPanel.addView(progress, 0);
        }
        sky.setTarget(id);
    }

    private void addStep(LinearLayout row, Button step) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -1, 1);
        if (row.getChildCount() > 0) params.setMarginStart(dp(8));
        step.setPadding(dp(4), dp(9), dp(4), dp(9));
        row.addView(step, params);
    }

    private void endTour() {
        tour = null;
        sky.setTarget(null);
        root.setKeepScreenOn(false);
        tourPanel.setVisibility(View.GONE);
        controls.setVisibility(View.VISIBLE);
        clearCard();
    }

    /** Leave the guide and lead the user to one of its entries. */
    void findInSky(String id) {
        SkyMath.Point point = sky.find(id);
        String problem = point == null ? "Choose an observing location first."
                : point.up <= 0 ? SkyDetails.title(catalog, id) + " is below the horizon now." : null;
        if (problem == null) {
            closeGuide();
            if (!cameraMode) openCamera();
            if (!cameraMode) problem = "Allow camera access first.";
        }
        if (problem != null) Toast.makeText(this, problem, Toast.LENGTH_LONG).show();
        else startTour(new Tour("", "", java.util.Collections.singletonList(id)));
    }

    private void selectInPreview(String id) {
        String unavailable = sky.beginAlignment(id);
        if (unavailable != null) {
            Toast.makeText(this, unavailable, Toast.LENGTH_LONG).show();
            return;
        }
        clearCard();
        aligning = true;
        String name = SkyDetails.title(catalog, id);
        alignHint.setText(SkyView.MOON.equals(id) ? "Tap the real Moon in the camera view."
                : "Tap the real " + name + " in the camera view.");
        alignPanel.setVisibility(View.VISIBLE);
        hideControls.setEnabled(false);
        hideControls.setAlpha(0.55f);
    }

    private void finishAlignment() {
        aligning = false;
        sky.cancelAlignment();
        alignPanel.setVisibility(View.GONE);
        hideControls.setEnabled(true);
        hideControls.setAlpha(1f);
    }

    private void showMenu() {
        finishAlignment();
        ScrollView scroll = new ScrollView(this);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(body);
        Dialog dialog = Ui.sheet(this, "Menu", scroll);

        menuLink(body, "Tours", "constellation", () -> {
            dialog.dismiss();
            chooseTour();
        });
        menuLink(body, "Field Guide", "book", () -> {
            dialog.dismiss();
            showGuide(null);
        });
        menuLink(body, "Location", "pin", () -> {
            dialog.dismiss();
            chooseLocation();
        });
        if (!drawn) {
            menuLink(body, "Align the Sky", "compass", () -> {
                dialog.dismiss();
                alignmentAction();
            });
        }

        Switch tracking = menuSwitch("Automatic Sky Tracking", automaticTracking);
        LinearLayout.LayoutParams trackingParams = new LinearLayout.LayoutParams(-1, -2);
        trackingParams.topMargin = dp(10);
        body.addView(tracking, trackingParams);
        TextView detail = text("", 14);
        detail.setTextColor(MUTED);
        detail.setLineSpacing(dp(2), 1);
        detail.setPadding(0, 0, 0, dp(8));
        body.addView(detail);
        Runnable describe = new Runnable() {
            @Override public void run() {
                detail.removeCallbacks(this);
                String message;
                if (!automaticTracking) {
                    message = "Recognizes the Moon, planets and bright stars in the camera and corrects the compass. May use more battery.";
                } else if (analysisUnavailable) {
                    message = "Using phone sensors. Switch tracking off and on to retry.";
                } else if (drawn) {
                    message = "Works in the camera view. VR keeps the last correction.";
                } else if (!augment) {
                    message = "Turn on AR to start recognizing the sky.";
                } else if (sky.trackingLocked()) {
                    message = "Aligned to " + sky.recognized() + ".";
                } else if (sky.recognized() != null) {
                    message = "Last aligned to " + sky.recognized() + ". Point at a bright object to refine it.";
                } else {
                    message = "Waiting for a clear match. Hold the phone steady with the Moon or bright stars in view.";
                }
                if (!message.contentEquals(detail.getText())) detail.setText(message);
                if (automaticTracking && dialog.isShowing()) detail.postDelayed(this, 1000);
            }
        };
        dialog.setOnDismissListener(ignored -> detail.removeCallbacks(describe));
        tracking.setOnCheckedChangeListener((view, enabled) -> {
            automaticTracking = enabled;
            analysisUnavailable = false;
            getPreferences(MODE_PRIVATE).edit().putBoolean("automaticTracking", enabled).apply();
            updateOverlay();
            describe.run();
        });
        Switch figures = menuSwitch("Constellation Figures", figuresShown);
        figures.setOnCheckedChangeListener((view, enabled) -> {
            figuresShown = enabled;
            getPreferences(MODE_PRIVATE).edit().putBoolean("figures", enabled).apply();
            sky.showFigures(enabled);
        });
        body.addView(figures, new LinearLayout.LayoutParams(-1, -2));
        dialog.show();
        describe.run();
    }

    private Switch menuSwitch(String label, boolean checked) {
        Switch choice = new Switch(this);
        choice.setText(label);
        choice.setTextColor(PAPER);
        choice.setTextSize(16);
        choice.setTypeface(Typeface.DEFAULT_BOLD);
        choice.setSwitchPadding(dp(8));
        choice.setMinHeight(dp(48));
        int[][] states = {{android.R.attr.state_checked}, {}};
        choice.setThumbTintList(new ColorStateList(states, new int[]{Ui.ACCENT, MUTED}));
        choice.setTrackTintList(new ColorStateList(states, new int[]{0xff3976a7, Ui.RULE}));
        choice.setChecked(checked);
        return choice;
    }

    private void menuLink(LinearLayout body, String label, String icon, Runnable action) {
        Button link = button(label, action);
        link.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        link.setCompoundDrawablesRelative(Ui.icon(this, icon, PAPER, 21), null,
                Ui.icon(this, "right", MUTED, 16), null);
        link.setCompoundDrawablePadding(dp(12));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(10);
        body.addView(link, params);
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
            advanceSetupIfReady();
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
                setLocation(location.getLatitude(), location.getLongitude(), name,
                        location.getElapsedRealtimeNanos());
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
        String age = fixAge();
        return age.isEmpty() ? locationName : locationName + " · " + age;
    }

    private String fixAge() {
        return fixTime == 0 ? "" : FixQuality.age(fixTime, SystemClock.elapsedRealtimeNanos());
    }

    private void reportStaleFix() {
        if (!cameraMode || staleReported || fixAge().isEmpty()) return;
        staleReported = true;
        Toast.makeText(this, "Your location is from " + fixAge() + ". If you have moved, update it in the menu.",
                Toast.LENGTH_LONG).show();
    }

    private void stopPositioning() {
        deviceLocation.stop();
        findingLocation = false;
    }

    void saveLocation(double latitude, double longitude, String name) {
        getPreferences(MODE_PRIVATE).edit().putLong("latitude", Double.doubleToLongBits(latitude))
                .putLong("longitude", Double.doubleToLongBits(longitude)).putString("locationName", name).apply();
        setLocation(latitude, longitude, name, 0);
        if (locationPicker != null) locationPicker.dismiss();
    }

    private void setLocation(double latitude, double longitude, String name, long fixTime) {
        havingLocation = true;
        this.fixTime = fixTime;
        staleReported = false;
        locationName = name;
        sky.setLocation(latitude, longitude);
        refreshSetup();
        updateOverlay();
    }

    private void showCard(String id) {
        if (id == null && tour == null) {
            clearCard();
            return;
        }
        if (catalog == null || !augment && !drawn) return;
        if (tour != null) {
            sky.setSelection(selection);
            return;
        }
        selection = id;
        sky.setSelection(id);
        card.removeAllViews();
        LinearLayout heading = SkyDetails.heading(this, catalog, id);
        heading.addView(Ui.iconButton(this, "close", "Dismiss", this::clearCard));
        card.addView(heading, new LinearLayout.LayoutParams(-1, -2));
        boolean entry = SkyDetails.hasEntry(catalog, id);
        String title = SkyDetails.title(catalog, id);
        Button read = entry ? button("Read Entry", () -> showGuide(id))
                : button("Align With " + title, () -> selectInPreview(id));
        Ui.leading(read, entry ? "book" : "compass");
        styleButton(read, true);
        LinearLayout.LayoutParams row = new LinearLayout.LayoutParams(-1, -2);
        row.topMargin = dp(12);
        // There is nothing real to align with in a drawn sky.
        if (entry || !drawn) card.addView(read, row);
        card.setVisibility(View.VISIBLE);
        card.announceForAccessibility(title);
    }

    private void clearCard() {
        selection = null;
        sky.setSelection(null);
        card.setVisibility(View.GONE);
    }

    private void showGuide(String id) {
        if (catalog == null) {
            TextView status = text(catalogFailed ? "The bundled Field Guide could not be opened."
                    : "The Field Guide is opening. Try again in a moment.", 16);
            status.setTextColor(MUTED);
            Ui.sheet(this, "Field Guide", status).show();
            return;
        }
        stopPositioning();
        cameraReady = false;
        if (cameraMode) camera.park();
        setup.setVisibility(View.GONE);
        cameraScreen.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        guide = new GuideView(this, catalog, id, this::closeGuide);
        pages.addView(guide, fill());
        dress(getWindow());
        updateOverlay();
    }

    private void closeGuide() {
        pages.removeView(guide);
        guide = null;
        dress(getWindow());
        cameraScreen.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);
        updateOverlay();
        if (cameraMode) resumeCameraIfReady();
        else {
            setup.setVisibility(View.VISIBLE);
            refreshSetup();
            advanceSetupIfReady();
        }
    }

    @Override public void onBackPressed() {
        if (guide != null) guide.back();
        else if (aligning) finishAlignment();
        else if (controlsHidden) setControlsHidden(false);
        else if (tour != null) endTour();
        else if (selection != null) clearCard();
        else if (cameraMode) {
            stayOnSetup = true;
            returnToSetup();
        }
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
        button.setTextSize(15);
        button.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        button.setLetterSpacing(0);
        button.setGravity(Gravity.CENTER);
        button.setPadding(dp(14), dp(9), dp(14), dp(9));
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
        Ui.style(this, button, primary);
    }

    private void addControl(LinearLayout row, Button button, String icon, int gap) {
        button.setTextSize(12);
        button.setMinimumHeight(dp(60));
        button.setPadding(dp(2), dp(7), dp(2), dp(7));
        button.setCompoundDrawables(null, Ui.icon(this, icon, PAPER, 21), null, null);
        button.setCompoundDrawablePadding(dp(3));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -1, 1);
        params.setMarginStart(dp(gap));
        row.addView(button, params);
    }

    private static void capCameraWidth(View view, int available, int maximum) {
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) view.getLayoutParams();
        int width = available - params.leftMargin - params.rightMargin > maximum ? maximum : -1;
        if (params.width == width) return;
        params.width = width;
        view.setLayoutParams(params);
    }

    private static FrameLayout.LayoutParams fill() {
        return new FrameLayout.LayoutParams(-1, -1);
    }
}
