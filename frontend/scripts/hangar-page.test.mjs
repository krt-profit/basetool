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
 * Tests for the page „Meine Schiffe": the actions on the whole hangar name and follow the fleet's
 * size (REQ-HANGAR-002), a write reloads the list under its filters (REQ-HANGAR-045), and a
 * confirmation names the loadouts it concerns (REQ-LOADOUT-019).
 */

import assert from 'node:assert/strict';
import vm from 'node:vm';
import { fakePage } from './fake-page.mjs';
import { flattenModule, UI_STUBS } from './flatten-module.mjs';

const SOURCE = flattenModule('hangar/hangar.js', {
    ...UI_STUBS,
    '/js/kernel/krt-fetch.js': `const krtFetch = {
        swap(opts) { __ui.swaps.push(opts.url); return Promise.resolve(true); },
        bindSwap(opts, navigate) { __ui.page = navigate ?? ((url) => krtFetch.swap({ ...opts, url })); },
        getJson(url) {
            __ui.reads.push(url);
            return __ui.counts ? Promise.resolve(__ui.counts) : Promise.reject(new Error('down'));
        },
        write(opts) { __ui.writes.push(opts.url); opts.onSuccess(null); return Promise.resolve(); },
    };`,
    '/js/kernel/toast.js': `function showFrontendErrorToast() {}
    function showFrontendSuccessToast() {}
    function showKrtConfirm(title, message) {
        __ui.asked.push(message);
        return Promise.resolve(__ui.confirmed);
    }`,
    '/js/kernel/krt-live-sync.js': `const krtLiveSync = {
        createReceiver() {
            return { beginRefresh(container) {
                __ui.readsStarted.push(container);
                return (keys) => __ui.readsFinished.push([...keys].sort().join(','));
            } };
        },
        sendChanged(topic) { __ui.sent.push(topic); },
    };`,
    '/js/kernel/event-delegation.js':
        'const krtEvents = { on(type, name, fn) { __ui.handlers[name] = fn; } };',
    '/js/kernel/safe-url.js':
        'function assignFormAction() {}\nfunction safeSameOriginUrl(url) { return url; }',
    '/js/kernel/unsaved-changes.js':
        'function releaseUnsavedChanges() {}\nfunction resetUnsavedChanges() {}',
    '/js/kernel/krt-drafts.js': 'function setDraftKey() {}',
    '/js/kernel/krt-form-hint.js': 'function showFormHint() {}',
    '/js/kernel/krt-list-filter.js':
        'function bindListFilter(opts) { __ui.filter = opts.navigate ?? ((url) => krtFetch.swap({ url, container: opts.results, history: true })); }',
    '/js/kernel/krt-location-filter.js': 'function bindLocationFilter() {}',
    '/js/hangar/ship-type-picker.js': 'function bindShipTypePicker() { return () => {}; }',
    '/js/hangar/ship-unit-change.js': `const createShipSelection = () => ({
        selected: new Set(), checks: () => [], render() {},
    });
    function formatMessage(template, args) { return template.replace('{0}', String(args[0])); }
    function loanerUnitContext() { return { loaners: 0, hint: '' }; }
    function presetUnitSelect() {}
    function reportBulkUnitOutcome() {}`,
    '/js/hangar/loaner-dialog.js': 'function bindLoanerDialog() {}',
    '/js/hangar/loaner-visibility.js':
        'function bindLoanerVisibility() { return () => {}; }\nfunction syncHiddenLoanerCount() {}',
    '/js/hangar/hangar-kind-filter.js': 'function syncKindCounts() {}',
    '/js/hangar/ship-origin.js':
        'function bindOriginField() { return { show() {}, reset() {}, read() { return null; } }; }\nfunction bulkChangeOrigin() {}',
    '/js/hangar/ship-concept.js': 'function bindConceptShipType() { return () => {}; }',
    '/js/hangar/hangar-import.js': 'function initHangarImport() {}',
});

const ORISON = '5a1c1f5e-0d3a-4a34-9d6e-3f1f0a4d2b11';

let failures = 0;

/** Runs one named case, recording rather than throwing so every case reports. */
async function test(name, fn) {
    try {
        await fn();
        console.log(`ok - ${name}`);
    } catch (e) {
        failures += 1;
        console.error(`not ok - ${name}\n${e.stack}`);
    }
}

/**
 * Opens the page.
 *
 * @param {string} [search] the address's query
 */
function open(search = '') {
    const page = fakePage({
        path: '/hangar',
        search,
        selectors: {
            '#hangar-results': 'hangar-results',
            '[data-trigger="hangar-open-home"]': 'set-home-location-btn',
        },
    });
    page.element('hangar-results').dataset.liveSyncTopic = 'hangar';
    const ui = {
        readsStarted: [],
        readsFinished: [],
        sent: [],
        swaps: [],
        writes: [],
        reads: [],
        asked: [],
        handlers: {},
        counts: { ofShip: 0, total: 0 },
        confirmed: true,
    };
    vm.runInContext(
        SOURCE,
        vm.createContext({
            __ui: ui,
            ...page.globals,
            hangarI18n: {
                homeBodyTemplate: 'Ort von {0} Schiffen',
                homeBodyAll: 'Ort aller Schiffe',
                typeChangeText: 'bleiben',
                typeChangeUnknown: 'vielleicht',
            },
            hangarConflict: {},
        }),
    );
    page.document.fire('DOMContentLoaded');
    return {
        ui,
        element: page.element,
        /** Swaps the list to one whose stats name the fleet's size, null when it is unknown. */
        swap(total) {
            const stats = page.element('hangar-stats');
            if (total === null) stats.removeAttribute('data-total');
            else stats.setAttribute('data-total', total);
            page.document.fire('krt:swapped', {
                detail: { container: page.element('hangar-results') },
            });
        },
        /** Opens the home-location dialog and returns its text. */
        homeText() {
            ui.handlers['hangar-open-home'](page.element('set-home-location-btn'));
            return page.element('home-location-body').textContent;
        },
    };
}

