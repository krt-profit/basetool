# UC-56 — Sternenkarte

| | |
| --- | --- |
| **Indexgruppe** | Weitere Bereiche |
| **Testklasse** | [`StarmapE2eTest`](../../frontend/src/e2e/java/de/greluc/krt/profit/basetool/frontend/e2e/StarmapE2eTest.java) · [`StarmapFocusFrameE2eTest`](../../frontend/src/e2e/java/de/greluc/krt/profit/basetool/frontend/e2e/StarmapFocusFrameE2eTest.java) · [`StarmapMeasuringE2eTest`](../../frontend/src/e2e/java/de/greluc/krt/profit/basetool/frontend/e2e/StarmapMeasuringE2eTest.java) |
| **Tag** | `browser-sensitive`, `e2e` · [REQ-MAP-013](../specs/starmap.md#req-map-013--the-objects-load-system-by-system-from-one-cached-catalogue), [REQ-MAP-028](../specs/starmap.md#req-map-028--the-3d-view-loads-on-demand-and-is-optional) |

## Actor and preconditions

Use the isolated E2E stack and a seeded member of an org unit. The class seeds one star system with a planet and an outpost over JDBC, so it runs only on a stack it manages. It then shows the outpost over the API, so that the frontend reads a map it already keeps again. `StarmapMeasuringE2eTest` seeds a second system with three outposts, a ship type and its quantum drive.

## Flow and expected result

1. Open `/starmap`, go into the system and its planet with the list and choose the outpost. The breadcrumb names the level, the list marks the chosen place, and the live region names it.
2. Press `Escape` on the map three times. The choice, the planet and the system are left one after the other.
3. Open the page again, go to the planet and choose *3D* in the map menu. No file of three.js is requested before; then exactly its two files are, under their content-hashed addresses, and the level stays. The enforced Content-Security-Policy, Trusted Types included, refuses nothing. A browser without WebGL 2 is not offered *3D*.
4. In the system with the three outposts choose *Messen*, then two of them in the list and the third with `Enter`. Each section and the total show the distance (REQ-MAP-001). Choose the ship type: the total shows the flight time and the panel names the drive (REQ-MAP-004). *Letzten Punkt entfernen* leaves two points with their total.
5. Without the stack, load the drawing element with the shipped stylesheets and drag it with the mouse: no frame shows around it. Leave it and come back with the keyboard: the house-orange frame shows (`StarmapFocusFrameE2eTest`, [REQ-MAP-027](../specs/starmap.md#req-map-027--a-member-moves-through-the-levels-by-tap-zoom-breadcrumb-and-keyboard)).
