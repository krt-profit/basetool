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

/** Tests of a running flight on the starmap: where it is, its buttons and its end (REQ-TRADE-194). */

import assert from 'node:assert/strict';
import test from 'node:test';
import { later, load as job } from './flight-harness.mjs';
import {
    Backend,
    BODY,
    copy,
    flying,
    ID,
    openFlight,
    ROOM,
    ROUTE,
    ticked,
} from './map-flight-harness.mjs';
import { miniDocument } from './mini-dom.mjs';
import { load, stop } from './route-harness.mjs';

const { flightSteps } = load(['map-flight-steps'], ['flightSteps']);

/** Buttons that take a tap. */
const FREE = { locked: false, sending: null };

/** Lists what the buttons of a flight do and say. */
const buttonsOf = (state) =>
    [...String(flightSteps(state, FREE)).matchAll(/data-map-flight="(\w+)"[^>]*>([^<&]*)/g)].map(
        ([, what, text]) => `${what} ${text}`,
    );

test('the buttons follow the step', () => {
    const loading = flying();
    assert.deepEqual(
        buttonsOf(loading),
        ['view map.flight.jobs'],
        'open jobs are ticked elsewhere',
    );
    assert.match(String(flightSteps(loading, FREE)), /map\.flight\.jobs&lt;1\|/, 'it counts them');
    assert.deepEqual(buttonsOf(ticked(loading)), ['on flight.done']);
    assert.deepEqual(
        buttonsOf({ ...loading, step: 1 }),
        ['back flight.back', 'on flight.arrived'],
        'on the way the jobs of the stop behind do not hold the flight',
    );
    assert.deepEqual(
        buttonsOf(ticked({ ...loading, step: 4 })),
        ['view map.flight.view'],
        'a flight ends in its view',
    );
});

test('the jobs of the whole convoy count', () => {
    const convoy = flying({
        loadingJobs: [job('one', 0, 'PURCHASE'), job('two', 0, 'PURCHASE', { ship: 1 })],
    });
    assert.match(String(flightSteps(convoy, FREE)), /map\.flight\.jobs&lt;2\|/);
});

test('a step pressed while the convoy moves is that of the flight on screen', async () => {
    const page = await openFlight(ticked(flying()));
    const before = page.list();
    const { stepCounter } = page.backend.state;
    const release = page.hold(BODY, page.drawn('on'));
    page.backend.state = later(page.backend.state, { step: 1 });
    await page.signal();
    assert.equal(page.list(), before, 'the pressed button stays');
    await release();
    assert.deepEqual(page.backend.steps, ['0>1']);
    assert.deepEqual(page.backend.counters, [stepCounter]);
    assert.notEqual(page.list(), before, 'then the list follows');
    assert.match(page.list(), /data-map-flight="back"/);
});

/** Rates the danger at the first stop of a flight. */
const endangered = (state, danger) => {
    const [first, ...others] = state.route.stops;
    return { ...state, route: { ...state.route, stops: [{ ...first, danger }, ...others] } };
};
const DANGER = { value: 4, members: 4, ageDays: 2 };

test('a later state of a flight does not bring back a danger too few members stand for', async () => {
    const state = endangered(ticked(flying()), DANGER);
    const page = await openFlight(state, { readRated: async () => ({}) });
    assert.match(page.list(), /Terminal a/);
    assert.doesNotMatch(page.list(), /map\.danger/);
    await page.press('on');
    assert.doesNotMatch(page.list(), /map\.danger/);
});

test('a danger the flight lost goes before the ratings are read again', async () => {
    const object = { scale: 'DANGER', placeId: 'lorville' };
    const page = await openFlight(endangered(ticked(flying()), DANGER), {
        readRated: async () => ({ ratings: [{ ...DANGER, object }] }),
    });
    assert.match(page.list(), /map\.danger/);
    page.backend.state = endangered(later(page.backend.state, {}), null);
    await page.signal();
    assert.doesNotMatch(page.list(), /map\.danger/);
});

