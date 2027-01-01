# Trade routes

The Basetool's route tool for a client: the best trade routes for a ship list, computed on the
current UEX prices exactly as the web page computes them. Every route lies below
`/exchange/v1/trade-routes` and needs scope `exchange.traderoutes.plan`. While the route tool is
switched off, in the web as well, they all answer `404 TRADE_ROUTES_DISABLED`: hide the area and
keep syncing every other one ([errors](../errors.md)).

A client sends ids and choices, never a route. The Basetool computes and a client shows, edits or
saves what it computed.

## Retention

| Route | Retention class | What a client may do with it |
| --- | --- | --- |
| `GET /exchange/v1/trade-routes/catalog` | shared catalogue data | persist it, and revalidate it with its `ETag` |
| `GET /exchange/v1/trade-routes/settings` | the member's own data | persist it |
| the answers of the job routes | the member's own data | persist them; prices age, so show their age |

The retention class is a condition of the approval ([becoming a client](../onboarding.md)).

## References and places

A request names a terminal, star system, commodity, category, ship type or quantum drive by
**exactly one** of its ids: `{"bt": "…"}`, the Basetool id, or `{"uexId": 89}`, the UEX id. Both
stand in the catalogue. A name is never resolved: a reference with only a name is
`400 SCHEMA_INVALID`. An id that names nothing is `400 TRADE_ROUTE_UNKNOWN_REFERENCE`, with the
JSON Pointer of the first one in `errors[0].pointer`. A jump connection is named by its two star
systems, a hangar ship by its [exchange id](ships.md).

A place in an answer is a [`trade-place`](../schemas/): the leaves of a
[location](../formats.md) plus `starmapName`, the English name of the starmap object it is linked
to, or `null`.

## Catalogue

`GET /exchange/v1/trade-routes/catalog` — everything a request form offers, in one document: the
commodity terminals with their places, loading modes and largest box, the star systems and jump
connections, the commodities with their categories, the ship types that can fly a route and the
quantum drives. It holds no price, stock or rating.

The `ETag` covers the whole document. Send it back as `If-None-Match`; `304` means nothing changed.
`dataVersion` alone does not tell that: a name or a ship's hold can change under the same version.
The document changes about once an hour with the version of the prices, so read the catalogue when
the member opens the form, not on a timer.

- `monitored`, `refuelling` and `armistice` are `null` or `false` when the Basetool does not know
  better; a filter on them never lets an unknown one pass as a yes.
- `largestShipSize` of a jump connection is `null` when unknown.
- `defaultDriveBt` of a ship type is `null` when the Basetool knows no drive for it. Such a ship
  needs a `quantumDrive` in the request before a route has a duration.

## The member's times

