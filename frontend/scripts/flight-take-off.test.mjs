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
/** Tests that "Losfliegen" can be pressed again on every page once no flight shows (REQ-TRADE-135). */

import assert from 'node:assert/strict';
import test from 'node:test';
import { flight } from './flight-harness.mjs';
import { elapse, FLIGHT, openFlight } from './flight-page.mjs';
import { ONE, PLAN, summary, tab, unit } from './mission-page.mjs';
import { job, route, stop } from './route-harness.mjs';
import { openPage, READS, settle } from './route-page.mjs';

const START = `POST ${FLIGHT}`;
const READ = `GET ${FLIGHT}`;
const ROUTES = '/api/proxy/trade-routes';

/** How long the page waits for an answer, in milliseconds. */
const ANSWER_WITHIN = 10_000;

/** How long a change to another page may take, in milliseconds. */
const LEAVES_WITHIN = 10_000;

const shown = job([route([stop('a', []), stop('b', [])])]);
const HELD = { [`GET ${ROUTES}/jobs/job`]: () => ({ body: shown }) };
const SHARED = {
    status: 202,
    body: { name: 'Gold', code: 'ABCDEFGH', sharedAt: '2026-01-01T10:00:00Z', job: shown },
};
const BUTTON = '[data-route-action="fly"]';

/** Each way to a flight of the member's own: its page, its button and whether the flight shows on it. */
const WAYS = {
    planner: {
        open: (answers) =>
            openFlight(
                null,
                { ...HELD, ...answers },
                { hash: '', work: { draft: {}, job: shown, asked: {}, source: null } },
            ),
        button: BUTTON,
        showsHere: true,
    },
    'stored route': {
        open: (answers) =>
            openPage({
                templates: ['stored-route', 'fragments/route-dialogs'],
                entry: 'trade-route-page',
                root: 'route-stored',
                data: { code: 'ABCDEFGH' },
                answers: {
                    ...READS,
                    ...HELD,
                    [`POST ${ROUTES}/shared/open`]: () => SHARED,
                    ...answers,
                },
            }),
        button: BUTTON,
    },
    'mission route': {
        open: async (answers) => {
            const { page } = await tab({
                state: {
                    units: [unit('alpha'), unit('beta', { aboard: true })],
                    manageable: false,
                    routes: [{ ...summary(3), flies: false, flown: false }],
                },
                answers: { [`POST ${ONE}/copy`]: () => ({ body: job([PLAN]) }), ...answers },
            });
            await page.press('[data-mission-open]');
            return page;
        },
        button: '[data-panel-actions] [data-mission-flight="copy"]',
    },
};

/** Opens a page whose member flies `held.state`, where a start is answered by `held.start`. */
async function opened({ open, button, showsHere = false }) {
    const held = { ...WORKS };
    const land = (request) => {
        const { startId, jobId, routeIndex } = request;
        held.state = flight(['a', 'b'], {
            id: startId,
            startId,
            startedFrom: { jobId, routeIndex },
        });
        return { status: 201, body: held.state };
    };
    const page = await open({
        [READ]: () => held.read ?? (held.state ? { body: held.state } : { status: 204 }),
        [START]: (request) => held.start ?? land(request),
    });
    const { did } = page;
    return {
        page,
        held,
        fly: () => page.press(button),
        starts: () => page.asked(START).length,
        /** Counts how often the flight came up. */
        shows: () =>
            showsHere
                ? did.opened.filter((id) => id === 'flight-layer').length
                : did.addresses.filter((address) => address === '/trade-routes#flight').length,
        /** Puts the flight away, or lets the time for the change to its page pass. */
        stay: async () => {
            if (showsHere) page.dismiss('flight-layer');
            await elapse(page, LEAVES_WITHIN);
        },
    };
}

/** A server that reads and starts again, while the member flies nothing. */
const WORKS = { state: null, start: null, read: null };

/** What keeps a flight from showing at the first press. */
const ENDS = {
    'a start refused with 409': {
        start: { status: 409, body: { code: 'TRADE_ROUTE_FLIGHT_RUNNING' } },
    },
    'a start refused with 422': { start: { status: 422, body: { code: 'INVALID' } } },
    'a lost answer and no flight': { start: { status: 504 } },
    'a lost connection and no flight': { start: { status: 0 } },
    'an answer that never comes': { start: new Promise(() => {}), waits: true },
    'a flight nobody can read': { read: { status: 502 }, sends: false },
    'a "no" to the question': {
        state: flight(['a', 'b'], { id: 'old' }),
        agrees: false,
        sends: false,
    },
};

for (const [way, setting] of Object.entries(WAYS)) {
    for (const [end, { waits, agrees = true, sends = true, ...first }] of Object.entries(ENDS)) {
        test(`${way}: "Losfliegen" works again after ${end}`, async () => {
            const { page, held, fly, starts, shows } = await opened(setting);
            Object.assign(held, first);
            page.say(agrees);
            await fly();
            if (waits) await elapse(page, ANSWER_WITHIN);
            assert.deepEqual([starts(), shows()], [sends ? 1 : 0, 0]);

            Object.assign(held, WORKS);
            page.say(true);
            await fly();
            assert.deepEqual([starts(), shows()], [sends ? 2 : 1, 1]);
        });
    }

    test(`${way}: "Losfliegen" works again on a page that still stands after its flight showed or should have`, async () => {
        const { held, fly, starts, shows, stay } = await opened(setting);
        await fly();
        assert.deepEqual([starts(), shows()], [1, 1]);
        held.state = null;
        await stay();
        await fly();
        assert.deepEqual([starts(), shows()], [2, 2]);
    });

    if (!setting.showsHere) {
        test(`${way}: a press while the page of the flight loads sends and asks nothing`, async () => {
            const { page, fly, starts, shows } = await opened(setting);
            await fly();
            assert.deepEqual([starts(), shows()], [1, 1]);
            const before = page.did.asked.length;
            await fly();
            assert.equal(page.did.asked.length, before);
            assert.deepEqual(page.did.questions, []);
            assert.equal(shows(), 1);
        });
    }

    test(`${way}: a second press while the flight starts sends and asks nothing`, async () => {
        const { page, held, fly, starts, shows } = await opened(setting);
        const answer = Promise.withResolvers();
        held.start = answer.promise;
        await fly();
        await fly();
        held.state = flight(['a', 'b'], { id: 'new' });
        answer.resolve({ status: 201, body: held.state });
        await settle();
        assert.deepEqual([starts(), shows()], [1, 1]);
        assert.deepEqual(page.did.questions, []);
    });
}

test('planner: "Losfliegen" works again when the flight that started cannot be read', async () => {
    const { page, held, fly, starts, shows } = await opened(WAYS.planner);
    const landed = Promise.withResolvers();
    held.start = landed.promise;
    await fly();
    held.read = { status: 502 };
    landed.resolve({ status: 201, body: flight(['a', 'b'], { id: 'new' }) });
    await settle();
    assert.deepEqual([starts(), shows()], [1, 0]);

    Object.assign(held, WORKS);
    await fly();
    assert.deepEqual([starts(), shows()], [2, 1]);
});
