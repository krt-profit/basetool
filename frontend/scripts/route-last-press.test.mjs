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
 * Random presses on the route pages while reads answer late, in any order, or fail: only the last
 * press opens a dialog or another page, and it does so once (REQ-TRADE-112).
 */

import assert from 'node:assert/strict';
import test from 'node:test';
import { job, route, stop } from './route-harness.mjs';
import { later, openPage, READS, settle } from './route-page.mjs';

const ROUTES = '/api/proxy/trade-routes';
const MISSION = '/api/proxy/missions/m/trade-routes';
const PLAN = route([stop('a', []), stop('b', [])]);
const REQUEST = { ships: [{ shipTypeId: 'cutlass', count: 1, reservedScu: 0 }], maxStops: 3 };
const EXPIRED = { status: 404, body: { code: 'TRADE_ROUTE_JOB_EXPIRED', detail: 'expired' } };
const REFUSED = { status: 409, body: { detail: 'refused' } };
const UNITS = { body: [{ unit: { id: 'alpha', name: 'Alpha' }, routes: 1, limit: 100 }] };

/** How many runs each page gets, and how many presses and answers one has. */
const RUNS = 60;
const STEPS = 14;

/** Every how many answers one fails, in the runs that have failures. */
const FAILS_EVERY = 4;

/** Every how many reads of a job find it expired. */
const EXPIRED_EVERY = 3;

/** Makes repeatable random numbers below a limit. */
function randomFrom(seed) {
    let state = seed;
    return (limit) => {
        state = (Math.imul(state, 1_103_515_245) + 12_345) >>> 0;
        return Math.floor((state / 2 ** 32) * limit);
    };
}

/** The backend whose slow answers arrive when the run says so. */
class SlowBackend {
    constructor(quick, slow) {
        this.quick = quick;
        this.slow = slow;
        this.open = [];
        this.jobs = 0;
        this.answers = new Proxy({}, { get: (_target, call) => this.answerTo(String(call)) });
    }

    /** Finds what answers a call: at once, or late with what its kind of call finds. */
    answerTo(call) {
        const kind = this.slow.find(([pattern]) => pattern.test(call));
        if (!kind) return this.quick[call];
        return () => {
            const waiting = later();
            this.open.push({ call, find: kind[1], arrive: waiting.arrive });
            return waiting.answer;
        };
    }

    /** Makes a job that found the plan, with an id of its own. */
    found = () => {
        this.jobs += 1;
        return { status: 202, body: job([PLAN], { id: `job${this.jobs}`, request: REQUEST }) };
    };
}

/** Reads of jobs find them held or expired. */
const heldOrNot = (random) => (random(EXPIRED_EVERY) === 0 ? EXPIRED : { body: {} });

/**
 * What a press does: `waits` opens the named dialog or page once its reads answered, `now` opens it
 * at once, `takes` opens nothing and takes a waiting press back, and `writes` leaves it alone.
 */
const action = (name) => `[data-route-action="${name}"]`;
const missionAction = (name) => `[data-mission-action="${name}"]`;
const edit = (name) => `[data-route-edit="${name}"]`;

const PAGES = {
    'a stored route': {
        start: () => {
            const backend = new SlowBackend(READS, [
                [/^GET .*\/jobs\/\w+$/, heldOrNot],
                [/\/unit\/targets$/, () => UNITS],
                [
                    /\/shared\/open$/,
                    () => {
                        const { status, body } = backend.found();
                        return { status, body: { name: 'Gold', code: 'ABCDEFGH', job: body } };
                    },
                ],
            ]);
            return [
                backend,
                {
                    templates: ['stored-route', 'fragments/route-dialogs'],
                    entry: 'trade-route-page',
                    root: 'route-stored',
                    data: { code: 'ABCDEFGH' },
                },
            ];
        },
        presses: [
            [action('save'), 'waits', 'route-save-modal'],
            [action('unit'), 'waits', 'route-unit-modal'],
            [action('edit'), 'now', '/trade-routes'],
            [action('ship'), 'now', '/trade-routes#ships'],
        ],
    },
    'the planner': {
        start: () => {
            const backend = new SlowBackend(
                { ...READS, [`PUT ${ROUTES}/saved/r1/content`]: () => ({ body: { id: 'r1' } }) },
                [
                    [/^GET .*\/jobs\/\w+$/, heldOrNot],
                    [/\/unit\/targets$/, () => UNITS],
                    [/\/jobs\/replan$/, () => backend.found()],
                ],
            );
            const source = { id: 'r1', kind: 'saved', name: 'Gold', note: null, stored: 'before' };
            const { body } = backend.found();
            return [
                backend,
                {
                    templates: ['planner', 'fragments/route-form', 'fragments/route-dialogs'],
                    entry: 'trade-routes-planner',
                    root: 'route-planner',
                    work: { draft: REQUEST, asked: REQUEST, job: body, source },
                },
            ];
        },
        presses: [
            [action('save'), 'waits', 'route-save-modal'],
            [action('share'), 'waits', 'route-share-modal'],
            [action('unit'), 'waits', 'route-unit-modal'],
            [action('update'), 'writes'],
            [edit('pin'), 'takes'],
            [edit('replan'), 'takes'],
            [edit('undo'), 'takes'],
            ['#route-code', 'now', 'route-open-modal'],
        ],
    },
    'the tab of a mission': {
        start: () => {
            const routes = ['m1', 'm2'].map((id) => ({
                id,
                name: id,
                contentVersion: 1,
                fleetSelected: true,
                ships: [{ unitId: 'alpha', unitName: 'alpha', reservedScu: 0, changes: [] }],
            }));
            const units = [{ id: 'alpha', name: 'alpha', shipTypeId: 'hull' }];
            const body = { routesVersion: 1, limit: 10, manageable: true, units, routes };
            const plans = Object.fromEntries(
                routes.flatMap((summary) => [
                    [`GET ${MISSION}/${summary.id}`, () => ({ body: { summary, plan: PLAN } })],
                    [`PUT ${MISSION}/${summary.id}/content`, () => ({ body: { summary } })],
                ]),
            );
            const backend = new SlowBackend(
                { ...READS, ...plans, [`GET ${MISSION}`]: () => ({ body }) },
                [
                    [/^GET .*\/jobs\/\w+$/, heldOrNot],
                    [/\/unit\/targets$/, () => UNITS],
                    [/^POST .*\/(copy|open|search)$/, () => backend.found()],
                ],
            );
            return [
                backend,
                {
                    templates: [
                        'fragments/mission-routes',
                        'fragments/route-dialogs',
                        'fragments/rating-dialog',
                    ],
                    entry: 'mission-routes',
                    root: 'mission-routes-tab',
                    around: '<span id="mission-routes-count"></span>',
                    data: { missionId: 'm', liveSyncTopic: 'own' },
                    agrees: false,
                },
            ];
        },
        presses: [
            [missionAction('save'), 'waits', 'route-save-modal'],
            [missionAction('share'), 'waits', 'route-share-modal'],
            [missionAction('unit'), 'waits', 'route-unit-modal'],
            [missionAction('edit'), 'waits', '/trade-routes'],
            [missionAction('rename'), 'now', 'route-rename-modal'],
            [missionAction('remove'), 'takes'],
            [missionAction('optimise'), 'takes'],
            ['[data-mission-tab="today"]', 'writes'],
            [`.mission-route__plan ${action('adopt')}`, 'writes'],
            [`#mission-routes-result ${action('adopt')}`, 'shows', 'mission-route-add-modal'],
            ['#mission-routes-search', 'takes'],
            ['[data-mission-route="m1"] [data-mission-open]', 'takes'],
            ['[data-mission-route="m2"] [data-mission-open]', 'takes'],
        ],
    },
};

