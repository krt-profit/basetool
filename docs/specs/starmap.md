> **Doc type:** Living spec — kept in sync with `main`. Last reviewed: 2026-12-22.
> **Owner area:** MAP · **Related ADRs:** [ADR-0480](../adr/0480-a-storage-place-and-its-starmap-object-share-one-id.md),
> [ADR-0481](../adr/0481-travel-geometry-and-the-starmap-are-two-modules-and-stock-reaches-the-map-through-an-spi.md)
> **Status:** Specified, not implemented. The decisions come from the wayfinder map
> [#4338](https://github.com/krt-profit/basetool/issues/4338); the roadmap item is
> [#2827](https://github.com/krt-profit/basetool/issues/2827).

# Starmap

## Context & goal

The starmap shows the game's places where they lie, with what the Basetool knows about each. Members
measure on it how far apart two places are and how long the flight takes.

The map objects come from the P4K import ([`p4k-catalogue.md`](p4k-catalogue.md), REQ-P4K-034…038).
Paths, distances and flight times come from the module `travel`, which the trade routes use as well
([`trade-routes.md`](trade-routes.md), REQ-TRADE-010…013), so one question has one answer. The terms
are in [arc42 §12.11](../arc42/12-glossary.md#1211-starmap).

Configurable values are Spring properties of the module `starmap`, bound and validated at startup; a
value given here is the default.

## Requirements

### Measuring

#### REQ-MAP-001 — A measurement is a chain of up to ten measuring points

- A **measuring point** is a place, a Lagrange point or a celestial body. A star system is none.
- A measurement holds 2 to 10 points (`starmap.measure.max-points`). The way between two consecutive
  points is a **section**. Each section and the total show.
- A measurement lives in the browser tab. It survives a reload and a change of page and ends with
  *Beenden* or with the tab. It is not in the address of the map and is stored nowhere else.

**Acceptance**

- [ ] An eleventh point is refused by the page and by the backend.
- [ ] A reload keeps the chain; a new tab starts without one.

#### REQ-MAP-002 — The distance of a section is the flown path

- The main value is the flown path of REQ-TRADE-010…012 and REQ-TRADE-029: around bodies over
  quantum-travel waypoints, through gateways between systems, and as an arc between two surface
  places of one body. The map draws the same path.
- The straight line shows beside it only where it differs within one system. Between systems there is
  none, since each system has a frame of its own.
- A section across systems names its gateways.
- Every distance carries "≈". Bodies turn in the game while the stored positions are fixed; the help
  says so, and a single section carries no note of its own.

**Acceptance**

- [ ] A section past an obstructing planet shows the path over its waypoint and the straight line.
- [ ] A section between two systems shows no straight line and names its gateways in order.

#### REQ-MAP-003 — A celestial body is measured to its surface

- A section to a planet or moon ends at its surface, by the body radius of the P4K catalogue. From a
  place in its orbit this is the height, without a time.
- A body without a known radius is measured to its centre, marked estimated. The obstruction radius
  is never used as the body radius.
- A star gives a distance only.
- A place on a body's surface cannot be measured to that body.
- Until the catalogue carries the body radius ([p4kx#1238](https://github.com/p4kx-org/p4kx/issues/1238))
  a celestial body cannot be chosen as a measuring point.

**Acceptance**

- [ ] A station in orbit measured to its planet shows the height and no time.
- [ ] An outpost measured to its own moon is refused with the reason.

#### REQ-MAP-004 — The flight time needs a ship and leaves out start and landing

- The member picks one ship: from their own hangar, or from all ship types with a quantum drive,
  also those without cargo space. The effective drive follows REQ-TRADE-019 and can be changed.
- Until then only the distance shows, with "Schiff wählen", and the path has the fewest crossings,
  then the shortest distance (REQ-TRADE-029).
- With a ship the path is the fastest for its drive. The time is the quantum jumps with their
  overheads (REQ-TRADE-011) plus the constant per jump tunnel (REQ-TRADE-013), labelled "ohne Start
  und Landung". A tunnel too small for the ship is closed (REQ-TRADE-031).
- The ship and its drive are remembered per browser (REQ-UI-017).

**Acceptance**

- [ ] A ship without cargo space can be chosen and gives a time.
- [ ] The time of a section equals the travel part of a trade-route leg between the same places with
  the same drive.

#### REQ-MAP-005 — "Gemiedenes beachten" applies the avoided connections and systems

- The switch applies the two lists of the trade-route form (REQ-TRADE-029). It is always visible,
  starts off and is remembered per browser; while on it has a yellow frame and a hint.
- On, a detoured section names the detour and its extra time, and the map shows a warning at it. A
  point the lists make unreachable reads "nicht erreichbar", never "unbekannt".
- Off, the fastest path the ship can fly counts.

**Acceptance**

- [ ] With an avoided connection a section shows its detour and extra time only while the switch is
  on.

#### REQ-MAP-006 — A gap reads "unbekannt", a failure reads as a failure

- Without a position the UEX orbit distance steps in, marked estimated (REQ-TRADE-010). Without that
  the section is "unbekannt" with its reason, and so is the total; the known sections keep their
  values. Distance and time are judged separately.
- A failed calculation is shown as a failure with a retry, never as "unbekannt".

**Acceptance**

- [ ] One unknown section leaves the others' values and makes the total unknown.
- [ ] A backend error shows the failure state and keeps the chain.

#### REQ-MAP-007 — Measuring is a direct request that works whatever the trade-route switch says

- The backend computes a measurement in the request, without a route job, on the geometry `travel`
  keeps ready (REQ-TRADE-043), also while `traderoutes.enabled` is off.
- Every signed-in member may measure. A member has a budget of 60 measurements per minute
  (`starmap.measure.budget`, REQ-SEC-033), beyond it `429` with `Retry-After`; the last result stays
  visible with a note, and the page tries again after that time.
- Measuring changes no data and records no audit event (REQ-AUDIT-001).
- `basetool_starmap_measurements_total{outcome}` counts measurements by `complete`, `estimated`,
  `unknown`, `unreachable` and `failed`; `basetool_starmap_measurement_duration_seconds` times them.
  Neither carries a member, place or ship (REQ-OBS-006).

**Acceptance**

- [ ] With the trade-route switch off a measurement answers.
- [ ] The 61st measurement of a member within a minute answers `429` with `Retry-After`.
- [ ] A benchmark of ten points across systems is recorded before the budget is final.

#### REQ-MAP-008 — A measurement is started, extended and ended on the map or from the list

- **Start:** *Messen* on the map, or *Von hier messen* in the details of an object.
- **Extend:** while measuring, choosing a marker, a row of the place list or a search hit appends it;
  the last point can be taken back. Tapping a celestial body enters it; "… selbst messen" appends the
  body itself.
- **End:** *Beenden* or Esc.
- All of it works from the place list by keyboard and screen reader.
- The path is a white dashed line with lettered points, in all three views, its numbers real while
  the drawing is compressed. In the Schema a section is one line with its distance and time.
- A measuring point stays visible whatever filter or kind switch would hide it, and is never grouped.
  Up to 768 px, from two points on, only measuring points and celestial bodies keep their names.

**Acceptance**

- [ ] A chain of three points is built, shortened and ended by keyboard alone.
- [ ] A measuring point stays drawn when a filter is set that does not match it.

## Out of scope

- Notes at places ([#4346](https://github.com/krt-profit/basetool/issues/4346)).
- The live positions of units ([#2828](https://github.com/krt-profit/basetool/issues/2828)).