`GET /exchange/v1/trade-routes/settings` — the minutes a stop costs beside loading, per kind of
place, and the minutes every further ship of a convoy adds. It answers the defaults where the
member set none. Every computation uses these values unless its request carries
[`stopTimes`](#searching). A client cannot change them; the member does that in the Basetool.

```json
{
  "version": 3,
  "stopOverheads": { "spaceStation": 10, "city": 20, "outpost": 10, "other": 10 },
  "convoySurcharges": { "spaceStation": 2, "city": 2, "outpost": 2, "other": 2 }
}
```

## Route jobs

Every computation is a **job**. A start answers `202` with the job and its `Location`; poll it,
and stop it when the member has seen enough.

- **A start is not a write.** It takes no `Idempotency-Key` and costs no unit of the daily write
  quota. Repeating one after a lost answer is safe: an identical request joins the running job or
  gets the finished one, under a job id of its own.
- **Daily cap.** A client starts at most 300 jobs per member and UTC day, counted on every start,
  whatever it answers. Beyond it: `429 TRADE_ROUTE_DAILY_CAP`, `Retry-After` until the next UTC
  midnight. Never start a job on a timer.
- **Per-minute budget.** The member's jobs of the web and of every client share one budget;
  beyond it: `429 TRADE_ROUTE_BUDGET_EXCEEDED` with `Retry-After`.
- **One search at a time.** A client's new search discards its own older one, which ends
  `DISCARDED`. Searches of the web and of other clients go on.
- **Busy.** All connected applications share one search slot:
  `503 TRADE_ROUTE_SEARCH_BUSY` asks for another try after `Retry-After`. A search over many stops
  may answer `503 TRADE_ROUTE_LONG_SLOT_FULL` as well.
- **A job belongs to its member and client.** To anyone else it does not exist.

### Searching

`POST /exchange/v1/trade-routes/jobs/search` — only `ships` is required. Everything left out has
the value of a fresh form in the Basetool, never of the member's last one.

```json
{
  "ships": [
    { "shipType": { "uexId": 18 }, "count": 2, "startingCapital": 500000 }
  ],
  "maxStops": 5,
  "startTerminal": { "uexId": 89 },
  "objective": "MAX_PROFIT",
  "timeLimitMinutes": 90,
  "offers": { "probablyAvailableOnly": true, "maxDanger": 3.5 }
}
```

- `ships` stands for at most ten ships. An entry names a `shipType` with a `count`, or one
  `hangarShip` of the member. A hangar ship also needs scope `exchange.hangar.read`, otherwise
  `403 SCOPE_MISSING`.
- With scope `exchange.loadouts.read` a hangar ship counts with the loadout its `loadout` names: the
  `ACTIVE` one, also when `loadout` is left out, the `DEFAULT` one or a `STORED` one by its
  `loadoutId`. **Without that scope** it always counts with its default loadout, whether the ship has
  another or not, and naming one is `403 SCOPE_MISSING`. `defaultLoadouts` in the job is `true` when
  every hangar ship counts with its default loadout, also by choice.
- A stored loadout the ship no longer has, an unknown one and one of another member count alike: the
  ship flies its active loadout, and the job says so ([the result](#the-result)). One of another ship
  of the member is `400 TRADE_ROUTE_UNKNOWN_REFERENCE` at `/ships/0/loadout/loadoutId`.
- `stopTimes` computes this route with other minutes than the member's own, 0 to 120 per kind of
  place. It replaces **all** of the member's own: what it leaves out has the Basetool's default, so
  start from the [member's times](#the-members-times) to change a single one. It is stored with a
  flight, never with a saved route.
- `safetyMarginPercent`, 0 to 25, plans every purchase that much dearer and every sale that much
  cheaper than expected. Routes are chosen and ranked by these cautious prices. Left out, it is 5.
  Send 0 to rank by the expected prices.
- `maxStops` is 2 up to the search limit, 10 by default; above it a search is
  `400 TRADE_ROUTE_N_ABOVE_SEARCH_LIMIT`, while [optimising](trade-route-editing.md#optimising)
  lowers it. Above 100 it is `400 SCHEMA_INVALID`.
- `objective` is `MAX_PROFIT`, with an optional `timeLimitMinutes`, `PROFIT_PER_HOUR`, or
  `FASTEST`, which needs `minimumProfit`. Left out, it is profit per hour, or maximum profit while
  a ship has no known quantum drive.
- A `roundTrip` returns to its first stop and takes no `endTerminal`.
- Start, end and forced terminals that cannot all reach each other are
  `400 TRADE_ROUTE_SYSTEM_UNREACHABLE`; `starSystems` names the systems out of reach.

### Opening a saved or a shared route

`POST /exchange/v1/trade-routes/jobs/open-saved` with `savedRouteId` opens one of the member's
[saved routes](saved-trade-routes.md); it also needs scope `exchange.traderoutes.read`.
`POST /exchange/v1/trade-routes/jobs/open-shared` with `code` opens a route another member shared by
its code, typed as the member has it: case, hyphens and spaces do not count.

Both start a job of kind `REPLAN`: the stops stay, the cargo is planned on today's data.
`result.deviations` compares the stored route with it: the figures before and now, and every stop,
trade and ship that is no longer as planned; a trade compares its expected and its last reported
price, each with its own of before. With `computable: false` the stops make no route any
more; the route in the result is then the stored one with its old figures, `refusal` holds the code
that says why, and `unknownReferenceBt` the id that names nothing any more, if that is the reason.

- `ships`, in the form of a search, computes the route with other ships. It changes no stop.
- Opening a saved route moves its `lastOpenedAt` and, once the job completes, replaces its
  snapshot by today's. With `ships` the snapshot stays. Opening a shared route stores nothing: to
  keep it, [save](saved-trade-routes.md#writing) the job's route.
- An unknown or foreign saved route is `404 TRADE_ROUTE_NOT_FOUND`, a code that is unknown, revoked
  or no trade route's `404 TRADE_ROUTE_SHARE_NOT_FOUND`.
- A saved route that flies a hangar ship needs scope `exchange.hangar.read` too, and one in which a
  stored loadout of the member counts also `exchange.loadouts.read`; otherwise it is
  `403 SCOPE_MISSING`. That holds when `ships` replaces its ships as well, since the job shows the
  stored figures beside the new ones. A refused opening leaves no job and the route as it was. What
  is computed from such a route stays under the same scopes, whatever ships a later step names.
- `result.deviations.ships` marks a chosen loadout that is gone (`CHOSEN_LOADOUT_GONE`) and a loadout
  that changes the drive (`LOADOUT_CHANGED`). The latter can name the same drive before and now: then
  only the values it was crafted with differ. A deleted loadout that an undo brings back has a new id,
  so a route that named it still counts it as gone.
- When the saved route is replaced while it is opened: `409 VERSION_CONFLICT`, with no
  job. Send the opening again.
- The ships of a shared route are its owner's: they keep the hold, drive and box sizes they were
  shared with, and `frozenShipValues` in the job is `true` ([the result](#the-result)).
- Every use of a code costs one of the member's code lookups, which the web shares. Once they are
  used up: `429 RATE_LIMITED` with `Retry-After`. A share code opens the route for anyone who has it:
  never log it and never put it into a URL.

### Polling and stopping

`GET /exchange/v1/trade-routes/jobs/{id}` — while `status` is `QUEUED` or `RUNNING` the answer
carries `Retry-After: 2`, and `result` the best route found so far, or `null`. Polls count against
the [requests per minute](../sync-guide.md#rate-limits-quota-and-back-off) only. `ahead` tells how
many computations run or wait before a waiting job, `improvements` how many better results a running
one found so far.

`POST /exchange/v1/trade-routes/jobs/{id}/stop` — no body. A stopped search keeps the best route
it found. Stopping an ended job answers it as it stands.

| `status` | Meaning |
| --- | --- |
| `QUEUED`, `RUNNING` | poll again |
| `COMPLETED` | done |
| `DEADLINE` | the time ran out; the result is the best found, a better one may exist |
| `STOPPED` | the member stopped it; the result is the best found |
| `FLIGHT_CHANGED` | an edit in flight found the [flight](trade-route-flight.md) changed; nothing was applied, start it again |
| `DISCARDED` | a newer search of this client replaced it |
| `ABORTED` | the Basetool gave it up; start it again |

A job is readable for 30 minutes after it ended. After that, and for an unknown or foreign id:
`404 TRADE_ROUTE_JOB_EXPIRED`; start it again. Reading or stopping a job whose ship list holds a
hangar ship needs scope `exchange.hangar.read`, and one that names a stored loadout or counts with
one also `exchange.loadouts.read`, otherwise `403 SCOPE_MISSING`. The refusal is the same whether the
ship still has the named loadout or not.

### The result

`request` shows what the job computes, every reference by `bt`; sent again, it starts the same
job. The exception is `frozenShipValues: true`: a ship then counts with the values it was shared
with, and `request` names only its type and, where known, the drive it flies with: the one chosen for
it, otherwise the one it was shared with. Sent again, that request would be computed with the type's
own values, so go on with an [edit step](trade-route-editing.md) that names the job as its `base` and
sends no `request`; it keeps the values.

`ships[].loadout` tells what a stored loadout means for a hangar ship, and is absent when the ship
counts with its default one. `loadoutId` names the loadout that counts. `chosenGone` says that the
ship does not have the chosen one, so its active one counts; without an active one `loadoutId` is
absent and the default one counts. `craftedDrive` says that the quantum drive counts with the values
it was crafted with. `standIns` lists the slots the route depends on where the factory part counts,
with the `reason` (`PART_RETIRED`, `PART_DOES_NOT_FIT`, `EMPTY_DRIVE_SLOT`). A saved route and a
flight carry the same marks.

`result.routes` holds the best route at index 0 and, for a search, up to four alternatives.
If every ordinary route relies on unconfirmed demand, the last slot may compare a route with
quantities for every sale. This comparison can displace an ordinary alternative.
`routes` is empty when nothing fits; `refusal` then holds the code that says why, or `null` when the
filters simply leave no trade.

- `result.dataAt` tells when the prices were last synced. Show it beside the route. It is absent when
  nobody knows.
- Money is an integer of whole aUEC, a time whole seconds, a distance whole metres.
- `profit`, `revenue`, `profitPerHour` and `price` are the expected figures. `cautious` and
  `cautiousPrice` hold the same with the safety margin of the request. Routes, candidates and
  ordinary alternatives are ranked by the cautious ones. A lower rank can show higher expected profit.
  Show both; with a margin of 0 they are equal. A cautious profit can be negative.
- An expected price is the average of the reports since the last patch, or the last reported price
  while there is no average. `lastPrice` is the one last reported when the route was computed.
- `capital` is the money the ships need at the start. It is planned at the cautious prices, so it
  can exceed `revenue` minus `profit`. Each ship needs enough whole aUEC to cover its peak outlay.
  The convoy total adds up the individually rounded-up amounts.
- `stops[].trades[].priceRange` tells between which prices the offer moved since the last patch, at
  most 30 days back: `MOVED` with `low` and `high`, `UNMOVED` when several reports named one price,
  `UNKNOWN` with too few reports. After a patch most are `UNKNOWN` for some weeks. It is a hint,
  read anew with every answer; no figure is computed from it. `beforePatch` marks an offer nobody is
  known to have reported since the patch. `priceRange` is `null` when the terminal no longer lists
  the commodity.
- `duration.seconds` is `null` when the duration is unknown; `estimated` marks one that rests on an
  estimate. `reasons` holds the codes for either: `ORBIT_DISTANCE`, `SURROUNDING_POSITION`,
  `BODY_CENTRE`, `SURFACE_ARC`, `NO_DISTANCE`, `NO_PATH`, `NO_TUNNEL`, `DEFAULT_LOADING_VALUES`,
  `MISSING_BOX_SIZES`, and for a ship `SUBSTITUTE_VALUES`, `STALE_LOADOUT_ENTRY`,
  `EMPTY_LOADOUT_SLOT` and `FACTORY_DRIVE_ASSUMED` (its quantum drive) and `CARGO_GRID_CAPACITY`
  (its hold). With `FACTORY_DRIVE_ASSUMED` the ship counts with the drive its type leaves the factory
  with.
- `stops[].trades` tells what is bought and sold there; `lots` is the cargo plan, each lot from one
  stop to another. `scuPerShip` follows the order of the job's `ships`.
- `stops[].loadingModes` tells how the ships load and unload there. `autoLoadFee` is what the
  terminal asks for automatic loading; it is **not** part of the profit, so show it beside it.
- `offeredScu` gives stock at purchase and forecast demand at sale, subject to the member's
  quantity marks. A sale with `null` has unknown demand. Show the planned quantity at risk.
  Inventory at the destination cannot establish how much more it will take.
- `priceAge` is `FRESH`, `STALE` or `EXPIRED`. Show the age beside the figures: prices are reported
  by players, and a route is a proposal, not a promise.
- `danger`, `bugs` and `availability` are what members report, as aggregates. `null` is too few
  reports or none ([stop ratings](stop-ratings.md)), also in a route saved while there were enough.
- `legs[].detour` names the connections that are closed to the request on the direct way, and what
  the way around costs.
- `runsCovered` counts runs covered by known stock and demand. Flag any sales with unknown demand
  separately, even when this count exceeds `plannedRuns`.

New values join these codes over time. Read one you do not know as `UNKNOWN`
([versioning](../versioning.md)).
