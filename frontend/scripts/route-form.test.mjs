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

/** Tests of the request box: its ships and its limits on ratings (REQ-TRADE-017, REQ-TRADE-128). */

import assert from 'node:assert/strict';
import test from 'node:test';
import vm from 'node:vm';
import { bundleModule } from './flatten-module.mjs';
import { CHOICES, job, LIMITS, load, route, SHIPS, stop } from './route-harness.mjs';
import { later, openPage, READS, settle } from './route-page.mjs';

const DRIVES = 'GET /api/proxy/trade-routes/choices/ship-types/cutlass/drives';
const SHIP_CHOICES = 'GET /api/proxy/trade-routes/choices/ships';
const SUMMARY = `${SHIP_CHOICES}?summary=true`;
const TYPE = { shipTypeId: 'cutlass', count: 1, reservedScu: 0 };

/** Opens the planner with a request the browser kept. */
const formWith = (form, answers = {}, data = {}, options = {}) =>
    openPage({
        templates: ['planner', 'fragments/route-form', 'fragments/route-dialogs'],
        entry: 'trade-routes-planner',
        root: 'route-planner',
        ...options,
        data,
        form,
        answers: { ...READS, ...answers },
    });

/** Changes a field as a member does. */
async function choose(page, selector, value) {
    const field = page.document.querySelector(selector);
    field.value = value;
    field.fire('change');
    await settle();
    return field;
}

const valuesOf = (page, id) =>
    page.document
        .getElementById(id)
        .querySelectorAll('option')
        .map((option) => option.getAttribute('value'));

test('terminal pickers share labels but keep separate endpoints and whole places', async () => {
    const terminals = CHOICES.terminals.map((terminal) => ({
        ...terminal,
        placeId: terminal.id === 'c' ? 'alone' : 'together',
        danger: { value: 2.5 },
        bugs: { value: 1 },
    }));
    const page = await formWith(
        { ships: [TYPE], startTerminalId: 'b', endTerminalId: 'a', roundTrip: false },
        { 'GET /api/proxy/trade-routes/choices': () => ({ body: { ...CHOICES, terminals } }) },
    );
    for (const field of ['route-start', 'route-end', 'route-pick-forced', 'route-pick-excluded']) {
        const label = page.document.getElementById(field).querySelector('option[value="a"]');
        assert.match(label.textContent, /option\.danger<2,5.*option\.bugs<1/);
    }
    for (const [field, selected] of [
        ['route-start', 'b'],
        ['route-end', 'a'],
    ]) {
        assert.deepEqual(valuesOf(page, field), ['', 'a', 'b', 'c']);
        assert.equal(page.document.getElementById(field).value, selected);
    }
    for (const field of ['route-pick-forced', 'route-pick-excluded']) {
        assert.deepEqual(valuesOf(page, field), ['', 'place:a', 'a', 'b', 'c']);
        await choose(page, `#${field}`, 'place:a');
        const which = field.slice('route-pick-'.length);
        assert.equal(page.document.querySelectorAll(`[data-route-chips="${which}"] li`).length, 2);
    }
});

/** Every value of a request by its path, a list as a whole. */
const leaves = (value, path = []) =>
    value === null || typeof value !== 'object' || Array.isArray(value)
        ? [[path.join('.'), JSON.stringify(value)]]
        : Object.entries(value).flatMap(([key, inner]) => leaves(inner, [...path, key]));

