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
import test from 'node:test';
import { job, route, stop, trade } from './route-harness.mjs';
import { later, openPage, READS, settle } from './route-page.mjs';

const JOBS = '/api/proxy/trade-routes/jobs';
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

/** What the member writes about the route they add. */
const NOTE = 'Fly together';

/** A mission whose list checks the version a further route names. */
const keepingMission = () => {
    const mission = { routes: [MISSION_ROUTE], routesVersion: 4, limit: 10, manageable: true };
    const add = ({ routesVersion, name, note = null }) => {
        if (routesVersion !== mission.routesVersion)
            return { status: 409, body: { code: 'OPTIMISTIC_LOCK' } };
        mission.routes = [...mission.routes, { id: `r-${name}`, name, note, contentVersion: 0 }];
        mission.routesVersion += 1;
        return { body: mission };
    };
    return { mission, add };
};

/** Opens the dialog that adds a second route to a mission. */
async function addingToMission({ mission, add }) {
    const page = await savedAnewInMission(null, {
        [`GET ${IN_THE_MISSION}`]: () => ({ body: mission }),
        [`POST ${IN_THE_MISSION}`]: add,
    });
    const part = (name) => page.document.getElementById(`route-save-${name}`);
    part('name').value = 'For the mission';
    part('note').value = NOTE;
    return {
        page,
        part,
        sent: () => page.asked(`POST ${IN_THE_MISSION}`).map(({ payload }) => payload),
        reads: () => page.asked(`GET ${IN_THE_MISSION}`).length,
    };
}

test('a mission route is sent as it was shown, and again on the list of today', async () => {
    const backend = keepingMission();
    const { page, part, sent, reads } = await addingToMission(backend);
    backend.add({ routesVersion: 4, name: 'Of a peer' });
    const before = reads();
    page.document.getElementById('route-save-form').fire('submit', { submitter: null });
    assert.deepEqual([sent().length, reads()], [1, before]);
    await settle();

    assert.equal(part('notice').hidden, false);
    assert.equal(part('notice').textContent, 'mission.changed.added<Of a peer|{1}>');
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
        const { page, sent } = await addingToMission({
            mission: backend.mission,
            add: (payload) => {
                if (sent().length > 1) return backend.add(payload);
                if (shownAtOnce) backend.add(payload);
                return { status: 504 };
            },
        });
        await submit(page, 'route-save-form');
        if (!shownAtOnce) {
            assert.deepEqual(page.did.errors, ['lost<{0}|{1}>']);
            backend.add({ routesVersion: 4, name: 'Of a peer' });
            backend.mission.routes.push({ id: 'late', name: 'For the mission', note: NOTE });
            await submit(page, 'route-save-form');
            assert.deepEqual(
                sent().map(({ routesVersion }) => routesVersion),
                [4, 4],
            );
        }

        assert.equal(page.document.getElementById('route-save-notice').hidden, true);
        assert.ok(page.did.closed.includes('route-save-modal'));
        assert.deepEqual(page.did.successes, ['mission.added<{0}|{1}>']);
        assert.equal(page.kept().source.id, shownAtOnce ? 'r-For the mission' : 'late');
        assert.equal(page.did.errors.length, shownAtOnce ? 0 : 1);
    }
});

test('the dialog names every route that is new since it opened, until it opens again', async () => {
    const backend = keepingMission();
    const { page, part } = await addingToMission(backend);
    backend.add({ routesVersion: 4, name: 'First' });
    await submit(page, 'route-save-form');
    backend.add({ routesVersion: 5, name: 'Second' });
    await submit(page, 'route-save-form');
    assert.equal(part('notice').textContent, 'mission.changed.added<First, Second|{1}>');

    backend.add({ routesVersion: 6, name: 'Third' });
    page.answers[`GET ${IN_THE_MISSION}`] = () => ({ status: 503 });
    await submit(page, 'route-save-form');
    assert.equal(part('notice').textContent, 'mission.changed.added<First, Second|{1}>');

    page.dismiss('route-save-modal');
    await page.press('[data-route-action="save"]');
    assert.equal(part('notice').hidden, true);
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
        assert.deepEqual(page.did.errors, refused ? ['mission.changed.closed<{0}|{1}>'] : []);
        assert.equal(page.kept().source.id, refused ? 'r1' : 'r-For the mission');
    }
});

const TARGETS = { body: [{ unit: { id: 'alpha', name: 'Alpha' }, routes: 1, limit: 100 }] };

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

for (const status of [0, 500, 504]) {
    test(`a write without an answer (${status}) does not claim that nothing was stored`, async () => {
        const lost = () => ({ status, body: { detail: 'try again' } });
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
        for (const [action, form] of [
            ['save', 'route-save'],
            ['unit', 'route-unit'],
            ['share', 'route-share'],
        ]) {
            await page.press(`[data-route-action="${action}"]`);
            await submit(page, `${form}-form`);
            assert.deepEqual(page.did.errors.splice(0), ['lost<{0}|{1}>'], action);
        }
        await page.press('[data-route-action="update"]');
        assert.deepEqual(page.did.errors, ['lost<{0}|{1}>']);
        assert.deepEqual(page.did.closed, []);
    });
}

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
    assert.match(page.did.errors.join(), /too many/);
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
            [`POST ${JOBS}/old/stop`]: () => ({ status: 503 }),
        },
    });
    await page.press('[data-route-stop]');
    assert.deepEqual(page.did.errors.splice(0), ['status.stop.failed<{0}|{1}>']);

    page.answers[`POST ${JOBS}/old/stop`] = () => ({ status: 504 });
    await page.press('[data-route-stop]');
    assert.deepEqual(page.did.errors, ['lost<{0}|{1}>']);
});
