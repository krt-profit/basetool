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
 * Tests what a flight says while the server is out of reach, on the real transport, maintenance mode and
 * toasts: that mode keeps error toasts back (REQ-FE-040), so the page itself has to say it.
 */

import assert from 'node:assert/strict';
import test from 'node:test';
import { flight, later, load } from './flight-harness.mjs';
import { FLIGHT, openFlight } from './flight-page.mjs';
import { job, route, stop } from './route-harness.mjs';

const TICK = `PUT ${FLIGHT}/flight-1/loading-jobs/buy`;
const TICKED = load('buy', 0, 'PURCHASE', { actualScu: 10, actualPrice: 5, version: 1 });
const REPLAN = 'POST /api/proxy/trade-routes/jobs/replan';
const UNKNOWN = /flight\.not\.unknown/;

/** What stands in for the answer of a server nobody reaches. */
const OUTAGES = {
    'no connection': { status: 0 },
    'the maintenance answer of the edge': {
        status: 503,
        headers: { 'X-Basetool-Maintenance': '1' },
    },
    'a gateway without its server': { status: 502 },
};

/** Opens a flight whose server a test takes away. */
async function opened(state = flight(['a', 'b', 'c']), answers = {}, page = {}) {
    const net = { out: null };
    const online = (answer) => (payload) => net.out ?? answer(payload);
    const all = {
        [`GET ${FLIGHT}`]: () => (shown.held.state ? { body: shown.held.state } : { status: 204 }),
        ...answers,
    };
    const shown = { held: { state } };
    const opening = await openFlight(
        state,
        Object.fromEntries(Object.entries(all).map(([call, answer]) => [call, online(answer)])),
        { real: true, ...page },
    );
    shown.held = opening.held;
    const toasts = () =>
        opening.document.querySelectorAll('.notification-toast p').map((text) => text.textContent);
    const tick = async () => {
        const box = opening.view().querySelector('[data-flight-tick="buy"]');
        box.checked = true;
        box.fire('change');
        await opening.settle();
        await opening.settle();
    };
    return { ...opening, net, toasts, tick };
}

for (const [name, out] of Object.entries(OUTAGES)) {
    test(`a tick nobody confirmed stays unclear in the view: ${name}`, async () => {
        const page = await opened(undefined, { [TICK]: () => ({ status: 500 }) });
        page.net.out = out;
        await page.tick();
        assert.match(page.notice(), UNKNOWN);
        assert.deepEqual(page.toasts(), []);

        page.net.out = null;
        page.held.state = later(page.held.state, {
            loadingJobs: [TICKED, page.held.state.loadingJobs[1]],
        });
        await page.signal();
        assert.equal(page.notice(), '');
        assert.match(page.toasts().at(-1), /^flight\.late/);
    });
}

test('a tick without a connection stands in the view as not saved until the next write', async () => {
    const page = await opened(undefined, {
        [TICK]: () => ({ body: later(page.held.state, { loadingJobs: [TICKED] }) }),
    });
    page.window.navigator.onLine = false;
    await page.tick();
    assert.match(page.notice(), /flight\.not\.offline/);
    assert.equal(page.asked(TICK).length, 0);

    page.window.navigator.onLine = true;
    await page.tick();
    assert.equal(page.notice(), '');
});

test('the member can put the notice away', async () => {
    const page = await opened();
    page.net.out = OUTAGES['no connection'];
    await page.tick();
    await page.press('[data-flight-act="noted"]');
    assert.equal(page.notice(), '');
});

test('the bar and a view that opens again say that a write is unclear', async () => {
    const page = await opened();
    page.net.out = OUTAGES['no connection'];
    await page.tick();
    const unsure = page.document.querySelector('[data-flight-bar="unsure"]');
    assert.equal(unsure.hidden, false);
    page.document.getElementById('flight-layer').fire('close');

    page.net.out = null;
    page.did.heard.hashchange.forEach((run) => run());
    await page.settle();
    assert.match(page.notice(), UNKNOWN);

    page.held.state = later(page.held.state, { loadingJobs: [TICKED] });
    await page.signal();
    assert.equal(unsure.hidden, true);
    assert.equal(page.notice(), '');
});

test('a write another change overtook does not count, which the view says', async () => {
    const page = await opened();
    page.net.out = OUTAGES['no connection'];
    await page.tick();
    page.net.out = null;
    page.held.state = later(page.held.state, {
        loadingJobs: [load('buy', 0, 'PURCHASE', { actualScu: 3, actualPrice: 5, version: 1 })],
    });
    await page.signal();
    assert.match(page.notice(), /flight\.not\.lost/);
});

test('an edit whose start got no answer may still be applied, by this device', async () => {
    const page = await opened(undefined, {
        [REPLAN]: () => ({ status: 500 }),
    });
    await page.press('[data-flight-act="adjust"]');
    page.net.out = OUTAGES['no connection'];
    await page.press('[data-route-edit="remove"]');
    await page.settle();
    assert.match(page.notice(), UNKNOWN);

    page.net.out = null;
    page.held.state = later(page.held.state, { routeCounter: 1, undoSteps: 1 });
    await page.signal();
    assert.equal(page.notice(), '');
    assert.deepEqual(page.toasts(), []);
});

test('a start nobody confirmed stands above the route', async () => {
    const shown = job([route([stop('a', []), stop('b', [])])]);
    const page = await opened(
        null,
        {
            'GET /api/proxy/trade-routes/jobs/job': () => ({ body: shown }),
            [`POST ${FLIGHT}`]: () => {
                page.net.out = OUTAGES['no connection'];
                return page.net.out;
            },
        },
        { hash: '', work: { draft: {}, job: shown, asked: {}, source: null } },
    );
    const status = () => page.document.getElementById('route-status').textContent;
    await page.press('[data-route-action="fly"]');
    await page.settle();
    assert.match(status(), /flight\.start\.unknown/);
    assert.deepEqual(page.toasts(), []);

    page.net.out = null;
    page.held.state = flight(['a', 'b'], { id: 'new' });
    page.did.heard.online.forEach((run) => run());
    await page.settle();
    assert.doesNotMatch(status(), /flight\.start\.unknown/);
    assert.equal(page.document.getElementById('flight-bar').hidden, false);
    assert.match(page.toasts().at(-1), /^flight\.late/);
});

test('an edit without a connection is not asked for', async () => {
    const page = await opened();
    await page.press('[data-flight-act="adjust"]');
    page.window.navigator.onLine = false;
    await page.press('[data-route-edit="remove"]');
    assert.match(page.notice(), /flight\.not\.offline/);
    assert.equal(page.asked(REPLAN).length, 0);
});

test('an edit whose answer got lost counts when the flight shows it', async () => {
    const page = await opened(undefined, {
        [REPLAN]: () => {
            page.held.state = later(page.held.state, { routeCounter: 1, undoSteps: 1 });
            return { status: 504 };
        },
    });
    await page.press('[data-flight-act="adjust"]');
    await page.press('[data-route-edit="remove"]');
    await page.settle();
    assert.equal(page.notice(), '');
});

test('a dialog that got no answer says that saving is unclear', async () => {
    const page = await opened(undefined, {
        'POST /api/proxy/trade-routes/saved': () => ({ status: 500 }),
    });
    await page.press('[data-flight-act="adjust"]');
    await page.press('[data-flight-store="save"]');
    page.net.out = OUTAGES['no connection'];
    page.document.getElementById('route-save-name').value = 'Tour';
    page.document.getElementById('route-save-form').fire('submit');
    await page.settle();
    assert.match(page.document.getElementById('route-save-state').textContent, /store\.unknown/);
});