test('every value of a request has its control in the form', async () => {
    const { freshDraft } = load(['route-request'], ['freshDraft']);
    const page = await formWith(null, {
        'GET /api/proxy/trade-routes/choices': () => ({
            body: {
                ...CHOICES,
                categories: [{ id: 'metal', name: 'Metal' }],
                connections: [
                    {
                        gatewayOrbitId: 'near',
                        otherGatewayOrbitId: 'far',
                        starSystemName: 'Stanton',
                        otherStarSystemName: 'Pyro',
                    },
                ],
            },
        }),
    });
    const fresh = new Map(leaves(freshDraft()));
    const changed = new Set();
    const note = () => {
        for (const [path, value] of leaves(page.kept().draft)) {
            if (value !== fresh.get(path)) changed.add(path);
        }
    };
    const set = (path, value) => page.press(`[data-route-set="${path}"][data-value="${value}"]`);
    const toggle = (path, value) =>
        page.press(`[data-route-toggle="${path}"][data-value="${value}"]`);
    const flag = async (path) => {
        const box = page.document.querySelector(`[data-route-flag="${path}"]`);
        box.checked = true;
        box.fire('change');
        await settle();
    };

    await choose(page, '#route-add-type', 'cutlass');
    await set('maxStops', 4);
    await choose(page, '#route-start', 'a');
    await choose(page, '#route-end', 'b');
    await set('objective', 'MAX_PROFIT');
    await choose(page, '#route-time-limit', '90');
    await toggle('places.starSystemIds', 'pyro');
    await toggle('places.locationKinds', 'CITY');
    await toggle('places.loadingModes', 'AUTO_LOAD');
    await flag('places.refuellingOnly');
    await flag('places.armisticeOnly');
    await set('places.monitoring', 'MONITORED');
    await choose(page, '#route-pick-forced', 'c');
    await choose(page, '#route-pick-included', 'gold');
    await choose(page, '#route-pick-banned', 'spice');
    await page.press('[data-route-connection="0"]');
    await toggle('avoided.starSystemIds', 'stanton');
    await toggle('commodities.categoryIds', 'metal');
    await choose(page, '#route-commodity-limit', '2');
    await flag('commodities.illegalAllowed');
    await flag('commodities.warningAllowed');
    await flag('offers.probablyAvailableOnly');
    await choose(page, '#route-max-danger', '2.5');
    await choose(page, '#route-max-bugs', '3');
    await choose(page, '#route-min-availability', '50');
    await choose(page, '#route-planned-runs', '3');
    await choose(page, '#route-safety-margin', '0');
    note();
    await set('objective', 'FASTEST');
    await choose(page, '#route-minimum-profit', '5000');
    await flag('roundTrip');
    await choose(page, '#route-pick-excluded', 'b');
    note();

    assert.deepEqual(
        [...fresh.keys()].filter((path) => !changed.has(path)),
        [],
    );
});

test('the stop counts end at the limit of a search', async () => {
    const offered = async (searchStops) => {
        const page = await formWith(null, {
            'GET /api/proxy/trade-routes/choices': () => ({
                body: { ...CHOICES, limits: { ...LIMITS, searchStops } },
            }),
        });
        return page.document
            .querySelectorAll('[data-route-set="maxStops"]')
            .map((button) => button.textContent);
    };

    assert.deepEqual(await offered(6), ['2', '3', '4', '5', '6']);
    assert.deepEqual(await offered(3), ['2', '3']);
});

test('the time limit ends where a request may not name a longer one', async () => {
    const page = await formWith({ ships: [TYPE] });

    assert.equal(page.document.getElementById('route-time-limit').getAttribute('max'), '100000');
});

test('a kept number above the limit of today is cut to it, and the form says so', async () => {
    const page = await formWith({
        ships: [TYPE],
        maxStops: 9,
        objective: 'MAX_PROFIT',
        timeLimitMinutes: 250_000,
    });
    const lines = () =>
        page.document
            .querySelectorAll('[data-route-cut]')
            .filter((line) => !line.hidden)
            .map((line) => line.textContent);

    assert.equal(page.document.getElementById('route-time-limit').value, '100000');
    assert.equal(
        page.document.querySelector('[data-route-set="maxStops"][aria-pressed="true"]').textContent,
        '6',
    );
    assert.deepEqual(lines(), ['cut.maxStops<6|{1}>', 'cut.timeLimitMinutes<100.000|{1}>']);

    await page.press('[data-route-set="maxStops"][data-value="4"]');
    assert.deepEqual(lines(), ['cut.timeLimitMinutes<100.000|{1}>']);
    await choose(page, '#route-time-limit', '90');
    assert.deepEqual(lines(), []);
    await choose(page, '#route-planned-runs', '500');
    assert.deepEqual(lines(), ['cut.plannedRuns<100|{1}>']);
    assert.equal(page.kept().draft.timeLimitMinutes, 90);
});

test('the safety margin stays between 0 and 25 percent, an empty field is the usual one', async () => {
    const page = await formWith({ ships: [TYPE], safetyMarginPercent: 0 });
    const margin = page.document.getElementById('route-safety-margin');
    const kept = async (value) => {
        await choose(page, '#route-safety-margin', value);
        return page.kept().draft.safetyMarginPercent;
    };

    assert.equal(margin.value, '0');
    assert.equal(await kept('10'), 10);
    assert.equal(await kept('0'), 0);
    assert.equal(await kept('40'), 25);
    assert.match(
        page.document.getElementById('route-cut-margin').textContent,
        /^cut\.safetyMarginPercent<25\|/,
    );
    assert.equal(await kept(''), 5);
});

/** Loads the page's number fields and edits the displayed text before its canonical value is read. */
function numberEditor({ window, document }, id) {
    const field = document.getElementById(id);
    const native = Object.getOwnPropertyDescriptor(field.constructor.prototype, 'value');
    for (const input of document.querySelectorAll('input[data-number-input]')) {
        input.setCustomValidity = (text) => (input.validationMessage = text);
    }
    vm.runInNewContext(bundleModule('kernel/krt-number-input.js'), {
        window,
        document,
        HTMLInputElement: field.constructor,
        InputEvent: Object,
        MutationObserver: globalThis.MutationObserver,
    });
    return (text) => {
        native.set.call(field, text);
        const event = { type: 'input', target: field, inputType: 'insertFromPaste', data: text };
        document.dispatchEvent(event);
        field.fire('input', event);
        field.fire('change');
        field.fire('blur');
        return native.get.call(field);
    };
}

