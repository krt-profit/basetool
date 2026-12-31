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
 * Tests of the ratings in the place details of the starmap (REQ-TRADE-196): who sees them, what they
 * say and how a member reports.
 */

import assert from 'node:assert/strict';
import { test } from 'node:test';
import { bundleModule } from './flatten-module.mjs';
import { route, stop, trade } from './route-harness.mjs';
import { object, open, OVERVIEW, SYSTEM } from './starmap-page-harness.mjs';

const VIEW = bundleModule('traderoute/starmap-route.js', {
    '/js/kernel/krt-fetch.js': 'export const krtFetch = window.krtFetch;',
    '/js/kernel/krt-html.js': `export const krtHtml = (...parts) => window.krtHtml(...parts);
krtHtml.set = (...parts) => window.krtHtml.set(...parts);`,
    '/js/kernel/krt-live-sync.js': 'export const krtLiveSync = window.liveSync;',
    '/js/kernel/toast.js': 'export const showFrontendErrorToast = () => {};',
    '/js/traderoute/flight-layer.js': `
import { StopRatings } from '/js/traderoute/rating-objects.js';
import { RouteRatings } from '/js/traderoute/route-ratings.js';
export const closeFlight = () => {};
export const rateOpenFlight = () => {
    void window.flightRatings?.refresh();
    return Boolean(window.flightRatings);
};
export const drawOpenFlight = () => window.flightRatings?.redraw();
Object.assign(window, { RouteRatings, StopRatings });`,
    '/js/traderoute/map-flight-view.js': 'export const openFlightView = () => {};',
    '/js/traderoute/map-mission-flight.js':
        'export const missionFlightOnMap = () => {};\nexport const readFlightsOnReturn = () => {};',
    '/js/traderoute/member-flight.js': 'export const memberFlight = {};',
    '/js/kernel/krt-map-extensions.js':
        'export const extendMap = (start) => window.mapExtensions.push(start);',
    '/js/traderoute/rating-report.js':
        'export const openReportDialog = (...asked) => window.reports.push(asked);',
});
const SETUP = `window.reports = [];
window.krtRouteI18n = new Proxy({}, { get: (_t, key) => \`\${String(key)}<{0}|{1}>\` });`;

const RATINGS = '/api/proxy/trade-routes/ratings';
const STATE = '/api/proxy/trade-routes/state';
const BODY = 'starmap-details-body';
const HEAD = 'starmap-details-head';

const DANGER = { scale: 'DANGER', placeId: 'market' };
const BUGS = { scale: 'BUGS', terminalId: 'tdd' };
const GOLD = { scale: 'AVAILABILITY', terminalId: 'tdd', commodityId: 'gold', side: 'PURCHASE' };
const aggregate = (rated, value) => ({
    object: rated,
    value,
    members: 4,
    ageDays: 2,
});

const ANSWER = {
    ratings: [aggregate(DANGER, 3.5), aggregate(BUGS, 2), aggregate(GOLD, 85)],
    own: [{ object: BUGS, value: 4, reportedAt: new Date().toISOString() }],
    reportable: [GOLD, { ...GOLD, commodityId: 'untraded' }],
    rules: [],
    places: ['market', 'bazaar'],
    terminals: ['tdd', 'market', 'bazaar'],
};

/** Refuses a read. */
const refused = (status) => Promise.reject(Object.assign(new Error('refused'), { status }));

/** Opens the page over a market and an outpost without a terminal. */
const openMarket = ({ readRoute, readState = () => Promise.resolve(true), ...options }) =>
    open({
        scripts: [SETUP, VIEW],
        overview: () => OVERVIEW,
        readSystem: () =>
            Promise.resolve({
                ...SYSTEM,
                objects: [
                    ...SYSTEM.objects,
                    object('market', 'STATION', [0, 7_000_000, 0], { tradeCount: 1 }),
                    object('camp', 'OUTPOST', [0, 9_000_000, 0], { tradeCount: 0 }),
                ],
            }),
        readPlace: (what) =>
            Promise.resolve(
                what === 'market/trade'
                    ? {
                          terminals: [
                              {
                                  id: 'tdd',
                                  name: 'TDD',
                                  offers: [
                                      { materialId: 'gold', name: 'Gold', buyPrice: 5 },
                                      { materialId: 'tin', name: 'Tin', sellPrice: 6 },
                                  ],
                              },
                          ],
                      }
                    : {},
            ),
        readRoute: (url) => (url === STATE ? readState() : readRoute(url)),
        readObject: (id) => Promise.resolve({ id, systemId: 'stanton' }),
        address: '?object=market&tab=trade',
        ...options,
    });

/** The requests for ratings. */
const reads = (page) => page.asked.filter((url) => url.startsWith(RATINGS));

/** Opens a map whose route switch was off or unavailable when rendered. */
const inactive = (element) => {
    element('starmap-route').dataset.ratingsEnabled = 'false';
};

