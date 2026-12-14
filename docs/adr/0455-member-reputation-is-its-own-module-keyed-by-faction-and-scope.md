# ADR-0455 — Member reputation is its own module, keyed by faction and scope

- **Status:** Accepted
- **Date:** 2026-12-14
- **Deciders:** Repository owner (@greluc), by merging the change that brings it
- **Related:** [ADR-0452](0452-the-p4k-import-keeps-the-reputation-records-and-reads-the-contracts-in-part.md)
  (the reputation records of the P4K import) ·
  [ADR-0231](0231-the-backend-becomes-a-modular-monolith-one-package-per-domain.md) (one package
  per domain) · [ADR-0430](0430-the-audit-event-types-are-one-enum-per-audited-area-behind-a-sealed-interface.md)
  (one event-type enum per audited area) · spec [`member-reputation.md`](../specs/member-reputation.md)
  (`REQ-REP-001`…`REQ-REP-005`) · issues #3601, #3096

## Context

Members are to record their standing with the game's factions, as they record their ships and
their personal inventory (#3601). The P4K import keeps the game's reputation records: the factions'
reputations, the scopes a faction is ranked in, each scope's ladder of standings, and the contexts
that name a faction's scopes (ADR-0452). Those rows belong to the catalogue and stay internal to
it.

A faction's ladders are not one list. The context names some scopes, the faction's contracts grant
others, and many records are unnamed placeholders the game never shows. A standing a member picked
must also outlive a patch that hides its scope, because the next patch may show it again.

## Decision

1. **A `reputation` module owns the members' standings.** It holds the table, the member's and the
   admin's endpoints, the audit calls, the export section, the account-merge participant and the
   gauge. It sits on rank 7 beside the hangar and the blueprints and offers no `api` package yet.
2. **The catalogue answers with ready ladders.** `catalogue.api.ReputationLadders` returns the
   factions a member may rank, each with its shown scopes and their standings, lowest first. A
   faction's scopes are its context's scopes followed by the ones its contracts grant. A scope is
   shown only when it, and every standing of its ladder, is named and listed; a faction only when
   it is named, listed and keeps a scope. The `reputation` module never reads a catalogue entity.
3. **One row per member, faction and scope.** `member_reputation` keeps the chosen standing as a
   catalogue row id, unique per member, faction and scope, with its own version. Each scope is
   written alone, so a member's edits of two scopes never conflict. The first write of a scope
   carries no version; a write over a stored standing must echo its version, and a write that names
   a version where nothing is stored is a conflict.
4. **A standing outside the shown ladders is kept, not shown.** When a patch hides a scope or a
   faction, its standings stay stored and come back with it; the member's view leaves them out, and
   clearing one still works. The foreign keys cascade on the catalogue rows, which the import
   retires by a stamp and does not delete.
5. **The standings are their own audit area.** `AuditDomain.REPUTATION` with
   `ReputationAuditEventType` records every set and clear, with the member as target and the
   catalogue row ids in the details. The area is exempt from `AuditDomainSilenceAnomaly`, since
   members record a standing when they choose to.

## Consequences

- The ladder rules live in one catalogue service; a change to them moves every surface that lists
  a ladder at once.
- A patch that renames a standing changes the label of every stored standing, because only the id
  is stored.
- The org-unit view, the Kartell-wide sharing and the patch-change reset of #3601 build on this
  table and this module.
- An admin edits a member's standings through the same service as the member; the audit row's
  actor tells the two apart.

## Alternatives considered

- **Standings in the hangar module.** Rejected: the hangar is about ships, and its audit area,
  live-sync rooms and wipe rules would carry a second subject.
- **One row per member and faction with a scope map.** Rejected: two scopes of one faction would
  share a version, so editing one would conflict with editing the other.
- **Show every scope of the catalogue.** Rejected: most records are unnamed placeholders, and a
  ladder with an unnamed standing cannot be picked from.