test('a danger the flight lost with another plan of its route makes the map read once more', async () => {
    const object = { scale: 'DANGER', placeId: 'lorville' };
    let reads = 0;
    const page = await openFlight(endangered(ticked(flying()), DANGER), {
        readRated: async () => {
            reads += 1;
            return { ratings: [{ ...DANGER, object }] };
        },
    });
    const before = reads;
    const { state } = page.backend;
    const routeCounter = state.routeCounter + 1;
    page.backend.state = endangered(later(state, { routeCounter }), null);
    await page.signal();
    assert.equal(reads, before + 1);
    assert.match(page.list(), /map\.danger/);
    page.backend.state = later(page.backend.state, {});
    await page.signal();
    assert.equal(reads, before + 1, 'and not with every state');
});

test('a state of the flight sent after a refusal warns again', async () => {
    const page = await openFlight(endangered(ticked(flying()), DANGER), {
        readRated: () => Promise.reject(Object.assign(new Error('refused'), { status: 404 })),
    });
    assert.doesNotMatch(page.list(), /map\.danger/);
    page.backend.state = later(page.backend.state, {});
    await page.signal();
    assert.match(page.list(), /map\.danger/);
});

test('an equal state of the flight sent after a refusal warns with the next drawing', async () => {
    const page = await openFlight(endangered(ticked(flying()), DANGER), {
        readRated: () => Promise.reject(Object.assign(new Error('refused'), { status: 404 })),
    });
    assert.doesNotMatch(page.list(), /map\.danger/);
    await page.signal();
    await page.click('starmap-list', { mapId: 'lorville' });
    assert.match(page.list(), /map\.danger/);
});

test('the own flight opened on the map after a return warns by the danger it was planned with', async () => {
    const page = await openFlight(endangered(ticked(flying()), DANGER));
    assert.match(page.list(), /map\.danger/);
    await page.click('starmap-list', { mapId: 'lorville' });
    await page.click(BODY, { mapRouteClose: '' });
    assert.equal(page.element(ROUTE).hidden, true);
    page.tabShown(true);
    await page.rest();
    await page.back();
    assert.equal(page.element(ROUTE).hidden, false);
    assert.match(page.list(), /map\.danger/);
});

test('a step names the counter of the flight the list shows', async () => {
    const page = await openFlight(ticked(flying({ step: 1, stepCounter: 7 })));
    await page.press('on');
    page.backend.state = { ...page.backend.state, step: 1, stepCounter: 9 };
    await page.signal();
    await page.press('on');
    assert.deepEqual(page.backend.counters, [7, 9]);
});