/** Runs one random sequence on a page and tells what happened when a rule is broken. */
async function run({ start, presses }, pressed, seed, hasFailures) {
    const random = randomFrom(seed);
    const [backend, options] = start();
    const page = await openPage({ ...options, answers: backend.answers });
    const { did } = page;
    const log = [];
    /** The press that waits, with what it opens, and whether it may end without that. */
    let last = null;
    const seen = { opened: 0, addresses: 0, errors: 0 };
    /** What a list of the page got since the last look. */
    const newIn = (/** @type {'opened' | 'addresses' | 'errors'} */ list) => {
        const found = did[list].slice(seen[list]);
        seen[list] = did[list].length;
        return found;
    };

    const answerOne = async (mayFail) => {
        const [{ call, find, arrive }] = backend.open.splice(random(backend.open.length), 1);
        const fails = mayFail && random(FAILS_EVERY) === 0;
        const answer = fails ? REFUSED : find(random);
        log.push(`${call} -> ${answer.status ?? 200}`);
        if (last && (fails || (last.stopsWhenExpired && answer === EXPIRED))) last.mayEnd = true;
        await arrive(answer);
    };
    const check = (now) => {
        const expected = now ?? last?.opens;
        const shown = [...newIn('opened'), ...newIn('addresses')];
        const story = log.join('\n');
        assert.ok(shown.length <= 1, `opened ${shown} after\n${story}`);
        if (now) assert.deepEqual(shown, [now], story);
        if (shown.length === 1) {
            assert.equal(shown[0], expected, story);
            if (!now) last = null;
            if (shown[0] === did.opened.at(-1)) page.dismiss(shown[0]);
        }
        const errors = newIn('errors');
        assert.ok(errors.length <= 1, `said ${errors} after\n${story}`);
    };
    const press = async () => {
        const [selector, kind, opens] = presses[random(presses.length)];
        const button = page.document.querySelector(selector);
        if (!button || button.disabled || button.closest('[hidden]')) return;
        pressed.add(selector);
        log.push(`${kind} ${selector}`);
        const isAgain = last?.opens === opens;
        if (kind === 'waits' || kind === 'shows') {
            if (!isAgain) last = { opens, stopsWhenExpired: kind === 'shows' };
        } else if (kind !== 'writes') last = null;
        await page.press(selector);
        check(kind === 'now' ? opens : null);
    };

    while (backend.open.length > 0) await answerOne(false);
    for (let step = 0; step < STEPS; step += 1) {
        if (backend.open.length > 0 && random(2) === 0) {
            await answerOne(hasFailures);
            check(null);
        } else await press();
    }
    while (backend.open.length > 0) {
        await answerOne(false);
        check(null);
    }
    await settle();
    assert.ok(!last || last.mayEnd, `${last?.opens} never opened after\n${log.join('\n')}`);
}

for (const [name, page] of Object.entries(PAGES)) {
    for (const hasFailures of [false, true]) {
        test(`${name}: random presses, ${hasFailures ? 'some' : 'no'} failing answers`, async () => {
            const pressed = new Set();
            for (let seed = 1; seed <= RUNS; seed += 1) {
                await run(page, pressed, seed, hasFailures);
            }
            const missed = page.presses
                .map(([selector]) => selector)
                .filter((it) => !pressed.has(it));
            assert.deepEqual(missed, []);
        });
    }
}
