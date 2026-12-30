# The flown trade route

The trade route the member flies right now, and the flights they ended. A member flies at most one
route, on the website and in every client together: a flight started in one place goes on in any
other. All routes need scope `exchange.traderoutes.fly`. Like the whole
[trade-route family](trade-routes.md) they answer `404 TRADE_ROUTES_DISABLED` while the route tool
is switched off.

## Retention

| Route | Retention class | What a client may do with it |
| --- | --- | --- |
| `GET …/flight` and every answer that is a flight | the member's own data | keep the last answer with its `ETag`; never present it as current without asking again |
| `GET …/flight/history` | the member's own data | persist it |

The retention class is a condition of the approval ([becoming a client](../onboarding.md)).

## Reading

`GET /exchange/v1/trade-routes/flight` answers the whole route, every loading job, how each ship
stands, and what was earned. Without a flight it is `404 TRADE_ROUTE_NO_FLIGHT`.

- `step` is twice the index of the stop the convoy is at, and one more on the leg after that stop.
- `stepCounter` goes up with every step, on or back, and with nothing else. Echo it to move the
  convoy.
- `route` holds what is done as it was and the rest as planned. The index of a loading job's `stop`
  and `ship` points into `route.stops` and `ships`.
- `pricesChanged` says that newer prices wait. Nothing is planned anew by itself. `dataAt` tells when
  the prices of the plan were last synced; it is absent once newer ones wait.
- `earned` counts the ticked sales, `planned` the sales still to come, `cautiousPlanned` the same
  with the safety margin of the request, `aboardValue` what the cargo aboard cost, all in whole
  aUEC.

The answer carries a strong `ETag` over its whole content. Poll with `If-None-Match`; while nothing
changed the answer is `304` without a body. A price sync moves `dataAt` and with it the `ETag`, and
so does a new `priceRange`.

`GET /exchange/v1/trade-routes/flight/history` lists the ended flights, the last ended first. A
member keeps the last 100, for 90 days. No entry holds a time of a stop, a leg or the route.

### Flights with a hangar ship

A flight whose ship list holds a hangar ship also needs scope `exchange.hangar.read`, for the read,
for the start, for every write and as the base of an edit step, otherwise `403 SCOPE_MISSING`. Its
history entry names the ships by type, comes with `figuresWithheld: true` and `null` for the money,
and cannot be deleted through the client.

When `frozenShipValues` is `true`, a ship counts with the values it was shared with, which `request`
cannot carry.

### Flights with a stored loadout

A hangar ship may count with a loadout the member stored. Such a flight, and every write to it, needs
scope `exchange.loadouts.read` too, otherwise it is `403 SCOPE_MISSING`. Its history entry then comes
with `figuresWithheld: true` and `null` for the money, and cannot be deleted through the client.

## Writing

