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
 * Tests of a stored route on the starmap (REQ-TRADE-187 to REQ-TRADE-193): what the layer draws, what
 * the short list names, and how the page opens, leaves and closes a route.
 */

import assert from 'node:assert/strict';
import { test } from 'node:test';
import { bundleModule, flattenModule } from './flatten-module.mjs';
import { leg, load, route, stop, trade } from './route-harness.mjs';
import { object, open, OVERVIEW, SYSTEM } from './starmap-page-harness.mjs';

const { routeLayer, spotsOf } = load(['map-route-layer'], ['routeLayer', 'spotsOf']);
const { isRouteAddress, mapUrl, readMapRoute, routePageUrl, writeMapRoute } = load(
    ['map-route-address'],
    ['isRouteAddress', 'mapUrl', 'readMapRoute', 'routePageUrl', 'writeMapRoute'],
);

const [ONE, TWO] = [1, 2].map((digit) => `00000000-0000-0000-0000-00000000000${digit}`);

/** Copies a value of another realm. */
const plain = (value) => JSON.parse(JSON.stringify(value));

/** A map that draws some objects and knows others without a position. */
const mapOf = (drawn, undrawn = []) => ({
    objects: new Map([
        ...drawn.map((id) => [id, { id, drawn: true }]),
        ...undrawn.map((id) => [id, { id, drawn: false }]),
    ]),
});

/** A leg over objects, straight unless it says else. */
const over = (ids, kinds = [], extra = {}) =>
    leg({
        points: ids.map((id) => ({ starmapObjectId: id, name: id })),
        sections: ids.slice(1).map((_id, index) => ({
            kind: kinds[index] ?? 'JUMP',
            metres: 1,
            tunnel:
                kinds[index] === 'CROSSING'
                    ? { fromSystemName: 'Stanton', toSystemName: 'Pyro' }
                    : null,
        })),
        ...extra,
    });

/** A stop at a place of the map. */
const at = (id, placeId, extra = {}) => stop(id, [], { placeId, ...extra });

{
    const trip = route([at('a', 'base'), at('b', 'mine'), at('a', 'base')], {
        legs: [over(['base', 'point', 'mine']), over(['mine', 'base'], ['ARC'])],
    });
    const { paths, badges, signs, front, single } = plain(
        routeLayer(trip, mapOf(['base', 'point', 'mine']), false),
    );
    assert.deepEqual(
        paths.map(({ points }) => points),
        [
            ['base', 'point', 'mine'],
            ['mine', 'base'],
        ],
    );
    assert.deepEqual(paths[1].ways, ['arc']);
    assert.deepEqual(
        [...new Set(paths.map(({ state, look }) => `${state} ${look}`))],
        ['planned route'],
    );
    assert.match(paths[0].next, /^map\.stop<2\|/);
    for (const { direct } of paths) {
        assert.match(direct, /^≈\u00a05/, 'a time is an estimate without telling a reason');
    }
    assert.deepEqual(
        badges.map(({ on, text }) => `${on} ${text}`),
        ['base 1', 'mine 2', 'base 3'],
        'each stop of a place has its number',
    );
    assert.deepEqual(signs, []);
    assert.deepEqual([...new Set(front)].sort(), ['base', 'mine', 'point']);
    assert.ok(!single.includes('point'), 'a waypoint gets no marker of its own');

    const muted = plain(routeLayer(trip, mapOf(['base', 'point', 'mine']), true));
    assert.equal(muted.front, undefined, 'nothing steps back while a measurement is in front');
    assert.deepEqual([...new Set(muted.paths.map(({ state }) => state))], ['done']);
}

{
    const stops = [
        at('a', 'base'),
        at('b', 'hidden', { bodyId: 'moon', bodyName: 'Moon' }),
        at('c', 'lost'),
        at('d', 'mine'),
        at('e', 'base', { danger: { value: 3.5 } }),
    ];
    const broken = route(stops, {
        legs: [
            over(['base', null]),
            over([null, null]),
            over([null, 'mine']),
            over(['mine', 'base'], [], { detour: { closed: [], extraMetres: 5 } }),
        ],
        marks: [{ terminalId: 'd', commodityId: 'gold', side: 'SALE' }],
    });
    const model = mapOf(['base', 'moon', 'mine'], ['lost']);
    assert.deepEqual(plain(spotsOf(broken, model)), [
        { on: 'base', exact: true },
        { on: 'moon', exact: false },
        null,
        { on: 'mine', exact: true },
        { on: 'base', exact: true },
    ]);
    const { paths, badges, signs } = plain(routeLayer(broken, model, false));
    assert.deepEqual(
        paths.map(({ points, state }) => `${points.join('-')} ${state}`),
        ['base-moon unknown', 'mine-base planned'],
        'the line is dashed to the body and breaks off at a stop without one',
    );
    assert.deepEqual(
        badges.map(({ text, state }) => `${text} ${state}`),
        ['1 planned', '2 unknown', '4 planned', '5 planned'],
    );
    assert.deepEqual(
        signs.map(({ on }) => on),
        ['mine', 'base', { from: 'mine', to: 'base' }],
        'a mark, a high danger and a detour carry a warning',
    );
}

{
    const old = route([at('a', 'base'), at('b', null, { bodyName: 'Moon' })]);
    assert.equal(spotsOf(old, mapOf(['base', 'moon']))[1], null, 'an old state names no body');
    const unrated = route([at('a', 'base', { danger: null }), at('b', 'mine')]);
    unrated.legs = [over([], [], { gap: 'NO_PATH', seconds: null, metres: null })];
    const { paths, signs } = plain(routeLayer(unrated, mapOf(['base', 'mine']), false));
    assert.deepEqual(signs, [], 'too few reports make no warning');
    assert.deepEqual(
        paths.map(({ points, state }) => `${points.join('-')} ${state}`),
        ['base-mine unknown'],
        'a leg without a known way is dashed',
    );
}

