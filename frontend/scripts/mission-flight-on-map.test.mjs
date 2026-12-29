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
import {
    Backend,
    BODY,
    copy,
    flying,
    ID,
    openFlight,
    ROUTE,
    ticked,
} from './map-flight-harness.mjs';
import { ONE, summary, tab, unit } from './mission-page.mjs';
import { load } from './route-harness.mjs';
import { openPage, READS, settle } from './route-page.mjs';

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

test('a mission flight reads again only if it missed a change before joining', async () => {
    const page = await openMission();
    for (const room of page.rooms.get(ROOM)) room.onSubscribed?.();
    await settle();
    assert.deepEqual(page.urls, [`GET ${HOME}/flight`]);
    page.backend.state = later(page.backend.state, { step: 1 });
    for (const { onResync } of page.rooms.get(ROOM)) onResync();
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

test('an end the mission announces in two sections is read and told once', async () => {
    const both = ['routes', 'flight'];
    for (const next of [null, manned({}, { id: ROUTE_ID })]) {
        for (const frames of [[both], both.map((section) => [section])]) {
            const page = await openMission();
            page.backend.state = next;
            const before = page.urls.length;
            const hearers = [...page.rooms.get(ROOM)];
            for (const sections of frames) {
                for (const { onChanged } of hearers) onChanged(sections);
            }
            await settle();
            await page.rest();
            assert.equal(page.urls.length, before + 1, `${frames.length} signals`);
            assert.match(page.list(), /map\.flight\.ended/);
            assert.equal(page.toasts().length, 1);
        }
    }
});

test('a second signal while the flight is read asks once more and tells nothing twice', async () => {
    const page = await openMission();
    const { serve } = page.backend;
    const answers = [];
    page.backend.serve = async (method, request) => {
        const answer = Promise.withResolvers();
        answers.push(answer);
        await answer.promise;
        return serve(method, request);
    };
    page.backend.state = null;
    const [{ onChanged }] = page.rooms.get(ROOM);
    onChanged(['routes']);
    await settle();
    onChanged(['flight']);
    answers[0].resolve();
    await settle();
    answers[1].resolve();
    await page.rest();
    assert.equal(answers.length, 2, 'the first answer may be from before the second signal');
    assert.match(page.list(), /map\.flight\.ended/);
    assert.equal(page.toasts().length, 1);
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
        request.onLost();
        return { ok: false, status: 0, body: null };
    };
    return () => {
        backend.serve = serve;
    };
}

/** What the map says beside the buttons, in its order. */
const notices = (page) =>
    [...page.list().matchAll(/role="alert"[^>]*><span>([\w. ]*)/g)].map(([, text]) => text);

/** The only thing it says there, or null. */
const notice = (page) => {
    const said = notices(page);
    assert.ok(said.length < 2, said.join());
    return said[0] ?? null;
};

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

for (const [whose, address] of [
    ['of the member', `?flight=${ID}`],
    ['of a mission', ADDRESS],
]) {
    test(`while the tool is off the map opens without the flight ${whose} and measures`, async () => {
        const backend = new Backend(manned());
        Object.assign(backend, { fails: true, code: 'TRADE_ROUTES_DISABLED' });
        const page = await openFlight(null, { address, backend });
        assert.match(message(page), /map\.off/);
        assert.equal(page.element(ROUTE).hidden, true);
        assert.doesNotMatch(page.visited.at(-1), /flight/i, 'the address drops the flight');
        await page.click('starmap-list', { mapId: 'stanton' });
        await page.click('starmap-measure-toggle', {});
        for (const mapId of ['twin-a', 'lorville']) await page.click('starmap-list', { mapId });
        assert.equal(page.element('starmap-measure').hidden, false);
        assert.deepEqual(copy(page.measured.at(-1)), ['twin-a', 'lorville']);
    });
}

test('why the next step does not count stands beside the word about the one before', async () => {
    const refusing = (status, code) => (page) => {
        page.backend.serve = async (method, { onError }) => {
            if (method === 'GET') return copy(page.backend.state);
            onError(status, { code, detail: `refused ${status}` });
            return { ok: false, status, body: null };
        };
    };
    const offline = (page) => {
        page.window.connected = false;
    };
    for (const [why, refuse, reason] of [
        ['not aboard', refusing(403), 'refused 403'],
        ['switched off', refusing(404, 'TRADE_ROUTES_DISABLED'), 'refused 404'],
        ['an older state', refusing(409), 'flight.not.changed'],
        ['offline', offline, 'flight.not.offline'],
    ]) {
        for (const word of ['unknown', 'missed']) {
            const page = await openMission();
            let now = 0;
            page.window.now = () => now;
            loseAnswers(page);
            await page.press('on');
            if (word === 'missed') now += 60_000;
            await page.signal();
            assert.equal(notice(page), `flight.not.${word}`);
            refuse(page);
            await page.press('on');
            assert.deepEqual(notices(page), [`flight.not.${word}`, reason], `${why}, ${word}`);
            await page.press('noted', { mapFlight: 'noted' });
            assert.equal(notice(page), reason, 'only the word is put away');
        }
    }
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
        request.onLost();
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

test('a flight view that gets no answer says so after a while and is asked for again', async () => {
    const state = manned();
    state.loadingJobs = flying().loadingJobs;
    let answer = new Promise(() => {});
    const page = await openMission(state, { readRoute: () => answer });
    page.window.readChoices = async () => ({ limits: {}, shipName: () => 'Hull' });
    await page.press('view');
    await page.pass(9);
    assert.deepEqual(page.toasts(), []);
    await page.pass(10);
    assert.match(page.toasts().join(), /^mission\.flight\.lost[^,]*$/);
    answer = Promise.resolve({ units: [] });
    await page.press('view');
    assert.equal(page.window.views.length, 1);
});

/** How the server refuses everything about a flight whose mission is gone or hidden, or that it cannot serve. */
const GONE = { status: 404 };
const HIDDEN = { status: 403 };
const OFF = { status: 404, code: 'TRADE_ROUTES_DISABLED' };
const DOWN = { status: 503 };

/** What the map says in its own line. */
const message = (page) => page.element('starmap-message').markup;

/** Opens the starmap on the flight with the real flight view over it. */
async function openWithView({ extra = {}, answers = {} } = {}) {
    const state = manned({}, extra);
    state.loadingJobs = flying().loadingJobs;
    const readRoute = async (url) => {
        if (answers[url]) return answers[url];
        assert.equal(url, `/api/proxy/missions/${MISSION}/trade-routes`);
        return { units: [unit('alpha', { aboard: true })] };
    };
    const page = await openMission(state, { readRoute });
    const layer = await openPage({
        templates: ['fragments/route-dialogs', 'fragments/flight-layer', 'fragments/flight-entry'],
        entry: ['flight-layer', 'route-reads'],
        answers: READS,
    });
    const dialog = layer.document.getElementById('flight-layer');
    Object.assign(layer.window.krtModal, {
        open: () => {
            dialog.open = true;
        },
        close: () => {
            if (!dialog.open) return;
            dialog.open = false;
            dialog.fire('close');
        },
    });
    page.window.readChoices = layer.module.readRouteChoices;
    page.window.views.push = (ports) => layer.module.openFlight(ports);
    page.window.closeView = layer.module.closeFlight;
    await page.press('view');
    await page.pass(1);
    const content = layer.document.getElementById('flight-layer-content');
    assert.ok(content.querySelector('[data-flight-act]'), 'the view shows the flight');
    return {
        ...page,
        closed: () => !dialog.open,
        said: () => [...page.toasts(), ...layer.did.errors, ...layer.did.successes].join(),
        shows: (act) => content.querySelector(`[data-flight-act="${act}"]`) !== null,
        dismiss: () => layer.window.krtModal.close(),
        ends: () => content.querySelector('[data-flight-end="close"]') !== null,
        finish: async () => {
            content.querySelector('[data-flight-act="finish"]').click();
            await settle();
            await page.rest();
        },
        note: () => content.querySelector('[data-flight-notice]')?.textContent ?? '',
        go: async () => {
            content.querySelector('[data-flight-act="on"]').click();
            await settle();
            await page.rest();
        },
    };
}

test('a deleted mission ends its flight on the map, at the next signal and at a press', async () => {
    for (const how of ['signal', 'press']) {
        const page = await openMission();
        page.backend.refusal = GONE;
        await (how === 'signal' ? page.signal() : page.press('on'));
        assert.equal(page.element(ROUTE).hidden, false, 'the route stays');
        assert.match(page.list(), /map\.flight\.ended/);
        assert.doesNotMatch(page.list(), /data-map-flight=|role="alert"|data-map-route-page/);
        assert.ok(!page.rooms.has(ROOM));
        const told = how === 'signal' ? ['mission.flight.over<{0}|{1}>'] : [];
        assert.deepEqual(page.toasts(), told);
    }
});

test('a mission the member may no longer see takes its flight off the map, which says so once', async () => {
    for (const how of ['signal', 'press']) {
        const page = await openMission();
        page.backend.refusal = HIDDEN;
        await (how === 'signal' ? page.signal() : page.press('on'));
        assert.equal(page.element(ROUTE).hidden, true);
        assert.ok(!page.visited.at(-1).includes('missionFlight'), 'the address names it no longer');
        assert.ok(!page.rooms.has(ROOM));
        const said = `${message(page)} ${page.toasts().join()}`;
        assert.equal(said.match(/flight\.not\.hidden/g)?.length, 1, how);
        assert.doesNotMatch(said, /map\.notFound|flight\.over/);
        page.backend.refusal = null;
        const before = page.urls.length;
        await page.pass(60);
        assert.equal(page.urls.length, before, 'nobody asks for it any more');
    }
});

/** Answers every write as for a flight that is over or hidden, and no read after it unless one is given. */
function loseSight(
    { backend },
    read = () => Promise.reject(Object.assign(new Error('down'), DOWN)),
) {
    let written = false;
    const { serve } = backend;
    backend.serve = async (method, request) => {
        if (method === 'GET') return written ? read() : serve(method, request);
        written = true;
        request.onError(404, { code: 'TRADE_ROUTE_NO_FLIGHT', detail: 'over' });
        return { ok: false, status: 404, body: null };
    };
}

test('a step to a flight that is over or hidden takes it off the map only while no read tells which', async () => {
    const unread = await openMission();
    loseSight(unread);
    await unread.press('on');
    assert.equal(unread.element(ROUTE).hidden, true);
    assert.ok(!unread.rooms.has(ROOM));
    const said = `${message(unread)} ${unread.toasts().join()}`;
    assert.equal(said.match(/flight\.not\.hidden/g)?.length, 1, said);
    assert.doesNotMatch(said, /map\.notFound|flight\.over|flight\.not\.ended/);

    const over = await openMission();
    loseSight(over, async () => null);
    await over.press('on');
    assert.equal(over.element(ROUTE).hidden, false);
    assert.match(over.list(), /map\.flight\.ended/);
    assert.doesNotMatch(`${message(over)} ${over.toasts().join()}`, /flight\.not\.hidden/);

    const viewed = await openWithView();
    loseSight(viewed);
    await viewed.go();
    assert.ok(viewed.closed());
    assert.equal(viewed.element(ROUTE).hidden, true);
    const told = `${message(viewed)} ${viewed.said()}`;
    assert.equal(told.match(/flight\.not\.hidden/g)?.length, 1, told);
});

test('a flight that was deleted or hidden before the map opened is not found', async () => {
    for (const refusal of [GONE, HIDDEN]) {
        const backend = new Backend(manned());
        backend.refusal = refusal;
        const page = await openMission(manned(), { backend });
        assert.match(message(page), /map\.notFound/);
        assert.deepEqual(page.toasts(), []);
        assert.ok(!page.rooms.has(ROOM));
    }
});

test('a tool that is switched off and a server that is down leave the flight on the map', async () => {
    for (const [refusal, word] of [
        [OFF, 'refused 404'],
        [DOWN, 'flight.not.unknown'],
    ]) {
        const page = await openMission();
        page.backend.refusal = refusal;
        await page.signal();
        assert.match(page.list(), /data-map-flight="on"/);
        assert.doesNotMatch(page.list(), /role="alert"/);
        await page.press('on');
        assert.ok(page.list().includes(`<span>${word}`), word);
        assert.match(page.list(), /data-map-flight="on"/);
        assert.ok(page.rooms.has(ROOM));
        assert.deepEqual(page.toasts(), []);
        page.backend.refusal = null;
        await page.press('on');
        assert.match(page.list(), /data-map-flight-step="1"/);
        assert.equal(notice(page), null);
    }
});

test('the flight view over the map closes with a deleted or hidden mission, and the map follows', async () => {
    for (const [refusal, word, reason] of [
        [GONE, /mission\.flight\.over/g, /^flight\.not\.ended[^,]*$/],
        [HIDDEN, /flight\.not\.hidden/g, /^refused 403$/],
    ]) {
        for (const how of ['signal', 'press']) {
            const page = await openWithView();
            page.backend.refusal = refusal;
            await (how === 'signal' ? page.signal() : page.go());
            assert.ok(page.closed(), `${refusal.status} at a ${how}`);
            assert.equal(page.element(ROUTE).hidden, refusal === HIDDEN);
            if (refusal === GONE) assert.match(page.list(), /map\.flight\.ended/);
            const said = page.said();
            if (how === 'signal') assert.equal(said.match(word)?.length, 1, said);
            else assert.match(said, reason, 'told once');
            assert.doesNotMatch(message(page), /flight\.not|map\.notFound/);
        }
    }
});

test('the flight view over the map stays with a tool that is off and a server that is down', async () => {
    for (const refusal of [OFF, DOWN]) {
        const page = await openWithView();
        page.backend.refusal = refusal;
        await page.signal();
        assert.ok(!page.closed());
        await page.go();
        assert.ok(!page.closed());
        const word = refusal === OFF ? 'refused 404' : 'flight.not.unknown';
        assert.ok(page.note().includes(word), page.note());
        assert.equal(page.element(ROUTE).hidden, false);
        assert.equal(page.said(), '');
        page.backend.refusal = null;
        await page.go();
        assert.deepEqual(page.backend.steps, ['0>1']);
        assert.match(page.list(), /data-map-flight-step="1"/);
        assert.equal(notice(page), null);
    }
});

test('a member who comes back to the page reads the shown flight, and none after closing it', async () => {
    const page = await openMission();
    const before = page.urls.length;
    page.online();
    await settle();
    assert.equal(page.urls.length, before + 1);
    page.tabShown(false);
    page.tabShown(true);
    await settle();
    assert.equal(page.urls.length, before + 2);
    await page.click(BODY, { mapRouteClose: '' });
    page.online();
    await settle();
    assert.equal(page.urls.length, before + 2);
});

test('the flight view over the map follows the next flight after the end on the map', async () => {
    const page = await openWithView();
    page.backend.state = manned({}, { id: ROUTE_ID });
    await page.signal();
    assert.match(page.list(), /map\.flight\.ended/);
    assert.ok(!page.closed(), 'the view turned to the next flight');
    assert.ok(!page.shows('back'));
    page.backend.state = later(page.backend.state, { step: 1 });
    await page.signal();
    assert.ok(page.shows('back'), 'the convoy is on the leg');
    page.backend.state = later(page.backend.state, { step: 0 }, 2);
    page.online();
    await settle();
    assert.ok(!page.shows('back'), 'the member is back');
    page.dismiss();
    assert.ok(!page.rooms.has(ROOM), 'nobody shows the flight any more');
    const before = page.urls.length;
    page.online();
    await settle();
    assert.equal(page.urls.length, before);
});

test('closing the flight view leaves the map with the signals of the flight', async () => {
    const page = await openWithView();
    page.dismiss();
    page.backend.state = later(page.backend.state, { step: 1 });
    await page.signal();
    assert.match(page.list(), /data-map-flight-step="1"/);
});

test('going back to where no route was closes the flight view with the route', async () => {
    const page = await openWithView();
    page.visited.unshift('');
    await page.back();
    assert.equal(page.element(ROUTE).hidden, true);
    assert.ok(page.closed());
    assert.ok(!page.rooms.has(ROOM));
    await page.forward();
    assert.equal(page.element(ROUTE).hidden, false);
    page.backend.refusal = HIDDEN;
    await page.signal();
    assert.equal(page.said().match(/flight\.not\.hidden/g)?.length, 1);
});

test('a refusal that arrives after the route was closed says nothing', async () => {
    const page = await openMission();
    const { backend } = page;
    const serve = backend.serve.bind(backend);
    let answer;
    backend.serve = (...asked) =>
        new Promise((resolve) => {
            answer = () => resolve(serve(...asked));
        });
    await page.signal();
    await page.click(BODY, { mapRouteClose: '' });
    backend.refusal = HIDDEN;
    answer();
    await settle();
    assert.deepEqual(page.toasts(), []);
});

test('a refusal is told after the route was closed while a step has no answer', async () => {
    const page = await openMission();
    loseAnswers(page);
    page.backend.fails = true;
    await page.press('on');
    await page.click(BODY, { mapRouteClose: '' });
    page.backend.fails = false;
    page.backend.refusal = HIDDEN;
    await page.pass(5);
    assert.equal(page.toasts().length, 1);
    assert.match(page.toasts()[0], /^flight\.not\.hidden/);
});

test('the map asks again by itself while a step has no answer', async () => {
    const page = await openMission();
    loseAnswers(page);
    page.backend.fails = true;
    await page.press('on');
    assert.equal(notice(page), 'flight.not.unknown');
    page.backend.fails = false;
    page.backend.state = later(page.backend.state, { step: 1 });
    await page.pass(5);
    assert.match(page.list(), /data-map-flight-step="1"/);
    assert.equal(notice(page), null);
});

test('the return to the tab tells what became of a step whose route was closed', async () => {
    const page = await openMission();
    loseAnswers(page);
    page.backend.fails = true;
    await page.press('on');
    await page.click(BODY, { mapRouteClose: '' });
    page.tabShown(false);
    await page.pass(5);
    page.backend.fails = false;
    page.backend.state = later(page.backend.state, { step: 1 });
    page.tabShown(true);
    await settle();
    assert.equal(page.toasts().length, 1);
    assert.match(page.toasts()[0], /^flight\.late/);
    const before = page.urls.length;
    page.tabShown(true);
    await settle();
    assert.equal(page.urls.length, before, 'nothing waits any more');
});

test('a flight that is opened again tells the end of its step once', async () => {
    for (const [end, word] of [
        ['counts', /flight\.late/g],
        ['hidden', /flight\.not\.hidden/g],
    ]) {
        const page = await openMission();
        loseAnswers(page);
        await page.press('on');
        page.visited.unshift('');
        await page.back();
        assert.equal(page.element(ROUTE).hidden, true);
        await page.forward();
        assert.equal(notice(page), 'flight.not.unknown', 'the step still waits for its end');
        if (end === 'hidden') page.backend.refusal = HIDDEN;
        else page.backend.state = later(page.backend.state, { step: 1 });
        page.tabShown(true);
        await page.rest();
        const said = `${message(page)} ${page.toasts().join()}`;
        assert.equal(said.match(word)?.length, 1, said);
        assert.doesNotMatch(said, /flight\.foreign/);
    }
});

test('what others changed while the route was closed is no news once it opens again', async () => {
    const page = await openMission();
    page.visited.unshift('');
    await page.back();
    page.backend.state = later(page.backend.state, { step: 1 });
    await page.forward();
    assert.match(page.list(), /data-map-flight-step="1"/);
    assert.deepEqual(page.toasts(), []);
    page.backend.state = later(page.backend.state, { step: 0 }, 2);
    await page.signal();
    assert.equal(page.toasts().length, 1);
});

test('the end page over the map hears nothing of the next flight', async () => {
    const line = { title: 'Gold run', outcome: 'FINISHED' };
    const page = await openWithView({
        extra: { step: 4 },
        answers: { [`${HOME}/flights/entry-1`]: { line } },
    });
    const { backend } = page;
    const serve = backend.serve;
    backend.serve = async (method, request) => {
        if (!request.url.endsWith('/finish')) return serve(method, request);
        backend.state = null;
        return { ok: true, status: 200, body: copy({ historyEntryId: 'entry-1' }) };
    };
    await page.finish();
    assert.ok(page.ends(), 'the view shows the end');
    assert.ok(!page.rooms.has(ROOM), 'nobody shows a flight any more');
    const said = page.said();
    backend.state = manned({}, { id: ROUTE_ID });
    page.online();
    await settle();
    assert.equal(page.said(), said);
    page.dismiss();
    assert.ok(page.closed());
});
