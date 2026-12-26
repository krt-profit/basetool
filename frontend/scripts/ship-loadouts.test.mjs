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
 * Regression tests for the loadout page of one ship (REQ-LOADOUT-027): what the name dialog does
 * after a refused save, when the focus moves above the editor, and the heading of a ship whose type
 * changed. The transport, the sections, the dialogs and the toasts are recording stand-ins.
 */

import assert from 'node:assert/strict';
import vm from 'node:vm';
import { flattenModule } from './flatten-module.mjs';

const STUBS = {
    '/js/kernel/event-delegation.js':
        'const krtEvents = { on(type, name, handler) { __page.handlers[name] = handler; } };',
    '/js/kernel/krt-fetch.js':
        'const krtFetch = { swap() { return Promise.resolve(__page.swapAnswer); }, serialize(_key, task) { return task(); } };',
    '/js/kernel/krt-modal.js':
        'const krtModal = { open(id) { __page.modals.push(`open ${id}`); }, close(id) { __page.modals.push(`close ${id}`); } };',
    '/js/kernel/krt-page-sections.js': [
        'const krtPageSections = { create() { return {',
        '  refresh() { __page.refreshes += 1; return __page.refreshAnswer; },',
        '  write(opts) { __page.writes.push(opts); return Promise.resolve(__page.writeAnswer); },',
        '}; } };',
    ].join('\n'),
    '/js/kernel/toast.js': 'function showFrontendErrorToast(m) { __page.errors.push(m); }',
};
const STALE = { code: 'OPTIMISTIC_LOCK' };

/** An element that keeps its text, state, data and listeners. */
class HTMLElement {
    constructor(dataset = {}) {
        this.dataset = dataset;
        this.listeners = {};
        this.found = {};
        this.hidden = false;
        this.textContent = '';
        this.value = '';
        this.focused = 0;
    }

    addEventListener(type, fn) {
        this.listeners[type] = fn;
    }

    querySelector(selector) {
        return this.found[selector] || null;
    }

    querySelectorAll() {
        return [];
    }

    closest() {
        return this;
    }

    focus() {
        this.focused += 1;
    }
}

class HTMLAnchorElement extends HTMLElement {}
class HTMLFormElement extends HTMLElement {}
class HTMLSelectElement extends HTMLElement {}

/** Opens the page of a ship with the loadout „Eskorte" and its name dialog. */
function open() {
    const page = {
        handlers: {},
        modals: [],
        writes: [],
        errors: [],
        refreshes: 0,
        refreshAnswer: Promise.resolve([true]),
        writeAnswer: { ok: false },
        swapAnswer: true,
    };
    const editor = new HTMLElement({ conflict: 'changed elsewhere', pageUrl: '/page' });
    const shown = new HTMLElement();
    const heading = new HTMLElement();
    const box = new HTMLElement();
    box.hidden = true;
    box.found = {
        '[data-stored-name]': new HTMLElement(),
        '[data-stored-link]': new HTMLElement(),
    };
    const fields = { name: new HTMLElement(), erkulUrl: new HTMLElement() };
    const deletion = new HTMLElement();
    deletion.found = {
        '[data-delete-missions]': new HTMLElement(),
        '[data-delete-mission-names]': new HTMLElement(),
    };
    const form = new HTMLElement();
    form.found = { '[data-stored-label]': box };
    form.elements = { namedItem: (name) => fields[name] };
    form.reset = () => {};
    const elements = {
        'loadout-editor': editor,
        'loadout-label-form': form,
        'loadout-delete-form': deletion,
        'loadout-shown': shown,
    };
    const document = new HTMLElement();
    document.getElementById = (id) => elements[id] || null;
    document.found = { '.page-title h1': heading };
    const context = vm.createContext({
        __page: page,
        HTMLElement,
        HTMLAnchorElement,
        HTMLFormElement,
        HTMLSelectElement,
        Element: HTMLElement,
        CSS: { escape: (text) => text },
        document,
        location: { pathname: '/page', search: '' },
        history: { state: null, replaceState() {} },
    });
    vm.runInContext(flattenModule('loadout/ship-loadouts.js', STUBS), context);

    /** Lets the refreshed editor offer the loadout's name with a new counter. */
    const store = (name, labelVersion) => {
        editor.found['[data-trigger="loadout-label"][data-loadout-id="one"]'] = new HTMLElement({
            loadoutId: 'one',
            name,
            labelVersion: String(labelVersion),
        });
    };
    /** Saves the dialog and returns what was sent. */
    const submit = async () => {
        await form.listeners.submit({ preventDefault() {} });
        return page.writes.at(-1);
    };
    return { page, editor, shown, heading, box, fields, deletion, document, store, submit };
}

