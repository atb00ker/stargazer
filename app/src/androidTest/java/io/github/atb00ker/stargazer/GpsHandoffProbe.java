package io.github.atb00ker.stargazer;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.location.Criteria;
import android.location.Location;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityNodeInfo;

/** Exercise the real GPS callback on a disposable device using an accurate test fix. */
public final class GpsHandoffProbe extends Instrumentation {
    @Override public void onCreate(Bundle arguments) {
        super.onCreate(arguments);
        start();
    }

    @Override public void onStart() {
        Bundle result = new Bundle();
        try {
            Intent intent = new Intent(getTargetContext(), MainActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            MainActivity activity = (MainActivity) startActivitySync(intent);
            verifyHandoff(activity.getSystemService(LocationManager.class));
            result.putString("stream", "Camera opened automatically after the GPS fix.\n");
            finish(Activity.RESULT_OK, result);
        } catch (Exception | AssertionError error) {
            result.putString("stream", android.util.Log.getStackTraceString(error));
            finish(Activity.RESULT_CANCELED, result);
        }
    }

    private void verifyHandoff(LocationManager manager) {
        String gps = LocationManager.GPS_PROVIDER;
        manager.addTestProvider(gps, false, true, false, false, true, true, true,
                Criteria.POWER_LOW, Criteria.ACCURACY_FINE);
        try {
            manager.setTestProviderEnabled(gps, true);
            tap("Choose Location");
            tap("Use Device Location");
            visible("Finding Location");
            Location fix = new Location(gps);
            fix.setLatitude(51.5072);
            fix.setLongitude(-0.1276);
            fix.setAccuracy(8);
            fix.setTime(System.currentTimeMillis());
            fix.setElapsedRealtimeNanos(SystemClock.elapsedRealtimeNanos());
            manager.setTestProviderLocation(gps, fix);
            visible("AR Off");
        } finally {
            manager.removeTestProvider(gps);
        }
    }

    private void tap(String label) {
        AccessibilityNodeInfo node = visible(label);
        while (node != null && !node.isClickable()) node = node.getParent();
        if (node == null || !node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            throw new AssertionError("Could not tap " + label);
        }
    }

    private AccessibilityNodeInfo visible(String label) {
        for (int attempt = 0; attempt < 40; attempt++) {
            AccessibilityNodeInfo root = getUiAutomation().getRootInActiveWindow();
            if (root != null) {
                for (AccessibilityNodeInfo node : root.findAccessibilityNodeInfosByText(label)) {
                    if (node.isVisibleToUser()) return node;
                }
            }
            SystemClock.sleep(150);
        }
        throw new AssertionError("Missing screen text " + label);
    }
}