test('changing the commodity limit to unlimited replans cargo on the same route', async () => {
    const result = route([stop('a', []), stop('b', [])]);
    const search = 'POST /api/proxy/trade-routes/jobs/search';
    const replan = 'POST /api/proxy/trade-routes/jobs/replan';
    const page = await formWith(
        { ships: [TYPE] },
        { [search]: (request) => ({ body: job([result], { request }) }) },
    );
    await page.press('#route-search');
    assert.equal(page.asked(search)[0].payload.commodities.maxDistinctCommodities, 3);
    await choose(page, '#route-commodity-limit', '0');
    assert.equal(page.document.getElementById('route-changed').hidden, false);
    await page.press('[data-route-changed="replan"]');
    assert.equal(page.asked(replan)[0].payload.edit.request.commodities.maxDistinctCommodities, 0);
});

test('a large commodity limit stays whole and clearing the field restores the default', async () => {
    const page = await formWith({ ships: [TYPE], commodities: { maxDistinctCommodities: 0 } });
    const id = 'route-commodity-limit';
    const cut = page.document.getElementById('route-cut-commodities');
    assert.equal(page.document.getElementById(id).value, '0');
    const paste = numberEditor(page, id);
    assert.equal(paste('2147483647'), '2147483647');
    assert.equal(cut.hidden, true);
    assert.equal(paste('2147483648'), '2147483647');
    assert.equal(cut.hidden, false);
    assert.equal(paste(''), '3');
    assert.equal(page.form().commodities.maxDistinctCommodities, 3);
    assert.equal(cut.hidden, true);
});

test('the form sends the chosen commodity limit per ship and resets it to three', async () => {
    const page = await formWith({ ships: [TYPE] });
    const field = page.document.getElementById('route-commodity-limit');
    assert.equal(field.value, '3');
    const paste = numberEditor(page, field.id);
    const search = 'POST /api/proxy/trade-routes/jobs/search';
    assert.equal(paste('0'), '0');
    assert.equal(page.form().commodities.maxDistinctCommodities, 0);
    for (const malformed of ['-2', '1.5', '1,5', '1x5']) {
        assert.equal(paste(malformed), malformed);
        await choose(page, '#route-planned-runs', '2');
        await page.press('#route-search');
        assert.equal(page.asked(search).length, 0);
        assert.equal(page.document.activeElement.id, field.id);
        assert.equal(field.getAttribute('aria-invalid'), 'true');
        assert.equal(page.kept().draft.commodities.maxDistinctCommodities, 0);
    }
    assert.equal(paste('2'), '2');
    assert.equal(field.hasAttribute('aria-invalid'), false);
    await page.press('#route-search');
    assert.equal(page.asked(search)[0].payload.commodities.maxDistinctCommodities, 2);
    await page.press('#route-reset');
    assert.equal(field.value, '3');
});

test('a pasted fraction stays visible and blocks planning until the margin is corrected', async () => {
    const page = await formWith({ ships: [TYPE], startTerminalId: 'a', endTerminalId: 'b' });
    const paste = numberEditor(page, 'route-safety-margin');
    const field = page.document.getElementById('route-safety-margin');
    const search = 'POST /api/proxy/trade-routes/jobs/search';

    assert.equal(field.valueAsNumber, 5);
    assert.equal(paste('7'), '7');
    assert.equal(paste('1,5'), '1,5');
    assert.ok(Number.isNaN(field.valueAsNumber));
    await page.press('#route-search');
    assert.equal(page.asked(search).length, 0);
    assert.equal(field.getAttribute('aria-invalid'), 'true');
    assert.ok(page.document.activeElement === field);
    assert.equal(page.kept().draft.safetyMarginPercent, 7);

    assert.equal(paste('5,0'), '5');
    assert.equal(field.valueAsNumber, 5);
    assert.equal(field.hasAttribute('aria-invalid'), false);
    await page.press('#route-search');
    assert.equal(page.asked(search)[0].payload.safetyMarginPercent, 5);
});

