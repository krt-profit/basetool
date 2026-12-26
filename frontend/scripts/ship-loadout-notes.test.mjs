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
 * Regression tests for the notes and the move dialog of the loadout page (REQ-LOADOUT-009,
 * REQ-LOADOUT-018): what is typed outlives a new rendering, a conflict keeps it, and a move names
 * what goes before it is sent. The transport, the toasts and the page are recording stand-ins.
 */

import assert from 'node:assert/strict';
import vm from 'node:vm';
import { flattenModule } from './flatten-module.mjs';

const STUBS = {
    '/js/kernel/event-delegation.js':
        'const krtEvents = { on(type, name, handler) { __page.handlers[name] = handler; } };',
    '/js/kernel/krt-modal.js':
        'const krtModal = { open(id) { __page.modals.push(`open ${id}`); }, close(id) { __page.modals.push(`close ${id}`); } };',
    '/js/kernel/unsaved-changes.js':
        'function armUnsavedChanges(form) { __page.armed.push(form); }',
    '/js/kernel/toast.js': [
        'function showFrontendErrorToast(m) { __page.errors.push(m); }',
        'function showFrontendSuccessToast(m) { __page.successes.push(m); }',
        'function showKrtConfirm() { return Promise.resolve(__page.confirmed); }',
    ].join('\n'),
    '/js/loadout/ship-loadout-draft.js': "const STALE_WRITE = 'OPTIMISTIC_LOCK';",
};

/** An element with attributes, data, text and listeners. */
class HTMLElement {
    constructor(attributes = {}, dataset = {}) {
        this.attributes = attributes;
        this.dataset = dataset;
        this.found = {};
        this.listeners = {};
        this.hidden = false;
        this.textContent = '';
        this.children = [];
    }

    addEventListener(type, fn) {
        this.listeners[type] = fn;
    }

    getAttribute(name) {
        return this.attributes[name] ?? null;
    }

    querySelector(selector) {
        return this.found[selector] || null;
    }

    matches() {
        return true;
    }

    closest() {
        return this.place || this;
    }

    replaceChildren(...children) {
        this.children = children;
    }

    focus() {}
}
class HTMLFormElement extends HTMLElement {}
class HTMLTextAreaElement extends HTMLElement {}
class HTMLSelectElement extends HTMLElement {
    get options() {
        return this.children;
    }
}
class HTMLTemplateElement extends HTMLElement {}

/** Lets every settled promise run on. */
const settle = () => new Promise((resolve) => setTimeout(resolve, 0));

/** Opens the modules with a page whose loadout is „one". */
function open(entry, init, elements = {}) {
    const page = {
        handlers: {},
        modals: [],
        armed: [],
        errors: [],
        successes: [],
        writes: [],
        notified: 0,
        rerendered: 0,
        shown: [],
        confirmed: true,
        changes: false,
        loadoutId: 'one',
        entries: [],
        answer: { ok: true },
        onRerender() {},
    };
    const editor = new HTMLElement();
    const document = new HTMLElement();
    Object.assign(document, {
        body: {},
        getElementById: (id) => elements[id] || null,
        querySelectorAll: () => page.orphans || [],
        createElement: () => new HTMLElement(),
    });
    const sections = {
        async write(opts) {
            page.writes.push({ method: opts.method, url: opts.url, payload: opts.payload });
            const { answer } = page;
            if (answer.ok) return answer;
            if (answer.status === 409) await opts.onConflict(answer.body);
            else await opts.onError(answer.status, answer.body);
            return { ok: false };
        },
        notify: () => (page.notified += 1),
    };
    const draft = {
        loadoutId: () => page.loadoutId,
        loadoutUrl: () => `/page/${page.loadoutId}`,
        holdsChanges: () => page.changes,
        entries: () => page.entries,
        equipmentVersion: () => 4,
        guard() {},
        refresh: () => Promise.resolve(true),
        async rerender() {
            page.rerendered += 1;
            page.onRerender();
            document.listeners['krt:swapped']?.();
        },
    };
    const context = vm.createContext({
        __page: page,
        HTMLElement,
        HTMLFormElement,
        HTMLTextAreaElement,
        HTMLSelectElement,
        HTMLTemplateElement,
        document,
    });
    vm.runInContext(flattenModule(entry, STUBS), context);
    const wired = vm.runInContext(
        init,
        context,
    )({
        editor,
        sections,
        draft,
        text: (name) => name,
        showOutcome: async (id) => void page.shown.push(id),
    });
    return { page, editor, document, elements, wired };
}

const FIELD = 'loadout-note-nose';

