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
 * Regression tests for the comparison on the page of a shared loadout (REQ-LOADOUT-038): a choice
 * renders the share anew with its basis, a peer's change keeps it, and no peer hears of it. The
 * transport and the sections are recording stand-ins.
 */

import assert from 'node:assert/strict';
import vm from 'node:vm';
import { flattenModule } from './flatten-module.mjs';

const STUBS = {
    '/js/kernel/event-delegation.js': 'const krtEvents = { on() {} };',
    '/js/kernel/krt-fetch.js': 'const krtFetch = {};',
    '/js/kernel/krt-modal.js': 'const krtModal = { open() {}, close() {} };',
    '/js/kernel/krt-page-sections.js': [
        'const krtPageSections = { create(config) { return {',
        '  refresh(section, opts) {',
        '    __page.rendered.push({ section, url: config.pageUrl(), broadcast: opts.broadcast });',
        '    __page.swap();',
        '    return Promise.resolve([true]);',
        '  },',
        '}; } };',
    ].join('\n'),
    '/js/kernel/toast.js': 'function showFrontendErrorToast() {} function showKrtConfirm() {}',
};

/** An element with an id, data, a value and listeners. */
class HTMLElement {
    constructor(id = '', value = '') {
        this.id = id;
        this.value = value;
        this.dataset = {};
        this.listeners = [];
        this.classList = { contains: () => false, toggle() {}, remove() {} };
    }

    addEventListener(type, fn) {
        if (type === 'change') this.listeners.push(fn);
    }

    focus() {
        this.focused = true;
    }
}
class HTMLSelectElement extends HTMLElement {}

/** Opens the page with a select whose options the server renders with each answer. */
function open() {
    const container = new HTMLElement('shared-loadout');
    const elements = {
        'shared-loadout': container,
        'loadout-basis': new HTMLSelectElement('loadout-basis'),
    };
    const body = new HTMLElement();
    const page = {
        rendered: [],
        swap() {
            const { value } = elements['loadout-basis'];
            elements['loadout-basis'] = new HTMLSelectElement('loadout-basis', value);
        },
    };
    const context = vm.createContext({
        __page: page,
        HTMLElement,
        HTMLSelectElement,
        HTMLInputElement: class extends HTMLElement {},
        document: {
            body,
            activeElement: body,
            getElementById: (id) => elements[id] || null,
            addEventListener() {},
        },
        location: { pathname: '/loadouts/code/R1KQ' },
        encodeURIComponent,
    });
    vm.runInContext(flattenModule('loadout/shared-loadout.js', STUBS), context);
    const choose = async (value) => {
        const select = elements['loadout-basis'];
        select.value = value;
        container.listeners.forEach((fn) => fn({ target: select }));
        await new Promise((resolve) => setImmediate(resolve));
    };
    return { page, container, elements, choose };
}

const cases = {
    async 'a choice renders the share with its basis, unheard by peers, and keeps the focus'() {
        const { page, elements, choose } = open();
        await choose('own-1');
        assert.equal(
            JSON.stringify(page.rendered),
            '[{"section":"share","url":"/loadouts/code/R1KQ?basis=own-1","broadcast":false}]',
        );
        assert.equal(elements['loadout-basis'].focused, true);
    },
    async 'no comparison is named, since the plain page has one'() {
        const { page, choose } = open();
        await choose('own-1');
        await choose('');
        assert.equal(page.rendered[1].url, '/loadouts/code/R1KQ?compared=false');
    },
    async 'another control inside the share renders nothing'() {
        const { page, container } = open();
        container.listeners.forEach((fn) => fn({ target: new HTMLElement('other') }));
        assert.equal(page.rendered.length, 0);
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
