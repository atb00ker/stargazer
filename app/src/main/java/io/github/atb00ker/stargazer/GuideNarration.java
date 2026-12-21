package io.github.atb00ker.stargazer;

import android.content.Context;
import android.content.ComponentName;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.res.ColorStateList;
import android.os.Build;
import android.os.IBinder;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.Locale;

/** Connects each visible reader to the shared narration service. */
final class GuideNarration {
    private final MainActivity activity;

    GuideNarration(MainActivity activity) {
        this.activity = activity;
    }

    View control(String recording, String positionKey, String title) {
        return new Controls(recording, positionKey, title);
    }

    private static String clock(int milliseconds) {
        int seconds = milliseconds / 1000;
        if (seconds >= 3600) {
            return String.format(Locale.getDefault(), "%d:%02d:%02d",
                    seconds / 3600, seconds / 60 % 60, seconds % 60);
        }
        return String.format(Locale.getDefault(), "%d:%02d", seconds / 60, seconds % 60);
    }

    private final class Controls extends LinearLayout implements SeekBar.OnSeekBarChangeListener {
        private final String recording;
        private final String positionKey;
        private final Button play;
        private final Button rewind;
        private final Button forward;
        private final SeekBar seek;
        private final TextView elapsed;
        private final TextView duration;
        private final LinearLayout noticeRow;
        private final ProgressBar noticeProgress;
        private final TextView notice;
        private final String title;
        private final Runnable listener = this::render;
        private NarrationService service;
        private boolean bound;
        private boolean dragging;
        private final ServiceConnection connection = new ServiceConnection() {
            @Override public void onServiceConnected(ComponentName name, IBinder binder) {
                if (!bound) return;
                service = ((NarrationService.PlayerBinder) binder).service();
                service.observe(listener);
                service.inspect(recording, positionKey, title);
                render();
            }

            @Override public void onServiceDisconnected(ComponentName name) {
                service = null;
                render();
            }
        };

        Controls(String recording, String positionKey, String title) {
            super(activity);
            this.recording = recording;
            this.positionKey = positionKey;
            this.title = title;
            setOrientation(VERTICAL);
            setPadding(activity.dp(14), 0, activity.dp(14), activity.dp(10));
            setBackground(activity.panel(MainActivity.SURFACE, 16));
            noticeRow = new LinearLayout(activity);
            noticeRow.setGravity(Gravity.CENTER);
            noticeRow.setBackground(activity.panel(Ui.CONTROL, 12));
            noticeRow.setPadding(activity.dp(12), activity.dp(8), activity.dp(12), activity.dp(8));
            noticeRow.setVisibility(GONE);
            LayoutParams noticeParams = new LayoutParams(-2, -2);
            noticeParams.gravity = Gravity.CENTER_HORIZONTAL;
            noticeParams.topMargin = activity.dp(10);
            addView(noticeRow, noticeParams);

            noticeProgress = new ProgressBar(activity, null, android.R.attr.progressBarStyleSmall);
            noticeProgress.setIndeterminateTintList(ColorStateList.valueOf(Ui.ACCENT));
            noticeProgress.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            LayoutParams progressParams = new LayoutParams(activity.dp(16), activity.dp(16));
            progressParams.setMarginEnd(activity.dp(8));
            noticeRow.addView(noticeProgress, progressParams);

            notice = activity.text("", 14);
            notice.setGravity(Gravity.CENTER);
            notice.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
            noticeRow.addView(notice, new LayoutParams(-2, -2));

            seek = new SeekBar(activity);
            seek.setContentDescription("Narration Position");
            seek.setProgressTintList(ColorStateList.valueOf(Ui.ACCENT));
            seek.setProgressBackgroundTintList(ColorStateList.valueOf(0xff536782));
            seek.setThumbTintList(ColorStateList.valueOf(Ui.ACCENT));
            seek.setPadding(activity.dp(10), 0, activity.dp(10), 0);
            seek.setOnSeekBarChangeListener(this);
            addView(seek, new LayoutParams(-1, activity.dp(48)));

            LinearLayout transport = new LinearLayout(activity);
            transport.setGravity(Gravity.CENTER_VERTICAL);
            elapsed = timer(Gravity.START);
            duration = timer(Gravity.END);
            elapsed.setContentDescription("Elapsed Time");
            duration.setContentDescription("Recording Duration");
            rewind = Ui.iconButton(activity, "rewind", "Back 15 Seconds", () -> moveBy(-15000));
            forward = Ui.iconButton(activity, "forward", "Forward 15 Seconds", () -> moveBy(15000));
            play = Ui.iconButton(activity, "play", activity.getString(R.string.play_story), this::toggle);
            activity.styleButton(play, true);
            transport.addView(elapsed, new LayoutParams(0, -2, 1));
            transport.addView(rewind, new LayoutParams(activity.dp(48), activity.dp(48)));
            LayoutParams center = new LayoutParams(activity.dp(48), activity.dp(48));
            center.setMargins(activity.dp(4), 0, activity.dp(4), 0);
            transport.addView(play, center);
            transport.addView(forward, new LayoutParams(activity.dp(48), activity.dp(48)));
            transport.addView(duration, new LayoutParams(0, -2, 1));
            addView(transport, new LayoutParams(-1, -2));
        }

