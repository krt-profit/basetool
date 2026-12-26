# Stop ratings

What the members report about the stops of a trade route: how dangerous a place is, how buggy a
terminal is, and whether the shown stock or demand is really there. The reads need scope
`exchange.stopratings.read`, the writes `exchange.stopratings.write`, which is granted only
together with `.read`. Like the whole [trade-route family](trade-routes.md) they answer
`404 TRADE_ROUTES_DISABLED` while the route tool is switched off.

## Retention

| Route | Retention class | What a client may do with it |
| --- | --- | --- |
| `GET …/stop-ratings` | shared catalogue data | persist it until the next read, which may hold fewer ratings of the same data version |
| `GET …/stop-ratings/mine` and the write answers | the member's own data | persist them |

The retention class is a condition of the approval ([becoming a client](../onboarding.md)).

## Reading

`GET /exchange/v1/trade-routes/stop-ratings` answers all aggregates of the current data version:
`places` with their `danger`, `terminals` with their `bugs` and the `availability` of the
commodities rated there.

- `value` is the mean from 1 to 5, for availability the reliability in percent; newer reports weigh
  more. `members` is how many members reported, `ageDays` the age of the newest report.
- `distribution` holds the share of each step once at least 5 members reported. With 3 or 4 it is
  `null`: show the value, the members and the age without it. It can also be `null` beside a higher
  `members`, when fewer than 5 report at present.
- There is a rating only once at least 3 members reported, on every scale. A rating that is missing,
  or `null`, has too few reports or none; the answer does not tell which. Show it as "too few
  reports". The filters of a search leave it out as well.
- A rating, or its `distribution`, disappears with the next read once fewer members report, for
  example after somebody deletes a report or an administrator resets the reports on an object. Do not
  keep showing an older one.
- No answer names who reported.

`GET /exchange/v1/trade-routes/stop-ratings/mine` lists the member's own reports that still count,
the newest first.

## Reporting

`POST /exchange/v1/trade-routes/stop-ratings/reports` stores one observation of the member and
answers the stored report:

```json
{
  "scale": "AVAILABILITY",
  "terminal": { "uexId": 89 },
  "commodity": { "uexId": 41 },
  "side": "PURCHASE",
  "value": 50
}
```

| `scale` | Rates | `value` |
| --- | --- | --- |
| `DANGER` | the place the terminal stands at | 1 safe to 5 very high |
| `BUGS` | the terminal | 1 working to 5 unusable |
| `AVAILABILITY` | a commodity there, with `side` `PURCHASE` its stock, `SALE` its demand | 100 as shown or more, 50 less, 0 nothing there |

- Report only what the member said they saw. Never derive a report from a route, a mark or a
  screenshot without asking.
- A second report on the same object on the same UTC day replaces the first, a report made in the
  web included, and gets a new `id`.
- A terminal without a known place takes no danger rating:
  `400 TRADE_ROUTE_UNKNOWN_REFERENCE` at `/terminal`. A commodity the terminal does not trade on
  that side is `400 SCHEMA_INVALID`.
- A member has a budget of reports per hour, shared with the web; beyond it `429 RATE_LIMITED` with
  `Retry-After`.
- The Basetool stores which client a report came through, to find a faulty one. No answer shows it.

`POST /exchange/v1/trade-routes/stop-ratings/reports/{id}/delete` with an empty object deletes one
of the member's reports. An unknown or foreign one is `404 NOT_FOUND`.

Both writes take an `Idempotency-Key` and one unit of the daily write quota
([idempotency keys](../sync-guide.md#idempotency-keys)). The aggregates follow with the next data
version, at most an hour later.
