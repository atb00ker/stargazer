# Preparing Stargazer for F-Droid

This setup prepares a source submission. It does not publish an app, create a release tag, or handle signing keys. F-Droid reviews the submission, builds from the public source revision and signs accepted builds with its own app key. Android cannot install the unsigned APK. A debug install uses a different signing key, so switching to an F-Droid build generally requires uninstalling the test app and losing its saved settings.

## Check the candidate

Use OpenJDK 17, Android platform 35 and build-tools 35.0.0. Run the following in a clean checkout of the intended release commit.

```sh
python3 tools/catalog.py
./gradlew testOfflineDebugUnitTest lintOffline assembleOfflineDebug assembleOfflineRelease verifyOfflineManifest
python3 tools/fdroid.py verify "$ANDROID_HOME/build-tools/35.0.0/aapt" \
  app/build/outputs/apk/offline/release/app-offline-release-unsigned.apk
```

The Gradle checks reject Internet access in the merged release manifest and Google Play, Google Play Services or Firebase artifacts in the resolved release runtime graph. The packaged APK check reads the binary manifest with Android's aapt. It allows camera and location plus the foreground media service and wake lock used during narration. INTERNET, POST_NOTIFICATIONS and other additions fail the check. The app builds from checked-in data and recordings without a Google account, an API key or a speech service.

After a successful **Android** workflow on **main**, download these artifacts from the same run.

| Artifact | Purpose |
| --- | --- |
| stargazer-offline-test-apk | Offline debug build for testing |
| stargazer-offline-unsigned-release | Unsigned offline release APK for inspection |
| stargazer-fdroid-metadata | F-Droid recipe for the exact main commit |

## Submit the recipe

1. Confirm the tested main revision is public, release-ready and approved for distribution. Check the [inclusion policy](https://f-droid.org/en/docs/Inclusion_Policy/) and [submission guide](https://f-droid.org/en/docs/Submitting_to_F-Droid_Quick_Start_Guide/). Check for an existing submission before opening one.
2. Fork [fdroiddata](https://gitlab.com/fdroid/fdroiddata), create a submission branch and extract the recipe as `metadata/io.github.atb00ker.stargazer.yml`. To regenerate it, run `python3 tools/fdroid.py recipe` in the tested Stargazer checkout and save stdout to that path. The generator reads the committed application ID and version at HEAD. It ignores uncommitted edits. Confirm the full commit ID matches the workflow and can be fetched from the public repository by F-Droid’s Git client. In particular, verify SHA-256 support if the source uses 64-character object IDs.
3. In the fdroiddata checkout, use the [official build environment](https://f-droid.org/en/docs/Submitting_to_F-Droid_Quick_Start_Guide/) to run the following checks. Review any metadata rewrite, resolve feedback and test again before requesting inclusion.

```sh
fdroid rewritemeta io.github.atb00ker.stargazer
fdroid lint io.github.atb00ker.stargazer
fdroid build io.github.atb00ker.stargazer
```

4. Submit the metadata file in a merge request to fdroiddata. Include the tested revision, build results and licensing notes. F-Droid retrieves the source itself. Keep APKs and private keys out of the submission. Monitor CI and respond to reviewer questions.
5. Updates are manual. Increase the application version code, update the version name and add release notes named for the new code under [changelogs](../fastlane/metadata/android/en-US/changelogs/). After testing, add the new pinned build to the existing recipe and refresh both current-version fields. Preserve previous build entries.

## Listing and licenses

F-Droid reads the [English listing](../fastlane/metadata/android/en-US/) from the source checkout using its [Fastlane directory convention](https://f-droid.org/en/docs/All_About_Descriptions_Graphics_and_Screenshots/). The files are plain text. No Fastlane service or store credentials are needed.

The [metadata reference](https://f-droid.org/en/docs/Build_Metadata_Reference/#License) provides one license field. The recipe identifies the [MIT application code](../LICENSE) and records additional content terms in MaintainerNotes. Preserve the separate licenses and attributions when distributing the bundle.

- [Astronexus HYG and Stellarium Modern sky culture](catalog.md) supply the adapted star data and figures. The articles, adapted stories, and their bundled synthetic readings use [CC BY-SA 4.0](../app/src/main/assets/CC-BY-SA-4.0.txt). The narration uses the [Piper LJ Speech voice](https://huggingface.co/rhasspy/piper-voices/tree/main/en/en_US/ljspeech/medium). The model and synthesizer are outside the APK.
- [GeoNames city coordinates](cities.md) are filtered and rounded under [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/).
- The Field Guide keeps observing advice separate. On the guide list, open **About Stargazer** for credits, references and local license text.
