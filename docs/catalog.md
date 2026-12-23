# Offline sky data

The camera overlay and the guide share 1,025 HIP identifiers, 88 IAU abbreviations and 696 line segments. A star can participate in more than one drawing. Alpheratz, for example, closes the Great Square of Pegasus while its profile belongs to Andromeda. Keep both disconnected halves of Serpens under one ID.

## Reproduce and check

From the repository root, run `python3 tools/catalog.py` with Python 3.10 or later. This checks the bundled files offline, including their SHA-256 hashes, ranges, sample identities, unique names and IDs, edge endpoints, separate Serpens branches, article coverage, related links and star membership. No Python packages are required.

For a deliberate data update, edit the observing notes or generator, then run the following commands. Only the first command needs network access. It downloads two fixed GitHub revisions to temporary storage, checks SHA-256 digests before parsing, validates both new tables and rewrites them and the checksum manifest. Review the manifest and generated changes together.

```sh
python3 tools/catalog.py --rebuild
python3 tools/catalog.py
git diff -- tools app/src/main/assets
```

A normal Android build packages the checked-in assets without running the generator. The device never fetches a catalog.

## Sources and rights

- [David Nash, Astronexus, HYG v4.1](https://github.com/astronexus/HYG-Database/tree/c7f7f883fe678cc7680169a50ccd7dcc49b060ce/hyg) provides HIP identifiers, positions, apparent visual magnitudes, proper names, designations, IAU region membership, distances and spectral classifications. The [source license](https://github.com/astronexus/HYG-Database/blob/c7f7f883fe678cc7680169a50ccd7dcc49b060ce/hyg/CURRENT/LICENSE) is CC BY-SA 4.0.
- [Stellarium team, Modern sky culture](https://github.com/Stellarium/stellarium/tree/c13f4e136ecb612c7ba4ecf06a7f57fa1c6d50bf/skycultures/modern) supplies the names and line convention. The [data license](https://github.com/Stellarium/stellarium/blob/c13f4e136ecb612c7ba4ecf06a7f57fa1c6d50bf/skycultures/modern/description.md#license) is CC BY-SA 4.0. Only the constellation names and polyline data are used. Illustrations are excluded. The [IAU](https://www.iau.org/public/themes/constellations/) standardizes regions. Other charts may use different drawings.
- The original observing notes in `tools/observations.txt`, star tips and the resulting data tables are distributed under [CC BY-SA 4.0](../app/src/main/assets/CC-BY-SA-4.0.txt). Preserve [the credits](../app/src/main/assets/credits.txt), indicate changes and apply ShareAlike to adaptations. These content terms are separate from the repository’s MIT code license. The notes describe modern Western chart figures and observations. No traditional narratives or copied guide prose are included.

## Selection and interpretation

Keep every HYG entry with a HIP ID and apparent visual magnitude at most 4.5, plus every endpoint of the Modern figures. This gives 919 stars in the brightness cut and 106 additional faint endpoints. The 711 distinct endpoints extend to magnitude 6.65. This intentionally sparse sample omits many dim field stars. Even included stars may disappear in moonlight, haze or camera noise. A smaller magnitude means a brighter point. Close components can look like one star. Magnitudes and variable-star brightness are catalog values.

Use HYG names when present, then the Bayer or Flamsteed designation. The 86 stars without either keep their HIP number. The search also finds each star by its Greek letter, Flamsteed number and constellation abbreviation, and finds figures by everyday names such as Big Dipper. The generator holds the genitives and those everyday names. Convert right ascension from hours to degrees by multiplying by 15. Declination is already signed degrees. Positions use epoch and equinox J2000.0. The tables carry no proper motion. Distances use 3.262 light-years per parsec, rounded more coarsely beyond 100 parsecs. The 14 HYG sentinel values of 100,000 parsecs have no useful distance. These profiles instead report the source spectral type. The catalog provides historical estimates and some distant stars have substantial uncertainty.

Each constellation starts with an original field observation, then compares its two brightest in-region line endpoints using their great-circle separation. The month estimates upper transit around 21:00 local solar time, taking the mid-January meridian as roughly 4.7 hours and advancing two hours per month. Maximum geometric altitude in degrees is 90 minus the absolute difference between latitude and declination. Read the height for the named star only. Other parts of the figure can remain below the horizon. Darkness, local terrain, atmospheric refraction and clock offsets are outside that estimate.

## File contract and checks

The UTF-8 TSV files have one record per line, no header or quoting, and literal `\n` for paragraph breaks. Lists use spaces and search aliases use ` / `. Designations keep a no-break space inside two-word genitives.

| File | Fields in order |
| --- | --- |
| stars.tsv | HIP integer, display name, RA degrees, declination degrees, apparent visual magnitude, parent abbreviation, profile, designation, search aliases |
| constellations.tsv | abbreviation, Latin name, English name, HIP-HIP segments, article, notable HIP IDs, related abbreviations, search aliases |

For an independent spot check, HYG HIP 32349 (Sirius) has RA 6.752481 hours, declination −16.716116°, magnitude −1.44 and distance 2.6371 parsecs. Its output is 101.287215° and about 8.6 light-years. In Orion, the belt connects 26727, 26311 and 25930. Crux connects 61084 to 60718 across the long axis and 62434 to 59747 on the short axis. Acrux at declination −63.099092° peaks about 67° above latitude 40° S and stays below the horizon at 40° N. These samples test the orientation, units and latitude interpretation in both hemispheres.

| Bundled asset | Uncompressed bytes | zlib level 9 bytes |
| --- | ---: | ---: |
| stars.tsv | 273,801 | 54,456 |
| constellations.tsv | 58,888 | 16,638 |
| credits.txt | 1,684 | 930 |
| CC-BY-SA-4.0.txt | 20,138 | 6,191 |
| Total | 354,511 | 78,215 |

The two tables and credits contain 334,373 bytes of UTF-8 data before parsing. Of these, profiles occupy 164,699 bytes and articles 45,852 bytes. The license is packaged separately. Compression is measured per file by the validator. APK packaging and Android heap overhead vary. Measure resident memory on the target phone separately.
