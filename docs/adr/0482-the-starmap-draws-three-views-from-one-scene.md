# ADR-0482 — The starmap draws three views from one scene

- **Status:** Accepted (partly implemented: scene, three views and place list)
- **Date:** 2026-12-22
- **Deciders:** Repository owner (@greluc)
- **Related:** spec [`starmap.md`](../specs/starmap.md) (REQ-MAP-025…030) · #4351 · #4341 ·
  [ADR-0483](0483-the-starmap-draws-stock-route-and-measurement-as-layers-that-supply-data-only.md) ·
  [ADR-0484](0484-three-js-is-the-frontends-first-third-party-library-minified-by-us-and-loaded-for-3d-only.md)

## Context

The prototype compared a top view, a schematic tree and a globe that can be turned. Each was better at
something: the top view shows directions, the schema stays readable where places crowd, the globe
shows what lies where around a planet. The owner chose all three. Everything the map can do has to
work in each of them: selection, filters, stock, route and measuring.

Positions are metres up to billions. Drawn true to scale, a system is a few dots at its edge and a
planet's places are one point.

## Decision

1. **One scene, three views.** One scene holds the nodes, groups, labels, signs and paths of the
   current level. *Aufsicht*, *Schema* and *3D* only place and draw it. No view computes a content of
   its own.
2. **SVG for the two flat views, WebGL for the third.** All views subtract an origin in double
   precision before they draw.
3. **Compressed distances.** A view keeps the direction and draws the distance from the centre as
   `(d / dmax)^0.6`. Every number the map states is the real one.
4. **The place list is the text alternative** of all views and holds what a view hides, such as the
   far side of the globe.
5. **A feature ships in all three views at once.**

## Consequences

- A new kind of content is built once in the scene and drawn three times, not computed three times.
- The map as drawn is not to scale. The help says so, and distances are read as numbers.
- A feature is finished only when the globe can do it too, which makes each slice larger.

## Alternatives considered

- **One view only.** Each view failed at something the others do well, and the owner wanted the choice.
- **Three separate implementations.** Every layer would be built and tested three times.
- **True scale with zoom.** The step from a system to a landing zone spans about seven orders of
  magnitude; in between the map is empty.
- **Canvas for the flat views.** Faster above some thousand marks, which the map does not reach, and
  without focus and names of its own.