/** Opens the notes with one field; `store` is what a new rendering shows. */
function openNotes(stored = {}) {
    const elements = {};
    const store = ({ text = '', noteId, noteVersion }) => {
        const form = new HTMLFormElement({}, { slot: 'nose', noteId, noteVersion });
        const notice = new HTMLElement();
        notice.hidden = true;
        notice.found = {
            '[data-note-stored-text]': new HTMLElement(),
            '[data-note-changed]': new HTMLElement(),
            '[data-note-gone]': Object.assign(new HTMLElement(), { hidden: true }),
        };
        form.found = { '[data-note-stored]': notice };
        const field = new HTMLTextAreaElement();
        Object.assign(field, { id: FIELD, form, value: text, defaultValue: text });
        form.elements = { namedItem: () => field };
        elements[FIELD] = field;
        return { form, notice };
    };
    store(stored);
    const it = open('loadout/ship-loadout-notes.js', 'initNotes', elements);
    const type = (text) => {
        elements[FIELD].value = text;
        it.editor.listeners.input({ target: elements[FIELD] });
    };
    const submit = async () => {
        const { form } = elements[FIELD];
        it.editor.listeners.submit({ target: form, submitter: null, preventDefault() {} });
        await settle();
    };
    return { ...it, store, type, submit };
}

/** Opens the move dialog on a page with three slots, the last one with a note. */
function openMove() {
    const option = (value, text, dataset = {}) => ({
        value,
        text,
        dataset,
        cloneNode: () => option(value, text, dataset),
    });
    const template = new HTMLTemplateElement();
    template.content = {
        querySelectorAll: () => [
            option('nose', 'Nose', { part: 'Panther' }),
            option('Turret', 'Turret', { part: 'Mount' }),
            option('turret/gun', 'Turret › Gun', { part: 'Badger' }),
            option('tail', 'Tail', { noted: 'true' }),
        ],
    };
    const select = new HTMLSelectElement();
    select.children = [option('', 'choose')];
    const notice = new HTMLElement();
    notice.found = { ul: new HTMLElement() };
    const submitButton = new HTMLElement();
    const form = new HTMLFormElement();
    form.found = {
        '[data-move-subject]': new HTMLElement(),
        '[data-move-replaced]': notice,
        '[type="submit"]': submitButton,
    };
    const it = open('loadout/ship-loadout-move.js', 'initMoveDialog', {
        'loadout-move-form': form,
        'loadout-move-target': select,
        'loadout-move-targets': template,
    });
    const press = (name, slot, dataset = {}) => {
        const button = new HTMLElement({}, dataset);
        button.place = new HTMLElement({ 'data-slot': slot });
        it.page.handlers[name](button);
    };
    const choose = (value) => {
        select.value = value;
        select.listeners.change();
    };
    const submit = async () => {
        form.listeners.submit({ submitter: submitButton, preventDefault() {} });
        await settle();
    };
    return { ...it, select, notice, submitButton, press, choose, submit };
}