test('invalid margins survive other edits and never enter a route built from the form', async () => {
    const page = await formWith({ ships: [TYPE], startTerminalId: 'a', endTerminalId: 'b' });
    const paste = numberEditor(page, 'route-safety-margin');
    const field = page.document.getElementById('route-safety-margin');
    const error = page.document.getElementById('route-margin-error');
    const cut = page.document.getElementById('route-cut-margin');
    assert.equal(paste('40'), '25');
    assert.equal(cut.hidden, false);
    for (const text of ['1.5', '25,01', '1.0001', '1e1', '1x5', '-5', '5..0']) {
        assert.equal(paste(text), text);
        assert.equal(cut.hidden, true);
        assert.equal(error.hidden, false);
        assert.ok(error.textContent);
        await choose(page, '#route-planned-runs', '3');
        assert.equal(field.getAttribute('aria-invalid'), 'true');
        assert.equal(page.form().safetyMarginPercent, 25);
        await page.press('#route-build');
        assert.equal(page.asked('POST /api/proxy/trade-routes/jobs/replan').length, 0);
        assert.ok(page.document.activeElement === field);
    }
    await page.press('#route-reset');
    assert.equal(field.value, '5');
    assert.equal(error.hidden, true);
    assert.equal(paste('0.00'), '0');
    assert.equal(page.form().safetyMarginPercent, 0);
    assert.equal(paste(''), '5');
    assert.equal(page.form().safetyMarginPercent, 5);
});

test('a restored whole margin above the limit is capped before the next search', async () => {
    const page = await formWith({ ships: [TYPE], safetyMarginPercent: 40 });
    await page.press('#route-search');
    assert.equal(page.document.getElementById('route-safety-margin').value, '25');
    assert.equal(page.document.getElementById('route-cut-margin').hidden, false);
    assert.equal(
        page.asked('POST /api/proxy/trade-routes/jobs/search')[0].payload.safetyMarginPercent,
        25,
    );
});

test('a changed request cannot replan cargo with an invalid margin', async () => {
    const result = route([stop('a', []), stop('b', [])]);
    const page = await formWith(
        { ships: [TYPE] },
        {
            'POST /api/proxy/trade-routes/jobs/search': (request) => ({
                body: job([result], { request }),
            }),
        },
    );
    const paste = numberEditor(page, 'route-safety-margin');
    await page.press('#route-search');
    paste('7');
    assert.equal(page.document.getElementById('route-changed').hidden, false);
    paste('7.1');
    await page.press('[data-route-changed="replan"]');
    assert.equal(page.asked('POST /api/proxy/trade-routes/jobs/replan').length, 0);
    assert.equal(page.document.activeElement.id, 'route-safety-margin');
});

test('the limits on ratings are those a request may name', async () => {
    const page = await formWith({ ships: [TYPE] });
    const means = ['', '1', '1.5', '2', '2.5', '3', '3.5', '4', '4.5'];

    assert.deepEqual(valuesOf(page, 'route-max-danger'), means);
    assert.deepEqual(valuesOf(page, 'route-max-bugs'), means);
    assert.deepEqual(valuesOf(page, 'route-min-availability'), [
        '',
        '10',
        '20',
        '30',
        '40',
        '50',
        '60',
        '70',
        '80',
        '90',
    ]);
});

test('a picker lists all its entries and says when none matches', async () => {
    const page = await formWith({ ships: [TYPE] });
    const own = page.document.getElementById('route-add-own');
    const pickers = page.document.querySelectorAll('select').filter((field) => field.searchable);

    assert.ok(pickers.length > 4);
    for (const { searchable } of pickers) {
        assert.equal(searchable.noResultsText, 'pick.none<{0}|{1}>');
    }
    assert.equal(own.searchable.maxResults, own.querySelectorAll('option').length - 1);
});

test('a group of toggles without a toggle is hidden', async () => {
    const page = await formWith({ ships: [TYPE] });
    const groups = page.document.querySelectorAll('.krt-toggles');

    assert.ok(groups.some((group) => group.parentElement.hidden));
    for (const group of groups) {
        assert.equal(group.parentElement.hidden, group.childElementCount === 0);
    }
});

test('a kept limit nobody can choose is dropped', async () => {
    const offers = { maxDanger: 5, maxBugs: 2.5, minAvailabilityPercent: 100 };
    const page = await formWith({ ships: [TYPE], offers });
    await page.press('#route-search');

    const [{ payload }] = page.asked('POST /api/proxy/trade-routes/jobs/search');
    assert.equal(payload.offers.maxDanger, null);
    assert.equal(payload.offers.maxBugs, 2.5);
    assert.equal(payload.offers.minAvailabilityPercent, null);
});

test('a change of one ship leaves the others and the focus alone', async () => {
    const page = await formWith({ ships: [TYPE, { ...TYPE, quantumDriveId: 'x' }] });
    const other = page.document.getElementById('route-ship-1-reserve');
    other.focus();
    other.value = '7';
    await choose(page, '#route-ship-0-reserve', '3');

    assert.ok(page.document.getElementById('route-ship-1-reserve') === other);
    assert.ok(page.document.activeElement === other);
    assert.equal(other.value, '7');
});

