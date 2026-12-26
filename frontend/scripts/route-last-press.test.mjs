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
const REQUEST = { ships: [{ shipTypeId: 'cutlass', count: 1, reservedScu: 0 }], maxStops: 3 };
const EXPIRED = { status: 404, body: { code: 'TRADE_ROUTE_JOB_EXPIRED', detail: 'expired' } };
const REFUSED = { status: 409, body: { detail: 'refused' } };
const UNITS = { body: [{ unit: { id: 'alpha', name: 'Alpha' }, routes: 1, limit: 100 }] };

/** How many runs each page gets, and how many presses and answers one has. */
const RUNS = 40;
const STEPS = 20;

/** Every how many answers one fails, in the runs that have failures. */
const FAILS_EVERY = 4;

/**
 * Every how many runs start with an expired job, and before every how many steps all jobs expire,
 * unless a request is open: its answer could be older than the expiry.
 */
const STARTS_EXPIRED_EVERY = 2;
const EXPIRES_EVERY = 10;

/** Makes repeatable random numbers below a limit. */
function randomFrom(seed) {
    let state = seed;
    return (limit) => {
        state = (Math.imul(state, 1_103_515_245) + 12_345) >>> 0;
        return Math.floor((state / 2 ** 32) * limit);
    };
}

/** Makes a route that is told by the terminals of its stops, or by a title of its own. */
const routeAt = (ids, title = ids.join('-')) =>
    route(
        ids.map((id) => stop(id, [])),
        { title },
    );

/** The backend whose slow answers arrive when the run says so, and whose jobs expire. */
class SlowBackend {
    constructor(quick, slow) {
        this.quick = { [`GET ${ROUTES}/unit`]: () => ({ body: [] }), ...READS, ...quick };
        this.slow = [
            [/^GET .*\/jobs\/\w+$/, (_payload, call) => this.held(call.split('/').at(-1))],
            [/\/unit\/targets$/, () => UNITS],
            ...slow,
        ];
        this.open = [];
        /** The titles of the routes of each job. */
        this.titles = {};
        this.expired = new Set();
        /** The expired jobs the page heard of. */
        this.reported = new Set();
        this.answers = new Proxy({}, { get: (_target, call) => this.answerTo(String(call)) });
    }

    /** Finds what answers a call: at once, or late with what its kind of call finds. */
    answerTo(call) {
        const kind = this.slow.find(([pattern]) => pattern.test(call));
        if (!kind) return this.quick[call];
        return (payload) => {
            const waiting = later();
            const find = () => kind[1](payload, call);
            this.open.push({ call, find, arrive: waiting.arrive });
            return waiting.answer;
        };
    }

    /** Makes a job that found some routes, with an id of its own. */
    found(...routes) {
        const id = `job${Object.keys(this.titles).length + 1}`;
        this.titles[id] = routes.map(({ title }) => title);
        return { status: 202, body: job(routes, { id, request: REQUEST }) };
    }

    /** Answers the read of a job. */
    held(id) {
        if (!this.expired.has(id)) return { body: {} };
        this.reported.add(id);
        return EXPIRED;
    }

    /** Plans the stops of an edit anew, unless the job it starts from expired. */
    replanned({ edit: { base, stops } }) {
        if (base && this.held(base.jobId) === EXPIRED) return EXPIRED;
        return this.found(routeAt(stops.map(({ terminalId }) => terminalId)));
    }

    /** Lets every job expire that was made so far. */
    expire() {
        for (const id of Object.keys(this.titles)) this.expired.add(id);
    }
}

/**
 * What a press does: `waits` opens the named dialog or page once its reads answered, `now` opens it
 * at once, `takes` opens nothing and takes a waiting press back, and `writes` leaves it alone.
 */
const action = (name) => `[data-route-action="${name}"]`;
const missionAction = (name) => `[data-mission-action="${name}"]`;
const edit = (name) => `[data-route-edit="${name}"]`;

/** The form each dialog stores a route with. */
const FORMS = {
    'route-save-modal': 'route-save-form',
    'route-share-modal': 'route-share-form',
    'route-unit-modal': 'route-unit-form',
    'mission-route-add-modal': 'mission-route-add-form',
};

/** Names the route a press means: the one of its tile, or the one of its card. */
const meantBy = (button) =>
    button.closest('[data-mission-route]')?.dataset.missionRoute ??
    button.closest('.route-card')?.querySelector('.route-card__title').textContent;

/** Opens the planner on a saved route with two routes in its result. */
const startPlanner = () => {
    const replanned = (payload) => backend.replanned(payload);
    const backend = new SlowBackend(
        { [`PUT ${ROUTES}/saved/r1/content`]: () => ({ body: { id: 'r1' } }) },
        [
            [/\/jobs\/replan$/, replanned],
            [/\/jobs\/search$/, () => backend.found(routeAt(['c', 'a']), routeAt(['c', 'b']))],
        ],
    );
    const source = { id: 'r1', kind: 'saved', name: 'Gold', note: null, stored: 'before' };
    const { body } = backend.found(routeAt(['a', 'b']), routeAt(['b', 'a']));
    return [
        backend,
        {
            templates: ['planner', 'fragments/route-form', 'fragments/route-dialogs'],
            entry: 'trade-routes-planner',
            root: 'route-planner',
            work: { draft: REQUEST, asked: REQUEST, job: body, source },
        },
    ];
};