/** What the page shows of the ratings. */
const shown = (page) => page.element(HEAD).markup + page.element(BODY).markup;

{
    const page = await openMarket({ readRoute: () => Promise.resolve(ANSWER) });
    assert.match(page.element(HEAD).markup, /rating\.danger[^]*3,5/);
    assert.match(
        page.element(HEAD).markup,
        /href="&#x2F;trade-routes&#x2F;ratings&#x2F;places&#x2F;market"/,
    );
    const { markup } = page.element(BODY);
    assert.match(markup, /rating\.bugs[^]*<strong>2</);
    assert.match(markup, /marker\.own/, 'the own report stands beside them');
    assert.match(markup, /scale\.AVAILABILITY[^·]*· report\.side\.PURCHASE[^]*85.%/);
    assert.doesNotMatch(markup, /rating\.availability/, 'a text with a value names no row');
    assert.match(markup, /report\.side\.SALE[^]*rating\.none/, 'a side without a report says so');
    assert.ok(reads(page).at(-1).endsWith('?terminalId=tdd'));

    await page.click(BODY, { mapReport: 'tdd' });
    const [[title, asks, onSent]] = page.window.reports;
    assert.match(title, /report\.title\.stop/);
    assert.deepEqual(
        JSON.parse(JSON.stringify(asks.map(({ objects }) => objects))),
        [[DANGER], [BUGS], [GOLD]],
        'the dialog offers every scale and only what the terminal trades',
    );
    assert.match(asks[2].nameOf(asks[2].objects[0]), /^Gold · report\.side\.PURCHASE/);
    const before = reads(page).length;
    onSent();
    await page.rest();
    assert.equal(reads(page).length, before + 1, 'a sent report is read at once');

    await page.changed('traderoutes-data', ['data']);
    assert.equal(reads(page).length, before + 2, 'new data shows by itself');
}

test('a map without the required role never joins the ratings room', async () => {
    const page = await openMarket({
        prepare: (element) => {
            delete element('starmap-route').dataset.ratingsEnabled;
        },
        readRoute: () => Promise.resolve(ANSWER),
    });
    page.tabShown(true);
    await page.rest();
    assert.equal(page.rooms.has('traderoutes-data'), false);
    assert.equal(page.asked.includes(STATE), false);
    assert.deepEqual(reads(page), []);
    assert.match(page.element(BODY).markup, /Gold/);
});

test('a map opened without the tool checks the switch before asking for ratings', async () => {
    let enabled = false;
    const page = await openMarket({
        prepare: inactive,
        readState: () => Promise.resolve(enabled),
        readRoute: () => Promise.resolve(ANSWER),
    });
    page.tabShown(true);
    await page.reconnected('traderoutes-data');
    await page.changed('traderoutes-data', ['data']);
    assert.ok(page.asked.includes(STATE));
    assert.deepEqual(reads(page), []);
    assert.doesNotMatch(shown(page), /rating\./);
    assert.match(page.element(BODY).markup, /Gold/);
    enabled = true;
    page.tabShown(true);
    await page.rest();
    assert.equal(reads(page).length, 1);
    assert.match(page.element(HEAD).markup, /rating\.danger[^]*3,5/);
    await page.reconnected('traderoutes-data');
    assert.equal(reads(page).length, 2);
});

test('opening a place again confirms the switch once for all pending ratings', async () => {
    const state = Promise.withResolvers();
    const page = await openMarket({
        prepare: inactive,
        address: '?object=camp',
        readState: () => state.promise,
        readRoute: () => Promise.resolve(ANSWER),
    });
    await page.click('starmap-list', { mapId: 'market' });
    assert.ok(page.asked.includes(STATE));
    page.tabShown(true);
    await page.rest();
    assert.equal(page.asked.filter((url) => url === STATE).length, 1);
    assert.deepEqual(reads(page), []);
    state.resolve(true);
    await page.rest();
    assert.equal(reads(page).length, 1);
    assert.match(page.element(HEAD).markup, /rating\.danger[^]*3,5/);
});

test('a failed switch read waits for another interaction and never probes ratings', async () => {
    let up = false;
    const page = await openMarket({
        prepare: inactive,
        readState: () => (up ? Promise.resolve(true) : refused(503)),
        readRoute: () => Promise.resolve(ANSWER),
    });
    assert.deepEqual(reads(page), []);
    assert.equal(page.asked.filter((url) => url === STATE).length, 1);
    up = true;
    await page.click('starmap-list', { mapId: 'camp' });
    await page.click('starmap-list', { mapId: 'market' });
    assert.match(page.element(HEAD).markup, /rating\.danger[^]*3,5/);
});

