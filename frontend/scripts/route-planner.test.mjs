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

/** Tests of the planner page as a member uses it (REQ-TRADE-048, REQ-TRADE-050, REQ-TRADE-072). */

import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import test from 'node:test';
import { job, route, stop, trade } from './route-harness.mjs';
import { lostAnswers } from './lost-answers.mjs';
import {
    EDGE,
    later,
    laterEach,
    openPage,
    READ_RATINGS,
    READS,
    settle,
    wideStrip,
} from './route-page.mjs';

const JOBS = '/api/proxy/trade-routes/jobs';
const RATINGS = '/api/proxy/trade-routes/ratings';
const SHOWN = route([stop('a', []), stop('b', [])]);

/** A route that visits two terminals with a purchase each. */
const TWO_BUYS = route([
    stop('a', [trade('PURCHASE')]),
    stop('b', [trade('PURCHASE')]),
    stop('c', [trade('SALE')]),
]);
const REQUEST = { ships: [{ shipTypeId: 'cutlass', count: 1, reservedScu: 0 }], maxStops: 3 };
const SAVED = { id: 'r1', name: 'Saved gold', note: null, contentVersion: 1 };
const EXPIRED = { status: 404, body: { code: 'TRADE_ROUTE_JOB_EXPIRED', detail: 'expired' } };
const SWITCHED_OFF = { status: 404, body: { code: 'TRADE_ROUTES_DISABLED', detail: 'off' } };

/** A search with a result the backend still holds unless told otherwise. */
const found = (id, extra = {}) => job([SHOWN], { id, request: REQUEST, ...extra });

/** The working state a tab keeps with a found route. */
const kept = (extra = {}) => ({ draft: REQUEST, asked: REQUEST, job: found('old'), ...extra });

/** Opens the planner. */
const planner = ({ answers = {}, ...page } = {}) =>
    openPage({
        templates: ['planner', 'fragments/route-form', 'fragments/route-dialogs'],
        entry: 'trade-routes-planner',
        root: 'route-planner',
        answers: { ...READS, ...answers },
        ...page,
    });

const READ_CHOICES = 'GET /api/proxy/trade-routes/choices';
const READ_SHIPS = `${READ_CHOICES}/ships?summary=true`;

test('both choice reads start with just the early module in the head', async () => {
    const template = new URL(
        '../src/main/resources/templates/traderoute/planner.html',
        import.meta.url,
    );
    const early = readFileSync(template, 'utf8').split('</head>')[0];
    const entries = Array.from(
        early.matchAll(/th:src="@\{\/js\/traderoute\/([\w-]+)\.js\}"/g),
        ([, name]) => name,
    );
    assert.deepEqual(entries, ['planner-choices']);
    const choices = later();
    const ships = later();
    const page = await planner({
        entry: entries,
        answers: { [READ_CHOICES]: () => choices.answer, [READ_SHIPS]: () => ships.answer },
    });
    assert.equal(page.document.getElementById('route-result').getAttribute('aria-busy'), 'true');
    assert.equal(page.asked(READ_CHOICES).length, 1);
    assert.equal(page.asked(READ_SHIPS).length, 1);
    assert.equal(page.asked('GET /api/proxy/trade-routes/saved').length, 0);
    await choices.arrive(READS[READ_CHOICES]());
    await ships.arrive(READS[READ_SHIPS]());
    assert.ok(await page.module.openingChoices);
});

test('the planner consumes the opening reads once and retries a failed pair afresh', async () => {
    const ships = later();
    const page = await planner({
        entry: ['planner-choices', 'trade-routes-planner'],
        answers: { [READ_SHIPS]: () => ships.answer },
    });
    const part = (id) => page.document.getElementById(id);
    assert.equal(page.asked(READ_CHOICES).length, 1);
    assert.equal(page.asked(READ_SHIPS).length, 1);
    assert.equal(part('route-loading').hidden, false);
    assert.equal(part('route-content').hidden, true);
    await ships.arrive({ status: 503 });
    assert.equal(part('route-result').getAttribute('aria-busy'), 'false');
    assert.equal(part('route-lost').hidden, false);
    assert.equal(part('route-loading').hidden, true);
    page.answers[READ_SHIPS] = READS[READ_SHIPS];
    await page.press('#route-lost-retry');
    assert.equal(page.asked(READ_CHOICES).length, 2);
    assert.equal(page.asked(READ_SHIPS).length, 2);
    assert.equal(part('route-result').getAttribute('aria-busy'), 'false');
    assert.equal(part('route-content').hidden, false);
    assert.equal(part('route-lost').hidden, true);
});

test('an empty request waits for neither editor nor flight and retries just a failed module', async () => {
    const loads = [];
    const search = `POST ${JOBS}/search`;
    const page = await planner({
        form: REQUEST,
        loadPlanner: async (name) => {
            loads.push(name);
            if (loads.length === 1) throw new Error('offline');
        },
        answers: { [search]: () => ({ status: 202, body: found('new') }) },
    });
    assert.deepEqual(loads, []);
    assert.ok(page.document.querySelector('#route-result .route-empty p'));
    assert.equal(page.document.getElementById('route-content').hidden, false);
    await page.press('#route-search');
    assert.equal(page.did.errors.length, 1);
    assert.equal(page.asked(search).length, 0);
    await page.press('#route-search');
    assert.equal(page.asked(search).length, 1);
    assert.equal(page.asked(READ_CHOICES).length, 1);
    assert.deepEqual(loads, Array(2).fill('/js/traderoute/planner-results.js'));
    assert.equal(page.document.querySelectorAll('#route-result .trade-stop').length, 2);
});

test('one delayed editor serves one press and a reset cancels the pending search', async () => {
    const ready = later();
    const search = `POST ${JOBS}/search`;
    let loads = 0;
    const page = await planner({
        form: REQUEST,
        loadPlanner: () => {
            loads++;
            return ready.answer;
        },
        answers: { [search]: () => ({ status: 202, body: found('new') }) },
    });
    await page.press('#route-search');
    await page.press('#route-search');
    assert.equal(loads, 1);
    await page.press('#route-reset');
    await ready.arrive();
    assert.equal(page.asked(search).length, 0);
    assert.equal(page.document.getElementById('route-result').getAttribute('aria-busy'), 'false');
});

test('a change of the draft cancels an action waiting for its modules', async () => {
    const ready = later();
    const page = await planner({ form: REQUEST, loadPlanner: () => ready.answer });
    await page.press('#route-search');
    await page.press('[data-route-set="objective"][data-value="MAX_PROFIT"]');
    await ready.arrive();
    assert.equal(page.asked(`POST ${JOBS}/search`).length, 0);
    assert.equal(page.kept().draft.objective, 'MAX_PROFIT');
    assert.deepEqual(page.did.errors, []);
});

test('a change to the request leaves an independent flight opening intact', async () => {
    const ready = later();
    const flight = 'GET /api/proxy/trade-routes/flight';
    const page = await planner({
        hash: '#flight',
        form: REQUEST,
        loadPlanner: () => ready.answer,
        answers: { [flight]: () => ({ status: 204 }) },
    });
    await page.press('[data-route-set="objective"][data-value="MAX_PROFIT"]');
    assert.equal(page.window.location.hash, '#flight');
    await ready.arrive();
    assert.equal(page.asked(flight).length, 1);
    assert.equal(page.window.location.hash, '');
});

test('the flight hash loads only the flight and drops a failed opening', async () => {
    const loads = [];
    const page = await planner({
        hash: '#flight',
        loadPlanner: async (name) => {
            loads.push(name);
            throw new Error('offline');
        },
    });
    assert.deepEqual(loads, ['/js/traderoute/planner-flight.js']);
    assert.equal(page.did.errors.length, 1);
    assert.equal(page.document.getElementById('route-content').hidden, false);
    assert.deepEqual(page.did.addresses, ['/trade-routes']);
});

test('a timed-out flight releases its hash and ignores late controls', async () => {
    const ready = later();
    let loads = 0;
    const page = await planner({
        hash: '#flight',
        loadPlanner: () => {
            loads++;
            return ready.answer;
        },
    });
    const timer = page.did.timers.find((entry) => entry?.delay === 10_000);
    timer.run();
    await settle();
    assert.deepEqual(page.did.addresses, ['/trade-routes']);
    assert.equal(page.did.errors.length, 1);
    await ready.arrive();
    assert.equal(page.asked('GET /api/proxy/trade-routes/flight').length, 0);
    page.changeHash('#flight');
    await settle();
    assert.equal(loads, 2);
});

test('opening a code while the editor restores cancels the earlier flight', async () => {
    const ready = later();
    const loads = [];
    const page = await planner({
        hash: '#flight',
        work: kept(),
        loadPlanner: (name) => {
            loads.push(name);
            return ready.answer;
        },
        answers: { [`GET ${JOBS}/old`]: () => ({ body: found('old') }) },
    });
    await page.press('#route-code');
    page.dismiss('route-open-modal');
    await ready.arrive();
    assert.equal(page.window.location.hash, '');
    assert.deepEqual(loads, ['/js/traderoute/planner-results.js']);
});

test('a restored search stays busy until the first route arrives', async () => {
    const pending = later();
    const page = await planner({
        work: kept({ job: found('old', { status: 'RUNNING', result: null }) }),
        answers: { [`GET ${JOBS}/old`]: () => pending.answer },
    });
    const result = page.document.getElementById('route-result');
    assert.equal(result.getAttribute('aria-busy'), 'true');
    await pending.arrive({ body: found('old') });
    assert.equal(result.getAttribute('aria-busy'), 'false');
});

test('a failed restore keeps the saved state and binds a single editor on retry', async () => {
    const loads = [];
    const page = await planner({
        work: kept(),
        loadPlanner: async (name) => {
            loads.push(name);
            if (loads.length === 1) throw new Error('offline');
        },
        answers: { [`GET ${JOBS}/old`]: () => ({ body: found('old') }) },
    });
    assert.equal(page.document.getElementById('route-lost').hidden, false);
    await page.press('#route-lost-retry');
    assert.equal(page.document.querySelectorAll('#route-result .trade-stop').length, 2);
    assert.deepEqual(loads, Array(2).fill('/js/traderoute/planner-results.js'));
});

test('a found route is shown again after a reload and can be saved', async () => {
    const page = await planner({
        work: kept(),
        answers: { [`GET ${JOBS}/old`]: () => ({ body: found('old') }) },
    });

    assert.equal(page.document.querySelectorAll('#route-result .trade-stop').length, 2);
    await page.press('[data-route-action="save"]');
    assert.deepEqual(page.did.opened, ['route-save-modal']);
    assert.equal(page.asked(`POST ${JOBS}/replan`).length, 0);
});

test('the save dialog says how many routes the member keeps', async () => {
    const page = await planner({
        work: kept(),
        answers: { [`GET ${JOBS}/old`]: () => ({ body: found('old') }) },
    });
    await page.press('[data-route-action="save"]');

    assert.equal(
        page.document.getElementById('route-save-count').textContent,
        'saved.places<2|50>',
    );
});

test('the dialog of a unit says how many routes each unit keeps and closes a full one', async () => {
    const target = (id, routes) => ({ unit: { id, name: id }, routes, limit: 100 });
    const page = await planner({
        work: kept(),
        answers: {
            [`GET ${JOBS}/old`]: () => ({ body: found('old') }),
            'GET /api/proxy/trade-routes/unit/targets': () => ({
                body: [target('alpha', 100), target('beta', 7)],
            }),
        },
    });
    await page.press('[data-route-action="unit"]');

    const options = page.document.querySelectorAll('#route-unit-unit option');
    assert.deepEqual(
        options.map((option) => [option.textContent, option.hasAttribute('disabled')]),
        [
            ['unit.option<alpha|100>', true],
            ['unit.option<beta|7>', false],
        ],
    );
    assert.equal(page.document.getElementById('route-unit-unit').value, 'beta');
});

