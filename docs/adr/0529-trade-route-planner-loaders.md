# ADR-0529 — Load planner results, flight controls and small maps on demand

- **Status:** Accepted
- **Date:** 2027-01-01
- **Deciders:** Repository owner (@greluc)
- **Related:** [REQ-FE-035](../specs/frontend-ajax-mutations.md#req-fe-035--scripts-are-es-modules-behind-a-per-page-import-map) · [#4677](https://github.com/krt-profit/basetool/issues/4677) ·
  [ADR-0250](0250-scripts-are-es-modules-behind-a-per-page-import-map.md) ·
  [ADR-0484](0484-three-js-is-the-frontends-first-third-party-library-minified-by-us-and-loaded-for-3d-only.md)

## Context

A member can open the trade route planner and fill in the form without displaying a route,
editing results or resuming a flight. Loading those modules and the map renderer at page
entry delays the form. A direct link or saved work can need some of them immediately.

## Decision

Amend only the dynamic import restriction in ADR-0250 decision 2 and ADR-0484 decision 3.
Allow three additional fixed loader and target pairs for planner results, flight controls
and the small map. [REQ-FE-035](../specs/frontend-ajax-mutations.md#req-fe-035--scripts-are-es-modules-behind-a-per-page-import-map)
lists all four pairs, including the unchanged globe loader. Each loader has one literal
`import()` of an absolute path in its own domain. The planner template links the map loader
from the starmap domain. The kernel API keeps the two domains independent.

The nonced import map includes each target and its transitive dependencies under their
content-hashed URLs. Listing a URL does not fetch it. Keep the existing CSP, static import
boundaries and cycle checks. The page requests each feature when the opening state or a
member action needs it.

## Consequences

The form can start independently. First use of a feature may wait for its modules, so the
planner must handle a failed load and check that the result still applies before updating
the page. ESLint and the Java module tests enforce the fixed pairs. The capability inventory
follows the deferred imports so their components remain available.

## Alternatives considered

- **Keep all imports static.** Every visit would still fetch the feature modules.
- **Compute module paths at runtime.** The server could no longer enumerate the versioned
  URLs from the source or verify the domain boundary for every target.
