# Starmap objects, positions and distances in the LIVE archive

Doc type: research snapshot for [#4339](https://github.com/krt-profit/basetool/issues/4339), part of the
starmap map [#4338](https://github.com/krt-profit/basetool/issues/4338). Findings, not a binding
specification.

- **Snapshot:** 2026-12-22. LIVE archive, branch `sc-alpha-5.0.0`, version 5.0.205.33738, change number
  **13468618** (`p4kx info`).
- **Labels:** **[M]** measured in the archive or in a public API answer; **[I]** inferred.
- **Units:** 1 Gm = 1 million km. Positions are metres in the star system's frame, with the star at the
  origin.

## Short answers

1. The archive holds 2,095 importable starmap objects. 1,208 have a position, and **707 are visible by
   the rule**: Stanton 460, Pyro 230, Nyx 17. **[M]**
2. The visible tree is at most four levels deep: star, planet, moon, place. Only the three stars have no
   parent. No two placed objects share a position; the closest visible pair is 2.4 km apart. **[M]**
3. Distances run from 2.4 km between neighbours to 76 Gm from the star. No single linear scale shows a system and a moon's surface
   together. Planets and moons lie exactly in the plane; only the gateways of Stanton leave it far. **[M]**
4. `quantumTravelData` holds quantum-travel radii, not body radii. Planets and moons do have a body
   radius, `planetRadius`, but in their object container, which p4kx does not export. Stars have no
   body radius that this survey could find. **[M]**
5. **Every object of type `JumpPoint` is hidden.** The visible object at a tunnel is its gateway station.
   Nothing in the archive states which gateways belong together; UEX does. **[M]**
6. Stored positions are fixed. Bodies carry a rotation speed, so places on a turning body move away
   from the stored position in the game **[I]**.

## Method

- `p4kx catalog <archive> --filter libs/foundry/records/starmap/ --diagnostic-partial` gave
  `definitions.starmapObjects`, `definitions.starmapTypes` and `placements.starmapPlacements`, the
  three tables the import reads
  ([`P4kReducedStarmap`](../../backend/src/main/java/de/greluc/krt/profit/basetool/backend/catalogue/internal/p4k/reduced/P4kReducedStarmap.java)).
  Control: `Nyx_Levski` has a position in `nyx`. The tool ends with exit code 1, as expected for a
  filtered diagnostic run; it reports 1,208 of 2,095 objects placed, 10 without a position because
  they are placed at several spots, and 5 references to missing containers.
- 38 of the 2,133 `StarMapObject` records are not in the catalogue: templates, test records and generic
  markers.
- `p4kx socpak extract` gave the descriptors of the three system containers
  (`Data/ObjectContainers/PU/system/<system>/<system>system.socpak`), of every star, planet and moon,
  and of six jump points.
- **Visibility** follows
  [`StarmapVisibility`](../../backend/src/main/java/de/greluc/krt/profit/basetool/backend/catalogue/internal/StarmapVisibility.java)
  (REQ-P4K-038): live system, `hideInStarmap` `false`, position set. "UEX lists the system as live" was
  taken from the public [UEX `star_systems`](https://api.uexcorp.space/2.0/star_systems) answer of the
  snapshot day: `is_available_live` is 1 for Stanton, Pyro and Nyx only. These are also the only three
  systems with placements, so the condition removes nothing. Admin overrides and retired rows of the
  production database are **not** included.
- Quantiles are nearest-rank values.

## Objects per system and type

Each cell is `visible / hidden`; "hidden" has a position but `hideInStarmap` `true`. **[M]**

| Type | Stanton | Pyro | Nyx | No position (flag `false` / `true`) | Total |
| --- | ---: | ---: | ---: | ---: | ---: |
| Star | 1 / 0 | 1 / 0 | 1 / 0 | 0 / 0 | 3 |
| Planet | 4 / 0 | 6 / 0 | 1 / 0 | 3 / 0 | 14 |
| Moon | 12 / 0 | 6 / 0 | 0 / 0 | 1 / 0 | 19 |
| LandingZone | 4 / 0 | 0 / 5 | 0 / 0 | 0 / 0 | 9 |
| Manmade | 26 / 0 | 4 / 0 | 15 / 5 | 35 / 14 | 99 |
| Manmade_VisibleOnInteraction | 21 / 0 | 9 / 0 | 0 / 0 | 12 / 0 | 42 |
| Outpost | 322 / 152 | 55 / 35 | 0 / 7 | 61 / 350 | 982 |
| Outpost_InvalidQT | 0 / 0 | 0 / 6 | 0 / 0 | 0 / 1 | 7 |
| Asteroid | 52 / 158 | 86 / 0 | 0 / 40 | 30 / 46 | 412 |
| Asteroid_ValidQT | 0 / 0 | 47 / 0 | 0 / 30 | 23 / 35 | 135 |
| PointOfInterest | 14 / 4 | 0 / 0 | 0 / 0 | 51 / 7 | 76 |
| NavPoint | 2 / 0 | 0 / 0 | 0 / 0 | 0 / 0 | 2 |
| LagrangePoint | 2 / 42 | 16 / 9 | 0 / 0 | 0 / 203 | 272 |
| JumpPoint | 0 / 4 | 0 / 2 | 0 / 2 | 3 / 8 | 19 |
| Anomaly | 0 / 0 | 0 / 0 | 0 / 0 | 0 / 1 | 1 |
| SolarSystem | 0 / 0 | 0 / 0 | 0 / 0 | 0 / 3 | 3 |
| **Total** | **460 / 360** | **230 / 57** | **17 / 84** | **219 / 668** | **2,095** |

What stands out:

- **More than half of the visible objects are surface places:** 377 of 707 are outposts.
- **The type does not tell a station from a relay.** `Manmade` covers Everus Harbor, Levski, the
  gateways and the comm arrays alike.
- **Every visible object has an English name**, but 14 share the name "RSI Event Platform", and one
  mining-base name is used twice.
- **Nyx is thin:** one star, one planet and 15 stations. Nyx II, Nyx III and the moon Delamar have
  records but no position. Levski is placed and hangs directly below the star.
- **219 objects are flagged visible but have no position.** Many are not places: quantum beacons,
  mission targets, generic parents. Others look like real places, such as
  the Pyro "PYAM-FARSTAT" stations and further event platforms.
- Pyro's five `LandingZone` objects are contested zones inside stations, all hidden.

## Parent tree

The parent is the record's own `parent` reference, which REQ-P4K-034 imports.

| Steps from the star | Stanton | Pyro | Nyx |
| --- | ---: | ---: | ---: |
| 0 (star) | 1 | 1 | 1 |
| 1 | 81 | 159 | 16 |
| 2 | 145 | 50 | 0 |
| 3 | 233 | 20 | 0 |

Across all 2,095 objects the deepest chain has four steps; both placed objects at that depth are
hidden. **[M]**

- **Orphans:** among the visible objects only the three stars. Every other visible object has a visible
  parent in the same system, so no visible object hangs below a hidden one. In the whole set, 61
  objects have no usable parent, five of them because the reference points to no record. **[M]**
- **Wrong parent:** 12 "MT SecurityCenter" outposts name the moon Calliope as parent but stand on
  microTech, 65,400 to 66,100 km from Calliope. **[M]** A tree view or a "places on this moon" list
  built on `parent` puts them on the wrong body.
- **Planet below a planet:** Pyro IV has Pyro V as parent and lies 375,909 km from it. **[M]**
- **Parent and placement differ for 110 visible objects.** The catalogue's `placedUnderGuid` names the
  nearest object above it in the container tree, which the Basetool does not import. **[M]**

| Object | `parent` | `placedUnderGuid` | Count |
| --- | --- | --- | ---: |
| Asteroid, Asteroid_ValidQT | star | planet or moon | 62 |
| Station at a Lagrange point | star | Lagrange point | 27 |
| Asteroid_ValidQT | star | Lagrange point | 2 |
| Security center | Calliope | microTech | 12 |
| Gateway station | star | jump point | 7 |

So an asteroid base near a moon, or a rest stop at a Lagrange point, looks like a child of the star in
the imported tree.

## Equal and near positions

- **No position is used twice**, neither among the visible nor among all placed objects. **[M]** The
  question's premise needs this correction: p4kx drops the position of an object that is placed at
  several spots, so such an object is *missing* instead of doubled. That concerns 10 objects.
- Visible pairs closer than a limit (straight line / seen from above, z ignored): 1 km 0 / 0, 5 km
  2 / 8, 10 km 12 / 33, 25 km 53 / 98, 100 km 251 / 451. **[M]** From above, places on opposite
  hemispheres of a body cover each other: Utopia sits 1.9 km from the centre of Yela in that view.

## Distances

All values are straight lines between centres. **[M]**

| Distance | System | n | Min | Median | Max |
| --- | --- | ---: | ---: | ---: | ---: |
| Star to planet | Stanton | 4 | 12.85 Gm | 19.15 and 28.92 Gm | 43.44 Gm |
| Star to planet (without Pyro IV) | Pyro | 5 | 8.27 Gm | 17.80 Gm | 68.32 Gm |
| Star to planet | Nyx | 1 | 7.50 Gm | | 7.50 Gm |
| Planet to moon | Stanton | 12 | 50,866 km | about 94,000 km | 257,308 km |
| Planet to moon | Pyro | 6 | 55,294 km | about 101,000 km | 176,003 km |
| Star to any visible object | Stanton | 460 | | 19.20 Gm | 69.56 Gm |
| Star to any visible object | Pyro | 230 | | 39.01 Gm | 76.32 Gm |
| Star to any visible object | Nyx | 17 | | 27.00 Gm | 48.00 Gm |

Stations and places near a body, measured from its surface (`planetRadius`, see below): **[M]**

| Objects | n | Min | Median | Max |
| --- | ---: | ---: | ---: | ---: |
| Surface places (Outpost, LandingZone, PointOfInterest) | 395 | -1.4 km | 0.5 km | 88 km |
| Stations and relays in orbit | 25 | 110 km | 168 km | 1,461 km |

Eight surface places stand higher than 3.5 km: the four "OLP" platforms (12.5 to 13.7 km) and
the four floating places of Crusader (79 to 88 km), Orison among them. The type `Outpost` therefore
does not always mean "on the ground".

### Height above the plane

| Objects | Stanton | Pyro | Nyx |
| --- | ---: | ---: | ---: |
| Planets and moons | 0 | 0 | 0 |
| Median of all visible objects | 142 km | 343 km | 0 |
| 95 % of all visible objects | 986 km | 397,576 km | 41 km |
| Largest | 20.20 Gm | 0.92 Gm | 94 km |

The three largest values in Stanton are gateways: Nyx Gateway +20.20 Gm, Terra Gateway -4.34 Gm, Pyro
Gateway -2.68 Gm. The next object is only 11,800 km off. **[M]** Seen from above, the height matters
for these three alone at system scale; a distance must still use all three axes.

### What falls onto one point

Groups of visible objects that remain when everything closer than the limit is merged (single
linkage, seen from above, z ignored): **[M]**

| Limit | Stanton (460) | Pyro (230) | Nyx (17) |
| ---: | ---: | ---: | ---: |
| 10 Gm | 15 | 19 | 14 |
| 1 Gm | 31 | 92 | 16 |
| 100,000 km | 37 | 152 | 16 |
| 10,000 km | 91 | 173 | 17 |
| 1,000 km | 100 | 173 | 17 |
| 100 km | 261 | 210 | 17 |
| 10 km | 434 | 228 | 17 |
| 1 km | 460 | 230 | 17 |

As map scales, with markers 24 px wide:

| To tell apart | Needed scale | Compared with the fitted view |
| --- | ---: | --- |
| Whole of Stanton, 139 Gm on a 360 px phone | 386,000 km/px | fitted view |
| Planet and its nearest moon (50,866 km) | 2,100 km/px | 180 times closer |
| ArcCorp's centre and Baijini Point (910 km) | 38 km/px | 10,000 times closer |
| Outposts 10 km apart | 0.4 km/px | 930,000 times closer |

- In the fitted phone view of Stanton, the 460 objects collapse into **18** marker groups, the largest
  with 126 objects; in a 900 px view into 21. For Pyro it is 19 and 37. Nyx shows 16 of 17 either way.
  Straight-line distances were used for these counts.
- **[I]** A true-to-scale map needs about six orders of magnitude of zoom plus grouping per body. Any
  readable overview needs grouping, a compressed (for example logarithmic) distance, or levels
  (system, planet with moons, body surface).

## Radii

`quantumTravelData` is set for 704 of the 707 visible objects; three outposts lack it. **[M]** It has
`obstructionRadius`, `arrivalRadius`, `arrivalPointDetectionOffset`, `adoptionRadius` and
`subPointRadiusMultiplier`.

**They are not body radii.** Each planet and moon container lists its terrain entity with
`planetRadius` in the `ExposedEntities` part of its main XML, for example
`system/stanton/stanton2a.socpak`, file `stanton2a.xml`. The comparison: **[M]**

| Body | `planetRadius` | `obstructionRadius` | `arrivalRadius` |
| --- | ---: | ---: | ---: |
| Hurston | 1,000 km | 1,008.9 km | 1,050 km |
| Crusader | 7,450 km | 7,540 km | 7,972.5 km |
| ArcCorp | 800 km | 807.1 km | 880 km |
| microTech | 1,000 km | 1,010.9 km | 1,050 km |
| Pyro V | 7,812.3 km | 7,885 km | 8,422.6 km |
| Terminus | 285 km | 293 km | 449.3 km |
| Nyx I | 1,000 km | 1,008.9 km | 1,050 km |
| Daymar | 295 km | 299 km | 459.8 km |
| Lyria | 223 km | 227 km | 384.2 km |

- For all 29 placed planets and moons the obstruction radius is 0.9 % to 2.8 % larger than the body:
  4 to 5 km more on moons, 7 to 11 km on most planets, 73 and 90 km on the two gas giants.
  For drawing a disc, it is a close substitute. **[M]**
- `arrivalRadius` is 5 % to 75 % larger and unfit for drawing. **[M]**
- **387 of the 395 surface places lie inside their body's obstruction sphere**, which confirms the
  special case of REQ-TRADE-012 for the body of a surface stop. **[M]**
- **Stars:** obstruction radius 730,800 km (Stanton), 599,256 km (Pyro) and 383,880 km (Nyx). Their
  containers hold a `SunLight` entity but no radius in the readable files, and their entity `Radius`
  is only 1 to 1.7. **[M]** For a star, the obstruction radius is the only usable size **[I]**.
- `planetRadius` is not in the p4kx catalogue; its source at commit `657b69cf8` contains no reader for
  it. **[M]** Exporting it would be a p4kx change.
- Two objects carry ring data with radii: the star of Stanton (19.0 to 20.5 Gm) and Yela (482 to
  782 km). **[M]** Pyro and Nyx have none on their records.

## Jump points and Lagrange points

### Jump points

| System | Hidden jump point | Visible gateway station | Distance to star |
| --- | --- | --- | ---: |
| Stanton | `JumpPoint_Stanton_Pyro` | Pyro Gateway | 28.30 Gm |
| Stanton | `JumpPoint_Stanton_Magnus` | Nyx Gateway | 69.56 Gm |
| Stanton | `JumpPoint_Stanton_Terra` | Terra Gateway | 51.57 Gm |
| Pyro | `JumpPoint_Pyro_Stanton` | Stanton Gateway | 53.06 Gm |
| Pyro | `JumpPoint_Pyro_Nyx` | Nyx Gateway | 50.44 Gm |
| Nyx | `JumpPoint_Nyx_Pyro` | Pyro Gateway | 24.00 Gm |
| Nyx | `JumpPoint_Nyx_Castra` | Stanton Gateway | 27.00 Gm |

- Each gateway station lies 39 to 52 km from its jump point. **[M]** Drawing the station instead of the
  jump point is correct at every scale above a close-up.
- The eighth placed jump-point object is a wreck site beside the Pyro tunnel in Stanton.
- **Record names mislead:** the Nyx tunnel of Stanton is recorded as "Magnus", the Stanton tunnel of
  Nyx as "Castra". The display names of the stations are right, but the
  jump point behind Stanton's Nyx Gateway is still called "Stanton - Magnus Jump Point". **[M]**
- **No link between the two ends.** The records refer to their parent, type and jurisdiction only; the
  component files of the six gates between the three systems hold exit volumes, no partner. This agrees with p4kx's own surveys of
  earlier builds, which found no partner in any container or record. **[M]**
- **UEX states the connections.** Its public [`jump_points`](https://api.uexcorp.space/2.0/jump_points)
  answer holds six directed edges, both ways for Stanton - Pyro, Stanton - Nyx and Pyro - Nyx, with
  the gateway stations as ends. Terra Gateway has none. **[M]** The specification already takes the graph from there
  (REQ-TRADE-028).

### Lagrange points

- Each of the nine star-orbiting planets of Stanton and Pyro has five main points, 45 in all. Nyx has
  none in the starmap records. **[M]**
- For Hurston, Crusader and Pyro V, L1 lies at 0.9 and L2 at 1.1 of the planet's distance to the star,
  L3 to L5 on its orbit. Stanton uses the textbook angles of 60 and 180 degrees; Pyro V has 80, 160
  and 285 degrees instead. **[M]** A map must therefore use the stored positions, never compute them.
- **Visible and hidden are complementary:** 27 main points are hidden, and each has a visible station
  within 6 to 37,000 km. The 18 visible ones (16 in Pyro, 2 in Stanton) have no station within
  1.7 million km. **[M]** The rule thus shows one marker per Lagrange point: the station, or the bare
  point.
- The remaining 227 are sub-points ("HUR L4-A", 24 of them placed) and, in Pyro, their entrance
  markers. All are hidden.

## Do surface places turn with their body?

- **The stored position is fixed.** p4kx composes it from the authored offsets and rotations of the
  containers; time plays no part (p4kx `docs/catalog.md`, "Where a position comes from"). The outposts
  are children of their body's container, so the value is the place at the body's authored
  orientation. **[M]**
- **Bodies carry a rotation.** Next to `planetRadius` stand `planetRotationSpeed` and
  `planetAxis="0,0,1"`: 2.48 for Hurston and Daymar, 4.12 for microTech, 6.43 for Lyria. Of the placed
  bodies only Fuego has 0. **[M]**
- The archive states no unit. **[I]** It is the day length in hours: the community wiki gives
  [Hurston](https://starcitizen.tools/Hurston) a day of 2 h 28 min 48 s, exactly 2.48 h.
- **[I]** In the game, a surface place therefore circles its body's axis, and the stored position is
  right only once per turn. The error is at most the body's diameter: 2,000 km on Hurston, 590 km on
  Daymar. That is nothing against millions of km between planets, but it exceeds the distance between
  many places on one body.
- **Unaffected [I]:** the distance between two places on the same body, and between a body and
  anything else measured from its centre.
- **Bodies do not move on their orbits as far as the data goes.** The orbit component
  (`EntityComponentOrbit`) stores a radius, an angle and a parent, but no speed. **[M]** Whether low
  stations stay above one spot of a turning body was not established.
- The starting angle at a given time is not in the data found, so a live position cannot be computed
  from the archive alone. **[M]** for the files read.

## Not established

- Whether production shows the same 707 objects: admin overrides and the imported build were not read.
- A star's true radius, and the time reference of the rotation.
- Which containers the five missing references name, and what they would place.
- Whether hidden outposts (194 with a position) are reachable places. The archive has no marker for it
  (p4kx ADR-0067).

## What this means for the follow-up decisions

- **Representation:** plan for grouping and levels in both the 2D and the 3D prototype. The systems are
  flat except for Stanton's three gateways, so 3D adds height information for three objects at system
  scale, and real value only around a body, where places cover both hemispheres.
- **Shown objects:** the rule gives a usable set, but 185 asteroid markers, 14 event platforms and the
  comm arrays need a filter or their own level. Stations need a finer kind than `Manmade`.
- **Tree and details:** group by nearest body or by `placedUnderGuid`, not by `parent` alone. Importing
  `placedUnderGuid` needs no p4kx change.
- **Jump connections and the route view:** draw lines between gateway stations with the pairs from UEX.
  A leg path (REQ-TRADE-187) that names jump points names objects that the map hides, so the map must
  draw them for a route or use the station instead.
- **Radii:** the obstruction radius (#4182) is good enough for discs; ask p4kx for `planetRadius` and the
  rotation speed only if exact sizes or altitudes are wanted.
- **Measuring:** mark distances to surface places as approximate; between places of one body they hold.