test('a search ends the building stop by stop', async () => {
    const built = { ...REQUEST, startTerminalId: 'a' };
    const page = await planner({
        work: { draft: built, built },
        answers: { [`POST ${JOBS}/search`]: () => ({ status: 202, body: found('new') }) },
    });
    await page.press('#route-search');

    assert.equal(page.kept().built, null);
    assert.equal(page.document.getElementById('route-begin').hidden, true);
    assert.doesNotMatch(page.document.getElementById('route-result').textContent, /tab\.built/);
});

test('a route with its start alone can be neither saved nor shared', async () => {
    const built = { ...REQUEST, startTerminalId: 'a' };
    const page = await planner({ work: { draft: built, built } });
    const begun = page.document.getElementById('route-begin');

    assert.equal(begun.hidden, false);
    assert.ok(begun.querySelector('[aria-describedby="route-begin-hint"]').disabled);
    assert.ok(page.document.querySelector('[data-route-action]') === null);
});

const IN_THE_MISSION = '/api/proxy/missions/m1/trade-routes';
const PLACES = { routesVersion: 4, limit: 10, manageable: true };
const MISSION_ROUTE = { id: 'r1', name: 'Convoy', contentVersion: 1 };

/** Meets a changed route while updating it and asks for a new one beside it. */
async function savedAnew(source, answers) {
    const page = await planner({
        around: '<h2 id="route-conflict-modal-title"></h2>',
        work: kept({ source: { note: null, code: null, stored: 'before', ...source } }),
        answers: { [`GET ${JOBS}/old`]: () => ({ body: found('old') }), ...answers },
    });
    await page.press('[data-route-action="update"]');
    await page.press('#route-conflict-modal-save');
    return page;
}

/** Updates the route of a mission that answers with these routes. */
const savedAnewInMission = (mission, answers = {}) =>
    savedAnew(
        { ...MISSION_ROUTE, kind: 'mission', missionId: 'm1' },
        {
            [`PUT ${IN_THE_MISSION}/r1/content`]: () => ({ status: 409, body: {} }),
            [`GET ${IN_THE_MISSION}`]: () => mission,
            ...answers,
        },
    );

/** Sends the form of an open dialog. */
async function submit(page, id) {
    page.document.getElementById(id).fire('submit', { submitter: null });
    await settle();
}

test('a changed mission route gets a second one beside it, flown by the same units', async () => {
    const routes = [
        { ...MISSION_ROUTE, fleetSelected: true, ships: [{ unitId: 'u1' }, { unitId: 'u2' }] },
    ];
    const page = await savedAnewInMission(
        { body: { routes, routesVersion: 4, limit: 10, manageable: true } },
        {
            [`POST ${IN_THE_MISSION}`]: ({ name }) => ({
                body: { routes: [...routes, { id: 'r2', name, contentVersion: 0 }] },
            }),
        },
    );

    assert.equal(page.document.getElementById('route-save-name').value, 'Convoy');
    assert.equal(
        page.document.getElementById('route-save-count').textContent,
        'mission.places<1|10>',
    );
    assert.equal(
        page.document.getElementById('route-save-note-hint').textContent,
        'note.mission<{0}|{1}>',
    );
    await submit(page, 'route-save-form');

    assert.deepEqual(page.asked(`POST ${IN_THE_MISSION}`)[0].payload, {
        routesVersion: 4,
        source: { jobId: 'old', routeIndex: 0 },
        fleet: ['u1', 'u2'],
        name: 'Convoy',
        note: null,
    });
    const { source } = page.kept();
    assert.deepEqual([source.kind, source.id, source.missionId], ['mission', 'r2', 'm1']);
});

/** What a list tells of the found route, whose ships a mission lists one by one. */
const FIGURES = { title: SHOWN.title, stops: 2, ships: 1, profit: SHOWN.profit, seconds: 900 };
const FLOWN = { ...FIGURES, ships: [{ unitId: 'u1', shipTypeId: 'cutlass' }] };

/** What the member writes about the route they add. */
const NOTE = 'Fly together';

/** A mission whose list checks the version a further route names. */
const keepingMission = () => {
    const mission = { routes: [MISSION_ROUTE], routesVersion: 4, limit: 10, manageable: true };
    const add = ({ routesVersion, name, note = null }, content = FLOWN) => {
        if (routesVersion !== mission.routesVersion)
            return { status: 409, body: { code: 'OPTIMISTIC_LOCK' } };
        mission.routes = [
            ...mission.routes,
            { id: `r-${name}`, name, note, contentVersion: 0, ...content },
        ];
        mission.routesVersion += 1;
        return { body: mission };
    };
    return { mission, add };
};

/** Opens the dialog that adds a second route to a mission. */
async function addingToMission({ mission, add }, plan = SHOWN) {
    const page = await savedAnewInMission(null, {
        [`GET ${IN_THE_MISSION}`]: () => ({ body: mission }),
        [`POST ${IN_THE_MISSION}`]: add,
        [`GET ${IN_THE_MISSION}/r-For%20the%20mission`]: () => ({ body: { plan } }),
        [`GET ${IN_THE_MISSION}/late`]: () => ({ body: { plan } }),
    });
    const part = (name) => page.document.getElementById(`route-save-${name}`);
    part('name').value = 'For the mission';
    part('note').value = NOTE;
    return {
        page,
        part,
        notice: () => page.dialogNotice('route-save-modal'),
        sent: () => page.asked(`POST ${IN_THE_MISSION}`).map(({ payload }) => payload),
        reads: () => page.asked(`GET ${IN_THE_MISSION}`).length,
    };
}

test('a mission route is sent as it was shown, and again on the list of today', async () => {
    const backend = keepingMission();
    const { page, part, notice, sent, reads } = await addingToMission(backend);
    backend.add({ routesVersion: 4, name: 'Of a peer' });
    const before = reads();
    page.document.getElementById('route-save-form').fire('submit', { submitter: null });
    assert.deepEqual([sent().length, reads()], [1, before]);
    await settle();

    assert.equal(notice(), 'list.added<Of a peer|{1}>');
    assert.deepEqual([page.did.errors, page.did.reloads], [[], 0]);
    assert.equal(part('count').textContent, 'mission.places<2|10>');
    assert.deepEqual([part('name').value, part('note').value], ['For the mission', 'Fly together']);
    assert.ok(!page.did.closed.includes('route-save-modal'));

    await submit(page, 'route-save-form');
    assert.deepEqual(
        sent().map(({ routesVersion, name, note }) => [routesVersion, name, note]),
        [
            [4, 'For the mission', 'Fly together'],
            [5, 'For the mission', 'Fly together'],
        ],
    );
    assert.equal(backend.mission.routes.length, 3);
    assert.ok(page.did.closed.includes('route-save-modal'));
});

test('a route whose answer is lost counts as added once the mission shows it', async () => {
    for (const shownAtOnce of [true, false]) {
        const backend = keepingMission();
        const { page, notice, sent } = await addingToMission({
            mission: backend.mission,
            add: (payload) => {
                if (sent().length > 1) return backend.add(payload);
                if (shownAtOnce) backend.add(payload);
                return { status: 504 };
            },
        });
        await submit(page, 'route-save-form');
        if (!shownAtOnce) {
            assert.equal(notice(), 'store.unknown<{0}|{1}>');
            backend.add({ routesVersion: 4, name: 'Of a peer' });
            backend.mission.routes.push({
                id: 'late',
                name: 'For the mission',
                note: NOTE,
                ...FLOWN,
            });
            await submit(page, 'route-save-form');
            assert.deepEqual(
                sent().map(({ routesVersion }) => routesVersion),
                [4, 4],
            );
        }

        assert.ok(page.did.closed.includes('route-save-modal'));
        assert.deepEqual(page.did.successes, ['mission.added<{0}|{1}>']);
        assert.equal(page.kept().source.id, shownAtOnce ? 'r-For the mission' : 'late');
        assert.deepEqual([page.did.errors, page.did.muted], [[], []]);
    }
});

test('a route of the same name that holds something else is named, not taken for the sent one', async () => {
    const other = (extra) => ({ ...FLOWN, ...extra });
    const sold = (...trades) => route([stop('a', []), stop('b', trades)]);
    for (const [difference, content, plan] of [
        ['the note', other({ note: 'Of a peer' }), SHOWN],
        ['the stops', other({ title: 'a → c → b', stops: 3 }), SHOWN],
        ['the profit', other({ profit: 1 }), SHOWN],
        ['the duration', other({ seconds: 901 }), SHOWN],
        ['a job of a stop', FLOWN, sold(trade('SALE'))],
        ['the ship', other({ ships: [{ unitId: 'u1', shipTypeId: 'hull' }] }), SHOWN],
    ]) {
        const backend = keepingMission();
        const { page, part, notice } = await addingToMission(
            {
                mission: backend.mission,
                add: (payload) => {
                    backend.add(payload, content);
                    return { status: 504 };
                },
            },
            plan,
        );
        await submit(page, 'route-save-form');

        assert.equal(notice(), 'list.added<For the mission|{1}>', difference);
        assert.equal(part('name').value, 'For the mission');
        assert.equal(part('note').value, NOTE);
        assert.ok(!page.did.closed.includes('route-save-modal'));
        assert.deepEqual(page.did.successes, []);
        assert.equal(page.kept().source.id, 'r1');
    }
});

test('a refused route is not added because a peer added the same one', async () => {
    const backend = keepingMission();
    const { page, notice } = await addingToMission(backend);
    backend.add({ routesVersion: 4, name: 'For the mission', note: NOTE });
    await submit(page, 'route-save-form');

    assert.equal(notice(), 'list.added<For the mission|{1}>');
    assert.deepEqual(page.did.successes, []);
});

test('a closed dialog still finds out what became of a request without an answer', async () => {
    for (const [answer, successes, message, source] of [
        ['stored', ['mission.added<{0}|{1}>'], null, 'r-For the mission'],
        ['unreadable', [], 'store.unknown<{0}|{1}>', 'r1'],
        ['missing', [], 'mission.changed.closed<{0}|{1}>', 'r1'],
    ]) {
        const backend = keepingMission();
        const again = later();
        const { page, sent } = await addingToMission({
            mission: backend.mission,
            add: () => (sent().length > 1 ? again.answer : { status: 504 }),
        });
        await submit(page, 'route-save-form');
        await submit(page, 'route-save-form');
        page.dismiss('route-save-modal');
        if (answer === 'stored') {
            backend.add({ routesVersion: 4, name: 'For the mission', note: NOTE });
        }
        if (answer === 'unreadable') {
            page.answers[`GET ${IN_THE_MISSION}`] = () => ({ status: 504 });
        }
        await again.arrive({ status: 409, body: { code: 'OPTIMISTIC_LOCK' } });

        assert.deepEqual(page.did.successes, successes, answer);
        assert.equal(page.notice(), message, answer);
        assert.deepEqual([page.did.errors, page.did.muted], [[], []]);
        assert.equal(page.kept().source.id, source, answer);
    }
});

test('the dialog names every route that is new since it opened, until it opens again', async () => {
    const backend = keepingMission();
    const { page, notice } = await addingToMission(backend);
    backend.add({ routesVersion: 4, name: 'First' });
    await submit(page, 'route-save-form');
    backend.add({ routesVersion: 5, name: 'Second' });
    await submit(page, 'route-save-form');
    assert.equal(notice(), 'list.added<First, Second|{1}>');

    backend.add({ routesVersion: 6, name: 'Third' });
    page.answers[`GET ${IN_THE_MISSION}`] = () => ({ status: 503 });
    await submit(page, 'route-save-form');
    assert.equal(notice(), 'list.added<First, Second|{1}>');

    page.dismiss('route-save-modal');
    await page.press('[data-route-action="save"]');
    assert.equal(notice(), null);
});

