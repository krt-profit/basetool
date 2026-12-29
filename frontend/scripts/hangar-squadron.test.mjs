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
 * Regression tests for the unit overview (REQ-HANGAR-013, REQ-LOADOUT-035): opened owner rows ask
 * for the lines to their loadouts, a new list opens the same rows again, and a peer's change shows
 * an open window anew. The list binding and the page sections are recording stand-ins.
 */

import assert from 'node:assert/strict';
import vm from 'node:vm';
import { flattenModule } from './flatten-module.mjs';

const STUBS = {
    '/js/kernel/krt-fetch.js': 'const krtFetch = { swap() {}, bindSwap() {} };',
    '/js/hangar/hangar-list.js': `function bindHangarList(sections, options) {
        __page.list = { sections, ...options };
    }`,
    '/js/kernel/krt-page-sections.js':
        'const krtPageSections = { create(config) { __page.sections.push(config); return config; } };',
};

/** An element with attributes and data. */
class HTMLElement {
    constructor(attributes = {}, dataset = {}) {
        this.attributes = attributes;
        this.dataset = dataset;
        this.hidden = true;
    }

    getAttribute(name) {
        return this.attributes[name] ?? null;
    }

    setAttribute(name, value) {
        this.attributes[name] = value;
    }

    addEventListener() {}

    closest(selector) {
        return selector === '.hangar-tree__toggle' ? this : null;
    }
}

/** Opens the overview with the rows of the given types, one of them without loadouts. */
function open(types, topic = 'hangar-units') {
    const page = { sections: [], asked: [], announced: 0 };
    const listeners = {};
    let toggles = [];
    let groups = {};
    const show = (shown) => {
        groups = {};
        toggles = shown.map((type, index) => {
            const loadoutsUrl = type === 'concept' ? undefined : `/lines?type=${type}`;
            groups[`rows-${index}`] = new HTMLElement({}, { shipType: type, loadoutsUrl });
            return new HTMLElement({ 'aria-controls': `rows-${index}`, 'aria-expanded': 'false' });
        });
    };
    show(types);
    const form = new HTMLElement();
    const results = new HTMLElement({}, { liveSyncTopic: topic });
    const controls = { 'squadron-results': results, 'squadron-filter-form': form };
    const fire = (type, event = {}) => (listeners[type] || []).forEach((fn) => fn(event));
    const document = {
        addEventListener: (type, fn) => (listeners[type] ||= []).push(fn),
        dispatchEvent(event) {
            if (event.type === 'krt:loadout-lines') {
                page.asked.push(event.detail.group.dataset.shipType);
            } else if (event.type === 'krt:loadouts-changed') page.announced += 1;
        },
        getElementById: (id) => controls[id] || groups[id] || null,
        querySelector: () => results,
        querySelectorAll: () => toggles,
    };
    const context = vm.createContext({
        __page: page,
        document,
        HTMLElement,
        Element: HTMLElement,
        CustomEvent: class {
            constructor(type, options = {}) {
                this.type = type;
                this.detail = options.detail;
            }
        },
        URLSearchParams,
        window: { location: { search: '', pathname: '/hangar/squadron' } },
    });
    vm.runInContext(flattenModule('hangar/hangar-squadron.js', STUBS), context);
    fire('DOMContentLoaded');
    return {
        page,
        form,
        results,
        toggle: (index) => fire('click', { target: toggles[index] }),
        swap(shown, id = 'squadron-results') {
            show(shown);
            fire('krt:swapped', { detail: { container: { id } } });
        },
        opened: () =>
            toggles
                .filter((toggle) => toggle.getAttribute('aria-expanded') === 'true')
                .map((toggle) => groups[toggle.getAttribute('aria-controls')])
                .filter((group) => !group.hidden)
                .map((group) => group.dataset.shipType),
        unit: (container) =>
            page.sections.find(
                (section) =>
                    section.topicClass === 'HANGAR_UNIT' &&
                    section.sections.ships.container === container,
            ),
    };
}

const cases = {
    'opened rows ask for their lines, closed ones and those without loadouts do not'() {
        const { page, toggle, opened } = open(['arrow', 'concept']);
        toggle(0);
        toggle(1);
        assert.deepEqual(opened(), ['arrow', 'concept']);
        assert.deepEqual(page.asked, ['arrow']);
        toggle(0);
        assert.deepEqual(opened(), ['concept']);
        assert.deepEqual(page.asked, ['arrow']);
    },
    'a new list opens the same types again, wherever they stand, and asks anew'() {
        const { page, toggle, swap, opened } = open(['arrow', 'cutlass', 'mole']);
        toggle(1);
        toggle(2);
        toggle(2);
        swap(['mole', 'arrow', 'cutlass']);
        assert.deepEqual(opened(), ['cutlass']);
        assert.deepEqual(page.asked, ['cutlass', 'mole', 'cutlass']);
    },
    'another swap leaves the rows'() {
        const { page, toggle, swap } = open(['arrow']);
        toggle(0);
        swap(['arrow'], 'other');
        assert.deepEqual(page.asked, ['arrow']);
    },
    'search and paging use the live list even when the unit has no room'() {
        const pinned = 'hangar-unit:9b12eec6-1c3e-454d-b04b-aec064de59aa';
        for (const topic of ['hangar-units', pinned, '']) {
            const { page, form, results, unit } = open(['arrow'], topic);
            assert.ok(page.list);
            assert.equal(page.list.sections, unit('#squadron-results'));
            assert.equal(page.list.sections.topic, topic);
            assert.equal(page.list.form, form);
            assert.equal(page.list.results, results);
            assert.equal(page.list.searchId, 'squadron-ship-filter');
            assert.equal(page.list.listPath, '/hangar/squadron');
        }
    },
    'a peer change and a resync reach the loadout window independently of a list read'() {
        const { page, unit } = open(['arrow']);
        const list = unit('#squadron-results');
        const dialog = unit('#loadout-window');
        assert.ok(dialog);
        assert.equal(dialog.topic, list.topic);
        assert.equal(dialog.sections.ships.signal, true);
        assert.equal(list.sections.ships.refreshWhileModalOpen, true);
        for (const keys of [['ships'], []]) {
            const sections = dialog.receiver.expand(keys);
            assert.deepEqual([...sections], ['ships']);
            dialog.receiver.refresh(sections, () =>
                assert.fail('a dialog signal fetched the list'),
            );
        }
        assert.equal(page.announced, 2);
    },
};
let failures = 0;
for (const [name, run] of Object.entries(cases)) {
    try {
        await run();
        console.log(`ok - ${name}`);
    } catch (e) {
        failures += 1;
        console.error(`not ok - ${name}\n${e.stack}`);
    }
}
if (failures > 0) {
    console.error(`${failures} failed`);
    process.exit(1);
}
