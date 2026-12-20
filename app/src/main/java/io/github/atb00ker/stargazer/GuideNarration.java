package io.github.atb00ker.stargazer;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.AssetFileDescriptor;
import android.content.res.ColorStateList;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import java.io.IOException;
import java.net.URL;
import java.util.Locale;

/** Prepare local audio on entry and connect to streaming audio when requested. */
final class GuideNarration {
    private static final boolean STREAMING = !BuildConfig.NARRATION_BASE_URL.isEmpty();
    private final MainActivity activity;
    private final AudioManager audio;
    private final SharedPreferences positions;
    private Controls active;

    GuideNarration(MainActivity activity) {
        this.activity = activity;
        audio = activity.getSystemService(AudioManager.class);
        positions = activity.getSharedPreferences("narration_positions", Context.MODE_PRIVATE);
    }

    View control(String recording, String positionKey) {
        return new Controls(recording, positionKey);
    }

    void pause() {
        if (active != null) active.pause();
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
        private final TextView notice;
        private final AudioAttributes attributes = new AudioAttributes.Builder()
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .setUsage(AudioAttributes.USAGE_MEDIA).build();
        private final AudioFocusRequest focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(attributes)
                .setWillPauseWhenDucked(true)
                .setOnAudioFocusChangeListener(change -> {
                    if (change < 0) pause();
                }).build();
        private MediaPlayer player;
        private boolean startWhenPrepared;
        // Playback intent survives scrubbing. A lost focus or a pause clears it.
        private boolean playing;
        private boolean running;
        private boolean started;
        private boolean dragging;
        private boolean seeking;
        private int queued = -1;
        private final Runnable tick = this::updateClock;
        private final Runnable connectionTimeout = this::unavailable;
        private NarrationStream stream;

        Controls(String recording, String positionKey) {
            super(activity);
            this.recording = recording;
            this.positionKey = positionKey;
            setOrientation(VERTICAL);
            setPadding(activity.dp(14), 0, activity.dp(14), activity.dp(10));
            setBackground(activity.panel(MainActivity.SURFACE, 16));
            notice = activity.text("", 14);
            notice.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
            notice.setVisibility(GONE);
            addView(notice);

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
            active = this;
            if (STREAMING) {
                ready(false);
                play.setEnabled(true);
            } else {
                prepare(false);
            }
        }

        @Override protected void onDetachedFromWindow() {
            release();
            if (active == this) active = null;
            super.onDetachedFromWindow();
        }

        private void ready(boolean enabled) {
            seek.setEnabled(enabled);
            rewind.setEnabled(enabled);
            forward.setEnabled(enabled);
            play.setEnabled(enabled);
        }

        private void prepare(boolean playWhenReady) {
            ready(false);
            startWhenPrepared = playWhenReady;
            notice.setVisibility(GONE);
            play.setContentDescription(activity.getString(R.string.loading_story));
            try {
                player = new MediaPlayer();
                player.setAudioAttributes(attributes);
                if (STREAMING) {
                    message("Connecting to narration…");
                    stream = new NarrationStream(new URL(BuildConfig.NARRATION_BASE_URL + recording + ".ogg"));
                    player.setDataSource(stream);
                    postDelayed(connectionTimeout, 20_000);
                } else {
                    try (AssetFileDescriptor asset = activity.getAssets().openFd("narration/" + recording + ".ogg")) {
                        player.setDataSource(asset);
                    }
                }
                player.setOnErrorListener((failed, what, extra) -> {
                    if (player == failed) unavailable();
                    return true;
                });
                player.setOnPreparedListener(this::prepared);
                player.setOnSeekCompleteListener(this::seekComplete);
                player.setOnInfoListener((source, what, extra) -> {
                    if (!STREAMING || source != player) return false;
                    if (what == MediaPlayer.MEDIA_INFO_BUFFERING_START) {
                        message("Buffering narration…");
                    } else if (what == MediaPlayer.MEDIA_INFO_BUFFERING_END) {
                        notice.setVisibility(GONE);
                    } else {
                        return false;
                    }
                    return true;
                });
                player.setOnCompletionListener(finished -> {
                    if (player != finished) return;
                    running = false;
                    if (dragging || seeking) return;
                    started = false;
                    position(0);
                    pause();
                });
                player.prepareAsync();
            } catch (IOException | IllegalArgumentException | IllegalStateException | SecurityException error) {
                unavailable();
            }
        }

        private void prepared(MediaPlayer ready) {
            if (ready != player) return;
            removeCallbacks(connectionTimeout);
            notice.setVisibility(GONE);
            int length = ready.getDuration();
            if (length <= 0) {
                unavailable();
                return;
            }
            seek.setMax(length);
            seek.setKeyProgressIncrement(Math.min(length, 5000));
            duration.setText(clock(length));
            duration.setContentDescription("Recording Duration " + duration.getText());
            ready(true);
            int saved = positions.getInt(positionKey, 0);
            position(saved > 0 && saved < length ? saved : 0);
            started = seek.getProgress() != 0;
            if (started) seekTo(seek.getProgress());
            if (player == null) return;
            updateButton();
            if (startWhenPrepared) {
                startWhenPrepared = false;
                toggle();
            }
        }

        private void updateButton() {
            int label = playing ? R.string.pause_story
                    : started ? R.string.resume_story : R.string.play_story;
            play.setContentDescription(activity.getString(label));
            play.setTooltipText(play.getContentDescription());
            Ui.setIcon(play, playing ? "pause" : "play", MainActivity.INK);
        }

        private void position(int milliseconds) {
            seek.setProgress(milliseconds);
            showTime(seek.getProgress());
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
            suspendAudio();
        }

        @Override public void onProgressChanged(SeekBar bar, int position, boolean fromUser) {
            if (!fromUser) return;
            showTime(position);
            if (!dragging) seekTo(position);
        }

        @Override public void onStopTrackingTouch(SeekBar bar) {
            dragging = false;
            seekTo(bar.getProgress());
        }

        private void moveBy(int delta) {
            position(Math.max(0, Math.min(seek.getMax(), seek.getProgress() + delta)));
            seekTo(seek.getProgress());
        }

        // Android can complete an older seek after the listener has selected another point.
        // Keep the thumb at the latest selection and serialize requests until it catches up.
        private void seekTo(int target) {
            if (player == null || !seek.isEnabled()) return;
            if (!playing) updateButton();
            if (seeking) {
                queued = target;
                return;
            }
            seeking = true;
            try {
                player.seekTo(target, MediaPlayer.SEEK_CLOSEST);
            } catch (IllegalStateException error) {
                unavailable();
            }
        }

        private void seekComplete(MediaPlayer finished) {
            if (finished != player) return;
            seeking = false;
            if (queued >= 0) {
                int next = queued;
                queued = -1;
                seekTo(next);
            } else {
                startIfReady();
            }
        }

        private void updateClock() {
            if (!playing || player == null) return;
            if (running && !dragging && !seeking) position(player.getCurrentPosition());
            postDelayed(tick, 250);
        }

        private void toggle() {
            if (player == null) {
                prepare(true);
            } else if (playing) {
                pause();
            } else if (audio != null && audio.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
                notice.setVisibility(GONE);
                playing = true;
                started = true;
                if (seek.getProgress() == seek.getMax()) {
                    position(0);
                    seekTo(0);
                }
                if (player == null) return;
                updateButton();
                removeCallbacks(tick);
                post(tick);
                startIfReady();
            } else {
                message("Audio is in use. Try again when it’s available.");
            }
        }

        private void startIfReady() {
            if (!playing || running || dragging || seeking || player == null) return;
            try {
                player.start();
                running = true;
            } catch (IllegalStateException error) {
                unavailable();
            }
        }

        private void suspendAudio() {
            if (!running || player == null) return;
            running = false;
            try {
                player.pause();
            } catch (IllegalStateException error) {
                unavailable();
            }
        }

        private void pause() {
            startWhenPrepared = false;
            removeCallbacks(tick);
            if (playing) {
                playing = false;
                suspendAudio();
                audio.abandonAudioFocusRequest(focus);
            }
            if (seek.isEnabled()) {
                updateButton();
                savePosition();
            }
        }

        private void savePosition() {
            if (positions.getInt(positionKey, 0) != seek.getProgress()) {
                positions.edit().putInt(positionKey, seek.getProgress()).apply();
            }
        }

        private void release() {
            removeCallbacks(connectionTimeout);
            if (stream != null) {
                stream.close();
                stream = null;
            }
            if (player != null) {
                player.release();
                player = null;
                running = false;
            }
            pause();
            dragging = false;
            seeking = false;
            queued = -1;
            ready(false);
        }

        private void message(String text) {
            notice.setText(text);
            notice.setVisibility(VISIBLE);
        }

        private void unavailable() {
            release();
            play.setEnabled(true);
            play.setContentDescription("Retry Narration");
            play.setTooltipText(play.getContentDescription());
            message(STREAMING ? "Narration unavailable. Check your connection and tap play to retry. You can continue reading."
                    : "Audio unavailable. Tap play to retry or continue reading.");
        }
    }
}
