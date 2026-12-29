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

/** Tests of the page behind a share code and of its dialogs (REQ-TRADE-091, REQ-TRADE-110). */

import assert from 'node:assert/strict';
import test from 'node:test';
import { job, route, stop } from './route-harness.mjs';
import { lostAnswers } from './lost-answers.mjs';
import { later, laterEach, openPage, READS, settle, textsOf } from './route-page.mjs';

const ROUTES = '/api/proxy/trade-routes';
const OPEN = `POST ${ROUTES}/shared/open`;
const LOOKUP = 'POST /api/proxy/share-codes/lookup';
const FOUND_CODE = { body: { kind: 'ROUTE', code: 'ABCDEFGH' } };
const CHOICES = `GET ${ROUTES}/choices`;
const RUNNING = { id: 'open1', status: 'RUNNING' };
const EXPIRED = { status: 404, body: { code: 'TRADE_ROUTE_JOB_EXPIRED', detail: 'expired' } };

/** Counts the openings, each of which gets a job of its own. */
function opening() {
    let count = 0;
    return () => {
        count += 1;
        return {
            status: 202,
            body: {
                name: 'Shared gold',
                code: 'ABCDEFGH',
                sharedAt: '2026-01-01T10:00:00Z',
                job: job([route([stop('a', []), stop('b', [])])], { id: `open${count}` }),
            },
        };
    };
}

/** Opens the page of a shared route. */
const sharedPage = (answers) =>
    openPage({
        templates: ['stored-route', 'fragments/route-dialogs'],
        entry: 'trade-route-page',
        root: 'route-stored',
        data: { code: 'ABCDEFGH', liveSyncTopic: 'own' },
        answers: { ...READS, [OPEN]: opening(), ...answers },
    });

const isUnknown = ({ document }) => !document.getElementById('route-unknown').hidden;

test('a revoked code says so', async () => {
    const page = await sharedPage({ [OPEN]: () => ({ status: 404, body: { code: 'NOT_FOUND' } }) });
    assert.equal(isUnknown(page), true);
});

test('a switched-off tool is not a revoked code', async () => {
    const page = await sharedPage({
        [OPEN]: () => ({ status: 404, body: { code: 'TRADE_ROUTES_DISABLED', detail: 'off' } }),
    });
    assert.equal(isUnknown(page), false);
    assert.match(page.document.getElementById('route-status').textContent, /off/);
});

test('the page reads the flight again after a gap', async () => {
    const read = `GET ${ROUTES}/flight`;
    const page = await sharedPage({ [read]: () => ({ status: 204 }) });
    const before = page.asked(read).length;
    page.did.topics.own.onResync();
    await settle();
    assert.equal(page.asked(read).length, before + 1);
});

test('the result is busy until the page has its choices and a route shows', async () => {
    const [choices, opened, ended] = [later(), later(), later()];
    const page = await sharedPage({
        [CHOICES]: () => choices.answer,
        [OPEN]: () => opened.answer,
        [`GET ${ROUTES}/jobs/open1`]: () => ended.answer,
    });
    const busy = () => page.document.getElementById('route-result').getAttribute('aria-busy');
    assert.equal(busy(), 'true');
    await choices.arrive(READS[CHOICES]());
    assert.equal(busy(), 'true');

    const { body } = opening()();
    await opened.arrive({ status: 202, body: { ...body, job: job([], RUNNING) } });
    assert.equal(busy(), 'true', 'the job runs and has found nothing yet');
    page.did.topics.own.onChanged(['jobs']);
    await ended.arrive({ body: body.job });
    assert.equal(busy(), 'false');
});

test('the result of a page that cannot open its route is not busy', async () => {
    for (const refused of [CHOICES, OPEN]) {
        const page = await sharedPage({ [refused]: () => ({ status: 500 }) });
        const result = page.document.getElementById('route-result');
        assert.equal(result.getAttribute('aria-busy'), 'false', refused);
    }
});

test('the page says when the route was shared', async () => {
    const page = await sharedPage();
    assert.match(page.document.getElementById('route-facts').textContent, /facts\.sharedAt/);
});

test('editing takes the route and its source to the planner', async () => {
    const page = await sharedPage();
    await page.press('[data-route-action="edit"]');

    assert.deepEqual(page.did.addresses, ['/trade-routes']);
    assert.equal(page.kept().source.kind, 'shared');
    assert.equal(page.kept().source.name, 'Shared gold');
    assert.equal(page.kept().job.id, 'open1');
});