test('an arriving drive list leaves a typed number alone', async () => {
    const page = await formWith({ ships: [TYPE] });
    const { RouteShips } = page.module;
    const box = page.document.createElement('div');
    page.document.body.append(box);
    const list = Promise.withResolvers();
    const draft = { ships: [TYPE] };
    const ships = new RouteShips(
        box,
        { typesById: new Map(), ownById: new Map(), shipName: () => 'C', limits: { ships: 10 } },
        () => list.promise,
        () => ships.render(draft),
    );
    ships.render(draft);
    const reserve = box.querySelector('[data-ship-number="reservedScu"]');
    reserve.focus();
    reserve.value = '12';
    list.resolve({ drives: [{ id: 'q', name: 'Quick' }] });
    await settle();

    assert.equal(box.querySelectorAll('option').length, 2);
    assert.ok(box.querySelector('[data-ship-number="reservedScu"]') === reserve);
    assert.ok(page.document.activeElement === reserve);
    assert.equal(reserve.value, '12');
});

test('a number out of bounds shows as it was taken', async () => {
    const page = await formWith({ ships: [{ ...TYPE, count: 10 }] });
    const count = await choose(page, '#route-ship-0-count', '99');
    assert.equal(count.value, '10');
});

test('the form says why a ship is not added', async () => {
    const page = await formWith({ ships: [{ hangarShipId: 'mine', reservedScu: 0 }] });
    await choose(page, '[data-route-add="own"]', 'mine');
    assert.match(page.did.errors.join(), /ships\.listed/);

    await choose(page, '#route-ship-0-reserve', '0');
    const full = await formWith({ ships: [{ ...TYPE, count: 10 }] });
    await choose(full, '[data-route-add="type"]', 'cutlass');
    assert.match(full.did.errors.join(), /ships\.full<10/);
});

/** The member's ship, which flies slowly as it is and has loadouts of its own. */
const OWN = {
    ...SHIPS.own[0],
    outfit: { scu: 10, scuEstimated: false, refusal: null, drive: 'UNKNOWN' },
    defaultOutfit: { scu: 46, scuEstimated: true, refusal: null, drive: 'KNOWN' },
    loadouts: [
        {
            id: 'empty',
            name: 'Fighter',
            outfit: { scu: 0, scuEstimated: false, refusal: 'NO_CARGO_SPACE', drive: 'KNOWN' },
        },
    ],
};
const ownShips = (own) => ({
    [SUMMARY]: () => ({ body: { ...SHIPS, own: [own] } }),
});

const DEFERRED = { ...OWN, loadouts: [], loadoutSummary: { hasRoom: true } };
const DETAIL = `${SHIP_CHOICES}/mine`;
const STORED_SHIP = {
    hangarShipId: 'mine',
    reservedScu: 0,
    loadout: { kind: 'STORED', loadoutId: 'empty' },
};

test('only adding a ship with saved variants reads its outfits, once per selection', async () => {
    const none = OWN.loadouts[0].outfit;
    const deferred = { ...DEFERRED, outfit: none, defaultOutfit: none };
    const own = [
        deferred,
        { ...deferred, id: 'refused', loadoutSummary: { hasRoom: false } },
        { ...deferred, id: 'other' },
        { ...SHIPS.own[0], id: 'standard' },
    ];
    const page = await formWith(
        { ships: [TYPE] },
        {
            [SUMMARY]: () => ({ body: { ...SHIPS, own } }),
            [DETAIL]: () => ({ body: OWN }),
        },
    );
    const option = (id) =>
        page.document.querySelector(`[data-route-add="own"] option[value="${id}"]`);
    assert.equal(option('mine').hasAttribute('disabled'), false);
    assert.equal(option('refused').hasAttribute('disabled'), true);
    await choose(page, '[data-route-add="own"]', 'standard');
    assert.equal(page.asked(DETAIL).length, 0);
    await choose(page, '[data-route-add="own"]', 'mine');
    await choose(page, '#route-ship-2-loadout', 'STORED:empty');
    await choose(page, '#route-ship-2-reserve', '7');
    assert.deepEqual(
        page.did.asked
            .filter(({ call }) => call.startsWith(`${SHIP_CHOICES}/`))
            .map(({ call }) => call),
        [DETAIL],
    );
    assert.deepEqual(page.form().ships[2].loadout, STORED_SHIP.loadout);
});

