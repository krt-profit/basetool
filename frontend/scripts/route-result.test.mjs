/*
 * Profit Basetool - squadron-management web app.
 * Copyright (C) 2026 Lucas Greuloch
 *
 * SPDX-License-Identifier: GPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, version 3.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

/**
 * Tests of the shown route (REQ-TRADE-075 to REQ-TRADE-078, REQ-TRADE-109): tabs, key figures,
 * warnings, timeline, stop index and deviations.
 */

import assert from 'node:assert/strict';
import test from 'node:test';
import {
    CHOICES,
    job,
    leg,
    load,
    NO_RATINGS,
    route,
    SHIPS,
    stop,
    trade,
} from './route-harness.mjs';

const {
    RouteChoices,
    aboard,
    bindStopIndex,
    commodityMarkers,
    currentStop,
    deviationGroups,
    keyFigures,
    legTime,
    marker,
    routeCard,
    routeTabs,
    signalOf,
    stopIndex,
    timeline,
    warningsOf,
} = load(
    ['route-choices', 'route-result', 'route-stop-index'],
    [
        'RouteChoices',
        'aboard',
        'bindStopIndex',
        'commodityMarkers',
        'currentStop',
        'deviationGroups',
        'keyFigures',
        'legTime',
        'marker',
        'routeCard',
        'routeTabs',
        'signalOf',
        'stopIndex',
        'timeline',
        'warningsOf',
    ],
);

const choices = new RouteChoices(CHOICES, SHIPS);

const plain = () => route([stop('a', [trade('PURCHASE')]), stop('b', [trade('SALE')])]);
const warned = (shown, extra = {}) =>
    warningsOf({ route: shown, job: job([shown], extra), choices, ratings: NO_RATINGS });
const kinds = (shown, extra = {}) => warned(shown, extra).map(({ kind }) => kind);

test('a single route has no tabs, several name the best and number the others', () => {
    assert.equal(routeTabs([plain()], 0), null);
    const tabs = String(routeTabs([plain(), plain()], 1));

    assert.match(tabs, /tab\.best/);
    assert.match(tabs, /tab\.other&lt;1/);
    assert.match(tabs, /aria-selected="true"[^>]*data-route-tab="1"/);
});

test('each marker is a label with the tint of its meaning', () => {
    const tints = {
        info: ['estimated', 'demandUnknown', 'own', 'changed', 'inserted', 'appended'],
        warning: ['stale', 'violates', 'reduced'],
        danger: ['expired', 'illegal', 'soldOut', 'noDemand'],
        primary: ['forced', 'edited', 'start', 'end'],
        success: ['new'],
    };
    for (const [tint, meanings] of Object.entries(tints)) {
        for (const meaning of meanings) {
            assert.equal(
                String(marker(meaning)),
                `<span class="chip chip--${tint}">marker.${meaning}&lt;{0}|{1}&gt;</span>`,
            );
        }
    }
    assert.deepEqual(commodityMarkers({ illegal: true, warnings: ['EXPLOSIVE'] }).map(String), [
        '<span class="chip chip--danger">marker.illegal&lt;{0}|{1}&gt;</span>',
        '<span class="chip chip--warning">⚠ warning.EXPLOSIVE&lt;{0}|{1}&gt;</span>',
    ]);
});

test('a plain route has no warning', () => {
    assert.deepEqual(kinds(plain()), []);
});

test('the unknown quantity qualifies the run count and a forecast alternative stands out', () => {
    const [buy, sell] = plain().stops;
    const open = route([buy, { ...sell, trades: [trade('SALE', { scu: 37, offeredScu: null })] }]);
    assert.match(warned(open).find(({ kind }) => kind === 'demand').text, /37 SCU/);
    assert.match(String(keyFigures({ route: open, job: job([open]) })), /figure\.partial/);
    assert.doesNotMatch(
        String(keyFigures({ route: plain(), job: job([plain()]) })),
        /figure\.partial/,
    );
    const tabs = String(routeTabs([open, plain()], 0));
    assert.match(tabs, /data-route-tab="1".*tab\.forecast/s);
    assert.doesNotMatch(String(routeTabs([open, open], 0)), /tab\.forecast/);
    assert.doesNotMatch(String(routeTabs([open, route([buy])], 0)), /tab\.forecast/);
});

