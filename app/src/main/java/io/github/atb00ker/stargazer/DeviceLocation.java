package io.github.atb00ker.stargazer;

import android.annotation.SuppressLint;
import android.content.Context;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.SystemClock;

final class DeviceLocation {
    interface Result {
        void found(Location location);
        void status(String message, boolean waiting);
    }

    private final LocationManager manager;
    private final Handler main;
    private LocationListener listener;
    private Runnable timeout;

    DeviceLocation(Context context, Handler main) {
        manager = context.getSystemService(LocationManager.class);
        this.main = main;
    }

    boolean available() {
        if (manager == null) return false;
        if (android.os.Build.VERSION.SDK_INT >= 28) return manager.isLocationEnabled();
        return enabled(LocationManager.GPS_PROVIDER) || enabled(LocationManager.NETWORK_PROVIDER);
    }

    @SuppressLint("MissingPermission")
    void start(boolean precise, Result result) {
        stop();
        if (!available()) {
            result.status("Location is turned off. Enable it in Settings or choose a city.", false);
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
        boolean listeningGps = precise && enabled(LocationManager.GPS_PROVIDER);
        if (!listeningGps) {
            result.status(precise ? "GPS is unavailable. Choose a nearby city."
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
                    result.status("GPS was turned off. Enable it in Settings or choose a city.", false);
                }
            }
            @Override public void onProviderEnabled(String provider) { }
            @Override public void onStatusChanged(String provider, int status, Bundle extras) { }
        };
        try {
            manager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1_000, 0, listener, main.getLooper());
        } catch (IllegalArgumentException | SecurityException failure) {
            stop();
            result.status("GPS could not start. Check location access or choose a city.", false);
            return;
        }
        result.status("Looking for satellites… Try a clear view of the sky. You can choose a city while you wait.", true);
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
