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

/** Tests of a mission's tiles, fleet form and crew card (REQ-TRADE-099, REQ-TRADE-112, REQ-TRADE-113). */

import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import test from 'node:test';
import { job, load, route, stop, trade } from './route-harness.mjs';

const {
    crewCards,
    firstRoute,
    fixedStops,
    fleetTable,
    operationRoutes,
    ownChains,
    pinnedStops,
    plainFleet,
    plannedFleet,
    plannedShips,
    readFleet,
    readStopTimes,
    routeTile,
    shipLabel,
    startingFleet,
    stopTimes,
    storedRouteUrl,
} = load(
    [
        'mission-route-tile',
        'mission-crew-card',
        'mission-fleet-form',
        'mission-pinned-stops',
        'mission-route-jobs',
        'route-address',
        'route-timeline',
        'operation-routes',
    ],
    [
        'crewCards',
        'firstRoute',
        'fixedStops',
        'fleetTable',
        'operationRoutes',
        'ownChains',
        'pinnedStops',
        'plainFleet',
        'plannedFleet',
        'plannedShips',
        'readFleet',
        'readStopTimes',
        'routeTile',
        'shipLabel',
        'startingFleet',
        'stopTimes',
        'storedRouteUrl',
    ],
);

/** Builds a unit that can join a fleet. */
const unit = (id, extra = {}) => ({
    id,
    name: id.toUpperCase(),
    shipTypeId: 'hull',
    shipTypeName: 'Hull C',
    scu: 4608,
    ...extra,
});

/** Builds a mission route whose ships fly for the named units. */
const missionRoute = (unitIds, extra = {}) => ({
    id: 'm1',
    name: 'Gold run',
    title: 'a → b',
    contentVersion: 2,
    fleetSelected: true,
    ships: unitIds.map((unitId) => ({
        unitId,
        unitName: unitId.toUpperCase(),
        shipTypeName: 'Hull C',
        reservedScu: 0,
        aboard: false,
        changes: [],
    })),
    ...extra,
});

const PLACE = { index: 0, count: 2, manageable: true, open: false, missionId: 'gold' };
const tile = (extra, place = {}) =>
    String(routeTile(missionRoute(['alpha'], extra), { ...PLACE, ...place }));

test('a tile says what became of its plan', () => {
    const plain = tile({});
    const changed = tile({ priceChangePercent: -12.5, fleetChanged: true });

    assert.ok(!plain.includes('mission.priceChanged') && !plain.includes('mission.fleetChanged'));
    assert.ok(changed.includes('mission.priceChanged') && changed.includes('12,5'));
    assert.ok(changed.includes('mission.fleetChanged'));
    assert.ok(tile({ fleetSelected: false }).includes('mission.noFleet'));
    assert.ok(!plain.includes('mission.noFleet'));
});

test('every reader opens a tile on the starmap', () => {
    assert.match(
        tile({}, { manageable: false }),
        /href="&#x2F;starmap\?mission=gold&amp;missionRoute=m1"[^>]*>map\.open/,
    );
});

test('only a manager moves a tile, and not past the ends', () => {
    const buttons = (place) =>
        [...tile({}, place).matchAll(/data-mission-move="(\w+)"( disabled)?/g)].map(
            ([, way, off]) => (off ? `${way} off` : way),
        );

    assert.deepEqual(buttons({}), ['up off', 'down']);
    assert.deepEqual(buttons({ index: 1 }), ['up', 'down off']);
    assert.deepEqual(buttons({ manageable: false }), []);
});

test('what a member typed is escaped in a tile', () => {
    assert.ok(!tile({ name: '<b>x</b>', note: '<i>y</i>' }).match(/<b>|<i>/));
});

test('a plan names its ships by the mission units and marks the own ones', () => {
    const planned = missionRoute(['alpha', 'beta']);
    planned.ships[1].aboard = true;
    const fleet = plannedShips(planned);

    assert.deepEqual(fleet, [
        { name: 'ALPHA · Hull C', own: false },
        { name: 'BETA · Hull C', own: true },
    ]);
    const source = { job: job([], { ships: planned.ships }), choices: { shipName: () => 'type' } };
    assert.ok(shipLabel({ ...source, fleet }, 1).includes('BETA · Hull C'));
    assert.ok(!shipLabel(source, 1).includes('BETA'));
});

test('a new fleet takes every unit that can join, up to ten', () => {
    const units = [
        unit('none', { obstacle: 'NO_SHIP' }),
        ...Array.from({ length: 12 }, (_value, at) => unit(`u${at}`)),
    ];
    const fleet = startingFleet(units, null);

    assert.equal(fleet.size, 10);
    assert.ok(!fleet.has('none'));
    assert.deepEqual(plainFleet(units, fleet)[0], {
        unitId: 'u0',
        startingCapital: null,
        reservedScu: 0,
        quantumDriveId: null,
    });
});