        private TextView timer(int gravity) {
            TextView label = activity.text("–:––", 14);
            label.setFontFeatureSettings("tnum");
            label.setTextColor(MainActivity.MUTED);
            label.setGravity(gravity);
            label.setSingleLine();
            label.setAutoSizeTextTypeUniformWithConfiguration(11, 14, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
            return label;
        }

        @Override protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            render();
            bound = activity.bindService(new Intent(activity, NarrationService.class), connection, Context.BIND_AUTO_CREATE);
        }

        @Override protected void onDetachedFromWindow() {
            if (service != null) {
                service.forget(listener);
                if (dragging) service.finishScrub(positionKey, seek.getProgress());
                service = null;
            }
            dragging = false;
            if (bound) {
                bound = false;
                activity.unbindService(connection);
            }
            super.onDetachedFromWindow();
        }

        private void render() {
            NarrationService.Status status = service == null
                    ? new NarrationService.Status(0, 0, false, true, false, 0) : service.status(positionKey);
            boolean ready = status.duration() > 0;
            seek.setEnabled(ready);
            rewind.setEnabled(ready);
            forward.setEnabled(ready);
            play.setEnabled(service != null && !status.loading());
            if (ready) {
                seek.setMax(status.duration());
                seek.setKeyProgressIncrement(Math.min(status.duration(), 5000));
            }
            duration.setText(ready ? clock(status.duration()) : "–:––");
            duration.setContentDescription(ready ? "Recording Duration " + duration.getText() : "Recording Duration");
            if (!dragging) {
                if (ready) seek.setProgress(status.position());
                showTime(status.position());
            }
            int label = status.loading() ? R.string.loading_story : status.playing() ? R.string.pause_story
                    : status.position() > 0 ? R.string.resume_story : R.string.play_story;
            String description = status.failed() ? "Retry Narration" : activity.getString(label);
            if (!TextUtils.equals(description, play.getContentDescription())) {
                play.setContentDescription(description);
                play.setTooltipText(description);
                Ui.setIcon(play, label == R.string.pause_story ? "pause" : "play", MainActivity.INK);
            }
            int message = status.notice();
            noticeRow.setVisibility(message == 0 ? GONE : VISIBLE);
            boolean waiting = message == R.string.connecting_narration || message == R.string.buffering_narration;
            noticeProgress.setVisibility(waiting ? VISIBLE : GONE);
            String text = message == 0 ? "" : activity.getString(message);
            if (!TextUtils.equals(notice.getText(), text)) notice.setText(text);
        }

        private void showTime(int milliseconds) {
            String value = clock(milliseconds);
            if (value.contentEquals(elapsed.getText())) return;
            elapsed.setText(value);
            elapsed.setContentDescription("Elapsed Time " + value);
            if (Build.VERSION.SDK_INT >= 30) {
                seek.setStateDescription(activity.getString(R.string.narration_time, value, duration.getText()));
            }
        }

        @Override public void onStartTrackingTouch(SeekBar bar) {
            dragging = true;
            if (service != null) service.startScrub(positionKey);
        }

        @Override public void onProgressChanged(SeekBar bar, int position, boolean fromUser) {
            if (!fromUser) return;
            showTime(position);
            if (!dragging && service != null) service.seek(positionKey, position);
        }

        @Override public void onStopTrackingTouch(SeekBar bar) {
            dragging = false;
            if (service != null) service.finishScrub(positionKey, bar.getProgress());
        }

        private void moveBy(int delta) {
            if (service != null) service.seek(positionKey, seek.getProgress() + delta);
        }

        private void toggle() {
            if (service == null) return;
            if (service.status(positionKey).playing()) service.pause(positionKey);
            else NarrationService.play(activity, recording, positionKey, title);
        }
    }
}
