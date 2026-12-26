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
 * size (REQ-HANGAR-002), and a write reloads the list under its filters (REQ-HANGAR-045).
 */

import assert from 'node:assert/strict';
import vm from 'node:vm';
import { fakePage } from './fake-page.mjs';
import { flattenModule, UI_STUBS } from './flatten-module.mjs';

const SOURCE = flattenModule('hangar/hangar.js', {
    ...UI_STUBS,
    '/js/kernel/krt-fetch.js': `const krtFetch = {
        swap(opts) { __ui.swaps.push(opts.url); return Promise.resolve(true); },
        bindSwap() {},
        write(opts) { __ui.writes.push(opts.url); opts.onSuccess(null); return Promise.resolve(); },
    };`,
    '/js/kernel/krt-live-sync.js': 'const krtLiveSync = { createReceiver() {} };',
    '/js/kernel/event-delegation.js':
        'const krtEvents = { on(type, name, fn) { __ui.handlers[name] = fn; } };',
    '/js/kernel/safe-url.js':
        'function assignFormAction() {}\nfunction safeSameOriginUrl(url) { return url; }',
    '/js/kernel/unsaved-changes.js':
        'function releaseUnsavedChanges() {}\nfunction resetUnsavedChanges() {}',
    '/js/kernel/krt-drafts.js': 'function setDraftKey() {}',
    '/js/kernel/krt-form-hint.js': 'function showFormHint() {}',
    '/js/kernel/krt-list-filter.js': 'function bindListFilter() {}',
    '/js/kernel/krt-location-filter.js': 'function bindLocationFilter() {}',
    '/js/hangar/ship-type-picker.js': 'function bindShipTypePicker() { return () => {}; }',
    '/js/hangar/ship-unit-change.js': `const createShipSelection = () => ({
        selected: new Set(), checks: () => [], render() {},
    });
    function formatMessage(template) { return template; }
    function loanerUnitContext() { return { loaners: 0, hint: '' }; }
    function presetUnitSelect() {}
    function reportBulkUnitOutcome() {}`,
    '/js/hangar/loaner-dialog.js': 'function bindLoanerDialog() {}',
    '/js/hangar/loaner-visibility.js':
        'function bindLoanerVisibility() { return () => {}; }\nfunction syncHiddenLoanerCount() {}',
    '/js/hangar/hangar-kind-filter.js': 'function syncKindCounts() {}',
    '/js/hangar/ship-origin.js':
        'function bindOriginField() { return {}; }\nfunction bulkChangeOrigin() {}',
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
    const ui = { swaps: [], writes: [], handlers: {} };
    vm.runInContext(
        SOURCE,
        vm.createContext({
            __ui: ui,
            ...page.globals,
            hangarI18n: {
                homeBodyTemplate: 'Ort von {0} Schiffen',
                homeBodyAll: 'Ort aller Schiffe',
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

if (failures > 0) {
    process.exitCode = 1;
}
