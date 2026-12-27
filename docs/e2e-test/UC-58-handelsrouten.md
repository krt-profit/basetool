# UC-58 — Handelsrouten: planen, teilen, bewerten & fliegen

| | |
| --- | --- |
| **Indexgruppe** | Weitere Bereiche |
| **Testklasse** | [`TradeRoutesE2eTest`](../../frontend/src/e2e/java/de/greluc/krt/profit/basetool/frontend/e2e/TradeRoutesE2eTest.java) · [`TradeFlightE2eTest`](../../frontend/src/e2e/java/de/greluc/krt/profit/basetool/frontend/e2e/TradeFlightE2eTest.java) · [`RouteMarksLayoutE2eTest`](../../frontend/src/e2e/java/de/greluc/krt/profit/basetool/frontend/e2e/RouteMarksLayoutE2eTest.java) |
| **Tag** | `browser-sensitive`, `e2e` · [`trade-routes.md`](../specs/trade-routes.md) |

## Actor and preconditions

Use the isolated E2E stack and `test-admin`, a member of the IRIDIUM squadron. `RoutePlannerSteps.prepare` seeds two terminals with one price each and a ship type over JDBC, so `TradeRoutesE2eTest` and `TradeFlightE2eTest` run only on a stack they manage. `RouteMarksLayoutE2eTest` needs no stack. `RouteTool.switchOn` switches the tool on and waits until its pages open, since the frontend keeps the last answer about the switch for half a minute.

## Flow

### Plan, keep, share and rate (`TradeRoutesE2eTest`)

1. Open `/trade-routes`, choose the ship type and search. Save the route, share it, copy its code and open it by the code. Open `/trade-routes/code/0000000000`.
2. On a phone pin a stop and reload the page. Search a route of ten stops there and press a stop in its index.
3. Replace the kept job by an unknown one, reload and save the route. Hold the answer to a save, close the dialog and lose the answer.
4. Open a saved route, search again in the same tab and open the saved route once more.
5. Put a found route into the list of a unit and open its page. Add a saved route to a mission and open the operation of that mission.
6. Open `/trade-routes/ratings`, choose a place and report its danger and one commodity from the fold.

### Fly (`TradeFlightE2eTest`)

1. Start a found route with *Losfliegen*, adjust it, tick the cargo of each stop off, go on and finish. Open the tab *Meine Flüge*.
2. Fly on a phone and open the same flight on a desktop from the bar in the header. Lose the answer to a tick on the phone, tick on the desktop and abandon the flight on the phone.
3. Start the flight of a mission route while a second tab shows the mission, then abandon it.
4. During a flight scroll a mission page, on a phone and on a desktop.

### Marks and lists of terminals (`RouteMarksLayoutE2eTest`)

1. Without a stack draw a candidate with every mark and a mission route with a ship, each with the scripts of the route tool, at 360 px: once with a name of several words and once with a name of one very long word.
2. Unfold the reasons of the candidate with the very long word at 360 px.
3. Draw a terminal that is on the route already as a candidate and as a hit of the terminal search, at 360, 1025 and 1280 px and with text of 100 % and 125 %. No word stands on two lines.

## Expected result

- A saved, unit or mission route appears in the other open tab without a reload ([REQ-TRADE-183](../specs/trade-routes.md#req-trade-183--traderoutesuserid-carries-a-members-own-route-tool-state), [REQ-TRADE-185](../specs/trade-routes.md#req-trade-185--missionid-gains-the-sections-routes-and-flight)). The operation page names the route of its mission.
- The phone keeps the route and its pinned stop over the reload. The stop chosen in the index starts right below it.
- A route whose job is gone is planned anew before it is saved. A lost answer shows on the page, clear of the header and the maintenance banner.
- An unknown code is named as unknown.
- Both reports stand under the member's own ones, and the focus returns to the reported commodity.
- A tick whose answer is lost is named and not shown as done; a tick on one device shows on the other ([REQ-TRADE-144](../specs/trade-routes.md#req-trade-144--a-flights-change-reaches-every-viewing-device-in-place)). An ended flight leaves the other device and stands in *Meine Flüge*.
- The mission tab shows the running flight and, after its end, the last one ([REQ-TRADE-162](../specs/trade-routes.md#req-trade-162--the-mission-tab-shows-a-running-and-the-last-mission-flight)). The head of a mission pins right below the page header with the flight bar.
- `PageLayout` finds no fault at the checked window widths: nothing scrolls the page sideways, leaves its box or lies under something else, and no element stands in more than four nested grids, which WebKit draws too slowly.
