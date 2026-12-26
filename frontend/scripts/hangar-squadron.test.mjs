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
 * an open window anew. The transport and the page sections are recording stand-ins.
 */

import assert from 'node:assert/strict';
import vm from 'node:vm';
import { flattenModule } from './flatten-module.mjs';

const STUBS = {
    '/js/kernel/krt-fetch.js': 'const krtFetch = { swap() {}, bindSwap() {} };',
    '/js/kernel/krt-page-sections.js':
        'const krtPageSections = { create(config) { __page.sections.push(config); } };',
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
function open(types) {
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
    const results = new HTMLElement({}, { liveSyncTopic: 'hangar-units' });
    const fire = (type, event = {}) => (listeners[type] || []).forEach((fn) => fn(event));
    const document = {
        addEventListener: (type, fn) => (listeners[type] ||= []).push(fn),
        dispatchEvent(event) {
            if (event.type === 'krt:loadout-lines') {
                page.asked.push(event.detail.group.dataset.shipType);
            } else page.announced += 1;
        },
        getElementById: (id) => (id === 'squadron-results' ? results : groups[id]) || null,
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
        unit: () => page.sections.find((section) => section.topicClass === 'HANGAR_UNIT'),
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
    'the change of a peer shows an open window anew and renders the list behind it'() {
        const { page, unit } = open(['arrow']);
        const ran = [];
        unit().receiver.refresh(['ships'], (keys) => ran.push(...keys));
        assert.equal(page.announced, 1);
        assert.deepEqual(ran, ['ships']);
        assert.equal(unit().sections.ships.refreshWhileModalOpen, true);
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
