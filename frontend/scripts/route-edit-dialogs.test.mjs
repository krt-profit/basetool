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
 * Tests of the dialogs that edit or rate the shown route: each works with the route and the terminal
 * it was opened for, whatever answers arrive meanwhile (REQ-TRADE-059, REQ-TRADE-112).
 */

import assert from 'node:assert/strict';
import test from 'node:test';
import { job, route, stop, trade } from './route-harness.mjs';
import { openPage, settle } from './route-page.mjs';
import { EXPIRED, randomFrom, REQUEST, SlowBackend } from './slow-backend.mjs';

const REPORT = 'POST /api/proxy/trade-routes/ratings';
const CHANGED = 'route.changed<{0}|{1}>';
const MARK = 'route-mark-modal';
const OTHER_WAY = 'route-other-way-modal';
const STOP = 'route-stop-modal';

const edit = (name, more = '') => `[data-route-edit="${name}"]${more}`;
const onStop = (index) => `[data-stop="${index}"]`;
const PURCHASE = '[data-side="PURCHASE"]';
const SALE = '[data-side="SALE"]';

/** The routes and terminals a random run starts with, adds and searches. */
const FIRST = ['a', 'b', 'c'];
const SEARCHED = [
    ['c', 'b', 'a'],
    ['b', 'c'],
];
const NEW_STOP = 'd';

/** A route that can be marked and is marked at each of its stops. */
const markedAt = (ids) =>
    route(
        ids.map((id) => stop(id, [trade('PURCHASE')])),
        {
            title: ids.join('-'),
            lots: ids.slice(1).map((_id, index) => ({
                commodityId: 'gold',
                buyStop: 0,
                sellStop: index + 1,
            })),
            marks: ids.flatMap((terminalId) => [
                { terminalId, commodityId: 'spice', side: 'PURCHASE', remainingScu: 0 },
                { terminalId, commodityId: 'gold', side: 'SALE', remainingScu: 0 },
            ]),
        },
    );

/** Another way for each trade: gold from the first stop to the last one. */
const WAYS = [
    { commodityId: 'gold', commodityName: 'Gold', scu: 1, buyStop: 0, sellStop: 1, profit: 5 },
];
const NEW_STOPS = {
    now: { profit: 1 },
    upToHere: [],
    withOnwardFlight: [{ stop: stop(NEW_STOP, []), rank: 1, figures: { profit: 1 } }],
};

/** Opens the planner on a route over three terminals, with a backend that answers late. */
async function planner({ searchRuns = () => false } = {}) {
    const planned = ({ edit: { base, stops } }) => {
        if (base && backend.held(base.jobId) === EXPIRED) return EXPIRED;
        return backend.found(markedAt(stops.map(({ terminalId }) => terminalId)));
    };
    const ended = (result) => () => ({ status: 202, body: job([], { result }) });
    const backend = new SlowBackend({}, [
        [/\/jobs\/replan$/, planned],
        [
            /\/jobs\/search$/,
            () => backend[searchRuns() ? 'running' : 'found'](...SEARCHED.map(markedAt)),
        ],
        [/\/jobs\/alternatives$/, ended({ alternatives: WAYS })],
        [/\/jobs\/candidates$/, ended({ candidates: NEW_STOPS })],
        [/\/ratings$/, () => ({ status: 201 })],
    ]);
    const { body } = backend.found(markedAt(FIRST), markedAt(['b', 'a']));
    const page = await openPage({
        templates: ['planner', 'fragments/route-form', 'fragments/route-dialogs'],
        entry: 'trade-routes-planner',
        root: 'route-planner',
        work: { draft: REQUEST, asked: REQUEST, job: body },
        answers: backend.answers,
    });
    /** Lets the oldest request of a kind arrive. */
    const arrive = async (kind, answer) => {
        const at = backend.open.findIndex(({ call }) => call.endsWith(kind));
        const [{ find, arrive: send }] = backend.open.splice(at, 1);
        await send(answer ?? find());
    };
    while (backend.open.length > 0) await arrive('');
    return { page, backend, arrive };
}

/** Sends the form of the mark dialog. */
async function submitMark(page) {
    page.document.getElementById('route-mark-form').fire('submit', { submitter: null });
    await settle();
}