test('a late refusal keeps focus and typed cargo beside the current ship name and type', async () => {
    const read = later();
    const page = await formWith(
        { ships: [STORED_SHIP] },
        { ...ownShips(DEFERRED), [DETAIL]: () => read.answer },
    );
    const input = page.document.getElementById('route-ship-0-reserve');
    input.focus();
    input.value = '12';
    await read.arrive({
        body: { ...OWN, name: 'Renamed', typeName: 'Cutlass', shipTypeId: 'cutlass' },
    });

    const tile = page.document.querySelector('[data-route-ship]').textContent;
    assert.match(tile, /Renamed \(Cutlass\).*refusal\.NO_CARGO_SPACE/s);
    assert.doesNotMatch(tile, /Rosi|Hull C/);
    for (const selector of ['[data-route-summary="ships"]', '[data-route-line]']) {
        const summary = page.document.querySelector(selector).textContent;
        assert.match(summary, /Renamed \(Cutlass\)/);
        assert.doesNotMatch(summary, /Rosi|Hull C/);
    }
    assert.equal(page.asked(DRIVES).length, 1);
    assert.ok(page.document.getElementById('route-ship-0-reserve') === input);
    assert.ok(page.document.activeElement === input);
    assert.equal(input.value, '12');
    input.fire('change');
    assert.equal(page.form().ships[0].reservedScu, 12);
});

for (const action of ['search', 'build']) {
    test(`a late drive restriction explains why the first ${action} needs another press`, async () => {
        const read = later();
        const controls = later();
        const search = 'POST /api/proxy/trade-routes/jobs/search';
        const page = await formWith(
            { ships: [STORED_SHIP], objective: 'FASTEST', minimumProfit: 5, startTerminalId: 'a' },
            {
                ...ownShips(DEFERRED),
                [DETAIL]: () => read.answer,
                [search]: (request) => ({ body: job([], { request }) }),
            },
            {},
            { loadPlanner: () => controls.answer },
        );
        await page.press(`#route-${action}`);
        await read.arrive({ body: { ...OWN, loadouts: [] } });
        await controls.arrive();
        assert.deepEqual(page.did.errors, ['drive.changed<{0}|{1}>']);
        assert.equal(page.kept().draft.objective, 'MAX_PROFIT');
        assert.equal(page.kept().draft.minimumProfit, null);
        assert.equal(page.asked(search).length, 0);
        assert.equal(page.kept().built, null);
        await page.press(`#route-${action}`);
        assert.equal(page.asked(search).length, action === 'search' ? 1 : 0);
        if (action === 'build') assert.equal(page.kept().built.startTerminalId, 'a');
    });
}

test('a late outfit correction does not cancel opening the flight', async () => {
    const read = later();
    const controls = later();
    const flight = 'GET /api/proxy/trade-routes/flight';
    const page = await formWith(
        { ships: [STORED_SHIP], objective: 'FASTEST', minimumProfit: 5 },
        {
            ...ownShips(DEFERRED),
            [DETAIL]: () => read.answer,
            [flight]: () => ({ status: 204 }),
        },
        {},
        { hash: '#flight', loadPlanner: () => controls.answer },
    );
    await read.arrive({ body: { ...OWN, loadouts: [] } });
    assert.equal(page.form().objective, 'MAX_PROFIT');
    assert.equal(page.window.location.hash, '#flight');
    await controls.arrive();
    assert.equal(page.asked(flight).length, 1);
    assert.deepEqual(page.did.errors, ['flight.none<{0}|{1}>']);
    assert.equal(page.window.location.hash, '');
});

for (const [objective, limit, value] of [
    ['FASTEST', 'minimumProfit', 5],
    ['MAX_PROFIT', 'timeLimitMinutes', 20],
]) {
    test(`a late unknown drive drops ${limit} and flags the difference from a shown result`, async () => {
        const read = later();
        const search = 'POST /api/proxy/trade-routes/jobs/search';
        const result = route([stop('a', []), stop('b', [])]);
        const page = await formWith(
            { ships: [STORED_SHIP], objective, [limit]: value },
            {
                ...ownShips(DEFERRED),
                [DETAIL]: () => read.answer,
                [search]: (request) => ({ body: job([result], { request }) }),
            },
        );
        await page.press('#route-search');
        const changed = page.document.getElementById('route-changed');
        assert.equal(changed.hidden, true);
        assert.equal(page.kept().asked[limit], value);
        await read.arrive({ body: { ...OWN, loadouts: [] } });
        assert.equal(changed.hidden, false);
        assert.equal(page.kept().asked[limit], value);
        for (const draft of [page.kept().draft, page.form()]) {
            assert.equal(draft.objective, 'MAX_PROFIT');
            assert.equal(draft[limit], null);
            assert.deepEqual(draft.ships[0].loadout, STORED_SHIP.loadout);
        }
    });
}

