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
import { FLIGHT, openFlight, stopClock } from './flight-page.mjs';
import { job, route, stop } from './route-harness.mjs';

const TICK = `PUT ${FLIGHT}/flight-1/loading-jobs/buy`;
const TICKED = load('buy', 0, 'PURCHASE', { actualScu: 10, actualPrice: 5, version: 1 });
const REPLAN = 'POST /api/proxy/trade-routes/jobs/replan';
const OPTIMISE = 'POST /api/proxy/trade-routes/jobs/optimise';
const UNKNOWN = /flight\.not\.unknown/;

/** A mark on the purchase of these tests. */
const MARK = { terminalId: 'a', commodityId: 'gold', side: 'PURCHASE', remainingScu: 3 };

/** After how long the page asks for a job itself, in milliseconds. */
const ASK_AFTER = 2_000;

/** What stands in for the answer of a server nobody reaches. */
const OUTAGES = {
    'no connection': { status: 0 },
    'the maintenance answer of the edge': {
        status: 503,
        headers: { 'X-Basetool-Maintenance': '1' },
    },
    'a gateway without its server': { status: 502 },
};

/** The flight once the edit of these tests took its second stop off. */
const shortened = (state, extra = {}) =>
    later(state, { route: flight(['a', 'c']).route, routeCounter: 1, undoSteps: 1, ...extra });

