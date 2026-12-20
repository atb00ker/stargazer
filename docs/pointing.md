# Pointing and projection

## Sky coordinates

The catalog supplies right ascension and declination in degrees at J2000.0. The observing position uses north-positive latitude and east-positive longitude. SkyMath.Horizon precesses the mean equatorial coordinates to the observing date, then rotates by local mean sidereal time and latitude into east, north and up unit vectors. It follows Jean Meeus, *Astronomical Algorithms*, second edition, chapters 12 and 21. Altitude is the arcsine of up. True azimuth runs clockwise from north through east.

Device time is Unix UTC in milliseconds, approximating UT1. The calculation ignores proper motion, nutation, aberration, refraction, terrain, observer height and weather. The geometric horizon is at zero altitude. A mark predicts a position even if clouds, buildings, sky brightness or camera sensitivity hide the star.

The overlay refreshes the sky on the first tracked frame, on resume and location change, after a backwards clock jump and at least every ten seconds while drawing. Earth rotates about 0.042° in ten seconds. Intermediate frames reuse the local vectors and update the camera projection. Time zones do not enter the calculation.

## Heading and preview

Pointing tries the platform rotation vector, then the geomagnetic rotation vector, then accelerometer plus magnetometer. Android GeomagneticField supplies magnetic declination at sea level. The device's negative Z axis points through the rear lens. The display rotation maps device axes into screen right and down. When Camera2 reports frame timestamps on the sensor clock, the overlay uses the orientation sample closest to the frame being displayed. It skips a timestamped frame if there is no valid sample within 60 ms. Cameras without comparable timestamps use the newest filtered orientation. On those devices, preview delay can still shift marks during a pan.

Low sensor accuracy, an estimated heading uncertainty above 25°, an implausible raw field strength or stale data suppresses marks. The system discards poses on stop and considers poses stale after one second. If marks drift, verify the phone clock and observing location. Step away from metal and magnets, move the phone slowly through a figure eight and compare a known bright star again. If uncertainty persists, switch AR off and use the guide.

For a centered pinhole lens, CameraPreview starts with reported sensor dimensions and updates the view angles from the focal length and crop reported by the preview capture. It accounts for the stream aspect ratio and turns off digital video stabilization so it does not shift the preview independently of the sensors. Without lens metadata, it estimates a 60° horizontal field and derives the vertical field from the stream aspect. The projection swaps axes for a quarter turn and uses the larger of the horizontal and vertical pixel focal lengths for a centered crop. Lens distortion, compass error and vendor-specific cropping can still affect alignment. See [Android camera preview orientation](https://developer.android.com/media/camera/camera2/camera-preview#textureview).

Segments are clipped in three dimensions against the horizon, near plane and four sides of the view before perspective division. The overlay trims visible endpoints to clear each star ring. Picking snapshots the displayed IDs at finger-down, within 24 dp of a mark, label or visible segment. A nearby star gets a 10 dp advantage over a line. Candidates within 6 dp of the best score share a chooser. A drag beyond the system touch slop cancels the tap.

## Moon alignment

The Moon's geometric topocentric position uses the leading periodic terms in Meeus, chapter 47, with sea-level diurnal parallax. It updates with the star positions and needs no connection. The overlay shows the Moon when its predicted position is above the horizon and inside the preview.

With AR on, choose **Align Moon** and tap the actual lunar disk in the preview. This compares the direction at the tap with the predicted position to correct heading and tilt for the current observing session. One object cannot determine rotation around the line of sight. The phone still measures that rotation. For best results, choose the Moon well above the horizon and away from directly overhead. Change the observing location, return to setup or choose **Moon Alignment** and **Reset Alignment** to clear the adjustment.

## Automatic Sky Tracking

The switch in **Settings** is off by default. Enabling it allows foreground AR to request a second Camera2 stream with the same aspect as the preview. The app samples brightness up to 2.5 times per second, skips frames while busy and reduces the sampling rate on slow devices. Unsupported streams or repeated processing overruns return to ordinary preview. The app saves the preference only. The analysis buffer stays in memory and is released on exit.

The matcher works in camera sensor coordinates before the display crop. It uses the orientation at capture time, including manual alignment. For unknown camera clocks it waits for 300 ms of stable orientation. It tests compact points against the angular separations of the brightest predicted stars and requires a distinct fit with at least three non-collinear matches. A lunar candidate must be near its predicted position and fit its apparent size and phase. A plain bright disk without supporting stars is insufficient. A faint crescent, blown highlights, clouds, lens distortion or city lights can prevent a match. Streetlights and windows can still fool a camera, so verify against a known object.

Three consistent samples establish a correction in the local sky frame. Corrections are limited to six degrees and ease in at up to three degrees per second. Predictions always start from sensor and manual pointing so the correction cannot compound. On losing the match the app holds the last correction for five seconds, then eases back. Starting manual alignment drops the automatic correction. After a tap the tracker can refine the new reference. Turning tracking off preserves the manual adjustment.

This is a local refinement. To recover from larger heading errors, calibrate the compass and use **Moon**. A ceiling fixture moves relative to the sky when the observer changes position and cannot serve as a reliable celestial reference.

## Reproduce the numerical checks

Run `./gradlew :app:testOfflineDebugUnitTest --tests '*SkyMathTest' --tests '*PreviewLensTest' --tests '*LunarPositionTest' --tests '*SkyMatcherTest' --tests '*SkyTrackingTest' --tests '*CameraPreviewTest'`. The independent fixtures use PyEphem 4.2.1 with pressure and elevation set to zero. The star fixtures use fixed J2000.0 coordinates and a 0.03° per-angle tolerance. The Moon fixtures use a 0.1° tolerance in angular separation. These tolerances apply to the calculations. The field protocol measures actual camera alignment, jitter and lag. [PyEphem](https://rhodesmill.org/pyephem/quick.html) · [Field protocol](performance.md)

| Star | UTC | Latitude | Longitude | Altitude | True azimuth |
| --- | --- | ---: | ---: | ---: | ---: |
| Sirius | 2026-01-01 02:30 | 40° | −74° | 23.466109° | 140.735256° |
| Acrux | 2025-06-01 00:00 | −33° | 18° | 33.174649° | 212.060052° |
| Polaris | 2024-12-31 23:59 | 60° | 15° | 60.214927° | 358.820354° |
| Betelgeuse | 2020-02-29 03:00 | 0° | 0° | −24.114529° | 278.120440° |

To regenerate a row, substitute its name, UTC date, latitude and longitude into this Python example. PyEphem is only needed to regenerate reference values.

```python
import ephem
import math

observer = ephem.Observer()
observer.date = "2026/01/01 02:30"
observer.lat, observer.lon = "40", "-74"
observer.pressure = observer.elevation = 0
source = ephem.star("Sirius")
star = ephem.FixedBody()
star._ra, star._dec = source._ra, source._dec
star._epoch = ephem.J2000
star.compute(observer)
print(*map(math.degrees, [star._ra, star._dec, star.alt, star.az]))
```

The host tests also cover UTC rollover, setting, wraparound, rotation, projection, clipping, smoothing, stale samples and tap ranking. They cannot establish real compass reliability, preview orientation, touch usability or performance on either reference phone.
