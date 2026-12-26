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
 * refused save, a refresh and discarding send, and when leaving the page asks first. The transport
 * and the guard are recording stand-ins.
 */

import assert from 'node:assert/strict';
import vm from 'node:vm';
import { flattenModule } from './flatten-module.mjs';

const STUBS = {
    '/js/kernel/event-delegation.js':
        'const krtEvents = { on(type, name, handler) { __page.handlers[name] = handler; } };',
    '/js/kernel/krt-fetch.js':
        'const krtFetch = { setTrustedHtml(el, html) { __page.placed.push([el.id, html]); if (el.id === "loadout-workspace") Object.assign(__page.bar.dataset, JSON.parse(html)); } };',
    '/js/kernel/unsaved-changes.js': [
        'function armUnsavedChanges() { __page.armed = true; }',
        'function resetUnsavedChanges() { __page.armed = false; }',
    ].join('\n'),
};

class HTMLElement {}
class HTMLSelectElement extends HTMLElement {}
class HTMLInputElement extends HTMLElement {}

const SAVED = { entries: [{ slot: 'nose', itemId: 'gun' }], paintItemId: null, assignments: [] };
const EMPTIED = { ...SAVED, entries: [{ slot: 'nose', itemId: null }] };

/** The save bar's data for a state; the stand-in workspace is this data as text. */
const barOf = (current, changes) => ({
    state: JSON.stringify({ equipmentVersion: 4, saved: SAVED, current }),
    changes: String(changes),
});

/** The disclosure of a slot, or without a path that of a run with the slots it holds. */
const disclosure = (slot, members = []) => ({
    getAttribute: () => slot,
    querySelectorAll: () => members.map((member) => disclosure(member)),
});

/** A field of a slot's or a run's panel. */
const field = (Type, place, props) =>
    Object.assign(new Type(), { closest: () => place, reportValidity: () => true, ...props });

/** Opens the page on the stored state. `answers` holds the next answer of each address. */
function open() {
    const page = {
        handlers: {},
        placed: [],
        armed: false,
        bar: { id: 'loadout-draft', dataset: { loadoutId: 'one', ...barOf(SAVED, 0) } },
        sent: [],
        answers: {},
        refreshes: 0,
        rendered: true,
        focused: 0,
    };
    const listeners = {};
    const elements = {
        'loadout-draft': page.bar,
        'loadout-workspace': {
            id: 'loadout-workspace',
            querySelectorAll: () => [],
            contains: () => false,
        },
        'loadout-conflict': { id: 'loadout-conflict', scrollIntoView() {} },
    };
    const context = vm.createContext({
        __page: page,
        HTMLElement,
        HTMLSelectElement,
        HTMLInputElement,
        CustomEvent: class {},
        document: {
            getElementById: (id) => elements[id] || null,
            dispatchEvent() {},
            addEventListener: (type, fn) => (listeners[type] = fn),
        },
    });
    vm.runInContext(flattenModule('loadout/ship-loadout-draft.js', STUBS), context);
    const sections = {
        async write(opts) {
            const url = opts.url();
            const payload = JSON.parse(
                JSON.stringify(typeof opts.payload === 'function' ? opts.payload() : opts.payload),
            );
            page.sent.push({ method: opts.method, url, payload });
            const answer = page.answers[url] ?? '<html>';
            if (answer.status === 409) {
                await opts.onConflict({ code: answer.code });
                return { ok: false };
            }
            opts.onSuccess?.(answer);
            return { ok: true };
        },
        async refresh() {
            page.refreshes += 1;
            if (page.rendered) {
                Object.assign(page.bar.dataset, barOf(SAVED, 0));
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
        await new Promise((resolve) => setTimeout(resolve, 0));
    };
    /** Empties the slot, so one change is not saved. */
    const change = async () => {
        page.answers['/page/one/draft'] = JSON.stringify(barOf(EMPTIED, 1));
        await page.handlers['loadout-slot-empty'](button);
    };
    /** Chooses what the values are compared with. */
    const compare = async (value) => {
        page.answers['/page/one/draft'] = JSON.stringify(barOf(SAVED, 0));
        const select = Object.assign(new HTMLSelectElement(), { id: 'loadout-basis', value });
        elements['loadout-basis'] = select;
        listeners.change({ target: select });
        await new Promise((resolve) => setTimeout(resolve, 0));
        return select;
    };
    /** Another page's change renders the whole editor anew. */
    const swapped = async () => {
        listeners['krt:swapped']({ detail: { container: editor } });
        await new Promise((resolve) => setTimeout(resolve, 0));
    };
    return { page, draft, button, submit, change, compare, swapped };
}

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
        page.answers['/page/one/draft'] = JSON.stringify(barOf(EMPTIED, 1));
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
                    dataset: { position: JSON.stringify(position) },
                    reportValidity: () => valid,
                }),
            );
        page.answers['/page/one/draft'] = JSON.stringify(barOf(EMPTIED, 1));
        await send('900');
        assert.deepEqual(page.sent.at(-1).payload.edit, {
            kind: 'QUALITY',
            slots: ['nose'],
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
        const { page, draft, submit, change } = open();
        await change();
        page.answers['/page/one/equipment'] = { status: 409, code: 'OPTIMISTIC_LOCK' };
        page.answers['/page/one/draft/conflict'] = '<notice>';
        await submit();
        assert.equal(page.sent.at(-1).url, '/page/one/draft/conflict');
        assert.deepEqual(page.sent.at(-1).payload.current, EMPTIED);
        assert.deepEqual([...page.placed.at(-1)], ['loadout-conflict', '<notice>']);
        assert.equal(draft.holdsChanges(), true);
        assert.equal(page.armed, true);
        assert.equal(page.focused, 0);
    },
    async 'a refresh puts the unsaved state back'() {
        const { page, draft, change } = open();
        await change();
        assert.equal(await draft.refresh({ broadcast: false }), true);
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
        const select = await compare('gone');
        select.value = '';
        await draft.rerender();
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