test('each warning appears exactly when its condition holds', () => {
    const [buy, sell] = plain().stops;
    const withStops = (...stops) => route(stops);
    const danger = (value) => ({ ...sell, danger: { value, members: 3 } });
    const cases = {
        detour: route([buy, sell], {
            legs: [leg({ detour: { extraSeconds: 90, closed: [] } })],
        }),
        danger: withStops(buy, danger(3.5)),
        demand: withStops(buy, {
            ...sell,
            trades: [trade('SALE', { offeredScu: null })],
        }),
        stale: withStops({ ...buy, trades: [trade('PURCHASE', { age: 'STALE' })] }, sell),
        care: withStops({ ...buy, trades: [trade('PURCHASE', { commodityId: 'spice' })] }, sell),
        estimated: withStops({ ...buy, estimates: ['MISSING_BOX_SIZES'] }, sell),
        marks: route([buy, sell], { marks: [{ terminalId: 'a' }] }),
        forced: route([buy, sell], { missingForcedTerminalIds: ['c'] }),
    };

    for (const [kind, shown] of Object.entries(cases)) assert.deepEqual(kinds(shown), [kind]);
    assert.deepEqual(kinds(withStops(buy, danger(3.4))), []);
    assert.deepEqual(kinds(withStops(buy, { ...sell, danger: null })), []);
    assert.deepEqual(kinds(plain(), { status: 'DEADLINE' }), ['cut']);
    assert.deepEqual(kinds(plain(), { status: 'STOPPED' }), ['cut']);
});

/** The member's hangar ship in a job, with what its loadout means for the route. */
const flying = (loadout, values = {}) => ({
    ships: [
        {
            shipTypeId: 'hull',
            hangarShipId: 'mine',
            values: { scu: 100, scuEstimated: false, ...values },
            loadout: { loadoutId: 'other', chosenGone: false, standIns: [], ...loadout },
        },
    ],
});

test('a chosen loadout that is gone names the ship and what counts instead', () => {
    const said = (loadout, extra = {}) =>
        warned(plain(), { ...flying({ chosenGone: true, ...loadout }), ...extra });

    assert.deepEqual(said({}), [
        { kind: 'loadout', text: 'warn.loadoutGone.ACTIVE<Rosi (Hull C)|{1}>' },
    ]);
    assert.deepEqual(said({ loadoutId: null }), [
        { kind: 'loadout', text: 'warn.loadoutGone.DEFAULT<Rosi (Hull C)|{1}>' },
    ]);
    assert.deepEqual(warned(plain(), flying({})), []);
});

test('an opened route says once, among its deviations, what counts for a loadout that is gone', () => {
    const shown = plain();
    const hints = (loadout) => {
        const extra = {
            ...flying({ chosenGone: true, ...loadout }),
            result: {
                deviations: {
                    ships: [
                        {
                            ship: 0,
                            kinds: ['CHOSEN_LOADOUT_GONE', 'LOADOUT_CHANGED'],
                            plannedScuBefore: 100,
                            plannedScuNow: 46,
                        },
                    ],
                },
            },
        };
        assert.deepEqual(kinds(shown, extra), []);
        return deviationGroups({ route: shown, job: job([shown], extra), choices }).hints;
    };

    const [gone, changed] = hints({});
    assert.equal(gone, 'warn.loadoutGone.ACTIVE<Rosi (Hull C)|{1}>');
    assert.match(changed, /shipDeviation\.LOADOUT_CHANGED.* \(100 → 46 SCU\)/);
    assert.equal(hints({ loadoutId: null })[0], 'warn.loadoutGone.DEFAULT<Rosi (Hull C)|{1}>');
});