test('"Losfliegen" flies an expired route as it was opened anew and shows the flight', async () => {
    const page = await sharedPage({
        [`GET ${ROUTES}/jobs/open1`]: () => EXPIRED,
        [`GET ${ROUTES}/flight`]: () => ({ status: 204 }),
        [`POST ${ROUTES}/flight`]: () => ({ status: 201, body: { id: 'flight' } }),
    });
    await page.press('[data-route-action="fly"]');

    const { startId, ...request } = page.asked(`POST ${ROUTES}/flight`)[0].payload;
    assert.ok(startId);
    assert.deepEqual(request, {
        jobId: 'open2',
        routeIndex: 0,
        sourceKind: 'SHARED',
        replacesFlightId: null,
    });
    assert.deepEqual(page.did.addresses, ['/trade-routes#flight']);
});

test('an expired route is opened anew before it is saved', async () => {
    const page = await sharedPage({
        [`GET ${ROUTES}/jobs/open1`]: () => EXPIRED,
        [`POST ${ROUTES}/saved`]: () => ({ body: {} }),
    });
    await page.press('[data-route-action="save"]');

    assert.equal(page.asked(OPEN).length, 2);
    assert.deepEqual(page.did.opened, ['route-save-modal']);
    page.document.getElementById('route-save-form').fire('submit', { submitter: null });
    await settle();
    assert.equal(page.asked(`POST ${ROUTES}/saved`)[0].payload.source.jobId, 'open2');
});

test('of two actions that wait for the route, only the later one opens its dialog', async () => {
    const held = later();
    const page = await sharedPage({ [`GET ${ROUTES}/jobs/open1`]: () => held.answer });
    for (const action of ['unit', 'save', 'save']) {
        await page.press(`[data-route-action="${action}"]`);
    }
    await held.arrive({ body: {} });
    assert.deepEqual(page.did.opened, ['route-save-modal']);
});

test('the dialog of a unit opens once for two presses and keeps what was typed', async () => {
    const targets = laterEach();
    const units = { body: [{ unit: { id: 'alpha', name: 'Alpha' }, routes: 1, limit: 100 }] };
    const page = await sharedPage({
        [`GET ${ROUTES}/jobs/open1`]: () => ({ body: {} }),
        [`GET ${ROUTES}/unit/targets`]: targets.next,
    });
    await page.press('[data-route-action="unit"]');
    await page.press('[data-route-action="unit"]');
    await targets.arrive(0, units);
    page.document.getElementById('route-unit-name').value = 'Typed';
    if (targets.count() > 1) await targets.arrive(1, units);

    assert.deepEqual(page.did.opened, ['route-unit-modal']);
    assert.equal(page.document.getElementById('route-unit-name').value, 'Typed');
});

test('two actions on an expired route share one renewal, whichever read answers first', async () => {
    const held = laterEach();
    const renewal = later();
    const open = opening();
    const page = await sharedPage({ [`GET ${ROUTES}/jobs/open1`]: held.next, [OPEN]: open });
    page.answers[OPEN] = () => renewal.answer;
    await page.press('[data-route-action="unit"]');
    await page.press('[data-route-action="save"]');
    await held.arrive(1, EXPIRED);
    await held.arrive(0, EXPIRED);
    await renewal.arrive(open());

    assert.equal(page.asked(OPEN).length, 2);
    assert.deepEqual(page.did.opened, ['route-save-modal']);
});

test('going to the planner takes a waiting dialog back', async () => {
    const held = later();
    const page = await sharedPage({ [`GET ${ROUTES}/jobs/open1`]: () => held.answer });
    await page.press('[data-route-action="save"]');
    await page.press('[data-route-action="edit"]');
    await held.arrive({ body: {} });
    assert.deepEqual([page.did.opened, page.did.addresses], [[], ['/trade-routes']]);
});

test('a route revoked while it shows stays on the page', async () => {
    const open = opening();
    let revoked = false;
    const page = await sharedPage({
        [`GET ${ROUTES}/jobs/open1`]: () => EXPIRED,
        [OPEN]: () =>
            revoked ? { status: 404, body: { code: 'NOT_FOUND', detail: 'gone' } } : open(),
    });
    revoked = true;
    await page.press('[data-route-action="save"]');

    assert.equal(isUnknown(page), false);
    assert.deepEqual(page.did.opened, []);
    assert.equal(page.document.querySelectorAll('.trade-stop').length, 2);
    assert.match(page.document.getElementById('route-status').textContent, /gone/);
});

