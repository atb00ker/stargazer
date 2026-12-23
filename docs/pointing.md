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

## Planets and the Moon

A bright planet looks like a star that the catalog does not have, so a guide without planets points people at the wrong star. `Planets` computes Mercury to Saturn and the Sun from E. M. Standish's approximate Keplerian elements, which are good to about 0.1° until 2050. The Moon's geometric topocentric position uses the leading periodic terms in Meeus, chapter 47, with sea-level diurnal parallax. Both update with the star positions and need no connection.

## Alignment

`SkyAlignment` keeps two kinds of error apart:

- The compass turns the whole sky about the vertical. The amount changes with the direction faced, often by several degrees.
- The lens and the gravity sensor differ by a small tilt. That tilt stays with the phone.

The first is corrected in sky coordinates and the second in camera coordinates. Correcting a lens tilt in sky coordinates would line up one object and double the error on the opposite side of the sky.

Every recognized object is a sighting: the phone's pose, the direction in the camera and the true direction. A small weighted least squares fit finds the turn, tilt, sideways offset and roll that explain all sightings, pulled toward no correction. A sighting counts most in the pose that gave it and less as it ages or the phone turns away. The object in view therefore lands on its mark, and earlier ones still help elsewhere. An automatic sighting expires after ten minutes. The overlay moves at up to four degrees per second, so it never jumps.

With AR on, **Settings → Align the Sky** lists the bright objects near the middle of the view. Choose one and tap the real object. A tap replaces everything seen before and stays until you change the location, return to setup or choose **Reset Alignment**.

## Automatic Sky Tracking

The switch in **Settings** is on by default. Foreground AR requests a second Camera2 stream with the same aspect as the preview. The app samples brightness up to 2.5 times per second, skips frames while busy and reduces the sampling rate on slow devices. Unsupported streams or repeated processing overruns return to ordinary preview. The analysis buffer stays in memory and is released on exit. Where the lens reports calibrated focus distances, the camera focuses at infinity, because autofocus hunts in the dark and blurs stars. It also allows the longest exposure that the preview offers.

The matcher works in camera sensor coordinates at capture time. For unknown camera clocks it waits for 300 ms of stable orientation. It measures the grain in each part of the picture and keeps compact spots that stand well above it. Then it tries, in this order:

1. The resolved Moon, which must fit the predicted size and phase.
2. A pattern of at least three stars that fits their angular separations. Two fits of equal strength count as none.
3. The burnt-out Moon: one round white blot with a halo within eight degrees of the prediction.
4. The brightest objects alone. A dark phone picture often shows a single star. Each nearby pairing of a spot in open sky with a planet or star brighter than magnitude 1.6 gets a score. It loses points for a large shift, for a brighter object that should be in the picture and is missing, and for a brighter light that it leaves unexplained. The best pairing must win clearly.

A pattern or the Moon with stars needs three frames that agree. A lone light needs five. Streetlights and aircraft near a bright star's predicted place can still fool a single picture, so verify against a known object.

This is a local refinement within eight degrees. To recover from larger heading errors, calibrate the compass and use **Align the Sky**.

## Reproduce the numerical checks

Run `./gradlew :app:testOfflineDebugUnitTest --tests '*SkyMathTest' --tests '*PreviewLensTest' --tests '*LunarPositionTest' --tests '*SkyMatcherTest' --tests '*SkyTrackingTest' --tests '*SkyAlignmentTest' --tests '*PlanetsTest' --tests '*CameraPreviewTest'`. The independent fixtures use PyEphem 4.2.1 with pressure and elevation set to zero. The star fixtures use fixed J2000.0 coordinates and a 0.03° per-angle tolerance. The Moon fixtures use a 0.1° tolerance in angular separation. These tolerances apply to the calculations. The field protocol measures actual camera alignment, jitter and lag. [PyEphem](https://rhodesmill.org/pyephem/quick.html) · [Field protocol](performance.md)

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