for (const status of [403, 404]) {
    test(`a ${status} refusal survives reopening a place and a report in another tab`, async () => {
        const page = await openMarket({
            prepare: (element) => {
                element('starmap-route').dataset.liveSyncTopic = 'traderoutes:me';
            },
            readRoute: () => refused(status),
            readState: () => Promise.resolve(true),
        });
        assert.doesNotMatch(shown(page), /rating\./);
        assert.match(page.element(BODY).markup, /Gold/, 'the prices stand as before');
        const asked = reads(page).length;
        await page.click('starmap-list', { mapId: 'camp' });
        await page.click('starmap-list', { mapId: 'market' });
        await page.changed('traderoutes:me', ['reports']);
        assert.equal(reads(page).length, asked, 'a refused member is not asked for again');
        assert.equal(page.asked.includes(STATE), false);
    });
}

{
    let answer = Promise.resolve(ANSWER);
    const page = await openMarket({ readRoute: () => answer });
    answer = refused(404);
    await page.changed('traderoutes-data', ['data']);
    assert.doesNotMatch(
        page.element(HEAD).markup + page.element(BODY).markup,
        /rating\./,
        'switching the tool off takes them away',
    );
}

{
    const page = await openMarket({
        readRoute: () => Promise.resolve(ANSWER),
        address: '?object=camp',
    });
    assert.equal(reads(page).length, 0, 'a place without a terminal reads none');
    assert.doesNotMatch(page.element(HEAD).markup, /rating\./);
}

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

/** A terminal that sells gold. */
const seller = (id) => ({
    terminals: [{ id, name: id, offers: [{ materialId: 'gold', name: 'Gold', buyPrice: 5 }] }],
});

/** A star system with some places that trade. */
const trading = (...objects) => ({
    readSystem: () => Promise.resolve({ ...SYSTEM, objects: [...SYSTEM.objects, ...objects] }),
});
const MARKETS = trading(
    object('market', 'STATION', [0, 7_000_000, 0], { tradeCount: 1 }),
    object('bazaar', 'STATION', [0, 9_000_000, 0], { tradeCount: 1 }),
);

/** A storage of a tab that holds a route over the market, as rated when a page computed it. */
const tabRoute = () => {
    const danger = aggregate(DANGER, 4.5);
    const stops = [
        stop('tdd', [trade('PURCHASE', { availability: aggregate(GOLD, 85) })], {
            placeId: 'market',
            danger,
            bugs: aggregate(BUGS, 2),
        }),
        stop('lost', [], { danger }),
    ];
    const kept = {
        routes: [route(stops)],
        names: ['Best'],
        shown: 0,
        name: null,
        page: '/',
        asked: true,
    };
    return new Map([['starmap_tab_routes', JSON.stringify(kept)]]);
};

/** A saved route. */
const SAVED = '00000000-0000-0000-0000-000000000001';

/** The route the map lists. */
const listed = (page) => page.element('starmap-route-body').markup;

test('the map keeps the routes of the tab without the combined ratings', async () => {
    const tab = tabRoute();
    const page = await openMarket({ tab, address: '', readRoute: () => refused(500) });
    assert.match(listed(page), /Terminal tdd/);
    assert.doesNotMatch(listed(page), /map\.danger/, 'nor does it show what an older entry holds');
    const text = tab.get('starmap_tab_routes');
    assert.match(text, /Terminal tdd/);
    assert.doesNotMatch(text, /danger|bugs|availability/);
});

test('a route of the tab warns of the danger of today, and of none before it is read', async () => {
    const tab = tabRoute();
    await openMarket({ tab, address: '', readRoute: () => refused(500) });
    for (const [ratings, warned] of [
        [[aggregate(DANGER, 4)], 1],
        [[aggregate(DANGER, 3)], 0],
        [[], 0],
    ]) {
        const { waiting, read } = answering();
        const page = await openMarket({ tab, address: '', readRoute: read });
        assert.match(listed(page), /Terminal tdd/);
        assert.doesNotMatch(listed(page), /map\.danger/);
        for (const answer of waiting) answer.resolve({ ...ANSWER, ratings });
        await page.rest();
        assert.equal(listed(page).match(/map\.danger/g)?.length ?? 0, warned);
        assert.doesNotMatch(tab.get('starmap_tab_routes'), /danger/);
    }
});

/** What the routes on the map can be: one of the tab, or a stored one the server hands out. */
const OPENINGS = {
    tab: () => ({ tab: tabRoute(), address: '' }),
    stored: () => ({ address: `?savedRoute=${SAVED}` }),
};

/** Opens the map on a route over the market, stored with a danger, whose ratings a test answers. */
const openRated = (kind, readRated, danger = null, options = {}) =>
    openMarket({
        ...OPENINGS[kind](),
        ...options,
        readRoute: (url) =>
            url.startsWith(RATINGS)
                ? readRated()
                : Promise.resolve({
                      summary: { name: 'Morning', contentVersion: 1 },
                      plan: route([stop('tdd', [], { placeId: 'market', danger })]),
                  }),
    });

