package io.github.atb00ker.stargazer;

import android.graphics.Typeface;
import android.text.TextUtils;
import android.view.Gravity;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** The field guide remains available independently of both camera prerequisites. */
@android.annotation.SuppressLint("ViewConstructor")
final class SetupView extends LinearLayout {
    private final MainActivity activity;
    private final TextView intro;
    private final TextView cameraStatus;
    private final TextView locationStatus;
    private final Button allowCamera;
    private final Button settings;
    private final Button location;
    private final Button camera;

    SetupView(MainActivity activity, Runnable requestCamera, Runnable chooseLocation,
              Runnable openCamera, Runnable openGuide) {
        super(activity);
        this.activity = activity;
        setOrientation(VERTICAL);
        setBackgroundColor(MainActivity.INK);

        ScrollView scroll = new ScrollView(activity);
        scroll.setFillViewport(true);
        addView(scroll, new LayoutParams(-1, 0, 1));
        LinearLayout body = new LinearLayout(activity);
        body.setOrientation(VERTICAL);
        body.setGravity(Gravity.CENTER_VERTICAL);
        body.setPadding(0, activity.dp(14), 0, activity.dp(10));
        scroll.addView(body, new ScrollView.LayoutParams(-1, -2));

        LinearLayout brand = new LinearLayout(activity);
        brand.setGravity(Gravity.CENTER_VERTICAL);
        ImageView icon = new ImageView(activity);
        icon.setImageResource(R.drawable.stargazer_icon);
        icon.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        brand.addView(icon, new LayoutParams(activity.dp(44), activity.dp(44)));
        TextView title = heading("Stargazer", 28);
        title.setPadding(activity.dp(10), 0, 0, 0);
        brand.addView(title, new LayoutParams(0, -2, 1));
        body.addView(brand, row(0));

        intro = activity.text("", 16);
        intro.setTextColor(MainActivity.MUTED);
        intro.setLineSpacing(activity.dp(3), 1);
        body.addView(intro, row(10));

        cameraStatus = status();
        LinearLayout access = section("Camera", "camera", cameraStatus);
        allowCamera = activity.button("Allow Camera", requestCamera);
        activity.styleButton(allowCamera, true);
        settings = activity.button("Camera Settings", activity::openAppSettings);
        Ui.leading(settings, "settings");
        access.addView(allowCamera, row(12));
        access.addView(settings, row(8));
        body.addView(access, row(14));

        locationStatus = status();
        LinearLayout position = section("Observing Location", "pin", locationStatus);
        location = activity.button("Choose Location", chooseLocation);
        position.addView(location, row(12));
        body.addView(position, row(9));

        camera = activity.button("Open Camera", openCamera);
        Ui.leading(camera, "camera");
        activity.styleButton(camera, true);
        addView(camera, row(6));

        // Keep the guide outside the scrolling area, including in landscape.
        Button guide = activity.button("Field Guide", openGuide);
        Ui.leading(guide, "book");
        LayoutParams footer = row(6);
        footer.bottomMargin = activity.dp(14);
        addView(guide, footer);
        render(false, null, false);
    }

    @Override protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int width = MeasureSpec.getSize(widthMeasureSpec);
        int margin = Math.max(activity.dp(18), (width - activity.dp(520)) / 2);
        setPadding(margin, 0, margin, 0);
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
    }

    private LayoutParams row(int gap) {
        LayoutParams params = new LayoutParams(-1, -2);
        params.topMargin = activity.dp(gap);
        return params;
    }

    private TextView heading(String label, int size) {
        TextView text = activity.text(label, size);
        text.setTypeface(Typeface.DEFAULT_BOLD);
        if (android.os.Build.VERSION.SDK_INT >= 28) text.setAccessibilityHeading(true);
        return text;
    }

    private TextView status() {
        TextView text = activity.text("", 15);
        text.setLineSpacing(activity.dp(2), 1);
        text.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        return text;
    }

    private LinearLayout section(String title, String icon, TextView status) {
        LinearLayout panel = new LinearLayout(activity);
        panel.setOrientation(VERTICAL);
        panel.setBackground(activity.panel(MainActivity.SURFACE, 18));
        int inset = activity.dp(16);
        panel.setPadding(inset, inset, inset, inset);
        TextView label = heading(title, 19);
        Ui.leading(label, icon);
        panel.addView(label, row(0));
        panel.addView(status, row(4));
        return panel;
    }

    void render(boolean cameraGranted, String locationName, boolean cameraSettingsAvailable) {
        boolean located = !TextUtils.isEmpty(locationName);
        boolean ready = cameraGranted && located;
        intro.setText(ready ? "Your sky view is ready. Open the camera or explore the Field Guide."
                : "The camera opens when both steps are ready. The Field Guide works without permissions.");
        String access = cameraGranted ? "Camera access granted."
                : cameraSettingsAvailable ? "Access denied. Try again or allow camera access in Settings."
                : "See the sky through your camera. No photos are saved.";
        cameraStatus.setText(access);
        cameraStatus.setTextColor(cameraGranted ? Ui.ACCENT : MainActivity.MUTED);
        allowCamera.setVisibility(cameraGranted ? GONE : VISIBLE);
        settings.setVisibility(!cameraGranted && cameraSettingsAvailable ? VISIBLE : GONE);

        String position = located ? locationName : "Align the stars using GPS, a nearby city or coordinates.";
        locationStatus.setText(position);
        locationStatus.setTextColor(located ? Ui.ACCENT : MainActivity.MUTED);
        location.setText(located ? "Change Location" : "Choose Location");
        activity.styleButton(location, cameraGranted && !located);
        camera.setEnabled(ready);
        camera.setAlpha(ready ? 1f : 0.56f);
    }
}
