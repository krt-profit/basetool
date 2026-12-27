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
 * Regression tests for the window that shows a loadout to someone who cannot edit it
 * (REQ-LOADOUT-035, REQ-LOADOUT-036): it opens with the server's choice, shows a change anew with
 * switches and focus as they were, closes with a notice when the loadout is gone, and deletes only
 * after the confirmation. The transport, the dialog and the toasts are recording stand-ins.
 */

import assert from 'node:assert/strict';
import vm from 'node:vm';
import { flattenModule } from './flatten-module.mjs';

const STUBS = {
    '/js/kernel/event-delegation.js':
        'const krtEvents = { on(type, name, handler) { __page.handlers[name] = handler; } };',
    '/js/kernel/krt-fetch.js': [
        'const krtFetch = {',
        '  swap(opts) { __page.swaps.push(opts); return __page.answer(opts); },',
        '  async write(opts) {',
        '    __page.writes.push(opts);',
        '    if (__page.refusal) await opts.onError(__page.refusal, { detail: "refused" });',
        '    return __page.writeAnswer;',
        '  },',
        '};',
    ].join('\n'),
    '/js/kernel/krt-modal.js': [
        'const krtModal = {',
        '  open() { __page.open = true; __page.opens += 1; },',
        '  close() { __page.open = false; },',
        '  isOpen() { return __page.open; },',
        '  topmost() { return __page.covered || null; },',
        '};',
    ].join('\n'),
    '/js/kernel/toast.js': [
        'function showFrontendErrorToast(m) { __page.errors.push(m); }',
        'function showKrtConfirm(...texts) { __page.questions.push(texts); return Promise.resolve(__page.confirmed); }',
    ].join('\n'),
};

/** An element with an id, data, classes and listeners. */
class HTMLElement {
    constructor(id = '', dataset = {}) {
        this.id = id;
        this.dataset = dataset;
        this.listeners = {};
        this.classes = new Set();
        this.classList = {
            contains: (name) => this.classes.has(name),
            remove: (...names) => names.forEach((name) => this.classes.delete(name)),
            toggle: (name, on) => (on ? this.classes.add(name) : this.classes.delete(name)),
        };
    }

    addEventListener(type, fn) {
        (this.listeners[type] ||= []).push(fn);
    }

    fire(type, target) {
        (this.listeners[type] || []).forEach((fn) => fn({ target }));
    }

    closest() {
        return null;
    }

    focus() {
        this.focusedTimes = (this.focusedTimes || 0) + 1;
    }
}
class HTMLInputElement extends HTMLElement {
    checked = false;
}
class HTMLSelectElement extends HTMLElement {
    value = '';
}
class HTMLDetailsElement extends HTMLElement {
    summary = new HTMLElement();

    querySelector() {
        return this.summary;
    }
}

/** Wires the member hangar's loadouts on a page with the window. */
function open() {
    const page = {
        handlers: {},
        swaps: [],
        writes: [],
        announced: [],
        errors: [],
        questions: [],
        confirmed: true,
        open: false,
        opens: 0,
        gone: false,
        writeAnswer: { ok: true },
    };
    const container = new HTMLElement('loadout-window', { gone: 'gone', loadError: 'failed' });
    const elements = {
        'loadout-window': container,
        'loadout-window-modal': new HTMLElement('loadout-window-modal'),
        'member-hangar': new HTMLElement('member-hangar', {
            loadoutDeleteTitle: 'Delete',
            loadoutDeleteQuestion: 'Notes go too',
            loadoutDeleted: 'deleted',
            banTitle: 'Ban',
            endTitle: 'End',
            ended: 'ended',
        }),
    };
    const body = new HTMLElement();
    const listeners = {};
    const dispatch = (type) => (listeners[type] || []).forEach((fn) => fn());
    page.answer = () => {
        elements['loadout-window-choice'] = Object.assign(
            new HTMLSelectElement('loadout-window-choice'),
            { value: 'one' },
        );
        elements['loadout-only-deviations'] = new HTMLInputElement('loadout-only-deviations');
        elements['loadout-slot-nose'] = new HTMLDetailsElement('loadout-slot-nose');
        dispatch('krt:swapped');
        return Promise.resolve(true);
    };
    container.contains = () => false;
    container.querySelector = () => (page.gone ? new HTMLElement() : null);
    container.replaceChildren = () => {
        page.emptied = true;
    };
    const context = vm.createContext({
        __page: page,
        HTMLElement,
        HTMLInputElement,
        HTMLSelectElement,
        HTMLDetailsElement,
        CSS: { escape: (text) => text },
        document: {
            body,
            activeElement: body,
            getElementById: (id) => elements[id] || null,
            querySelector: (selector) => page.openers?.[selector] || null,
            addEventListener: (type, fn) => (listeners[type] ||= []).push(fn),
            dispatchEvent: (event) => {
                page.announced.push(event.type);
                dispatch(event.type);
            },
        },
        CustomEvent: class {
            constructor(type) {
                this.type = type;
            }
        },
    });
    vm.runInContext(flattenModule('loadout/member-loadouts.js', STUBS), context);
    const loadouts = { refresh: () => dispatch('krt:loadouts-changed') };
    const press = (name, dataset) => page.handlers[name](new HTMLElement('', dataset));
    return { page, container, elements, loadouts, press };
}