test('a slow second look at the mission leaves the dialog of the own list alone', async () => {
    const backend = keepingMission();
    const { page, part, sent } = await addingToMission(backend);
    backend.add({ routesVersion: 4, name: 'Of a peer' });
    const read = later();
    page.answers[`GET ${IN_THE_MISSION}`] = () => read.answer;
    await submit(page, 'route-save-form');
    page.dismiss('route-save-modal');
    await page.press('[data-route-action="save"]');
    part('name').value = 'My own';
    await read.arrive({ body: backend.mission });

    assert.equal(part('count').textContent, 'saved.places<2|50>');
    await submit(page, 'route-save-form');
    assert.deepEqual(
        sent().map(({ name }) => name),
        ['For the mission'],
    );
    assert.equal(page.asked('POST /api/proxy/trade-routes/saved')[0].payload.name, 'My own');
});

test('a dialog closed while its route is sent changes nothing of the next one', async () => {
    for (const refused of [false, true]) {
        const backend = keepingMission();
        const send = later();
        const { page, part, reads } = await addingToMission({
            mission: backend.mission,
            add: () => send.answer,
        });
        await submit(page, 'route-save-form');
        page.dismiss('route-save-modal');
        await page.press('[data-route-action="save"]');
        const before = [page.did.closed.length, reads()];
        await send.arrive(backend.add({ routesVersion: refused ? 3 : 4, name: 'For the mission' }));

        assert.deepEqual([page.did.closed.length, reads()], before);
        assert.equal(part('count').textContent, 'saved.places<2|50>');
        assert.equal(page.notice(), refused ? 'mission.changed.closed<{0}|{1}>' : null);
        assert.deepEqual(page.did.errors, []);
        assert.equal(page.kept().source.id, refused ? 'r1' : 'r-For the mission');
    }
});

const TARGETS = { body: [{ unit: { id: 'alpha', name: 'Alpha' }, routes: 1, limit: 100 }] };

/** The lists a member adds a route to on their own, each with the way to its dialog. */
const OWN_LISTS = [
    ['saved', 'save', '/api/proxy/trade-routes/saved', '/api/proxy/trade-routes/saved'],
    [
        'unit',
        'unit',
        '/api/proxy/trade-routes/unit',
        '/api/proxy/trade-routes/unit?orgUnitId=alpha',
    ],
];

/** Opens the dialog that adds the found route to one of these lists, which the test changes. */
async function addingToList([kind, action, url, listed], { add, lines }) {
    const page = await planner({
        work: kept({ source: { ...SAVED, kind, manageable: true } }),
        answers: {
            [`GET ${JOBS}/old`]: () => ({ body: found('old') }),
            'GET /api/proxy/trade-routes/unit/targets': () => TARGETS,
            [`GET ${listed}`]: () => ({ body: lines }),
            [`POST ${url}`]: add,
        },
    });
    await page.press(`[data-route-action="${action}"]`);
    const id = kind === 'saved' ? 'route-save' : 'route-unit';
    page.document.getElementById(`${id}-name`).value = 'Gold';
    return {
        page,
        listed: `GET ${listed}`,
        send: () => submit(page, `${id}-form`),
        sent: () => page.asked(`POST ${url}`).length,
        notice: () => page.dialogNotice(`${id}-modal`),
        isOpen: () => !page.did.closed.includes(`${id}-modal`),
    };
}

/** A route of a list that the member added, the found one unless told otherwise. */
const line = (id, extra = {}) => ({
    id,
    name: 'Gold',
    note: null,
    own: true,
    ...FIGURES,
    ...extra,
});

for (const list of OWN_LISTS) {
    const [kind] = list;

    test(`a ${kind} route whose answer is lost counts as added once the list shows it`, async () => {
        for (const shownAtOnce of [true, false]) {
            const lines = [line('before')];
            const add = () => {
                if (shownAtOnce) lines.push(line('mine'));
                return { status: 504 };
            };
            const { page, send, sent, notice, isOpen } = await addingToList(list, { add, lines });
            await send();
            if (!shownAtOnce) {
                assert.equal(notice(), 'store.unknown<{0}|{1}>');
                assert.equal(isOpen(), true);
                lines.push(line('mine'));
                await send();
            }

            assert.equal(sent(), 1);
            assert.equal(isOpen(), false);
            assert.deepEqual(page.did.successes, [`${kind}.done<{0}|{1}>`]);
            assert.deepEqual([page.did.errors, page.did.muted], [[], []]);
            assert.deepEqual([page.kept().source.kind, page.kept().source.id], [kind, 'mine']);
        }
    });

    test(`a ${kind} route that only looks like the sent one is named before it is sent again`, async () => {
        const lines = [];
        const { page, send, sent, notice, isOpen } = await addingToList(list, {
            add: () => {
                lines.push(line('other', { profit: 1 }));
                return { status: 504 };
            },
            lines,
        });
        await send();
        assert.equal(notice(), 'list.added<Gold|{1}>');
        lines.push(line('next', { name: 'Silver' }));
        await send();
        assert.equal(notice(), 'list.added<Gold, Silver|{1}>');
        assert.deepEqual([sent(), isOpen(), page.did.successes], [1, true, []]);

        await send();
        assert.equal(sent(), 2);
    });

    test(`a ${kind} route is not sent twice while nobody can tell whether it is there`, async () => {
        const { page, listed, send, sent, notice } = await addingToList(list, {
            add: () => ({ status: 504 }),
            lines: [],
        });
        page.answers[listed] = () => ({ status: 504 });
        await send();
        await send();

        assert.equal(notice(), 'store.unknown<{0}|{1}>');
        assert.equal(sent(), 1);
    });

    test(`a ${kind} route on a list nobody read before is named, not taken for the sent one`, async () => {
        const lines = [];
        const first = later();
        const opened = addingToList(list, { add: () => ({ status: 504 }), lines });
        const { page, listed, send, notice } = await opened;
        page.dismiss(kind === 'saved' ? 'route-save-modal' : 'route-unit-modal');
        page.answers[listed] = () => first.answer;
        await page.press(`[data-route-action="${list[1]}"]`);
        const id = kind === 'saved' ? 'route-save' : 'route-unit';
        page.document.getElementById(`${id}-name`).value = 'Gold';
        lines.push(line('any'));
        page.answers[listed] = () => ({ body: lines });
        await send();
        await first.arrive({ body: [] });
        assert.equal(notice(), 'list.added<Gold|{1}>');

        await send();
        assert.equal(notice(), 'list.added<Gold|{1}>');
        assert.deepEqual(page.did.successes, []);
    });
}

test('a route a peer added to the unit is no route of the member', async () => {
    const lines = [];
    const { page, send, notice } = await addingToList(OWN_LISTS[1], {
        add: () => {
            lines.push(line('peer', { own: false }));
            return { status: 504 };
        },
        lines,
    });
    await send();

    assert.equal(notice(), 'store.unknown<{0}|{1}>');
    assert.deepEqual(page.did.successes, []);
});

for (const [kind, action, form, url, body] of [
    ['saved', 'save', 'route-save', '/api/proxy/trade-routes/saved', { id: 'r2' }],
    ['unit', 'unit', 'route-unit', '/api/proxy/trade-routes/unit', { id: 'r2' }],
    ['mission', 'update', 'route-save', IN_THE_MISSION, { routes: [{ id: 'r2' }] }],
]) {
    test(`a ${kind} route stored late is no source of the route that shows by then`, async () => {
        for (const [meanwhile, source] of [
            [null, 'r2'],
            ['[data-route-edit="down"]', 'r1'],
            ['#route-search', undefined],
        ]) {
            const send = later();
            const answers = {
                'GET /api/proxy/trade-routes/unit/targets': () => TARGETS,
                [`GET ${JOBS}/new`]: () => ({ body: found('new') }),
                [`POST ${JOBS}/search`]: () => ({ status: 202, body: found('new') }),
                [`POST ${JOBS}/replan`]: () => ({
                    status: 202,
                    body: found('new', { kind: 'REPLAN' }),
                }),
                [`POST ${url}`]: () => send.answer,
            };
            const page =
                kind === 'mission'
                    ? await savedAnewInMission({ body: { routes: [], ...PLACES } }, answers)
                    : await planner({
                          work: kept({ source: { ...SAVED, kind, manageable: true } }),
                          answers: {
                              ...answers,
                              [`GET ${JOBS}/old`]: () => ({ body: found('old') }),
                          },
                      });
            if (kind !== 'mission') await page.press(`[data-route-action="${action}"]`);
            await submit(page, `${form}-form`);
            page.dismiss(`${form}-modal`);
            if (meanwhile) await page.press(meanwhile);
            await send.arrive({ body });

            assert.equal(page.asked(`POST ${url}`).length, 1);
            assert.equal(page.kept().source?.id, source);
        }
    });
}

test('a route updated late is no source of the route that shows by then', async () => {
    const send = later();
    const page = await planner({
        work: kept({ source: { ...SAVED, kind: 'saved', stored: 'before' } }),
        answers: {
            [`GET ${JOBS}/old`]: () => ({ body: found('old') }),
            [`GET ${JOBS}/new`]: () => ({ body: found('new') }),
            [`POST ${JOBS}/search`]: () => ({ status: 202, body: found('new') }),
            'PUT /api/proxy/trade-routes/saved/r1/content': () => send.answer,
        },
    });
    await page.press('[data-route-action="update"]');
    await page.press('#route-search');
    await send.arrive({ body: { ...SAVED, contentVersion: 2 } });

    assert.equal(page.asked('PUT /api/proxy/trade-routes/saved/r1/content').length, 1);
    assert.equal(page.kept().source, null);
});

test('an update refused late asks nothing about the route that shows by then', async () => {
    const send = later();
    const page = await planner({
        work: kept({ source: { ...SAVED, kind: 'saved', stored: 'before' } }),
        answers: {
            [`GET ${JOBS}/old`]: () => ({ body: found('old') }),
            [`GET ${JOBS}/new`]: () => ({ body: found('new') }),
            [`POST ${JOBS}/search`]: () => ({ status: 202, body: found('new') }),
            'PUT /api/proxy/trade-routes/saved/r1/content': () => send.answer,
        },
    });
    await page.press('[data-route-action="update"]');
    await page.press('#route-search');
    await send.arrive({ status: 409, body: { code: 'OPTIMISTIC_LOCK' } });

    assert.deepEqual(page.did.opened, []);
    assert.deepEqual(page.did.errors, ['update.failed<{0}|{1}>']);
});

for (const [name, lostAnswer] of [
    ['no connection', { status: 0 }],
    ['500', { status: 500 }],
    ['502', { status: 502 }],
    ['504', { status: 504 }],
    ['503 of the edge', EDGE],
    ['503 of the application', { status: 503 }],
]) {
    test(`a write without an answer (${name}) does not claim that nothing was stored`, async () => {
        const lost = () => ({ ...lostAnswer, body: { detail: 'try again' } });
        const page = await planner({
            work: kept({ source: { ...SAVED, kind: 'saved', stored: 'before' } }),
            answers: {
                [`GET ${JOBS}/old`]: () => ({ body: found('old') }),
                'GET /api/proxy/trade-routes/unit/targets': () => TARGETS,
                'POST /api/proxy/trade-routes/saved': lost,
                'POST /api/proxy/trade-routes/unit': lost,
                'POST /api/proxy/trade-routes/shared': lost,
                'PUT /api/proxy/trade-routes/saved/r1/content': lost,
            },
        });
        for (const [action, form, text] of [
            ['save', 'route-save', 'store.unknown<{0}|{1}>'],
            ['unit', 'route-unit', 'store.unknown<{0}|{1}>'],
            ['share', 'route-share', 'lost<{0}|{1}>'],
        ]) {
            await page.press(`[data-route-action="${action}"]`);
            await submit(page, `${form}-form`);
            assert.equal(page.dialogNotice(`${form}-modal`), text, action);
        }
        await page.press('[data-route-action="update"]');
        assert.equal(page.notice(), 'store.unknown<{0}|{1}>');
        assert.deepEqual([page.did.errors, page.did.muted, page.did.closed], [[], [], []]);
    });
}