for (const action of ['filter', 'page']) {
    await test(`a hangar ${action} waits for the local read before applying loadout changes`, async () => {
        const { ui } = open();
        const url = '/hangar?search=Cutlass&page=2';
        ui[action](url);
        assert.deepEqual(ui.readsStarted, ['#hangar-results']);
        assert.deepEqual(ui.readsFinished, []);
        await new Promise((resolve) => setImmediate(resolve));
        assert.deepEqual(ui.swaps, [url]);
        assert.deepEqual(ui.readsFinished, ['loadouts,ships']);
        assert.deepEqual(ui.sent, []);
    });
}

const FLEET_ACTIONS = ['set-home-location-btn', 'delete-all-ships-btn'];

await test('the dialog and the tab name the size of the fleet the list brings', () => {
    const p = open(`?locationId=${ORISON}`);
    p.swap(40);
    assert.equal(p.homeText(), 'Ort von 40 Schiffen');
    assert.equal(p.element('hangar-tab-count-mine').textContent, '40');
});

await test('the actions on the hangar close only when it is empty', () => {
    const p = open();
    p.swap(0);
    FLEET_ACTIONS.forEach((id) => assert.equal(p.element(id).disabled, true, id));
    p.swap(1);
    FLEET_ACTIONS.forEach((id) => assert.equal(p.element(id).disabled, false, id));
});

await test('an unknown size keeps the actions open and names no number', () => {
    const p = open();
    p.swap(40);
    p.swap(null);
    FLEET_ACTIONS.forEach((id) => assert.equal(p.element(id).disabled, false, id));
    assert.equal(p.homeText(), 'Ort aller Schiffe');
});

await test('a write reloads the list with the place and the search it shows', () => {
    const p = open(`?search=Hull%2BC&locationId=${ORISON}`);
    p.element('delete-all-confirm-btn').fire('click');
    assert.deepEqual(p.ui.writes, ['/hangar/ships/all']);
    assert.deepEqual(p.ui.swaps, [`/hangar?search=Hull%2BC&locationId=${ORISON}`]);
});

/** Lets every settled promise run on. */
const settle = () => new Promise((resolve) => setTimeout(resolve, 0));

const LOST = { one: 'eins', many: '{0} weg', unknown: 'unbekannt' };

await test('emptying the hangar names all loadouts, and none when there is none', async () => {
    const p = open();
    const hint = p.element('delete-all-loadouts-hint');
    Object.assign(hint.dataset, LOST);
    for (const [counts, hidden, text] of [
        [{ ofShip: 0, total: 7 }, false, '7 weg'],
        [{ ofShip: 0, total: 1 }, false, 'eins'],
        [null, false, 'unbekannt'],
        [{ ofShip: 0, total: 0 }, true, null],
    ]) {
        p.ui.counts = counts;
        p.element('delete-all-ships-btn').fire('click');
        await settle();
        assert.equal(hint.hidden, hidden);
        if (text) assert.equal(hint.textContent, text);
    }
    assert.equal(p.ui.reads[0], '/hangar/loadout-counts');
});

await test('deleting a ship names its own loadouts', async () => {
    const p = open();
    const hint = p.element('delete-loadouts-hint');
    Object.assign(hint.dataset, LOST);
    p.ui.counts = { ofShip: 2, total: 9 };
    p.element('modal-delete-btn').setAttribute('data-action', `/hangar/${ORISON}/delete`);
    p.element('modal-delete-btn').fire('click');
    await settle();
    assert.equal(p.ui.reads[0], `/hangar/loadout-counts?shipId=${ORISON}`);
    assert.equal(hint.textContent, '2 weg');
});

await test('a new ship type asks first exactly when the ship may have loadouts', async () => {
    const save = async (type, counts, confirmed) => {
        const p = open();
        const button = p.element('edit');
        button.setAttribute('data-type', 'cutlass');
        button.setAttribute('data-action', `/hangar/${ORISON}/update`);
        p.element('ship-form').setAttribute('action', `/hangar/${ORISON}/update`);
        p.ui.handlers['hangar-edit-ship'](button);
        p.element('ship-type').value = type;
        Object.assign(p.ui, { counts, confirmed });
        p.element('ship-form').fire('submit');
        await settle();
        return [Array.from(p.ui.asked), p.ui.writes.length];
    };
    assert.deepEqual(await save('cutlass', { ofShip: 2, total: 2 }, false), [[], 1]);
    assert.deepEqual(await save('gladius', { ofShip: 0, total: 2 }, false), [[], 1]);
    assert.deepEqual(await save('gladius', { ofShip: 2, total: 2 }, true), [['bleiben'], 1]);
    assert.deepEqual(await save('gladius', { ofShip: 2, total: 2 }, false), [['bleiben'], 0]);
    assert.deepEqual(await save('gladius', null, false), [['vielleicht'], 0]);
});

if (failures > 0) {
    process.exitCode = 1;
}
