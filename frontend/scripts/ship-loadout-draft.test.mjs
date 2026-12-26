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
 * Regression tests for the unsaved state of the loadout page (REQ-LOADOUT-032): what an edit, a
 * refused save, a refresh and discarding send, when leaving the page asks first, and what stays
 * open, focused and compared while answers arrive. The transport is the real one over a scripted
 * fetch; the sections, the workspace and the guard are stand-ins.
 */

import assert from 'node:assert/strict';
import vm from 'node:vm';
import { flattenModule, UI_STUBS } from './flatten-module.mjs';

const STUBS = {
    ...UI_STUBS,
    '/js/kernel/event-delegation.js':
        'const krtEvents = { on(type, name, handler) { __page.handlers[name] = handler; } };',
    '/js/kernel/krt-i18n.js': 'function krtI18nText(value, key) { return value || key; }',
    '/js/kernel/unsaved-changes.js': [
        'function armUnsavedChanges() { __page.armed = true; }',
        'function resetUnsavedChanges() { __page.armed = false; }',
    ].join('\n'),
};

class HTMLElement {
    dataset = {};
}
class HTMLSelectElement extends HTMLElement {}
class HTMLInputElement extends HTMLElement {}

/** A disclosure of the workspace with its summary and the disclosures inside it. */
class HTMLDetailsElement extends HTMLElement {
    open = false;
    parentElement = null;

    constructor({ id, slot = null, members = [] }, page) {
        super();
        this.id = id;
        this.slot = slot;
        this.members = members.map((member) => {
            const inner = new HTMLDetailsElement(member, page);
            inner.parentElement = this;
            return inner;
        });
        this.summary = Object.assign(new HTMLElement(), {
            id: '',
            closest: () => this,
            focus: () => (page.active = this.summary),
        });
    }

    /** @returns {HTMLDetailsElement[]} this disclosure and all inside it, in document order */
    all() {
        return [this, ...this.members.flatMap((member) => member.all())];
    }

    getAttribute(name) {
        return name === 'data-slot' ? this.slot : null;
    }

    closest() {
        return this;
    }

    querySelector(selector) {
        return selector === 'summary'
            ? this.summary
            : this.all().find((details) => details.slot !== null) || null;
    }

    querySelectorAll(selector) {
        return selector.startsWith('details') ? this.members.flatMap((it) => it.all()) : [];
    }
}

/** The slots and values, built anew from the page's layout with each answer. */
class Workspace extends HTMLElement {
    id = 'loadout-workspace';

    constructor(page, elements) {
        super();
        this.page = page;
        this.elements = elements;
        this.build();
    }

    build() {
        this.details = this.page.layout.map((one) => new HTMLDetailsElement(one, this.page));
    }

    set innerHTML(html) {
        const { basis, ...bar } = JSON.parse(html);
        Object.assign(this.page.bar.dataset, bar);
        this.elements['loadout-basis'] = Object.assign(new HTMLSelectElement(), {
            id: 'loadout-basis',
            value: basis || '',
        });
        this.build();
    }

    all() {
        return this.details.flatMap((details) => details.all());
    }

    querySelectorAll(selector) {
        return this.all().filter((details) => selector !== 'details[open]' || details.open);
    }

    contains(element) {
        return this.all().some((details) => details.summary === element);
    }
}

const SAVED = { entries: [{ slot: 'nose', itemId: 'gun' }], paintItemId: null, assignments: [] };
const EMPTIED = { ...SAVED, entries: [{ slot: 'nose', itemId: null }] };

/** The save bar's data for a state; the stand-in workspace is this data and the basis as text. */
const barOf = (current, changes) => ({
    state: JSON.stringify({ equipmentVersion: 4, saved: SAVED, current }),
    changes: String(changes),
});

/** The disclosure of a slot, or without a path that of a run with the slots it holds. */
const disclosure = (slot, members = []) =>
    new HTMLDetailsElement({
        id: slot,
        slot,
        members: members.map((it) => ({ id: it, slot: it })),
    });

/** Lets every answer that has arrived be shown. */
const settle = () => new Promise((resolve) => setTimeout(resolve, 0));

/** A field of a slot's or a run's panel. */
const field = (Type, place, props) =>
    Object.assign(new Type(), { closest: () => place, reportValidity: () => true, ...props });

/**
 * Opens the page on the stored state. `answers` holds the next answer of each address: a text, a
 * refusal or a promise of one; without one a draft is rendered as it was sent.
 */
