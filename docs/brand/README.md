# Stargazer Brand Kit

The logo is **Orion, the whole hunter**: his eight main stars joined by sky blue lines on a midnight tile, with Betelgeuse, his red shoulder star, in warm orange. Orion is the figure the Field Guide teaches first, and Betelgeuse is the star it uses to explain star colour.

## Files

- `logo/svg` and `logo/png`: every form of the logo.
  - `stargazer-icon`: Orion on the midnight tile. This is the main logo.
  - `stargazer-icon-on-dark`: the tile lifted to #1C2A4D so it keeps its edge on very dark backgrounds.
  - `stargazer-icon-light`: a starlight tile with the figure in ink, for places that need a light icon.
  - `stargazer-symbol`: the figure with no tile, for dark backgrounds. `-light` is the ink version for light backgrounds.
  - `stargazer-lockup`: icon plus wordmark. `stargazer-stacked`: icon above the wordmark, for square spaces.
  - `stargazer-wordmark`: "Stargazer" in Josefin Sans SemiBold, converted to outlines (no font needed).
  - `stargazer-monochrome`: one colour on transparent, for themed icons and print.
  - Files ending in `-white` are for dark backgrounds.
- `icons`: PNGs from 16 to 1024 px on the midnight tile (`icon-*`), the lifted tile (`icon-on-dark-*`) and the light tile (`icon-light-*`), `favicon.ico` (16, 32, 48), `favicon.svg` and `favicon-dark.svg`, `apple-touch-icon-180.png`, `android-chrome-192.png` and `-512.png`, `maskable-192.png` and `-512.png`, `monochrome-432.png`, and a `site.webmanifest`.
- `social`: `github-avatar-500` and `banner-1280x640` (repository social preview), a light banner, and the source of the F-Droid feature graphic (`feature-graphic-1024x500`).
- `colors`: `palette.css`, `tokens.json` (with contrast figures) and `palette.png`.

## In the App

- The launcher icon and the setup screen icon are the vector drawable [`stargazer_icon.xml`](../../app/src/main/res/drawable/stargazer_icon.xml).
- F-Droid reads the listing icon and feature graphic from [`fastlane/metadata/android/en-US/images/`](../../fastlane/metadata/android/en-US/images/).

## Quick Use

Repository social preview: Settings, General, Social Preview, upload `social/banner-1280x640.png`.

## Colours

The logo colours are midnight, starlight, sky line and Betelgeuse. The app's UI tokens build on them. Contrast is WCAG 2.x against the canvas.

| Token | Light | Dark | Use | Contrast |
| --- | --- | --- | --- | --- |
| canvas | #F7F5EF | #0B1220 | Page and screen background | |
| surface | #FFFFFF | #16213A | Cards, sheets, the camera bar | |
| line | #DAD8D0 | #27324D | Dividers, slider track | |
| fg | #101A33 | #F5F1E6 | Body text, titles | 15.8 / 16.6 |
| muted | #555D6B | #A9B4C8 | Secondary text | 6.1 / 9.0 |
| accent | #2B6E9E | #7FC8F8 | Links, constellation lines, active controls | 5.0 / 10.3 |
| on-accent | #FFFFFF | #101A33 | Text on an accent fill | 5.5 / 9.5 |
| highlight | #C8682A | #F4A261 | The selected star, the playing chapter | 3.5 / 9.1 |

On light backgrounds the highlight is for shapes only (3.5:1), never small text.

## Fonts

Josefin Sans (wordmark, headings) and Inter (body). Both are under the SIL Open Font License. Ship them as local files in the app; the offline edition has no internet permission.

## Rules

- Clear space around the icon is at least a quarter of its width; around a lockup, the height of the "S".
- Smallest sizes: icon 16 px, lockup 120 px wide. The 16, 24 and 32 px icons and the favicons use a small-size cut with thicker lines and bigger stars, so the figure stays clear.
- Only Betelgeuse is orange. Don't move, add or remove stars, and don't recolour the lines.
- Use the files as they are: no stretching, rotating, outlines, shadows or gradients.
- On dark backgrounds use `icon-on-dark` and the `-white` lockups.
- In text, write "Stargazer" with a capital S.

## Trademark

The Stargazer™ name and logo are trademarks of this project. The repository's license does not cover them or the image files in this folder, and nobody may use them for another project. See [TRADEMARKS.md](../../TRADEMARKS.md).
