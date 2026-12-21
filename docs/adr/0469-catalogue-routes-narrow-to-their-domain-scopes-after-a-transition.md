# ADR-0469 — Catalogue routes narrow to their domain scopes after a transition

- **Status:** Accepted
- **Date:** 2026-12-21
- **Deciders:** Repository owner (@greluc)
- **Related:** spec [`catalogue-exchange.md`](../specs/catalogue-exchange.md) (REQ-CATX-028) ·
  [`external-exchange.md`](../specs/external-exchange.md) (REQ-XCH-004, REQ-XCH-012,
  REQ-XCH-018, REQ-XCH-026) ·
  [ADR-0219](0219-the-exchange-contract-grows-additively-under-a-path-major-version.md) ·
  [ADR-0465](0465-the-catalogue-reaches-clients-in-a-member-and-a-public-variant.md) · #3105 ·
  #2900 · #3073

## Context

`POST /exchange/v1/catalog/resolve` and `GET /exchange/v1/catalog/locations` were open to any
exchange scope, `exchange.connect` included. With the catalogue domains (REQ-CATX-001…027) each
part of the catalogue has its own read scope, and the threat model (#3073) asks that a client reads
catalogue data only under the scope of its domain. Requiring those scopes is a narrowing: a
request that succeeded before answers `403 SCOPE_MISSING`. ADR-0219 and REQ-XCH-026 put a breaking
change into `v2`, served in parallel for at least 12 months.

## Decision

1. **The two routes require the catalogue domains' read scopes within `v1`.**
   `catalog/locations` requires `exchange.catalog.starmap.read`; `catalog/resolve` requires the
   read scope of the domain its `kind` resolves. One table maps a kind to its scope on each side
   (`ExchangeRoutes.RESOLVE_KIND_SCOPES`, `ExchangeGate.resolveCapability`), held equal by the
   seam tests.
2. **A configured transition replaces the `v2` parallel run for this one narrowing.** Until
   `app.exchange.scope-transition.end` (default 90 days after the decision) a client holding any
   other exchange capability keeps the old admission. The gateway counts every such use per client
   and route (`basetool_ingest_exchange_scope_transition_uses_total`), and the service document
   lists the feature under `deprecations` with the end as `sunset`.
3. **From the end both routes answer `403 SCOPE_MISSING`**, at the gateway and at the backend
   alike; both read the same end date.
4. **Every other breaking change keeps ADR-0219's rule.**

## Consequences

- Clients that never requested a catalogue scope must request it and be granted it before the end;
  the counter and `ExchangeScopeTransitionEndingInUse` name the clients that still depend on the
  old admission.
- The end can move by configuration, for the backend and the gateway together.
- After the end the transition code admits nothing and can be removed in a later change.

## Alternatives considered

- **A `v2` with 12 months in parallel:** a second major version for two routes' scopes; the owner
  chose a 90-day configurable transition instead.
- **Keeping the routes open to any scope:** leaves catalogue data readable under unrelated scopes;
  rejected by the threat model.
- **Narrowing at once:** breaks approved clients without notice; rejected.
