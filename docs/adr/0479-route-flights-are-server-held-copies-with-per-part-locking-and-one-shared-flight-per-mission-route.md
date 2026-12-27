# ADR-0479 — Route flights are server-held copies with per-part locking and one shared flight per mission route

- **Status:** Accepted
- **Date:** 2026-12-21
- **Deciders:** Repository owner (@greluc)
- **Related:** spec [`trade-routes.md`](../specs/trade-routes.md) (REQ-TRADE-133…164) ·
  [ADR-0473](0473-route-computations-are-redis-held-jobs-with-a-shared-result-cache.md) ·
  [ADR-0477](0477-unit-and-mission-routes-are-independent-copies-with-a-binding-mission-plan.md) ·
  [`backend-concurrency.md`](../agents/backend-concurrency.md) · #3475 · #3461 · #3490 · #3476

## Context

A member flies a planned route in the game while the route tool runs on a phone or a second
screen. On the way they tick what they bought and sold, step from stop to leg, mark what was sold
out and edit the rest of the route. The same member often switches device mid-run, and an exchange
client may follow the same flight. A mission route is flown by a whole fleet, several pilots on
several devices at once, and the mission's other members want to watch.

Until a route is flown, its working state lives in the browser tab (REQ-TRADE-048); saved, unit,
shared and mission routes are stored copies whose content another member may change at any time.
None of these can carry progress that every device sees, and none tolerates several devices writing
at once.

## Decision

1. **A flight is a server-held, independent copy.** "Losfliegen" copies the route of a readable
   job result, or a mission route's stored plan, into a flight row with its progress: position,
   loading-job rows with actual quantities and prices, marks and edits. The flight keeps the
   source's kind and id for the write-back offers, and a copy of the name of the member's own saved
   route only; the name of a unit or mission route is somebody else's text and is read where it
   stands. A source changed or deleted later leaves the flight's route as it is.
2. **Three parts, locked apart.** The position is a compare-and-set on the step index, and a step
   already taken answers as done; each loading-job row has its own version; the stops, plan, marks
   and edits share one route counter. Two devices collide only when they change the same part.
3. **At most one personal flight per member, the same on every channel.** Starting another asks to
   abandon the running one first. Outside missions a flight is never shared.
4. **One shared mission flight per mission route, with one convoy position.** Every fleet crew and
   mission manager ticks, marks, edits and finishes; only a manager abandons it or writes it back
   into the mission route; every reader watches it live. A convoy's marks and its remaining
   quantities are shared, so one flight carries them for all ships.
5. **Edits in flight are route jobs that name the flight as their base, applied by the server.**
   The job layer feeds the engine the flight's frozen part, cargo aboard and cash at hand; when the
   job ends, the server applies the result if the route counter and the rows it changes are
   unchanged, and otherwise ends the job as "flight changed meanwhile". The undo history since the
   last tick is held on the server.
6. **Ended flights become history.** A personal flight leaves an entry in "Meine Flüge" (90 days, at
   most 100, without stop or leg times); a mission flight leaves its entry with its mission route. A
   flight without a write for 7 days expires; a daily job ends it and deletes old entries.

## Consequences

- Progress, marks and edits follow the member across devices and channels, and a peer's change
  reaches every open view through the live-sync rooms `traderoutes:{userId}` and `mission:{id}`.
- Ticking different loading jobs, stepping and marking from several devices or crews at once all
  succeed; only a write to the same row, or an edit against a moved route, answers `409` or ends as
  "flight changed meanwhile".
- The server holds per-member state that a working state did not: one personal flight, up to 100
  history entries, and a daily cleanup. All of it goes with the account.
- A mission route with a running flight cannot be removed from its mission until the flight ends.
- The flight never books money: route profit stays outside the ledger.

## Alternatives considered

- **Progress in the browser tab's working state:** loses the flight on a change of device, and an
  exchange client could not follow it.
- **A live reference to the source instead of a copy:** a saved, unit or mission route can change
  or vanish under a running flight.
- **One version counter per flight:** a tick on the phone would make a concurrent mark or edit on
  the desktop fail, and in a mission flight every crew would collide with every other.
- **A fresh recomputation when a mission route is flown:** the crews would fly something other than
  the briefing they agreed on.
- **One flight per pilot in a mission:** sold-out marks and remaining quantities are the convoy's,
  and separate positions would split one convoy into several.
- **Shared flights outside missions (invitation or code):** no decided need, and a second way to
  reach another member's state.
- **An apply call from the device after an edit job:** a device that went offline would leave the
  result unapplied, and two devices could apply in different orders.
- **Undo on the device only:** an edit made on the desktop could not be undone from the phone.