/** An answer with a high danger at the market. */
const DANGEROUS = { ...ANSWER, ratings: [aggregate(DANGER, 4)] };

test('reopening a route retries an unavailable switch once across redraws', async () => {
    let up = false;
    const page = await openRated('stored', () => Promise.resolve(DANGEROUS), null, {
        prepare: inactive,
        readState: () => (up ? Promise.resolve(true) : refused(503)),
    });
    await page.click('starmap-list', { mapId: 'camp' });
    assert.equal(page.asked.filter((url) => url === STATE).length, 1);
    assert.deepEqual(reads(page), []);
    await page.click('starmap-route-body', { mapRouteClose: '' });
    up = true;
    await page.back();
    assert.equal(page.asked.filter((url) => url === STATE).length, 2);
    assert.equal(reads(page).length, 1);
    assert.match(listed(page), /map\.danger/);
});

for (const kind of Object.keys(OPENINGS)) {
    test(`a ${kind} route on the map warns once a later read of the ratings gets an answer`, async () => {
        for (const later of [
            (page) => page.pass(5),
            (page) => page.changed('traderoutes-data', ['data']),
            async (page) => {
                page.tabShown(true);
                await page.rest();
            },
            async (page) => {
                page.online();
                await page.rest();
            },
        ]) {
            let answer = refused(503);
            const page = await openRated(kind, () => answer);
            assert.doesNotMatch(listed(page), /map\.danger/);
            answer = Promise.resolve(DANGEROUS);
            await later(page);
            assert.match(listed(page), /map\.danger/);
        }
    });

    test(`a ${kind} route on the map and the place beside it say the same after new data`, async () => {
        let ratings = [aggregate(DANGER, 4)];
        const page = await openRated(kind, () => Promise.resolve({ ...ANSWER, ratings }));
        await page.click('starmap-list', { mapId: 'market' });
        assert.match(listed(page), /map\.danger/);
        assert.match(page.element(HEAD).markup, /rating\.danger[^]*<strong>4/);
        const before = reads(page).length;
        ratings = [];
        await page.changed('traderoutes-data', ['data']);
        assert.doesNotMatch(listed(page), /map\.danger/);
        assert.match(page.element(HEAD).markup, /rating\.danger[^]*rating\.none/);
        assert.equal(reads(page).length, before + 1, 'one read serves both');
    });
}

test('ratings that nobody answers are read again after a while', async () => {
    let answer = new Promise(() => {});
    const page = await openRated('tab', () => answer);
    answer = Promise.resolve(DANGEROUS);
    await page.pass(10);
    await page.pass(5);
    assert.match(listed(page), /map\.danger/);
});

test('ratings nobody looks at are not read, and are not shown later as they were', async () => {
    let answer = Promise.resolve(DANGEROUS);
    const page = await openRated('tab', () => answer);
    await page.click('starmap-route-body', { mapRouteClose: '' });
    const before = reads(page).length;
    await page.changed('traderoutes-data', ['data']);
    page.tabShown(true);
    await page.rest();
    assert.equal(reads(page).length, before);
    answer = new Promise(() => {});
    await page.click('starmap-list', { mapId: 'market' });
    assert.equal(reads(page).length, before + 1);
    assert.doesNotMatch(page.element(HEAD).markup, /rating\./);
});

test('a refusal does not bring back the danger the route came with', async () => {
    let answer = Promise.resolve({ ...ANSWER, ratings: [] });
    const page = await openRated('stored', () => answer, aggregate(DANGER, 4));
    assert.doesNotMatch(listed(page), /map\.danger/);
    answer = refused(403);
    await page.changed('traderoutes-data', ['data']);
    assert.doesNotMatch(listed(page), /map\.danger/);
    answer = refused(503);
    await page.changed('traderoutes-data', ['data']);
    assert.doesNotMatch(listed(page), /map\.danger/);
});

test('a stored route that comes back after new data warns by its own danger until the read ends', async () => {
    const harmless = { ...ANSWER, ratings: [] };
    let answer = Promise.resolve(harmless);
    const page = await openRated('stored', () => answer, aggregate(DANGER, 4));
    assert.doesNotMatch(listed(page), /map\.danger/);
    await page.click('starmap-list', { mapId: 'camp' });
    await page.click('starmap-route-body', { mapRouteClose: '' });
    await page.changed('traderoutes-data', ['data']);
    const late = Promise.withResolvers();
    answer = late.promise;
    await page.back();
    assert.match(listed(page), /map\.danger/);
    late.resolve(harmless);
    await page.rest();
    assert.doesNotMatch(listed(page), /map\.danger/);
});

