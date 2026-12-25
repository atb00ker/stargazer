<!-- markdownlint-disable MD033 MD041 -->

<div align="center">

<img src="docs/brand/logo/svg/stargazer-icon.svg" width="88" height="88" alt="" />

# Stargazer

[![Android](https://github.com/atb00ker/stargazer/actions/workflows/android.yml/badge.svg)](https://github.com/atb00ker/stargazer/actions/workflows/android.yml) [![License: MIT](https://img.shields.io/badge/license-MIT-blue.svg)](LICENSE)

</div>

Point an Android phone at the night sky and switch on AR to trace constellation figures over the live rear camera. Tap a mark to identify it and open its field guide entry. The guide also works on its own.

## First observation

1. On the setup screen, allow camera access and choose an observing location. **Field Guide** is available from the start, without permissions.
2. Choose a city, enter coordinates, or select **Use Device Location**. If location is off, use **Turn On Device Location** to open Android Settings. Return to Stargazer to continue. **Finding Location…** stays visible while GPS searches.
3. The camera opens as soon as both setup checks are ready. Turn on AR and point at a recognizable bright star. If the app reports uncertain heading, step away from metal or magnets and move the phone slowly through a figure eight.
4. Tap a star, line or label. Use **Read Entry** for the full article, then **Back** to return. Tap **AR On** to clear the overlay.

Hold the phone steady with the Moon, a planet or a bright star in view. After about two seconds the app recognizes it and corrects the compass and tilt. One very bright object is enough, and patterns such as Orion's Belt work too. You can also open **Menu → Align the Sky**, choose what you see and tap it in the camera view.

Open **Menu** in the camera bar for **Tours**, the **Field Guide** and **Location**, or to turn off **Constellation Figures** or **Automatic Sky Tracking**. The menu also names the object that the camera last recognized.

The camera fills the screen. The bar at the top shows the time and, with AR on, the direction and height that the phone points at. Use the down arrow in the camera bar to hide the controls and keep only that bar. Tap the sky to show them again.

Tap **VR** to replace the camera with a painted sky that follows the phone. It shows the stars, planets, the Moon with its current phase, the Milky Way and cloud-like constellation figures. It also works under cloud and by day. The [figure notes](docs/figures.md) say which parts are real. Tap **Camera** to return.

**Menu → Tours** walks through what is above the horizon now, such as tonight's highlights, the planets or the zodiac. An arrow and short directions lead to each stop. When you arrive, the app says what you are looking at. **Find in Sky** in a field guide entry leads to a single object in the same way.

The moon button in the top bar turns on **Night Mode**. The whole app becomes dim red, so your eyes stay used to the dark. Lower the screen brightness as well.

The phone predicts where stars are from the clock, location and sensors. Clouds, city lights and a phone camera's sensitivity can hide real stars. The [pointing notes](docs/pointing.md) explain alignment limits and recovery.

Both editions include all 88 constellations, 1,025 star profiles and the credits. Optional tracking processes brightness samples in memory on the phone. No camera images are saved or uploaded. A selected city or manually entered location stays in app storage. Device fixes remain in memory. See [city coverage and credits](docs/cities.md).

## Editions

- **Stargazer** includes the complete narration library and works in airplane mode from first launch. Camera and location are its only runtime permission prompts.
- **Stargazer Streaming** keeps the guide and charts on the phone and plays narration from the exact GitHub commit used to build the APK. It connects when you ask to play audio. If the connection drops, you can continue reading and retry playback.

In both editions, narration continues when you lock the screen or leave the app. Android's media controls can pause or stop playback. You can resume from the saved position in the Field Guide.

## Build and check

Use JDK 17, Android SDK platform 35 and build-tools 35.0.0. Android 8.0 (API 26) is the minimum target. Live AR needs a working rear camera and orientation sensors. There are no third-party runtime libraries.

```sh
python3 tools/catalog.py
./gradlew test lint assembleDebug assembleRelease verifyOfflineManifest
```

The Android Actions job publishes `stargazer-offline-test-apk` and `stargazer-streaming-test-apk` for testing. Both editions can be installed together. The unsigned release artifacts require signing before installation. The F-Droid recipe builds the offline edition. The separate **Emulator** job installs the offline edition in airplane mode on Android 8 and Android 15 and walks through setup, camera, sky taps and guide. It runs when the walkthrough changes, and by hand from the Actions tab. Physical validation and distributable releases are tracked separately.

In the **Field Guide**, each constellation starts with its chart and observing notes, followed by **Notable Stars** and **Nearby Constellations**. Scroll to **Stories** for a full chapter on every constellation, from ancient mythology to the people and discoveries behind later figures. Chapters have a table of contents, remember your reading position and include English narration. Shorter **Companion Stories** explore individual figures and stars. Search by name, by designation such as Alpha Orionis or 58 Ori, by HIP number or by a familiar pattern such as Big Dipper. **Observing Tips** is a separate page. Credits, references and licenses live under **About Stargazer**.

See the [catalog and content license](docs/catalog.md), [story sources and audio generation](docs/stories.md), [performance protocol](docs/performance.md) and [F-Droid submission setup](docs/fdroid.md). The Android code uses the MIT License. Bundled datasets and adaptations retain their documented Creative Commons terms.

## Trademarks

The Stargazer™ name and logo are trademarks of this project and are not covered by the license. See [TRADEMARKS.md](TRADEMARKS.md) before using them anywhere else.