const cases = {
    async 'what is typed outlives a new rendering and holds the guard'() {
        const { document, elements, page, wired, store, type } = openNotes();
        type('mine');
        const { form } = store({ text: 'stored' });
        document.listeners['krt:swapped']();
        assert.equal(elements[FIELD].value, 'mine');
        assert.equal(page.armed.at(-1), form);
        assert.equal(wired.unsavedForm(), form);
    },
    async 'another loadout does not get what was typed for the former one'() {
        const { document, elements, page, wired, store, type } = openNotes();
        type('mine');
        page.loadoutId = 'two';
        store({ text: 'other' });
        document.listeners['krt:swapped']();
        assert.equal(elements[FIELD].value, 'other');
        assert.equal(wired.unsavedForm(), null);
    },
    async 'the first note is created, shown and told to the other pages'() {
        const { page, wired, store, type, submit } = openNotes();
        type('mine');
        page.onRerender = () => store({ text: 'mine', noteId: 'n1', noteVersion: '0' });
        await submit();
        assert.deepEqual(
            [{ ...page.writes[0], payload: { ...page.writes[0].payload } }],
            [
                {
                    method: 'POST',
                    url: '/page/one/notes',
                    payload: { slot: 'nose', text: 'mine' },
                },
            ],
        );
        assert.equal(wired.unsavedForm(), null);
        assert.equal(page.notified, 1);
    },
    async 'a note changed elsewhere keeps the typed text, and the next save replaces it'() {
        const { elements, page, store, type, submit } = openNotes({
            text: 'old',
            noteId: 'n1',
            noteVersion: '1',
        });
        type('mine');
        let notice;
        page.answer = { ok: false, status: 409, body: { code: 'OPTIMISTIC_LOCK' } };
        page.onRerender = () => {
            ({ notice } = store({ text: 'theirs', noteId: 'n1', noteVersion: '2' }));
        };
        await submit();
        assert.equal(elements[FIELD].value, 'mine');
        assert.equal(notice.hidden, false);
        assert.equal(notice.found['[data-note-stored-text]'].textContent, 'theirs');
        assert.equal(notice.found['[data-note-changed]'].hidden, false);
        assert.equal(notice.found['[data-note-gone]'].hidden, true);
        assert.equal(page.notified, 0);
        page.answer = { ok: true };
        await submit();
        assert.equal(page.writes.at(-1).payload.version, 2);
    },
    async 'a note deleted elsewhere is created anew by the next save'() {
        const { elements, page, store, type, submit } = openNotes({
            text: 'old',
            noteId: 'n1',
            noteVersion: '1',
        });
        type('mine');
        page.answer = { ok: false, status: 404, body: {} };
        let notice;
        page.onRerender = () => {
            ({ notice } = store({}));
        };
        await submit();
        assert.equal(elements[FIELD].value, 'mine');
        assert.equal(notice.hidden, false);
        assert.equal(notice.found['[data-note-gone]'].hidden, false);
        assert.equal(notice.found['[data-note-changed]'].hidden, true);
        page.answer = { ok: true };
        await submit();
        assert.equal(page.writes.at(-1).method, 'POST');
    },
    async 'deleting a note that is gone already leaves an empty field without a notice'() {
        for (const typed of [null, '  ']) {
            const { elements, page, wired, store, type } = openNotes({
                text: 'old',
                noteId: 'n1',
                noteVersion: '1',
            });
            if (typed !== null) type(typed);
            page.answer = { ok: false, status: 404, body: {} };
            let notice;
            page.onRerender = () => {
                ({ notice } = store({}));
            };
            const button = new HTMLElement({}, { noteId: 'n1', noteVersion: '1' });
            button.place = new HTMLElement({ 'data-slot': 'nose' });
            await page.handlers['loadout-note-delete'](button);
            assert.equal(notice.hidden, true);
            assert.equal(elements[FIELD].value, '');
            assert.equal(wired.unsavedForm(), null);
        }
    },
    async 'an emptied note is deleted after asking'() {
        const { page, type, submit } = openNotes({ text: 'old', noteId: 'n1', noteVersion: '3' });
        type('  ');
        page.confirmed = false;
        await submit();
        assert.equal(page.writes.length, 0);
        page.confirmed = true;
        await submit();
        assert.equal(page.writes[0].method, 'DELETE');
        assert.equal(page.writes[0].url, '/page/one/notes/n1?version=3');
    },
    async 'a move waits for unsaved changes'() {
        const { page, press } = openMove();
        page.changes = true;
        press('loadout-entry-move', 'nose');
        assert.deepEqual(page.errors, ['moveUnsaved']);
        assert.deepEqual(page.modals, []);
    },
    async 'a move onto an entry names it and every entry below it before it replaces them'() {
        const { page, select, notice, submitButton, press, choose, submit } = openMove();
        page.entries = [{ slot: 'nose' }, { slot: 'turret' }, { slot: 'TURRET/gun' }];
        press('loadout-entry-move', 'nose');
        assert.deepEqual(
            Array.from(select.children, (it) => it.value),
            ['', 'Turret', 'turret/gun', 'tail'],
        );
        choose('Turret');
        assert.deepEqual(
            Array.from(notice.found.ul.children, (it) => it.textContent),
            ['Turret: Mount', 'Turret › Gun: Badger'],
        );
        assert.equal(submitButton.textContent, 'moveReplace');
        page.answer = { ok: true, body: { stayed: ['Badger'] } };
        await submit();
        assert.deepEqual(
            { ...page.writes[0].payload },
            { equipmentVersion: 4, from: 'nose', to: 'Turret', replace: true },
        );
        assert.deepEqual(page.successes, ['moved moveStayed Badger']);
        assert.deepEqual(page.shown, ['one']);
    },
    async 'a move onto a free slot replaces nothing'() {
        const { page, notice, submitButton, press, choose, submit } = openMove();
        page.entries = [{ slot: 'nose' }];
        press('loadout-entry-move', 'nose');
        choose('tail');
        assert.equal(notice.hidden, true);
        assert.equal(submitButton.textContent, 'moveSubmit');
        await submit();
        assert.equal(page.writes[0].payload.replace, false);
    },
    async 'a note without a slot is only offered slots without a note'() {
        const { page, select, press, choose, submit } = openMove();
        press('loadout-note-move', 'gone', { noteId: 'n1', noteVersion: '2' });
        assert.deepEqual(
            Array.from(select.children, (it) => it.value),
            ['', 'nose', 'Turret', 'turret/gun'],
        );
        choose('nose');
        await submit();
        assert.equal(page.writes[0].url, '/page/one/notes/n1/slot');
        assert.deepEqual({ ...page.writes[0].payload }, { slot: 'nose', version: 2 });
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