test('a further write empties the line of the page, and a refusal is told as one', async () => {
    const page = await planner({
        work: kept({ source: { ...SAVED, kind: 'saved', stored: 'before' } }),
        answers: {
            [`GET ${JOBS}/old`]: () => ({ body: found('old') }),
            'PUT /api/proxy/trade-routes/saved/r1/content': () => ({ status: 504 }),
        },
    });
    await page.press('[data-route-action="update"]');
    assert.equal(page.notice(), 'store.unknown<{0}|{1}>');

    page.answers['PUT /api/proxy/trade-routes/saved/r1/content'] = () => ({
        status: 400,
        body: { detail: 'refused' },
    });
    await page.press('[data-route-action="update"]');
    assert.equal(page.notice(), null);
    assert.deepEqual(page.did.errors, ['refused']);
});

test('a route a unit took late leaves the dialog of another one open', async () => {
    const send = later();
    const page = await planner({
        work: kept(),
        answers: {
            [`GET ${JOBS}/old`]: () => ({ body: found('old') }),
            'GET /api/proxy/trade-routes/unit/targets': () => TARGETS,
            'POST /api/proxy/trade-routes/unit': () => send.answer,
        },
    });
    await page.press('[data-route-action="unit"]');
    await submit(page, 'route-unit-form');
    page.dismiss('route-unit-modal');
    await page.press('[data-route-action="unit"]');
    await send.arrive({ body: { id: 'r3', name: 'For Alpha', contentVersion: 0 } });

    assert.equal(page.asked('POST /api/proxy/trade-routes/unit').length, 1);
    assert.deepEqual(page.did.closed, ['route-unit-modal']);
});

test('the code of a share never shows in the dialog of another one', async () => {
    const send = later();
    const page = await planner({
        work: kept(),
        answers: {
            [`GET ${JOBS}/old`]: () => ({ body: found('old') }),
            'POST /api/proxy/trade-routes/shared': () => send.answer,
        },
    });
    await page.press('[data-route-action="share"]');
    await submit(page, 'route-share-form');
    assert.match(page.dialogNotice('route-share-modal'), /^share\.running/);
    page.dismiss('route-share-modal');
    await page.press('[data-route-action="share"]');
    await send.arrive({ body: { id: 's', code: 'ABC' } });

    assert.equal(page.document.getElementById('route-share-form').hidden, false);
    assert.equal(page.document.getElementById('route-share-done').hidden, true);
    assert.deepEqual(page.did.successes, ['share.done<{0}|{1}>']);
});

test('a mission that takes no further route leaves the own list to save it in', async () => {
    const refusing = [
        { body: { routes: [MISSION_ROUTE], limit: 1, manageable: true } },
        { body: { routes: [MISSION_ROUTE], limit: 10, manageable: false } },
        { body: { routes: [MISSION_ROUTE], limit: 10, manageable: true, frozen: true } },
        { status: 403, body: { code: 'FORBIDDEN' } },
    ];
    for (const mission of refusing) {
        const page = await savedAnewInMission(mission);
        await submit(page, 'route-save-form');

        assert.equal(page.asked(`POST ${IN_THE_MISSION}`).length, 0);
        assert.equal(page.asked('POST /api/proxy/trade-routes/saved').length, 1);
    }
});

test('a changed unit route goes beside it while its unit has a place, else to the own ones', async () => {
    const anew = (targets) =>
        savedAnew(
            {
                kind: 'unit',
                id: 'r1',
                name: 'Ore',
                contentVersion: 1,
                unitId: 'alpha',
                manageable: true,
            },
            {
                'PUT /api/proxy/trade-routes/unit/r1/content': () => ({ status: 409, body: {} }),
                'GET /api/proxy/trade-routes/unit/targets': () => ({ body: targets }),
            },
        );
    const target = (id, routes) => ({ unit: { id, name: id }, routes, limit: 100 });

    const beside = await anew([target('beta', 1), target('alpha', 7)]);
    assert.equal(beside.did.opened.at(-1), 'route-unit-modal');
    assert.equal(beside.document.getElementById('route-unit-unit').value, 'alpha');

    const full = await anew([target('beta', 1), target('alpha', 100)]);
    assert.equal(full.did.opened.at(-1), 'route-save-modal');
});

test('editing a route asks for computations only', async () => {
    const page = await planner({
        work: kept(),
        answers: {
            [`GET ${JOBS}/old`]: () => ({ body: found('old') }),
            [`POST ${JOBS}/replan`]: () => ({
                status: 202,
                body: found('new', { kind: 'REPLAN' }),
            }),
        },
    });
    await page.press('[data-route-edit="pin"]');
    await page.press('[data-route-edit="down"]');
    await page.press('[data-route-edit="undo"]');

    const written = page.did.asked.filter(({ call }) => !call.startsWith('GET '));
    assert.equal(written.length, 1);
    assert.ok(written.every(({ call }) => call.startsWith(`POST ${JOBS}/`)));
});

for (const [action, modal] of [
    ['save', 'route-save-modal'],
    ['share', 'route-share-modal'],
]) {
    test(`an expired route is planned anew before the member can ${action} it`, async () => {
        const page = await planner({
            work: kept({ draft: { ...REQUEST, maxStops: 5 } }),
            answers: {
                [`GET ${JOBS}/old`]: () => EXPIRED,
                [`POST ${JOBS}/replan`]: ({ edit }) =>
                    edit.base ? EXPIRED : { status: 202, body: found('new', { kind: 'REPLAN' }) },
                'POST /api/proxy/trade-routes/saved': () => ({ body: SAVED }),
                'POST /api/proxy/trade-routes/shared': () => ({ body: { id: 's', code: 'ABC' } }),
            },
        });
        await page.press(`[data-route-action="${action}"]`);

        const { edit } = page.asked(`POST ${JOBS}/replan`).at(-1).payload;
        assert.equal(edit.base, undefined);
        assert.equal(edit.request.maxStops, 3);
        assert.deepEqual(
            edit.stops.map(({ terminalId }) => terminalId),
            ['a', 'b'],
        );
        assert.deepEqual(page.did.opened, [modal]);
        page.document.getElementById(`route-${action}-form`).fire('submit', { submitter: null });
        await settle();
        const stored = page.did.asked.find(({ call }) =>
            call.startsWith('POST /api/proxy/trade-routes/s'),
        );
        assert.deepEqual(stored.payload.source, { jobId: 'new', routeIndex: 0 });
    });
}

/** Opens the planner on a found route and lets the member send the share dialog. */
async function shareWith(answers) {
    const page = await planner({
        work: kept(),
        answers: { [`GET ${JOBS}/old`]: () => ({ body: found('old') }), ...answers },
    });
    const form = page.document.getElementById('route-share-form');
    const shows = (id) => page.document.getElementById(`route-share-${id}`).hidden === false;
    const open = () => page.press('[data-route-action="share"]');
    const send = async () => {
        form.fire('submit', { submitter: null });
        await settle();
    };
    await open();
    await send();
    return { ...page, shows, open, send };
}

test('a member who may not share reads why in place of the form', async () => {
    const page = await shareWith({
        'POST /api/proxy/trade-routes/shared': () => ({
            status: 409,
            body: { code: 'SHARING_BANNED', detail: 'banned' },
        }),
    });

    assert.deepEqual([page.shows('form'), page.shows('done')], [false, false]);
    assert.equal(page.shows('banned'), true);
    assert.deepEqual([page.did.errors, page.did.closed], [[], []]);
    assert.ok(
        page.document.activeElement === page.document.getElementById('route-share-banned-close'),
    );
});

test('once the ban has ended the dialog shares again', async () => {
    let banned = true;
    const page = await shareWith({
        'POST /api/proxy/trade-routes/shared': () =>
            banned
                ? { status: 409, body: { code: 'SHARING_BANNED' } }
                : { body: { id: 's', code: 'ABC' } },
    });
    banned = false;
    await page.open();
    assert.deepEqual(['form', 'done', 'banned'].filter(page.shows), ['form']);

    await page.send();
    assert.deepEqual(['form', 'done', 'banned'].filter(page.shows), ['done']);
});

test('any other refusal leaves the form of the share dialog open', async () => {
    const page = await shareWith({
        'POST /api/proxy/trade-routes/shared': () => ({
            status: 409,
            body: { code: 'TRADE_ROUTE_BASE_NOT_USABLE', detail: 'not usable' },
        }),
    });

    assert.deepEqual([page.shows('form'), page.shows('banned')], [true, false]);
    assert.equal(page.did.errors.length, 1);
});

test('other ways for a trade of an expired route wait until it is planned anew', async () => {
    const mark = { terminalId: 'a', commodityId: 'gold', side: 'PURCHASE', remainingScu: 3 };
    const marked = route([stop('a', []), stop('b', [])], { marks: [mark] });
    const page = await planner({
        work: kept({ job: found('old', { result: { routes: [marked] } }) }),
        answers: {
            [`GET ${JOBS}/old`]: () => ({ body: found('old', { result: { routes: [marked] } }) }),
            [`POST ${JOBS}/alternatives`]: () => EXPIRED,
            [`POST ${JOBS}/replan`]: ({ edit }) =>
                edit.base ? EXPIRED : { status: 202, body: found('new', { kind: 'REPLAN' }) },
        },
    });
    await page.press('[data-route-edit="alternatives"]');

    assert.equal(page.asked(`POST ${JOBS}/replan`)[0].payload.edit.base, undefined);
    assert.deepEqual(page.did.closed, ['route-other-way-modal']);
});

test('a renewed route says what became of its cargo and its figures', async () => {
    const trade = (scu, price) => ({
        side: 'PURCHASE',
        commodityId: 'gold',
        commodityName: 'Gold',
        scu,
        price,
    });
    const before = route([stop('a', [trade(10, 5)]), stop('b', [])], { profit: 1000 });
    const after = route([stop('a', [trade(4, 6)]), stop('b', [])], { profit: 400 });
    const page = await planner({
        work: kept({ job: found('old', { result: { routes: [before] } }) }),
        answers: {
            [`GET ${JOBS}/old`]: () => EXPIRED,
            [`POST ${JOBS}/replan`]: ({ edit }) =>
                edit.base
                    ? EXPIRED
                    : { status: 202, body: found('new', { result: { routes: [after] } }) },
        },
    });
    await page.press('[data-route-action="save"]');

    const shown = page.document.getElementById('route-result').textContent;
    assert.match(shown, /before<1\.000 aUEC/);
    assert.match(shown, /before<10 SCU/);
});

test('a new search takes the name of an opened route away, and the route opens again', async () => {
    const opening = {
        [`GET ${JOBS}/search`]: () => ({ body: found('search') }),
        [`POST ${JOBS}/search`]: () => ({ status: 202, body: found('search') }),
        'POST /api/proxy/trade-routes/saved/r1/open': () => ({
            status: 202,
            body: {
                job: found('open', { result: { routes: [SHOWN], deviations: {} } }),
                route: SAVED,
            },
        }),
    };
    const page = await planner({ data: { savedRoute: 'r1' }, answers: opening });
    assert.match(page.document.getElementById('route-source').textContent, /Saved gold/);
    assert.deepEqual(page.did.addresses, ['/trade-routes']);

    await page.press('#route-search');
    assert.equal(page.kept().source, null);
    assert.equal(page.document.getElementById('route-source').hidden, true);
    await page.press('[data-route-action="share"]');
    assert.equal(page.document.getElementById('route-share-name').value, SHOWN.title);

    const again = await planner({
        data: { savedRoute: 'r1' },
        answers: opening,
        work: page.kept(),
    });
    assert.equal(again.asked('POST /api/proxy/trade-routes/saved/r1/open').length, 1);
});