test('a place that is opened again reads its ratings again and shows the held ones meanwhile', async () => {
    let answer = Promise.resolve(DANGEROUS);
    const page = await openMarket({ readRoute: () => answer });
    await page.click('starmap-list', { mapId: 'camp' });
    const before = reads(page).length;
    const late = Promise.withResolvers();
    answer = late.promise;
    await page.click('starmap-list', { mapId: 'market' });
    assert.ok(reads(page).length > before);
    assert.match(page.element(HEAD).markup, /rating\.danger[^]*<strong>4/);
    late.resolve({ ...ANSWER, ratings: [] });
    await page.rest();
    assert.match(page.element(HEAD).markup, /rating\.danger[^]*rating\.none/);
});

test('what a read under way covers is not asked for twice', async () => {
    const { waiting, read } = answering();
    const page = await openRated('tab', read);
    assert.equal(waiting.length, 1);
    await page.click('starmap-list', { mapId: 'market' });
    assert.equal(waiting.length, 1);
    waiting[0].resolve(DANGEROUS);
    await page.rest();
    assert.match(page.element(HEAD).markup, /rating\.danger[^]*<strong>4/);
});

test('a sent report shows at once as the own one', async () => {
    let own = [];
    const page = await openMarket({ readRoute: () => Promise.resolve({ ...ANSWER, own }) });
    assert.doesNotMatch(shown(page), /marker\.own/);
    await page.click(BODY, { mapReport: 'tdd' });
    const [[, , onSent]] = page.window.reports;
    const reportedAt = new Date().toISOString();
    own = [
        { object: DANGER, value: 5, reportedAt },
        { object: BUGS, value: 4, reportedAt },
        { object: GOLD, value: 50, reportedAt },
    ];
    onSent();
    await page.rest();
    assert.match(page.element(HEAD).markup, /marker\.own[^]*scale\.DANGER\.5/);
    assert.match(page.element(BODY).markup, /marker\.own[^]*scale\.BUGS\.4/);
    assert.match(page.element(BODY).markup, /marker\.own[^]*scale\.AVAILABILITY\.50/);
});

test('a report sent elsewhere shows by itself', async () => {
    let own = [];
    const page = await openMarket({
        readRoute: () => Promise.resolve({ ...ANSWER, own }),
        prepare: (element) => {
            element('starmap-route').dataset.liveSyncTopic = 'traderoutes:me';
        },
    });
    own = [{ object: BUGS, value: 4, reportedAt: new Date().toISOString() }];
    await page.changed('traderoutes:me', ['reports']);
    assert.match(shown(page), /marker\.own/);
});

/**
 * Opens the ratings of a flight view over the map, planned with a danger at the market, and tells which
 * danger was drawn last.
 */
const openFlightRatings = async (page, danger, readRated) => {
    const { RouteRatings } = page.window;
    const planned = route([stop('tdd', [], { placeId: 'market', danger })]);
    let drawn;
    const draw = () => {
        drawn = ratings.complete(planned).stops[0].danger?.value;
    };
    const ratings = new RouteRatings(
        { addEventListener() {} },
        { terminal: (id) => ({ id, placeId: 'market' }) },
        { read: async () => new page.window.StopRatings(await readRated()), report() {} },
        draw,
    );
    ratings.follow(planned.stops, { asked: 0 });
    draw();
    page.window.flightRatings = ratings;
    await page.rest();
    return () => drawn;
};

for (const [name, signal] of Object.entries({
    'new data': (page) => page.changed('traderoutes-data', ['data']),
    'a report elsewhere': (page) => page.changed('traderoutes:me', ['reports']),
    'a gap in the connection': (page) => page.reconnected('traderoutes:me'),
    'the return to the page': async (page) => {
        page.tabShown(true);
        await page.rest();
    },
})) {
    test(`${name} makes an open flight read its ratings again while the map shows none`, async () => {
        let rated = Promise.resolve({ ...ANSWER, ratings: [aggregate(DANGER, 3)] });
        const page = await openMarket({
            readRoute: () => Promise.resolve(ANSWER),
            address: '?object=camp',
            prepare: (element) => {
                element('starmap-route').dataset.liveSyncTopic = 'traderoutes:me';
            },
        });
        const danger = await openFlightRatings(page, aggregate(DANGER, 4), () => rated);
        assert.equal(danger(), 3);
        const late = Promise.withResolvers();
        rated = late.promise;
        await signal(page);
        assert.equal(danger(), 3, 'what was read shows until the answer comes');
        late.reject(new Error('down'));
        await page.rest();
        assert.equal(danger(), 3, 'and stays without one');
        rated = Promise.resolve({ ...ANSWER, ratings: [aggregate(DANGER, 2)] });
        await signal(page);
        assert.equal(danger(), 2);
        assert.equal(reads(page).length, 0, 'the map itself reads none');
    });
}