for (const [data, path] of [
    [{ savedRoute: 'route' }, 'saved/route/open'],
    [{ flownFlight: 'flight' }, 'flight-history/flight/replan'],
]) {
    for (const opens of [true, false]) {
        test(`${path} reads only the fleet that remains after ${opens ? 'success' : 'failure'}`, async () => {
            const opening = later();
            const other = { ...DEFERRED, id: 'other', shipTypeId: 'cutlass' };
            const detail = `${SHIP_CHOICES}/other`;
            const page = await formWith(
                { ships: [STORED_SHIP] },
                {
                    [SUMMARY]: () => ({ body: { ...SHIPS, own: [DEFERRED, other] } }),
                    [DETAIL]: () => ({ body: OWN }),
                    [detail]: () => ({
                        body: { ...OWN, id: other.id, shipTypeId: other.shipTypeId },
                    }),
                    [`POST /api/proxy/trade-routes/${path}`]: () => opening.answer,
                },
                data,
            );
            const details = () =>
                page.did.asked
                    .filter(({ call }) => call.startsWith(`${SHIP_CHOICES}/`))
                    .map(({ call }) => call);
            assert.deepEqual(details(), []);
            const request = { ships: [{ ...STORED_SHIP, hangarShipId: other.id }] };
            const opened = job([route([stop('a', []), stop('b', [])])], { request });
            const body = data.savedRoute
                ? { job: opened, route: { id: 'route', name: 'Gold' } }
                : opened;
            await opening.arrive(opens ? { status: 202, body } : { status: 404 });
            assert.deepEqual(details(), [opens ? detail : DETAIL]);
            assert.match(page.document.querySelector('[data-route-ship]').textContent, /Fighter/);
        });
    }
}

test('a restored outfit keeps its id and objective through a failed read and retry', async () => {
    const read = later();
    const page = await formWith(
        { ships: [STORED_SHIP], objective: 'PROFIT_PER_HOUR' },
        {
            ...ownShips(DEFERRED),
            [DETAIL]: () => read.answer,
        },
    );
    const tile = () => page.document.querySelector('[data-route-ship]').textContent;
    assert.equal(
        page.document.querySelector('[data-ship-loadout]').getAttribute('aria-busy'),
        'true',
    );
    assert.doesNotMatch(tile(), /mark\.loadoutGone|mark\.driveUnknown/);
    await read.arrive({ status: 403 });
    assert.match(tile(), /loadout\.lost/);
    assert.doesNotMatch(tile(), /mark\.loadoutGone|mark\.driveUnknown/);
    await choose(page, '#route-ship-0-reserve', '7');
    assert.deepEqual(page.form().ships[0].loadout, STORED_SHIP.loadout);
    assert.equal(page.form().objective, 'PROFIT_PER_HOUR');
    assert.equal(page.asked(DETAIL).length, 1);
    page.answers[DETAIL] = () => ({ body: OWN });
    await page.press('[data-route-loadouts="mine"]');
    assert.equal(page.asked(DETAIL).length, 2);
    assert.match(tile(), /0 SCU.*refusal\.NO_CARGO_SPACE.*Fighter/s);
    assert.doesNotMatch(tile(), /mark\.loadoutGone|loadout\.lost/);
    assert.equal(page.document.querySelector('[data-value="PROFIT_PER_HOUR"]').disabled, false);
});

test('removing and reselecting a ship ignores its late first answer and keeps the new choice', async () => {
    const first = later();
    const page = await formWith(
        { ships: [STORED_SHIP] },
        {
            ...ownShips(DEFERRED),
            [DETAIL]: () => first.answer,
        },
    );
    await page.press('[data-route-ship-remove]');
    page.answers[DETAIL] = () => ({ body: OWN });
    await choose(page, '[data-route-add="own"]', 'mine');
    await choose(page, '[data-ship-loadout]', 'DEFAULT');
    assert.equal(page.asked(DETAIL).length, 2);
    await first.arrive({ body: { ...OWN, loadouts: [], defaultOutfit: OWN.outfit } });
    const tile = page.document.querySelector('[data-route-ship]').textContent;
    assert.match(tile, /46 SCU.*Fighter/s);
    assert.doesNotMatch(tile, /mark\.driveUnknown|loadout\.lost/);
});

test('restored ships read in parallel and only a completed list establishes a missing outfit', async () => {
    const first = later();
    const other = { ...DEFERRED, id: 'other' };
    const page = await formWith(
        { ships: [STORED_SHIP, { hangarShipId: other.id }] },
        {
            [SUMMARY]: () => ({ body: { ...SHIPS, own: [DEFERRED, other] } }),
            [DETAIL]: () => first.answer,
            [`${SHIP_CHOICES}/other`]: () => ({ body: { ...OWN, id: other.id } }),
        },
    );
    const tiles = () => page.document.querySelectorAll('[data-route-ship]');
    assert.doesNotMatch(tiles()[0].textContent, /mark\.loadoutGone/);
    assert.match(tiles()[1].textContent, /Fighter/);
    await first.arrive({ body: { ...OWN, loadouts: [] } });
    assert.match(tiles()[0].textContent, /10 SCU.*mark\.driveUnknown.*mark\.loadoutGone/s);
});