test('an opened saved route is searched around its fixed stops', async () => {
    const stored = route([{ ...stop('a', []), pinned: true }, stop('b', [])]);
    const page = await planner({
        data: { savedRoute: 'r1' },
        answers: {
            'POST /api/proxy/trade-routes/saved/r1/open': () => ({
                status: 202,
                body: { job: found('open', { result: { routes: [stored] } }), route: SAVED },
            }),
            [`POST ${JOBS}/optimise`]: () => ({ status: 202, body: found('better') }),
        },
    });
    await page.press('[data-route-action="optimise"]');

    const { edit } = page.asked(`POST ${JOBS}/optimise`)[0].payload;
    assert.deepEqual(edit.base, { jobId: 'open', routeIndex: 0 });
    assert.deepEqual(
        edit.stops.map(({ terminalId, pinned }) => [terminalId, pinned]),
        [
            ['a', true],
            ['b', false],
        ],
    );
});

test('after a reload the member can start an aborted search again', async () => {
    const page = await planner({
        work: kept({ job: found('old', { status: 'ABORTED', result: null }) }),
        answers: { [`POST ${JOBS}/search`]: () => ({ status: 202, body: found('new') }) },
    });
    await page.press('[data-route-retry]');

    assert.equal(page.asked(`POST ${JOBS}/search`)[0].payload.maxStops, 3);
    assert.equal(page.kept().job.id, 'new');
});

test('a refused search leaves the running one on the page', async () => {
    const running = found('old', { status: 'RUNNING', result: null });
    const page = await planner({
        work: kept({ job: running }),
        answers: {
            [`GET ${JOBS}/old`]: () => ({ body: running }),
            [`POST ${JOBS}/search`]: () => ({
                status: 429,
                body: { code: 'TRADE_ROUTE_BUDGET_EXCEEDED', detail: 'too many' },
                headers: { 'Retry-After': '9' },
            }),
        },
    });
    const reads = page.asked(`GET ${JOBS}/old`).length;
    await page.press('#route-search');

    assert.ok(page.asked(`GET ${JOBS}/old`).length > reads);
    assert.match(page.document.getElementById('route-status').textContent, /phase\./);
    assert.match(page.did.errors.join(), /status\.budget/);
});

test('an opened route leaves the values the member keeps for the form alone', async () => {
    const own = { ...REQUEST, maxStops: 5 };
    const page = await planner({
        form: own,
        data: { savedRoute: 'r1' },
        answers: {
            'POST /api/proxy/trade-routes/saved/r1/open': () => ({
                status: 202,
                body: { job: found('open'), route: SAVED },
            }),
        },
    });
    const flag = page.document.querySelector('[data-route-flag="places.refuellingOnly"]');
    flag.checked = true;
    flag.fire('change');

    assert.equal(page.form().maxStops, 5);
    assert.equal(page.kept().draft.maxStops, 3);
});

test('the save dialog opens although the number of saved routes cannot be read', async () => {
    const page = await planner({
        work: kept(),
        answers: {
            [`GET ${JOBS}/old`]: () => ({ body: found('old') }),
            'GET /api/proxy/trade-routes/saved': () => ({ status: 502 }),
        },
    });
    await page.press('[data-route-action="save"]');

    assert.deepEqual(page.did.opened, ['route-save-modal']);
    assert.equal(page.document.getElementById('route-save-count').textContent, '');
});

test('a route of an older data version says so after a reload', async () => {
    const page = await planner({
        work: kept({
            job: found('old', {
                result: { routes: [SHOWN], dataVersion: 'v0', dataAt: '2026-01-01T10:00:00Z' },
            }),
        }),
    });
    const same = await planner({
        work: kept({ job: found('old', { result: { routes: [SHOWN], dataVersion: 'v1' } }) }),
    });

    assert.equal(page.document.getElementById('route-news').hidden, false);
    assert.equal(same.document.getElementById('route-news').hidden, true);
});

test('new prices show the hint on an open route and leave the route alone', async () => {
    const page = await planner({ work: kept() });
    const shown = page.document.getElementById('route-result').textContent;
    const asked = page.did.asked.length;
    assert.equal(page.document.getElementById('route-news').hidden, true);

    page.did.topics['traderoutes-data'].onChanged();
    await settle();

    assert.equal(page.document.getElementById('route-news').hidden, false);
    assert.equal(page.document.getElementById('route-result').textContent, shown);
    assert.equal(page.did.asked.length, asked);
});

test('new prices that arrive during a search show a locked button', async () => {
    const page = await planner({
        work: kept(),
        answers: { [`POST ${JOBS}/search`]: () => later().answer },
    });
    await page.press('#route-search');
    page.did.topics['traderoutes-data'].onChanged();
    await settle();

    assert.equal(page.document.querySelector('[data-route-check]').disabled, true);
});

test('the button about new prices is locked during a search, like the edits', async () => {
    const search = later();
    const page = await planner({
        work: kept(),
        answers: { [`POST ${JOBS}/search`]: () => search.answer },
    });
    const button = () => {
        const check = page.document.querySelector('[data-route-check]');
        return [check.disabled, check.getAttribute('title')];
    };
    page.did.topics['traderoutes-data'].onChanged();
    await settle();
    const before = button();
    await page.press('#route-search');
    const during = button();
    await search.arrive({ status: 429, body: {} });

    assert.deepEqual(
        [before, during, button()],
        [
            [false, null],
            [true, 'edit.locked<{0}|{1}>'],
            [false, null],
        ],
    );
});

test('the hint about another request hands its focus to the status line when it hides', async () => {
    const search = later();
    const page = await planner({
        work: kept({ draft: { ...REQUEST, maxStops: 2 } }),
        answers: { [`POST ${JOBS}/search`]: () => search.answer },
    });
    page.document.querySelector('[data-route-changed="search"]').focus();
    await page.press('[data-route-changed="search"]');

    assert.equal(page.document.getElementById('route-changed').hidden, true);
    await search.arrive({
        status: 202,
        body: { ...found('new'), status: 'RUNNING', result: null },
    });
    assert.equal(page.document.activeElement?.id, 'route-status');
});
for (const agrees of [false, true]) {
    test(`a new search discards edits and a longer route only when the member agrees: ${agrees}`, async () => {
        const body = found('old', { result: { routes: [TWO_BUYS] } });
        const page = await planner({
            agrees,
            work: kept({ draft: { ...REQUEST, maxStops: 2 }, job: body }),
            answers: {
                [`GET ${JOBS}/old`]: () => ({ body }),
                [`POST ${JOBS}/search`]: () => ({ status: 202, body: found('new') }),
            },
        });
        await page.press('[data-route-edit="pin"][data-stop="1"]');
        await page.press('#route-search');

        assert.equal(page.did.questions.length, 1);
        assert.match(page.did.questions[0], /discard\.edits.*discard\.stops<3\|2>/);
        assert.equal(page.asked(`POST ${JOBS}/search`).length, agrees ? 1 : 0);
        assert.equal(page.kept().job.id, agrees ? 'new' : 'old');
        assert.equal(Object.keys(page.kept().edits).length, agrees ? 0 : 1);
    });
}

for (const way of ['reload', 'save']) {
    test(`a changed route is not settled by "${way}" once another route shows`, async () => {
        const search = later();
        const saved = '/api/proxy/trade-routes/saved';
        const page = await planner({
            around: '<h2 id="route-conflict-modal-title"></h2>',
            work: kept({ source: { ...SAVED, kind: 'saved', stored: 'before' } }),
            answers: {
                [`GET ${JOBS}/old`]: () => ({ body: found('old') }),
                [`PUT ${saved}/r1/content`]: () => ({ status: 409, body: {} }),
                [`POST ${JOBS}/search`]: () => search.answer,
            },
        });
        await page.press('[data-route-action="update"]');
        await page.press('#route-search');
        await search.arrive({ status: 202, body: found('new') });
        const asked = page.did.asked.length;
        await page.press(`#route-conflict-modal-${way}`);

        assert.deepEqual(page.did.opened, ['route-conflict-modal']);
        assert.deepEqual(page.did.asked.slice(asked), []);
        assert.deepEqual(page.did.errors, ['route.changed<{0}|{1}>']);
        assert.equal(page.kept().job.id, 'new');
    });
}

test('a mark reports nothing until the member reports it', async () => {
    const body = found('old', { result: { routes: [TWO_BUYS] } });
    const report = 'POST /api/proxy/trade-routes/ratings';
    const page = await planner({
        work: kept({ job: body }),
        answers: {
            [`GET ${JOBS}/old`]: () => ({ body }),
            [`POST ${JOBS}/replan`]: () => ({ status: 202, body: { ...body, id: 'marked' } }),
            [report]: () => ({ status: 201 }),
        },
    });
    await page.press('[data-route-edit="mark"][data-stop="0"]');
    page.document.getElementById('route-mark-form').fire('submit', { submitter: null });
    await settle();
    assert.equal(page.did.opened.at(-1), 'route-other-way-modal');
    assert.equal(page.asked(report).length, 0);

    await page.press('#route-other-way-report [data-rating-value="0"]');
    assert.equal(page.asked(report).length, 1);
});

test('a result whose prices nobody dates says so instead of a time', async () => {
    const undated = found('old', { result: { routes: [SHOWN], dataVersion: 'v0' } });
    const page = await planner({ work: kept({ job: undated }) });

    assert.match(page.document.getElementById('route-status').textContent, /data\.unknown/);
    assert.match(page.document.getElementById('route-news').textContent, /news\.undated/);
});

test('counting on and a drawn route leave the focus and an opened part alone', async () => {
    const running = found('old', {
        status: 'RUNNING',
        startedAt: new Date().toISOString(),
        ships: [{ shipTypeId: 'cutlass' }, { shipTypeId: 'cutlass' }],
    });
    const page = await planner({
        work: kept({ job: running }),
        answers: { [`GET ${JOBS}/old`]: () => ({ body: running }) },
    });
    const stopButton = page.document.querySelector('[data-route-stop]');
    const ships = page.document.querySelector('.route-per-ship');
    ships.open = true;
    stopButton.focus();
    for (const timer of page.did.timers.filter(Boolean)) timer.run();
    await settle();

    assert.ok(page.document.activeElement === stopButton);
    assert.ok(page.document.querySelector('.route-per-ship') === ships);
    assert.equal(ships.open, true);
});

test('the counted seconds are not read out', async () => {
    const running = found('old', { status: 'RUNNING', startedAt: new Date().toISOString() });
    const page = await planner({
        work: kept({ job: running }),
        answers: { [`GET ${JOBS}/old`]: () => ({ body: running }) },
    });
    const counter = page.document
        .getElementById('route-status')
        .querySelectorAll('span')
        .find(({ textContent }) => / s \/ /.test(textContent));

    assert.equal(counter.getAttribute('aria-hidden'), 'true');
});

test('a drawn route leaves the focus on the button of the same stop', async () => {
    const body = found('old', { result: { routes: [TWO_BUYS] } });
    const page = await planner({
        work: kept({ job: body }),
        answers: { [`GET ${JOBS}/old`]: () => ({ body }) },
    });
    const second = page.document.querySelector('[data-route-edit="mark"][data-stop="1"]');
    second.focus();
    await page.did.topics['traderoutes-data'].onChanged();
    page.did.topics.own?.onChanged(['reports']);
    page.document.querySelector('[data-route-tab]')?.fire('click');
    await settle();

    const { stop: at, commodity } = page.document.activeElement.dataset;
    assert.deepEqual([at, commodity], ['1', 'gold']);
});