test('a factory part standing in names its ship, its slot and the reason', () => {
    const standIns = [
        { slot: 'drive', kind: 'QUANTUM_DRIVE', reason: 'EMPTY_DRIVE_SLOT' },
        { slot: 'bay', kind: 'MODULE', reason: 'PART_RETIRED' },
        { slot: 'former', kind: null, reason: 'PART_DOES_NOT_FIT' },
    ];
    const [{ kind, text }, ...others] = warned(plain(), flying({ standIns }));

    assert.equal(kind, 'standIn');
    assert.match(text, /Rosi \(Hull C\): slot\.QUANTUM_DRIVE.*standIn\.EMPTY_DRIVE_SLOT/);
    assert.match(text, /Rosi \(Hull C\): slot\.MODULE.*standIn\.PART_RETIRED/);
    assert.match(text, /Rosi \(Hull C\): slot\.FORMER.*standIn\.PART_DOES_NOT_FIT/);
    assert.deepEqual(others, []);
});

test('two slots of a kind with the same reason are counted', () => {
    const bay = (slot) => ({ slot, kind: 'MODULE', reason: 'PART_RETIRED' });
    const [{ text }] = warned(plain(), flying({ standIns: [bay('left'), bay('right')] }));

    assert.match(text, /Rosi \(Hull C\): 2× slot\.MODULE.*standIn\.PART_RETIRED/);
    assert.equal(text.match(/slot\.MODULE/g).length, 1);
});

test('an estimated drive explains the duration once for a whole convoy', () => {
    const { ships } = flying({}, { drive: { estimates: ['SUBSTITUTE_VALUES'] } });
    const convoy = { ships: [...ships, ...ships] };
    const [{ kind, text }] = warned(plain(), convoy);
    const shown = route(plain().stops, { legs: [leg()] });
    const drawn = { route: shown, job: job([shown], convoy), choices, ratings: NO_RATINGS };

    assert.equal(kind, 'estimated');
    assert.match(text, /warn\.estimated.*estimate\.SUBSTITUTE_VALUES/);
    assert.equal(String(timeline(drawn)).match(/estimate\.SUBSTITUTE_VALUES/g).length, 1);
});

test('a hold nobody can read names its ship', () => {
    assert.deepEqual(warned(plain(), flying({}, { scuEstimated: true })), [
        { kind: 'hold', text: 'warn.hold<Rosi (Hull C)|{1}>' },
    ]);
});

test('the head of the route marks an estimated drive and an estimated hold', () => {
    const head = (extra) => {
        const shown = plain();
        const source = { route: shown, job: job([shown], extra), choices, ratings: NO_RATINGS };
        return String(routeCard(source, [])).split('route-actions')[0];
    };
    const standingIn = (kind) =>
        flying({ standIns: [{ slot: 's', kind, reason: 'PART_RETIRED' }] });

    assert.doesNotMatch(head(flying({})), /mark\./);
    assert.match(head(flying({}, { scuEstimated: true })), /mark\.scuEstimated/);
    assert.match(head(standingIn('MODULE')), /mark\.scuEstimated/);
    assert.doesNotMatch(head(standingIn('QUANTUM_DRIVE')), /mark\.scuEstimated/);
    assert.match(
        head(flying({}, { drive: { estimates: ['EMPTY_LOADOUT_SLOT'] } })),
        /mark\.driveEstimated/,
    );
});

test('every leg shows its time as an estimate and an estimated drive adds its reason', () => {
    const shown = route(plain().stops, { legs: [leg()] });
    const drawn = (estimates) => {
        const ships = flying({}, { drive: { estimates } });
        return { route: shown, job: job([shown], ships), choices, ratings: NO_RATINGS };
    };
    const legs = (estimates) =>
        String(timeline(drawn(estimates)))
            .split('trade-leg"')
            .slice(1);

    assert.match(legs([])[0], /≈\u00a05 min/);
    assert.doesNotMatch(legs([]).join(), /marker\.estimated/);
    assert.match(legs(['SUBSTITUTE_VALUES'])[0], /≈\u00a05 min.*estimate\.SUBSTITUTE_VALUES/);
});