{
    const jump = route([at('a', 'base'), at('b', 'far')], {
        legs: [over(['base', 'gate-1', 'gate-2', 'far'], ['JUMP', 'CROSSING', 'JUMP'])],
    });
    const { paths, single } = plain(
        routeLayer(jump, mapOf(['base', 'gate-1', 'gate-2', 'far']), false),
    );
    assert.deepEqual(paths[0].ways, ['line', 'tunnel', 'line']);
    assert.deepEqual(single, ['base', 'far', 'gate-1', 'gate-2'], 'the gateways stay single');
    assert.match(paths[0].direct, /leg\.jumps\.one<1/);
    const without = plain(routeLayer(jump, mapOf(['base', 'far']), false));
    assert.deepEqual(without.paths[0].points, ['base', 'far']);
    assert.deepEqual(without.paths[0].ways, ['tunnel'], 'a missing gateway leaves the tunnel');
}

{
    const trip = route([at('a', 'base'), at('b', 'mine'), at('c', 'port')], {
        legs: [over(['base', 'mine']), over(['mine', 'port'])],
    });
    const model = mapOf(['base', 'mine', 'port']);
    const drawnAt = (step, muted = false, plan = trip) => {
        const { paths, badges, signs } = plain(routeLayer(plan, model, muted, step));
        return {
            legs: paths.map(({ state }) => state),
            stops: badges.map(({ state }) => state),
            ship: signs.filter(({ sign }) => sign === 'ship').map(({ on }) => on),
        };
    };
    assert.deepEqual(drawnAt(0), {
        legs: ['planned', 'planned'],
        stops: ['current', 'planned', 'planned'],
        ship: ['base'],
    });
    assert.deepEqual(
        drawnAt(1),
        {
            legs: ['current', 'planned'],
            stops: ['done', 'planned', 'planned'],
            ship: [{ from: 'base', to: 'mine' }],
        },
        'on the way the ship stands in the middle of the leg',
    );
    assert.deepEqual(drawnAt(4), {
        legs: ['done', 'done'],
        stops: ['done', 'done', 'current'],
        ship: ['port'],
    });
    assert.deepEqual(
        drawnAt(1, true).legs,
        ['done', 'done'],
        'a measurement in front mutes the flight as well',
    );
    assert.deepEqual(drawnAt(null).ship, [], 'a route nobody flies has no ship');

    const twice = route([at('a', 'base'), at('b', 'base'), at('c', 'lost')], {
        legs: [over(['base', 'base']), over(['base', null])],
    });
    assert.deepEqual(drawnAt(1, false, twice).ship, ['base'], 'a leg within a place has no middle');
    assert.deepEqual(drawnAt(3, false, twice).ship, [], 'nor has one the map cannot draw a ship');
    assert.deepEqual(drawnAt(4, false, twice).ship, [], 'nor a stop it cannot place');

    const unsure = route([at('a', 'base'), at('b', 'mine')], {
        legs: [over([], [], { gap: 'NO_PATH' })],
    });
    assert.deepEqual(
        drawnAt(2, false, unsure).legs,
        ['done'],
        'a leg that is flown is muted, whatever is known of it',
    );
    assert.deepEqual(drawnAt(1, false, unsure).legs, ['unknown']);
}

{
    const mission = { kind: 'mission', id: 'r', missionId: 'm' };
    for (const address of [{ kind: 'saved', id: 'r' }, { kind: 'unit', id: 'r' }, mission]) {
        const [, query] = mapUrl(address).split('?');
        assert.deepEqual(plain(readMapRoute(new URLSearchParams(query))), address);
    }
    assert.equal(readMapRoute(new URLSearchParams('object=x&code=abc')), null);
    assert.deepEqual(plain(writeMapRoute(null)), {});
    assert.equal(routePageUrl(mission), '/missions/m?tab=routes');
    assert.equal(routePageUrl({ kind: 'saved', id: 'r' }), '/trade-routes?saved=r');
    assert.ok(isRouteAddress({ kind: 'unit', id: ONE }));
    assert.ok(isRouteAddress({ kind: 'mission', id: ONE, missionId: TWO }));
    assert.ok(!isRouteAddress({ kind: 'mission', id: ONE, missionId: '..' }));
    assert.ok(!isRouteAddress({ kind: 'saved', id: `../unit/${ONE}` }), 'no other address is read');
}

const VIEW = bundleModule('traderoute/starmap-route.js', {
    '/js/kernel/krt-fetch.js': 'export const krtFetch = window.krtFetch;',
    '/js/kernel/krt-live-sync.js': 'export const krtLiveSync = window.liveSync;',
    '/js/traderoute/rating-report.js': 'export const openReportDialog = () => {};',
    '/js/kernel/toast.js': 'export const showFrontendErrorToast = () => {};',
    '/js/traderoute/flight-layer.js':
        'export const closeFlight = () => {};\nexport const drawOpenFlight = () => {};\nexport const rateOpenFlight = () => false;',
    '/js/traderoute/map-flight-view.js': 'export const openFlightView = () => {};',
    '/js/traderoute/map-mission-flight.js': 'export const missionFlightOnMap = () => {};',
    '/js/traderoute/member-flight.js': 'export const memberFlight = {};',
    '/js/kernel/krt-map-extensions.js':
        'export const extendMap = (start) => window.mapExtensions.push(start);',
});
const ROUTE_TEXTS =
    'window.krtRouteI18n = new Proxy({}, { get: (_t, key) => `${String(key)}<{0}|{1}>` });';

const PLAN = route(
    [
        stop('Lorville', [trade('PURCHASE')], { placeId: 'lorville' }),
        stop('Hidden', [trade('SALE')], {
            placeId: 'hidden',
            bodyId: 'hurston',
            bodyName: 'Hurston',
        }),
        stop('Lost', [], { placeId: null }),
        stop('Twin', [], { placeId: 'twin-a' }),
    ],
    { legs: [over(['lorville', null]), over([null, null]), over([null, 'twin-a'])] },
);

const SUMMARY = { name: 'Morning', snapshotAt: '2026-01-01T00:00:00Z', unit: { id: 'alpha' } };