const TAKE = '#route-other-way-take';
const REPORT_NONE = '#route-other-way-report [data-rating-value="0"]';

/** Chooses the first other way. */
async function choose(page) {
    const box = page.document.querySelector('#route-other-way-list input');
    if (!box) return;
    box.checked = true;
    box.fire('change');
    await settle();
}

/** Each dialog with how it opens on the second stop, what it waits for and its confirmations. */
const CONFIRMATIONS = {
    'a mark': [edit('mark', onStop(1)), null, submitMark],
    'a report': [
        edit('alternatives', onStop(1)),
        '/alternatives',
        (page) => page.press(REPORT_NONE),
    ],
    'another way': [
        edit('alternatives', onStop(1) + PURCHASE),
        '/alternatives',
        async (page) => {
            await choose(page);
            await page.press(TAKE);
        },
    ],
    'another buyer': [
        edit('alternatives', onStop(1) + SALE),
        '/alternatives',
        (page) => page.press('#route-other-way-list button[data-alternative="0"]'),
    ],
    'a new plan': [
        edit('alternatives', onStop(1)),
        '/alternatives',
        (page) => page.press('#route-other-way-replan'),
    ],
    'a stop that buys the cargo': [
        edit('alternatives', onStop(1) + SALE),
        '/alternatives',
        (page) => page.press('#route-other-way-insert'),
    ],
    'a new stop': [
        edit('insert', onStop(1)),
        '/candidates',
        (page) => page.press(`[data-route-take="${NEW_STOP}"]`),
    ],
};

/** What the page sent since a number of requests, without its reads. */
const sentSince = (page, count) =>
    page.did.asked
        .slice(count)
        .map(({ call }) => call)
        .filter((call) => call.startsWith('POST'));

for (const [name, [opening, reads, confirm]] of Object.entries(CONFIRMATIONS)) {
    test(`${name} for a route that a late move replaced is sent nowhere`, async () => {
        const { page, arrive } = await planner();
        await page.press(edit('down', onStop(0)));
        await page.press(opening);
        if (reads) await arrive(reads);
        await arrive('/replan');
        const sent = page.did.asked.length;
        await confirm(page);

        assert.deepEqual(sentSince(page, sent), []);
        assert.deepEqual(page.did.errors, [CHANGED]);
        assert.equal(page.dialog(), null);
    });
}

test('a report goes to the terminal its dialog names', async () => {
    const { page, arrive } = await planner();
    await page.press(edit('down', onStop(0)));
    await page.press(edit('alternatives', onStop(1)));
    const named = page.document.getElementById('route-other-way-what').textContent;
    await page.press(REPORT_NONE);
    await arrive('/replan');
    await arrive('/ratings');

    assert.match(named, /Terminal b/);
    assert.deepEqual(
        page.asked(REPORT).map(({ payload }) => payload.object.terminalId),
        ['b'],
    );
});

test('a report whose answer is lost says so in its dialog', async () => {
    const { page, arrive } = await planner();
    await page.press(edit('alternatives', onStop(1)));
    await page.press(REPORT_NONE);
    await arrive('/ratings', { status: 504 });

    assert.equal(page.notice(), null);
    assert.equal(page.dialogNotice(OTHER_WAY), 'lost<{0}|{1}>');
    assert.equal(page.document.getElementById('route-other-way-report').hidden, false);
});

for (const [name, opening, reads] of [
    ['other ways', edit('alternatives', onStop(1)), '/alternatives'],
    ['a mark', edit('mark', onStop(1)), null],
    ['a new stop', edit('insert', onStop(1)), '/candidates'],
]) {
    test(`a search that runs under an open dialog for ${name} ends it with a word`, async () => {
        const { page, arrive } = await planner({ searchRuns: () => true });
        await page.press(opening);
        await page.press('#route-search');
        await arrive('/search');
        if (reads) await arrive(reads);
        if (name === 'a mark') await submitMark(page);
        if (name === 'a new stop') await page.press(`[data-route-take="${NEW_STOP}"]`);

        assert.deepEqual(page.did.errors, [CHANGED]);
        assert.equal(page.dialog(), null);
    });
}