test('every gap of a leg or a stop marks it with its reason', () => {
    const drawn = (stops, legs) => {
        const shown = route(stops, { legs });
        return String(timeline({ route: shown, job: job([shown]), choices, ratings: NO_RATINGS }));
    };
    const { stops } = plain();

    for (const reason of ['ORBIT_DISTANCE', 'SURROUNDING_POSITION', 'BODY_CENTRE', 'SURFACE_ARC']) {
        const text = drawn(stops, [leg({ estimates: [reason] })]);
        assert.match(text, new RegExp(`≈\u00a05 min.*estimate\\.${reason}`), reason);
    }
    for (const reason of ['DEFAULT_LOADING_VALUES', 'MISSING_BOX_SIZES']) {
        const text = drawn([{ ...stops[0], estimates: [reason] }, stops[1]], [leg()]);
        assert.match(text, new RegExp(`time\\.stop.*estimate\\.${reason}`), reason);
    }
});

test('a leg of unknown time is no estimate of a drive', () => {
    const shown = route(plain().stops, { legs: [leg({ seconds: null, gap: 'NO_PATH' })] });
    const ships = flying({}, { drive: { estimates: ['SUBSTITUTE_VALUES'] } });
    const drawn = { route: shown, job: job([shown], ships), choices, ratings: NO_RATINGS };

    assert.doesNotMatch(String(timeline(drawn)), /marker\.estimated|≈\u00a0gap/);
});

test('every reason for an estimate marks the route, whichever leg, stop or ship has it', () => {
    const buy = stop('a', [trade('PURCHASE')]);
    const sell = stop('b', [trade('SALE')]);
    const reasonOf = (shown, ships = []) =>
        warned(shown, { ships }).map(({ kind, text }) => [
            kind,
            /estimate\.([A-Z_]+)/.exec(text)?.[1],
        ]);
    const marked = (reason) => [['estimated', reason]];

    for (const reason of ['ORBIT_DISTANCE', 'SURROUNDING_POSITION', 'BODY_CENTRE', 'SURFACE_ARC']) {
        const shown = route([buy, sell], { legs: [leg({ estimates: [reason] })] });
        assert.deepEqual(reasonOf(shown), marked(reason));
        assert.match(
            String(timeline({ route: shown, job: job([shown]), choices, ratings: NO_RATINGS })),
            /trade-leg__figures"><strong>≈\u00a0\d/,
        );
    }
    for (const reason of ['DEFAULT_LOADING_VALUES', 'MISSING_BOX_SIZES']) {
        const shown = route([{ ...buy, estimates: [reason] }, sell]);
        assert.deepEqual(reasonOf(shown), marked(reason));
    }
    for (const reason of [
        'SUBSTITUTE_VALUES',
        'STALE_LOADOUT_ENTRY',
        'EMPTY_LOADOUT_SLOT',
        'FACTORY_DRIVE_ASSUMED',
    ]) {
        const ships = [{ values: { scuEstimated: false, drive: { estimates: [reason] } } }];
        assert.deepEqual(reasonOf(plain(), ships), marked(reason));
    }
});

test('the time of a leg is always an estimate, one of unknown time says only why', () => {
    const unknown = { gap: 'NO_DISTANCE', estimates: ['ORBIT_DISTANCE'], seconds: null };

    assert.equal(legTime(leg({ seconds: 600, estimates: [] })), '≈\u00a010 min');
    assert.equal(legTime(unknown), 'gap.NO_DISTANCE<{0}|{1}>');
});

test('a route names each game version of its drive data once, and none that nothing states', () => {
    const headOf = (...versions) => {
        const ships = versions.map((gameVersion) => ({ values: { drive: { gameVersion } } }));
        return String(
            routeCard(
                { route: plain(), job: job([plain()], { ships }), choices, ratings: NO_RATINGS },
                [],
            ),
        );
    };

    assert.match(headOf('4.10.0', '4.10.0', '4.9.0'), /driveVersion&lt;4\.10\.0, 4\.9\.0\|/);
    assert.doesNotMatch(headOf(null), /driveVersion/);
});