test('a chosen route brings its tab into view, and a redraw leaves the strip where it was moved', async () => {
    const body = found('old', { result: { routes: [SHOWN, TWO_BUYS] } });
    let searches = 0;
    const page = await planner({
        work: kept({ job: body }),
        form: REQUEST,
        answers: {
            [`GET ${JOBS}/old`]: () => ({ body }),
            [`POST ${JOBS}/search`]: () => ({ body: { ...body, id: `new${(searches += 1)}` } }),
        },
    });
    const strip = wideStrip(page.document.querySelector('.route-tabs'));

    await page.press('[data-route-tab="1"]');
    assert.equal(strip.scrollLeft, 250);

    strip.scrollLeft = 0;
    page.did.topics.own?.onChanged(['reports']);
    await settle();
    assert.ok(page.document.querySelector('.route-tabs') === strip);
    assert.equal(strip.scrollLeft, 0);

    for (const search of [1, 2]) {
        strip.scrollLeft = 250;
        await page.press('#route-search');
        assert.equal(searches, search);
        assert.equal(strip.scrollLeft, 100);
    }
});

test('the request stays open on a phone when nothing was searched, and closes with a search', async () => {
    const page = await planner({
        narrow: true,
        answers: { [`POST ${JOBS}/search`]: () => ({ body: found('new', { status: 'RUNNING' }) }) },
    });
    const box = page.document.getElementById('route-request');
    await page.press('#route-search');
    assert.equal(box.hasAttribute('data-collapsed'), false);

    const full = await planner({
        narrow: true,
        form: REQUEST,
        answers: { [`POST ${JOBS}/search`]: () => ({ body: found('new', { status: 'RUNNING' }) }) },
    });
    await full.press('#route-search');
    assert.equal(
        full.document.getElementById('route-request').hasAttribute('data-collapsed'),
        true,
    );
});

test('a route that starts to be built closes the request on a phone', async () => {
    const page = await planner({ narrow: true, form: { ...REQUEST, startTerminalId: 'a' } });
    await page.press('#route-build');
    assert.equal(page.document.getElementById('route-begin').hidden, false);
    assert.equal(
        page.document.getElementById('route-request').hasAttribute('data-collapsed'),
        true,
    );
});

test('a page that gets narrow closes the request a search was started from', async () => {
    const page = await planner({
        form: REQUEST,
        answers: { [`POST ${JOBS}/search`]: () => ({ body: found('new', { status: 'RUNNING' }) }) },
    });
    const box = page.document.getElementById('route-request');
    const isClosed = () => box.hasAttribute('data-collapsed');
    page.resize(false);
    assert.equal(isClosed(), false);
    page.resize(true);
    await page.press('#route-search');
    assert.equal(isClosed(), false);
    page.resize(false);
    assert.equal(isClosed(), true);
    page.resize(true);
    assert.equal(isClosed(), false);
});

for (const type of ['input', 'focusin']) {
    test(`the request the member works in again on a wide page stays open: ${type}`, async () => {
        const page = await planner({
            form: REQUEST,
            answers: {
                [`POST ${JOBS}/search`]: () => ({ body: found('new', { status: 'RUNNING' }) }),
            },
        });
        const box = page.document.getElementById('route-request');
        await page.press('#route-search');
        box.fire(type);
        page.resize(false);
        assert.equal(box.hasAttribute('data-collapsed'), false);
    });
}

test('saving waits for a running edit of an expired route instead of giving it up', async () => {
    const edited = later();
    const page = await planner({
        work: kept(),
        answers: {
            [`GET ${JOBS}/old`]: () => EXPIRED,
            [`POST ${JOBS}/replan`]: () => edited.answer,
        },
    });
    await page.press('[data-route-edit="replan"]');
    await page.press('[data-route-action="save"]');
    assert.deepEqual(page.did.opened, []);
    await edited.arrive({ status: 202, body: found('new') });

    assert.equal(page.asked(`POST ${JOBS}/replan`).length, 1);
    assert.deepEqual(page.did.opened, ['route-save-modal']);
});

test('a press on a route opens nothing once another route of the result shows', async () => {
    const held = later();
    const page = await planner({
        work: kept({ job: found('old', { result: { routes: [SHOWN, TWO_BUYS] } }) }),
        answers: { [`GET ${JOBS}/old`]: () => held.answer },
    });
    await page.press('[data-route-action="save"]');
    await page.press('[data-route-tab="1"]');
    await held.arrive(EXPIRED);

    assert.deepEqual([page.did.opened, page.asked(`POST ${JOBS}/replan`)], [[], []]);
});

/** A combined rating of three members. */
const rating = (object, value) => ({ object, value, members: 3, ageDays: 1, distribution: null });

/** A request that allows bugs up to a mean of 3. */
const LIMITED = { ...REQUEST, offers: { maxBugs: 3 } };

/** Opens the planner on a rated route, and once more in the same tab with the ratings of then. */
async function rated(then) {
    const bugs = rating({ scale: 'BUGS', terminalId: 'a' }, 4.2);
    const gold = { scale: 'AVAILABILITY', terminalId: 'a', commodityId: 'gold', side: 'PURCHASE' };
    const buy = trade('PURCHASE', { availability: rating(gold, 60) });
    const judged = stop('a', [buy], { danger: null, bugs, violations: ['BUGS', 'EXCLUDED'] });
    const running = found('old', { status: 'RUNNING', result: null });
    const result = { routes: [route([judged, stop('b', [])])] };
    const all = { ratings: [bugs, rating(gold, 60)] };
    const first = await planner({
        data: { liveSyncTopic: 'own' },
        work: kept({ job: running }),
        answers: {
            [READ_RATINGS]: () => ({ body: { ratings: all.ratings } }),
            [`GET ${JOBS}/old`]: () => ({
                body: found('old', { request: LIMITED, result }),
            }),
        },
    });
    const text = (page) => page.document.getElementById('route-result').textContent;
    const again = await planner({
        work: first.kept(),
        answers: { [READ_RATINGS]: then(bugs, rating(gold, 60)) },
    });
    const before = text(first);
    all.ratings = [];
    first.did.topics.own.onChanged(['reports']);
    await settle();
    const dropped = text(first);
    return { before, dropped, kept: JSON.stringify(first.kept()), after: text(again) };
}

test('a found route drops the ratings the last answer no longer holds', async () => {
    const { before, dropped } = await rated(() => () => ({ body: {} }));

    assert.match(before, /violation\.BUGS.*rating\.bugs[^:]*: 4,2.*rating\.availability<60/s);
    assert.match(dropped, /rating\.bugs[^:]*: rating\.none/);
    assert.doesNotMatch(dropped, /4,2|rating\.availability|violation\.BUGS/);
    assert.match(dropped, /violation\.EXCLUDED/);
});

test('no older route brings back a rating the last read no longer holds', async () => {
    const bugs = rating({ scale: 'BUGS', terminalId: 'a' }, 4.2);
    const over = (last) => route([stop('a', [], { bugs }), stop(last, [])]);
    const running = found('old', { status: 'RUNNING', result: null });
    const result = { routes: [over('b'), over('b'), over('c')] };
    const step = found('step', { result: { routes: [over('b')] } });
    const OTHER = `GET ${RATINGS}?terminalId=a&terminalId=c`;
    const answers = {
        [READ_RATINGS]: () => ({ body: { ratings: [bugs] } }),
        [OTHER]: () => ({ status: 500, body: {} }),
        [`GET ${JOBS}/old`]: () => ({ body: found('old', { result }) }),
        [`POST ${JOBS}/replan`]: () => ({ status: 202, body: step }),
    };
    const page = await planner({
        data: { liveSyncTopic: 'own' },
        work: kept({ job: running }),
        answers,
    });
    const text = () => page.document.getElementById('route-result').textContent;
    await page.press('[data-route-edit="replan"]');
    assert.match(text(), /4,2/);

    page.answers[READ_RATINGS] = () => ({ body: { ratings: [] } });
    page.did.topics.own.onChanged(['reports']);
    await settle();
    assert.doesNotMatch(text(), /4,2/);
    page.answers[READ_RATINGS] = () => ({ status: 500, body: {} });
    for (const button of [
        '[data-route-edit="undo"]',
        '[data-route-tab="1"]',
        '[data-route-tab="2"]',
        '[data-route-tab="0"]',
    ]) {
        await page.press(button);
        assert.match(text(), /rating\.bugs[^:]*: rating\.none/, button);
        assert.doesNotMatch(text(), /4,2/, button);
    }
});

test('a route computed after the last read brings the ratings of its data', async () => {
    const bugs = rating({ scale: 'BUGS', terminalId: 'a' }, 4.2);
    const edited = route([stop('a', [], { bugs }), stop('b', [])]);
    const page = await planner({
        work: kept({ job: found('old') }),
        answers: {
            [READ_RATINGS]: () => ({ body: { ratings: [] } }),
            [`GET ${JOBS}/old`]: () => ({ body: found('old') }),
            [`POST ${JOBS}/replan`]: () => ({
                status: 202,
                body: found('step', { result: { routes: [edited] } }),
            }),
        },
    });
    const text = () => page.document.getElementById('route-result').textContent;
    assert.match(text(), /rating\.bugs[^:]*: rating\.none/);
    await page.press('[data-route-edit="replan"]');

    assert.match(text(), /rating\.bugs[^:]*: 4,2/);
});

test('a reload shows no rating that too few members stand for by now', async () => {
    const { before, kept: held, after } = await rated(() => () => ({ body: { ratings: [] } }));

    assert.match(before, /violation\.BUGS.*rating\.bugs[^:]*: 4,2/s);
    assert.doesNotMatch(held, /"members"/);
    assert.match(after, /rating\.bugs[^:]*: rating\.none/);
    assert.doesNotMatch(after, /4,2|rating\.availability|violation\.BUGS/);
    assert.match(after, /violation\.EXCLUDED/);
});

test('a reload shows the ratings of today beside the stops', async () => {
    const { after } = await rated((bugs, availability) => () => ({
        body: { ratings: [bugs, availability] },
    }));

    assert.match(after, /violation\.BUGS.*rating\.bugs[^:]*: 4,2/s);
    assert.match(after, /rating\.availability<60/);
});

test('a reload says nothing about ratings while nobody knows them', async () => {
    const { after } = await rated(() => () => ({ status: 500, body: {} }));

    assert.doesNotMatch(after, /rating\.(bugs|none|availability)|violation\.BUGS/);
});

test('a reload shows a violated limit only while the rating of today is above it', async () => {
    const { after } = await rated((bugs) => () => ({
        body: { ratings: [{ ...bugs, value: 3 }] },
    }));

    assert.match(after, /rating\.bugs[^:]*: 3/);
    assert.match(after, /violation\.EXCLUDED/);
    assert.doesNotMatch(after, /violation\.BUGS/);
});

/** Opens the planner on a kept route without ratings; the reads of its ratings answer in any order. */
async function unrated(stops = [stop('a', []), stop('b', [])], address = READ_RATINGS) {
    const reads = laterEach();
    const body = found('old', { result: { routes: [route(stops)] } });
    const page = await planner({
        data: { liveSyncTopic: 'own' },
        work: kept({ job: body }),
        answers: { [address]: reads.next },
    });
    const text = () => page.document.getElementById('route-result').textContent;
    const bugs = (value) => ({
        body: { ratings: [rating({ scale: 'BUGS', terminalId: 'a' }, value)] },
    });
    return { page, reads, text, bugs };
}

test('of two reads of the ratings the last one counts, whichever answers first', async () => {
    const { page, reads, text, bugs } = await unrated();
    page.did.topics.own.onChanged(['reports']);
    await reads.arrive(1, bugs(2));
    await reads.arrive(0, bugs(4.5));

    assert.match(text(), /rating\.bugs[^:]*: 2/);
    assert.doesNotMatch(text(), /4,5/);
});