function open(layout = []) {
    const page = {
        layout,
        handlers: {},
        armed: false,
        bar: { id: 'loadout-draft', dataset: { loadoutId: 'one', ...barOf(SAVED, 0) } },
        sent: [],
        answers: {},
        refreshes: 0,
        rendered: true,
        focused: 0,
        active: null,
    };
    const listeners = {};
    const elements = {
        'loadout-draft': page.bar,
        'loadout-conflict': { id: 'loadout-conflict', innerHTML: '', scrollIntoView() {} },
    };
    const workspace = new Workspace(page, elements);
    elements['loadout-workspace'] = workspace;
    const asSent = ({ draft, basis }) =>
        JSON.stringify({
            ...barOf(
                draft.current,
                JSON.stringify(draft.current) === JSON.stringify(SAVED) ? 0 : 1,
            ),
            basis,
        });
    const context = vm.createContext({
        __page: page,
        AbortController,
        AbortSignal,
        URL,
        HTMLElement,
        HTMLSelectElement,
        HTMLInputElement,
        HTMLButtonElement: class extends HTMLElement {},
        ErrorEvent: class {
            constructor(type, { error }) {
                page.failure = error;
            }
        },
        CustomEvent: class {},
        addEventListener() {},
        dispatchEvent() {},
        setTimeout,
        console,
        async fetch(url, init) {
            const payload = JSON.parse(init.body);
            page.sent.push({ method: init.method, url, payload });
            const answer = await (page.answers[url] ?? asSent(payload));
            return answer.status === 409
                ? Response.json({ code: answer.code }, { status: 409 })
                : new Response(answer);
        },
        document: {
            getElementById: (id) =>
                elements[id] || workspace.all().find((it) => it.id === id) || null,
            querySelector: () => null,
            dispatchEvent() {},
            addEventListener: (type, fn) => (listeners[type] = fn),
            get activeElement() {
                return page.active;
            },
            body: { dataset: {} },
        },
    });
    context.window = context;
    vm.runInContext(flattenModule('loadout/ship-loadout-draft.js', STUBS), context);
    const krtFetch = vm.runInContext('krtFetch', context);
    const sections = {
        write: (opts) =>
            krtFetch.write({
                ...opts,
                onError: async (status, body) =>
                    status === 409 && !!opts.onConflict && (await opts.onConflict(body)) !== false,
            }),
        async refresh() {
            page.refreshes += 1;
            await page.reading;
            if (page.rendered) {
                page.bar = {
                    ...page.bar,
                    dataset: { ...page.bar.dataset, ...barOf(SAVED, 0) },
                };
                elements['loadout-draft'] = page.bar;
                listeners['krt:swapped']({ detail: { container: editor } });
            }
            return [page.rendered];
        },
    };
    const create = vm.runInContext('createLoadoutDraft', context);
    const editor = { addEventListener: (type, fn) => (listeners[type] = fn) };
    const draft = create({
        editor,
        pageUrl: '/page',
        sections,
        text: (name) => name,
        focusShown: () => (page.focused += 1),
        unsavedNote: () => page.note || null,
    });
    const button = Object.assign(new HTMLElement(), {
        dataset: {},
        closest: () => disclosure('nose'),
    });
    const submit = async () => {
        listeners.submit({ target: page.bar, submitter: null, preventDefault() {} });
        await settle();
    };
    /** Empties the slot, so one change is not saved. */
    const change = async () => {
        page.answers['/page/one/draft'] = JSON.stringify({
            ...barOf(EMPTIED, 1),
            basis: 'DEFAULT',
        });
        await page.handlers['loadout-slot-empty'](button);
        delete page.answers['/page/one/draft'];
    };
    /** Empties the slot; the change is answered when the returned function is called. */
    const changeLate = () => {
        let arrive = () => {};
        page.answers['/page/one/draft'] = new Promise((resolve) => (arrive = resolve));
        const answered = page.handlers['loadout-slot-empty'](button);
        return async () => {
            delete page.answers['/page/one/draft'];
            arrive(JSON.stringify({ ...barOf(EMPTIED, 1), basis: 'DEFAULT' }));
            await answered;
            await settle();
        };
    };
    /** Chooses what the values are compared with. */
    const compare = async (value) => {
        const select = Object.assign(new HTMLSelectElement(), { id: 'loadout-basis', value });
        listeners.change({ target: select });
        await settle();
    };
    /** Names the open disclosures. */
    const opened = () =>
        workspace
            .all()
            .filter((details) => details.open)
            .map((details) => details.id);
    /** Finds a disclosure of the present rendering. */
    const details = (id) => workspace.all().find((it) => it.id === id);
    /** Another page's change renders the whole editor anew. */
    const swapped = async () => {
        listeners['krt:swapped']({ detail: { container: editor } });
        await settle();
    };
    return {
        page,
        elements,
        draft,
        submit,
        change,
        changeLate,
        compare,
        swapped,
        opened,
        details,
    };
}

