package io.github.atb00ker.stargazer;

import android.content.res.AssetFileDescriptor;
import android.content.res.ColorStateList;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.IOException;
import java.util.Locale;

/** One foreground reading at a time. Only an explicit tap starts or resumes playback. */
final class GuideNarration {
    private final MainActivity activity;
    private final AudioManager audio;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final AudioAttributes attributes = new AudioAttributes.Builder()
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .setUsage(AudioAttributes.USAGE_MEDIA).build();
    private final AudioFocusRequest focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(attributes)
            .setWillPauseWhenDucked(true)
            .setOnAudioFocusChangeListener(change -> {
                if (change < 0) stop();
            }).build();
    private Controls control;
    private MediaPlayer player;
    private boolean playing;
    private boolean seeking;

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!playing || player == null || control == null) return;
            if (!seeking) control.position(player.getCurrentPosition());
            main.postDelayed(this, 500);
        }
    };

    GuideNarration(MainActivity activity) {
        this.activity = activity;
        audio = activity.getSystemService(AudioManager.class);
    }

    View control(String recording) {
        return new Controls(recording);
    }

    private final class Controls extends LinearLayout {
        private final Button play;
        private final SeekBar seek;
        private final TextView time;

        Controls(String recording) {
            super(activity);
            setGravity(Gravity.CENTER_VERTICAL);
            setPadding(activity.dp(8), activity.dp(7), activity.dp(8), activity.dp(7));
            setBackground(activity.panel(MainActivity.SURFACE, 16));
            play = activity.button(activity.getString(R.string.play_story), () -> {
                control = this;
                toggle(recording);
            });
            activity.styleButton(play, true);
            addView(play, new LayoutParams(-2, -2));

            LinearLayout meter = new LinearLayout(activity);
            meter.setOrientation(VERTICAL);
            seek = new SeekBar(activity);
            seek.setContentDescription("Narration Position");
            seek.setProgressTintList(ColorStateList.valueOf(MainActivity.GOLD));
            seek.setThumbTintList(ColorStateList.valueOf(MainActivity.GOLD));
            seek.setEnabled(false);
            seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override public void onProgressChanged(SeekBar bar, int position, boolean fromUser) {
                    if (!fromUser || player == null || control != Controls.this) return;
                    showTime(position);
                    if (!seeking) player.seekTo(position);
                }

                @Override public void onStartTrackingTouch(SeekBar bar) {
                    seeking = true;
                }

                @Override public void onStopTrackingTouch(SeekBar bar) {
                    seeking = false;
                    if (player != null && control == Controls.this) player.seekTo(bar.getProgress());
                }
            });
            meter.addView(seek, new LayoutParams(-1, activity.dp(48)));
            time = activity.text("", 13);
            time.setGravity(Gravity.END);
            time.setTextColor(MainActivity.MUTED);
            time.setPadding(0, 0, activity.dp(12), 0);
            meter.addView(time, new LayoutParams(-1, -2));
            addView(meter, new LayoutParams(0, -2, 1));
        }

        void position(int milliseconds) {
            seek.setProgress(milliseconds);
            showTime(milliseconds);
        }

        private void showTime(int milliseconds) {
            time.setText(activity.getString(R.string.narration_time, clock(milliseconds), clock(seek.getMax())));
        }
    }

    private static String clock(int milliseconds) {
        int seconds = milliseconds / 1000;
        return String.format(Locale.getDefault(), "%d:%02d", seconds / 60, seconds % 60);
    }

    private void toggle(String recording) {
        try {
            if (player == null) {
                try (AssetFileDescriptor asset = activity.getAssets().openFd("narration/" + recording + ".ogg")) {
                    player = new MediaPlayer();
                    player.setAudioAttributes(attributes);
                    player.setDataSource(asset);
                    player.setOnErrorListener((failed, what, extra) -> {
                        if (player == failed) unavailable();
                        return true;
                    });
                    player.setOnCompletionListener(finished -> {
                        if (player == finished) stop();
                    });
                    player.setOnPreparedListener(ready -> {
                        if (player != ready || control == null) return;
                        control.seek.setMax(ready.getDuration());
                        control.seek.setEnabled(true);
                        control.position(0);
                        play();
                    });
                    control.play.setEnabled(false);
                    control.play.setText(R.string.loading_story);
                    player.prepareAsync();
                }
            } else if (playing) {
                player.pause();
                playing = false;
                main.removeCallbacks(tick);
                audio.abandonAudioFocusRequest(focus);
                control.play.setText(R.string.resume_story);
            } else {
                play();
            }
        } catch (IOException | IllegalArgumentException | IllegalStateException | SecurityException error) {
            unavailable();
        }
    }

    private void play() {
        if (audio == null || audio.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            unavailable();
            return;
        }
        try {
            player.start();
            playing = true;
            control.play.setEnabled(true);
            control.play.setText(R.string.pause_story);
            main.removeCallbacks(tick);
            main.post(tick);
        } catch (IllegalStateException error) {
            unavailable();
        }
    }

    private void unavailable() {
        stop();
        Toast.makeText(activity, "Audio unavailable. You can still read the story.", Toast.LENGTH_SHORT).show();
    }

    void stop() {
        main.removeCallbacks(tick);
        if (player != null) {
            player.release();
            player = null;
        }
        playing = false;
        seeking = false;
        if (control != null) {
            if (audio != null) audio.abandonAudioFocusRequest(focus);
            control.play.setEnabled(true);
            control.play.setText(R.string.play_story);
            control.seek.setEnabled(false);
            control.seek.setProgress(0);
            control.time.setText("");
            control = null;
        }
    }
}