/** Opens the name dialog on the first state of the loadout. */
function openNaming(it) {
    it.store('Eskorte', 1);
    it.page.handlers['loadout-label'](
        new HTMLElement({ loadoutId: 'one', name: 'Eskorte', labelVersion: '1' }),
    );
}

const cases = {
    'the delete dialog names the missions with that choice, and none without'() {
        const it = open();
        const ask = (missions) =>
            it.page.handlers['loadout-delete'](new HTMLElement({ loadoutId: 'one', missions }));
        const line = it.deletion.found['[data-delete-missions]'];
        ask('Aurora, Borealis');
        assert.equal(line.hidden, false);
        assert.equal(
            it.deletion.found['[data-delete-mission-names]'].textContent,
            'Aurora, Borealis',
        );
        ask('');
        assert.equal(line.hidden, true);
    },
    async 'a stale save shows what is stored and takes over its counter'() {
        const it = open();
        openNaming(it);
        const { onConflict } = await it.submit();
        it.store('Geleitschutz', 2);
        assert.equal(await onConflict(STALE), true);
        assert.equal(it.box.hidden, false);
        assert.equal(it.box.found['[data-stored-name]'].textContent, 'Geleitschutz');
        assert.equal((await it.submit()).payload.labelVersion, 2);
    },
    async 'the refusal is handled only once the counter is fresh'() {
        const it = open();
        openNaming(it);
        const { onConflict } = await it.submit();
        let finish = () => {};
        it.page.refreshAnswer = new Promise((resolve) => {
            finish = () => resolve([true]);
        });
        let handled = false;
        const refusal = Promise.resolve(onConflict(STALE)).then(() => {
            handled = true;
        });
        await new Promise((resolve) => setTimeout(resolve, 0));
        assert.equal(handled, false);
        finish();
        await refusal;
    },
    async 'a stale save whose refresh fails names nothing as stored'() {
        const it = open();
        openNaming(it);
        const { onConflict } = await it.submit();
        it.page.refreshAnswer = Promise.resolve([false]);
        await onConflict(STALE);
        await new Promise((resolve) => setTimeout(resolve, 0));
        assert.equal(it.box.hidden, true);
        assert.deepEqual(it.page.modals, ['open loadout-label-modal']);
        assert.deepEqual(it.page.errors, []);
    },
    async 'a loadout that can no longer be named closes the dialog and says why'() {
        const it = open();
        openNaming(it);
        const { onConflict } = await it.submit();
        it.editor.found = {};
        await onConflict(STALE);
        await new Promise((resolve) => setTimeout(resolve, 0));
        assert.equal(it.page.modals.at(-1), 'close loadout-label-modal');
        assert.deepEqual(it.page.errors, ['changed elsewhere']);
    },
    async 'the focus moves only when the loadout is shown'() {
        const it = open();
        it.page.writeAnswer = { ok: true, body: { id: 'one' } };
        it.page.refreshAnswer = Promise.resolve([false]);
        openNaming(it);
        await it.submit();
        assert.equal(it.shown.focused, 0);
        it.page.refreshAnswer = Promise.resolve([true]);
        await it.submit();
        assert.equal(it.shown.focused, 1);

        const click = { target: new HTMLAnchorElement(), button: 0, preventDefault() {} };
        it.page.swapAnswer = false;
        await it.editor.listeners.click(click);
        assert.equal(it.shown.focused, 1);
        it.page.swapAnswer = true;
        await it.editor.listeners.click(click);
        assert.equal(it.shown.focused, 2);
    },
    async 'the heading follows the ship type of a swapped editor'() {
        const it = open();
        it.heading.textContent = 'Gladius · Loadouts';
        it.editor.found['[data-page-heading]'] = new HTMLElement({
            pageHeading: 'Arrow · Loadouts',
        });
        it.document.listeners['krt:swapped']({ detail: { container: new HTMLElement() } });
        assert.equal(it.heading.textContent, 'Gladius · Loadouts');
        it.document.listeners['krt:swapped']({ detail: { container: it.editor } });
        assert.equal(it.heading.textContent, 'Arrow · Loadouts');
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