test('ratings that could not be read are asked for once more when the page hears again', async () => {
    const { page, reads, text, bugs } = await unrated();
    await reads.arrive(0, { status: 500, body: {} });
    assert.equal(reads.count(), 1);
    page.did.topics.own.onResync();
    await reads.arrive(1, bugs(2));

    assert.equal(reads.count(), 2);
    assert.match(text(), /rating\.bugs[^:]*: 2/);
});

test('a terminal nobody offers any more has an unknown danger, not too few reports', async () => {
    const { text } = await unrated(
        [stop('gone', []), stop('b', [])],
        `GET ${RATINGS}?terminalId=b&terminalId=gone`,
    );

    assert.match(text(), /gone/);
    assert.doesNotMatch(text(), /rating\.none/);
});

test('the tab keeps an edit without its combined ratings', async () => {
    const bugs = rating({ scale: 'BUGS', terminalId: 'a' }, 4.2);
    const edited = route([stop('a', [], { bugs }), stop('b', [])]);
    const body = found('old');
    const page = await planner({
        work: kept({ job: body }),
        answers: {
            [READ_RATINGS]: () => ({ body: { ratings: [bugs] } }),
            [`GET ${JOBS}/old`]: () => ({ body }),
            [`POST ${JOBS}/replan`]: () => ({
                status: 202,
                body: found('step', { result: { routes: [edited] } }),
            }),
        },
    });
    await page.press('[data-route-edit="replan"]');

    const [step] = page.kept().edits[0].steps;
    assert.equal(step.job.id, 'step');
    assert.match(page.document.getElementById('route-result').textContent, /4,2/);
    assert.doesNotMatch(JSON.stringify(page.kept()), /"members"/);
});

test('a search that is gone is repeated with no more stops than a search plans today', async () => {
    const nine = { ...REQUEST, maxStops: 9 };
    const running = found('old', { status: 'RUNNING', result: null });
    const page = await planner({
        work: { draft: nine, asked: nine, job: running },
        answers: {
            [`GET ${JOBS}/old`]: () => EXPIRED,
            [`POST ${JOBS}/search`]: () => ({ status: 202, body: found('new') }),
        },
    });
    await page.press('[data-route-retry]');

    const sent = page.asked(`POST ${JOBS}/search`).map(({ payload }) => payload.maxStops);
    assert.deepEqual(sent, [6]);
    assert.equal(page.kept().asked.maxStops, 6);
});

/** Opens the planner on two routes whose job expired; what replans them answers in any order. */
async function twoExpired(answers = {}, source = null) {
    const replans = laterEach();
    const page = await planner({
        form: REQUEST,
        work: kept({ job: found('old', { result: { routes: [SHOWN, TWO_BUYS] } }), source }),
        answers: {
            [`GET ${JOBS}/old`]: () => EXPIRED,
            [`POST ${JOBS}/replan`]: replans.next,
            ...answers,
        },
    });
    return { page, replans };
}

const CHANGED = 'route.changed<{0}|{1}>';

for (const [first, does] of [
    ['a renewal', '[data-route-action="save"]'],
    ['an edit', '[data-route-edit="replan"]'],
]) {
    test(`${first} of one route is no renewal of another one`, async () => {
        const { page, replans } = await twoExpired();
        await page.press(does);
        await page.press('[data-route-tab="1"]');
        await page.press('[data-route-action="save"]');
        assert.deepEqual(page.did.errors, ['edit.otherRoute<{0}|{1}>']);
        await replans.arrive(0, { status: 202, body: found('new') });
        assert.deepEqual(page.did.opened, []);

        await page.press('[data-route-action="save"]');
        const renewed = found('newer', { result: { routes: [TWO_BUYS] } });
        await replans.arrive(1, { status: 202, body: renewed });
        assert.deepEqual(page.did.opened, ['route-save-modal']);
    });
}

for (const order of ['during its renewal', 'before its job is known to be gone']) {
    test(`a result that arrives ${order} ends a press with a message`, async () => {
        const search = later();
        const held = later();
        const { page, replans } = await twoExpired({
            [`GET ${JOBS}/old`]: () => held.answer,
            [`POST ${JOBS}/search`]: () => search.answer,
        });
        await page.press('#route-search');
        await page.press('[data-route-action="save"]');
        if (order === 'during its renewal') await held.arrive(EXPIRED);
        await search.arrive({ status: 202, body: found('new') });
        await held.arrive(EXPIRED);

        assert.equal(replans.count(), order === 'during its renewal' ? 1 : 0);
        assert.deepEqual([page.did.opened, page.did.errors], [[], [CHANGED]]);
    });
}

test('the same press on a new result means the new route', async () => {
    const search = later();
    const held = later();
    const { page } = await twoExpired({
        [`GET ${JOBS}/old`]: () => held.answer,
        [`GET ${JOBS}/new`]: () => ({ body: {} }),
        [`POST ${JOBS}/search`]: () => search.answer,
    });
    await page.press('#route-search');
    await page.press('[data-route-action="share"]');
    await search.arrive({ status: 202, body: found('new') });
    await page.press('[data-route-action="share"]');
    await held.arrive({ body: {} });
    page.document.getElementById('route-share-form').fire('submit', { submitter: null });
    await settle();

    assert.deepEqual(page.did.opened, ['route-share-modal']);
    const [sent] = page.asked('POST /api/proxy/trade-routes/shared');
    assert.equal(sent.payload.source.jobId, 'new');
});

test('an update of an expired route that no longer shows says so', async () => {
    const held = later();
    const { page, replans } = await twoExpired(
        { [`GET ${JOBS}/old`]: () => held.answer },
        { ...SAVED, kind: 'saved', stored: 'before' },
    );
    await page.press('[data-route-action="update"]');
    await page.press('[data-route-tab="1"]');
    await held.arrive(EXPIRED);

    assert.equal(replans.count(), 0);
    assert.deepEqual(page.did.errors, [CHANGED]);
});

test('an update of an expired route that an edit took the place of says so', async () => {
    const held = later();
    const { page, replans } = await twoExpired(
        { [`GET ${JOBS}/old`]: () => held.answer },
        { ...SAVED, kind: 'saved', stored: 'before' },
    );
    await page.press('[data-route-action="update"]');
    await page.press('[data-route-edit="replan"]');
    await replans.arrive(0, { status: 202, body: found('new') });
    await held.arrive(EXPIRED);

    assert.equal(replans.count(), 1);
    assert.deepEqual(page.did.errors, [CHANGED]);
});

test('an expired route the member steps back to after its renewal is renewed again', async () => {
    let count = 0;
    const page = await planner({
        work: kept(),
        answers: {
            [`GET ${JOBS}/old`]: () => EXPIRED,
            [`POST ${JOBS}/replan`]: () => {
                count += 1;
                return { status: 202, body: found(`new${count}`, { kind: 'REPLAN' }) };
            },
        },
    });
    await page.press('[data-route-action="save"]');
    page.dismiss('route-save-modal');
    await page.press('[data-route-edit="undo"]');
    await page.press('[data-route-action="save"]');

    assert.equal(page.asked(`POST ${JOBS}/replan`).length, 2);
    assert.deepEqual(page.did.opened, ['route-save-modal', 'route-save-modal']);
});

test('saving during an update of an expired route shares its renewal and opens its dialog', async () => {
    const held = laterEach();
    const page = await planner({
        work: kept({ source: { ...SAVED, kind: 'saved', stored: 'before' } }),
        answers: {
            [`GET ${JOBS}/old`]: held.next,
            [`POST ${JOBS}/replan`]: () => ({ status: 202, body: found('new') }),
        },
    });
    await page.press('[data-route-action="update"]');
    await page.press('[data-route-action="save"]');
    await held.arrive(0, EXPIRED);
    await held.arrive(1, EXPIRED);

    assert.equal(page.asked(`POST ${JOBS}/replan`).length, 1);
    assert.deepEqual(page.did.opened, ['route-save-modal']);
});

test('a missing start opens the request, and a reset takes the message back', async () => {
    const page = await planner({ narrow: true, work: kept({ job: null }) });
    const box = page.document.getElementById('route-request');
    const start = page.document.createElement('input');
    start.className = 'krt-combobox__input';
    page.document.querySelector('.form-group:has([data-route-end="start"])').append(start);
    box.toggleAttribute('data-collapsed', true);
    await page.press('#route-build');
    const error = page.document.querySelector('[data-route-start-error]');
    assert.equal(box.hasAttribute('data-collapsed'), false);
    assert.equal(error.hidden, false);

    await page.press('#route-reset');
    assert.equal(error.hidden, true);
});

test('stop times cannot be typed before the stored ones show', async () => {
    let arrive;
    const waiting = new Promise((resolve) => (arrive = resolve));
    const page = await planner({ slow: { '/api/proxy/trade-routes/stop-overheads': waiting } });
    const field = page.document.querySelector('[data-route-time]');
    await page.press('#route-times');
    assert.equal(field.disabled, true);
    arrive({ version: 1 });
    await settle();
    assert.equal(field.disabled, false);
});

test('drives that could not be read are read again on request', async () => {
    const drives = '/api/proxy/trade-routes/choices/ship-types/cutlass/drives';
    let down = true;
    const page = await planner({
        form: { ...REQUEST, ships: [{ shipTypeId: 'cutlass', reservedScu: 0 }] },
        answers: { [`GET ${drives}`]: () => (down ? { status: 503 } : { body: { drives: [] } }) },
    });
    assert.ok(page.document.querySelector('[data-route-drives="cutlass"]') !== null);

    down = false;
    await page.press('[data-route-drives="cutlass"]');
    assert.equal(page.asked(`GET ${drives}`).length, 2);
    assert.ok(page.document.querySelector('[data-route-drives="cutlass"]') === null);
});

test('a stop that fails says so and leaves the search running', async () => {
    const running = found('old', { status: 'RUNNING', result: null });
    const page = await planner({
        work: kept({ job: running }),
        answers: {
            [`GET ${JOBS}/old`]: () => ({ body: running }),
            [`POST ${JOBS}/old/stop`]: () => ({ status: 409 }),
        },
    });
    await page.press('[data-route-stop]');
    assert.deepEqual(page.did.errors.splice(0), ['status.stop.failed<{0}|{1}>']);

    page.answers[`POST ${JOBS}/old/stop`] = () => ({ status: 504 });
    await page.press('[data-route-stop]');
    assert.equal(page.notice(), 'lost<{0}|{1}>');
    assert.deepEqual([page.did.errors, page.did.muted], [[], []]);
});

/** Opens the planner on a found route that shows a stored one, changed since. */
const changedOf = (source, answers) =>
    planner({
        around: '<h2 id="route-conflict-modal-title"></h2>',
        work: kept({ source: { ...SAVED, stored: 'before', ...source } }),
        answers: { [`GET ${JOBS}/old`]: () => ({ body: found('old') }), ...answers },
    });

/** The kinds of route the planner updates, whose list line has the figures of the sent route. */
const UPDATED = {
    saved: {
        source: { kind: 'saved' },
        content: 'PUT /api/proxy/trade-routes/saved/r1/content',
        list: 'GET /api/proxy/trade-routes/saved',
        listed: (contentVersion) => [line('r1', { contentVersion })],
    },
    unit: {
        source: { kind: 'unit', unitId: 'alpha', manageable: true },
        content: 'PUT /api/proxy/trade-routes/unit/r1/content',
        list: 'GET /api/proxy/trade-routes/unit?orgUnitId=alpha',
        listed: (contentVersion) => [line('r1', { contentVersion })],
    },
    mission: {
        source: { kind: 'mission', missionId: 'm1', units: ['u1'] },
        content: `PUT ${IN_THE_MISSION}/r1/content`,
        list: `GET ${IN_THE_MISSION}`,
        listed: (contentVersion) => ({
            ...PLACES,
            routes: [{ ...MISSION_ROUTE, ...FLOWN, contentVersion }],
        }),
    },
};

