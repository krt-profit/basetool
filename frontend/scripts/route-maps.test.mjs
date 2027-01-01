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

/** Tests of the small maps beside a route (REQ-TRADE-195). */

import assert from 'node:assert/strict';
import test from 'node:test';
import { combined, flight, ratedFlight, ratingsRead } from './flight-harness.mjs';
import { openFlight } from './flight-page.mjs';
import { CHOICES, job, leg, route, stop } from './route-harness.mjs';
import { later, openPage, READ_RATINGS, READS, settle } from './route-page.mjs';

const SYSTEMS = [
    { id: 's1', name: 'Stanton' },
    { id: 's2', name: 'Nyx' },
    { id: 's3', name: 'Pyro' },
];
const PLACES = { a: 's1', b: 's3', g1: 's1', g2: 's2', g3: 's2', g4: 's3' };

/** Builds the loaded map the drawing works on. */
const loaded = () => ({
    systems: new Map(SYSTEMS.map((system) => [system.id, system])),
    objects: new Map(
        Object.entries(PLACES).map(([id, systemId]) => [id, { id, systemId, drawn: true }]),
    ),
});

const ACROSS = route(
    [stop('a', [], { placeId: 'a' }), stop('b', [], { placeId: 'b', starSystemName: 'Pyro' })],
    {
        legs: [
            leg({
                points: ['a', 'g1', 'g2', 'g3', 'g4', 'b'].map((id) => ({ starmapObjectId: id })),
            }),
        ],
    },
);

/** Opens the page of a shared route and records what its small maps read and draw. */
async function sharedPage({ shown = ACROSS, map = {}, loadMap } = {}) {
    const did = { read: [], drawn: [] };
    const page = await openPage({
        templates: ['stored-route', 'fragments/route-dialogs'],
        entry: 'trade-route-page',
        root: 'route-stored',
        data: { code: 'ABCDEFGH' },
        answers: {
            ...READS,
            'POST /api/proxy/trade-routes/shared/open': () => ({
                status: 202,
                body: { name: 'Gold', code: 'ABCDEFGH', job: job([shown]) },
            }),
        },
        loadMap,
        map: {
            read: async (wanted) => {
                did.read.push(wanted);
                return loaded();
            },
            draw: (_drawing, { system, data }) => {
                did.drawn.push({ system, badges: data.badges.map(({ text }) => text) });
                return true;
            },
            ...map,
        },
    });
    const fields = () => [...page.document.querySelectorAll('.route-maps .route-map')];
    return { page, did, fields };
}

test('a small map off the screen reads nothing', async () => {
    const { did, fields } = await sharedPage();

    assert.equal(did.read.length, 0);
    assert.match(fields()[0].textContent, /map\.small\.loading/);
});

test('a deferred drawing loads when its first map becomes visible', async () => {
    let calls = 0;
    const { page, did } = await sharedPage({ loadMap: async () => calls++ });
    assert.equal(calls, 0);
    await page.scrollTo();
    assert.equal(calls, 1);
    assert.equal(did.drawn.length, 3);
    await page.module.smallMap();
    assert.equal(calls, 1);
});

test('a renderer that arrives after leaving reads no scene', async () => {
    const ready = later();
    let reads = 0;
    const page = await openPage({
        templates: [],
        around: '<div id="map-host"><div data-route-maps></div></div>',
        entry: 'route-maps',
        loadMap: () => ready.answer,
        map: { read: () => reads++ },
    });
    const maps = new page.module.RouteMaps(page.document.getElementById('map-host'), {});
    maps.show(ACROSS);
    await page.scrollTo();
    maps.leave();
    await ready.arrive();
    assert.equal(reads, 0);
    assert.match(page.document.getElementById('map-host').textContent, /map\.small\.loading/);
});

test('a failed renderer leaves the starmap link usable', async () => {
    const { page, fields } = await sharedPage({
        loadMap: async () => {
            throw new Error('offline');
        },
    });
    await page.scrollTo();
    assert.match(fields()[0].textContent, /map\.small\.lost/);
    assert.equal(fields()[0].getAttribute('href'), '/starmap');
});

