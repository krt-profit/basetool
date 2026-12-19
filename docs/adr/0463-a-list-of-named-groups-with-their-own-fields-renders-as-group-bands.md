# ADR-0463 — A list of named groups with their own fields renders as group bands

- **Status:** Accepted
- **Date:** 2026-12-19
- **Deciders:** @greluc
- **Related:** spec [`member-reputation.md`](../specs/member-reputation.md) (REQ-REP-006,
  REQ-REP-007) · spec [`ui-design-system.md`](../specs/ui-design-system.md) (REQ-UI-027) ·
  design system `krt-profit/design-system` (Group bands)

## Context

„Mein Ruf“ listed one table row per scope of a faction: 67 rows for the 31 factions of the game
data. The faction's name stood on every one of its rows, so the eye could not tell where one
faction ended and which scopes it had. The tab „Org-Einheit“ repeated faction and scope on every
row of a held standing. REQ-UI-027 rule 6 makes every list a table.

A prototype with the 31 factions and 67 scopes of the live game data measured three layouts
against the table (list height, empty state for every scope):

| Width | Table | Group row per faction | Tile grid | Group bands |
| --- | --- | --- | --- | --- |
| 1600 px | 4641 px | 6284 px | 2987 px | 3450 px |
| 375 px | 11033 px | 11584 px | 9253 px | 7812 px |

## Decision

1. **A list whose items fall into named groups, each with a small set of its own fields or values,
   renders one tile per group** (group bands) instead of a table: the group's name once in the
   head, its fields side by side in the body, one band under the other.
2. **The pattern belongs to the design system:** `.group-bands` > `section.group-band` with
   `.group-band__head` (`h2.group-band__name`, an optional progress chip) and `.group-band__body`;
   `.band-block` for one field (label, meta, control); `ul.band-lines` > `li.band-line` for
   read-only values; `.step-meter` for a value's place on a fixed ladder; and
   `select.select--placeholder` for an empty option that means „no value yet“.
3. **„Mein Ruf“ and the admin's member tab „Ruf“:** one band per faction. The head carries the
   progress „x / y erfasst“ over all the faction's scopes, whatever the search and the segment
   show. One field per scope: the picker, the date of the last update (the full time stamp in its
   title) and, for a recorded standing, the step meter.
4. **„Org-Einheit“:** one band per faction, one block per scope, one line per held standing,
   highest first, with the count, the step meter and the holder chips.
5. **The page-head count counts the factions shown**; the segment counts of „Mein Ruf“ keep
   counting scopes.

## Consequences

- REQ-UI-027 rule 6 names group bands as the form of such a list.
- The tables' column heads go. Every picker keeps an accessible name with faction and scope; the
  step meter reads „Stufe x von y“.
- The step meter is a kernel fragment (`components :: stepMeter`) any page can use.

## Alternatives considered

- **A group row per faction above its scope rows** — rejected: taller than the table on every
  width, and a phone still stacks each scope as a row.
- **A grid of faction tiles** — rejected: factions hold one to four scopes, so the tiles of a row
  differ in height and leave gaps (1120 px of empty tile area at 1169 px).
- **Keep the table and drop the repeated name** — rejected: a blank first cell reads as a missing
  value, and a phone's stacked rows lose the faction altogether.