test('the tile of the objective is accented and every duration is marked as an estimate', () => {
    const figures = (objective, extra = {}) =>
        String(
            keyFigures({
                route: route(plain().stops, extra),
                job: job([], { request: { objective } }),
                choices,
            }),
        );

    assert.match(figures('MAX_PROFIT'), /route-figure--about" data-figure="profit"/);
    assert.match(figures('FASTEST'), /route-figure--about" data-figure="duration"/);
    assert.match(figures('FASTEST'), /≈\u00a015 min/);
    assert.match(figures('FASTEST', { profitPerHour: 4000 }), /≈\u00a04\.000 aUEC/);
    assert.match(figures('FASTEST', { seconds: null }), /value">duration\.unknown/);
});

test('a convoy adds its total to the table per ship, a single ship none', () => {
    const share = { capital: 1, revenue: 2, profit: 1, profitPerHour: 1 };
    const convoy = route(plain().stops, { ships: [share, share] });
    const card = (shown, ships) =>
        String(
            routeCard(
                { route: shown, job: job([shown], { ships }), choices, ratings: NO_RATINGS },
                [],
            ),
        );

    assert.match(
        card(convoy, [{ shipTypeId: 'cutlass' }, { shipTypeId: 'cutlass' }]),
        /convoy\.total/,
    );
    const single = card(plain(), [{ shipTypeId: 'cutlass' }]);
    assert.match(single, /ship\.table.*figure\.revenue.*1\.500 aUEC/s);
    assert.doesNotMatch(single, /convoy\.total/);
});

test('the cargo aboard follows purchases and sales', () => {
    const shown = route([
        stop('a', [trade('PURCHASE', { scu: 40 })]),
        stop('b', [trade('SALE', { scu: 30 }), trade('PURCHASE', { scu: 5 })]),
        stop('c', [trade('SALE', { scu: 15 })]),
    ]);

    assert.deepEqual([...aboard(shown)], [40, 15]);
});

test('a stop shows its way of loading, its missing symbols and the fee that is not deducted', () => {
    const shown = route([
        stop('a', [trade('PURCHASE')], { autoLoadFee: 1234 }),
        stop('b', [trade('SALE')], { loadingModes: [] }),
    ]);
    const text = String(
        timeline({ route: shown, job: job([shown]), choices, ratings: NO_RATINGS }),
    );

    assert.match(text, /time\.loading&lt;1 min\|mode\.AUTO_LOAD/);
    assert.match(text, /time\.fee&lt;1\.234 aUEC/);
    assert.match(text, /<s class="route-symbol">.*?armistice/);
    assert.match(text, /leg\.aboard&lt;10\|46/);
});

test('a stop names the affected ships and goods once per loading check', () => {
    const advice = {
        shipNumber: 1,
        commodityId: 'gold',
        concern: 'PARTIAL_BOX',
        plannedScu: 462,
        wholeScu: 456,
    };
    const buy = stop('a', [trade('PURCHASE', { commodityName: '<Gold>' })], {
        loadingAdvice: [
            advice,
            { ...advice, shipNumber: 2 },
            { shipNumber: 2, concern: 'DOCK_CONFLICT' },
        ],
    });
    const shown = route([buy, stop('b', [trade('SALE')])]);
    const text = String(
        timeline({ route: shown, job: job([shown]), choices, ratings: NO_RATINGS }),
    );
    assert.match(text, /time\.check\.ship&lt;1.*? · &lt;Gold&gt;, time\.check\.ship&lt;2/);
    assert.equal(text.match(/time\.check\.PARTIAL_BOX&lt;462\|456/g)?.length, 1);
    assert.match(text, /time\.check\.DOCK_CONFLICT/);
    assert.doesNotMatch(text, /<Gold>/);
});

test('a detour names the closed connection, the way flown and what it costs', () => {
    const shown = route(plain().stops, {
        legs: [
            leg({
                sections: [
                    {
                        kind: 'JUMP',
                        tunnel: { fromSystemName: 'Stanton', toSystemName: 'Nyx' },
                    },
                    {
                        kind: 'CROSSING',
                        tunnel: { fromSystemName: 'Nyx', toSystemName: 'Pyro' },
                    },
                ],
                detour: {
                    extraSeconds: 120,
                    closed: [
                        {
                            reason: 'AVOIDED_CONNECTION',
                            tunnel: { fromSystemName: 'Stanton', toSystemName: 'Pyro' },
                        },
                    ],
                },
            }),
        ],
    });
    const text = String(
        timeline({ route: shown, job: job([shown]), choices, ratings: NO_RATINGS }),
    );

    assert.match(text, /detour\.not&lt;Stanton – Pyro/);
    assert.match(text, /detour\.via&lt;Nyx/);
    assert.match(text, /detour\.extra&lt;2 min/);
    assert.match(text, /leg\.crossing/);
});

test('the stop index shows from six stops on and names state and signal', () => {
    const stops = (count) =>
        Array.from({ length: count }, (_unused, index) =>
            stop(`t${index}`, [], index === 2 ? { pinned: true, violations: ['DANGER'] } : {}),
        );

    assert.equal(stopIndex(route(stops(5))), null);
    const bar = String(stopIndex(route(stops(6))));
    assert.equal(bar.match(/data-route-jump/g).length, 6);
    assert.match(bar, /index\.stop&lt;3\|Terminal t2&gt;, index\.pinned.*?index\.warning/);
});

test('the chip of a stop near the end of the page stays marked after its tap', (context) => {
    const { window, document } = globalThis;
    context.after(() => Object.assign(globalThis, { window, document }));
    /** Six stops of 100 px each on a page that scrolls down by 300 px at most. */
    const tiles = Array.from({ length: 6 }, (_unused, index) => ({
        getBoundingClientRect: () => ({ top: index * 100 - globalThis.window.scrollY }),
        scrollIntoView: () => (globalThis.window.scrollY = Math.min(index * 100, 300)),
        focus: () => {},
    }));
    const marked = new Set();
    const chips = tiles.map((_tile, index) => ({
        setAttribute: () => marked.add(index),
        removeAttribute: () => marked.delete(index),
        getAttribute: () => String(index),
    }));
    const heard = {};
    const bar = { offsetParent: {}, querySelectorAll: () => chips };
    globalThis.document = { documentElement: {} };
    globalThis.window = {
        scrollY: 0,
        getComputedStyle: () => ({ scrollMarginTop: '0px', scrollPaddingTop: '0px' }),
        requestAnimationFrame: (run) => run(),
        addEventListener: (_type, hear) => (heard.scroll = hear),
    };
    const follow = bindStopIndex({
        querySelector: () => bar,
        querySelectorAll: () => tiles,
        addEventListener: (_type, hear) => (heard.click = hear),
    });
    const markedAfter = (act) => {
        act();
        return [...marked];
    };
    const tap = (index) => () => heard.click({ target: { closest: () => chips[index] } });
    const scrollTo = (top) => () => {
        globalThis.window.scrollY = top;
        heard.scroll();
    };

    assert.deepEqual(markedAfter(follow), [0]);
    assert.deepEqual(markedAfter(tap(5)), [5]);
    assert.deepEqual(markedAfter(heard.scroll), [5]);
    assert.deepEqual(markedAfter(tap(4)), [4]);
    assert.deepEqual(markedAfter(scrollTo(210)), [2]);
    assert.deepEqual(markedAfter(scrollTo(300)), [3]);
});

test('the strongest signal of a stop wins, and an unchanged line is none', () => {
    const line = (status) => ({
        change: { lines: [{ status, buyTerminalId: 'a' }] },
        marks: [],
    });
    const at = (extra = {}) => ({ terminalId: 'a', violations: [], ...extra });

    assert.equal(signalOf(at(), line('UNCHANGED')), null);
    assert.equal(signalOf(at(), line('KEPT')), null);
    assert.equal(signalOf(at(), line('CHANGED')), 'change');
    assert.equal(signalOf(at(), line('NOT_SELLABLE_AS_PLANNED')), 'warning');
    assert.equal(signalOf(at({ violations: ['BUGS'] }), { marks: [{ terminalId: 'a' }] }), 'mark');
});

test('the stop at the top of the timeline is the current one', () => {
    assert.equal(currentStop([50, 400, 800]), 0);
    assert.equal(currentStop([-300, 0, 400]), 1);
    assert.equal(currentStop([-900, -500, -100]), 2);
    assert.equal(currentStop([-300, 0.4, 400]), 1);
});

/** A saved route opened on today's data. */
function opened(deviations) {
    const shown = plain();
    return {
        route: shown,
        job: job([shown], { result: { routes: [shown], deviations }, vanished: 0 }),
        choices,
        ratings: NO_RATINGS,
    };
}

/** What became of the purchase at the first stop. */
const became = (extra) => ({
    stop: 0,
    obstacle: null,
    trades: [
        {
            commodityId: 'gold',
            commodityName: 'Gold',
            side: 'PURCHASE',
            kinds: [],
            plannedScu: 10,
            price: { before: 4, now: 5, difference: 1, percent: 25 },
            priceHighlighted: false,
            ...extra,
        },
    ],
});

test('each deviation lands in its group', () => {
    const groups = (deviations) => deviationGroups(opened(deviations));

    for (const kind of [
        'SOLD_OUT',
        'NO_DEMAND',
        'NOT_SELLABLE',
        'FILTERED_OUT',
        'AMOUNT_SHORT',
        'PRICE_STALE',
        'PRICE_EXPIRED',
    ]) {
        const { hard, prices, hints } = groups({
            stops: [became({ kinds: [kind] })],
        });
        assert.match(hard[0], new RegExp(`deviation\\.${kind}`));
        assert.deepEqual([prices.length, hints.length], [0, 0]);
    }
    assert.match(
        groups({ stops: [{ stop: 1, obstacle: 'TERMINAL_GONE', trades: [] }] }).hard[0],
        /obstacle\.TERMINAL_GONE/,
    );
    assert.equal(groups({ stops: [became({ priceHighlighted: true })] }).prices.length, 1);
    assert.equal(groups({ stops: [became({})] }).prices.length, 0);
    const ship = (kind) => groups({ ships: [{ ship: 0, kinds: [kind], plannedScuBefore: 46 }] });
    assert.equal(ship('HANGAR_SHIP_GONE').hard.length, 1);
    assert.equal(ship('NOT_USABLE').hard.length, 1);
    assert.equal(ship('LOADOUT_CHANGED').hints.length, 1);
    assert.equal(groups({ changedDetours: [0] }).hints.length, 1);
});

test('the timeline shows a deviation on its line', () => {
    const text = (extra) => String(timeline(opened({ stops: [became(extra)] })));

    assert.match(text({ kinds: ['SOLD_OUT'] }), /trade-stop--broken/);
    assert.match(text({}), /before&lt;4\|.*?\+25 %/);
    assert.match(text({ priceHighlighted: true }), /<strong class="text-warning">before/);
    assert.match(
        text({ commodityId: 'spice', commodityName: 'Spice', kinds: ['SOLD_OUT'] }),
        /route-cargo--dropped.*?<s>.*?Spice.*?deviation\.SOLD_OUT/,
    );
});

/** What a route of these tests earns with a safety margin. */
const CAUTIOUS = { profit: 740, revenue: 1400, profitPerHour: 2960 };

/** Draws the card of a route that was planned with a safety margin. */
function planned(shown, safetyMarginPercent = 5) {
    const request = { objective: 'PROFIT_PER_HOUR', safetyMarginPercent };
    const source = { route: shown, job: job([shown], { request }), choices, ratings: NO_RATINGS };
    return String(routeCard(source, []));
}

test('the cautious profit stands beside the expected one in tiles, tabs and the table', () => {
    const share = { capital: 500, revenue: 1500, profit: 1000, profitPerHour: 4000 };
    const shown = route(plain().stops, {
        cautious: CAUTIOUS,
        ships: [{ ...share, cautious: CAUTIOUS }],
    });
    const card = planned(shown);

    assert.match(card, /data-figure="profit".*?1\.000 aUEC.*?cautious&lt;740 aUEC/s);
    assert.match(card, /data-figure="perHour".*?≈\u00a04\.000.*?cautious&lt;≈\u00a02\.960 aUEC/s);
    assert.match(card, /figure\.capital\.margin/);
    assert.match(card, /<th scope="col">figure\.cautious.*<td[^>]*>740 aUEC<\/td>/s);
    assert.match(String(routeTabs([shown, shown], 0)), /4\.000.*cautious&lt;≈\u00a02\.960/);
});

test('each ship can start with the whole capital shown and the convoy adds those amounts', () => {
    const share = { capital: 106.05, revenue: 150, profit: 49 };
    const card = planned(route(plain().stops, { capital: 212.1, ships: [share, share] }));
    assert.match(card, /data-figure="capital".*?214 aUEC/s);
    assert.equal(card.match(/<td data-label="figure\.capital[^"]*">107 aUEC<\/td>/g)?.length, 2);
    assert.match(card, /class="route-total".*?214 aUEC/s);
    assert.equal(card.match(/<td data-label="figure\.profit[^"]*">49 aUEC<\/td>/g)?.length, 2);
});

test('without a margin only the expected figures show', () => {
    const same = { profit: 1000, revenue: 1500, profitPerHour: 4000 };
    const card = planned(route(plain().stops, { cautious: same }), 0);

    assert.doesNotMatch(card, /cautious/);
    assert.match(card, /figure\.capital\.hint/);
});

test('a cautious loss stands in the warning tint', () => {
    const lossy = { ...CAUTIOUS, profit: -20 };

    const share = { capital: 500, revenue: 1500, profit: 1000, cautious: lossy };
    const card = planned(route(plain().stops, { cautious: lossy, ships: [share] }));

    assert.match(card, /class="text-warning">cautious&lt;-20 aUEC/);
    assert.match(
        card,
        /<td data-label="figure\.cautious[^"]*"><span class="text-warning">-20 aUEC<\/span><\/td>/,
    );
});

/** Draws a route with a purchase and a sale. */
const priced = (purchase, sale = {}) =>
    planned(route([stop('a', [trade('PURCHASE', purchase)]), stop('b', [trade('SALE', sale)])]));
const UNKNOWN_RANGE = { state: 'UNKNOWN', low: null, high: null, beforePatch: false };

test('a stop tells the last price, the cautious one and a known range', () => {
    const card = priced({
        price: 3858,
        lastPrice: 3900,
        cautiousPrice: 4050.9,
        priceRange: { state: 'MOVED', low: 3700, high: 3900, beforePatch: true },
    });

    assert.match(
        card,
        /3\.858 aUEC&#x2F;SCU.*price\.last&lt;3\.900\|.*? · age\..*cautious&lt;4\.050,9\|.*price\.range&lt;3\.700\|3\.900&gt;.*price\.beforePatch/s,
    );
    assert.doesNotMatch(card, /price\.unmoved/);
});

test('a last price the plan counts with shows only its age', () => {
    const card = priced({ price: 5, lastPrice: 5 }, { price: 5, lastPrice: 5 });

    assert.match(card, /price\.age&lt;age\./);
    assert.doesNotMatch(card, /price\.last/);
});

test('ranges nobody knows are told once for the whole route', () => {
    const none = priced({ priceRange: UNKNOWN_RANGE }, { priceRange: UNKNOWN_RANGE });
    assert.equal(none.match(/ranges\.none/g).length, 1);
    assert.doesNotMatch(none, /price\.(range|unmoved)/);

    const unmoved = { state: 'UNMOVED', low: 5, high: 5, beforePatch: false };
    const some = priced({ priceRange: unmoved }, { priceRange: UNKNOWN_RANGE });
    assert.match(some, /ranges\.some&lt;1\|2&gt;/);
    assert.match(some, /price\.unmoved/);

    assert.doesNotMatch(priced({ priceRange: unmoved }, { priceRange: unmoved }), /ranges\./);
    assert.doesNotMatch(priced({}), /ranges\./);
});

test('a deviation tells the last price when that one changed more', () => {
    const changed = {
        lastPrice: { before: 100, now: 80, difference: -20, percent: -20 },
        price: { before: 100, now: 98, difference: -2, percent: -2 },
        priceHighlighted: true,
    };
    const deviations = { stops: [became(changed)] };

    assert.match(
        deviationGroups(opened(deviations)).prices[0],
        /price\.last<100 → 80 aUEC\/SCU\|.*\(−20 %\)/,
    );
    assert.match(String(timeline(opened(deviations))), /before&lt;price\.last&lt;100\|.*?−20 %/);
    const expected = { ...changed, price: { before: 100, now: 130, percent: 30 } };
    assert.match(
        deviationGroups(opened({ stops: [became(expected)] })).prices[0],
        /Gold: 100 → 130 aUEC\/SCU \(\+30 %\)/,
    );
});
