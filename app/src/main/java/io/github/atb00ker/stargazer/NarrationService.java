package io.github.atb00ker.stargazer;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.content.res.AssetFileDescriptor;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.MediaPlayer;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Binder;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;

import java.io.IOException;
import java.net.URL;
import java.util.LinkedHashSet;
import java.util.Set;

/** Owns narration independently of the activity and its story views. */
public final class NarrationService extends Service {
    static final boolean STREAMING = !BuildConfig.NARRATION_BASE_URL.isEmpty();
    private static final String PLAY = "narration.play";
    private static final String PAUSE = "narration.pause";
    private static final String STOP = "narration.stop";
    private static final String CHANNEL = "narration";
    private static final int NOTIFICATION_ID = 1;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Set<Runnable> listeners = new LinkedHashSet<>();
    private final PlayerBinder binder = new PlayerBinder();
    private final Runnable tick = this::updateClock;
    private final Runnable connectionTimeout = this::unavailable;
    private final AudioAttributes attributes = new AudioAttributes.Builder()
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).setUsage(AudioAttributes.USAGE_MEDIA).build();
    private final AudioFocusRequest focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(attributes).setWillPauseWhenDucked(true)
            .setOnAudioFocusChangeListener(change -> {
                if (change < 0) pause();
            }, main).build();

    private SharedPreferences positions;
    private AudioManager audio;
    private MediaSession session;
    private PendingIntent openApp;
    private MediaPlayer player;
    private NarrationStream stream;
    private String key;
    private String title;
    private String notice;
    private int duration;
    private int position;
    private int lastSaved;
    private int queued = -1;
    private boolean failed;
    private boolean foreground;
    private boolean wantsPlayback;
    private boolean hasFocus;
    private boolean running;
    private boolean scrubbing;
    private boolean seeking;

    final class PlayerBinder extends Binder {
        NarrationService service() { return NarrationService.this; }
    }

    record Status(int duration, int position, boolean playing, boolean loading, boolean failed, String notice) {}

    static void play(Context context, String recording, String key, String title) {
        Intent intent = new Intent(context, NarrationService.class).setAction(PLAY)
                .putExtra("recording", recording).putExtra("key", key).putExtra("title", title);
        context.startForegroundService(intent);
    }

    @Override public void onCreate() {
        super.onCreate();
        positions = getSharedPreferences("narration_positions", MODE_PRIVATE);
        audio = getSystemService(AudioManager.class);
        getSystemService(NotificationManager.class).createNotificationChannel(
                new NotificationChannel(CHANNEL, "Story Playback", NotificationManager.IMPORTANCE_LOW));
        session = new MediaSession(this, "Stargazer Narration");
        openApp = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE);
        session.setSessionActivity(openApp);
        session.setCallback(new MediaSession.Callback() {
            @Override public void onPause() { pause(); }
            @Override public void onStop() { stopPlayback(); }
            @Override public void onCustomAction(String action, Bundle extras) {
                if (STOP.equals(action)) stopPlayback();
            }
            @Override public void onSeekTo(long target) {
                if (duration > 0) seekTo((int) Math.max(0, Math.min(duration, target)));
            }
        }, main);
    }

    @Override public IBinder onBind(Intent intent) { return binder; }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? null : intent.getAction();
        if (PAUSE.equals(action)) {
            pause();
        } else if (STOP.equals(action) || !PLAY.equals(action)) {
            stopPlayback();
        } else {
            String requestedKey = intent.getStringExtra("key");
            boolean same = requestedKey.equals(key);
            if (!same) {
                savePosition();
                releasePlayer();
                select(requestedKey, intent.getStringExtra("title"));
            }
            try {
                foreground = true;
                wantsPlayback = true;
                session.setActive(true);
                publishSession();
                Notification notification = notification();
                if (Build.VERSION.SDK_INT >= 29) {
                    startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
                } else {
                    startForeground(NOTIFICATION_ID, notification);
                }
                if (player == null) prepare(intent.getStringExtra("recording"));
                else if (duration > 0) playPrepared();
            } catch (IllegalStateException | SecurityException error) {
                unavailable();
            }
        }
        return START_NOT_STICKY;
    }

    private Notification notification() {
        return new Notification.Builder(this, CHANNEL).setSmallIcon(android.R.drawable.ic_media_play)
                .setContentTitle(title).setContentText(getString(R.string.app_name))
                .setContentIntent(openApp).setVisibility(Notification.VISIBILITY_PUBLIC)
                .setCategory(Notification.CATEGORY_TRANSPORT).setOnlyAlertOnce(true).setOngoing(true)
                .addAction(new Notification.Action.Builder(android.R.drawable.ic_media_pause,
                        "Pause", action(PAUSE, 1)).build())
                .addAction(new Notification.Action.Builder(android.R.drawable.ic_menu_close_clear_cancel,
                        "Stop", action(STOP, 2)).build())
                .setStyle(new Notification.MediaStyle().setMediaSession(session.getSessionToken())
                        .setShowActionsInCompactView(0, 1)).build();
    }

    private PendingIntent action(String name, int request) {
        return PendingIntent.getService(this, request, new Intent(this, NarrationService.class).setAction(name),
                PendingIntent.FLAG_IMMUTABLE);
    }

    void observe(Runnable listener) { listeners.add(listener); }
    void forget(Runnable listener) { listeners.remove(listener); }

    Status status(String requestedKey) {
        if (!requestedKey.equals(key)) {
            return new Status(0, positions.getInt(requestedKey, 0), false, false, false, null);
        }
        return new Status(duration, position, wantsPlayback, player != null && duration == 0, failed, notice);
    }

    void inspect(String recording, String requestedKey, String requestedTitle) {
        if (STREAMING || wantsPlayback || requestedKey.equals(key)) return;
        savePosition();
        releasePlayer();
        select(requestedKey, requestedTitle);
        prepare(recording);
    }

    private void select(String requestedKey, String requestedTitle) {
        key = requestedKey;
        title = requestedTitle;
        lastSaved = position = positions.getInt(key, 0);
        notice = null;
        failed = false;
    }

    private void prepare(String recording) {
        failed = false;
        notice = STREAMING ? "Connecting to narration…" : null;
        try {
            player = new MediaPlayer();
            player.setAudioAttributes(attributes);
            player.setWakeMode(getApplicationContext(), PowerManager.PARTIAL_WAKE_LOCK);
            if (STREAMING) {
                stream = new NarrationStream(new URL(BuildConfig.NARRATION_BASE_URL + recording + ".ogg"));
                player.setDataSource(stream);
                main.postDelayed(connectionTimeout, 20_000);
            } else {
                try (AssetFileDescriptor asset = getAssets().openFd("narration/" + recording + ".ogg")) {
                    player.setDataSource(asset);
                }
            }
            player.setOnPreparedListener(this::prepared);
            player.setOnSeekCompleteListener(this::seekComplete);
            player.setOnErrorListener((source, what, detail) -> {
                if (source == player) unavailable();
                return true;
            });
            player.setOnCompletionListener(source -> {
                if (source != player || seeking || scrubbing) return;
                running = false;
                position = 0;
                pause();
                seekTo(0);
            });
            player.setOnInfoListener((source, what, extra) -> {
                if (!STREAMING || source != player) return false;
                if (what == MediaPlayer.MEDIA_INFO_BUFFERING_START) notice = "Buffering narration…";
                else if (what == MediaPlayer.MEDIA_INFO_BUFFERING_END) notice = null;
                else return false;
                changed();
                return true;
            });
            player.prepareAsync();
            changed();
        } catch (IOException | IllegalArgumentException | IllegalStateException | SecurityException error) {
            unavailable();
        }
    }

    private void prepared(MediaPlayer source) {
        if (source != player) return;
        main.removeCallbacks(connectionTimeout);
        duration = source.getDuration();
        if (duration <= 0) {
            unavailable();
            return;
        }
        notice = null;
        if (position >= duration) position = 0;
        if (position != 0) seekTo(position);
        if (player == null) return;
        if (wantsPlayback) playPrepared();
        else changed();
    }

    private void playPrepared() {
        if (!hasFocus) {
            hasFocus = audio != null && audio.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
            if (!hasFocus) {
                notice = "Audio is in use. Try again when it’s available.";
                pause();
                return;
            }
        }
        notice = null;
        if (position >= duration) seekTo(0);
        startIfReady();
        main.removeCallbacks(tick);
        if (wantsPlayback) main.post(tick);
        changed();
    }

    private void startIfReady() {
        if (!wantsPlayback || !hasFocus || running || scrubbing || seeking || player == null) return;
        try {
            player.start();
            running = true;
            publishSession();
        } catch (IllegalStateException error) {
            unavailable();
        }
    }

    void startScrub(String requestedKey) {
        if (!requestedKey.equals(key) || duration == 0) return;
        scrubbing = true;
        suspendAudio();
    }

    void finishScrub(String requestedKey, int target) {
        if (!requestedKey.equals(key)) return;
        scrubbing = false;
        seekTo(target);
    }

    void seek(String requestedKey, int target) {
        if (requestedKey.equals(key)) seekTo(target);
    }

    private void seekTo(int target) {
        if (duration == 0 || player == null) return;
        position = Math.max(0, Math.min(duration, target));
        if (seeking) {
            queued = position;
        } else {
            seeking = true;
            try {
                player.seekTo(position, MediaPlayer.SEEK_CLOSEST);
            } catch (IllegalStateException error) {
                unavailable();
                return;
            }
        }
        if (!wantsPlayback) savePosition();
        changed();
    }

    private void seekComplete(MediaPlayer source) {
        if (source != player) return;
        seeking = false;
        if (queued >= 0) {
            int target = queued;
            queued = -1;
            seekTo(target);
        } else {
            startIfReady();
        }
    }

    private void updateClock() {
        if (!wantsPlayback || player == null) return;
        if (running && !scrubbing && !seeking) {
            position = player.getCurrentPosition();
            if (Math.abs(position - lastSaved) >= 5000) savePosition();
            notifyViews();
        }
        if (wantsPlayback) main.postDelayed(tick, 250);
    }

    void pause(String requestedKey) {
        if (requestedKey.equals(key)) pause();
    }

    private void pause() {
        wantsPlayback = false;
        main.removeCallbacks(tick);
        if (running && !seeking && !scrubbing && player != null) position = player.getCurrentPosition();
        suspendAudio();
        if (hasFocus) {
            hasFocus = false;
            audio.abandonAudioFocusRequest(focus);
        }
        savePosition();
        if (foreground) {
            foreground = false;
            session.setActive(false);
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf();
        }
        changed();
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

    private void savePosition() {
        if (key != null && position != lastSaved) {
            positions.edit().putInt(key, position).apply();
            lastSaved = position;
        }
    }

    private void releasePlayer() {
        main.removeCallbacks(connectionTimeout);
        if (stream != null) {
            stream.close();
            stream = null;
        }
        if (player != null) {
            player.release();
            player = null;
        }
        duration = 0;
        running = false;
        seeking = false;
        scrubbing = false;
        queued = -1;
    }

    private void stopPlayback() {
        pause();
        releasePlayer();
        notice = null;
        changed();
        stopSelf();
    }

    private void unavailable() {
        releasePlayer();
        failed = true;
        notice = STREAMING ? "Narration unavailable. Check your connection and tap play to retry. You can continue reading."
                : "Audio unavailable. Tap play to retry or continue reading.";
        pause();
    }

    private void changed() {
        publishSession();
        notifyViews();
    }

    private void notifyViews() {
        for (Runnable listener : listeners) listener.run();
    }

    private void publishSession() {
        if (!foreground) return;
        session.setMetadata(new MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, getString(R.string.app_name))
                .putLong(MediaMetadata.METADATA_KEY_DURATION, duration).build());
        int state = running ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_BUFFERING;
        session.setPlaybackState(new PlaybackState.Builder().setActions(
                        PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_STOP | PlaybackState.ACTION_SEEK_TO)
                .addCustomAction(STOP, "Stop", android.R.drawable.ic_menu_close_clear_cancel)
                .setState(state, position, running ? 1 : 0).build());
    }

    @Override public void onDestroy() {
        pause();
        releasePlayer();
        session.release();
        super.onDestroy();
    }
}