/** Answers with a stored route. */
const stored = (plan = PLAN, version = 1) =>
    Promise.resolve({ summary: { ...SUMMARY, contentVersion: version }, plan });

/** Refuses a read. */
const refused = (status, code = null) =>
    Promise.reject(Object.assign(new Error('refused'), { status, problem: { code } }));

/** Where the map reads the ratings of today. */
const RATINGS = '/api/proxy/trade-routes/ratings';

/** Opens the page with the route view. */
const openRoute = ({ readRoute = () => stored(), ...options } = {}) =>
    open({
        scripts: [ROUTE_TEXTS, VIEW],
        address: `?unitRoute=${ONE}`,
        readRoute: (url) => (url === RATINGS ? Promise.resolve({}) : readRoute(url)),
        ...options,
    });

const ROUTE = 'starmap-route';
const BODY = 'starmap-route-body';

/** The characters the page writes escaped. */
const ESCAPED = { '&lt;': '<', '&gt;': '>', '&amp;': '&', '&#x2F;': '/' };

/** The short list as a browser reads it. */
const listOf = (page) =>
    page.element(BODY).markup.replace(/&(?:lt|gt|amp|#x2F);/g, (code) => ESCAPED[code]);

{
    const page = await openRoute();
    assert.ok(page.asked.includes(`/api/proxy/trade-routes/unit/${ONE}`));
    assert.equal(page.measured.length, 0, 'opening a route writes nothing');
    assert.equal(page.element(ROUTE).hidden, false);
    assert.match(page.element('starmap-route-title').textContent, /Morning/);
    assert.match(
        page.element('starmap-list-heading').textContent,
        /Stanton/,
        'it opens its system',
    );
    assert.match(page.list(), /lorville/, 'the list shows the places of that system');
    assert.equal(page.visited.length, 1, 'which is no step of the history');
    assert.match(page.visited[0], /unitRoute=0/);
    const markup = listOf(page);
    for (const name of ['Lorville', 'Hidden', 'Lost', 'Twin']) {
        assert.match(markup, new RegExp(`Terminal ${name}`));
    }
    assert.match(markup, /side\.PURCHASE/);
    assert.match(markup, /map\.near<Hurston/);
    assert.match(markup, /map\.nowhere/);
    assert.equal(markup.match(/class="route-leg/g).length, 3, 'also the legs the map cannot draw');
    assert.equal(markup.match(/≈\u00a05/g).length, 3, 'each with a time that is an estimate');
    assert.ok(markup.includes(`href="/trade-routes/unit/${ONE}"`));
    assert.match(page.drawing.markup, /map-badge__text">1 · 2</, 'both stops stand at the planet');
    assert.match(page.drawing.markup, /map-badge__text">4</);

    await page.click(BODY, { mapRouteStop: 'Lorville' });
    assert.match(page.visited.at(-1), /object=lorville.*unitRoute=0/, 'a stop can be chosen');
    assert.equal(page.element('starmap-details').hidden, false);

    const before = page.remembered();
    await page.click(BODY, { mapRouteClose: '' });
    assert.equal(page.element(ROUTE).hidden, true);
    assert.doesNotMatch(page.visited.at(-1), /unitRoute/);
    assert.match(page.visited.at(-1), /object=lorville/, 'the choice stays');
    assert.deepEqual(page.remembered(), before, 'so do filters and layers');
    assert.doesNotMatch(page.drawing.markup, /map-badge/);
    assert.equal(page.element('starmap-stage').focused, 1, 'where Enter chooses nothing');
    assert.equal(page.element('starmap-canvas').focused, 0);
}

{
    const answers = [];
    for (const readRoute of [
        () => refused(403, 'ACCESS_DENIED'),
        () => refused(404, 'NOT_FOUND'),
    ]) {
        const page = await openRoute({ readRoute });
        answers.push(page.element('starmap-message').markup);
        assert.doesNotMatch(page.visited.at(-1), /unitRoute/);
        assert.equal(page.element(ROUTE).hidden, true);
    }
    assert.match(answers[0], /map\.notFound/);
    assert.equal(answers[0], answers[1], 'a foreign and a missing route answer alike');
    const off = await openRoute({ readRoute: () => refused(404, 'TRADE_ROUTES_DISABLED') });
    assert.match(off.element('starmap-message').markup, /map\.off/);
}

{
    let fails = true;
    const page = await openRoute({ readRoute: () => (fails ? refused(500) : stored()) });
    assert.match(page.element('starmap-alerts').markup, /data-map-retry="route"/);
    assert.match(page.visited.at(-1), /unitRoute=0/, 'the address waits for the next try');
    fails = false;
    await page.click('starmap-alerts', { mapRetry: 'route' });
    assert.equal(page.element(ROUTE).hidden, false);
}

{
    const tab = new Map();
    const page = await openRoute({ tab });
    await page.click('starmap-measure-toggle', {});
    assert.equal(page.element(ROUTE).hidden, true, 'a measurement takes the place of the list');
    assert.match(page.drawing.markup, /map-badge[^>]*is-done/, 'and the route steps back');
    await page.click('starmap-crumbs', { mapLevel: '' });
    const again = await openRoute({ tab, ...page.entry() });
    assert.equal(again.element('starmap-measure').hidden, false, 'a reload keeps the measurement');
    assert.match(again.element('starmap-list-heading').textContent, /overview/, 'and the level');
    let fails = true;
    const shaky = await openRoute({
        tab,
        ...page.entry(),
        readRoute: () => (fails ? refused(500) : stored()),
    });
    fails = false;
    await shaky.click('starmap-alerts', { mapRetry: 'route' });
    assert.equal(shaky.element('starmap-measure').hidden, false, 'also when the first read fails');
    await again.click('starmap-measure-toggle', {});
    assert.equal(again.element(ROUTE).hidden, false, 'its end brings the route back');

    await again.click('starmap-measure-toggle', {});
    const other = await openRoute({ tab, address: `?savedRoute=${TWO}` });
    assert.equal(
        other.element('starmap-measure').hidden,
        true,
        'another route ends the measurement',
    );
    assert.equal(other.element(ROUTE).hidden, false);
}

{
    const PYRO = {
        id: 'pyro',
        checksum: 'b',
        tones: {},
        objects: [
            object('pyro-star', 'CELESTIAL_BODY', [0, 0, 0], { body: 'STAR' }),
            object('gate-pyro', 'GATEWAY', [30_000_000, 0, 0]),
            object('ruin', 'STATION', [-30_000_000, 0, 0]),
        ],
    };
    const STANTON = {
        ...SYSTEM,
        objects: [...SYSTEM.objects, object('gate-stanton', 'GATEWAY', [0, 30_000_000, 0])],
    };
    const plan = route(
        [
            stop('Lorville', [], { placeId: 'lorville' }),
            stop('Ruin', [], { placeId: 'ruin', starSystemName: 'Pyro' }),
        ],
        {
            legs: [
                over(
                    ['lorville', 'gate-stanton', 'gate-pyro', 'ruin'],
                    ['JUMP', 'CROSSING', 'JUMP'],
                ),
            ],
        },
    );
    const page = await openRoute({
        readRoute: () => stored(plan),
        overview: () => ({
            ...OVERVIEW,
            systems: [...OVERVIEW.systems, { ...OVERVIEW.systems[0], id: 'pyro', name: 'Pyro' }],
        }),
        readSystem: (url) => Promise.resolve(url.endsWith('/pyro') ? PYRO : STANTON),
    });
    assert.match(page.element('starmap-list-heading').textContent, /overview/);
    assert.match(listOf(page), /map\.via<gate-stanton › gate-pyro/);
    await page.click('starmap-crumbs', { mapLevel: 'stanton' });
    assert.match(
        page.drawing.markup,
        /exitPyro · map\.stop&lt;2/,
        'the way goes on to the next stop',
    );
}

{
    let answer = stored();
    const page = await openRoute({ readRoute: () => answer });
    const room = 'traderoutes-unit:alpha';
    assert.ok(page.rooms.has(room));
    await page.click('starmap-crumbs', { mapLevel: '' });

    answer = stored(route([stop('Lorville', [], { placeId: 'lorville' })]), 2);
    await page.changed(room, ['list']);
    assert.doesNotMatch(listOf(page), /Terminal Twin/, 'a change shows by itself');
    assert.match(page.voice(), /map\.changed/);
    assert.match(page.element('starmap-list-heading').textContent, /overview/, 'the level stays');

    answer = refused(404, 'NOT_FOUND');
    await page.changed(room, ['list']);
    assert.match(page.element('starmap-message').markup, /map\.notFound/, 'a deleted one goes');
    assert.equal(page.element(ROUTE).hidden, true);
    assert.ok(!page.rooms.has(room), 'and its room is left');
}

{
    const page = await openRoute({ address: `?mission=${TWO}&missionRoute=${ONE}` });
    assert.ok(page.asked.includes(`/api/proxy/missions/${TWO}/trade-routes/${ONE}`));
    assert.ok(page.rooms.has(`mission:${TWO}`));
    const strange = await openRoute({ address: '?savedRoute=..%2Funit' });
    assert.ok(!strange.asked.some((url) => url.startsWith('/api/proxy/')));
    assert.match(strange.element('starmap-message').markup, /map\.notFound/);
}

/** The storage of a tab that opened computed routes on the map. */
const tabWith = (extra = {}) =>
    new Map([
        [
            'starmap_tab_routes',
            JSON.stringify({
                routes: [PLAN, route([stop('Other', [], { placeId: 'twin-b' })])],
                names: ['Best', 'Alternative 1'],
                shown: 0,
                name: null,
                page: '/trade-routes/code/R7KQ2M9XPD',
                asked: true,
                ...extra,
            }),
        ],
    ]);

{
    const tab = tabWith();
    const page = await openRoute({ tab, address: '' });
    assert.deepEqual(
        page.asked.filter((url) => url.startsWith('/api/proxy/')),
        [RATINGS],
        'nothing is computed anew',
    );
    assert.equal(page.element(ROUTE).hidden, false);
    assert.match(page.element('starmap-list-heading').textContent, /Stanton/);
    assert.match(listOf(page), /Terminal Lorville/);
    assert.match(listOf(page), /href="\/trade-routes\/code\/R7KQ2M9XPD"/);
    assert.match(listOf(page), /map\.fromPage/);

    await page.click(BODY, { mapRouteChoice: '1' });
    assert.match(listOf(page), /Terminal Other/);
    assert.match(listOf(page), /aria-pressed="true" data-map-route-choice="1"/);
    assert.ok(
        page.visited.every((address) => !/R7KQ2M9XPD|[Rr]oute/.test(address)),
        'neither a link nor the share code stands in the address',
    );

    const again = await openRoute({ tab, address: '' });
    assert.match(listOf(again), /Terminal Other/, 'a reload keeps the shown one');
    await again.click(BODY, { mapRouteClose: '' });
    const closed = await openRoute({ tab, address: '' });
    assert.equal(closed.element(ROUTE).hidden, true, 'a closed one stays closed');
}

{
    const tab = tabWith();
    const page = await openRoute({ tab });
    assert.match(page.element('starmap-route-title').textContent, /Morning/, 'a link comes first');
    const later = await openRoute({ tab, address: '' });
    assert.equal(later.element(ROUTE).hidden, true, 'and one route is open at a time');
    const broken = await openRoute({ tab: tabWith({ shown: 7 }), address: '' });
    assert.equal(broken.element(ROUTE).hidden, true);
}

{
    const other = route([stop('Second', [], { placeId: 'twin-c' })]);
    const readRoute = (url) =>
        url.endsWith('/trade-routes')
            ? Promise.resolve({
                  routes: [
                      { id: ONE, name: 'First run' },
                      { id: TWO, name: 'Second run' },
                  ],
              })
            : stored(url.endsWith(TWO) ? other : PLAN);
    const page = await openRoute({ readRoute, address: `?mission=${TWO}&missionRoute=${ONE}` });
    assert.match(listOf(page), /First run[^]*Second run/);
    await page.click(BODY, { mapRouteChoice: TWO });
    assert.match(listOf(page), /Terminal Second/);
    assert.ok(page.visited.at(-1).includes(`missionRoute=${TWO}`));
    assert.doesNotMatch(page.voice(), /map\.changed/, 'another route is no change of the open one');
}

const HEADING = 'starmap-list-heading';
const MEASURE = 'starmap-measure';
const ALERTS = 'starmap-alerts';

/** Lets every answer that is there arrive. */
const turn = () => new Promise((resolve) => setImmediate(resolve));

/** Goes to the overview as the member does. */
const toOverview = (page) => page.click('starmap-crumbs', { mapLevel: '' });

/** Starts a measurement. */
const measure = (page) => page.click('starmap-measure-toggle', {});

/** A read whose answers the test gives, one after the other. */
const answering = () => {
    const waiting = [];
    return {
        waiting,
        read: () => {
            const answer = Promise.withResolvers();
            waiting.push(answer);
            return answer.promise;
        },
    };
};

test('the same link opened anew opens its system and ends a measurement', async () => {
    const tab = new Map();
    const page = await openRoute({ tab });
    await toOverview(page);
    await measure(page);
    const reloaded = await openRoute({ tab, ...page.entry() });
    assert.equal(reloaded.element(MEASURE).hidden, false, 'a reload keeps it');
    const anew = await openRoute({ tab });
    assert.equal(anew.element(MEASURE).hidden, true);
    assert.equal(anew.element(ROUTE).hidden, false);
    assert.match(anew.element(HEADING).textContent, /Stanton/);
});

test('a first read that failed leaves the opening to the reload', async () => {
    const page = await openRoute({ readRoute: () => refused(500) });
    const again = await openRoute(page.entry());
    assert.match(again.element(HEADING).textContent, /Stanton/);
});

test('coming back to the page of computed routes is no new opening', async () => {
    const tab = tabWith();
    const page = await openRoute({ tab, address: '' });
    assert.match(page.element(HEADING).textContent, /Stanton/);
    const back = await openRoute({ tab, address: '' });
    assert.equal(back.element(ROUTE).hidden, false);
    assert.match(back.element(HEADING).textContent, /overview/);
});

test('a route comes back with its history entry and leaves the level', async () => {
    const page = await openRoute();
    await toOverview(page);
    await page.click(BODY, { mapRouteStop: 'Lorville' });
    await page.click(BODY, { mapRouteClose: '' });
    const steps = page.visited.length;
    await page.back();
    assert.equal(page.element(ROUTE).hidden, false);
    assert.match(page.visited.at(-1), /unitRoute=0/);
    assert.match(page.element(HEADING).textContent, /overview/);
    assert.equal(page.visited.length, steps - 1, 'which adds no entry');
});

test('a step of the history opens nothing anew', async () => {
    const page = await openRoute({ address: '' });
    page.window.history.pushState(null, '', `/starmap?unitRoute=${ONE}`);
    page.window.history.pushState(null, '', '/starmap');
    await measure(page);
    await page.back();
    assert.match(page.element(HEADING).textContent, /overview/);
    assert.equal(page.element(MEASURE).hidden, false);
    await measure(page);
    assert.equal(page.element(ROUTE).hidden, false);
});

test('a late answer of a closed route changes nothing', async () => {
    const { waiting, read } = answering();
    const page = await openRoute({ readRoute: read });
    waiting[0].resolve(await stored());
    await page.rest();
    await page.changed('traderoutes-unit:alpha', ['list']);
    await page.click(BODY, { mapRouteClose: '' });
    waiting[1].resolve(await stored(PLAN, 2));
    await page.rest();
    assert.match(page.voice(), /map\.closed/);
    assert.equal(page.element(ROUTE).hidden, true);
    assert.ok(!page.rooms.has('traderoutes-unit:alpha'));
});

test('a late refusal of the route before does not close the next one', async () => {
    const { waiting, read } = answering();
    const page = await openRoute({
        address: `?savedRoute=${TWO}`,
        readRoute: (url) => (url.endsWith(TWO) ? stored() : read()),
    });
    page.window.history.pushState(null, '', `/starmap?unitRoute=${ONE}`);
    page.window.history.pushState(null, '', `/starmap?savedRoute=${TWO}`);
    await page.back();
    await page.back();
    assert.equal(page.element(ROUTE).hidden, false);
    waiting[0].reject(Object.assign(new Error('gone'), { status: 404 }));
    await page.rest();
    assert.equal(page.element(ROUTE).hidden, false);
    assert.match(page.visited.at(-1), /savedRoute/);
    assert.equal(page.element('starmap-message').markup, '');
});

test('a step of the history takes the message about the entry before with it', async () => {
    const page = await openRoute({
        address: `?savedRoute=${TWO}`,
        readRoute: (url) => (url.endsWith(TWO) ? stored() : refused(404, 'NOT_FOUND')),
    });
    page.window.history.pushState(null, '', `/starmap?unitRoute=${ONE}`);
    page.window.history.pushState(null, '', `/starmap?savedRoute=${TWO}`);
    await page.back();
    assert.match(page.element('starmap-message').markup, /map\.notFound/);
    await page.forward();
    assert.equal(page.element(ROUTE).hidden, false);
    assert.equal(page.element('starmap-message').markup, '');
});
test('a late answer of a left route keeps the measurement and joins no room', async () => {
    const { waiting, read } = answering();
    const page = await openRoute({ address: '', readRoute: read });
    page.window.history.pushState(null, '', `/starmap?unitRoute=${ONE}`);
    page.window.history.pushState(null, '', '/starmap');
    await page.back();
    await page.forward();
    await measure(page);
    waiting[0].resolve(await stored());
    await page.rest();
    assert.equal(page.element(MEASURE).hidden, false);
    assert.ok(!page.rooms.has('traderoutes-unit:alpha'));
});

test('a step while the route is read decides the level', async () => {
    const { waiting, read } = answering();
    const page = await openRoute({ readRoute: read });
    await page.click('starmap-crumbs', { mapLevel: 'stanton' });
    await toOverview(page);
    waiting[0].resolve(await stored());
    await page.rest();
    assert.equal(page.element(ROUTE).hidden, false);
    assert.match(page.element(HEADING).textContent, /overview/);
});

test('an entry the member left while the route was read opens nothing anew', async () => {
    const { waiting, read } = answering();
    const tab = new Map();
    const page = await openRoute({ tab, readRoute: read });
    await page.click('starmap-crumbs', { mapLevel: 'stanton' });
    await toOverview(page);
    waiting[0].resolve(await stored());
    await page.rest();
    await page.back();
    await page.back();
    await measure(page);
    const reloaded = await openRoute({ tab, ...page.entry() });
    assert.equal(reloaded.element(MEASURE).hidden, false);
    assert.match(reloaded.element(HEADING).textContent, /overview/);
});

test('a step on a map without a route marks no entry', async () => {
    const page = await openRoute({ address: '' });
    await page.click('starmap-crumbs', { mapLevel: 'stanton' });
    assert.equal(page.entry().state, null);
});

test('a measurement started while the route is read stays, and so does its level', async () => {
    const { waiting, read } = answering();
    const page = await openRoute({ readRoute: read });
    await measure(page);
    waiting[0].resolve(await stored());
    await page.rest();
    assert.equal(page.element(MEASURE).hidden, false);
    assert.match(page.element(HEADING).textContent, /overview/);
    assert.doesNotMatch(page.voice(), /measure\.ended/);
});

for (const link of [
    `savedRoute=${ONE}`,
    `unitRoute=${ONE}`,
    `mission=${TWO}&missionRoute=${ONE}`,
]) {
    test(`while the tool is off the map opens without ${link} and measures`, async () => {
        const page = await openRoute({
            address: `?${link}`,
            readRoute: () => refused(404, 'TRADE_ROUTES_DISABLED'),
        });
        assert.match(page.element('starmap-message').markup, /map\.off/);
        assert.equal(page.element(ROUTE).hidden, true);
        assert.doesNotMatch(page.visited.at(-1), new RegExp(ONE), 'the address drops the route');
        await page.click('starmap-list', { mapId: 'stanton' });
        await measure(page);
        for (const mapId of ['twin-a', 'lorville']) await page.click('starmap-list', { mapId });
        assert.equal(page.element(MEASURE).hidden, false);
        assert.deepEqual(plain(page.measured.at(-1)), ['twin-a', 'lorville']);
    });
}

test('a measurement from before the opening ends, one begun after it stays', async () => {
    const tab = new Map();
    await measure(await openRoute({ tab }));
    const { waiting, read } = answering();
    const page = await openRoute({ tab, readRoute: read });
    assert.equal(page.element(MEASURE).hidden, false, 'it ends with the answer');
    await toOverview(page);
    const other = answering();
    const second = await openRoute({ tab, readRoute: other.read });
    waiting[0].resolve(await stored());
    await page.rest();
    assert.equal(page.element(MEASURE).hidden, true, 'another level does not keep it');
    await measure(second);
    await measure(second);
    other.waiting[0].resolve(await stored());
    await second.rest();
    assert.equal(second.element(MEASURE).hidden, false);
});

test('computed routes end a measurement of the tab when they open', async () => {
    const tab = new Map();
    await measure(await open({ tab }));
    const page = await openRoute({ tab: new Map([...tab, ...tabWith()]), address: '' });
    assert.equal(page.element(ROUTE).hidden, false);
    assert.equal(page.element(MEASURE).hidden, true);
});

test('the object of the address decides the level', async () => {
    const page = await openRoute({ address: `?object=hurston&unitRoute=${ONE}` });
    assert.match(page.element(HEADING).textContent, /hurston/i);
});

test('a route into a system the map does not draw opens in the overview', async () => {
    const plan = route([
        stop('Lorville', [], { placeId: 'lorville' }),
        stop('Ruin', [], { placeId: 'ruin', starSystemName: 'Pyro' }),
    ]);
    const page = await openRoute({ readRoute: () => stored(plan) });
    assert.equal(page.element(ROUTE).hidden, false);
    assert.match(page.element(HEADING).textContent, /overview/);
});

test('opening and closing a route leaves filters, layers and view', async () => {
    const choices = { view: 'scheme', stars: false, filter: { kinds: { OUTPOST: false } } };
    const plain = await open({ stored: choices });
    const page = await openRoute({ stored: choices });
    assert.deepEqual(page.remembered(), plain.remembered());
    assert.equal(page.layers(), plain.layers());
    assert.equal(page.view(), plain.view());
    await page.click(BODY, { mapRouteClose: '' });
    assert.deepEqual(page.remembered(), plain.remembered());
    assert.equal(page.layers(), plain.layers());
});

test('a saved route follows its changes in the room of the member', async () => {
    let answer = stored();
    const page = await openRoute({
        address: `?savedRoute=${ONE}`,
        readRoute: () => answer,
        prepare: (element) => {
            element(ROUTE).dataset.liveSyncTopic = 'traderoutes:me';
        },
    });
    answer = stored(route([stop('Lorville', [], { placeId: 'lorville' })]), 2);
    await page.changed('traderoutes:me', ['saved']);
    assert.doesNotMatch(listOf(page), /Terminal Twin/);
    assert.match(page.voice(), /map\.changed/);
});

/** Whether the short list is marked as being read. */
const isBusy = (page) => page.element(BODY).getAttribute('aria-busy');

test('the list is busy while its route is read, also when that fails', async () => {
    const { waiting, read } = answering();
    const page = await openRoute({ readRoute: read });
    assert.equal(isBusy(page), 'true');
    waiting[0].resolve(await stored());
    await page.rest();
    assert.equal(isBusy(page), 'false');

    await page.changed('traderoutes-unit:alpha', ['list']);
    assert.equal(isBusy(page), 'true', 'a change of the route is read again');
    waiting[1].reject(Object.assign(new Error('down'), { status: 500 }));
    await page.rest();
    assert.equal(isBusy(page), 'false');
    assert.match(listOf(page), /Terminal Lorville/);
});

test('a route that is gone hands the focus to the map', async () => {
    let answer = stored();
    const page = await openRoute({ readRoute: () => answer });
    page.element(ROUTE).contains = () => true;
    answer = refused(404, 'NOT_FOUND');
    await page.changed('traderoutes-unit:alpha', ['list']);
    assert.equal(page.element('starmap-stage').focused, 1, 'where Enter chooses nothing');
    assert.equal(page.element('starmap-canvas').focused, 0);
});

/** Opens the first of two mission routes; `second` answers for the other one, `list` for both. */
const openMission = ({ second, first = () => stored(), list, ...options }) =>
    openRoute({
        address: `?mission=${TWO}&missionRoute=${ONE}`,
        readRoute: (url) => {
            if (url.endsWith('/trade-routes')) return list();
            return url.endsWith(TWO) ? second() : first();
        },
        ...options,
    });
const RUNS = [
    { id: ONE, name: 'First run' },
    { id: TWO, name: 'Second run' },
];
const runs = (routes = RUNS) => Promise.resolve({ routes });
const SECOND = route([stop('Second', [], { placeId: 'twin-c' })]);

/** Asserts that the first mission route is on screen in every place that names it. */
const showsFirst = (page) => {
    assert.match(listOf(page), /Terminal Lorville/);
    assert.match(listOf(page), new RegExp(`aria-pressed="true" data-map-route-choice="${ONE}"`));
    assert.ok(page.visited.at(-1).includes(`missionRoute=${ONE}`));
};

test('a reload keeps the measurement beside another route of the mission', async () => {
    const tab = new Map();
    const answers = { tab, list: runs, second: () => stored(SECOND) };
    const page = await openMission(answers);
    await page.click(BODY, { mapRouteChoice: TWO });
    await toOverview(page);
    await measure(page);
    const again = await openMission({ ...answers, ...page.entry() });
    assert.equal(again.element(MEASURE).hidden, false);
    assert.match(again.element(HEADING).textContent, /overview/);
});

test('another route of the mission takes its place with its answer', async () => {
    const { waiting, read } = answering();
    const page = await openMission({ list: runs, second: read });
    await page.click(BODY, { mapRouteChoice: TWO });
    showsFirst(page);
    waiting[0].reject(Object.assign(new Error('down'), { status: 500 }));
    await page.rest();
    showsFirst(page);
    assert.match(page.element(ALERTS).markup, /data-map-retry="route"/);
    await page.click(ALERTS, { mapRetry: 'route' });
    waiting[1].resolve(await stored(SECOND));
    await page.rest();
    assert.match(listOf(page), /Terminal Second/);
    assert.match(listOf(page), new RegExp(`aria-pressed="true" data-map-route-choice="${TWO}"`));
    assert.ok(page.visited.at(-1).includes(`missionRoute=${TWO}`));
});

test('the list stays busy until the chosen route is there, not only the names', async () => {
    const { waiting, read } = answering();
    const page = await openMission({ list: runs, second: read });
    assert.equal(isBusy(page), 'false');
    await page.click(BODY, { mapRouteChoice: TWO });
    await page.changed(`mission:${TWO}`, ['routes']);
    assert.equal(isBusy(page), 'true');
    waiting[0].resolve(await stored(SECOND));
    await page.rest();
    waiting[1].resolve(await stored(SECOND));
    await page.rest();
    assert.equal(isBusy(page), 'false');
});

test('the open route of the mission stays when the other one is gone', async () => {
    let list = runs();
    const page = await openMission({ list: () => list, second: () => refused(404, 'NOT_FOUND') });
    list = runs(RUNS.slice(0, 1));
    await page.click(BODY, { mapRouteChoice: TWO });
    assert.equal(page.element(ROUTE).hidden, false);
    assert.match(listOf(page), /Terminal Lorville/);
    assert.ok(page.visited.at(-1).includes(`missionRoute=${ONE}`));
    assert.match(page.element('starmap-message').markup, /map\.notFound/);
    assert.doesNotMatch(listOf(page), /Second run/, 'and the choice is read again');
});

test('a late answer about the route before does not take the new one away', async () => {
    const { waiting, read } = answering();
    let first = () => stored();
    const page = await openMission({
        list: runs,
        first: () => first(),
        second: () => stored(SECOND),
    });
    first = read;
    await page.changed(`mission:${TWO}`, ['routes']);
    await page.click(BODY, { mapRouteChoice: TWO });
    waiting[0].resolve(await stored());
    await page.rest();
    assert.match(listOf(page), /Terminal Second/);
});

test('a flight that starts or ends on an open mission route is read once and is no change of it', async () => {
    let reads = 0;
    const first = () => {
        reads += 1;
        return stored();
    };
    const page = await openMission({ list: runs, first });
    const hearers = [...page.rooms.get(`mission:${TWO}`)];
    for (const section of ['routes', 'flight']) {
        hearers.forEach(({ onChanged }) => onChanged([section]));
    }
    await page.changed(`mission:${TWO}`, ['routes', 'flight']);
    assert.equal(reads, 2, 'at the opening and for all signals together');
    assert.doesNotMatch(page.voice(), /map\.changed/);
    showsFirst(page);
});

test('choosing the open route again gives the other one up', async () => {
    const { waiting, read } = answering();
    const page = await openMission({ list: runs, second: read });
    await page.click(BODY, { mapRouteChoice: TWO });
    await page.click(BODY, { mapRouteChoice: ONE });
    waiting[0].resolve(await stored(SECOND));
    await page.rest();
    showsFirst(page);
});

test('choosing the open route again ends the wait for the other one', async () => {
    const { read } = answering();
    const page = await openMission({ list: runs, second: read });
    await page.click(BODY, { mapRouteChoice: TWO });
    assert.equal(isBusy(page), 'true');
    await page.click(BODY, { mapRouteChoice: ONE });
    assert.equal(isBusy(page), 'false');
});

test('a route pressed while the list of the mission changes is the one that opens', async () => {
    let list = runs();
    const page = await openMission({ list: () => list, second: () => stored(SECOND) });
    const [, key] = listOf(page).match(/data-map-route-choice="([^"]*)">Second run/);
    const release = page.hold(BODY, { mapRouteChoice: key });
    list = runs([RUNS[1], RUNS[0]]);
    await page.changed(`mission:${TWO}`, ['routes']);
    assert.match(listOf(page), /First run[^]*Second run/, 'the pressed list stays');
    await release();
    assert.match(listOf(page), /Second run[^]*First run/);
    assert.match(listOf(page), /Terminal Second/);
});

test('a change while another route is chosen reaches that route too', async () => {
    const { waiting, read } = answering();
    const page = await openMission({ list: runs, second: read });
    await page.click(BODY, { mapRouteChoice: TWO });
    await page.changed(`mission:${TWO}`, ['routes']);
    waiting[0].resolve(await stored());
    await page.rest();
    assert.equal(waiting.length, 2, 'the answer may be from before the change');
    waiting[1].resolve(await stored(SECOND, 2));
    await page.rest();
    assert.match(listOf(page), /Terminal Second/);
});

/** A route somebody deleted. */
const gone = () => Object.assign(new Error('gone'), { status: 404 });

test('the open route stays when the chosen one is deleted while it is read', async () => {
    const { waiting, read } = answering();
    const page = await openMission({ list: runs, second: read });
    await page.click(BODY, { mapRouteChoice: TWO });
    await page.changed(`mission:${TWO}`, ['routes']);
    waiting[0].reject(gone());
    await page.rest();
    for (const { reject } of waiting.slice(1)) reject(gone());
    await page.rest();
    assert.equal(page.element(ROUTE).hidden, false);
    showsFirst(page);
    assert.match(page.element('starmap-message').markup, /map\.notFound/);
    assert.equal(waiting.length, 1, 'nobody asks for the deleted route again');
});

test('a later answer about a chosen route that was gone does not reach the open one', async () => {
    const { waiting, read } = answering();
    const page = await openMission({ list: runs, second: read });
    await page.click(BODY, { mapRouteChoice: TWO });
    await page.changed(`mission:${TWO}`, ['routes']);
    waiting[0].reject(gone());
    await page.rest();
    const answer = await stored(SECOND);
    for (const { resolve } of waiting.slice(1)) resolve(answer);
    await page.rest();
    showsFirst(page);
});

/**
 * Opens the first mission route, chooses the second and loses the first meanwhile. The list of the
 * mission leaves it out, once it is there.
 */
const loseFirst = async (second, list = () => runs(RUNS.slice(1))) => {
    let first = () => stored();
    let routes = runs;
    const page = await openMission({ list: () => routes(), second, first: () => first() });
    await page.click(BODY, { mapRouteChoice: TWO });
    routes = list;
    first = () => refused(404, 'NOT_FOUND');
    await page.changed(`mission:${TWO}`, ['routes']);
    assert.equal(page.element(ROUTE).hidden, false);
    assert.equal(page.element('starmap-message').markup, '');
    return page;
};

test('the chosen route takes the place of an open one that is gone', async () => {
    const { waiting, read } = answering();
    const page = await loseFirst(read);
    const answer = await stored(SECOND);
    for (const { resolve } of waiting) resolve(answer);
    await page.rest();
    assert.match(listOf(page), /Terminal Second/);
    assert.equal(page.element(ROUTE).hidden, false);
});

test('the open route is reported gone when it is chosen before the new list is there', async () => {
    const page = await loseFirst(() => refused(500), answering().read);
    assert.match(page.element(ALERTS).markup, /data-map-retry="route"/);
    await page.click(BODY, { mapRouteChoice: ONE });
    assert.match(page.element('starmap-message').markup, /map\.notFound/);
    assert.equal(page.element(ROUTE).hidden, true);
});

test('the open route is reported gone once the chosen one is gone too', async () => {
    const { waiting, read } = answering();
    const page = await loseFirst(read);
    for (const { reject } of waiting) reject(gone());
    await page.rest();
    assert.match(page.element('starmap-message').markup, /map\.notFound/);
    assert.equal(page.element(ROUTE).hidden, true);
});

test('a route closed during a choice stays closed without a word', async () => {
    const { waiting, read } = answering();
    const page = await openMission({ list: runs, second: read });
    await page.click(BODY, { mapRouteChoice: TWO });
    await page.click(BODY, { mapRouteClose: '' });
    waiting[0].reject(gone());
    await page.rest();
    assert.equal(page.element(ROUTE).hidden, true);
    assert.equal(page.element('starmap-message').markup, '');
});

test('the routes of the mission follow its changes', async () => {
    let list = runs();
    const page = await openMission({ list: () => list, second: () => stored(SECOND) });
    list = runs([RUNS[0], { id: TWO, name: 'Renamed run' }]);
    await page.changed(`mission:${TWO}`, ['routes']);
    assert.match(listOf(page), /Renamed run/);
});

test('late names of a mission that was left do not reach the page', async () => {
    const { krtFetch, StoredOnMap } = load(['map-route-stored'], ['krtFetch', 'StoredOnMap']);
    const { MapRead } = new Function(
        `${flattenModule('starmap/starmap-read.js')} return { MapRead };`,
    )();
    const { waiting, read } = answering();
    krtFetch.getJson = (url) => (url.endsWith('/trade-routes') ? read() : stored());
    let drawn = 0;
    const opened = new StoredOnMap(
        { kind: 'mission', id: ONE, missionId: TWO },
        { join: () => () => {}, reading: (...parts) => new MapRead(...parts) },
        undefined,
        {
            onState: () => (drawn += 1),
            onReady() {},
            onLost() {},
            onChanged() {},
        },
    );
    opened.load();
    await turn();
    const [{ resolve }] = waiting;
    opened.leave();
    const before = drawn;
    resolve({ routes: RUNS });
    await turn();
    assert.equal(drawn, before);
});