test('a chosen fleet starts with the units of the plan that can still fly', () => {
    const units = [unit('alpha'), unit('beta'), unit('gamma', { obstacle: 'NO_CARGO' })];

    assert.deepEqual([...startingFleet(units, missionRoute(['alpha', 'gamma']))], ['alpha']);
    assert.deepEqual(
        [...startingFleet(units, missionRoute(['alpha'], { fleetSelected: false }))],
        ['alpha', 'beta'],
    );
});

test('the fleet table says why a unit cannot join and offers nothing for it', () => {
    const planned = missionRoute(['alpha']);
    Object.assign(planned.ships[0], { reservedScu: 20, quantumDriveId: 'gone' });
    const markup = String(
        fleetTable([unit('alpha'), unit('beta', { obstacle: 'NO_SHIP' })], planned, new Map()),
    );
    const [alpha, beta] = markup.split('data-fleet-unit="').slice(1);

    assert.ok(alpha.includes(' checked') && alpha.includes('value="20"'));
    assert.ok(alpha.includes('<option value="gone" selected>'));
    assert.ok(beta.includes('refusal.NO_SHIP') && beta.includes(' disabled'));
    assert.ok(!beta.includes('data-fleet-field'));
});

test('a mission without units shows no fleet table', () => {
    assert.equal(String(fleetTable([], missionRoute([]), new Map())), '');
});

test('the buttons that move a route show icons of the sprite', () => {
    const sprite = readFileSync(
        new URL('../src/main/resources/templates/kernel/fragments/icons.html', import.meta.url),
        'utf8',
    );
    const place = { ...PLACE, index: 1, count: 3 };
    const icons = [...String(routeTile(missionRoute([]), place)).matchAll(/href="#([^"]+)"/g)];

    assert.equal(icons.length, 2);
    for (const [, icon] of icons) assert.ok(sprite.includes(`id="${icon}"`), icon);
});

test('a reader sees the ships and stop times without a field', () => {
    const planned = missionRoute(['alpha']);
    planned.ships[0].changes = ['SHIP_SWAPPED'];
    const markup =
        String(plannedFleet(planned)) + stopTimes({ stopOverheads: { city: 12 } }, false);

    assert.ok(markup.includes('mission.change.SHIP_SWAPPED') && markup.includes('>12<'));
    assert.ok(!markup.includes('<input'));
});

/** Stands in for the fields of a form, found by the name each selector carries. */
const fields = (values) => ({
    querySelector: (selector) => {
        const name = /"([^"]+)"/.exec(selector)?.[1] ?? selector;
        return name in values ? values[name] : null;
    },
});

test('the form reads the flying units with their capital, reserve and drive', () => {
    const row = (id, checked, capital) => ({
        getAttribute: () => id,
        ...fields({
            '[data-fleet-flies]': { checked },
            startingCapital: { value: capital },
            reservedScu: { value: '' },
            '[data-fleet-drive]': { value: '' },
        }),
    });
    const form = { querySelectorAll: () => [row('a', true, '5000'), row('b', false, '1')] };

    assert.deepEqual(readFleet(form), [
        { unitId: 'a', startingCapital: 5000, reservedScu: 0, quantumDriveId: null },
    ]);
});

test('the stored pins are set, and a route too long for a search offers none', () => {
    const planned = route([stop('a', [], { pinned: true }), stop('b', [])]);
    const switches = String(pinnedStops({ plan: planned, maxStops: 6 }, 6, null));

    assert.match(switches, /aria-pressed="true" data-mission-pin="a">1 · Terminal a/);
    assert.match(switches, /aria-pressed="false" data-mission-pin="b"/);
    const long = String(pinnedStops({ plan: planned }, 1, null));
    assert.doesNotMatch(long, /data-mission-pin/);
    assert.match(long, /mission\.pins\.long&lt;1/);
});

test('a stored request for more stops than a search plans says how many it plans', () => {
    const plan = route([stop('a', []), stop('b', [])]);
    const line = (maxStops) => String(pinnedStops({ plan, maxStops }, 6, null));

    assert.match(line(7), /data-mission-cut>cut\.maxStops&lt;6/);
    for (const within of [6, null, undefined]) assert.doesNotMatch(line(within), /cut\./);
});

test('the chosen stops take the place of the stored pins, on the route and in its order', () => {
    const planned = route([stop('a', [], { pinned: true }), stop('b', []), stop('c', [])]);

    assert.deepEqual(fixedStops(planned, 6, null), ['a']);
    assert.deepEqual(fixedStops(planned, 6, []), []);
    assert.deepEqual(fixedStops(planned, 6, ['gone', 'c', 'b']), ['b', 'c']);
    assert.deepEqual(fixedStops(planned, 2, ['b']), []);
});

test('an empty stop time is left out, a zero is kept', () => {
    const form = fields({
        'stopOverheads.city': { value: '0' },
        'stopOverheads.outpost': { value: ' ' },
        'convoySurcharges.other': { value: '3' },
    });

    assert.deepEqual(readStopTimes(form), {
        stopOverheads: { city: 0 },
        convoySurcharges: { other: 3 },
    });
});

