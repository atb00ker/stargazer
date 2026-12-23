package io.github.atb00ker.stargazer;

import android.annotation.SuppressLint;
import android.content.Context;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.SystemClock;
import android.provider.Settings;

final class DeviceLocation {
    interface Result {
        void found(Location location);
        void status(String message, boolean waiting);
        void settingsRequired(String message);
    }

    private final Context context;
    private final LocationManager manager;
    private final Handler main;
    private LocationListener listener;
    private Runnable timeout;

    DeviceLocation(Context context, Handler main) {
        this.context = context.getApplicationContext();
        manager = context.getSystemService(LocationManager.class);
        this.main = main;
    }

    boolean supported() {
        return manager != null;
    }

    @SuppressWarnings("deprecation")
    String settingsProblem() {
        if (!supported()) return null;
        boolean locationEnabled = Build.VERSION.SDK_INT >= 28 ? manager.isLocationEnabled()
                : Settings.Secure.getInt(context.getContentResolver(), Settings.Secure.LOCATION_MODE,
                        Settings.Secure.LOCATION_MODE_OFF) != Settings.Secure.LOCATION_MODE_OFF;
        if (!locationEnabled) return "Device location is off. Turn it on in Android Settings to use GPS.";
        try {
            if (manager.getAllProviders().contains(LocationManager.GPS_PROVIDER)
                    && !manager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                return "GPS is off. Enable it in Android Location Settings.";
            }
        } catch (IllegalArgumentException | SecurityException ignored) {
            // Some providers cannot be inspected before app access is granted.
        }
        return null;
    }

    @SuppressLint("MissingPermission")
    void start(boolean precise, Result result) {
        stop();
        if (!supported()) {
            result.status("Device location is unavailable. Choose a nearby city.", false);
            return;
        }
        String settingsProblem = settingsProblem();
        if (settingsProblem != null) {
            result.settingsRequired(settingsProblem);
            return;
        }
        // Read fixes Android already has. Only the GPS provider is actively requested.
        Location cached = null;
        for (String provider : manager.getAllProviders()) {
            try {
                Location fix = manager.getLastKnownLocation(provider);
                if (usable(fix) && (cached == null || fix.getElapsedRealtimeNanos() > cached.getElapsedRealtimeNanos())) {
                    cached = fix;
                }
            } catch (IllegalArgumentException | SecurityException ignored) {
                // A provider can be absent or require precise permission.
            }
        }
        if (cached != null) {
            result.found(cached);
            return;
        }
        // From Android 12, GPS also serves apps with approximate access, with a coarsened position.
        boolean listeningGps = (precise || Build.VERSION.SDK_INT >= 31) && enabled(LocationManager.GPS_PROVIDER);
        if (!listeningGps) {
            result.status(precise || Build.VERSION.SDK_INT >= 31 ? "GPS is unavailable. Choose a nearby city."
                    : "Android has no recent approximate fix. Choose a city or allow precise location in Settings.", false);
            return;
        }
        listener = new LocationListener() {
            @Override public void onLocationChanged(Location location) {
                if (listener == this && usable(location)) {
                    stop();
                    result.found(location);
                }
            }
            @Override public void onProviderDisabled(String provider) {
                if (listener == this && LocationManager.GPS_PROVIDER.equals(provider)) {
                    stop();
                    result.settingsRequired("GPS was turned off. Turn it on in Android Settings or choose a city.");
                }
            }
            @Override public void onProviderEnabled(String provider) { }
            @Override public void onStatusChanged(String provider, int status, Bundle extras) { }
        };
        try {
            manager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1_000, 0, listener, main.getLooper());
        } catch (IllegalArgumentException | SecurityException failure) {
            stop();
            String problem = settingsProblem();
            if (problem != null) result.settingsRequired(problem);
            else result.status("GPS could not start. Check location access or choose a city.", false);
            return;
        }
        result.status("GPS can take a minute. Try a clear view of the sky, or choose a city while you wait.", true);
        timeout = () -> {
            stop();
            result.status("GPS is taking longer than usual. Try again outside or choose a nearby city.", false);
        };
        main.postDelayed(timeout, 90_000);
    }

    void stop() {
        if (timeout != null) main.removeCallbacks(timeout);
        timeout = null;
        if (listener != null && manager != null) {
            try {
                manager.removeUpdates(listener);
            } catch (SecurityException ignored) {
                // Permission may have been revoked while the picker was open.
            }
        }
        listener = null;
    }

    private boolean enabled(String provider) {
        try {
            return manager.isProviderEnabled(provider);
        } catch (IllegalArgumentException | SecurityException ignored) {
            return false;
        }
    }

    private static boolean usable(Location fix) {
        return fix != null && fix.hasAccuracy() && FixQuality.usable(fix.getLatitude(), fix.getLongitude(),
                fix.getAccuracy(), fix.getElapsedRealtimeNanos(), SystemClock.elapsedRealtimeNanos());
    }
}