test('a ship is described with the loadout the member picked', async () => {
    const page = await formWith(
        { ships: [{ hangarShipId: 'mine', reservedScu: 0 }] },
        ownShips(OWN),
    );
    const tile = () => page.document.querySelector('[data-route-ship]').textContent;
    const fastest = page.document.querySelector('[data-value="PROFIT_PER_HOUR"]');
    assert.match(tile(), /10 SCU.*mark\.driveUnknown/s);
    assert.equal(fastest.disabled, true);

    await choose(page, '[data-ship-loadout]', 'DEFAULT');
    assert.match(tile(), /46 SCU.*mark\.scuEstimated/s);
    assert.doesNotMatch(tile(), /mark\.driveUnknown/);
    assert.equal(fastest.disabled, false);

    await choose(page, '[data-ship-loadout]', 'STORED:empty');
    assert.match(tile(), /0 SCU.*refusal\.NO_CARGO_SPACE/s);
});

test('a chosen loadout that is gone flies the active one and says so', async () => {
    const page = await formWith(
        {
            ships: [
                {
                    hangarShipId: 'mine',
                    reservedScu: 0,
                    loadout: { kind: 'STORED', loadoutId: 'deleted' },
                },
            ],
        },
        ownShips(OWN),
    );
    const tile = () => page.document.querySelector('[data-route-ship]').textContent;
    assert.match(tile(), /10 SCU.*mark\.driveUnknown.*mark\.loadoutGone/s);

    await choose(page, '[data-ship-loadout]', 'STORED:empty');
    assert.doesNotMatch(tile(), /mark\.loadoutGone/);
});

test('a ship that is gone itself says nothing of its loadout', async () => {
    const chosen = { kind: 'STORED', loadoutId: 'deleted' };
    const page = await formWith(
        { ships: [{ hangarShipId: 'mine', reservedScu: 0, loadout: chosen }] },
        ownShips(OWN),
    );
    const ships = new page.module.RouteShips(
        page.document.createElement('div'),
        { ownById: new Map([['mine', OWN]]) },
        async () => ({}),
        () => {},
    );

    assert.equal(ships.loadoutGone({ hangarShipId: 'mine', loadout: chosen }), true);
    assert.equal(ships.loadoutGone({ hangarShipId: 'sold', loadout: chosen }), false);
});

test('a ship with frozen values is described with the drive that counts', async () => {
    const drive = (...estimates) => ({ source: 'FACTORY', crafted: false, estimates, values: {} });
    const marksOf = async (known, frozen, chosen = {}) => {
        const values = { scu: 46, containerSizes: [], scuEstimated: false, drive: frozen };
        const page = await formWith(
            { ships: [{ ...TYPE, values, ...chosen }] },
            {
                [SUMMARY]: () => ({
                    body: { own: [], types: [{ ...SHIPS.types[0], drive: known }] },
                }),
            },
        );
        const { textContent } = page.document.querySelector('[data-route-ship]');
        return textContent.match(/mark\.drive\w+/g) ?? [];
    };
    const unknown = ['mark.driveUnknown'];
    const estimated = ['mark.driveEstimated'];

    assert.deepEqual(await marksOf('KNOWN', null), unknown);
    assert.deepEqual(await marksOf('KNOWN', drive('SUBSTITUTE_VALUES')), estimated);
    assert.deepEqual(await marksOf('UNKNOWN', drive()), []);
    assert.deepEqual(await marksOf('ESTIMATED', drive()), []);
    assert.deepEqual(await marksOf('UNKNOWN', null, { quantumDriveId: 'x' }), []);
});

test('a ship can be chosen while one of its loadouts has room', async () => {
    const none = { scu: 0, scuEstimated: false, refusal: 'NO_CARGO_SPACE', drive: 'KNOWN' };
    const optionOf = async (own) => {
        const page = await formWith({ ships: [TYPE] }, ownShips(own));
        return page.document.querySelector('[data-route-add="own"] option[value="mine"]');
    };
    const open = await optionOf({ ...OWN, outfit: none });
    const shut = await optionOf({ ...OWN, outfit: none, defaultOutfit: none });

    assert.equal(open.hasAttribute('disabled'), false);
    assert.equal(shut.hasAttribute('disabled'), true);
});

test('the drives of a type are read once', async () => {
    const page = await formWith({ ships: [TYPE, { ...TYPE, quantumDriveId: 'x' }] });
    assert.equal(page.asked(DRIVES).length, 1);
});
