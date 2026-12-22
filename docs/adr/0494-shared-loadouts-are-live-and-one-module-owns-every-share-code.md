# ADR-0494 — Shared loadouts are live and one module owns every share code

- **Status:** Accepted (specified, not implemented) · amends
  [ADR-0476](0476-shared-routes-are-frozen-copies-behind-a-member-only-share-code.md)
- **Date:** 2026-12-22
- **Deciders:** Repository owner (@greluc)
- **Related:** spec [`hangar-loadouts.md`](../specs/hangar-loadouts.md) (REQ-LOADOUT-037 to
  REQ-LOADOUT-043) · [`trade-routes.md`](../specs/trade-routes.md) (REQ-TRADE-087 to REQ-TRADE-092) ·
  [ADR-0490](0490-the-loadout-module-owns-the-loadouts-of-hangar-ships.md) · ADR-0159 · #4327 · #4336 ·
  #4316

## Context

ADR-0476 lets a member share a route as a frozen copy behind a code. Members want to pass loadouts on in
the same way. A loadout is worked on over time, and its owner expects a link given once to show the
current state. A shared text, here the loadout's name, needs moderation, which routes did not have.

`loadout` and `traderoute` both need codes, their lookup, the budget and the masking, and `traderoute`
depends on `loadout`. Neither module is built yet.

## Decision

1. **A shared loadout is a live view, not a copy.** It shows the current state until it ends. It leaves
   out qualities, acquisition, notes, the Erkul link and the owner. A recipient who wants to keep it
   takes a copy onto an own ship.
2. **A shared route stays a frozen copy,** as ADR-0476 decided.
3. **A module `sharing` (rank 4) owns every share code:** the code, its lookup and budget, its masking
   and the sharing ban. It knows a target by kind and id only. `loadout` and `traderoute` depend on it
   and implement its interface for resolving a target and for ending a member's shares.
4. **One code space.** A code is unique across both kinds, and every field for a code opens either.
5. **An admin can ban a member from sharing.** The ban covers both kinds and ends the running shares.

## Consequences

- A share breaks when its loadout goes, and a harmless loadout can be renamed after it was shared. The
  first is accepted; for the second, a report keeps the name it was made for, and an admin can end the
  share or ban the member.
- An owner can forget a live share. The editor therefore always shows it.
- The route tool gets the ban as well, though its shares carry only a name.
- A ban goes with the account. A member who is deleted and joins again starts without one.

## Alternatives considered

- **A frozen copy, as for routes:** the recipient would see an outdated loadout, and every change would
  need a new code.
- **Named recipients or a public list:** the first needs a member search and a list to maintain, the
  second publishes free text to everyone.
- **Codes in each module:** two code spaces, two budgets and two masks, and a field for a code would have
  to ask both.
- **Codes in `loadout`, used by `traderoute`:** the route tool would depend on loadouts for something that
  has nothing to do with them.
