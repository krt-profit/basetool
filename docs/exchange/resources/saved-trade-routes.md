# Saved trade routes

The trade routes the member keeps in the Basetool, the same ones the web page shows. The reads need
scope `exchange.traderoutes.read`, the writes `exchange.traderoutes.write`, which is granted only
together with `.read`. Like the whole [trade-route family](trade-routes.md) they answer
`404 TRADE_ROUTES_DISABLED` while the route tool is switched off.

A client never sends a route of its own. It names a route one of **its own** jobs found; the
Basetool takes the request, the stops and the figures from there.

## Retention

| Route | Retention class | What a client may do with it |
| --- | --- | --- |
| `GET …/saved-routes` and `GET …/saved-routes/{id}` | the member's own data | persist it; name and note are the member's words, so never log them |
| the write answers | the member's own data | persist them |

The retention class is a condition of the approval ([becoming a client](../onboarding.md)).

## Reading

`GET /exchange/v1/trade-routes/saved-routes` lists every saved route, the last opened first: name
and note, the stops, the ships by type, the figures and the two counters. A member keeps at most
50, so there are no pages.

`GET /exchange/v1/trade-routes/saved-routes/{id}` adds the request and the whole snapshot, in the
form a [job result](trade-routes.md) has. Nothing is computed: the figures are those of the last
computation, at the data version `dataVersion` names. Only `priceRange` is today's. `dataAt` tells
when the prices of that version were last synced; it is absent once newer data is in force. The read
does not count as opening the route, so `lastOpenedAt` stays.

An id that is unknown or belongs to another member is `404 TRADE_ROUTE_NOT_FOUND`.

### Routes with a stored loadout

A hangar ship may count with a loadout the member stored. Without `exchange.loadouts.read`,
a client sees such a route in the list with `figuresWithheld: true` and `null` for profit, duration,
profit per hour and `cautious`. These figures would reveal how the loadout performs. Reading the
content or changing the route returns `403 SCOPE_MISSING`. The same applies once a ship on a route
using its active loadout has one. Access can therefore change without an edit to the route.

With the scope, `request` names each hangar ship's choice, and `ships[].loadout` what it meant when
the route was computed ([the result](trade-routes.md#the-result)). Without it, every hangar ship in
the request carries `"loadout": {"kind": "DEFAULT"}`.

### Routes with a hangar ship

A route whose ship list holds a hangar ship also needs scope `exchange.hangar.read`, otherwise
`403 SCOPE_MISSING`: to read it, to change or delete it and to
[open it](trade-routes.md#opening-a-saved-or-a-shared-route), and so does saving the route of a job
with such a ship. The list shows it like a route with a stored loadout, with `figuresWithheld: true`
and its ships by type.

### Routes saved from a shared one

The ships of a route that was opened by a share code keep the values they were shared with, also
after it was saved. `frozenShipValues` is then `true`: the `request` cannot carry those values, so
do not send it again. To compute the route,
[open it](trade-routes.md#opening-a-saved-or-a-shared-route) and edit the job's result by naming it
as `base`.

## Writing

Every write takes an `Idempotency-Key` and one unit of the daily write quota
([idempotency keys](../sync-guide.md#idempotency-keys)).

**After a `502` or no answer a write may have been applied.** Its answer is lost, so the retry runs
again: a second `POST …/saved-routes` then stores the route **twice**, and a label or content write
comes back as `VERSION_CONFLICT` on your own write. Pull the saved routes first, and send the write
again only if it is missing there. A route that was stored twice stands in the list twice; the
member can delete one.

| Route | Body | Answer |
| --- | --- | --- |
| `POST …/saved-routes` | `jobId`, `routeIndex`, `name`, optional `note` | `201` with id and counters |
| `POST …/saved-routes/{id}/label` | `name`, `note`, `labelVersion` | id and counters |
| `POST …/saved-routes/{id}/content` | `jobId`, `routeIndex`, `contentVersion` | id and counters |
| `POST …/saved-routes/{id}/delete` | `contentVersion` | the id |

- The name holds 1 to 80 characters, the note up to 500. A label write replaces both: without a
  `note` the route has none afterwards.
- `jobId` names a job of the same client that ended at most 30 minutes ago, `routeIndex` one of the
  routes in its result. An expired job is `404 TRADE_ROUTE_JOB_EXPIRED`, a job without such a route
  `409 TRADE_ROUTE_BASE_NOT_USABLE`. So is the job of an edit in flight: its route holds what the
  member really bought, and a saved route is a plan.
- A body with any other property, such as stops, prices or a plan, is `400 SCHEMA_INVALID`.
- The two counters are independent: a rename never conflicts with a new content. A stale one is
  `409 VERSION_CONFLICT`; read the route again and let the member decide.
- The 51st route is `409 TRADE_ROUTE_SAVED_LIMIT_REACHED`; nothing is saved.
- A deletion is final.

A change shows on the member's open web pages at once, and the Basetool's audit log names the
client.
