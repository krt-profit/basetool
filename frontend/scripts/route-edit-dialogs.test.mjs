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
const NOT_UPDATED = 'conflict.gone<{0}|{1}>';
const MARK = 'route-mark-modal';
const OTHER_WAY = 'route-other-way-modal';
const STOP = 'route-stop-modal';
const CONFLICT = 'route-conflict-modal';
const SAVE = 'route-save-modal';

const SAVED = '/api/proxy/trade-routes/saved';
const UPDATE = `PUT ${SAVED}/r1/content`;
const SOURCE = { id: 'r1', kind: 'saved', name: 'Gold', note: null, contentVersion: 1 };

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
async function planner({ searchRuns = () => false, source = SOURCE, draft = REQUEST } = {}) {
    const planned = ({ edit: { base, stops } }) => {
        if (base && backend.held(base.jobId) === EXPIRED) return EXPIRED;
        return backend.found(markedAt(stops.map(({ terminalId }) => terminalId)));
    };
    const ended = (result) => () => ({ status: 202, body: job([], { result }) });
    const backend = new SlowBackend({}, [
        [/\/jobs\/(replan|optimise)$/, planned],
        [/^PUT .*\/content$/, () => ({ body: { ...SOURCE, contentVersion: 2 } })],
        [/^POST .*\/saved$/, () => ({ body: { ...SOURCE, id: 'r2' } })],
        [
            /^POST .*\/saved\/\w+\/open$/,
            () => ({ body: { job: backend.found(markedAt(FIRST)).body, route: SOURCE } }),
        ],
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
        around: '<h2 id="route-conflict-modal-title"></h2>',
        work: {
            draft,
            asked: REQUEST,
            job: body,
            source: { ...source, stored: 'before' },
        },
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

test('alternatives explain both purchase and sale prices used for the profit', async () => {
    const { page, arrive } = await planner();
    await page.press(edit('alternatives', onStop(1) + PURCHASE));
    const way = {
        ...WAYS[0],
        purchasePrice: 100,
        cautiousPurchasePrice: 105,
        salePrice: 120,
        cautiousSalePrice: 114,
        profit: 20,
        cautiousProfit: 9,
    };
    await arrive('/alternatives', {
        status: 202,
        body: job([], { result: { alternatives: [way] } }),
    });
    const text = page.document.getElementById('route-other-way-list').textContent;
    assert.match(text, /100 → 120 aUEC\/SCU/);
    assert.match(text, /cautious<105 → 114 aUEC\/SCU/);
});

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

const UPDATE_IT = '[data-route-action="update"]';
const SAVE_BESIDE = '#route-conflict-modal-save';
const REFUSED = { status: 409, body: {} };

/** What takes the place of the shown route on the first tab. */
const REPLACEMENTS = {
    'another tab shows': (page) => page.press('[data-route-tab="1"]'),
    'an edit took its place': async (page, arrive) => {
        await page.press(edit('down', onStop(0)));
        await arrive('/replan');
    },
};

for (const [name, replace] of Object.entries(REPLACEMENTS)) {
    test(`an update that is refused once ${name} says so and asks nothing`, async () => {
        const { page, arrive } = await planner();
        await page.press(UPDATE_IT);
        await arrive('');
        await replace(page, arrive);
        await arrive('/content', REFUSED);

        assert.deepEqual([page.did.opened, page.did.errors], [[], [NOT_UPDATED]]);
    });
}

test('a route beside the changed one is not offered once an edit took its place', async () => {
    const unitRoute = { ...SOURCE, kind: 'unit', unitId: 'alpha', manageable: true };
    const { page, arrive } = await planner({ source: unitRoute });
    await page.press(UPDATE_IT);
    await arrive('');
    await page.press(edit('down', onStop(0)));
    await arrive('/content', REFUSED);
    await page.press(SAVE_BESIDE);
    await arrive('/replan');
    await arrive('/targets');

    assert.deepEqual([page.did.opened, page.did.errors], [[CONFLICT], [CHANGED]]);
});

test('a press that waits for an edit opens nothing for the stops of the edit', async () => {
    const { page, backend, arrive } = await planner();
    await page.press(edit('down', onStop(0)));
    await page.press('[data-route-action="save"]');
    backend.expire();
    await arrive('/job1');
    await arrive('/replan');
    await arrive('/replan');

    assert.deepEqual([page.did.opened, page.did.errors], [[], [CHANGED]]);
});

const RETRY = '#route-status [data-route-retry]';
const BUSY = { status: 429, body: {} };

/** A request whose start and end no other route of these tests has. */
const FROM_E_TO_F = { ...REQUEST, startTerminalId: 'e', endTerminalId: 'f' };

for (const kind of ['saved', 'unit', 'mission']) {
    test(`a refused build that is tried again leaves the opened route alone: ${kind}`, async () => {
        const source = { ...SOURCE, kind, unitId: 'alpha', missionId: 'm', manageable: true };
        const { page, arrive } = await planner({ source, draft: FROM_E_TO_F });
        await page.press('#route-build');
        await arrive('/replan', BUSY);
        await page.press(RETRY);
        await arrive('/replan');

        assert.equal(page.document.querySelector('.route-card__title').textContent, 'e-f');
        assert.equal(page.document.getElementById('route-source').hidden, true);
        assert.equal(page.document.querySelector('[data-route-action="update"]'), null);
        const { source: kept, built } = page.kept();
        assert.deepEqual([kept, built.startTerminalId], [null, 'e']);
    });
}

test('a refused search is tried again after an edit was refused beside it', async () => {
    const { page, arrive } = await planner();
    await page.press(edit('down', onStop(0)));
    await page.press('#route-search');
    await arrive('/replan', BUSY);
    await arrive('/search', BUSY);
    const sent = page.did.asked.length;
    await page.press(RETRY);

    assert.deepEqual(sentSince(page, sent), ['POST /api/proxy/trade-routes/jobs/search']);
});

test('the first stop of a build is tried again', async () => {
    const { page, arrive } = await planner({ draft: { ...REQUEST, startTerminalId: 'a' } });
    await page.press('#route-build');
    await arrive('/candidates');
    await page.press(`#route-begin [data-route-take="${NEW_STOP}"]`);
    await arrive('/replan', BUSY);
    await page.press(RETRY);
    await arrive('/replan');

    assert.equal(page.document.querySelector('.route-card__title').textContent, 'a-d');
    assert.deepEqual(page.did.errors, []);
});

test('a refused edit is not tried again on another route', async () => {
    const { page, arrive } = await planner();
    await page.press(edit('down', onStop(0)));
    await page.press('[data-route-tab="1"]');
    await arrive('/replan', { status: 429, body: {} });
    const sent = page.did.asked.length;
    await page.press('#route-status [data-route-retry]');

    assert.deepEqual([sentSince(page, sent), page.did.errors], [[], [CHANGED]]);
});

test('the late answer of a report leaves the buttons of a later opening', async () => {
    const { page, arrive } = await planner();
    const open = async () => {
        await page.press(edit('alternatives', onStop(1)));
        await arrive('/alternatives');
    };
    await open();
    await page.press(REPORT_NONE);
    page.dismiss(OTHER_WAY);
    await open();
    await arrive('/ratings');

    assert.equal(page.document.getElementById('route-other-way-report').hidden, false);
});

const SWITCHED_OFF = { status: 404, body: { code: 'TRADE_ROUTES_DISABLED', detail: 'off' } };

/** The shortest pause after which the page asks for a job by itself, in milliseconds. */
const ASKS_AFTER = 2_000;

/** Lets the page ask by itself for the job it follows. */
async function askAgain(page) {
    page.did.timers.findLast((timer) => timer?.delay >= ASKS_AFTER).run();
    await settle();
}

/** Each job the planner follows: how it starts, its kind, its line and its end. */
const FOLLOWED = {
    'a search': ['#route-search', 'search', '#route-status', '.route-tabs, #route-result'],
    'an edit': [edit('down', onStop(0)), 'replan', '#route-status', '#route-result'],
    'the look for other ways': [
        edit('alternatives', onStop(1)),
        'alternatives',
        '#route-other-way-list',
        '#route-other-way-list input',
    ],
    'the look for stops': [
        edit('insert', onStop(1)),
        'candidates',
        `#${STOP}`,
        `[data-route-take="${NEW_STOP}"]`,
    ],
};

test('a cut value stays named while the member edits the route', async () => {
    const { page } = await planner({ draft: { ...REQUEST, maxStops: 9 } });
    const cuts = () =>
        page.document
            .querySelectorAll('[data-route-cut="maxStops"], [data-route-cuts]')
            .map((line) => [line.hidden, line.textContent]);
    const named = [
        [false, 'cut.maxStops<6|{1}>'],
        [false, 'cut.maxStops<6|{1}>'],
    ];
    assert.deepEqual(cuts(), named);

    await page.press(edit('remove', onStop(1)));
    assert.deepEqual(cuts(), named);
    await page.press('#route-reset');
    assert.deepEqual(cuts(), [
        [true, ''],
        [true, ''],
    ]);
});

/** What the page says while a job of a kind runs. */
const RUNNING = {
    search: /phase\./,
    replan: /edit\.running/,
    alternatives: /way\.running/,
    candidates: /candidate\.running/,
};

for (const [name, [opening, kind, line, result]] of Object.entries(FOLLOWED)) {
    test(`${name} goes on after the route tool was switched off for long`, async () => {
        const { page, backend, arrive } = await planner();
        const text = () => page.document.querySelector(line).textContent;
        await page.press(opening);
        const ended = backend.open.at(-1).find();
        const id = (ended.body.id = 'slow');
        await arrive(`/${kind}`, {
            status: 202,
            body: { ...ended.body, status: 'RUNNING', result: null },
        });
        for (let read = 0; read < 8; read += 1) {
            await askAgain(page);
            await arrive(`/${id}`, SWITCHED_OFF);
            assert.match(text(), /status\.off/);
        }
        await askAgain(page);
        await arrive(`/${id}`, { body: { ...ended.body, status: 'RUNNING', result: null } });
        assert.doesNotMatch(text(), /status\.off/);
        assert.match(text(), RUNNING[kind]);
        await askAgain(page);
        await arrive(`/${id}`, { body: ended.body });

        assert.doesNotMatch(text(), /status\.(off|ABORTED)/);
        assert.ok(page.document.querySelector(result));
        assert.deepEqual(page.did.errors, []);
    });
}

/** Whether each button that edits the route is disabled, with the reason it gives. */
const editButtons = (page) =>
    page.document
        .querySelectorAll('#route-result [data-route-edit]')
        .map((button) => [button.disabled, button.getAttribute('title')]);

/** The same buttons while the route is locked. */
const locked = (buttons) => buttons.map(() => [true, 'edit.locked<{0}|{1}>']);

test('a better order locks every edit each time it is looked for', async () => {
    const { page, arrive } = await planner();
    for (let time = 0; time < 2; time += 1) {
        const free = editButtons(page);
        await page.press(edit('optimise'));
        assert.deepEqual(editButtons(page), locked(free));
        await arrive('/optimise');
        assert.ok(editButtons(page).some(([isDisabled]) => !isDisabled));
    }
});

test('the answer of an earlier search leaves the edits locked for the later one', async () => {
    const { page, arrive } = await planner();
    const free = editButtons(page);
    await page.press('#route-search');
    await page.press('#route-search');
    await arrive('/search');

    assert.deepEqual(editButtons(page), locked(free));
});

test('a route built during a search can be edited', async () => {
    const { page, arrive } = await planner({ draft: { ...REQUEST, startTerminalId: 'a' } });
    await page.press('#route-search');
    await page.press('#route-build');
    await arrive('/candidates');
    await page.press(`#route-begin [data-route-take="${NEW_STOP}"]`);
    await arrive('/replan');

    assert.ok(editButtons(page).some(([isDisabled]) => !isDisabled));
});

test('a search locks every edit with its reason from the press on', async () => {
    const buttons = () => editButtons(page);
    const { page, arrive } = await planner();
    const free = buttons();
    await page.press('#route-search');

    assert.ok(free.length > 0);
    assert.deepEqual(buttons(), locked(free));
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
const RUNS = 100;
const STEPS = 25;

/** Every how many answers one fails, before every how many steps all jobs expire. */
const FAILS_EVERY = 5;
const EXPIRES_EVERY = 12;
const FAILURES = [{ status: 409, body: { detail: 'refused' } }, { status: 504 }, { status: 0 }];

/** The requests of an edit. */
const EDITS = /\/jobs\/(replan|optimise)$/;

/** What a member presses on the page, and what opens at once by it. */
const PAGE_PRESSES = [
    [edit('up', onStop(1))],
    [edit('down', onStop(0))],
    [edit('replan')],
    [edit('undo')],
    ['[data-route-tab="0"]'],
    ['[data-route-tab="1"]'],
    ['#route-search'],
    ...Array(2).fill([RETRY]),
    ['#route-build'],
    ...Array(4).fill(['[data-route-action="update"]']),
    ['[data-route-action="save"]'],
    [edit('optimise')],
    [edit('optimise')],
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
    [CONFLICT]: [
        ['#route-conflict-modal-save', true],
        ['#route-conflict-modal-reload', true],
    ],
    [SAVE]: [['#route-save-form', true]],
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
    const { page, backend, arrive } = await planner({
        searchRuns: () => random(2) === 0,
        draft: FROM_E_TO_F,
    });
    const { did, document } = page;
    const start = document.createElement('input');
    start.className = 'krt-combobox__input';
    document.querySelector('.form-group:has([data-route-end="start"])').append(start);
    const log = [];
    const story = () => `run ${seed}\n${log.join('\n')}`;
    const seen = { asked: did.asked.length, said: 0, opened: 0 };
    const said = () => did.errors.length + did.muted.length;
    /** The open dialog with the route and the terminals it was opened for. */
    let dialog = null;
    /** The dialog that a press still has to open, with the route it was for. */
    let waits = null;
    /** The request of a search, a build or a better order, which locks the edits until its answer. */
    let locking = null;
    /** The last edit that was refused, which the status line offers to try again. */
    let refused = null;

    const shownTitle = () => document.querySelector('.route-card__title')?.textContent;
    const titleOf = ({ jobId, routeIndex }) => backend.titles[jobId][routeIndex];
    const namesIn = (id) =>
        [...document.getElementById(NAMED_IN[id]).textContent.matchAll(/Terminal (\w)/g)].map(
            ([, name]) => name,
        );
    /** Remembers what a dialog that just opened is for, and checks that a press asked for it. */
    const open = (id, isExpected) => {
        const names = NAMED_IN[id] ? namesIn(id) : [];
        let title = shownTitle();
        if (id === SAVE) {
            assert.equal(document.getElementById('route-save-name').value, waits?.title, story());
        }
        if (id === CONFLICT) {
            const { payload } = page.asked(UPDATE).at(-1);
            assert.equal(title, titleOf(payload.source), `asks about another one\n${story()}`);
        } else if (!isExpected) {
            assert.equal(id, waits?.opens, story());
            if (id === OTHER_WAY) assert.deepEqual(names, waits.names, story());
            else title = waits.title;
        }
        dialog = { id, title, names };
    };
    /** Checks that no update replaces the stored route with one that was built from the form. */
    const checkUpdates = () => {
        for (const { payload } of page.asked(UPDATE)) {
            const title = titleOf(payload.source);
            assert.ok(!title.includes('e'), `updates with ${title}\n${story()}`);
        }
    };
    const look = (expected) => {
        checkUpdates();
        const opened = did.opened.slice(seen.opened);
        seen.opened = did.opened.length;
        const words = said() - seen.said;
        seen.said = said();
        assert.ok(words <= 1, `said ${did.errors.slice(-words)}\n${story()}`);
        assert.ok(opened.length <= 1, `opened ${opened}\n${story()}`);
        if (expected) assert.deepEqual(opened, [expected], story());
        if (opened.length > 0) open(opened[0], Boolean(expected));
        if (opened.length > 0 || words > 0) waits = null;
        if (!page.dialog()) dialog = null;
        if (backend.open.includes(locking)) {
            const free = document
                .querySelectorAll('[data-route-edit]')
                .filter(({ disabled }) => !disabled);
            assert.equal(free.length, 0, `edits are open during a search\n${story()}`);
        }
        return words;
    };
    const answerOne = async () => {
        const { call } = backend.open[random(backend.open.length)];
        const { payload } = backend.open.find((request) => request.call === call);
        const isRefused = call === UPDATE && random(2) === 0;
        const isLost = random(FAILS_EVERY) === 0;
        const failure = isRefused
            ? FAILURES[0]
            : isLost
              ? FAILURES[random(FAILURES.length)]
              : undefined;
        log.push(`${call} -> ${failure?.status ?? 'answered'}`);
        const last = did.asked.findLast((request) => EDITS.test(request.call));
        if (failure && last?.call === call) {
            const isLast = JSON.stringify(last.payload) === JSON.stringify(payload);
            if (isLast) refused = last;
        }
        if (call.endsWith('/search') && !failure) locking = null;
        if (failure && waits) waits.mayEnd = true;
        await arrive(call, failure);
        look();
    };
    const posts = () => did.asked.slice(seen.asked).filter(({ call }) => call.startsWith('POST'));
    /** Checks that a confirmation concerns what its dialog named, or was refused with a word. */
    const checkSent = ({ id, title, names }, selector, words) => {
        const sent = posts();
        if (selector === '#route-conflict-modal-save') {
            if (words === 0) waits = { opens: SAVE, title };
            return;
        }
        assert.equal(sent.length + words, 1, `sent ${sent.length}, said ${words}\n${story()}`);
        if (sent.length === 0 || id === CONFLICT) return;
        const [{ call, payload }] = sent;
        if (call === REPORT) assert.equal(payload.object.terminalId, names[0], story());
        else assert.equal(titleOf(payload.source ?? payload.edit.base), title, story());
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
            waits = { opens: OTHER_WAY, names: opened.names };
            await submitMark(page);
        } else if (opened.id === SAVE) {
            control.fire('submit', { submitter: null });
            await settle();
            page.dismiss(SAVE);
        } else if (control.tagName === 'INPUT') await choose(page);
        else await page.press(selector);
        const isGone = said() > seen.said;
        const words = look(isGone ? undefined : REOPENS[selector]);
        if (confirms) checkSent(opened, selector, words);
    };
    const pressPage = async () => {
        const [selector, opens] = PAGE_PRESSES[random(PAGE_PRESSES.length)];
        const button = document.querySelector(selector);
        if (!button || button.disabled) return;
        pressed.add(selector);
        log.push(`${selector} on ${shownTitle()}`);
        const isSave = selector.includes('"save"');
        if (!selector.includes('"update"')) waits = null;
        if (isSave) waits = { opens: SAVE, title: shownTitle() };
        seen.asked = did.asked.length;
        await page.press(selector);
        const [first] = posts();
        const isBuild = first && selector === '#route-build';
        if (isBuild || /\/(search|optimise)$/.test(first?.call)) locking = backend.open.at(-1);
        if (selector.includes('retry') && first?.call === refused?.call) {
            const { base } = refused?.payload.edit ?? {};
            if (base && first.payload.edit.base) {
                assert.equal(titleOf(first.payload.edit.base), titleOf(base), story());
            }
        }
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
            locking = backend.open.at(-1);
            look();
        } else if (kind === 5) page.dismiss(dialog.id);
        else await pressDialog();
        look();
    }
    while (backend.open.length > 0) {
        const [{ call }] = backend.open;
        log.push(`${call} -> answered`);
        if (call.endsWith('/search')) locking = null;
        await arrive(call);
        look();
    }
    assert.ok(!waits || waits.mayEnd, `${waits?.opens} never opened\n${story()}`);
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
