# ADR-0483 — The starmap draws stock, route and measurement as layers that supply data only

- **Status:** Accepted
- **Date:** 2026-12-22
- **Deciders:** Repository owner (@greluc)
- **Related:** spec [`starmap.md`](../specs/starmap.md) (REQ-MAP-031) · #4352 · #2828 ·
  [ADR-0482](0482-the-starmap-draws-three-views-from-one-scene.md)

## Context

Stock signs, a trade route and a measurement are drawn over the same places in three views and in the
small map of a route page. The route has the most demands: it must keep places from being grouped, let
other places step back and bring its own list. Later the positions of units may be drawn as well
(#2828).

## Decision

1. **A layer registers with the map**, has a place in the order and can be switched on and off.
2. **A layer supplies data only:** paths over map objects, badges and signs, a list, the objects that
   must stay single, and what steps back. It never draws. The views draw it without knowing whether it
   is a route.
3. **A point of a layer sits at a map object or on a path.** Free coordinates are not supported until
   a feature needs them.
4. **The layer system comes with the base map**, and the two stock switches are its first layers.
5. **A feature of another module is an extension of the page.** Its script registers before the page
   starts, gets a port with what the map can do, and answers for its layer, its section of the panel,
   its part of the address, its notes and its place in the browser history. It can also add to the
   details of a place: below the head, a terminal and a commodity. The trade route and the ratings
   are the first two. Neither imports the other: the script registers in the kernel
   (`kernel/krt-map-extensions.js`), and the port brings what the map lends it (REQ-FE-035).
6. **A page of another module gets the map's small drawing the same way:** the starmap offers it in
   the kernel (`kernel/krt-small-map.js`), and the page draws its own layer data with it.

## Consequences

- Route and measuring need no code in the three views, and share one drawing of a path.
- The two stock layers prove the interface before the route view depends on it.
- A layer that needs a new kind of mark extends the interface and all views together.
- The route tool depends on the map, never the other way round, and the page works without it.

## Alternatives considered

- **A narrow interface for route and measuring alone.** Less to build now, but stock would be a
  special case in every view.
- **Layers draw themselves.** Each layer would contain three drawings and could break a view.
- **Free coordinates from the start.** Only #2828 would use them, and its needs are not known yet.