const settled = () => new Promise((resolve) => setImmediate(resolve));

const cases = {
    async 'the window opens with the choice of the server and both switches off'() {
        const { page, container, press } = open();
        container.classes.add('lo-compare');
        await press('member-loadouts-open', { url: '/ship' });
        assert.equal(page.swaps[0].url, '/ship');
        assert.equal(page.swaps[0].fragmentValue, 'window');
        assert.equal(page.open, true);
        assert.deepEqual([...container.classes], []);
    },
    async 'another choice shows that loadout'() {
        const { page, container, elements, press } = open();
        await press('member-loadouts-open', { url: '/ship' });
        elements['loadout-window-choice'].value = 'two';
        container.fire('change', elements['loadout-window-choice']);
        await settled();
        assert.equal(page.swaps[1].url, '/ship?loadout=two');
    },
    async 'the window stays away from a dialog that opened meanwhile'() {
        const { page, press } = open();
        const pressed = press('member-loadouts-open', { url: '/ship' });
        page.covered = {};
        await pressed;
        assert.equal(page.open, false);
    },
    async 'only the last of two pressed loadouts opens'() {
        const { page, press } = open();
        const { answer } = page;
        page.answer = (opts) => settled().then(() => answer(opts));
        const first = press('member-loadouts-open', { url: '/first' });
        const second = press('member-loadouts-open', { url: '/second' });
        await first;
        assert.equal(page.opens, 0);
        await second;
        assert.equal(page.opens, 1);
        assert.deepEqual(
            page.swaps.map(({ url }) => url),
            ['/first', '/second'],
        );
    },
    async 'a loadout that cannot be read opens no window'() {
        const { page, press } = open();
        page.answer = () => Promise.resolve(false);
        await press('member-loadouts-open', { url: '/ship' });
        assert.equal(page.opens, 0);
    },
    async 'a choice whose loadout cannot be read goes back'() {
        const { page, container, elements, press } = open();
        await press('member-loadouts-open', { url: '/ship' });
        const choice = elements['loadout-window-choice'];
        choice.isConnected = true;
        choice.options = [{ value: 'one', defaultSelected: true }, { value: 'two' }];
        choice.value = 'two';
        page.answer = () => Promise.resolve(false);
        container.fire('change', choice);
        await settled();
        assert.equal(choice.value, 'one');
    },
    async 'two loadouts are deleted at once'() {
        const { page, press } = open();
        await Promise.all(
            ['one', 'two'].map((id) =>
                press('member-loadout-delete', { url: `/loadouts/${id}`, name: id }),
            ),
        );
        assert.deepEqual(
            page.writes.map(({ url }) => url),
            ['/loadouts/one', '/loadouts/two'],
        );
    },
    async 'a second press on deleting sends one deletion'() {
        const { page, press } = open();
        const dataset = { url: '/loadouts/one', name: 'Eskorte' };
        await Promise.all([
            press('member-loadout-delete', dataset),
            press('member-loadout-delete', dataset),
        ]);
        assert.equal(page.writes.length, 1);
    },
    async 'a change shows the loadout anew and keeps the switch and the focus'() {
        const { page, container, elements, loadouts, press } = open();
        await press('member-loadouts-open', { url: '/ship' });
        const chosen = elements['loadout-only-deviations'];
        chosen.checked = true;
        container.fire('change', chosen);
        container.fire('focusin', elements['loadout-slot-nose']);
        loadouts.refresh();
        await settled();
        assert.equal(page.swaps[1].url, '/ship?loadout=one');
        assert.notEqual(elements['loadout-only-deviations'], chosen);
        assert.equal(elements['loadout-only-deviations'].checked, true);
        assert.equal(elements['loadout-slot-nose'].summary.focusedTimes, 1);
    },
    async 'a closed window is not loaded again'() {
        const { page, loadouts } = open();
        loadouts.refresh();
        await settled();
        assert.equal(page.swaps.length, 0);
    },
    async 'a loadout that is gone closes the window with a notice'() {
        const { page, loadouts, press } = open();
        await press('member-loadouts-open', { url: '/ship' });
        page.gone = true;
        loadouts.refresh();
        await settled();
        assert.equal(page.open, false);
        assert.deepEqual(page.errors, ['gone']);
    },
    async 'a loadout is deleted only after the confirmation, which speaks of notes'() {
        const { page, press } = open();
        await press('member-loadouts-open', { url: '/ship' });
        page.confirmed = false;
        await press('member-loadout-delete', { url: '/loadouts/one', name: 'Escort' });
        assert.equal(page.writes.length, 0);
        assert.deepEqual([...page.questions[0]].slice(0, 2), ['Delete: Escort', 'Notes go too']);

        page.confirmed = true;
        await press('member-loadout-delete', { url: '/loadouts/one', name: 'Escort' });
        assert.equal(`${page.writes[0].method} ${page.writes[0].url}`, 'DELETE /loadouts/one');
        assert.equal(page.open, false);
        assert.deepEqual(page.announced, ['krt:loadouts-written']);
    },
    async 'a ban from the member hangar is the ban of the reports page'() {
        const { page, press } = open();
        await press('loadout-sharing-ban', { memberId: 'm1' });
        assert.equal(page.questions[0][0], 'Ban');
        assert.equal(
            `${page.writes[0].method} ${page.writes[0].url}`,
            'PUT /admin/loadout-reports/bans/m1',
        );
        assert.deepEqual(page.announced, ['krt:loadouts-written']);
    },
    async 'a share that somebody else ended is named, and the list is shown anew'() {
        const { page, press } = open();
        page.refusal = 404;
        page.writeAnswer = { ok: false };
        await press('loadout-member-share-end', { loadoutId: 'one' });
        assert.deepEqual(page.errors, ['refused']);
        assert.deepEqual(page.announced, ['krt:loadouts-written']);
    },
    async 'an ended share is announced and the open window shows the loadout anew'() {
        const { page, press } = open();
        await press('member-loadouts-open', { url: '/ship' });
        await press('loadout-member-share-end', { loadoutId: 'one' });
        assert.equal(page.questions[0][0], 'End');
        assert.equal(
            `${page.writes[0].method} ${page.writes[0].url}`,
            'DELETE /admin/loadout-reports/shares/one',
        );
        assert.deepEqual(page.announced, ['krt:loadouts-written']);
        assert.equal(page.swaps[1].url, '/ship?loadout=one');
        assert.equal(page.open, true);
    },
    async 'a closed window gives the focus to the line that a new list brought for its opener'() {
        const { page, elements, press } = open();
        await press('member-loadouts-open', { url: '/ship' });
        const line = new HTMLElement();
        page.openers = { 'button[data-url="/ship"]': line };
        elements['loadout-window-modal'].fire('close');
        assert.equal(line.focusedTimes, 1);
    },
    async 'a refused deletion leaves the window open'() {
        const { page, press } = open();
        await press('member-loadouts-open', { url: '/ship' });
        page.writeAnswer = { ok: false };
        await press('member-loadout-delete', { url: '/loadouts/one', name: 'Escort' });
        assert.equal(page.open, true);
        assert.deepEqual(page.announced, []);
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