/** Opens a flight whose server a test takes away. */
async function opened(state = flight(['a', 'b', 'c']), answers = {}, page = {}) {
    const net = { out: null };
    const online = (answer) => (payload) => net.out ?? answer(payload);
    const all = {
        [`GET ${FLIGHT}`]: () => (shown.held.state ? { body: shown.held.state } : { status: 204 }),
        [TICK]: () => ({ status: 500 }),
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

/** What the banner about an edit that met a changed flight says. */
const conflict = (page) => page.view().querySelector('[data-flight-conflict]').textContent;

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
    page.held.state = shortened(page.held.state);
    await page.signal();
    assert.equal(page.notice(), '');
    assert.match(page.toasts().at(-1), /^flight\.late/);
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
    const { startId } = page.asked(`POST ${FLIGHT}`)[0].payload;
    page.held.state = flight(['a', 'b'], { id: 'new', startId });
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
            page.held.state = shortened(page.held.state);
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

/** Takes the second stop off while nobody answers. */
async function lostEdit(page, out = OUTAGES['a gateway without its server']) {
    await page.press('[data-flight-act="adjust"]');
    page.net.out = out;
    await page.press('[data-route-edit="remove"]');
    await page.settle();
    page.net.out = null;
}

/** Closes the layer and opens it again. */
async function reopen(page) {
    page.document.getElementById('flight-layer').fire('close');
    page.did.heard.hashchange.forEach((run) => run());
    await page.settle();
}

/** What the bar says about a write. */
const barSays = (page) => {
    const slot = page.document.querySelector('[data-flight-bar="unsure"]');
    return slot.hidden ? '' : slot.textContent;
};

test('"Erneut ausführen" without a connection keeps the edit', async () => {
    const page = await opened(undefined, {
        [REPLAN]: () => ({ status: 409, body: { code: 'TRADE_ROUTE_FLIGHT_CHANGED' } }),
    });
    await page.press('[data-flight-act="adjust"]');
    await page.press('[data-route-edit="remove"]');
    await page.settle();
    const again = () => page.view().querySelector('[data-flight-act="again"]');
    assert.ok(again() !== null);

    page.window.navigator.onLine = false;
    await page.press('[data-flight-act="again"]');
    assert.ok(again() !== null, 'the edit stays');
    assert.match(page.notice(), /flight\.not\.offline/);
    assert.equal(page.asked(REPLAN).length, 1);
});

test('after a lost edit the change of another device is its own, and the edit does not count', async () => {
    const page = await opened(undefined, { [REPLAN]: () => ({ status: 500 }) });
    await lostEdit(page);
    assert.match(page.notice(), UNKNOWN);

    page.held.state = later(page.held.state, {
        route: flight(['a', 'b', 'x', 'c']).route,
        routeCounter: 1,
        undoSteps: 1,
    });
    await page.signal();
    assert.match(page.notice(), /flight\.not\.lost/);
    assert.match(page.toasts().at(-1), /^flight\.foreign/);
});

test('a mark of another device is no lost edit of this one', async () => {
    const state = flight(['a', 'b', 'c'], { pricesChanged: true });
    const page = await opened(state, { [REPLAN]: () => ({ status: 500 }) });
    page.net.out = OUTAGES['no connection'];
    await page.press('[data-route-edit="check"]');
    page.net.out = null;
    const marks = [{ terminalId: 'c', commodityId: 'gold', side: 'SALE', remainingScu: 0 }];
    page.held.state = later(state, { route: { ...state.route, marks }, routeCounter: 1 });
    await page.signal();
    assert.match(page.notice(), /flight\.not\.lost/);
});

test('a lost edit stands in the bar and in a view that opens again, and may still arrive', async () => {
    const page = await opened(undefined, { [REPLAN]: () => ({ status: 500 }) });
    await lostEdit(page);
    assert.match(barSays(page), UNKNOWN);
    await reopen(page);
    assert.match(page.notice(), UNKNOWN);

    page.held.state = shortened(page.held.state);
    await page.signal();
    assert.deepEqual([page.notice(), barSays(page)], ['', '']);
    assert.match(page.toasts().at(-1), /^flight\.late/);
});

test('what does not count stands in the bar and in a view that opens again', async () => {
    const page = await opened(undefined, { [REPLAN]: () => ({ status: 500 }) });
    await lostEdit(page);
    page.document.getElementById('flight-layer').fire('close');
    page.held.state = shortened(page.held.state, { route: flight(['a', 'x']).route });
    await page.signal();
    assert.match(barSays(page), /flight\.not\.lost/);
    page.did.heard.hashchange.forEach((run) => run());
    await page.settle();
    assert.match(page.notice(), /flight\.not\.lost/);
    await page.press('[data-flight-act="noted"]');
    assert.deepEqual([page.notice(), barSays(page)], ['', '']);
});

test('an edit whose job is gone is over, not unclear', async () => {
    const jobs = 'GET /api/proxy/trade-routes/jobs/job';
    const page = await opened(undefined, {
        [REPLAN]: () => ({ status: 202, body: job([], { status: 'RUNNING' }) }),
        [jobs]: () => ({ status: 404 }),
    });
    await page.press('[data-flight-act="adjust"]');
    await page.press('[data-route-edit="remove"]');
    await page.elapse(ASK_AFTER);
    assert.match(page.notice(), /status\.ABORTED/);
    assert.equal(barSays(page), '');
});

test('an edit whose job is gone counts when the flight shows it', async () => {
    const page = await opened(undefined, {
        [REPLAN]: () => ({ status: 202, body: job([], { status: 'RUNNING' }) }),
        'GET /api/proxy/trade-routes/jobs/job': () => ({ status: 404 }),
    });
    await page.press('[data-flight-act="adjust"]');
    await page.press('[data-route-edit="remove"]');
    page.held.state = shortened(page.held.state);
    await page.elapse(ASK_AFTER);
    assert.equal(page.notice(), '');
});

test('a write that did not arrive within a minute is given up, and the page says so', async (context) => {
    const timeIsUp = stopClock(context);
    const page = await opened(undefined, {
        [`POST ${FLIGHT}/flight-1/position`]: () => {
            page.held.state = later(page.held.state, { step: 1 }, 2);
            return { body: page.held.state };
        },
    });
    page.net.out = OUTAGES['a gateway without its server'];
    await page.tick();
    page.net.out = null;
    await page.press('[data-flight-act="on"]');
    assert.match(page.notice(), UNKNOWN, 'another write that counts leaves it open');
    assert.match(barSays(page), UNKNOWN);

    await timeIsUp(page);
    assert.match(page.notice(), /flight\.not\.missed/);
    assert.match(barSays(page), /flight\.not\.missed/);

    const { loadingJobs } = page.held.state;
    page.held.state = later(page.held.state, { loadingJobs: [TICKED, loadingJobs[1]] }, 3);
    await page.signal();
    assert.equal(page.notice(), '');
    assert.match(page.toasts().at(-1), /^flight\.late/);
});

const ENTRIES = '/api/proxy/trade-routes/flight-history';
const ABANDON = `POST ${FLIGHT}/flight-1/abandon`;

/** Opens a flight whose "Flug abbrechen" fails, with what the backend holds once it was asked. */
async function abandoned(after = (state) => state) {
    const state = flight(['a', 'b', 'c']);
    const line = {
        id: 'own',
        endedAt: '2026-01-01T12:00:00Z',
        title: 'Flug own',
        outcome: 'ABANDONED',
    };
    const page = await openFlight(state, {
        [ABANDON]: () => {
            page.held.state = after(state);
            return { status: 504 };
        },
        [TICK]: () => ({ status: 504 }),
        [`GET ${ENTRIES}`]: () => ({ body: [line] }),
        [`GET ${ENTRIES}/own`]: () => ({ body: { line } }),
    });
    await page.press('[data-flight-act="abandon"]');
    return page;
}

/** Another flight of the member. */
const another = (state) => later(state, { id: 'flight-2' }, 2);

test('a lost end counts although another flight runs already', async () => {
    const atOnce = await abandoned(another);
    assert.match(atOnce.text(), /Flug own/);

    const page = await abandoned();
    assert.match(page.notice(), UNKNOWN);
    page.held.state = another(page.held.state);
    await page.signal();
    assert.match(page.text(), /Flug own/);
    assert.match(page.did.successes.at(-1), /^flight\.over/);
});

test('an end that arrives late says nothing about a tick that was open', async () => {
    const page = await abandoned();
    const box = page.view().querySelector('[data-flight-tick="buy"]');
    box.checked = true;
    box.fire('change');
    await page.settle();
    page.held.state = null;
    await page.signal();
    assert.match(page.text(), /Flug own/);
    assert.deepEqual(page.did.errors, []);
});

test('an edit without an answer that met a changed flight can run again', async () => {
    const page = await opened(undefined, {
        [REPLAN]: () => {
            page.held.state = shortened(page.held.state, { route: flight(['a', 'x', 'c']).route });
            return { status: 504 };
        },
    });
    await page.press('[data-flight-act="adjust"]');
    await page.press('[data-route-edit="remove"]');
    await page.settle();
    assert.ok(page.view().querySelector('[data-flight-act="again"]') !== null);
    assert.match(conflict(page), /flight\.conflict\.lost/);
    assert.doesNotMatch(conflict(page), /flight\.conflict\.edit/);
    assert.equal(barSays(page), '');
});

test('a lost edit that met a changed flight is told as unclear once the view is closed', async () => {
    const page = await opened(undefined, {
        [REPLAN]: () => {
            page.document.getElementById('flight-layer').fire('close');
            page.held.state = shortened(page.held.state, { route: flight(['a', 'x', 'c']).route });
            return { status: 504 };
        },
    });
    await page.press('[data-flight-act="adjust"]');
    await page.press('[data-route-edit="remove"]');
    await page.settle();
    assert.match(page.toasts().at(-1), /^flight\.conflict\.lost/);
});

test('a question about the end is without effect once the flight ended', async () => {
    const page = await abandoned();
    const answer = Promise.withResolvers();
    page.say(answer.promise);
    await page.press('[data-flight-act="abandon"]');
    page.held.state = null;
    await page.signal();
    answer.resolve(true);
    await page.settle();
    assert.equal(page.asked(ABANDON).length, 1);
    assert.match(page.text(), /Flug own/);
});
test('a write to a flight that ended elsewhere is not lost without a word', async () => {
    const page = await opened();
    page.net.out = OUTAGES['no connection'];
    await page.tick();
    page.net.out = null;
    page.held.state = null;
    await page.signal();
    assert.match(page.toasts().at(-1), /^flight\.not\.ended/);
});

/** What the server answers about the edit of these tests once it applied it, before nobody answers. */
const EDIT_ENDS = {
    'its job is done': { status: 200, body: job([flight(['a', 'c']).route]) },
    'its job is gone': { status: 404 },
};

for (const [name, end] of Object.entries(EDIT_ENDS)) {
    test(`an edit that counts stays the member's own when the read after it fails: ${name}`, async () => {
        const page = await opened(undefined, {
            [REPLAN]: () => ({ status: 202, body: job([], { status: 'RUNNING' }) }),
            'GET /api/proxy/trade-routes/jobs/job': () => {
                page.held.state = shortened(page.held.state);
                page.net.out = OUTAGES['a gateway without its server'];
                return end;
            },
        });
        await page.press('[data-flight-act="adjust"]');
        await page.press('[data-route-edit="remove"]');
        await page.elapse(ASK_AFTER);
        assert.match(page.notice(), UNKNOWN);

        page.net.out = null;
        await page.signal();
        assert.equal(page.notice(), '');
        assert.equal(page.toasts().length, 1);
        assert.match(page.toasts()[0], /^flight\.late/);
    });
}

test('an edit the server applied counts although another device changed the route before it was read', async () => {
    const page = await opened(undefined, {
        [REPLAN]: () => {
            page.net.out = OUTAGES['a gateway without its server'];
            return EDIT_ENDS['its job is done'];
        },
    });
    await page.press('[data-flight-act="adjust"]');
    await page.press('[data-route-edit="remove"]');
    page.net.out = null;
    page.held.state = shortened(page.held.state, { route: flight(['a', 'x']).route });
    await page.signal();
    assert.equal(page.notice(), '');
    assert.match(page.toasts().at(-1), /^flight\.late/);
});

test('a lost edit that others may have made says once that the route changed', async () => {
    for (const presses of [1, 2]) {
        const page = await opened(undefined, {
            [OPTIMISE]: () => {
                if (page.asked(OPTIMISE).length === presses) {
                    page.held.state = later(page.held.state, { routeCounter: 1 });
                }
                return { status: 504 };
            },
        });
        await page.press('[data-flight-act="adjust"]');
        for (let press = 0; press < presses; press += 1) {
            await page.press('[data-route-edit="optimise"]');
            await page.settle();
        }
        assert.equal(page.toasts().length, 1);
        assert.match(page.toasts()[0], /^flight\.vague\.route/);
    }
});

test('a changed route told for one lost edit is not told again for the next one', async () => {
    const page = await opened(undefined, {
        [OPTIMISE]: () =>
            page.asked(OPTIMISE).length === 1
                ? { status: 504 }
                : { status: 202, body: job([], { status: 'RUNNING' }) },
        'GET /api/proxy/trade-routes/jobs/job': () => ({ status: 404 }),
    });
    await page.press('[data-flight-act="adjust"]');
    for (let press = 0; press < 2; press += 1) {
        await page.press('[data-route-edit="optimise"]');
        await page.settle();
    }
    page.held.state = later(page.held.state, { routeCounter: 1 });
    await page.signal();
    assert.match(page.toasts().join(), /^flight\.vague\.route[^,]*$/);
    await page.elapse(ASK_AFTER);
    assert.equal(page.toasts().length, 1);
});

test('an edit that showed before its job got lost says so only on its own flight', async () => {
    for (const isOver of [false, true]) {
        const page = await opened(undefined, {
            [OPTIMISE]: () => ({ status: 202, body: job([], { status: 'RUNNING' }) }),
            'GET /api/proxy/trade-routes/jobs/job': () => ({ status: 404 }),
        });
        await page.press('[data-flight-act="adjust"]');
        await page.press('[data-route-edit="optimise"]');
        page.held.state = later(page.held.state, { routeCounter: 1 });
        await page.signal();
        assert.deepEqual(page.toasts(), []);

        if (isOver) page.held.state = another(page.held.state);
        await page.elapse(ASK_AFTER);
        const said = page.toasts().filter((text) => text.startsWith('flight.vague.route'));
        assert.equal(said.length, isOver ? 0 : 1);
    }
});

test('an edit whose job is gone and that never counted is over at the next read', async () => {
    const page = await opened(undefined, {
        [REPLAN]: () => ({ status: 202, body: job([], { status: 'RUNNING' }) }),
        'GET /api/proxy/trade-routes/jobs/job': () => {
            page.net.out = OUTAGES['a gateway without its server'];
            return { status: 404 };
        },
    });
    await page.press('[data-flight-act="adjust"]');
    await page.press('[data-route-edit="remove"]');
    await page.elapse(ASK_AFTER);
    page.net.out = null;
    await page.signal();
    assert.match(page.notice(), /flight\.not\.lost/);
});

test('an edit that counts takes the word about an earlier write away', async () => {
    const page = await opened(undefined, {
        [REPLAN]: () => {
            page.held.state = shortened(page.held.state);
            return EDIT_ENDS['its job is done'];
        },
    });
    page.net.out = OUTAGES['no connection'];
    await page.tick();
    page.net.out = null;
    page.held.state = later(page.held.state, {
        loadingJobs: [load('buy', 0, 'PURCHASE', { actualScu: 3, actualPrice: 5, version: 1 })],
    });
    await page.signal();
    assert.match(barSays(page), /flight\.not\.lost/);

    await page.press('[data-flight-act="adjust"]');
    await page.press('[data-route-edit="remove"]');
    await page.settle();
    assert.deepEqual([page.notice(), barSays(page)], ['', '']);
});

test('a flight of another device says nothing about a write to the one before it', async () => {
    const page = await opened();
    page.net.out = OUTAGES['no connection'];
    await page.tick();
    page.net.out = null;
    page.held.state = another(page.held.state);
    await page.signal();
    assert.deepEqual([page.notice(), barSays(page)], ['', '']);
    assert.match(page.toasts().at(-1), /^flight\.not\.ended/);
});

test('the new plan of an edit does not show on a flight that started since', async () => {
    const change = { keptPlan: false, before: { profit: 1000 }, lines: [] };
    const page = await opened(undefined, {
        [REPLAN]: () => {
            page.held.state = another(page.held.state);
            return { status: 200, body: job([{ ...flight(['a', 'c']).route, change }]) };
        },
    });
    await page.press('[data-flight-act="adjust"]');
    await page.press('[data-route-edit="remove"]');
    await page.settle();
    assert.ok(page.view().querySelector('[data-flight-card]') === null);
});

/** What a write to the flight of these tests that does not count leaves in the view. */
const LEFT_BEHIND = {
    'the reason of a tick': async (page) => {
        await page.tick();
        assert.match(page.notice(), /flight\.not\.changed/);
    },
    'the banner of an edit': async (page) => {
        await page.press('[data-flight-act="adjust"]');
        await page.press('[data-route-edit="remove"]');
        await page.settle();
        assert.ok(page.view().querySelector('[data-flight-conflict]') !== null);
    },
};

for (const [name, leave] of Object.entries(LEFT_BEHIND)) {
    test(`the next flight in the open view shows nothing of the one before: ${name}`, async () => {
        const page = await opened(undefined, {
            [TICK]: () => ({ status: 409 }),
            [REPLAN]: () => {
                page.held.state = later(page.held.state, { routeCounter: 1 });
                return { status: 409 };
            },
        });
        await leave(page);
        page.held.state = another(page.held.state);
        await page.signal();
        assert.equal(page.notice(), '');
        assert.ok(page.view().querySelector('[data-flight-conflict]') === null);
    });
}

test('an edit refused as its flight is over is no matter of the next flight', async () => {
    const page = await opened(undefined, {
        [REPLAN]: () => {
            page.held.state = another(page.held.state);
            return { status: 409 };
        },
    });
    await page.press('[data-flight-act="adjust"]');
    await page.press('[data-route-edit="remove"]');
    await page.settle();
    assert.equal(page.notice(), '');
    assert.ok(page.view().querySelector('[data-flight-conflict]') === null);
    assert.match(page.toasts().at(-1), /^flight\.not\.ended/);
});

test('a lost tick and an edit whose flight ended meanwhile are told once', async () => {
    const page = await opened(undefined, {
        [REPLAN]: () => {
            page.held.state = null;
            return { status: 409 };
        },
    });
    page.net.out = OUTAGES['no connection'];
    await page.tick();
    page.net.out = null;
    await page.press('[data-flight-act="adjust"]');
    await page.press('[data-route-edit="remove"]');
    await page.settle();
    const ends = page.toasts().filter((text) => text.startsWith('flight.not.ended'));
    assert.equal(ends.length, 1);
});

test('a lost tick the flight does not show is not said to be unsaved', async () => {
    const page = await opened(undefined, {
        [TICK]: () => {
            page.held.state = later(page.held.state, {
                loadingJobs: [
                    load('buy', 0, 'PURCHASE', { actualScu: 3, actualPrice: 5, version: 2 }),
                ],
            });
            return OUTAGES['a gateway without its server'];
        },
    });
    await page.tick();
    assert.match(page.notice(), /flight\.not\.lost/);
});

test('marks whose answer got lost can be set again on a route that changed since', async () => {
    const page = await opened(
        flight(['a', 'b'], {
            route: { ...flight(['a', 'b']).route, marks: [MARK] },
        }),
        {
            [`PUT ${FLIGHT}/flight-1/marks`]: () => {
                page.held.state = later(page.held.state, { routeCounter: 2 });
                return OUTAGES['a gateway without its server'];
            },
        },
    );
    await page.press('[data-route-edit="unmark"]');
    await page.settle();
    assert.match(conflict(page), /flight\.conflict\.lost/);
});

test('the next flight in the open view shows the loading jobs of all its ships', async () => {
    const ships = [{ shipTypeId: 'cutlass' }, { shipTypeId: 'cutlass' }];
    const page = await opened(flight(['a', 'b'], { ships }));
    const choice = page.view().querySelector('[data-flight-ship]');
    choice.value = '1';
    choice.fire('change');
    assert.ok(page.view().querySelector('[data-flight-tick="buy"]') === null);

    page.held.state = { ...flight(['a', 'b']), id: 'flight-2' };
    await page.signal();
    assert.ok(page.view().querySelector('[data-flight-tick="buy"]') !== null);
});

test('the own flight closes with a word when the server no longer has it or shows it', async () => {
    for (const [status, errors, successes] of [
        [403, /^flight\.not\.hidden/, /^$/],
        [404, /^$/, /^flight\.over/],
    ]) {
        const net = { isThere: true };
        const running = flight(['a', 'b']);
        const page = await openFlight(running, {
            [`GET ${FLIGHT}`]: () => (net.isThere ? { body: running } : { status }),
        });
        net.isThere = false;
        await page.signal();
        assert.deepEqual(page.did.closed, ['flight-layer']);
        assert.match(page.did.errors.join(), errors);
        assert.match(page.did.successes.join(), successes);
    }
});
