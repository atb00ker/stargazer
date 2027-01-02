# Stargazer Architecture

## Android application

Use a native app for Android API 26 and later. The camera screen owns rear-camera lifecycle and renders an optional overlay. The observing position and time are inputs to the astronomical projection. The orientation layer combines device sensor readings with explicit alignment corrections and quality state. Give the unprojected guide and drawn sky their own navigation so camera and GPS are optional outside live AR.

## Catalog, projection and alignment

Package the object catalog, constellation figures, city table and guide text with stable object identifiers. Reuse an object's identity in drawn sky, camera marks, search, tours and guide pages. Compute horizon-relative coordinates from UTC, position and catalog objects, then project through the preview using its orientation and geometry. Gate heading-sensitive marks on sensor reliability. The visual alignment path evaluates observed bright spots against expected targets with bounded correction and stability checks. Manual alignment gives the user a direct recovery path. No frame or sensor data is sent to a service.

## Narration and distribution

Build two application editions with isolated application identities and storage. Bundle playback audio with the offline edition, which has no network permission. The streaming edition retrieves only requested narration for the exact revision packaged in that APK. Keep playback and position state local to the edition. Separate repeatable build and emulator tests from physical-device camera, accuracy and performance validation. APK delivery uses GitHub build artifacts and releases as available.