/** A page with two single slots and the values of two parts. */
const LAYOUT = [
    { id: 'loadout-slot-nose', slot: 'nose' },
    { id: 'loadout-slot-wing', slot: 'wing' },
    { id: 'loadout-part-values-gun-1' },
    { id: 'loadout-part-values-shield-1' },
];

const cases = {
    async 'an edit sends the unsaved state and arms the guard'() {
        const { page, draft, change } = open();
        assert.equal(draft.holdsChanges(), false);
        await change();
        assert.deepEqual(page.sent, [
            {
                method: 'POST',
                url: '/page/one/draft',
                payload: {
                    draft: { equipmentVersion: 4, saved: SAVED, current: SAVED },
                    edit: { kind: 'EMPTY', slots: ['nose'] },
                    basis: 'DEFAULT',
                },
            },
        ]);
        assert.equal(draft.holdsChanges(), true);
        assert.equal(page.armed, true);
    },
    async 'the panel of a run changes every slot of it with one edit'() {
        const { page } = open();
        const run = disclosure(null, ['m1', 'm2', 'm3']);
        await page.handlers['loadout-acquire'](
            field(HTMLSelectElement, run, { value: 'CRAFTED', dataset: { itemId: 'ignite' } }),
        );
        assert.deepEqual(page.sent.at(-1).payload.edit, {
            kind: 'ACQUIRE',
            slots: ['m1', 'm2', 'm3'],
            itemId: 'ignite',
            acquisition: 'CRAFTED',
        });
    },
    async 'a quality is sent as a number, an emptied one as none and a wrong one not at all'() {
        const { page } = open();
        const position = { tierIndex: 0, slotPath: [{ type: 'mandatory' }] };
        const send = (value, valid = true) =>
            page.handlers['loadout-quality'](
                field(HTMLInputElement, disclosure('nose'), {
                    value,
                    dataset: { position: JSON.stringify(position), blueprint: 'recipe' },
                    reportValidity: () => valid,
                }),
            );
        await send('900');
        assert.deepEqual(page.sent.at(-1).payload.edit, {
            kind: 'QUALITY',
            slots: ['nose'],
            blueprintGuid: 'recipe',
            position,
            quality: 900,
        });
        await send('');
        assert.equal(page.sent.at(-1).payload.edit.quality, null);
        await send('1200', false);
        assert.equal(page.sent.length, 2);
    },
    async 'a note that is not saved keeps the guard armed'() {
        const { page, draft } = open();
        page.note = {};
        draft.guard();
        assert.equal(page.armed, true);
    },
    async 'rendering anew sends the state as it is'() {
        const { page, draft, change } = open();
        await change();
        await draft.rerender();
        assert.deepEqual(page.sent.at(-1).payload.draft.current, EMPTIED);
        assert.equal(page.sent.at(-1).payload.edit, null);
        assert.equal(draft.equipmentVersion(), 4);
    },
    async 'a save sends the whole state with its counter and ends unarmed'() {
        const { page, submit, change } = open();
        await change();
        page.answers['/page/one/equipment'] = '{}';
        await submit();
        assert.deepEqual(page.sent.at(-1), {
            method: 'PUT',
            url: '/page/one/equipment',
            payload: { equipmentVersion: 4, ...EMPTIED },
        });
        assert.equal(page.focused, 1);
    },
    async 'a stale save names what changed elsewhere and keeps the changes'() {
        const { page, elements, draft, submit, change } = open();
        await change();
        page.answers['/page/one/equipment'] = { status: 409, code: 'OPTIMISTIC_LOCK' };
        page.answers['/page/one/draft/conflict'] = '<notice>';
        await submit();
        assert.equal(page.sent.at(-1).url, '/page/one/draft/conflict');
        assert.deepEqual(page.sent.at(-1).payload.current, EMPTIED);
        assert.equal(elements['loadout-conflict'].innerHTML, '<notice>');
        assert.equal(draft.holdsChanges(), true);
        assert.equal(page.armed, true);
        assert.equal(page.focused, 0);
    },
    async 'a refresh puts the unsaved state back'() {
        const { page, draft, change } = open();
        await change();
        const refreshed = await draft.refresh({ broadcast: false });
        assert.equal(refreshed, true);
        assert.equal(page.refreshes, 1);
        assert.deepEqual(page.sent.at(-1).payload.draft.current, EMPTIED);
        assert.equal(page.sent.at(-1).payload.edit, null);
        assert.equal(draft.holdsChanges(), true);
        assert.equal(page.armed, true);
    },
    async 'the comparison goes with every edit and outlives a new rendering'() {
        const { page, change, compare, swapped } = open();
        await compare('own-1');
        assert.equal(page.sent.at(-1).payload.basis, 'own-1');
        await swapped();
        assert.equal(page.sent.length, 2);
        assert.equal(page.sent.at(-1).payload.basis, 'own-1');
        await change();
        assert.equal(page.sent.at(-1).payload.basis, 'own-1');
    },
    async 'no comparison is a choice that outlives a new rendering'() {
        const { page, compare, swapped } = open();
        await compare('');
        await swapped();
        assert.equal(page.sent.length, 2);
        assert.equal(page.sent.at(-1).payload.basis, null);
    },
    async 'a refresh compares again once, not twice'() {
        const { page, draft, compare } = open();
        await compare('own-1');
        await draft.refresh();
        assert.equal(page.sent.length, 2);
    },
    async 'the default loadout, which the server compares with, needs no second rendering'() {
        const { page, swapped } = open();
        await swapped();
        assert.equal(page.sent.length, 0);
    },
    async 'a basis the server no longer offers is given up'() {
        const { page, draft, compare } = open();
        page.answers['/page/one/draft'] = JSON.stringify({ ...barOf(SAVED, 0), basis: '' });
        await compare('gone');
        await draft.rerender();
        assert.equal(page.sent.at(-1).payload.basis, null);
    },
    async 'discarding shows the stored state and leaves the guard unarmed'() {
        const { page, draft, change } = open();
        await change();
        await page.handlers['loadout-draft-drop']();
        assert.equal(draft.holdsChanges(), false);
        assert.equal(page.armed, false);
        assert.equal(page.focused, 1);
    },
    async 'discarding that cannot read the stored state keeps the changes'() {
        const { page, draft, change } = open();
        await change();
        page.rendered = false;
        await page.handlers['loadout-draft-drop']();
        assert.equal(draft.holdsChanges(), true);
        assert.equal(page.armed, true);
        assert.equal(page.focused, 0);
    },
    async 'an answer keeps exactly the disclosures open that were open'() {
        const { change, opened, details } = open(LAYOUT);
        details('loadout-part-values-shield-1').open = true;
        await change();
        assert.deepEqual(opened(), ['loadout-part-values-shield-1']);
        details('loadout-slot-wing').open = true;
        await change();
        assert.deepEqual(opened(), ['loadout-slot-wing', 'loadout-part-values-shield-1']);
    },
    async 'a slot that joined a run stays open inside the opened run'() {
        const { page, change, opened, details } = open(LAYOUT);
        details('loadout-slot-nose').open = true;
        page.layout = [
            { id: 'loadout-run-nose', members: [LAYOUT[0], LAYOUT[1]] },
            ...LAYOUT.slice(2),
        ];
        await change();
        assert.deepEqual(opened(), ['loadout-run-nose', 'loadout-slot-nose']);
    },
    async 'the focus returns to the disclosure it was in'() {
        const { page, change, details } = open(LAYOUT);
        details('loadout-part-values-shield-1').summary.focus();
        await change();
        assert.ok(page.active === details('loadout-part-values-shield-1').summary);
        assert.equal(page.focused, 0);
    },
    async 'a comparison chosen while an edit is under way stays chosen'() {
        const { page, elements, changeLate, compare } = open();
        const arrive = changeLate();
        await settle();
        await compare('WITHOUT_QUALITY');
        await arrive();
        assert.deepEqual(
            page.sent.map(({ payload }) => payload.basis),
            ['DEFAULT', 'WITHOUT_QUALITY'],
        );
        assert.deepEqual(page.sent.at(-1).payload.draft.current, EMPTIED);
        assert.equal(elements['loadout-basis'].value, 'WITHOUT_QUALITY');
    },
    async 'an edit answered while the editor is rendered anew is kept'() {
        const { page, draft, changeLate } = open();
        const arrive = changeLate();
        const refreshed = draft.refresh({ broadcast: false });
        await settle();
        await arrive();
        await refreshed;
        assert.deepEqual(page.sent.at(-1).payload.draft.current, EMPTIED);
        assert.equal(draft.holdsChanges(), true);
        assert.equal(page.armed, true);
    },
    async 'discarding also drops an edit that is still under way'() {
        const { page, draft, changeLate } = open();
        const arrive = changeLate();
        const dropped = page.handlers['loadout-draft-drop']();
        await settle();
        await arrive();
        await dropped;
        assert.equal(draft.holdsChanges(), false);
        assert.equal(page.armed, false);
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