for (const [name, later, left] of [
    ['a refusal', () => refused(403), undefined],
    ['an answer without the rating', () => Promise.resolve({ ...ANSWER, ratings: [] }), undefined],
    ['another danger', () => Promise.resolve({ ...ANSWER, ratings: [aggregate(DANGER, 2)] }), 2],
]) {
    test(`${name} the map reads last shows in the open flight at once`, async () => {
        let answer = Promise.resolve(ANSWER);
        const page = await openMarket({ readRoute: () => answer });
        const danger = await openFlightRatings(page, aggregate(DANGER, 4), () => refused(503));
        assert.equal(danger(), 3.5);
        const late = Promise.withResolvers();
        answer = late.promise;
        await page.changed('traderoutes-data', ['data']);
        assert.equal(danger(), 3.5, 'the read of the flight ends first');
        late.resolve(later());
        await page.rest();
        assert.equal(danger(), left);
    });
}

for (const [name, later, says] of [
    ['shows an answer it asked for after', () => Promise.resolve(ANSWER), /rating\.danger[^]*3,5/],
    ['tells of no missing reports without one', () => refused(503), null],
]) {
    test(`the place beside a refused flight view ${name}`, async () => {
        let [ofMap, ofFlight] = [Promise.resolve(ANSWER), Promise.resolve(ANSWER)];
        const page = await openMarket({ readRoute: () => ofMap });
        const danger = await openFlightRatings(page, aggregate(DANGER, 4), () => ofFlight);
        const late = Promise.withResolvers();
        [ofMap, ofFlight] = [late.promise, refused(404)];
        await page.changed('traderoutes-data', ['data']);
        assert.equal(danger(), undefined);
        late.resolve(later());
        await page.rest();
        await page.click('starmap-list', { mapId: 'market' });
        if (says) assert.match(shown(page), says);
        else assert.doesNotMatch(shown(page), /rating\./);
        assert.equal(danger(), says ? 3.5 : undefined);
    });
}

test('a refusal takes the danger out of a flight that is open alone', async () => {
    let rated = Promise.resolve(ANSWER);
    const page = await openMarket({
        readRoute: () => Promise.resolve(ANSWER),
        address: '?object=camp',
    });
    const danger = await openFlightRatings(page, aggregate(DANGER, 4), () => rated);
    assert.equal(danger(), 3.5);
    rated = refused(404);
    await page.changed('traderoutes-data', ['data']);
    assert.equal(danger(), undefined);
});

test('an answer that comes after the ratings were dropped is not shown later', async () => {
    const { waiting, read } = answering();
    const page = await openMarket({ readRoute: read });
    await page.click('starmap-list', { mapId: 'camp' });
    await page.changed('traderoutes-data', ['data']);
    for (const answer of waiting) answer.resolve(ANSWER);
    await page.rest();
    await page.click('starmap-list', { mapId: 'market' });
    assert.doesNotMatch(page.element(HEAD).markup, /rating\./);
});

test('a flight opened again after new data waits for the new ratings', async () => {
    const page = await openMarket({ readRoute: () => Promise.resolve(ANSWER) });
    await page.click('starmap-list', { mapId: 'camp' });
    await page.changed('traderoutes-data', ['data']);
    const danger = await openFlightRatings(page, undefined, () => refused(503));
    assert.equal(danger(), undefined);
});

test('a mission route warns of no danger while its mission is over', async () => {
    const mission = '00000000-0000-0000-0000-000000000002';
    let frozen = true;
    const page = await openMarket({
        address: `?mission=${mission}&missionRoute=${SAVED}`,
        readRoute: (url) => {
            if (url.startsWith(RATINGS)) return Promise.resolve(DANGEROUS);
            if (url.endsWith('/trade-routes')) return Promise.resolve({ frozen, routes: [] });
            const danger = frozen ? null : aggregate(DANGER, 4);
            return Promise.resolve({
                summary: { name: 'Morning', contentVersion: 1 },
                plan: route([stop('tdd', [], { placeId: 'market', danger })]),
                frozen,
            });
        },
    });
    assert.match(listed(page), /Terminal tdd/);
    assert.doesNotMatch(listed(page), /map\.danger/);
    await page.changed('traderoutes-data', ['data']);
    assert.doesNotMatch(listed(page), /map\.danger/);

    frozen = false;
    await page.changed(`mission:${mission}`, ['routes']);
    assert.match(listed(page), /map\.danger/);

    frozen = true;
    await page.changed(`mission:${mission}`, ['routes']);
    assert.doesNotMatch(listed(page), /map\.danger/);
    await page.click('starmap-list', { mapId: 'market' });
    assert.match(page.element(HEAD).markup, /rating\.danger[^]*<strong>4/, 'the place keeps it');
});

