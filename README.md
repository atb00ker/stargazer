# Stargazer

Point an Android phone at the night sky and switch on AR to trace constellation figures over the live rear camera. Tap a mark to identify it and open its field guide entry. The guide also works on its own.

## First observation

1. On the setup screen, allow camera access and choose an observing location. **Field Guide** is available from the start, without permissions.
2. Choose a city, enter coordinates, or select **Use Device Location**. If location is off, use **Turn On Device Location** to open Android Settings. Return to Stargazer to continue. **Finding Location…** stays visible while GPS searches.
3. When both setup checks are ready, select **Open Camera** and turn on AR. Point at a recognizable bright star. If the app reports uncertain heading, step away from metal or magnets and move the phone slowly through a figure eight.
4. Tap a star, line or label. Use **Read Entry** for the full article, then **Back** to return. Tap **AR On** to clear the overlay.

The phone predicts where stars are from the clock, location and sensors. Clouds, city lights and a phone camera's sensitivity can hide real stars. The [pointing notes](docs/pointing.md) explain alignment limits and recovery.

The app has no internet permission. All 88 constellations, 1,025 star profiles and the credits ship in the package. Camera frames stay in the preview. A selected city or manually entered location stays in app storage. Device fixes remain in memory. See [city coverage and credits](docs/cities.md).

## Build and check

Use JDK 17, Android SDK platform 35 and build-tools 35.0.0. Android 8.0 (API 26) is the minimum target. Live AR needs a working rear camera and orientation sensors. There are no third-party runtime libraries.

```sh
python3 tools/catalog.py
./gradlew test lint assembleDebug assembleRelease verifyOfflineManifest
```

The debug APK is a test build. The release APK built by this workflow is unsigned and requires signing before Android will install it. The Android Actions job makes its debug test APK available as a workflow artifact. Physical validation and a distributable release are tracked separately.

In the **Field Guide**, each constellation starts with its chart and observing notes, followed by **Notable Stars** and **Nearby Constellations**. **Stories** includes a full chapter for every constellation, from ancient mythology to the people and discoveries behind later figures. Chapters have a table of contents, remember your reading position and include offline English narration. Shorter **Companion Stories** explore individual figures and stars. **Observing Tips** is a separate page. Credits, references and licenses live under **About Stargazer**.

See the [catalog and content license](docs/catalog.md), [story sources and audio generation](docs/stories.md), [performance protocol](docs/performance.md) and [F-Droid submission setup](docs/fdroid.md). The Android code uses the MIT License. Bundled datasets and adaptations retain their documented Creative Commons terms.
