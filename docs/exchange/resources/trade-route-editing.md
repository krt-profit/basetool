# Editing trade routes

Scope: `exchange.traderoutes.plan`. Every step is a [route job](trade-routes.md#route-jobs): its limits,
polling, stopping and result are described there. The
[schemas](../schemas/) are `trade-route-step`, with one body per step under `$defs`, and
`trade-route-job`.

| Step | What it does |
| --- | --- |
| `POST …/jobs/replan` | plans the cargo of given stops |
| `POST …/jobs/optimise` | searches better stops around the pinned ones |
| `POST …/jobs/candidates` | ranks the terminals for one more stop |
| `POST …/jobs/alternatives` | lists what else a stop can load |

## The base

A step names the route it starts from: `base` with the `jobId` of a job of this client and the
`routeIndex` in its result. It sends only what changes. What it leaves out — the request, the stops
with their pins, the marks — comes from the base. No step carries a cargo plan or a figure; the
schemas refuse them.

```json
{
  "base": { "jobId": "6d0f7c2e-1b3a-4c58-9e4d-2f1a0b9c8d7e", "routeIndex": 0 },
  "stops": [{ "terminal": { "uexId": 90 } }, { "terminal": { "uexId": 89 }, "pinned": true }]
}
```

- The result of `replan` and `optimise` is one route with index 0, and the base of the next step.
  To undo, name an earlier result, as long as it is readable.
- The results of `candidates` and `alternatives` are lists: naming one as a base is
  `409 TRADE_ROUTE_BASE_NOT_USABLE`, as is a route index the result does not have or a job that is
  still running.
- The result of an edit in flight is no base either: the base of the next edit is the
  [flight](trade-route-flight.md#editing-the-route-in-flight) itself.
- An expired base is `404 TRADE_ROUTE_JOB_EXPIRED`, as is one of the web or of another client. Go on
  with a `replan` without `base`.
- A `request` replaces the base's as a whole and follows the rules of a
  [search](trade-routes.md#searching), scopes included. Taken over from the base, its hangar ships
  keep the loadout chosen there with scope `exchange.loadouts.read`; without it they count with their
  default one.
- A base with a hangar ship needs scope `exchange.hangar.read` in every step, and one in which a stored
  loadout counts also `exchange.loadouts.read`, otherwise `403 SCOPE_MISSING`, also when the step sends
  a `request` of its own: the answer shows the base's figures beside the new ones.
- Ships with values of their own (`frozenShipValues` in the base's job) keep them only while the
  step sends no `request`.

## Stops and marks

- `stops` is the whole new sequence in flying order, at most 100, a round trip without its return,
  each terminal once. The server works out what was removed, inserted and moved. A removed start,
  end or forced terminal leaves the request; an inserted terminal the filters exclude is let in and
  marked `FAILS_FILTER`. A sequence that breaks a rule is `400 TRADE_ROUTE_STOPS_INVALID`.
- `pinned` keeps a stop at its position when the rest is optimised. Left out, it stays as in the
  base; a terminal the base does not have is pinned.
- `marks` holds everything the member found at the terminals: what is left of a commodity to buy or
  sell there. The list replaces the base's; left out, the base's stay. A mark is no report to other
  members.

## Planning the cargo

`replan` plans everything anew, unless one of these is set:

- `mode: "KEEP"` keeps the base's cargo plan and only checks it again; send it with a new mark.
- `priorCargo: "HOLD"` keeps the cargo of the former route while `stops` appends exactly one stop at
  the end; otherwise `400 TRADE_ROUTE_HOLD_NOT_ALLOWED`.
- `taken` adds alternatives to the kept plan. One that today's offers no longer hold is
  `409 TRADE_ROUTE_PATH_NOT_FITTING`.

The three exclude each other. Without a `base`, `request` and `stops` are required and the route
has no `change`.

`change` compares the route with its base: `before` holds the former figures, `lines` each purchase
with its sale, `UNCHANGED`, `CHANGED`, `DROPPED`, `NOT_SELLABLE_AS_PLANNED` or `NEW`. After
`mode: "KEEP"` `keptPlan` is `true` and the lines read `KEPT`, `REDUCED` or
`NOT_SELLABLE_AS_PLANNED`.
`stops[].markers` holds `INSERTED`, `PINNED` and `FAILS_FILTER`.

## Optimising

`optimise` needs a base. It is a search: it takes the search slot of the connected applications and
discards the client's older search of the member.

- A `maxStops` above today's search limit is lowered to it, unlike in a new search. The job's
  `request.maxStops` carries the lowered number and keeps it.
- Only a route that is itself longer than the limit is `400 TRADE_ROUTE_N_ABOVE_SEARCH_LIMIT`.

## Adding a stop

`candidates` asks for `position`, the index the new stop would have; `soldCommodity` restricts it to
terminals that buy one commodity, and `priorCargo` works as above when the stop is appended.

- `upToHere` ranks by the route with the stop, `withOnwardFlight` by that and the best flight after
  it, both by the [cautious figures](trade-routes.md#the-result); `onward` describes that flight and
  is always an estimate. `forced` holds the forced terminals
  the route does not visit yet.
- `now`, each candidate's `figures` and an edit's `change.before` give both the expected profit per
  ship (`profitPerShip`) and the profit with the safety margin (`cautiousProfitPerShip`). Both lists
  follow the order of the ships on the route they describe.
- `movedSales`, `addedPurchases` and `changedLines` tell what the stop changes before it.
- Take a candidate with `replan` and the longer `stops`.
- **Building a route by hand** starts without a base: a `request` with a `startTerminal`, `stops`
  with that one terminal, and `position` 1. A start that is missing is
  `400 TRADE_ROUTE_BUILD_START_INVALID`.

A position outside the route is `400 TRADE_ROUTE_POSITION_INVALID`.

## Loading more at a stop

`alternatives` needs a base and the index of the `stop`. Each entry names a commodity, the later
stop that buys it, how much fits beside the plan and what it adds. Compare the expected prices per
SCU (`purchasePrice` and `salePrice`) with `cautiousPurchasePrice` and `cautiousSalePrice`, which
include the safety margin. Use `profit` and `cautiousProfit` for the whole trade. The per-SCU
prices are rounded separately. The highest `cautiousProfit` comes first, up to 1000 alternatives.
Take some with `replan` and `taken`.
