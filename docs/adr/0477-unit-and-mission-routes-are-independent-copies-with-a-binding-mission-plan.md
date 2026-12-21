# ADR-0477 — Unit and mission routes are independent copies, and a mission route's stored plan is binding until a manager updates it

- **Status:** Accepted
- **Date:** 2026-12-21
- **Deciders:** Repository owner (@greluc)
- **Related:** spec [`trade-routes.md`](../specs/trade-routes.md) (REQ-TRADE-093…106) ·
  [`org-unit-tenancy.md`](../specs/org-unit-tenancy.md) ·
  [`mission-templates.md`](../specs/mission-templates.md) (REQ-MISSION-035) ·
  [ADR-0474](0474-convoy-routes-share-one-stop-sequence-with-cash-per-ship.md) · #3463 · #3464

## Context

An org unit keeps routes its members fly again and again, and a mission plans cargo runs for its
ships. Both take routes from elsewhere: a member's saved route, a share, a fresh computation. A
source can be renamed, updated or deleted, its member can leave the unit, and a mission is often
visible across units. A convoy in a mission needs one timetable that every pilot reads alike, while
prices move every hour.

## Decision

1. **Unit and mission routes are independent copies.** Pulling a route in copies its request, stops
   and snapshot; nothing points back at the source. Hangar ships become their types with their
   effective values in a unit route; in a mission route the route fleet of mission units fills the
   ship list.
2. **A unit route belongs to one owning org unit**, fixed after creation and stamped like a mission
   template; it is seen down the tenancy cascade. **Every member of the unit contributes**, and
   manages their own entries while a member; officer reach and the unit's Mission Managers manage
   every entry.
3. **A mission route's stored plan is the binding briefing.** Opening it recomputes only to mark
   deviations; the plan changes only when a mission manager adopts a recomputation, changes the
   fleet or the stop times, adopts a fleet search or writes back from the planner, and each change
   notifies the fleet's crews.
4. **A mission's route order is a section of its own** with its own counter, and each mission route
   locks its label and its content apart.

## Consequences

- A copy never breaks when its source is deleted or its member leaves, and a mission visible across
  units never reaches into a member's private list.
- A stored plan grows stale as prices move; the deviation markers say how stale, and a manager
  decides when to adopt.
- A unit list can fill with routes of members who left; the contributor is shown, and officers and
  Mission Managers clean up.
- Opening a unit or mission route writes nothing, so readers never race each other.

## Alternatives considered

- **A live reference to the source:** breaks when the source is deleted, when its member leaves, or
  when the mission is visible to members who may not read the source.
- **Re-planning a mission route on every open:** each pilot would see a different timetable as
  prices move; a convoy needs one.
- **Only officers and Mission Managers write unit routes,** as for mission templates: a template
  shapes a mission, while a unit route is a member's finding worth keeping, and its contributor stays
  visible.
- **An organisation-wide unit route:** a share already reaches every member.