for (const kind of ['saved', 'mission']) {
    const { source, content, list, listed } = UPDATED[kind];

    lostAnswers(`an update of a ${kind} route`, {
        open: (answers) =>
            changedOf(source, {
                [`GET ${IN_THE_MISSION}/r1`]: () => ({ body: { plan: SHOWN } }),
                ...answers,
            }),
        send: (page) => page.press('[data-route-action="update"]'),
        call: content,
        read: list,
        before: listed(1),
        after: listed(2),
        alike: listed(1),
        isAlikeDone: false,
        done: 'update.done<{0}|{1}>',
        unknown: 'store.unknown',
    });
}

test('a refused update opens the conflict and keeps the version, whatever the list shows', async () => {
    for (const { source, content, list, listed } of Object.values(UPDATED)) {
        const page = await changedOf(source, {
            [content]: () => ({ status: 409, body: { code: 'OPTIMISTIC_LOCK' } }),
            [list]: () => ({ body: listed(2) }),
            [`GET ${IN_THE_MISSION}/r1`]: () => ({ body: { plan: SHOWN } }),
        });
        await page.press('[data-route-action="update"]');

        assert.deepEqual(page.did.successes, [], source.kind);
        assert.ok(page.did.opened.includes('route-conflict-modal'), source.kind);
        assert.equal(page.kept().source.contentVersion, 1, source.kind);
    }
});

test('an update refused under an open dialog leaves the dialog alone and asks the next time', async () => {
    const refusal = { status: 409, body: { code: 'OPTIMISTIC_LOCK' } };
    const update = 'PUT /api/proxy/trade-routes/saved/r1/content';
    const send = later();
    const page = await planner({
        around: '<h2 id="route-conflict-modal-title"></h2>',
        work: kept({ source: { ...SAVED, kind: 'saved', stored: 'before' } }),
        answers: {
            [`GET ${JOBS}/old`]: () => ({ body: found('old') }),
            [update]: () => send.answer,
        },
    });
    await page.press('[data-route-action="update"]');
    await page.press('[data-route-action="save"]');
    page.document.getElementById('route-save-name').value = 'Typed';
    await send.arrive(refusal);
    assert.deepEqual(page.did.opened, ['route-save-modal']);
    assert.deepEqual(page.did.errors, ['conflict.later<{0}|{1}>']);
    assert.equal(page.document.getElementById('route-save-name').value, 'Typed');

    page.dismiss('route-save-modal');
    await page.press('[data-route-action="update"]');
    assert.equal(page.asked(update).length, 2);
    assert.equal(page.did.opened.at(-1), 'route-conflict-modal');
});

test('an update refused under an open question leaves the question alone', async () => {
    const send = later();
    const page = await planner({
        work: kept({ source: { ...SAVED, kind: 'saved', stored: 'before' } }),
        answers: {
            [`GET ${JOBS}/old`]: () => ({ body: found('old') }),
            'PUT /api/proxy/trade-routes/saved/r1/content': () => send.answer,
        },
    });
    await page.press('[data-route-action="update"]');
    const question = page.document.createElement('div');
    question.id = 'question';
    page.document.body.append(question);
    page.window.krtModal.open(question);
    await send.arrive({ status: 409, body: { code: 'OPTIMISTIC_LOCK' } });

    assert.deepEqual(page.did.opened, ['question']);
    assert.deepEqual(page.did.errors, ['conflict.later<{0}|{1}>']);
});

test('an update refused while the route tool is off does not call the route deleted', async () => {
    for (const { source, content } of Object.values(UPDATED)) {
        const page = await changedOf(source, { [content]: () => SWITCHED_OFF });
        await page.press('[data-route-action="update"]');

        assert.deepEqual([page.did.opened, page.did.errors], [[], ['off']], source.kind);
    }
});

test('a route is not planned anew because the route tool is off', async () => {
    const page = await planner({
        work: kept(),
        answers: { [`GET ${JOBS}/old`]: () => SWITCHED_OFF },
    });
    await page.press('[data-route-action="save"]');

    assert.equal(page.asked(`POST ${JOBS}/replan`).length, 0);
    assert.deepEqual(page.did.opened, ['route-save-modal']);
});

test('an update whose computed route is gone is no success, whatever the list shows', async () => {
    for (const { source, content, list, listed } of Object.values(UPDATED)) {
        const page = await changedOf(source, {
            [content]: () => EXPIRED,
            [list]: () => ({ body: listed(1) }),
        });
        await page.press('[data-route-action="update"]');

        assert.deepEqual(page.did.successes, [], source.kind);
        assert.equal(page.kept().source.contentVersion, 1, source.kind);
    }
});

for (const figures of [{ profit: 1 }, { cautiousProfit: SHOWN.profit - 1 }]) {
    test(`a lost update stays open when the stored ${Object.keys(figures)[0]} differs`, async () => {
        const { source, content, list } = UPDATED.saved;
        const page = await changedOf(source, {
            [content]: () => ({ status: 504 }),
            [list]: () => ({ body: [line('r1', { contentVersion: 2, ...figures })] }),
        });
        await page.press('[data-route-action="update"]');

        assert.equal(page.notice(), 'store.unknown<{0}|{1}>');
        assert.deepEqual([page.did.successes, page.kept().source.contentVersion], [[], 1]);
    });
}

test('a lost update of a unit route stays open, as its list does not tell who changed it', async () => {
    const { source, content, list, listed } = UPDATED.unit;
    let status = 504;
    const page = await changedOf(source, {
        [content]: () => ({ status, body: { code: 'OPTIMISTIC_LOCK' } }),
        [list]: () => ({ body: listed(2) }),
    });
    await page.press('[data-route-action="update"]');
    assert.equal(page.notice(), 'store.unknown<{0}|{1}>');
    assert.deepEqual([page.did.successes, page.did.errors], [[], []]);
    assert.equal(page.kept().source.contentVersion, 1);

    status = 409;
    await page.press('[data-route-action="update"]');
    assert.deepEqual(page.did.successes, []);
    assert.ok(page.did.opened.includes('route-conflict-modal'));
});

lostAnswers('a stopped search', {
    open: (answers) =>
        planner({
            work: kept({ job: found('old', { status: 'RUNNING', result: null }) }),
            answers,
        }),
    send: (page) => page.press('[data-route-stop]'),
    call: `POST ${JOBS}/old/stop`,
    read: `GET ${JOBS}/old`,
    before: found('old', { status: 'RUNNING', result: null }),
    after: found('old'),
    done: null,
});

/** Opens the planner on a found route whose share gets no answer, with the shares of the test. */
async function sharing(shares, add) {
    const page = await planner({
        work: kept(),
        answers: {
            [`GET ${JOBS}/old`]: () => ({ body: found('old') }),
            'GET /api/proxy/trade-routes/shared': () => ({ body: shares }),
            'POST /api/proxy/trade-routes/shared': () => {
                add();
                return { status: 504 };
            },
        },
    });
    await page.press('[data-route-action="share"]');
    page.document.getElementById('route-share-name').value = 'Gold';
    return {
        page,
        sent: () => page.asked('POST /api/proxy/trade-routes/shared').length,
        isCodeShown: () => !page.document.getElementById('route-share-done').hidden,
    };
}

/** A share of the found route. */
const share = (id, extra = {}) => ({ id, name: 'Gold', code: `${id}CODE`, ...FIGURES, ...extra });

test('a share whose answer is lost shows its code once the list has it', async () => {
    const shares = [share('old')];
    const { page, sent, isCodeShown } = await sharing(shares, () => shares.push(share('new')));
    await submit(page, 'route-share-form');

    assert.equal(sent(), 1);
    assert.equal(isCodeShown(), true);
    assert.match(page.document.getElementById('route-share-link').value, /newCODE/);
    assert.equal(page.dialogNotice('route-share-modal'), null);
    assert.deepEqual([page.did.closed, page.did.errors, page.did.muted], [[], [], []]);
});

lostAnswers('a share revoked in the dialog that shows its code', {
    open: async (answers) => {
        const page = await planner({
            work: kept(),
            answers: {
                [`GET ${JOBS}/old`]: () => ({ body: found('old') }),
                'POST /api/proxy/trade-routes/shared': () => ({ body: share('new') }),
                ...answers,
            },
        });
        await page.press('[data-route-action="share"]');
        page.document.getElementById('route-share-name').value = 'Gold';
        await submit(page, 'route-share-form');
        return page;
    },
    send: (page) => page.press('#route-share-revoke'),
    call: 'DELETE /api/proxy/trade-routes/shared/new',
    read: 'GET /api/proxy/trade-routes/shared',
    before: [share('new')],
    after: [],
    done: 'revoke.done<{0}|{1}>',
    line: (page) => page.dialogNotice('route-share-modal'),
});

test('a share is not sent again before the member knows of the ones that are new', async () => {
    const shares = [];
    const { page, sent, isCodeShown } = await sharing(shares, () => {});
    await submit(page, 'route-share-form');
    assert.equal(page.dialogNotice('route-share-modal'), 'lost<{0}|{1}>');

    shares.push(share('other', { profit: 1 }));
    await submit(page, 'route-share-form');
    assert.equal(page.dialogNotice('route-share-modal'), 'list.added<Gold|{1}>');
    assert.deepEqual([sent(), isCodeShown()], [1, false]);
});

test('the shown routes go to the starmap as they are, without a link', async () => {
    const body = found('old', { result: { routes: [TWO_BUYS, TWO_BUYS] } });
    const page = await planner({
        work: kept({ job: body, shown: 1 }),
        answers: { [`GET ${JOBS}/old`]: () => ({ body }) },
    });
    await page.press('[data-route-action="map"]');

    assert.equal(page.did.addresses.at(-1), '/starmap');
    const {
        routes,
        names,
        shown,
        name,
        page: back,
    } = JSON.parse(globalThis.window.sessionStorage.getItem('starmap_tab_routes'));
    assert.deepEqual(routes, [TWO_BUYS, TWO_BUYS]);
    assert.equal(names.length, 2);
    assert.deepEqual([shown, name, back], [1, null, '/trade-routes']);
});

test('a browser that keeps nothing says so instead of opening the starmap', async () => {
    const body = found('old', { result: { routes: [TWO_BUYS] } });
    const page = await planner({
        work: kept({ job: body }),
        answers: { [`GET ${JOBS}/old`]: () => ({ body }) },
    });
    globalThis.window.sessionStorage.setItem = () => {
        throw new Error('full');
    };
    await page.press('[data-route-action="map"]');

    assert.ok(!page.did.addresses.includes('/starmap'));
    assert.match(page.did.errors.at(-1), /map\.unkept/);
});

test('a stop the starmap shows carries its symbol, which a redraw keeps', async () => {
    const body = found('old', {
        result: {
            routes: [
                route([
                    stop('a', [], { placeId: 'here' }),
                    stop('b', [], { placeId: 'hidden' }),
                    stop('c', []),
                ]),
            ],
        },
    });
    const reads = 'GET /starmap/shown?id=here&id=hidden';
    const page = await planner({
        work: kept({ job: body }),
        answers: {
            [`GET ${JOBS}/old`]: () => ({ body }),
            [reads]: () => ({ body: ['here'] }),
        },
    });
    const symbols = () =>
        page.document
            .querySelectorAll('#route-result [data-testid="place-map"]')
            .map((symbol) => symbol.getAttribute('href'));

    assert.deepEqual(symbols(), ['/starmap?object=here&tab=trade']);
    await page.did.topics['traderoutes-data'].onChanged();
    await settle();
    assert.deepEqual(symbols(), ['/starmap?object=here&tab=trade']);
});
