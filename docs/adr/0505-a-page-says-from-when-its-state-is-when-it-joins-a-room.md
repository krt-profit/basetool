# ADR-0505 — A page says from when its state is when it joins a live-sync room

- **Status:** Accepted
- **Date:** 2026-12-27
- **Deciders:** Repository owner (@greluc)
- **Related:** spec REQ-FE-015, REQ-FE-010 ([`frontend-ajax-mutations.md`](../specs/frontend-ajax-mutations.md)) · amends [ADR-0094](0094-tool-wide-topic-room-live-sync-relay.md) and [ADR-0031](0031-live-mission-sync-over-presence-websocket.md)

## Context

A page shows the state its server read and hears changes from the moment the relay joins it to a
room. In CI half a second passed between the two, in the worst of 553 joins one and a half. A change
in that time was announced to the others only: the page kept the old state and said nothing until the
next change or a reload. Every browser behaves like this. No wrong data was stored, because a write on
the old state ends in a 409. ADR-0031 and ADR-0094 accept that a dropped frame is recovered by the
reconnect resync, and neither saw that a first join has none.

## Decision

1. **Every state a page shows has a mark.** A filter takes it before the security chain, so before
   the request's first backend read. A page carries it in its head, a background answer in the
   header `X-Live-Sync-Mark`, and `krtFetch.swap` writes it onto the container it fills.
2. **A mark is `<instance>.<ticks>`:** a random identifier drawn at the frontend's start, and
   microseconds of its monotonic clock, counted from a random number. Setting the wall clock changes
   nothing, and a mark does not tell how long the frontend has been running.
3. **The relay remembers when it last told each room of a change,** also a room nobody is in. It
   holds at most 10,000 rooms and looks back 15 minutes. A page joins within seconds, so only restored
   pages are older, and the window limits what invented marks can find out. When rooms are dropped for
   lack of space, the memory looks back only to the youngest change it dropped.
4. **A part says from when it is by itself.** A container filled later, and a room joined with it hours
   after the page was opened, name the mark of the answer it shows.
5. **A page's first `subscribe` of a room says that it is the first (`first`) and names the oldest
   mark among the listeners of the room, and `subscribed` answers `missed`.** If so the page does what
   it does after a reconnect: it reads its sections again, collected and spread, and never over unsaved
   input.
6. **On doubt the answer is `missed`:** no mark, one of another instance, one older than the memory
   reaches, one from the future, one from before the relay last subscribed to the changes of the other
   replicas, or a room that was dropped for lack of space. A page also takes an answer without `missed`
   for one. A read too many is harmless, a change too few is not.
7. **Joining and announcing exclude each other per room.** A change is either in the answer or
   relayed, never both and never neither.
8. **The comparison comes after the access check.** `denied` says nothing about the room.
9. **`subscribed` and `changed` carry the relay's mark,** so a listener that joins a room its page
   holds already is compared on the page, without another frame.
10. **A read never leads to another join of the same room.** A receiver that is sent to the room it
    holds stays in it. So a page whose reads fail reads once per announced change, not in a circle.

## Consequences

- An ordinary page open costs no request more. A page of a restarted instance reads its sections once
  more.
- With more than one frontend replica, a page rendered by one and joined at another cannot be
  compared and reads once more. Production runs one replica. A second one should pin a member's
  requests to a replica, or bear one read per such page.
- A member who may join a room can find out, by asking with invented marks, when it was last told of a
  change within the past 15 minutes. An open page shows them the same.
- A client that announces changes in invented rooms can push others out of the memory. The limits per
  socket and room bound it, and the effect is one read more per page open.
- A change that a room's limit drops is noted, though nobody is told of it. One that its socket's
  limit drops is not: the room may be invented, and one socket could push all others out of the memory.
- A replica that lost its connection to the others' changes forgets its memory once it is subscribed
  again. A page that joins while the connection is down can still be told that it missed nothing.
- A page's own change does not come back to it, so the page has no mark of it. A part from before that
  change that joins a room its page holds already is therefore not told to read again. The page draws
  its parts anew after its own changes itself.
- Every reconnect still reads everything again. The marks would allow to save that; it is not done.
- Delivery stays best effort: a frame lost between two replicas is lost for the pages that were
  joined.
- `basetool_livesync_first_join_total` shows how often a first join missed a change.

## Alternatives considered

- **Read every section again after each first join.** It closes the gap with one more read per section
  and page open, for a case that is rare.
- **Join first and read afterwards.** Pages are rendered by the server, so the state is there before
  the socket is.
- **A counter of changes per room in Redis.** It would compare across replicas, but it needs a round
  trip before every page, and a lost Redis would turn into a wrong answer.