test('a route across systems has one field per system in flight order', async () => {
    const { page, did, fields } = await sharedPage();
    await page.scrollTo();

    assert.deepEqual([...did.read[0].names], ['Stanton', 'Pyro']);
    assert.deepEqual(did.read[0].objects, ['a', 'g1', 'g2', 'g3', 'g4', 'b']);
    assert.deepEqual(
        did.drawn.map(({ system }) => system),
        ['s1', 's2', 's3'],
    );
    assert.deepEqual(did.drawn[0].badges, ['1', '2']);
    assert.deepEqual(
        fields().map((field) => field.getAttribute('aria-label')),
        [
            'map.small.stops.one<1|Stanton>',
            'map.small.through<Nyx|{1}>',
            'map.small.stops.one<1|Pyro>',
        ],
    );
});

test('a field opens the starmap in its system with the route of the page', async () => {
    const { page, fields } = await sharedPage();
    await page.scrollTo();
    assert.equal(fields()[2].getAttribute('href'), '/starmap?object=s3');
    await page.press('[data-route-map="s3"]');

    assert.deepEqual(page.did.addresses, ['/starmap?object=s3']);
    const kept = JSON.parse(page.tab.getItem('starmap_tab_routes'));
    assert.equal(kept.routes[kept.shown].title, ACROSS.title);
});

test('a small map that cannot be read leaves the page usable and the way to the starmap', async () => {
    const { page, fields } = await sharedPage({
        map: { read: () => Promise.reject(new Error('read')) },
    });
    await page.scrollTo();

    assert.equal(fields().length, 1);
    assert.match(fields()[0].textContent, /map\.small\.lost/);
    assert.equal(fields()[0].getAttribute('href'), '/starmap');
    assert.ok(page.document.querySelector('[data-route-action="save"]') !== null);
    assert.deepEqual(page.did.errors, []);
});

test('a field without room is drawn once it has some', async () => {
    let room = false;
    let tries = 0;
    const { page } = await sharedPage({
        map: {
            draw: () => {
                tries += 1;
                return room;
            },
        },
    });
    await page.scrollTo();
    room = true;
    await page.scrollTo();
    assert.equal(tries, 6);
    await page.scrollTo();
    assert.equal(tries, 6);
});

test('the plan of a mission route leads to the stored route in the chosen system', async () => {
    const page = await openPage({
        templates: [
            'fragments/mission-routes',
            'fragments/route-dialogs',
            'fragments/rating-dialog',
        ],
        entry: 'mission-routes',
        root: 'mission-routes-tab',
        around: '<span id="mission-routes-count"></span>',
        data: { missionId: 'm', liveSyncTopic: 'own' },
        answers: {
            ...READS,
            'GET /api/proxy/missions/m/trade-routes': () => ({
                body: { limit: 10, units: [], chains: [], routes: [{ id: 'm1', name: 'Gold' }] },
            }),
            'GET /api/proxy/missions/m/trade-routes/m1': () => ({
                body: { summary: { id: 'm1', name: 'Gold' }, plan: ACROSS },
            }),
            'POST /api/proxy/missions/m/trade-routes/m1/open': () => ({ body: job([ACROSS]) }),
        },
        map: { read: async () => loaded(), draw: () => true },
    });
    await page.press('[data-mission-open]');
    await page.scrollTo();
    await settle();

    assert.equal(
        page.document.querySelector('[data-route-map="s3"]').getAttribute('href'),
        '/starmap?mission=m&missionRoute=m1&object=s3',
    );
});

test('the small map of a flight warns of the danger its next stops show', async () => {
    const planned = ratedFlight(flight(['a', 'b']), combined(4));
    const [first, second] = planned.route.stops;
    planned.route.stops = [{ ...first, placeId: 'a' }, second];
    const [terminal, ...others] = CHOICES.terminals;
    const terminals = [{ ...terminal, placeId: 'place-a' }, ...others];
    let today = combined(4);
    let data = null;
    const page = await openFlight(
        planned,
        {
            'GET /api/proxy/trade-routes/choices': () => ({ body: { ...CHOICES, terminals } }),
            [READ_RATINGS]: () => ratingsRead(planned, today),
        },
        {
            map: {
                read: async () => loaded(),
                draw: (_drawing, scene) => {
                    ({ data } = scene);
                    return true;
                },
            },
        },
    );
    const warnings = () => data.signs.filter(({ sign }) => sign === 'warning').length;
    await page.scrollTo();
    assert.equal(warnings(), 1);
    today = null;
    page.did.topics['traderoutes:member'].onChanged(['reports']);
    await settle();
    await page.scrollTo();
    assert.equal(warnings(), 0);
});