/** The pages with the presses of their runs. A page with few presses meets their orders more often. */
const PAGES = {
    'a stored route': {
        start: () => {
            const backend = new SlowBackend({}, [
                [
                    /\/shared\/open$/,
                    () => {
                        const { status, body } = backend.found(routeAt(['a', 'b']));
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
        start: startPlanner,
        presses: [
            [action('save'), 'waits', 'route-save-modal'],
            [action('share'), 'waits', 'route-share-modal'],
            [action('unit'), 'waits', 'route-unit-modal'],
            [action('update'), 'writes'],
            [edit('pin'), 'takes'],
            [edit('replan'), 'takes'],
            [edit('undo'), 'takes'],
            ['[data-route-tab="0"]', 'takes'],
            ['[data-route-tab="1"]', 'takes'],
            ['#route-search', 'takes'],
            ['#route-code', 'now', 'route-open-modal'],
        ],
    },
    'two routes in the planner': {
        start: startPlanner,
        presses: [
            [action('save'), 'waits', 'route-save-modal'],
            [action('share'), 'waits', 'route-share-modal'],
            [edit('replan'), 'takes'],
            ['[data-route-tab="0"]', 'takes'],
            ['[data-route-tab="1"]', 'takes'],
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
                    [
                        `GET ${MISSION}/${summary.id}`,
                        () => ({ body: { summary, plan: routeAt(['a', 'b']) } }),
                    ],
                    [`PUT ${MISSION}/${summary.id}/content`, () => ({ body: { summary } })],
                ]),
            );
            const backend = new SlowBackend({ ...plans, [`GET ${MISSION}`]: () => ({ body }) }, [
                [
                    /^POST .*\/(copy|open|search)$/,
                    (_payload, call) =>
                        backend.found(routeAt(['a', 'b'], /m\d/.exec(call)?.[0] ?? 'searched')),
                ],
            ]);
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
    const story = () => log.join('\n');
    /** The press that waits, with what it opens and means, and whether it may end without that. */
    let last = null;
    const seen = { opened: 0, addresses: 0, errors: 0, asked: 0 };
    /** What a list of the page got since the last look. */
    const newIn = (/** @type {'opened' | 'addresses' | 'errors' | 'asked'} */ list) => {
        const found = did[list].slice(seen[list]);
        seen[list] = did[list].length;
        return found;
    };

    const answerOne = async (mayFail) => {
        const [{ call, find, arrive }] = backend.open.splice(random(backend.open.length), 1);
        const fails = mayFail && random(FAILS_EVERY) === 0;
        const answer = fails ? REFUSED : find();
        log.push(`${call} -> ${answer.status ?? 200}`);
        if (last && fails) last.readFailed = true;
        if (last && (fails || (last.stopsWhenExpired && answer === EXPIRED))) last.mayEnd = true;
        await arrive(answer);
        await check(null);
    };
    /** Stores the route of an open dialog and closes it. */
    const submit = async (dialog, { meant, readFailed } = {}) => {
        const form = FORMS[dialog];
        if (form) {
            newIn('asked');
            page.document.getElementById(form).fire('submit', { submitter: null });
            await settle();
            const { source } = newIn('asked').find(({ call }) => call.startsWith('POST')).payload;
            const { jobId, routeIndex } = source;
            const isAlive = readFailed || !backend.reported.has(jobId);
            assert.ok(isAlive, `${dialog} sent an expired job after\n${story()}`);
            assert.equal(backend.titles[jobId][routeIndex], meant, `${dialog} after\n${story()}`);
            newIn('errors');
        }
        page.dismiss(dialog);
    };
    const check = async (now) => {
        const shown = [...newIn('opened'), ...newIn('addresses')];
        assert.ok(shown.length <= 1, `opened ${shown} after\n${story()}`);
        if (now) assert.deepEqual(shown, [now], story());
        const errors = newIn('errors');
        assert.ok(errors.length <= 1, `said ${errors} after\n${story()}`);
        if (errors.length > 0 && last) last.mayEnd = true;
        if (shown.length === 0) return;
        const [opened] = shown;
        assert.equal(opened, now ?? last?.opens, story());
        const asked = last ?? undefined;
        if (!now) last = null;
        if (opened === did.opened.at(-1)) await submit(opened, asked);
    };
    const press = async () => {
        const [selector, kind, opens] = presses[random(presses.length)];
        const button = page.document.querySelector(selector);
        if (!button || button.disabled || button.closest('[hidden]')) return;
        pressed.add(selector);
        log.push(`${kind} ${selector}`);
        if (kind === 'waits' || kind === 'shows') {
            const meant = meantBy(button);
            if (last?.opens !== opens || last.meant !== meant) {
                last = { opens, meant, stopsWhenExpired: kind === 'shows' };
            }
        } else if (kind !== 'writes') last = null;
        await page.press(selector);
        await check(kind === 'now' ? opens : null);
    };

    if (random(STARTS_EXPIRED_EVERY) === 0) backend.expire();
    while (backend.open.length > 0) await answerOne(false);
    for (let step = 0; step < STEPS; step += 1) {
        if (backend.open.length === 0 && random(EXPIRES_EVERY) === 0) {
            backend.expire();
            log.push('every job expires');
        }
        if (backend.open.length > 0 && random(2) === 0) await answerOne(hasFailures);
        else await press();
    }
    while (backend.open.length > 0) await answerOne(false);
    assert.ok(!last || last.mayEnd, `${last?.opens} never opened after\n${story()}`);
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