test('a search locks every edit with its reason from the press on', async () => {
    const buttons = () =>
        page.document
            .querySelectorAll('#route-result [data-route-edit]')
            .map((button) => [button.disabled, button.getAttribute('title')]);
    const { page, arrive } = await planner();
    const free = buttons();
    await page.press('#route-search');

    assert.ok(free.length > 0);
    assert.deepEqual(
        buttons(),
        free.map(() => [true, 'edit.locked<{0}|{1}>']),
    );
    await arrive('/search', { status: 429, body: {} });
    assert.deepEqual(buttons(), free);
});

test('an edit that a search result takes the place of says so', async () => {
    const { page, arrive } = await planner();
    await page.press(edit('mark', onStop(1)));
    await submitMark(page);
    await page.press('#route-search');
    await arrive('/search');

    assert.deepEqual(page.did.errors, [CHANGED]);
    assert.deepEqual(page.did.opened, [MARK]);
});

/** How many random runs there are and how many steps one has. */
const RUNS = 80;
const STEPS = 25;

/** Every how many answers one fails, before every how many steps all jobs expire. */
const FAILS_EVERY = 5;
const EXPIRES_EVERY = 12;
const FAILURES = [{ status: 409, body: { detail: 'refused' } }, { status: 504 }, { status: 0 }];

/** What a member presses on the page, and what opens at once by it. */
const PAGE_PRESSES = [
    [edit('up', onStop(1))],
    [edit('down', onStop(0))],
    [edit('replan')],
    [edit('undo')],
    ['[data-route-tab="0"]'],
    ['[data-route-tab="1"]'],
    ['#route-search'],
    ...[0, 1].flatMap((index) => [
        [edit('mark', onStop(index)), MARK],
        [edit('alternatives', onStop(index) + PURCHASE), OTHER_WAY],
        [edit('alternatives', onStop(index) + SALE), OTHER_WAY],
        [edit('insert', onStop(index + 1)), STOP],
    ]),
];

/** What a member presses in each dialog; true for a press that confirms it. */
const DIALOG_PRESSES = {
    [MARK]: [['#route-mark-form', true]],
    [OTHER_WAY]: [
        ['#route-other-way-list input', false],
        ['#route-other-way-list [data-route-retry]', false],
        ['#route-other-way-list button[data-alternative="0"]', true],
        [TAKE, true],
        ['#route-other-way-replan', true],
        ['#route-other-way-insert', true],
        [REPORT_NONE, true],
    ],
    [STOP]: [[`[data-route-take="${NEW_STOP}"]`, true]],
};

/** The presses in a dialog that open one, unless the route is gone. */
const REOPENS = {
    '#route-other-way-insert': STOP,
    '#route-other-way-list [data-route-retry]': OTHER_WAY,
};

/** The text that names what each dialog is about. */
const NAMED_IN = {
    [MARK]: 'route-mark-what',
    [OTHER_WAY]: 'route-other-way-what',
    [STOP]: 'route-stop-where',
};

