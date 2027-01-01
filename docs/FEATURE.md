# Stargazer Features

## Scope and Shared Rules

Stargazer is an original Android sky guide for Android 8.0 (API 26) and later.
No account or server is needed. Live camera AR uses a working rear camera,
observing position and reliable orientation sensors. Both editions bundle the
guide, charts, star catalog and observing locations. Stargazer bundles all
narration and has no network permission. Stargazer Streaming streams narration
from the exact GitHub revision of its APK only when playback is requested. The
two editions can be installed side by side. The app forecasts geometric
positions. Clouds, terrain, buildings, daylight and camera sensitivity can hide
the actual objects.

## Feature Index

| ID | Outcome | Status | Applies to |
| --- | --- | --- | --- |
| [F-001](#f-001-open-the-guide-or-prepare-the-camera) | Open the guide or prepare the camera | Supported | Both Android editions |
| [F-002](#f-002-set-an-observing-position-without-gps) | Set an observing position without GPS | Supported | Both Android editions |
| [F-003](#f-003-use-a-foreground-device-fix) | Use a foreground device fix | Supported | Both Android editions with permitted location |
| [F-004](#f-004-toggle-live-ar-and-camera-controls) | Toggle live AR and camera controls | Supported | Both Android editions with camera ready |
| [F-005](#f-005-predict-astronomical-positions) | Predict astronomical positions | Supported | Both Android editions |
| [F-006](#f-006-project-marks-through-the-preview-and-suppress-uncertain-heading) | Project marks through the preview and suppress uncertain heading | Supported | Both Android editions with compatible orientation data |
| [F-007](#f-007-use-manual-sky-alignment) | Use manual sky alignment | Supported | Both Android editions with live AR |
| [F-008](#f-008-correct-the-view-automatically-from-bright-objects) | Correct the view automatically from bright objects | Supported | Both Android editions on supported previews |
| [F-009](#f-009-switch-to-the-drawn-sky-and-constellation-figures) | Switch to the drawn sky and constellation figures | Supported | Both Android editions |
| [F-010](#f-010-identify-what-is-displayed) | Identify what is displayed | Supported | Both Android editions in supported sky views |
| [F-011](#f-011-take-a-tour-or-find-one-guide-object) | Take a tour or find one guide object | Supported | Both Android editions with current observing position |
| [F-012](#f-012-browse-the-field-guide-offline) | Browse the field guide offline | Supported | Both Android editions, without observing permissions |
| [F-013](#f-013-play-or-resume-narration) | Play or resume narration | Supported | Both Android editions, with network required for streaming narration |
| [F-014](#f-014-show-persistent-ar-and-vr-states-and-direct-moon-alignment) | Show persistent AR and VR states and direct Moon alignment | Required | Both Android editions |
| [F-015](#f-015-verify-reference-phones-and-distribute-signed-releases) | Verify reference phones and distribute signed releases | Required | Maintainers and physical-device testers |

## Prepare to Observe

### F-001 Open the guide or prepare the camera

**Supported** for Both Android editions.

Setup offers the Field Guide without camera, location or sensor permissions.
Camera access is requested in context. Select an observing position and grant
the camera permission, after which the app opens the live rear camera
automatically when ready. Denial or permanent denial leaves a path into the
guide and camera permission recovery through Android settings. Camera opening or
recovery status appears in the camera view, with Retry when supported.
Backgrounding, opening the guide or moving to setup stops the camera and clears
stale poses; returning resumes camera use when the setup still qualifies. AR is
initially off.

**Acceptance.** Deny camera permission and open the guide in airplane mode.
Return to setup, permit the camera, select a city and see the unfiltered preview
without having to select AR.

### F-002 Set an observing position without GPS

**Supported** for Both Android editions.

Choose a city from 34,276 bundled places or enter signed latitude and longitude
in degrees, with north and east positive, latitude from −90 to 90 and longitude
from −180 to 180. Reject invalid coordinates instead of saving them. Search city
prefixes by normalized name, ignoring case, accents, punctuation and spaces, and
optionally narrow with region or country after a comma. Up to 20 results appear,
exact names then prefix matches, each ordered by decreasing population.
Distinguish identically named city/region/country entries using coordinates.
Selected city and manual location survive restarts; changing location restarts
sky calculations and clears earlier alignment.

**Acceptance.** While offline, search London, Ontario and select the Canadian
city. Restart, confirm the location returns, then enter a latitude of 91 and see
the saved observing position unchanged.

### F-003 Use a foreground device fix

**Supported** for Both Android editions with permitted location.

Choose Use Device Location, allow a foreground fix, and show Finding Location
while waiting. If the system location switch is off, offer to open Android
location settings and resume on return. Do not accept a future observation, one
without a valid capture time, or a fix older than 15 minutes. A stored city or
manually entered location stays available as an alternative. Device fixes stay
in memory and no background location is requested. A device fix counts for
current readiness while stored coordinates are the persistent choice.

**Acceptance.** Turn off Android location, select Use Device Location and follow
the settings action. Reenable location and return. Show acquisition progress
until a valid fix is available, and never let a stale prior fix silently
complete setup.

## Observe and Align

### F-004 Toggle live AR and camera controls

**Supported** for Both Android editions with camera ready.

AR On adds thin constellation lines, rings, sparse labels and optional figures
to the full-screen live view. Turning it off clears the overlay and selection
while keeping the live camera view, framing and exposure behavior. The top bar
shows current time, and the direction and height when AR is on. The bottom
controls can be collapsed with the down arrow and restored by tapping the sky.
Night Mode in the top bar dims the entire interface to red. The main menu opens
observing location, guide, tours and display/tracking controls. The app supports
compact phone and tablet layouts.

**Acceptance.** With a saved location, toggle AR on, tap a visible target and
turn AR off. The identification card and astronomy marks disappear while the
rear preview remains. Collapse the controls and tap the sky to bring them back.

### F-005 Predict astronomical positions

**Supported** for Both Android editions.

Use device UTC time and latitude/longitude to precess J2000.0 catalog
coordinates and compute topocentric altitude and true azimuth clockwise from
north. The geometric horizon is zero altitude. Star calculations omit proper
motion, nutation, aberration, refraction, terrain and weather. Approximate the
Sun and planets Mercury through Saturn and calculate lunar position with
sea-level parallax. Update on resume, location change, a backward clock jump and
at least every ten seconds in the tracked view; display orientation updates
separately. A different display time zone alone must not change a predicted
position.

**Acceptance.** For Sirius at 2026-01-01 02:30 UTC, latitude 40° and longitude
−74°, predict about 23.466° altitude and 140.735° azimuth; the numerical star
checks tolerate 0.03° per angle. A negative-altitude object stays below the
displayed horizon.

### F-006 Project marks through the preview and suppress uncertain heading

**Supported** for Both Android editions with compatible orientation data.

Use the best available rotation vector, geomagnetic vector or accelerometer and
magnetometer. Correct magnetic to true north and map rear direction and roll to
display coordinates. For comparable camera clocks, use the closest valid
orientation for the displayed frame, hiding a timestamped frame's marks when no
pose is within 60 ms. Otherwise use the newest filtered pose; data older than
one second is stale. Low accuracy, field interference or estimated heading
uncertainty above 25° suppresses the marks and prompts recovery. Account for
active focal length, crop, aspect and display rotation. Missing lens metadata
uses a 60° horizontal field and aspect-derived vertical field. Clip lines to the
view and keep points behind the camera off-screen. Guide recovery includes
checking clock/location, moving away from metal and calibration with a figure
eight.

**Acceptance.** Inject reliable and then stale poses in a fixed preview case.
The reliable overlays align with the expected center and edge projections, then
disappear rather than appearing frozen on the stale pose.

### F-007 Use manual sky alignment

**Supported** for Both Android editions with live AR.

From Menu → Align the Sky choose a bright expected object near the view center,
then tap the actual Moon, planet or star in the preview. Store the sighting to
correct compass heading and lens/pose differences, with smooth visual
adjustments. A new manual alignment replaces earlier sightings; it remains until
changing location, returning to setup or choosing Reset Alignment. Automatic
matching, if enabled, can use additional sightings later.

**Acceptance.** Select a visible Moon and tap its actual center. The lunar
marker shifts smoothly toward it. Change location or reset alignment and confirm
the prior correction no longer controls the view.

### F-008 Correct the view automatically from bright objects

**Supported** for Both Android editions on supported previews.

Automatic Sky Tracking is on by default and runs only for foreground live AR.
Sample up to 2.5 brightness frames a second, skip busy frames and slow down on
low-performance devices. Unsupported preview streams and repeated processing
overruns fall back to sensor-only preview. A camera without a comparable clock
needs 300 ms of steady orientation. Try resolved Moon shape and phase, a
three-or-more-star pattern, a plausible overexposed Moon, or an unambiguous
single bright planet or star brighter than magnitude 1.6. Reject equally
plausible patterns, require three agreeing frames for a pattern or Moon with
stars and five for a lone light. The match refines a pointing error of at most
8°. It reports the last recognized object, expires automatic sightings after ten
minutes and eases placement changes at no more than four degrees per second. The
app never stores or uploads camera frames, and opening the guide, locking or
turning off tracking stops analysis.

**Acceptance.** With the preview steady on a known bright object, see an
eligible correction after repeated agreeing frames. A large heading error or
ambiguous competing matches leaves sensor pointing in use. Turn tracking off and
verify it no longer takes brightness samples.

### F-009 Switch to the drawn sky and constellation figures

**Supported** for Both Android editions.

Tap VR to replace the camera with a painted sky spanning about 50° by 88° and
following the phone. The drawing shows computed stars, planets, Sun, Moon
direction and phase, Milky Way band and constellation figures. Brightness
controls apparent sizes; the rendered Sun and Moon are deliberately enlarged.
The Moon surface, clouds and ground are illustrative. The feature works by
daylight or under cloud. Constellation Figures toggles the illustrative
silhouettes for all 88 constellations; central figures are clearer. Tap Camera
to return to live view.

**Acceptance.** In daylight switch to VR, move the device and see the drawn sky
follow. Turn off figures and verify reference points remain. Tap Camera and
restore the real preview.

### F-010 Identify what is displayed

**Supported** for Both Android editions in supported sky views.

Touch a visible mark, label or constellation line to open its identification
card. Use the IDs and positions of the frame at finger-down, including clipped
visible segments. Check within 24 dp. A nearby star has a ten-dp advantage over
a line, and candidates within six dp of best show a chooser. Dragging beyond
Android's touch slop cancels a selection. Open Read Entry for a bundled profile
where available; Back returns to the view.

**Acceptance.** Tap near overlapping star and constellation targets on a moving
view. The selected choices match the displayed frame at touch and can open the
correct bundled entry. A drag does not open a card.

### F-011 Take a tour or find one guide object

**Supported** for Both Android editions with current observing position.

Tours offer Tonight's Highlights, Moon and Planets, Brightest Stars, Heroes and
Monsters and the Zodiac when enough candidates are above 15° altitude. A tour
has up to eight stops and favors nearby successive directions. Follow arrows and
short turn, raise or lower instructions. At a stop, read its introduction and go
to the next. A constellation or star's Find in Sky guides to one object and
reports when it cannot guide to a target below the horizon. The Moon and planets
get a tour introduction without a bundled catalog article.

**Acceptance.** Choose a tour with visible targets, turn toward the first using
its arrow, then see its introduction and proceed. Select a guide target below
the horizon and verify it is not shown as presently visible.

## Read and Listen

### F-012 Browse the field guide offline

**Supported** for Both Android editions, without observing permissions.

Browse all 88 constellations and 1,025 star profiles. Search by common and
alternate names, pattern names such as Big Dipper, Bayer and Flamsteed
designations and HIP number. Handle no results with a readable empty state.
Constellation entries have a chart, observing notes, notable stars, nearby
constellations, their standalone primary chapter and related stories. Use table
of contents, linked entries, remembered reading position and Observing Tips.
About lists credits, licenses and references for datasets and stories. The
catalog and reading content never require an internet connection.

**Acceptance.** Deny camera and location and enable airplane mode. Find Alpha
Orionis, open its profile, follow Orion and another constellation link, close
and reopen a chapter at its saved place.

### F-013 Play or resume narration

**Supported** for Both Android editions, with network required for streaming
narration.

Play the English narration, pause or stop, seek with a scrubber or skip 15
seconds, and resume from saved position. A chapter can show the currently
narrated sentence where reliable timings are available. Android media controls
remain usable while the app is backgrounded or the screen is locked. The offline
edition plays bundled recordings immediately without a connection. Streaming
loads the matching original revision at user request, shows a connection state
and lets a user retry without interrupting reading if streaming fails. Selection
and reading positions are local.

**Acceptance.** Start a chapter on a fresh offline install in airplane mode,
lock the device, pause from media controls and return to resume it. On
Streaming, disconnect during requested playback and verify the text remains
available and playback can retry once connected.

## Approved Follow-up Outcomes

### F-014 Show persistent AR and VR states and direct Moon alignment

**Required** for Both Android editions.

Keep AR, VR, Moon and Menu in place in both views, followed by the arrow to hide
controls. Label VR On or VR Off with a state highlight and accessibility
announcement. AR and VR are mutually exclusive. Moon opens the live alignment
picker from the bar, with Moon first and visible planets or bright stars as
alternatives; the control is inactive in VR. Its text and icon are distinct from
the top-bar Night Mode. Retire the duplicate alignment menu item and the
off-state tracking note. Fit the row on a 360 dp screen with large text and 48
dp touch targets.

**Acceptance.** On Android 8 and 15, switch from AR to VR and back. The four
buttons stay in place, a screen reader announces both states, and the Moon
button in live view opens the correct alignment action.

### F-015 Verify reference phones and distribute signed releases

**Required** for Maintainers and physical-device testers.

Validate both APK editions, older devices, sensor and preview alignment,
environmental tracking and install/upgrade before distribution. On the reference
low-end phone, median cold setup and ready live preview each target two seconds
or less; ready AR targets one second; overlay removal targets 100 ms; pan P95
targets 33 ms; total proportional memory targets 140 MiB; 15-minute battery loss
targets at most five points, at most two points higher than camera-only. Compare
start/end P95 (up to 25% increase), geometric error (5° median and 10° maximum),
stationary jitter (1° RMS) and pan lag (150 ms). Record artifact and installed
sizes. Release verified signed builds through GitHub without putting signing
into CI.

**Acceptance.** Measure a stock Moto G5 Plus and compare a Pixel 6a under
repeated 15-minute sessions, with AR and automatic tracking on and off; record
false locks, misses and recovery against reference objects. Confirm both signed
editions install and that updating preserves their edition-specific local data.

## Open Questions

- Which physical camera and Android combinations have passed F-005 through F-011
  in landscape, while panning north, in bright city scenes and after permission
  loss or camera contention?
- F-015 still needs physical tracking and power evidence, plus an installable
  signed release. Debug workflow artifacts and a separate offline F-Droid recipe
  exist.
- Should a different narration voice or expanded city alias coverage be
  approved? Current bundled and connected narration behavior remains F-013.