test('a mission route reads the ratings only while its mission runs', async () => {
    const mission = '00000000-0000-0000-0000-000000000002';
    let frozen = true;
    const page = await openMarket({
        address: `?mission=${mission}&missionRoute=${SAVED}`,
        readRoute: (url) => {
            if (url.startsWith(RATINGS)) return Promise.resolve(DANGEROUS);
            if (url.endsWith('/trade-routes')) return Promise.resolve({ frozen, routes: [] });
            return Promise.resolve({
                summary: { name: 'Morning', contentVersion: 1 },
                plan: route([stop('tdd', [], { placeId: 'market' })]),
                frozen,
            });
        },
    });
    assert.match(listed(page), /Terminal tdd/);
    await page.changed('traderoutes-data', ['data']);
    assert.equal(reads(page).length, 0);

    frozen = false;
    await page.changed(`mission:${mission}`, ['routes']);
    assert.equal(reads(page).length, 1, 'a mission that is opened again shows them again');
    await page.changed('traderoutes-data', ['data']);
    assert.equal(reads(page).length, 2);

    frozen = true;
    await page.changed(`mission:${mission}`, ['routes']);
    await page.changed('traderoutes-data', ['data']);
    assert.equal(reads(page).length, 2);
});

test('a stored route read after the ratings warns by its own danger', async () => {
    let danger = null;
    const page = await openMarket({
        address: `?savedRoute=${SAVED}`,
        readRoute: (url) =>
            Promise.resolve(
                url.startsWith(RATINGS)
                    ? { ...ANSWER, ratings: [] }
                    : {
                          summary: { name: 'Morning', contentVersion: 1 },
                          plan: route([stop('tdd', [], { placeId: 'market', danger })]),
                      },
            ),
        prepare: (element) => {
            element('starmap-route').dataset.liveSyncTopic = 'traderoutes:me';
        },
    });
    assert.doesNotMatch(listed(page), /map\.danger/);
    danger = aggregate(DANGER, 4);
    await page.changed('traderoutes:me', ['saved']);
    assert.match(listed(page), /map\.danger/);
    await page.changed('traderoutes-data', ['data']);
    assert.doesNotMatch(listed(page), /map\.danger/);
});

test('a route the server hands out after a refusal warns by its own danger', async () => {
    const page = await openRated('stored', () => refused(404), aggregate(DANGER, 4));
    assert.doesNotMatch(listed(page), /map\.danger/);
    await page.click('starmap-list', { mapId: 'camp' });
    await page.click('starmap-route-body', { mapRouteClose: '' });
    const before = reads(page).length;
    await page.back();
    assert.match(listed(page), /map\.danger/);
    assert.equal(reads(page).length, before, 'and nobody asks for the ratings again');
});

for (const [name, back] of [
    ['return to the page', (page) => page.tabShown(true)],
    ['return of the connection', (page) => page.online()],
]) {
    test(`the ${name} ends a refusal`, async () => {
        let answer = refused(404);
        const page = await openMarket({ readRoute: () => answer });
        assert.doesNotMatch(shown(page), /rating\./);
        answer = Promise.resolve(ANSWER);
        back(page);
        await page.rest();
        assert.match(page.element(HEAD).markup, /rating\.danger[^]*3,5/);
    });
}

test('the return to the page while a stored route is read keeps the danger it arrives with', async () => {
    const late = Promise.withResolvers();
    const page = await openMarket({
        ...OPENINGS.stored(),
        readRoute: (url) => (url.startsWith(RATINGS) ? refused(503) : late.promise),
    });
    page.tabShown(true);
    await page.rest();
    late.resolve({
        summary: { name: 'Morning', contentVersion: 1 },
        plan: route([stop('tdd', [], { placeId: 'market', danger: aggregate(DANGER, 4) })]),
    });
    await page.rest();
    assert.match(listed(page), /map\.danger/);
});

test('an older answer does not replace a newer one', async () => {
    const { waiting, read } = answering();
    let late = false;
    const page = await openMarket({ readRoute: () => (late ? read() : Promise.resolve(ANSWER)) });
    late = true;
    await page.changed('traderoutes-data', ['data']);
    await page.changed('traderoutes-data', ['data']);
    waiting[1].resolve({ ...ANSWER, ratings: [aggregate(DANGER, 4.5)] });
    waiting[0].resolve({ ...ANSWER, ratings: [aggregate(DANGER, 1.5)] });
    await page.rest();
    assert.match(page.element(HEAD).markup, /<strong>4,5</);
});

test('a late answer for the place before does not take the ratings of the next one away', async () => {
    const { waiting, read } = answering();
    const page = await openMarket({
        ...MARKETS,
        readPlace: (what) =>
            Promise.resolve(what.endsWith('/trade') ? seller(what.split('/')[0]) : {}),
        readRoute: read,
    });
    await page.click('starmap-list', { mapId: 'bazaar' });
    await page.click('starmap-details-tabs', { detailsTab: 'trade' });
    const [newest, ...older] = waiting.reverse();
    newest.resolve({ ...ANSWER, terminals: ['bazaar'] });
    for (const answer of older) answer.resolve({ ...ANSWER, terminals: ['market'] });
    await page.rest();
    assert.match(page.element(BODY).markup, /data-map-report="bazaar"/);
});

