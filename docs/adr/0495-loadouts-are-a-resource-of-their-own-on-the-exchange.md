# ADR-0495 — Loadouts are a resource of their own on the exchange

- **Status:** Accepted (specified, not implemented)
- **Date:** 2026-12-22
- **Deciders:** Repository owner (@greluc)
- **Related:** spec [`loadouts-exchange.md`](../specs/loadouts-exchange.md) (`REQ-LXCH-*`) ·
  [`hangar-loadouts.md`](../specs/hangar-loadouts.md) ·
  [`external-exchange.md`](../specs/external-exchange.md) (REQ-XCH-017, REQ-XCH-060) ·
  [ADR-0475](0475-trade-routes-on-the-exchange.md) ·
  [ADR-0494](0494-shared-loadouts-are-live-and-one-module-owns-every-share-code.md) · #4332 · #4336 ·
  #4316

## Context

Connected applications will read and write the loadouts of hangar ships. Two precedents point another way:

- **Loaners** came to the exchange under the scopes of the hangar, without a new one (REQ-XCH-060).
- **Trade routes** leave creating and ending shares to the web (REQ-TXCH-001).

A loadout says more than a ship does: how each part was obtained, pledges included, and private notes.
Clients that hold `exchange.hangar.*` were approved, and consented to, before loadouts existed. A ship's
`upsert` writes the ship as sent.

## Decision

1. **Loadouts are a resource of their own,** with a feed, a resolved view and change sets. They are not a
   field of the ship.
2. **Four scopes of their own:** `exchange.loadouts.read`, `.write`, `.notes` and `.share`. The scopes of
   the hangar give nothing of them.
3. **A client may share a loadout,** end the share, open a code and take a loadout over. Undoing the
   client's writes ends the shares it made.
4. **A change set names only the slots it changes,** and one refused slot refuses its op.
5. **A client gets no computed values** and computes by p4kx's contract.
6. **A trade route reveals no loadout** to a client without `.read`: a new route counts with the default
   loadout, a stored one that a loadout counts in is refused as a whole.

## Consequences

- An approved hangar client sees nothing new until it is approved again and the member consents.
- The registry, the realm and the consent screen carry four more scopes.
- A client with `.share` can make a loadout readable for every member who gets the code. A consent line of
  its own, the audit, the undo and the sharing ban answer that.
- A note a client overwrites is lost: the journal must not hold its text.
- The refusal of a stored route tells the client that a loadout counts in it.

## Alternatives considered

- **A field of the ship:** every slot change would send the whole ship again, and an older client that does
  not know the field could delete the loadouts with an `upsert`.
- **The scopes of the hangar, as for loaners:** approved clients would read acquisitions and notes that
  nobody consented to.
- **Sharing in the web only, as for routes:** a member who builds a loadout in an application would have to
  change to the Basetool to pass it on. A route is a copy made in the web; a loadout is the client's own
  subject.
- **Sending the full slot list with each write:** two applications would overwrite each other's slots, and
  stale entries would block every write.
- **Removing the loadout's values from a stored route:** the times and cargo would still show them.