for (const [name, answer, text] of [
    ['a revoked code', { status: 404, body: { code: 'NOT_FOUND' } }, /code\.unknown/],
    ['too many attempts', { status: 429, body: {} }, /code\.tooMany/],
    ['a switched-off tool', { status: 404, body: { code: 'X', detail: 'off' } }, /^off$/],
    ['an outage', { status: 502 }, /code\.failed/],
]) {
    test(`the code dialog names ${name}`, async () => {
        const page = await openPage({
            templates: ['planner', 'fragments/route-form', 'fragments/route-dialogs'],
            entry: 'trade-routes-planner',
            answers: { ...READS, [LOOKUP]: () => answer },
        });
        await page.press('#route-code');
        page.document.getElementById('route-open-form').fire('submit', { submitter: null });
        await settle();
        assert.match(page.document.getElementById('route-open-problem').textContent, text);
    });
}

test('a code entered on the planner opens the page of what it shares', async () => {
    for (const [kind, address] of [
        ['ROUTE', '/trade-routes/code/ABCDEFGH'],
        ['LOADOUT', '/loadouts/code/ABCDEFGH'],
    ]) {
        const page = await openPage({
            templates: ['planner', 'fragments/route-form', 'fragments/route-dialogs'],
            entry: 'trade-routes-planner',
            answers: { ...READS, [LOOKUP]: () => ({ body: { kind, code: 'ABCDEFGH' } }) },
        });
        await page.press('#route-code');
        page.document.getElementById('route-open-form').fire('submit', { submitter: null });
        await settle();

        assert.deepEqual(page.did.addresses, [address], kind);
    }
});

test('the answer to a code whose dialog was closed says and opens nothing', async () => {
    for (const answer of [{ status: 404, body: { code: 'NOT_FOUND' } }, FOUND_CODE]) {
        const lookup = later();
        const page = await openPage({
            templates: ['planner', 'fragments/route-form', 'fragments/route-dialogs'],
            entry: 'trade-routes-planner',
            answers: { ...READS, [LOOKUP]: () => lookup.answer },
        });
        await page.press('#route-code');
        page.document.getElementById('route-open-form').fire('submit', { submitter: null });
        page.dismiss('route-open-modal');
        await page.press('#route-code');
        await lookup.arrive(answer);

        assert.equal(page.document.getElementById('route-open-problem').hidden, true);
        assert.deepEqual(page.did.addresses, []);
    }
});

test('a denied clipboard is said', async () => {
    const page = await sharedPage({
        [`GET ${ROUTES}/jobs/open1`]: () => ({ body: {} }),
        [`POST ${ROUTES}/unit`]: () => ({ body: {} }),
    });
    const { copy } = page.module;
    Object.defineProperty(globalThis, 'navigator', {
        configurable: true,
        value: {
            clipboard: { writeText: async () => Promise.reject(new Error('denied')) },
        },
    });
    await copy('ABCD', 'copied.code');
    assert.match(page.did.errors.join(), /copied\.failed/);
    assert.deepEqual(page.did.successes, []);
});

test('the stop times can be saved once they show', async () => {
    const times = `${ROUTES}/stop-overheads`;
    let ready = false;
    const page = await openPage({
        templates: ['planner', 'fragments/route-form', 'fragments/route-dialogs'],
        entry: 'trade-routes-planner',
        answers: {
            ...READS,
            [`GET ${times}`]: () =>
                ready ? { body: { version: 4, stopOverheads: { city: 90 } } } : { status: 502 },
            [`PUT ${times}`]: () => ({ body: {} }),
        },
    });
    const submit = async () => {
        let prevented = false;
        page.document.getElementById('route-times-form').fire('submit', {
            submitter: null,
            preventDefault: () => (prevented = true),
        });
        await settle();
        return prevented;
    };
    await page.press('#route-times');
    assert.equal(page.document.getElementById('route-times-save').disabled, true);
    assert.equal(await submit(), true);
    assert.equal(page.asked(`PUT ${times}`).length, 0);

    ready = true;
    await page.press('#route-times');
    assert.equal(page.document.getElementById('route-times-save').disabled, false);
    assert.equal(await submit(), true);
    assert.equal(page.asked(`PUT ${times}`)[0].payload.version, 4);
    for (const field of page.document.querySelectorAll('[data-route-time]')) {
        assert.equal(field.max, '120');
    }

    page.answers[`PUT ${times}`] = () => ({ status: 504 });
    await page.press('#route-times');
    page.document.querySelector('[data-route-time]').value = '7';
    await submit();
    assert.equal(page.dialogNotice('route-times-modal'), 'lost<{0}|{1}>');
    assert.deepEqual([page.did.errors, page.did.muted], [[], []]);
    assert.deepEqual(page.did.closed, ['route-times-modal']);
});

