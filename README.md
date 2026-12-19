# Stargazer

Point an Android phone at the night sky and switch on AR to trace constellation figures over the live rear camera. Tap a mark to identify it and open its field guide entry. The guide also works on its own.

## First observation

1. Open the camera and allow permission. Use **Field Guide** to read without granting camera access.
2. Tap **AR off** to turn on constellation marks. Use **Location** to get a position from the phone or search for a nearby city from the bundled list. If the phone is still looking for satellites, you can pick a city while you wait. Manual coordinates are available in the location screen.
3. Point at a recognizable bright star. If the app reports uncertain heading, step away from metal or magnets and move the phone slowly through a figure eight.
4. Tap a star, line or label. Use **Read Entry** for the full article, then **Back** to return. Tap **AR on** to clear the overlay.

The phone predicts where stars are from the clock, location and sensors. Clouds, city lights and a phone camera's sensitivity can hide real stars. The [pointing notes](docs/pointing.md) explain alignment limits and recovery.

The app has no internet permission. All 88 constellations, 1,025 star profiles and the credits ship in the package. Camera frames stay in the preview. A selected city or manually entered location stays in app storage. Device fixes remain in memory. See [city coverage and credits](docs/cities.md).

## Build and check

Use JDK 17, Android SDK platform 35 and build-tools 35.0.0. Android 8.0 (API 26) is the minimum target. Live AR needs a working rear camera and orientation sensors. There are no third-party runtime libraries.

```sh
python3 tools/catalog.py
./gradlew test lint assembleDebug assembleRelease verifyOfflineManifest
```

The debug APK is a test build. The release APK built by this workflow is unsigned and requires signing before Android will install it. The Android Actions job makes its debug test APK available as a workflow artifact. Physical validation and a distributable release are tracked separately.

The **Field Guide** includes a short story and bundled English narration for every constellation. Tap **Play Story** to listen. At the end of the guide list, **Observing Tips and Sources** includes observing advice, credits and local license text.

See the [catalog and content license](docs/catalog.md), [story sources and audio generation](docs/stories.md), [performance protocol](docs/performance.md) and [F-Droid submission setup](docs/fdroid.md). The Android code uses the MIT License. Bundled datasets and adaptations retain their documented Creative Commons terms.
