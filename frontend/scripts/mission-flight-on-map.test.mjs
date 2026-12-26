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

/** Tests of the flight of a mission route on the starmap: its crew, its readers and its end (REQ-TRADE-194). */

import assert from 'node:assert/strict';
import test from 'node:test';
import { later } from './flight-harness.mjs';
import { Backend, BODY, flying, ID, openFlight, ROUTE, ticked } from './map-flight-harness.mjs';
import { ONE, summary, tab, unit } from './mission-page.mjs';
import { load } from './route-harness.mjs';
import { settle } from './route-page.mjs';

const { flightMapUrl, isRouteAddress, readMapRoute, routePageUrl, writeMapRoute } = load(
    ['map-route-address'],
    ['flightMapUrl', 'isRouteAddress', 'readMapRoute', 'routePageUrl', 'writeMapRoute'],
);

const MISSION = '00000000-0000-0000-0000-0000000000aa';
const ROUTE_ID = '00000000-0000-0000-0000-0000000000bb';
const ADDRESS = `?mission=${MISSION}&missionFlight=${ROUTE_ID}`;
const ROOM = `mission:${MISSION}`;
const HOME = `/api/proxy/missions/${MISSION}/trade-routes/${ROUTE_ID}`;

/** How long the buttons of the flight view rest after a step, in milliseconds. */
const REST = 500;

/** Builds the flight of the mission route, whose jobs are done, with the part of the member in it. */
const manned = (part = {}, extra = {}) =>
    ticked(
        flying({
            sourceKind: 'MISSION',
            sourceName: 'Gold run',
            mission: {
                missionId: MISSION,
                missionRouteId: ROUTE_ID,
                unitIds: ['alpha'],
                flies: true,
                manages: false,
                ...part,
            },
            ...extra,
        }),
    );

/** Opens the starmap on the flight of the mission route. */
async function openMission(state = manned(), options = {}) {
    const urls = [];
    const backend = options.backend ?? new Backend(state);
    const serve = backend.serve.bind(backend);
    backend.serve = (method, request) => {
        urls.push(`${method} ${request.url}`);
        return serve(method, request);
    };
    const page = await openFlight(null, { address: ADDRESS, ...options, backend });
    const signal = (sections = ['flight']) => page.changed(ROOM, sections);
    return { ...page, urls, signal, toasts: () => [...page.window.toasts] };
}

test('the address names the flight by its mission and its mission route', () => {
    const place = { kind: 'missionFlight', id: ROUTE_ID, missionId: MISSION };
    assert.deepEqual({ ...readMapRoute(new URLSearchParams(ADDRESS)) }, place);
    assert.equal(`?${new URLSearchParams(writeMapRoute(place))}`, ADDRESS);
    assert.equal(routePageUrl(place), `/missions/${MISSION}?tab=routes`);
    assert.equal(flightMapUrl(manned(), null), `/starmap${ADDRESS}`);
    assert.equal(flightMapUrl(flying(), 's1'), `/starmap?flight=${ID}&object=s1`);
    assert.ok(isRouteAddress(place));
    assert.ok(!isRouteAddress({ ...place, missionId: '..' }));
});

