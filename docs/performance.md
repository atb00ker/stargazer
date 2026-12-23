# Android field test

## Reference devices

Use a retail Moto G5 Plus XT1687 (2 GB RAM variant, stock Android 8.1/API 27, rear camera, accelerometer, magnetometer and gyroscope) as the low-end reference. Compare with a Pixel 6a (6 GB RAM, rear wide camera, accelerometer, magnetometer and gyroscope). Record the actual build, RAM and Camera2 field of view and sensor inventory before each run. Verify API 26 separately with an Android 8.0 emulator or physical device. API 26 keeps Android 8 devices eligible and provides a practical baseline for the platform camera and sensor APIs. Camera and compatible orientation sensors determine AR availability. The guide works without them.

## Release targets

| Measurement | Low-end target |
| --- | --- |
| APK and installed size including the offline guide | Record both sizes for each release |
| Median cold start to setup with a saved location | ≤ 2 seconds |
| Median from Open Camera to live preview with permission granted | ≤ 2 seconds |
| Median AR on to aligned overlay with a saved location and reliable heading | ≤ 1 second |
| P95 frame time during AR pan | ≤ 33 ms |
| Tap to overlay removal | ≤ 100 ms |
| Peak total proportional set size | ≤ 140 MiB |
| Battery loss over 15 minutes | ≤ 5 percentage points and ≤ 2 points above camera-only |
| P95 frame time in last minute compared with first minute | ≤ 25% increase |
| Angular error against confirmed bright stars, center and edges | ≤ 5° median and ≤ 10° maximum |
| Stationary jitter over ten seconds with reliable sensors | ≤ 1° RMS angular displacement |
| Lag while tracking a slow pan | ≤ 150 ms |

The guide includes substantial offline text and audio. Package size is recorded separately from camera startup, memory and frame timing.

## Reproduction

Record build SHA, Android build, hardware, ambient temperature and observing conditions. Use airplane mode, 30% fixed brightness, a saved observing location and the rear camera. Start each session with a cool, unplugged phone at similar battery charge. Force-stop between five cold launches and use frame timestamps or an external recording to time setup, then time live preview from the Open Camera tap. Capture toggle response separately. Measure initial setup separately on a fresh install with no cached location.

Run two 15-minute sessions, one with AR off and one with AR on. Repeat the same 30-second sweep and pause pattern for ten minutes, spend three minutes browsing the guide and spend two minutes back in the camera. Save Android frame timing, periodic memory, first and final thermal and battery readings, APK bytes and installed size. Alternate session order on repeat. Compare frame times from equivalent camera intervals at the start and end.

Observe at least three known stars at different azimuths and elevations. Use timestamps, identifiable preview points and the effective field of view to convert marker displacement to angles. Measure stationary jitter with the phone fixed, then record lag during a slow pan against the same visible star. Repeat with compass interference and verify recovery separately. Keep observation coordinates out of public logs.

## Automatic tracking comparison

Repeat the AR session with **Settings → Automatic Sky Tracking** on, then off. Keep the scene, brightness and sweep pattern comparable. Record whether Settings reports a match, a wait or a fallback. Compare all targets above between the two. Confirm the analysis workers stay idle when tracking or AR is off, and stop when the guide opens or the phone is locked.

Use a steady mount for center, edge and return-to-start measurements. Measure angular error on an independent star before and after each lock. Try stars alone, partial and full Moon, manual alignment followed by automatic refinement, and a slow sweep away and back. Include streetlights, windows, headlight glare, cloud and a blank indoor ceiling. Count false locks separately from missed matches. Verify that losing sight of the sky causes a smooth return to sensor pointing. Record hardware, conditions and aggregate results without images or location.
