package io.github.atb00ker.stargazer;

import android.content.res.AssetFileDescriptor;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.widget.Button;
import android.widget.Toast;

import java.io.IOException;

/** One foreground reading at a time. Only an explicit tap starts or resumes playback. */
final class GuideNarration {
    private final MainActivity activity;
    private final AudioManager audio;
    private final AudioAttributes attributes = new AudioAttributes.Builder()
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .setUsage(AudioAttributes.USAGE_MEDIA).build();
    private final AudioFocusRequest focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(attributes)
            .setWillPauseWhenDucked(true)
            .setOnAudioFocusChangeListener(change -> {
                if (change < 0) stop();
            }).build();
    private Button control;
    private MediaPlayer player;
    private boolean playing;

    GuideNarration(MainActivity activity) {
        this.activity = activity;
        audio = activity.getSystemService(AudioManager.class);
    }

    Button control(String id) {
        Button button = new Button(activity);
        button.setAllCaps(false);
        button.setText(R.string.play_story);
        button.setMinimumHeight(activity.dp(48));
        activity.styleButton(button, true);
        button.setOnClickListener(view -> {
            control = button;
            toggle(id);
        });
        return button;
    }

    private void toggle(String id) {
        try {
            if (player == null) {
                try (AssetFileDescriptor asset = activity.getAssets().openFd("narration/" + id + ".ogg")) {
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
                        if (player == ready) play();
                    });
                    control.setEnabled(false);
                    control.setText(R.string.loading_story);
                    player.prepareAsync();
                }
            } else if (playing) {
                player.pause();
                playing = false;
                audio.abandonAudioFocusRequest(focus);
                control.setText(R.string.resume_story);
            } else {
                play();
            }
        } catch (IOException | IllegalArgumentException | IllegalStateException | SecurityException error) {
            unavailable();
        }
    }

    private void play() {
        if (audio.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            unavailable();
            return;
        }
        try {
            player.start();
            playing = true;
            control.setEnabled(true);
            control.setText(R.string.pause_story);
        } catch (IllegalStateException error) {
            unavailable();
        }
    }

    private void unavailable() {
        stop();
        Toast.makeText(activity, "Audio unavailable. You can still read the story.", Toast.LENGTH_SHORT).show();
    }

    void stop() {
        if (control == null) return;
        if (player != null) {
            player.release();
            player = null;
        }
        audio.abandonAudioFocusRequest(focus);
        playing = false;
        if (control != null) {
            control.setEnabled(true);
            control.setText(R.string.play_story);
            control = null;
        }
    }
}