Every write takes an `Idempotency-Key` and one unit of the daily write quota
([idempotency keys](../sync-guide.md#idempotency-keys)).

| Route | Body | Answer |
| --- | --- | --- |
| `POST …/flight` | `startId`, `jobId`, `routeIndex` | `201` with the flight |
| `POST …/flight/position` | `flightId`, `fromStep`, `toStep`, `stepCounter` | the flight |
| `POST …/flight/loading-jobs/{id}` | `ticked`, optional `actualScu`, `actualPrice`, and `version` | the flight |
| `POST …/flight/marks` | `flightId`, `marks`, `routeCounter` | the flight |
| `POST …/flight/undo` and `…/redo` | `flightId`, `routeCounter` | the flight |
| `POST …/flight/finish` and `…/abandon` | `flightId`, `routeCounter` | `historyId` |
| `POST …/flight/history/{id}/delete` | an empty object | `historyId` |

- `jobId` names a job of the same client that ended at most 30 minutes ago. A flight that runs
  already is `409 TRADE_ROUTE_FLIGHT_RUNNING`; it is never replaced. Show it instead.
- `startId` is an id your client makes: a new one for each time the member wants to fly, the same
  one for every repeat of that start. Keep it until an answer with a flight or
  `409 TRADE_ROUTE_FLIGHT_START_USED` has arrived; any other refusal does not end it. While the
  flight runs, a repeat answers `201` with it as it stands, whatever job it names. Once the flight
  has ended, a repeat is `409 TRADE_ROUTE_FLIGHT_START_USED` and starts nothing, as long as the
  flight is in the history.
- The `Idempotency-Key` replays the answer to one identical request for an hour; the `startId` keeps
  one wish of the member from starting two flights, under any key. So a repeat after a `404` or
  `409` keeps its `startId` and takes a new key; under the old key a stored `201` comes back for that
  hour, also when the flight has ended since.
- `flightId` is the flight the client shows. When the member has started another one since, the
  write is `404 TRADE_ROUTE_NO_FLIGHT` and changes nothing.
- The convoy moves one step at a time, back and forth between a stop and the leg after it. Sending a
  step that was taken already changes nothing; one from another place than the convoy's or with a
  stale `stepCounter` is `409 VERSION_CONFLICT`. So a request that arrives late never moves a convoy
  that went on and came back. A loading job is ticked while the convoy stands at its stop; a tick
  elsewhere, a jump over a step and `finish` before the last stop are
  `400 TRADE_ROUTE_POSITION_INVALID`.
- A tick without `actualScu` and `actualPrice` takes the plan. A price equal to the shown
  `plannedPrice` counts as planned. `actualScu: 0` says the trade did not happen.
- A tick that differs from the plan plans the rest anew. So may unticking it, and a tick at a stop
  the convoy went back to. That costs one unit of the member's job budget; once it is used up, the
  tick is `429 TRADE_ROUTE_BUDGET_EXCEEDED` with `Retry-After` and nothing is recorded. The answer's
  `change` then names what it altered. A quantity or price the ship cannot trade is
  `400 TRADE_ROUTE_TICK_OUT_OF_BOUNDS`.
- A mark list replaces every mark of the flight. It counts in the next plan; start a re-plan to use
  it at once.
- Undo reaches back to the last tick, or to the last unticking that planned the rest anew. With
  `undoSteps` or `redoSteps` at 0 the write changes nothing.
- `finish` works at the last stop, `abandon` at any step.
- `version`, `stepCounter` and `routeCounter` are separate: a tick on one device never conflicts
  with a step or an edit on another. A stale one is `409 VERSION_CONFLICT`; read the flight again and
  let the member decide.

## Editing the route in flight

The [edit jobs](trade-routes.md) take the flight as their base:
`"base": {"flightId": "…", "routeCounter": 3}`. They need `exchange.traderoutes.plan` and
`exchange.traderoutes.fly`. What is done stays, and the server applies the result to the flight.

**After every end of an edit in flight, read the flight again.** The flight is the truth, the job is
not:

| End of the job | The flight |
| --- | --- |
| `COMPLETED`, `DEADLINE` | flies the route in the result |
| `STOPPED` with a route in the result | flies exactly that route, the best found until the stop |
| `STOPPED` without one | is unchanged |
| `DISCARDED`, because a newer search of the member on this client replaced it | is unchanged |
| `FLIGHT_CHANGED` | was changed by something else and keeps that change |
| `ABORTED` | as a rule unchanged; the server failed, in the worst case just after the change |

A stop that comes while the result is applied does not take it back: it answers the job, which may
still be `RUNNING`, and the job then ends with that result. Go on reading it until it has ended.

A counter that is not the current one is `409 TRADE_ROUTE_BASE_NOT_USABLE`. When the flight changes
while the job runs, the job ends with status `FLIGHT_CHANGED` and applies nothing; read the flight
and start the edit again. The candidates and alternatives of a stop can be asked for on the same
base; they change nothing.

The result of such a job is only shown. It can be neither saved nor flown nor the `jobId` of another
base (`409 TRADE_ROUTE_BASE_NOT_USABLE`): the next edit names the flight again.

A change shows on the member's open web pages at once.