/** Runs one random sequence in the planner and tells what happened when a rule is broken. */
async function run(seed, pressed) {
    const random = randomFrom(seed);
    const { page, backend, arrive } = await planner({ searchRuns: () => random(2) === 0 });
    const { did, document } = page;
    const log = [];
    const story = () => `run ${seed}\n${log.join('\n')}`;
    const seen = { asked: did.asked.length, said: 0, opened: 0 };
    const said = () => did.errors.length + did.muted.length;
    /** The open dialog with the route and the terminals it was opened for. */
    let dialog = null;
    /** Whether a sent mark still has to open the other ways or to say why not. */
    let waits = null;

    const shownTitle = () => document.querySelector('.route-card__title')?.textContent;
    const namesIn = (id) =>
        [...document.getElementById(NAMED_IN[id]).textContent.matchAll(/Terminal (\w)/g)].map(
            ([, name]) => name,
        );
    const look = (expected) => {
        const opened = did.opened.slice(seen.opened);
        seen.opened = did.opened.length;
        const words = said() - seen.said;
        seen.said = said();
        assert.ok(words <= 1, `said ${did.errors.slice(-words)}\n${story()}`);
        if (expected) assert.deepEqual(opened, [expected], story());
        if (!expected && opened.length > 0) {
            assert.deepEqual([opened, Boolean(waits)], [[OTHER_WAY], true], story());
            assert.deepEqual(namesIn(OTHER_WAY), waits.names, story());
        }
        if (opened.length > 0 || words > 0) waits = null;
        const id = page.dialog();
        if (opened.length > 0) dialog = { id, title: shownTitle(), names: namesIn(id) };
        if (!id) dialog = null;
        return words;
    };
    const answerOne = async () => {
        const { call } = backend.open[random(backend.open.length)];
        const isLate = random(FAILS_EVERY) === 0;
        const failure = isLate ? FAILURES[random(FAILURES.length)] : undefined;
        log.push(`${call} -> ${failure?.status ?? 'answered'}`);
        await arrive(call, failure);
        if (failure && waits) waits.mayEnd = true;
        look();
    };
    /** Checks that a confirmation concerns what its dialog named, or was refused with a word. */
    const checkSent = ({ title, names }, words) => {
        const posts = did.asked.slice(seen.asked).filter(({ call }) => call.startsWith('POST'));
        assert.equal(posts.length + words, 1, `sent ${posts.length}, said ${words}\n${story()}`);
        for (const { call, payload } of posts) {
            if (call === REPORT) assert.equal(payload.object.terminalId, names[0], story());
            else {
                const { jobId, routeIndex } = payload.edit.base;
                assert.equal(backend.titles[jobId][routeIndex], title, story());
            }
        }
    };
    const pressDialog = async () => {
        const opened = dialog;
        const presses = DIALOG_PRESSES[opened.id];
        const [selector, confirms] = presses[random(presses.length)];
        const control = document.querySelector(selector);
        if (!control || control.disabled || control.closest('[hidden]')) return;
        pressed.add(selector);
        log.push(`in ${opened.id} for ${opened.names} of ${opened.title}: ${selector}`);
        seen.asked = did.asked.length;
        if (opened.id === MARK) {
            waits = { names: opened.names };
            await submitMark(page);
        } else if (control.tagName === 'INPUT') await choose(page);
        else await page.press(selector);
        const isGone = said() > seen.said;
        const words = look(isGone ? undefined : REOPENS[selector]);
        if (confirms) checkSent(opened, words);
    };
    const pressPage = async () => {
        const [selector, opens] = PAGE_PRESSES[random(PAGE_PRESSES.length)];
        const button = document.querySelector(selector);
        if (!button || button.disabled) return;
        pressed.add(selector);
        log.push(`${selector} on ${shownTitle()}`);
        waits = null;
        await page.press(selector);
        look(opens);
    };
    const runTimers = async () => {
        const due = did.timers.splice(0, did.timers.length, ...did.timers.map(() => undefined));
        for (const timer of due.filter(Boolean)) timer.run();
        await settle();
        look();
    };

    for (let step = 0; step < STEPS; step += 1) {
        if (backend.open.length === 0 && random(EXPIRES_EVERY) === 0) {
            backend.expire();
            log.push('every job expires');
        }
        const kind = random(8);
        if (kind < 3 && backend.open.length > 0) await answerOne();
        else if (kind === 3) await runTimers();
        else if (!dialog) await pressPage();
        else if (kind === 4) {
            log.push('a search under the open dialog');
            waits = null;
            await page.press('#route-search');
            look();
        } else if (kind === 5) page.dismiss(dialog.id);
        else await pressDialog();
        look();
    }
    while (backend.open.length > 0) {
        log.push(`${backend.open[0].call} -> answered`);
        await arrive(backend.open[0].call);
        look();
    }
    assert.ok(!waits || waits.mayEnd, `a mark ended without a word\n${story()}`);
}

test('random presses: a dialog acts for what it was opened for, or says that it is gone', async () => {
    const pressed = new Set();
    for (let seed = 1; seed <= RUNS; seed += 1) await run(seed, pressed);
    const all = [...PAGE_PRESSES, ...Object.values(DIALOG_PRESSES).flat()];
    assert.deepEqual(
        all.map(([selector]) => selector).filter((selector) => !pressed.has(selector)),
        [],
    );
});
