# ADR-0492 — Erkul is linked and never read

- **Status:** Accepted (specified, not implemented)
- **Date:** 2026-12-22
- **Deciders:** Repository owner (@greluc)
- **Related:** spec [`hangar-loadouts.md`](../specs/hangar-loadouts.md) (REQ-LOADOUT-012) ·
  replaces the proposal in
  [`ERKUL_LOADOUT_IMPORT_PLAN.md`](../archive/ERKUL_LOADOUT_IMPORT_PLAN.md) · #2820 · #4321

## Context

[erkul.games](https://www.erkul.games/) is a loadout calculator for Star Citizen. A proposal of October
2026 filled a Basetool loadout from an Erkul share link. Its research found that Erkul has no
public, documented API: the share document's address and format were read from the site's shipped
JavaScript and can change without notice.

The Basetool now gets an editor and a calculator of its own.

## Decision

1. **A loadout can carry one link to an Erkul build.** The Basetool checks that it is an `https`
   address on `erkul.games` or `www.erkul.games` and shows it as an external link.
2. **The Basetool never calls Erkul,** neither from the server nor from the browser, and stores
   nothing of a build but its address.
3. **There is no import and no origin mark.** A member enters their parts in the editor.

## Consequences

- No outbound call, no parser for a foreign undocumented format, no dependency on a third party's
  goodwill, and no new host in the content security policy.
- A member who has a build on Erkul enters it a second time.
- The link and the loadout can disagree. The Basetool cannot notice that.
- The Erkul part of #2820 is dropped.

## Alternatives considered

- **Import a share link, as proposed:** it rests on an undocumented interface that may change at any
  time, and on the matching of Erkul's slots and items to ours. An import that silently loses a
  part is worse than none.
- **No link at all:** a member who planned a build on Erkul could not reach it from the ship, and one
  field costs little.