test('the map shows where the convoy is, and the list says it in words', async () => {
    const page = await openFlight(ticked(flying({ step: 1 })));
    assert.equal(page.element(ROUTE).hidden, false);
    assert.match(page.element('starmap-route-title').textContent, /Terminal a|a - /);
    assert.match(page.drawing.markup, /#krt-map-ship"/);
    assert.match(page.drawing.markup, /map-badge[^>]*is-done/);
    assert.match(page.list(), /route-leg is-current" aria-current="step"[^]*?map\.flight\.current/);
    assert.equal(page.list().match(/map\.flight\.current/g).length, 1);
    assert.match(page.list(), /map\.flight\.done/);
    assert.match(page.list(), /trade-routes#flight"/);
    assert.match(page.visited.at(-1), /flight=0/);
    assert.equal(page.window.reads, 0, 'watching reads no choices of the planner');
});

test('a step moves the flight in place and keeps level and choice', async () => {
    const page = await openFlight(ticked(flying()));
    await page.click('starmap-crumbs', { mapLevel: '' });
    await page.press('on');
    assert.deepEqual(page.backend.steps, ['0>1']);
    assert.match(page.list(), /flight\.arrived/);
    assert.match(page.element('starmap-list-heading').textContent, /overview/);
    await page.press('back');
    assert.deepEqual(page.backend.steps, ['0>1', '1>0']);
    assert.match(page.list(), /flight\.done/);
    assert.deepEqual([...page.window.toasts], []);
});

test('the current step stays in sight, and only a step moves the list', async () => {
    const page = await openFlight(ticked(flying()));
    const seen = [];
    page.element(BODY).parts['.is-current'] = {
        getBoundingClientRect: () => ({ top: 0, bottom: 0 }),
        scrollIntoView: (where) => seen.push({ ...where }),
    };
    await page.click('starmap-crumbs', { mapLevel: '' });
    assert.deepEqual(seen, [], 'the member may read elsewhere in the list');
    await page.press('on');
    assert.deepEqual(seen, [{ block: 'nearest' }]);
});

test('the list keeps its entries clear of the row of buttons, also with a notice', async () => {
    const page = await openFlight(ticked(flying()));
    const room = {};
    page.element(ROUTE).style = {
        setProperty: (name, value) => {
            room[name] = value;
        },
        removeProperty: (name) => delete room[name],
    };
    const seen = [];
    const row = { offsetHeight: 110 };
    page.element(BODY).parts = {
        '[data-map-flight-buttons]': row,
        '.is-current': {
            getBoundingClientRect: () => ({ top: 0, bottom: 40 }),
            scrollIntoView: () => seen.push(room[ROOM]),
        },
    };
    await page.click('starmap-crumbs', { mapLevel: '' });
    assert.equal(room[ROOM], '110px');
    seen.length = 0;
    await page.click('starmap-crumbs', { mapLevel: '' });
    assert.deepEqual(seen, [], 'a row that stays as high moves nothing');
    row.offsetHeight = 130;
    page.element(BODY).clientHeight += 20;
    await page.resize(300, 300);
    assert.deepEqual(seen, ['130px'], 'the row wraps on a narrower page');
    seen.length = 0;
    page.window.connected = false;
    row.offsetHeight = 160;
    await page.press('on');
    assert.match(page.list(), /role="alert"/);
    assert.deepEqual(seen, [], 'the list moves with its new size');
    page.element(BODY).clientHeight += 30;
    await page.resize(300, 300);
    assert.deepEqual(seen, ['160px'], 'the notice alone moves the list, once there is room');
    page.element(BODY).parts = {};
    page.backend.state = null;
    await page.signal();
    assert.deepEqual(room, {});
});

test('the entry of the step stays in view when the list loses room under it', async () => {
    const page = await openFlight(ticked(flying()));
    const seen = [];
    const section = page.element(ROUTE);
    let bottom = 200;
    section.clientHeight = 260;
    section.getBoundingClientRect = () => ({ top: 100 });
    page.element(BODY).parts = {
        '[data-map-flight-buttons]': { offsetHeight: 50 },
        '.is-current': {
            getBoundingClientRect: () => ({ top: 50 + bottom, bottom: 100 + bottom }),
            scrollIntoView: (where) => seen.push({ ...where }),
        },
    };
    await page.resize(300, 300);
    seen.length = 0;
    section.clientHeight = 280;
    await page.resize(300, 310);
    assert.deepEqual(seen, [], 'more room hides nothing');
    section.clientHeight = 240;
    await page.resize(300, 300);
    assert.deepEqual(seen, [{ block: 'nearest' }]);
    seen.length = 0;
    for (const away of [260, 10, -5]) {
        section.clientHeight = 240;
        await page.resize(300, 300);
        bottom = away;
        section.clientHeight = 220;
        await page.resize(300, 290);
    }
    assert.deepEqual(seen, [], 'the member may have scrolled elsewhere');
    bottom = 200;
    section.clientHeight = 250;
    await page.resize(300, 300);
    section.clientHeight = 240;
    await page.click('starmap-crumbs', { mapLevel: '' });
    await page.resize(300, 290);
    assert.deepEqual(seen, [{ block: 'nearest' }], 'also when the list is drawn in between');
    seen.length = 0;
    section.clientHeight = 300;
    await page.click('starmap-crumbs', { mapLevel: '' });
    bottom = 240;
    section.clientHeight = 250;
    await page.resize(300, 300);
    assert.deepEqual(seen, [{ block: 'nearest' }], 'also when it was drawn with more room');
});

test('the row that stays in view holds the steps alone, the ways out follow it', async () => {
    const page = await openFlight(ticked(flying({ step: 1 })));
    const [, row] = page.list().split('map-section__actions map-section__actions--flight');
    const [steps, out] = row.split('</div>');
    assert.match(steps, /data-map-flight="back"[^]*data-map-flight="on"/);
    assert.doesNotMatch(steps, /data-map-route-(page|close)/);
    assert.match(
        out,
        /class="map-section__actions"[^]*data-map-route-page[^]*data-map-route-close/,
    );
});

test('two devices that take the same step move the flight once', async () => {
    const backend = new Backend(ticked(flying()));
    const phone = await openFlight(null, { backend });
    const desk = await openFlight(null, { backend });
    await phone.press('on');
    await desk.press('on');
    assert.equal(backend.state.step, 1);
    assert.deepEqual([...desk.window.toasts], [], 'the later one hears no refusal');
    assert.match(desk.list(), /flight\.arrived/);
});

test('a double tap takes one step', async () => {
    const page = await openFlight(ticked(flying()));
    await page.tap('on');
    assert.match(page.list(), /data-map-flight="on"[^>]*aria-disabled="true"/);
    await page.tap('on');
    await page.tap('back');
    assert.deepEqual(page.backend.steps, ['0>1']);
    await page.rest();
    assert.doesNotMatch(page.list(), /aria-disabled/);
    await page.tap('back');
    assert.deepEqual(page.backend.steps, ['0>1', '1>0']);
});

test('the second half of a double tap does not open the flight view', async () => {
    const page = await openFlight(ticked(flying({ step: 3 })));
    await page.tap('on');
    assert.match(page.list(), /data-map-flight="view"/, 'the last stop leads to the view');
    await page.tap('view');
    assert.deepEqual([...page.window.views], []);
    await page.rest();
    await page.tap('view');
    assert.equal(page.window.views.length, 1);
});

test('the buttons rest until a step is answered', async () => {
    const page = await openFlight(ticked(flying()));
    const { serve } = page.window;
    const answer = Promise.withResolvers();
    page.window.serve = async (...asked) => {
        await answer.promise;
        return serve(...asked);
    };
    await page.press('on');
    assert.match(
        page.list(),
        /data-map-flight="on" data-map-flight-step="0" aria-disabled="true">flight\.job\.saving/,
    );
    await page.press('on');
    answer.resolve();
    await page.rest();
    assert.deepEqual(page.backend.steps, ['0>1']);
});

test('a step is about the flight as the list shows it', async () => {
    const page = await openFlight(ticked(flying()));
    const sent = [];
    const { memberFlight } = page.window;
    const move = memberFlight.move.bind(memberFlight);
    memberFlight.move = (seen, by) => {
        sent.push(seen);
        return move(seen, by);
    };
    const first = memberFlight.flight;
    await page.press('on');
    page.backend.state = later(page.backend.state, { step: 2 }, 5);
    await page.signal();
    await page.press('on');
    assert.equal(sent[0], first, 'whole, as the flight view hands it over');
    assert.equal(sent[1].step, 2);
    assert.deepEqual(page.backend.steps, ['0>1', '2>3']);
});

test('an outdated step says so and shows the flight as it is', async () => {
    const page = await openFlight(ticked(flying()));
    page.backend.state = later(page.backend.state, { step: 3 }, 9);
    await page.press('on');
    assert.match(page.list(), /role="alert"><span>flight\.not\.changed/);
    assert.doesNotMatch(page.list(), /aria-disabled/);
    assert.match(page.list(), /flight\.arrived/);
    assert.equal(page.backend.state.step, 3);
    await page.press('on');
    assert.doesNotMatch(page.list(), /role="alert"/, 'the next step takes it away');
});

test('a step without a connection says so beside the buttons, not in a toast', async () => {
    const page = await openFlight(ticked(flying()));
    page.window.connected = false;
    await page.press('on');
    assert.match(page.list(), /role="alert"><span>flight\.not\.offline/);
    assert.deepEqual([...page.window.toasts], []);
    assert.deepEqual(page.backend.steps, []);
    page.backend.state = later(page.backend.state, { step: 1 });
    await page.signal();
    assert.doesNotMatch(page.list(), /role="alert"/, 'the step it was about is over');
});

test('a step whose end nobody knows is left to the bar of the page', async () => {
    const page = await openFlight(ticked(flying()));
    page.window.serve = async (method, request) => {
        if (method === 'GET') throw Object.assign(new Error('gone'), { status: 503 });
        request.onLost();
        return { ok: false, status: 503, body: null };
    };
    await page.press('on');
    assert.equal(page.window.memberFlight.word, 'unknown');
    assert.doesNotMatch(page.list(), /role="alert"/);
    assert.match(page.list(), /data-map-flight="on" data-map-flight-step="0">flight\.done/);
});

test('a step of another device shows in place', async () => {
    const page = await openFlight(ticked(flying()));
    page.backend.state = later(page.backend.state, { step: 1 });
    await page.signal();
    assert.match(page.list(), /flight\.arrived/);
});

test('open loading jobs open the flight view over the map', async () => {
    const page = await openFlight(flying());
    await page.press('view');
    assert.equal(page.window.views.length, 1);
    await page.press('view');
    assert.equal(page.window.views.length, 2);
    assert.equal(page.window.reads, 1, 'the choices are read once');
    assert.deepEqual(page.backend.steps, []);
});

test('pressing again while the choices are read opens one flight view', async () => {
    const page = await openFlight(flying());
    const { readChoices } = page.window;
    const read = Promise.withResolvers();
    page.window.readChoices = async () => {
        await read.promise;
        return readChoices();
    };
    await page.press('view');
    await page.press('view');
    read.resolve();
    await page.rest();
    assert.equal(page.window.views.length, 1);
    assert.equal(page.window.reads, 1);
});

test('closing the route or measuring cancels the flight view that is opening', async () => {
    const closing = (page) => page.click(BODY, { mapRouteClose: '' });
    const measuring = (page) => page.element('starmap-measure-toggle').fire('click');
    for (const leave of [closing, measuring]) {
        const page = await openFlight(flying());
        const { readChoices } = page.window;
        const read = Promise.withResolvers();
        page.window.readChoices = () => read.promise;
        await page.press('view');
        await leave(page);
        read.resolve(await readChoices());
        await page.rest();
        assert.equal(page.window.views.length, 0);
        assert.deepEqual([...page.window.toasts], []);
    }
});

test('a press after a cancelled opening opens one view, whatever becomes of the first', async () => {
    const page = await openFlight(flying());
    const choices = await page.window.readChoices();
    const reads = [Promise.withResolvers(), Promise.withResolvers()];
    let asked = 0;
    page.window.readChoices = () => reads[asked++].promise;
    await page.press('view');
    page.window.cancelOpening();
    await page.press('view');
    assert.equal(asked, 2);
    reads[0].reject(new Error('lost'));
    await page.rest();
    assert.deepEqual([...page.window.toasts], [], 'nobody waits for the first any more');
    await page.press('view');
    reads[1].resolve(choices);
    await page.rest();
    assert.equal(page.window.views.length, 1, 'the third press waits for the second');
});

test('an opening is also cancelled while the flight is read', async () => {
    const page = await openFlight(flying());
    const { serve } = page.window;
    const answer = Promise.withResolvers();
    page.window.serve = async (...asked) => {
        await answer.promise;
        return serve(...asked);
    };
    await page.press('view');
    page.window.cancelOpening();
    answer.resolve();
    await page.rest();
    assert.equal(page.window.views.length, 0);
});

test('choices nobody answers with leave the next press a new try', async () => {
    const page = await openFlight(flying());
    const { readChoices } = page.window;
    page.window.readChoices = () => new Promise(() => {});
    await page.press('view');
    assert.deepEqual([...page.window.toasts], []);
    await page.pass(10);
    assert.match(page.window.toasts[0], /flight\.lost/);
    page.window.readChoices = readChoices;
    await page.press('view');
    assert.equal(page.window.views.length, 1);
});

test('choices that cannot be read leave the map and are read again', async () => {
    const page = await openFlight(flying());
    const { readChoices } = page.window;
    page.window.readChoices = () => Promise.reject(new Error('lost'));
    await page.press('view');
    assert.match(page.window.toasts[0], /flight\.lost/);
    page.window.readChoices = readChoices;
    await page.press('view');
    assert.equal(page.window.views.length, 1);
});

test('the end of a flight leaves its route without buttons', async () => {
    const page = await openFlight(ticked(flying({ step: 2 })));
    page.backend.state = null;
    await page.signal();
    assert.equal(page.element(ROUTE).hidden, false);
    assert.match(page.list(), /map\.flight\.ended/);
    assert.match(page.list(), /Terminal b/);
    assert.doesNotMatch(page.list(), /trade-routes#flight/, 'its page has nothing to show');
    assert.doesNotMatch(page.list(), /data-map-flight|aria-current/);
    assert.doesNotMatch(page.drawing.markup, /#krt-map-ship"/);
    assert.match(page.voice(), /map\.flight\.ended/);
});

test('a new flight does not take the place of the ended one', async () => {
    const page = await openFlight(ticked(flying()));
    page.backend.state = { ...ticked(flying({ step: 2 })), id: 'another' };
    await page.signal();
    assert.match(page.list(), /map\.flight\.ended/);
    assert.doesNotMatch(page.list(), /data-map-flight/);
    page.backend.state = later(ticked(flying({ step: 2 })), {}, 9);
    await page.signal();
    assert.match(page.list(), /map\.flight\.ended/, 'an ended flight does not go on');
});

test('a flight the member does not fly is not found', async () => {
    for (const state of [null, { ...flying(), id: 'another' }]) {
        const page = await openFlight(state);
        assert.match(page.element('starmap-message').markup, /map\.notFound/);
        assert.equal(page.element(ROUTE).hidden, true);
        assert.doesNotMatch(page.visited.at(-1), /flight=/);
    }
});

test('a read that fails can be tried again, a switched off tool says so', async () => {
    const backend = new Backend(flying());
    backend.fails = true;
    const page = await openFlight(null, { backend });
    assert.match(page.element('starmap-alerts').markup, /data-map-retry="route"/);
    backend.fails = false;
    await page.click('starmap-alerts', { mapRetry: 'route' });
    assert.equal(page.element(ROUTE).hidden, false);

    const off = new Backend(flying());
    Object.assign(off, { fails: true, code: 'TRADE_ROUTES_DISABLED' });
    const closed = await openFlight(null, { backend: off });
    assert.match(closed.element('starmap-message').markup, /map\.off/);
});

test('the list is busy while its flight is read', async () => {
    const backend = new Backend(flying());
    const answer = Promise.withResolvers();
    backend.serve = () => answer.promise;
    const page = await openFlight(null, { backend });
    const isBusy = () => page.element(BODY).getAttribute('aria-busy');
    assert.equal(isBusy(), 'true');
    answer.reject(Object.assign(new Error('down'), { status: 500 }));
    await page.pass(0);
    assert.equal(isBusy(), 'false');
});

test('a flight that is read later by another part of the page takes the failure away', async () => {
    const backend = new Backend(ticked(flying()));
    backend.fails = true;
    const page = await openFlight(null, { backend });
    assert.match(page.element('starmap-alerts').markup, /data-map-retry="route"/);
    backend.fails = false;
    await page.signal();
    assert.equal(page.element(ROUTE).hidden, false);
    assert.doesNotMatch(page.element('starmap-alerts').markup, /data-map-retry="route"/);
    await page.press('on');
    assert.deepEqual(backend.steps, ['0>1']);
});

test('a flight that is read during the wait after a refusal is not asked for again', async () => {
    const backend = new Backend(ticked(flying()));
    const serve = backend.serve.bind(backend);
    let reads = 0;
    let refuses = true;
    backend.serve = (method, request) => {
        if (method === 'GET') reads += 1;
        if (!refuses) return serve(method, request);
        return Promise.reject(Object.assign(new Error('busy'), { status: 429, retryAfter: 30 }));
    };
    const page = await openFlight(null, { backend });
    refuses = false;
    await page.signal();
    assert.equal(page.element(ROUTE).hidden, false);
    const before = reads;
    await page.pass(30);
    assert.equal(reads, before);
});

test('another flight that is read later is left to the next try', async () => {
    const backend = new Backend({ ...flying(), id: 'another' });
    backend.fails = true;
    const page = await openFlight(null, { backend });
    backend.fails = false;
    await page.signal();
    assert.equal(page.element(ROUTE).hidden, true);
    assert.match(page.element('starmap-alerts').markup, /data-map-retry="route"/);
});

test('a closed flight is no longer heard', async () => {
    const page = await openFlight(ticked(flying()));
    await page.click(BODY, { mapRouteClose: '' });
    assert.equal(page.element(ROUTE).hidden, true);
    page.backend.state = null;
    await page.signal();
    assert.doesNotMatch(page.voice(), /map\.flight\.ended/);
});

test('a late answer about a closed flight changes nothing', async () => {
    const backend = new Backend(null);
    const serve = backend.serve.bind(backend);
    const waiting = [];
    backend.serve = (...asked) =>
        new Promise((resolve) => waiting.push(() => resolve(serve(...asked))));
    const page = await openFlight(null, { backend });
    page.window.location.search = '';
    await page.back();
    const said = page.element('starmap-message').markup;
    for (const go of waiting) go();
    await page.rest();
    assert.equal(page.element('starmap-message').markup, said);
});

/** Shows a flight without a page and counts how often its end was said. */
function shown(state, fly, store = {}) {
    const { FlightOnMap } = load(['map-flight'], ['FlightOnMap']);
    const nothing = () => {};
    const said = [];
    const timers = new Set();
    const watched = new FlightOnMap(
        { kind: 'flight', id: ID },
        { reading: () => ({ news: null, rest: nothing, load: nothing }) },
        {
            store: Object.assign(store, { listen: () => nothing }),
            rights: () => ({ fly }),
            timers: {
                later: () => {
                    timers.add(timers.size + 1);
                    return timers.size;
                },
                cancel: (timer) => timers.delete(timer),
            },
            view: nothing,
        },
        { onState: nothing, onReady: nothing, onLost: nothing, onEnded: () => said.push('ended') },
    );
    watched.take(state);
    return { watched, said, timers };
}

test('who may not fly sees the step without a button', () => {
    const state = ticked(flying({ step: 1 }));
    const { watched } = shown(state, false);
    assert.equal(watched.controls, null);
    assert.equal(watched.step, 1);
    assert.match(String(shown(state, true).watched.controls), /data-map-flight/);
});

test('the end is said once, whatever the member flies next', () => {
    const { watched, said } = shown(ticked(flying()), true);
    watched.take(null);
    watched.take({ ...flying(), id: 'another' });
    watched.take(null);
    assert.deepEqual(said, ['ended']);
});

test('the route of an ended flight keeps the age of its ratings when another one starts', () => {
    const state = ticked(flying());
    const store = { rated: { flight: state, asked: 5 } };
    const { watched } = shown(state, true, store);
    assert.equal(watched.rated.asked, 5);
    store.rated = { flight: { ...state, id: 'another' }, asked: 9 };
    watched.take(store.rated.flight);
    assert.equal(watched.rated.asked, 5);
});

/** Opens the starmap on a flight whose section holds real elements, which take the keyboard focus. */
async function openWithFocus(state) {
    const real = miniDocument(`<div id="${BODY}"></div>`);
    const page = await openFlight(state, { real });
    return {
        ...page,
        focus: (selector) => real.querySelector(selector).focus(),
        focused: () => ({ ...real.activeElement.dataset }),
        /** Presses Enter, which does nothing outside of a button. */
        enter: async () => {
            const { activeElement } = real;
            if (activeElement.nodeName === 'BUTTON') activeElement.click();
            await page.rest();
        },
    };
}

test('a second Enter after a step does nothing', async () => {
    for (const [step, what, taken] of [
        [0, 'on', '0>1'],
        [1, 'on', '1>2'],
        [1, 'back', '1>0'],
    ]) {
        const page = await openWithFocus(ticked(flying({ step })));
        page.focus(`[data-map-flight="${what}"]`);
        await page.enter();
        assert.deepEqual(
            page.focused(),
            { mapFlightButtons: '' },
            'the next Tab finds the buttons',
        );
        page.backend.state = later(page.backend.state, { step: page.backend.state.step }, 5);
        await page.signal();
        await page.enter();
        assert.deepEqual(page.backend.steps, [taken]);
    }
});

test('a step whose answer is lost leaves the focus on its button', async () => {
    const page = await openWithFocus(ticked(flying({ step: 1 })));
    page.window.serve = async (method, request) => {
        if (method === 'GET') throw Object.assign(new Error('gone'), { status: 503 });
        request.onLost();
        return { ok: false, status: 503, body: null };
    };
    page.focus('[data-map-flight="on"]');
    await page.enter();
    assert.deepEqual(page.focused(), { mapFlight: 'on', mapFlightStep: '1' });
});

test('a step of another device takes the focus from no other control', async () => {
    const page = await openWithFocus(ticked(flying()));
    for (const [control, step] of [
        ['[data-map-route-page]', 1],
        ['[data-map-route-close]', 2],
        ['[data-map-route-stop="b"]', 3],
    ]) {
        page.focus(control);
        const before = page.focused();
        page.backend.state = later(page.backend.state, { step }, step);
        await page.signal();
        assert.deepEqual(page.focused(), before);
    }
});

test('a stop that moves keeps the focus', async () => {
    const page = await openWithFocus(ticked(flying()));
    page.focus('[data-map-route-stop="b"]');
    const next = later(page.backend.state, {}, 5);
    next.route = copy(next.route);
    next.route.stops.splice(1, 0, stop('d', [], { placeId: 'twin-b' }));
    page.backend.state = next;
    await page.signal();
    assert.match(page.element(BODY).textContent, /Terminal d.*Terminal b/s);
    assert.deepEqual(page.focused(), { mapRouteStop: 'b' });
});

test('another stop in the same place of the route does not take the focus', async () => {
    const page = await openWithFocus(ticked(flying()));
    page.focus('[data-map-route-stop="b"]');
    const next = later(page.backend.state, {}, 5);
    next.route = copy(next.route);
    next.route.stops[1] = stop('d', [], { placeId: 'twin-b' });
    page.backend.state = next;
    await page.signal();
    assert.deepEqual(page.focused(), { mapFlightButtons: '' });
});

test('the end of a flight takes the focus from its buttons to its route', async () => {
    const page = await openWithFocus(ticked(flying({ step: 1 })));
    page.focus('[data-map-flight="on"]');
    page.backend.state = null;
    await page.signal();
    await page.enter();
    assert.equal(page.document.activeElement.id, BODY);
});

test('a flight that is left waits for nothing', () => {
    const { watched, timers } = shown(ticked(flying()), true);
    assert.equal(timers.size, 1, 'its buttons rest at first');
    watched.leave();
    assert.equal(timers.size, 0);
});
