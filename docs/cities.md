# Offline city lookup

Search by city prefix. Add a comma and part of the region or country to narrow the results, for example `London, Ontario`. Matching ignores case, accents, punctuation and spaces. Exact names come first, then prefixes. Both groups follow descending population, with a combined limit of 20. Cities sharing the same display name, region and country include coordinates in the label.

The bundled file includes 34,276 populated places across 244 country and territory codes. GeoNames covers many settlements above 15,000 people, administrative capitals and some city districts. Smaller places and alternate spellings may be missing. Selecting a city uses its representative point. Enter your own coordinates for a more precise observing location.

## Attribution and changes

[GeoNames](https://www.geonames.org/), [daily gazetteer extract](https://download.geonames.org/export/dump/), [Creative Commons Attribution 4.0 International](https://creativecommons.org/licenses/by/4.0/). The data comes without a guarantee of accuracy or completeness. The app includes the credit in `CitySearch.CREDITS`.

The generator excludes historical, abandoned and destroyed places. It joins administrative names where available, adds English country names, uses GeoNames ASCII variants and a short list of aliases, and rounds WGS84 latitude and longitude to four decimal places. Search keys are normalized before packaging. The index is 2,004,817 bytes of UTF-8 TSV or 848,918 bytes with zlib level 9. APK compression may differ.

## Refreshing the asset

Ordinary builds use the checked-in file offline. For a deliberate refresh, download `cities15000.zip`, `countryInfo.txt` and `admin1CodesASCII.txt` from the linked extract into a temporary directory. Run `python3 tools/cities.py /path/to/directory` from the repository root and review changes. Run `./gradlew testDebugUnitTest --tests '*CitySearchTest'`. GeoNames replaces exports daily. Preserve the three source files to regenerate a specific version.

The bundled source archive entry is dated 2026-12-19. SHA-256 digests for this snapshot follow.

```text
86ba3b72f67ca54debfae3c7a097da5759c7c411de2d7ef78d7e7372f0651032  cities15000.zip
79f8f59ea01cbb40438bf1856dd6c2ff201f03f8fc72d0530b2646aaf603ef04  countryInfo.txt
f8f097f17c62ce2d751a235be3cae5ca5d099c5794d8eab3afb0385f08f05813  admin1CodesASCII.txt
e78b2afcbb61a6d507a3990e4f29cfd6ebcc084b4cec596cc9626c2afb1ae5d8  cities.tsv
```
