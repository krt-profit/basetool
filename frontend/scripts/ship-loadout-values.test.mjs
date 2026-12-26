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
 * Regression tests for the values panel of the loadout page: the bar of a narrow window stays as the
 * reader left it (REQ-LOADOUT-028), and a report sends the slots on view (REQ-LCALC-009).
 */

import assert from 'node:assert/strict';
import vm from 'node:vm';
import { flattenModule } from './flatten-module.mjs';

const STUBS = {
    '/js/kernel/event-delegation.js':
        'const krtEvents = { on(type, name, handler) { __page.handlers[name] = handler; } };',
    '/js/kernel/krt-modal.js':
        'const krtModal = { open(id) { __page.shownModal = id; __page.modals.push(`open ${id}`); }, close(id) { __page.shownModal = null; __page.modals.push(`close ${id}`); }, isOpen(id) { return __page.shownModal === id; } };',
    '/js/kernel/toast.js': 'function showFrontendErrorToast(m) { __page.errors.push(m); }',
};

class HTMLFormElement {}
class HTMLSelectElement {}
class HTMLTemplateElement {}

/** Loads a module of the page into a context of its own. */
function load(entry, document) {
    const page = { handlers: {}, modals: [], errors: [], writes: [], kinds: [] };
    const context = vm.createContext({
        __page: page,
        HTMLFormElement,
        HTMLSelectElement,
        HTMLTemplateElement,
        document,
    });
    vm.runInContext(flattenModule(entry, STUBS), context);
    return { page, run: (code) => vm.runInContext(code, context) };
}

/** The panel as the server renders it: closed. */
function panel() {
    const classes = new Set();
    const attributes = { 'aria-expanded': 'false' };
    const aside = {
        classList: { toggle: (name, on) => (on ? classes.add(name) : classes.delete(name)) },
    };
    const button = {
        setAttribute: (name, value) => (attributes[name] = value),
        closest: () => aside,
    };
    return { button, state: () => [attributes['aria-expanded'], classes.has('is-open')] };
}

/** The report dialog with what the member typed. */
function report(typed, answer) {
    const listeners = {};
    const form = Object.assign(new HTMLFormElement(), {
        elements: { namedItem: (name) => ({ value: typed[name] || '' }) },
        addEventListener: (type, fn) => (listeners[type] = fn),
        reset() {},
    });
    const values = Object.assign(new HTMLSelectElement(), {
        value: 'NOMINAL_DPS',
        offered: null,
        replaceChildren: (options) => (values.offered = options),
    });
    const offered = Object.assign(new HTMLTemplateElement(), {
        content: { cloneNode: () => 'options' },
    });
    const elements = {
        'loadout-value-report-form': form,
        'loadout-value-report-value': values,
        'loadout-reportable-values': offered,
    };
    const { page, run } = load('loadout/ship-loadout-value-report.js', {
        getElementById: (id) => elements[id] || null,
    });
    run('initValueReport')({
        text: (name) => name,
        draft: {
            loadoutUrl: () => '/page/one',
            entries: () => [{ slot: 'nose', itemId: 'gun' }],
            assignments: () => [{ slot: 'turret', assignment: 'PILOT' }],
            writes: { send: (_dialog, kind, task) => (page.kinds.push(kind), task()) },
        },
        sections: {
            async write(opts) {
                page.writes.push({ method: opts.method, url: opts.url, payload: opts.payload });
                if (!answer.ok) page.handled = opts.onError(answer.status, answer.body);
                return { ok: answer.ok };
            },
        },
    });
    const submit = async () => {
        listeners.submit({ preventDefault() {}, submitter: null });
        await new Promise((resolve) => setTimeout(resolve, 0));
    };
    return { page, values, submit };
}

const cases = {
    async 'the bar opens all values and stays open after a new rendering'() {
        let shown = panel();
        const listeners = {};
        const { page, run } = load('loadout/loadout-values-bar.js', {
            querySelector: () => shown.button,
            addEventListener: (type, fn) => (listeners[type] = fn),
        });
        run('initValuesBar')();
        page.handlers['loadout-values-toggle']();
        assert.deepEqual(shown.state(), ['true', true]);
        shown = panel();
        listeners['krt:swapped']();
        assert.deepEqual(shown.state(), ['true', true]);
        page.handlers['loadout-values-toggle']();
        assert.deepEqual(shown.state(), ['false', false]);
    },
    async 'a report sends the number, the slots and who fires them'() {
        const { page, values, submit } = report({ shown: '1100.5', text: ' ' }, { ok: true });
        page.handlers['loadout-value-report-open']();
        assert.equal(values.offered, 'options');
        await submit();
        assert.deepEqual(JSON.parse(JSON.stringify(page.writes)), [
            {
                method: 'POST',
                url: '/page/one/value-reports',
                payload: {
                    value: 'NOMINAL_DPS',
                    shown: 1100.5,
                    text: null,
                    entries: [{ slot: 'nose', itemId: 'gun' }],
                    assignments: [{ slot: 'turret', assignment: 'PILOT' }],
                },
            },
        ]);
        assert.deepEqual(Array.from(page.modals), [
            'open loadout-value-report-modal',
            'close loadout-value-report-modal',
        ]);
        assert.deepEqual(Array.from(page.kinds), ['other']);
    },
    async 'a refused report says why and keeps the dialog open'() {
        const { page, submit } = report(
            { shown: '1' },
            { ok: false, status: 400, body: { detail: 'Kein Text' } },
        );
        page.handlers['loadout-value-report-open']();
        await submit();
        assert.deepEqual(Array.from(page.errors), ['Kein Text']);
        assert.equal(page.handled, true);
        assert.deepEqual(Array.from(page.modals), ['open loadout-value-report-modal']);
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