test('new data ends a refusal', async () => {
    let answer = refused(404);
    const page = await openMarket({ readRoute: () => answer });
    assert.doesNotMatch(shown(page), /rating\./);
    answer = Promise.resolve(ANSWER);
    await page.changed('traderoutes-data', ['data']);
    assert.match(page.element(HEAD).markup, /rating\.danger/);
    assert.match(page.element(BODY).markup, /rating\.bugs/);
});

test('a terminal shows no ratings before its own are read', async () => {
    const { waiting, read } = answering();
    let late = false;
    const page = await openMarket({
        ...MARKETS,
        readPlace: (what) =>
            Promise.resolve(what.endsWith('/trade') ? seller(what.split('/')[0]) : {}),
        readRoute: () => (late ? read() : Promise.resolve({ ...ANSWER, terminals: ['market'] })),
    });
    late = true;
    await page.click('starmap-list', { mapId: 'bazaar' });
    await page.click('starmap-details-tabs', { detailsTab: 'trade' });
    assert.match(page.element(BODY).markup, /Gold/);
    assert.doesNotMatch(page.element(BODY).markup, /rating\.|data-map-report/);
    waiting.at(-1).resolve(ANSWER);
    await page.rest();
    assert.match(page.element(BODY).markup, /rating\.none[^]*data-map-report="bazaar"/);
});

test('a late answer of the place before does not take the ratings away', async () => {
    const { waiting, read } = answering();
    const page = await openMarket({
        ...MARKETS,
        readPlace: (what) => {
            if (what === 'market/trade') return read();
            return Promise.resolve(what === 'bazaar/trade' ? seller('bazaar') : {});
        },
        readRoute: () => Promise.resolve(ANSWER),
    });
    await page.click('starmap-list', { mapId: 'bazaar' });
    await page.click('starmap-details-tabs', { detailsTab: 'trade' });
    waiting[0].resolve(seller('market'));
    await page.rest();
    await page.changed('traderoutes-data', ['data']);
    assert.match(page.element(BODY).markup, /data-map-report="bazaar"/);
    assert.ok(reads(page).at(-1).endsWith('?terminalId=bazaar'));
});

test('a failed read of the terminals says so and leaves the ratings to the next try', async () => {
    let terminals = () => refused(500);
    const page = await openMarket({
        readPlace: (what) => (what === 'market/trade' ? terminals() : Promise.resolve({})),
        readRoute: () => Promise.resolve(ANSWER),
    });
    assert.match(page.element(BODY).markup, /data-details-retry/);
    terminals = () => Promise.resolve(seller('tdd'));
    await page.click(BODY, { detailsRetry: '' });
    assert.match(page.element(BODY).markup, /data-map-report="tdd"/);
});

test('an object that only stands in for a place is no rated one', async () => {
    const [sun, ...others] = SYSTEM.objects;
    const page = await openMarket({
        readSystem: () =>
            Promise.resolve({ ...SYSTEM, objects: [{ ...sun, tradeCount: 1 }, ...others] }),
        readPlace: (what) => Promise.resolve(what === 'sun/trade' ? seller('tdd') : {}),
        readRoute: () => Promise.resolve(ANSWER),
        address: '?object=sun&tab=trade',
    });
    assert.doesNotMatch(page.element(HEAD).markup, /rating\.|ratings/);
    assert.match(page.element(BODY).markup, /rating\.bugs/);
    await page.click(BODY, { mapReport: 'tdd' });
    const [[, asks]] = page.window.reports;
    assert.equal(asks.map(({ objects }) => objects[0].scale).join(), 'BUGS,AVAILABILITY');
});

test('a jump point with a terminal of an unlinked gateway shows no danger', async () => {
    const gate = object('gate', 'GATEWAY', [0, 7_000_000, 0], { tradeCount: 1 });
    const page = await openMarket({
        ...trading(gate),
        readPlace: (what) => Promise.resolve(what === 'gate/trade' ? seller('tdd') : {}),
        readRoute: () => Promise.resolve(ANSWER),
        address: '?object=gate&tab=trade',
    });
    assert.doesNotMatch(page.element(HEAD).markup, /rating\.|ratings/);
    await page.click(BODY, { mapReport: 'tdd' });
    const [[, asks]] = page.window.reports;
    assert.equal(asks.map(({ objects }) => objects[0].scale).join(), 'BUGS,AVAILABILITY');
});

test('a terminal the route tool does not know shows no ratings and takes no report', async () => {
    const page = await openMarket({
        readRoute: () => Promise.resolve({ ...ANSWER, terminals: [] }),
    });
    const { markup } = page.element(BODY);
    assert.match(markup, /Gold/, 'its prices stand as before');
    assert.doesNotMatch(markup, /rating\.|data-map-report/);
    assert.match(page.element(HEAD).markup, /rating\.danger/);
});
