# ADR-0481 — Travel geometry and the starmap are two modules, and stock reaches the map through an SPI

- **Status:** Accepted (partly implemented)
- **Date:** 2026-12-22
- **Deciders:** Repository owner (@greluc)
- **Related:** amends [ADR-0471](0471-route-durations-come-from-an-own-travel-time-model-on-p4k-drive-data.md)
  in the module that holds the time model · specs [`starmap.md`](../specs/starmap.md),
  [`trade-routes.md`](../specs/trade-routes.md) (REQ-TRADE-032, REQ-TRADE-043),
  [`module-boundaries.md`](../specs/module-boundaries.md) · #4350 · #4355 · #4356 · map #4338

## Context

The starmap measures the flown path and the flight time between two map objects. The trade-route
engine computes the same between two terminals. One question must not have two answers, yet the map
measures while the trade-route switch is off and needs neither prices nor ratings.

The starmap also shows stock at a place: Lager, Inventar, ships and refinery orders, each under the
rights of its own page. Those modules rank above the catalogue the map is built on, and
`personalinventory` publishes no API at all.

## Decision

1. **A backend module `travel`** holds place positions, obstructions, the system graph, the path
   search, the effective drive and the travel-time model. It ranks directly above `catalogue`, whose
   synced data it computes on, and knows neither prices nor ratings nor the trade-route switch.
   `traderoute` and `starmap` both use it.
2. **A backend module `starmap`** serves the map objects, their details, the filters and measuring.
   It ranks above `travel` and below every module that holds stock.
3. **Stock comes through an SPI.** `starmap.api` declares a stock source at places; `inventory`,
   `personalinventory`, `hangar` and `refinery` each implement it with their own scoped queries. The
   map combines what the sources return and never decides a right itself.
4. **The data jobs stay in `catalogue`**: jump connections, orbit distances and quantum-travel radii
   are synced and stored there, like every other UEX and P4K dataset.

## Consequences

- Measuring and trade routes give the same path and time by construction.
- The geometry is kept ready whatever the trade-route switch says; the route snapshot holds offers
  and ratings only.
- `personalinventory` stays a leaf without an API, and a new stock source needs no change in the
  map.
- Two modules, their declarations and the rows of the domain map are added, and the trade-route
  slices for geometry and time are built in `travel`.

## Alternatives considered

- **Geometry inside `traderoute`.** The map would depend on a module behind a switch, or repeat the
  model.
- **Geometry inside `catalogue`.** The catalogue is the largest module already and holds data, not a
  path search.
- **The map reads each stock module's API.** The map would rank above all of them, and
  `personalinventory` would have to publish an API for one reader.
- **The browser joins the pages' own endpoints.** Six requests and six response shapes per place, and
  no single place to test that nothing leaks.
