# Drawn sky and constellation figures

**Draw Sky** in the camera bar replaces the camera with a painted sky. It uses the same positions, compass and corrections as AR, and shows about 50 by 88 degrees so that whole constellations fit.

| What you see | How true it is |
| --- | --- |
| Stars, planets, Sun and Moon | Computed positions. Sizes follow brightness. The Moon and the Sun are drawn much larger than they are. |
| Phase and tilt of the Moon | Computed from the Sun's position. The dark plains are a simple sketch. |
| Star colors | A few stars whose color the eye can see are tinted. The rest are white. |
| Milky Way | The band, its bright center and the dark rift are in the right place. Its clouds and specks are invented. |
| Sky and ground colors | Decoration. The sky stays dark by day. |

## Figures

Stargazer's own drawings show what each of the 88 constellations stands for. They appear in the drawn sky and over the camera. The figure in the middle of the view is the clearest. **Settings → Constellation Figures** turns them off. Artists have always drawn these differently, so treat a figure as an aid to memory.

`app/src/main/assets/figures.tsv` holds one row per constellation: its abbreviation, the center in J2000.0 right ascension and declination, and shapes separated by semicolons. Points are degrees west and north of the center, measured along great circles.

| Shape | Meaning |
| --- | --- |
| `x,y,r x,y,r …` | A limb through the points with a radius at each |
| `P x,y x,y …` | A smooth closed outline |
| `D w x,y x,y …` | A thin bright line of width `w` |
| `C x,y,r` | A hole, such as an eye |

`Figures` turns the shapes into a soft cloud and `Patch` stretches the picture over the sky. Each one is painted on a worker the first time it comes into view, and the 24 most recent stay in memory.