test('the map shows the flight of the mission route and leads back to the mission', async () => {
    const page = await openMission();
    assert.deepEqual(page.urls, [`GET ${HOME}/flight`]);
    assert.equal(page.element(ROUTE).hidden, false);
    assert.match(page.drawing.markup, /#krt-map-ship"/);
    assert.match(page.list(), /flight\.heading&lt;Gold run\|/);
    assert.ok(page.list().includes(`missions&#x2F;${MISSION}?tab=routes`));
    assert.ok(page.visited.at(-1).includes(`missionFlight=${ROUTE_ID}`));
});

test('an address that is none asks nobody', async () => {
    const page = await openMission(manned(), {
        address: `?mission=${MISSION}&missionFlight=elsewhere`,
    });
    assert.deepEqual(page.urls, []);
    assert.match(page.element('starmap-message').markup, /map\.notFound/);
});

test('a crew member steps the convoy on the map', async () => {
    const page = await openMission();
    await page.press('on');
    assert.deepEqual(page.backend.steps, ['0>1']);
    assert.equal(page.urls.at(-1), `POST /api/proxy/trade-routes/flight/${ID}/position`);
    assert.match(page.list(), /flight\.arrived/);
});

test("a reader's map carries no step button and follows the flight", async () => {
    const page = await openMission(manned({ flies: false }));
    assert.doesNotMatch(page.list(), /data-map-flight=/);
    page.backend.state = later(page.backend.state, { step: 1 });
    await page.signal();
    assert.match(page.list(), /route-leg is-current" aria-current="step"/);
    assert.doesNotMatch(page.list(), /data-map-flight=/);
});

test('who joins the crew gets the buttons, who leaves it loses them', async () => {
    const page = await openMission(manned({ flies: false }));
    const { mission } = page.backend.state;
    page.backend.state = { ...page.backend.state, mission: { ...mission, flies: true } };
    await page.signal(['crew']);
    assert.match(page.list(), /data-map-flight="on"/);
    page.backend.state = { ...page.backend.state, mission };
    await page.signal(['crew']);
    assert.doesNotMatch(page.list(), /data-map-flight=/);
});

test('a step on the map reaches the flight view of another crew member, and the reverse', async () => {
    const map = await openMission();
    const { backend } = map;
    const own = '/api/proxy/trade-routes/flight';
    const crew = await tab({
        state: {
            units: [unit('alpha', { aboard: true })],
            routes: [{ ...summary(3), flies: true, flown: true }],
        },
        answers: {
            [`GET ${ONE}/flight`]: () => ({ body: backend.state }),
            [`POST ${own}/${ID}/position`]: (payload) => backend.step(payload),
        },
    });
    const { page } = crew;
    const view = () => page.document.getElementById('flight-layer-content');
    await page.press('[data-mission-open]');
    await page.press('[data-panel-actions] [data-mission-flight="join"]');
    assert.equal(view().querySelector('[data-flight-act="back"]'), null);

    await map.press('on');
    page.document.dispatchEvent({
        type: 'krt:mission-changed',
        detail: { sections: ['flight'] },
    });
    await settle();
    assert.ok(view().querySelector('[data-flight-act="back"]'), 'the convoy is on the leg');

    for (const timer of page.did.timers.filter((each) => each?.delay === REST)) timer.run();
    await page.press('[data-flight-act="on"]');
    assert.deepEqual(backend.steps, ['0>1', '1>2']);
    await map.signal();
    assert.match(map.list(), /data-map-flight-step="2"/);
    assert.equal(map.visited.length, 1, 'the map loads no page');
});

test('a signal of the mission is followed at once', async () => {
    const page = await openMission();
    page.backend.state = later(page.backend.state, { step: 1 });
    for (const { onChanged } of page.rooms.get(ROOM)) onChanged(['flight']);
    await settle();
    assert.match(page.list(), /data-map-flight-step="1"/);
    assert.match(page.toasts().join(), /mission\.flight\.foreign/);
});

test('a change from before the room was joined is not missed', async () => {
    const page = await openMission();
    page.backend.state = later(page.backend.state, { step: 1 });
    for (const { onSubscribed } of page.rooms.get(ROOM)) onSubscribed();
    await settle();
    assert.match(page.list(), /data-map-flight-step="1"/);
});

test('a flight nobody flies and one the member may not see answer alike', async () => {
    const none = await openMission(null);
    assert.match(none.element('starmap-message').markup, /map\.notFound/);
    const backend = new Backend(manned());
    backend.serve = async () => {
        throw Object.assign(new Error('refused'), { status: 403, problem: null });
    };
    const barred = await openMission(null, { backend });
    assert.equal(barred.element('starmap-message').markup, none.element('starmap-message').markup);
});

test('the end of the flight leaves its route, and the next flight does not take its place', async () => {
    const page = await openMission();
    page.backend.state = null;
    await page.signal();
    assert.match(page.list(), /map\.flight\.ended/);
    assert.doesNotMatch(page.list(), /data-map-flight=/);
    assert.match(page.toasts().join(), /mission\.flight\.over/);
    assert.ok(!page.rooms.has(ROOM), 'nothing of the next flight is told');
});

test('another flight that runs at the next read ends the open one', async () => {
    const page = await openMission();
    page.backend.state = manned({}, { id: ROUTE_ID, step: 2 });
    await page.signal();
    assert.match(page.list(), /map\.flight\.ended/);
    assert.doesNotMatch(page.list(), /data-map-flight=|aria-current/);
    assert.ok(!page.rooms.has(ROOM));
});

test('a signal about other parts of the mission reads nothing', async () => {
    const page = await openMission();
    const before = page.urls.length;
    await page.signal(['finance']);
    assert.equal(page.urls.length, before);
    await page.signal(['finance', 'routes']);
    assert.equal(page.urls.length, before + 1);
});

test('what happened while the connection was away shows after it', async () => {
    const page = await openMission();
    page.backend.state = later(page.backend.state, { step: 1 });
    await page.reconnected(ROOM);
    assert.match(page.list(), /data-map-flight-step="1"/);
});

test('a member the room lets go reads the flight once more', async () => {
    const page = await openMission();
    const before = page.urls.length;
    for (const { onDenied } of page.rooms.get(ROOM)) onDenied();
    await settle();
    assert.deepEqual(page.urls.slice(before), [`GET ${HOME}/flight`]);
});

test('the list says where the convoy is, and to a member in their own flight where they are', async () => {
    for (const flies of [true, false]) {
        const page = await openMission(manned({ flies }));
        assert.match(page.list(), /map\.flight\.convoy/);
        assert.doesNotMatch(page.list(), /map\.flight\.current/);
    }
    const own = await openFlight(ticked(flying()));
    assert.match(own.list(), /map\.flight\.current/);
    assert.doesNotMatch(own.list(), /map\.flight\.convoy/);
});

/** Lets the answer to every write of a page get lost. */
function loseAnswers({ backend }) {
    const { serve } = backend;
    backend.serve = async (method, request) => {
        if (method === 'GET') return serve(method, request);
        request.onNetworkError();
        return { ok: false, status: 0, body: null };
    };
    return () => {
        backend.serve = serve;
    };
}

/** What the map says beside the buttons. */
const notice = (page) => /role="alert"[^>]*><span>([\w.]*)/.exec(page.list())?.[1] ?? null;

test('a step without an answer gets its word when the flight tells it', async () => {
    const missed = await openMission();
    let now = 0;
    missed.window.now = () => now;
    loseAnswers(missed);
    await missed.press('on');
    assert.equal(notice(missed), 'flight.not.unknown');
    now += 60_000;
    await missed.signal();
    assert.equal(notice(missed), 'flight.not.missed');

    const lost = await openMission();
    const answered = loseAnswers(lost);
    await lost.press('on');
    lost.backend.state = later(lost.backend.state, { step: 1 });
    lost.backend.state = later(lost.backend.state, { step: 0 }, 2);
    await lost.signal();
    assert.equal(notice(lost), 'flight.not.lost', 'also at the step it was made on');
    answered();
    await lost.press('on');
    assert.equal(notice(lost), null, 'the next step that counts takes it away');

    const stored = await openMission();
    loseAnswers(stored);
    await stored.press('on');
    stored.backend.state = later(stored.backend.state, { step: 1 });
    await stored.signal();
    assert.equal(notice(stored), null);
    assert.match(stored.toasts().join(), /flight\.late/);
});

test('the member puts the word about a step away', async () => {
    const page = await openMission();
    loseAnswers(page);
    await page.press('on');
    assert.equal(notice(page), 'flight.not.unknown');
    await page.press('noted', { mapFlight: 'noted' });
    assert.equal(notice(page), null);
    assert.match(page.list(), /data-map-flight="on"/);
    assert.deepEqual(page.backend.steps, []);
});

test('who left the crew still reads why their step does not count', async () => {
    const page = await openMission();
    const { backend } = page;
    const { serve } = backend;
    backend.serve = async (method, request) => {
        if (method === 'GET') return serve(method, request);
        const { mission } = backend.state;
        backend.state = { ...backend.state, mission: { ...mission, flies: false } };
        request.onError(403, { detail: 'not aboard' });
        return { ok: false, status: 403, body: null };
    };
    await page.press('on');
    assert.doesNotMatch(page.list(), /data-map-flight="on"/);
    assert.match(page.list(), /role="alert"[^>]*><span>not aboard/);
    backend.state = later(backend.state, { step: 1 });
    await page.signal();
    assert.equal(notice(page), null, 'the flight moved on');
});

test('a closed route tells no change of its flight', async () => {
    const page = await openMission();
    loseAnswers(page);
    await page.press('on');
    await page.click(BODY, { mapRouteClose: '' });
    page.backend.state = later(page.backend.state, { step: 3 });
    const before = page.urls.length;
    await page.pass(60);
    assert.equal(page.urls.length, before + 1, 'the store asks for the end of the step');
    assert.deepEqual(page.toasts(), []);
});

test('that a step is unclear stands beside the buttons, as the map has no bar for the flight', async () => {
    const page = await openMission();
    const { backend } = page;
    const { serve } = backend;
    backend.serve = async (method, request) => {
        if (method === 'GET') return serve(method, request);
        request.onNetworkError();
        return { ok: false, status: 0, body: null };
    };
    await page.press('on');
    assert.match(page.list(), /role="alert"[^>]*><span>flight\.not\.unknown/);
});

test('open jobs open the flight view with the part of the member', async () => {
    const units = [unit('alpha', { aboard: true })];
    const state = manned();
    state.loadingJobs = flying().loadingJobs;
    const readRoute = async (url) => {
        assert.equal(url, `/api/proxy/missions/${MISSION}/trade-routes`);
        return { units };
    };
    const page = await openMission(state, { readRoute });
    page.window.readChoices = async () => ({ limits: {}, shipName: () => 'Hull' });
    await page.press('view');
    const [ports] = page.window.views;
    assert.deepEqual([ports.ship, ports.fleet[0].name], [0, 'alpha · Hull']);
    assert.deepEqual({ ...ports.rights(state) }, { fly: true, abandon: false });
    assert.equal(ports.onMap, undefined, 'the map is there already');
});

test('closing the route cancels the flight view that is opening and leaves the room', async () => {
    const state = manned();
    state.loadingJobs = flying().loadingJobs;
    const held = Promise.withResolvers();
    const page = await openMission(state, { readRoute: () => held.promise });
    await page.press('view');
    await page.click('starmap-route-body', { mapRouteClose: '' });
    held.resolve({ units: [] });
    await page.rest();
    assert.equal(page.window.views.length, 0);
    assert.ok(!page.rooms.has(ROOM));
});

test('a flight view that cannot be read says so and is read again', async () => {
    const state = manned();
    state.loadingJobs = flying().loadingJobs;
    const page = await openMission(state, { readRoute: async () => ({ units: [] }) });
    page.window.readChoices = async () => {
        throw new Error('lost');
    };
    await page.press('view');
    assert.match(page.toasts().join(), /mission\.flight\.lost/);
    page.window.readChoices = async () => ({ limits: {}, shipName: () => 'Hull' });
    await page.press('view');
    assert.equal(page.window.views.length, 1);
});