const ROUTES = {
    units: [unit('alpha', { aboard: true }), unit('beta')],
    routes: [
        { id: 'r1', name: 'First' },
        { id: 'r2', name: 'Second' },
    ],
    chains: [
        {
            unitId: 'alpha',
            links: [
                { routeId: 'r1', ship: 1 },
                { routeId: 'r2', ship: 0 },
            ],
            transfers: [{ fromTerminalName: 'b', toTerminalName: 'c', seconds: 600, metres: 1e9 }],
            seconds: 5400,
        },
        { unitId: 'beta', links: [{ routeId: 'r1', ship: 0 }], transfers: [], seconds: 60 },
    ],
};

test('a crew sees the chain of its own unit only', () => {
    assert.deepEqual(
        ownChains(ROUTES).map(({ unitId }) => unitId),
        ['alpha'],
    );
    assert.deepEqual(crewCards({ ...ROUTES, units: [unit('alpha')] }, new Map()), []);
});

test('the crew card names unit and ship as planned once the mission is over', () => {
    const ship = { unitName: 'Then', shipTypeName: 'Caterpillar' };
    const routes = [{ id: 'r1', name: 'First', ships: [{}, ship] }, ROUTES.routes[1]];
    const title = (frozen) => String(crewCards({ ...ROUTES, routes, frozen }, new Map())[0]);

    assert.ok(title(false).includes('mission.crew.title&lt;ALPHA|Hull C&gt;'));
    assert.ok(title(true).includes('mission.crew.title&lt;Then|Caterpillar&gt;'));
});

test('the crew card lists the cargo of its ship and the empty flight between two routes', () => {
    const plan = route([
        stop('a', [trade('BUY', { scuPerShip: [40, 30] })]),
        stop('b', [trade('SELL', { scuPerShip: [70, 0] })]),
    ]);
    const [card] = crewCards(ROUTES, new Map([['r1', plan]]));
    const markup = String(card);

    assert.ok(markup.includes('Terminal a') && markup.includes('30 SCU'));
    assert.ok(!markup.includes('Terminal b') && !markup.includes('40 SCU'));
    assert.ok(markup.includes('mission.crew.transfer&lt;b|c&gt;'));
    assert.ok(markup.includes('mission.crew.total') && markup.includes('mission.crew.loading'));
});

test('only a computed route can be stored', () => {
    assert.deepEqual(firstRoute(job([route([])])), { jobId: 'job', routeIndex: 0 });
    assert.equal(firstRoute(job([])), null);
    assert.equal(firstRoute(job([route([])], { status: 'FAILED' })), null);
    assert.equal(
        firstRoute(job([], { result: { routes: [route([])], deviations: { computable: false } } })),
        null,
    );
});

/** What a plan of a quarter of an hour shows. */
const FLOWN = { seconds: 900, profitPerHour: 4000 };

test('a tile marks the duration and the rate as estimates', () => {
    const shown = { id: 'r1', name: 'Gold run', title: 'a → b', profit: 1000 };
    const place = { index: 0, count: 1, manageable: false, open: false };

    assert.match(
        String(routeTile({ ...shown, ...FLOWN }, place)),
        /<span>≈\u00a015 min<\/span><span>≈\u00a04\.000 aUEC/,
    );
    assert.match(String(routeTile(shown, place)), /<span>duration\.unknown&lt;.*<span>–/s);
});

test('a tile and an operation tell the cautious profit beside the expected one', () => {
    const shown = { id: 'r1', name: 'Gold run', title: 'a → b', profit: 1000, ...FLOWN };
    const place = { index: 0, count: 1, manageable: false, open: false };
    const inBoth = (route) => [
        String(routeTile(route, place)),
        String(operationRoutes([{ missionId: 'm1', missionName: 'Haul', routes: [route] }])),
    ];

    for (const markup of inBoth({ ...shown, cautiousProfit: 740 })) {
        assert.match(markup, /1\.000 aUEC.*cautious&lt;740 aUEC/s);
    }
    for (const markup of inBoth({ ...shown, cautiousProfit: 1000 })) {
        assert.doesNotMatch(markup, /cautious/);
    }
});

test('an operation links each route to its mission and offers no write', () => {
    const markup = String(
        operationRoutes([
            {
                missionId: 'm1',
                missionName: '<b>Haul</b>',
                routes: [
                    {
                        id: 'r1',
                        name: 'Gold run',
                        title: 'a → b',
                        ships: 2,
                        profit: 1000,
                        ...FLOWN,
                    },
                ],
            },
        ]),
    );

    assert.ok(markup.includes('href="/missions/m1?tab=routes"') && markup.includes('Gold run'));
    assert.ok(!markup.includes('<b>') && !markup.includes('<button'));
    assert.match(markup, /≈\u00a015 min.*≈\u00a04\.000 aUEC/s);
});

test('each stored route has its own address', () => {
    assert.equal(storedRouteUrl('unit', { id: 'u1' }), '/api/proxy/trade-routes/unit/u1');
    assert.equal(
        storedRouteUrl('mission', { id: 'r1', missionId: 'm' }),
        '/api/proxy/missions/m/trade-routes/r1',
    );
});