test('a late read of closed stop times changes nothing that is typed since', async () => {
    const times = `GET ${ROUTES}/stop-overheads`;
    const stored = (version, city) => ({ body: { version, stopOverheads: { city } } });
    for (const late of [stored(4, 90), { status: 502 }]) {
        const first = later();
        const page = await openPage({
            templates: ['planner', 'fragments/route-form', 'fragments/route-dialogs'],
            entry: 'trade-routes-planner',
            answers: { ...READS, [times]: () => first.answer },
        });
        await page.press('#route-times');
        page.dismiss('route-times-modal');
        page.answers[times] = () => stored(5, 80);
        await page.press('#route-times');
        const field = page.document.querySelector('[data-route-time="stopOverheads.city"]');
        field.value = '7';
        await first.arrive(late);
        page.document.getElementById('route-times-form').fire('submit', { submitter: null });
        await settle();

        const [{ payload }] = page.asked(`PUT ${ROUTES}/stop-overheads`);
        assert.deepEqual([payload.version, payload.stopOverheads.city], [5, 7]);
        assert.equal(page.document.getElementById('route-times-problem').hidden, true);
    }
});

lostAnswers('the stop times', {
    open: (answers) =>
        openPage({
            templates: ['planner', 'fragments/route-form', 'fragments/route-dialogs'],
            entry: 'trade-routes-planner',
            answers: { ...READS, ...answers },
        }),
    send: async (page) => {
        await page.press('#route-times');
        page.document.querySelector('[data-route-time="stopOverheads.city"]').value = '7';
        page.document.getElementById('route-times-form').fire('submit', { submitter: null });
        await settle();
    },
    call: `PUT ${ROUTES}/stop-overheads`,
    read: `GET ${ROUTES}/stop-overheads`,
    before: { version: 4, stopOverheads: { city: 90 } },
    after: { version: 5, stopOverheads: { city: 7 }, convoySurcharges: { city: null } },
    done: 'times.done<{0}|{1}>',
    line: (page) => page.dialogNotice('route-times-modal'),
});

/** The texts of the settings page. */
const SETTINGS_TEXTS = { saved: 'saved<{0}|{1}>', lost: 'lost<{0}|{1}>', error: 'failed' };

/** Opens the settings page with the texts it has. */
function openSettings(answers) {
    Object.assign(globalThis, {
        tradeRouteAdminI18n: SETTINGS_TEXTS,
        tradeRouteAdminConflict: {},
    });
    return openPage({
        templates: ['admin/trade-route-settings'],
        entry: 'trade-route-admin',
        texts: { krtRouteWaitI18n: textsOf('fragments/route-i18n', 'waitI18n') },
        answers,
    });
}

/** Switches the route tool on. */
async function switchOn(page) {
    page.document.getElementById('trade-route-enabled').checked = true;
    page.document.getElementById('trade-route-settings-form').fire('submit', {});
    await settle();
}

test('the settings page says when to try again in a text it has', async () => {
    for (const [code, reason] of [
        ['RATE_LIMIT_EXCEEDED', 'status.tooMany<{0}|{1}>'],
        ['ANOTHER_ONE', 'too many'],
    ]) {
        const page = await openSettings({
            [`PUT ${ROUTES}/admin/settings`]: () => ({
                status: 429,
                body: { code, detail: 'too many' },
                headers: { 'Retry-After': '17' },
            }),
        });
        await switchOn(page);
        assert.deepEqual(page.did.errors, [`${reason} status.again<17|{1}>`]);
    }
});

lostAnswers('the switch of the route tool', {
    open: openSettings,
    send: switchOn,
    call: `PUT ${ROUTES}/admin/settings`,
    read: `GET ${ROUTES}/admin/settings`,
    before: { enabled: false, version: 1 },
    after: { enabled: true, version: 2 },
    done: 'saved<{0}|{1}>',
});
