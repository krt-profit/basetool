# ADR-0478 — Stop ratings are anonymous per-visit reports, one member one vote, decayed by half-life, organisation-wide

- **Status:** Accepted (amended twice on 2026-12-26)
- **Date:** 2026-12-21
- **Deciders:** Repository owner (@greluc)
- **Related:** spec [`trade-routes.md`](../specs/trade-routes.md) (REQ-TRADE-115…132) ·
  [`patch-change.md`](../specs/patch-change.md) (REQ-PATCH-003) · #3465 · #3458 · #3467 · #3474

## Context

UEX tells a trader prices and stock bands, not whether a place is camped by pirates, whether a
kiosk is broken, or whether the shown stock was really there. Members learn that on every visit.
The route tool should collect it, show it at every stop and let a route request avoid the worst.

Such observations age: a station is camped for a week and then quiet, a kiosk is fixed in a
hotfix, a terminal's stock refills. They are also sparse: about 2,600 price rows, most of them
visited rarely. And they are open to abuse: one member who reports often, or holds a grudge,
should not decide what everyone sees, and a member who reports a dangerous place should not be
exposed to the people it was dangerous because of.

## Decision

1. **A rating is a per-visit report, not one current opinion per member.** A report holds object,
   scale, value, member, time and origin, no route context and no free text. A member reports as
   often as they visit; a second report on the same UTC day replaces the first.
2. **Three scales on three objects.** Danger rates a place, the starmap object of a terminal's
   station, city, outpost or POI; bugs a commodity terminal; availability one commodity at one
   terminal on one side. A terminal whose place is not linked to the starmap has no danger rating
   until an admin links it.
3. **Decay by half-life instead of fixed windows.** A report weighs `0.5^(age / half-life)`
   (danger 14, bugs 30, availability 7 days) and ends after four half-lives, when a daily job
   deletes it.
4. **A patch change ends bug and availability reports, not danger.** A patch rebuilds kiosks and
   restocks terminals, so reports from before its live time describe a game that no longer exists.
   Danger comes from players and places, which a patch does not reset; it only decays.
5. **One member, one vote.** A member's value is the decay-weighted mean of their counting reports,
   weighed with their newest report's weight; the aggregate is the weighted mean over members. A
   minimum member count (danger 3, bugs 3, availability 2) gates the request thresholds; below it
   the aggregate is shown and marked.
6. **One organisation-wide pool, anonymous to everyone.** No unit view; members, officers and admins
   see only aggregates. The member id is kept for the weighting and the member's own list, which
   they read and delete from; the reports go with the account. Single reports are not audited,
   because an audit row names its actor; the admin reset of one object on one scale and the daily
   cleanup are.
7. **Aggregates belong to the data version.** They are built hourly with the route snapshot, so
   routes, the rating page and the result cache agree, and no rating scope enters the cache key.

## Consequences

- A member's influence is bounded however often they report: frequent reports only keep their one
  vote fresh. A budget of 60 reports an hour, shared by the web and the exchange, and the exchange
  write quota bound the load.
- Sparse objects show no value until enough members reported (Amendment 1).
- Reports clean themselves up: nothing older than four half-lives, and no bug or availability report
  older than the live patch, survives the daily job.
- Danger is unknown for terminals whose place has no starmap link; the starmap link review of the
  P4K import closes those gaps.
- An abusive campaign is answered by the admin reset of the object and scale, which reveals no
  reporter; a misbehaving client's reports are found by their stored origin.

## Alternatives considered

- **One current opinion per member, edited in place:** loses the visit as the unit of evidence and
  needs a separate ageing rule for opinions nobody updates.
- **Fixed windows (last 30 days) or a reset per patch for every scale:** values jump when a window
  edge passes, and a patch says nothing about a place's danger.
- **Counting reports instead of members:** one member reporting at every visit would outweigh
  everyone else.
- **Aggregates per org unit:** splits sparse data further, and the game's danger and bugs are the
  same for every unit.
- **UEX place ids as the place key:** cover every terminal at once, but tie the place to UEX's
  naming and ids; the owner chose the starmap object, which also names the place across sources.
- **Visible or audited single reports:** would expose reporters to officers and admins and turn a
  danger report into a statement about other players.

## Amendment 1 (2026-12-26) — No aggregate below the minimum member count

Decided by @greluc on 2026-12-26. It replaces the last sentence of decision 5.

An aggregate of one or two members is close to a single report: whoever knows who visited a place
can name the reporter. The minimum member count (danger 3, bugs 3, availability 2) therefore decides
whether an aggregate exists at all, not only whether a threshold applies to it.

1. **Below the minimum no answer gives an aggregate**, to nobody, admins included. "Too few" and
   "none" are one state, because "too few" at a minimum of two states that exactly one member
   reported.
2. **The count is read with every answer, not only with the hourly build.** Stored routes keep the
   aggregates of the day they were made; a live count is what lets a deleted report or account take
   them out again. The stored copy itself stays as it is, and the data export leaves the aggregates
   out.
3. **The planner uses the same minimum.** The hourly build drops thin objects, so a threshold cannot
   be used to probe for a single report.

The price: a rating needs more members before it helps anyone, each answer with a route costs one
more grouped count over the reports of its stops, and with a minimum of two a member who reported an
availability can work out the other member's value from the aggregate and their own.

## Amendment 2 (2026-12-26) — One minimum for every scale, a higher one for the distribution

Decided by @greluc on 2026-12-26. It replaces the member counts of decision 5 and of Amendment 1.

With two members, one who reported an availability works out the other's value from the aggregate and
their own. With three, the distribution still lists the reported values side by side.

1. **An aggregate exists from three members on, on every scale.** Availability loses its lower
   minimum of two.
2. **Its distribution is shown from five members on, on every scale.** With three or four the answers
   hold the value, the number of members and the age, and `null` as the distribution. Stored copies
   follow the live count as they do for the value.
3. **Neither number can be configured lower**, because the privacy policy names both.
4. **An admin reset names the number of removed reports only when at least three members had made
   them**, in its answer and in the activity log. A smaller number would tell the admin that one or
   two members had reported. Every reset is in the log, also one that finds no report, so an entry
   without a number does not tell it either.

The price: a commodity's reliability needs one more member before anybody sees it, and a value at or
next to the end of a scale still tells what was reported, though not by whom.
