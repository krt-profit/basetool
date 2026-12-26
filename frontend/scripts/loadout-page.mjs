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
 * The loadout page of one ship in a modelled browser, with the page's real scripts and a server that
 * keeps two loadouts, their notes and their counters as the relays do (REQ-LOADOUT-032).
 */

import assert from 'node:assert/strict';
import { BrowserPage } from './browser-page.mjs';
import { linkModules } from './flatten-module.mjs';
/** Names an element for a message; the page itself is too large to print. */
export const named = (element) =>
    element ? `${element.localName} ${element.id || element.dataset.trigger || ''}` : 'nothing';
/** Checks that the focus is on a control. */
export const focused = ({ page }, control, when = '') =>
    assert.ok(control && page.active === control, `${when} the focus is on ${named(page.active)}`);

const ORIGIN = 'http://localhost';
const PAGE = '/hangar/ships/ship/loadouts';
const PAINTS = ['', 'red', 'blue'];
const PRESET_BASIS = 'DEFAULT';

const STUBS = {
    '/js/kernel/krt-live-sync.js': `export const krtLiveSync = {
        createReceiver(cfg) {
            window.peerChanged = cfg.refresh;
            window.broadcasts = [];
            return { beginRefresh: () => () => {} };
        },
        sendChanged: (topic, keys) => window.broadcasts.push([topic, keys].flat().join(" ")),
    };`,
    '/js/kernel/krt-table-sort.js': 'export const krtTableSort = { attach() {} };',
};

const escape = (text) =>
    String(text).replace(
        /[&<>"]/g,
        (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' })[c],
    );
/** What the backend stores of a typed text. */
const stripped = (text) => text.trim().normalize('NFC');
const copyOf = (value) => JSON.parse(JSON.stringify(value));
const same = (a, b) => JSON.stringify(a) === JSON.stringify(b);

/** An answer, or null for one that has no body. */
function answer(status, body, type = 'application/json') {
    const text = typeof body === 'string' ? body : JSON.stringify(body);
    return {
        ok: status < 400,
        status,
        redirected: false,
        headers: { get: (name) => (name === 'Content-Type' ? type : null) },
        text: async () => text,
        json: async () => JSON.parse(text),
    };
}
const html = (markup) => answer(200, markup, 'text/html');
const stale = () => answer(409, { code: 'OPTIMISTIC_LOCK', detail: 'stale' });
const refused = (status, detail) => answer(status, { code: 'REFUSED', detail });

/** The slots whose entry differs between what is stored and what is not saved. */
function changedSlots({ saved, current }) {
    const entry = (holds, slot) => holds.entries.find((it) => it.slot === slot);
    const slots = [...saved.entries, ...current.entries].map(({ slot }) => slot);
    return new Set(slots.filter((slot) => !same(entry(saved, slot), entry(current, slot))));
}

/** The stored loadouts of the ship and the answers of the page's endpoints. */
export class LoadoutServer {
    /** The slots of the ship. */
    slots = ['nose', 'wing'];
    /** Whether the page shows the slots as one run. */
    isRun = false;
    /** Whether the notes could be read. */
    showsNotes = true;
    /** Whether the slots are rendered open. */
    isUnfolded = true;
    /** What the values can be compared with, besides nothing. */
    bases = [PRESET_BASIS, 'own-1'];
    /** The heading of the page. */
    heading = 'Gladius';
    /** The parts a move leaves behind. */
    stayed = [];
    active = { loadoutId: 'l1', version: 1 };
    loadouts = new Map();
    reports = [];
    #ids = 0;

    constructor(slots = this.slots) {
        this.slots = slots;
        ['l1', 'l2'].forEach((id) => this.#store(id, `Name ${id}`, this.#equipment()));
    }

    /** What a new loadout sets: a part in each slot, and no paint. */
    #equipment() {
        return {
            entries: this.slots.map((slot) => ({
                slot,
                itemId: 'part-a',
                acquisition: 'CRAFTED',
                quality: null,
            })),
            paint: '',
            assignments: [],
        };
    }

    /** Changes a loadout as another page would. */
    change(id, edit) {
        const loadout = this.loadouts.get(id);
        edit(loadout.holds);
        loadout.version += 1;
    }

    /** Stores a note as another page would. */
    setNote(id, slot, text) {
        const { notes } = this.loadouts.get(id);
        const { id: noteId = `n${(this.#ids += 1)}`, version = 0 } = notes.get(slot) || {};
        notes.set(slot, { id: noteId, text, version: version + 1 });
    }

    /** Stores a part for a slot the ship does not have. */
    setLooseEntry(id, slot) {
        this.loadouts.get(id).holds.entries.push({
            slot,
            itemId: 'part-a',
            acquisition: 'UNKNOWN',
            quality: null,
        });
    }

    #store(id, name, holds) {
        const loadout = {
            id,
            name,
            link: '',
            code: '',
            labelVersion: 1,
            version: 1,
            holds,
            notes: new Map(),
        };
        this.loadouts.set(id, loadout);
        return loadout;
    }

    /** Names what a loadout holds, for a test that looks at the outcome. */
    quality(id, slot) {
        return this.loadouts.get(id)?.holds.entries.find((it) => it.slot === slot)?.quality;
    }

    note(id, slot) {
        return this.loadouts.get(id)?.notes.get(slot)?.text;
    }

    editor(id, basis) {
        const shown = this.loadouts.get(id);
        const active = this.active.loadoutId === id;
        const tab = (key, name) =>
            `<a class="tab" data-loadout-tab href="${PAGE}${key ? `?loadout=${key}` : ''}"${
                (shown?.id || '') === key ? ' aria-current="page"' : ''
            }><span>${escape(name)}</span></a>`;
        const data = (loadout) =>
            `data-loadout-id="${loadout.id}" data-name="${escape(loadout.name)}" data-missions="${escape(loadout.missions || '')}"`;
        const actions = shown
            ? `${
                  active
                      ? ''
                      : `<button type="button" data-trigger="loadout-activate" data-loadout-id="${id}" data-active-version="${this.active.version}">Aktiv</button>`
              }<div class="overflow-menu" data-overflow-menu><button type="button" class="overflow-menu__toggle" id="loadout-more-toggle" aria-controls="loadout-more" aria-expanded="false">Mehr</button>
              <div class="overflow-menu__panel" id="loadout-more" hidden>
              <button type="button" class="overflow-menu__item" data-trigger="loadout-label" ${data(shown)} data-label-version="${shown.labelVersion}" data-erkul-url="${escape(shown.link)}">Name</button>
              <button type="button" class="overflow-menu__item" data-trigger="loadout-copy" ${data(shown)}>Kopieren</button>
              ${shown.code ? '' : `<button type="button" class="overflow-menu__item" data-trigger="loadout-share" data-loadout-id="${id}">Teilen</button>`}
              <button type="button" class="overflow-menu__item" data-trigger="loadout-delete" ${data(shown)} data-active="${active}">Löschen</button></div></div>`
            : '<button type="button" data-trigger="loadout-create">Neu</button>';
        const share = shown?.code
            ? `<div class="lo-share"><a href="/loadouts/code/${shown.code}">Ansicht</a>
              <button type="button" data-trigger="loadout-share-copy" data-link="/loadouts/code/${shown.code}">Link kopieren</button>
              <button type="button" data-trigger="loadout-share-end" data-loadout-id="${id}">Freigabe beenden</button></div>`
            : '';
        const draft = shown && {
            equipmentVersion: shown.version,
            saved: shown.holds,
            current: shown.holds,
        };
        return `<p data-page-heading="${this.heading}"></p>
            <nav>${tab('', 'Standard')}${[...this.loadouts.values()].map((it) => tab(it.id, it.name)).join('')}</nav>
            <div class="lo-actions">${actions}</div>${share}
            <div id="loadout-workspace">${draft ? this.workspace(shown, draft, basis) : '<p>Standard</p>'}</div>`;
    }

    workspace(loadout, draft, basis = PRESET_BASIS) {
        const count =
            changedSlots(draft).size + (draft.saved.paint === draft.current.paint ? 0 : 1);
        const isLoose = ({ slot }) => !this.slots.includes(slot);
        const slots = draft.current.entries
            .filter((entry) => !isLoose(entry))
            .map((entry) => this.#slot(loadout, entry))
            .join('');
        const loose = draft.current.entries
            .filter(isLoose)
            .map(
                ({ slot, itemId }) =>
                    `<li data-orphan-entry data-slot="${slot}" data-part="${itemId}"><button type="button" data-trigger="loadout-entry-move">Übertragen</button>
                    <button type="button" data-trigger="loadout-slot-reset">Entfernen</button></li>`,
            )
            .join('');
        const rows = this.isRun
            ? `<li><details data-preserve-open id="loadout-run-${this.slots[0]}"><summary>Reihe</summary>
                <button type="button" data-trigger="loadout-slot-reset">Zurücksetzen</button>
                <select id="loadout-acquisition-run" data-trigger="loadout-acquire" data-item-id="part-a"><option value="UNKNOWN">-</option><option value="LOOTED">-</option></select>
                <ul>${slots}</ul></details></li>`
            : slots;
        const orphans = [...loadout.notes]
            .filter(([slot]) => !this.slots.includes(slot))
            .map(
                ([slot, note]) =>
                    `<li data-slot="${slot}"><button type="button" data-trigger="loadout-note-move" data-note-id="${note.id}" data-note-version="${note.version}">Übertragen</button>
                    <button type="button" data-trigger="loadout-note-delete" data-note-id="${note.id}" data-note-version="${note.version}">Löschen</button></li>`,
            )
            .join('');
        const bases = ['', ...this.bases].map(
            (one) =>
                `<option value="${one}"${one === (this.bases.includes(basis) ? basis : '') ? ' selected' : ''}>${one}</option>`,
        );
        const paints = PAINTS.map(
            (paint) =>
                `<option value="${paint}"${paint === draft.current.paint ? ' selected' : ''}>${paint}</option>`,
        ).join('');
        const targets = draft.current.entries
            .filter((entry) => !isLoose(entry))
            .map(
                ({ slot, itemId }) =>
                    `<option value="${slot}"${itemId ? ` data-part="${itemId}"` : ''}${loadout.notes.has(slot) ? ' data-noted="true"' : ''}>${slot}</option>`,
            );
        return `<template id="loadout-move-targets">${targets.join('')}</template>
            <ul id="loadout-loose-entries">${loose}</ul><ul id="loadout-loose-notes">${orphans}</ul><ul>${rows}</ul>
            <select id="loadout-paint-select">${paints}</select>
            <div id="loadout-conflict"></div>
            <aside><button type="button" data-trigger="loadout-values-toggle" aria-expanded="false">Werte</button>
                <div id="loadout-values-all"><button type="button" data-trigger="loadout-value-report-open">Wert</button>
                <select id="loadout-basis">${bases.join('')}</select>
                <details data-preserve-open id="loadout-part-values-gun"><summary>Werte</summary></details>
                <template id="loadout-reportable-values"><option value="DPS">DPS</option></template></div>
            </aside>
            <form id="loadout-draft" class="no-track" data-state="${escape(JSON.stringify(draft))}" data-changes="${count}" data-loadout-id="${loadout.id}"${count === 0 ? ' hidden' : ''}>
                <button type="button" data-trigger="loadout-draft-drop">Verwerfen</button>
                <button type="submit" id="loadout-draft-save">Speichern</button>
            </form>`;
    }

    #slot(loadout, { slot, itemId, acquisition, quality }) {
        const note = loadout.notes.get(slot);
        const choices = ['UNKNOWN', 'CRAFTED', 'LOOTED']
            .map(
                (it) =>
                    `<option value="${it}"${it === acquisition ? ' selected' : ''}>${it}</option>`,
            )
            .join('');
        const crafted =
            acquisition === 'CRAFTED'
                ? `<input type="text" data-number-input min="0" max="1000" step="1" id="loadout-quality-${slot}" data-trigger="loadout-quality" data-blueprint="of-${itemId}" data-position="1"${quality === null ? '' : ` value="${quality}"`}>`
                : '';
        const form = !this.showsNotes
            ? '<p>Notizen fehlen</p>'
            : `<form class="lo-note" data-note-form data-slot="${slot}"${note ? ` data-note-id="${note.id}" data-note-version="${note.version}"` : ''}>
            <div data-note-stored hidden><p data-note-gone hidden>weg</p><div data-note-changed><p data-note-stored-text></p></div></div>
            <textarea id="loadout-note-${slot}" name="text">${escape(note?.text ?? '')}</textarea>
            <button type="submit" id="loadout-note-save-${slot}">Notiz speichern</button>${note ? `<button type="button" data-trigger="loadout-note-delete" data-note-id="${note.id}" data-note-version="${note.version}">Notiz löschen</button>` : ''}</form>`;
        return `<li><details${this.isUnfolded ? ' open' : ''} data-preserve-open id="loadout-slot-${slot}" data-slot="${slot}" data-slot-name="${slot}" data-item-id="${itemId ?? ''}">
            <summary>${slot} ${itemId ?? 'leer'}</summary>
            <button type="button" data-trigger="loadout-part-open">Teil wählen</button>
            <button type="button" data-trigger="loadout-slot-empty"${itemId ? '' : ' disabled'}>Leeren</button>
            <button type="button" data-trigger="loadout-entry-move">Verschieben</button>
            ${itemId ? `<select id="loadout-acquisition-${slot}" data-trigger="loadout-acquire" data-item-id="${itemId}">${choices}</select>` : ''}
            ${itemId ? crafted : ''}${form}</details></li>`;
    }

    #edited(current, edit) {
        const next = copyOf(current);
        if (edit.kind === 'RESET') {
            next.entries = next.entries.filter(
                ({ slot }) => this.slots.includes(slot) || !edit.slots.includes(slot),
            );
        }
        if (edit.kind === 'PAINT') next.paint = edit.itemId ?? '';
        next.entries
            .filter((entry) => edit.slots?.includes(entry.slot))
            .forEach((entry) => {
                if (edit.kind === 'QUALITY') entry.quality = edit.quality;
                if (edit.kind === 'ACQUIRE') entry.acquisition = edit.acquisition;
                if (edit.kind === 'EMPTY') Object.assign(entry, { itemId: null, quality: null });
                if (edit.kind === 'MOUNT') {
                    Object.assign(entry, { itemId: edit.itemId, acquisition: 'CRAFTED' });
                    entry.quality = null;
                }
            });
        return next;
    }

    /** Puts the changes of a draft onto what is stored now. */
    #rebased({ saved, current }, now) {
        const own = changedSlots({ saved, current });
        const kept = now.entries.filter(({ slot }) => !own.has(slot));
        const entries = [...kept, ...current.entries.filter(({ slot }) => own.has(slot))];
        entries.sort((a, b) => this.#order(a) - this.#order(b));
        const paint = saved.paint === current.paint ? now.paint : current.paint;
        return { ...now, entries, paint };
    }

    /** Where an entry stands: in the order of the ship's slots, those without one at the end. */
    #order({ slot }) {
        const at = this.slots.indexOf(slot);
        return at < 0 ? this.slots.length : at;
    }

    handle(method, url, body) {
        if (!url.pathname.startsWith(PAGE)) return answer(200, '');
        const path = url.pathname.slice(PAGE.length);
        if (method === 'GET') return html(this.editor(url.searchParams.get('loadout')));
        if (path === '') return this.#created(body.name, this.#equipment());
        if (path === '/active') {
            if (body.activeVersion !== this.active.version) return stale();
            this.active = { loadoutId: body.loadoutId, version: this.active.version + 1 };
            return answer(200, {
                loadoutId: body.loadoutId,
                activeVersion: this.active.version,
            });
        }
        const [, id, action = '', noteId, tail] = path.split('/');
        const loadout = this.loadouts.get(id);
        if (!loadout) return refused(404, 'gone');
        if (action === 'notes') return this.#note(method, url, body, { loadout, noteId, tail });
        const draft = body?.draft;
        switch (`${method} ${path.slice(id.length + 1)}`) {
            case 'POST /draft':
                return html(
                    this.workspace(
                        loadout,
                        {
                            ...draft,
                            current: body.edit
                                ? this.#edited(draft.current, body.edit)
                                : draft.current,
                        },
                        body.basis,
                    ),
                );
            case 'POST /draft/rebase':
                return html(
                    this.workspace(
                        loadout,
                        {
                            equipmentVersion: loadout.version,
                            saved: loadout.holds,
                            current: this.#rebased(draft, loadout.holds),
                        },
                        body.basis,
                    ),
                );
            case 'POST /draft/conflict':
                return html(
                    '<p>woanders geändert</p><button type="button" data-trigger="loadout-draft-rebase" data-next="loadout-draft-save">Anwenden</button><button type="button" data-trigger="loadout-draft-drop">Verwerfen</button>',
                );
            case 'PUT /equipment': {
                const { equipmentVersion, ...holds } = body;
                if (equipmentVersion !== loadout.version) return stale();
                Object.assign(loadout, { holds, version: loadout.version + 1 });
                return answer(200, {});
            }
            case 'PUT /label':
                if (body.labelVersion !== loadout.labelVersion) return stale();
                loadout.name = stripped(body.name);
                loadout.link = stripped(body.erkulUrl ?? '');
                loadout.labelVersion += 1;
                return answer(200, { id, name: loadout.name });
            case 'PUT /share':
                loadout.code ||= `code-${(this.#ids += 1)}`;
                return answer(200, { code: loadout.code });
            case 'DELETE /share':
                loadout.code = '';
                return answer(204, '');
            case 'POST /copies':
                return this.#created(body.name, copyOf(loadout.holds));
            case 'POST /parts':
                return html(
                    ['b', 'c']
                        .map(
                            (it) =>
                                `<button type="button" data-trigger="loadout-part-pick" data-item-id="part-${it}">${it}</button>`,
                        )
                        .join(''),
                );
            case 'POST /moves': {
                if (body.equipmentVersion !== loadout.version) return stale();
                const at = (slot) => loadout.holds.entries.find((it) => it.slot === slot);
                const { itemId, quality } = at(body.from);
                Object.assign(at(body.to), { itemId, quality });
                if (this.slots.includes(body.from)) {
                    Object.assign(at(body.from), { itemId: null, quality: null });
                } else {
                    loadout.holds.entries = loadout.holds.entries.filter(
                        ({ slot }) => slot !== body.from,
                    );
                }
                loadout.version += 1;
                return answer(200, { stayed: this.stayed });
            }
            case 'POST /value-reports':
                this.reports.push({ id, ...body });
                return answer(204, '');
            case 'DELETE ':
                this.loadouts.delete(id);
                if (this.active.loadoutId === id) {
                    this.active = { loadoutId: '', version: this.active.version + 1 };
                }
                return answer(204, '');
            default:
                throw new Error(`endpoint not modelled: ${method} ${path}`);
        }
    }

    #created(name, holds) {
        this.#ids += 1;
        const { id } = this.#store(`l${this.#ids + 2}`, stripped(name), holds);
        return answer(201, { id, name });
    }

    #note(method, url, body, { loadout, noteId, tail }) {
        if (method === 'POST') {
            if (loadout.notes.has(body.slot)) return stale();
            this.#ids += 1;
            const note = { id: `n${this.#ids}`, text: stripped(body.text), version: 1 };
            loadout.notes.set(body.slot, note);
            return answer(201, { ...note, slot: body.slot });
        }
        const [slot, note] = [...loadout.notes].find(([, it]) => it.id === noteId) || [];
        if (!note) return refused(404, 'gone');
        if (tail === 'slot' && loadout.notes.has(body.slot)) return refused(409, 'taken');
        const version =
            method === 'DELETE' ? Number(url.searchParams.get('version')) : body.version;
        if (version !== note.version) return stale();
        if (method === 'DELETE') loadout.notes.delete(slot);
        else if (tail === 'slot') {
            loadout.notes.delete(slot);
            loadout.notes.set(body.slot, { ...note, version: note.version + 1 });
        } else Object.assign(note, { text: stripped(body.text), version: note.version + 1 });
        return answer(200, { ...note, slot });
    }
}

const dialog = (id, body) =>
    `<dialog class="krt-modal-overlay is-hidden" id="${id}"><div class="krt-modal"><button type="button" class="krt-modal-close" data-trigger="close-modal-display" data-modal-id="${id}">x</button>${body}</div></dialog>`;

/** The dialogs of the page and what stands around the editor. */
const AROUND = [
    '<a id="elsewhere" href="/dashboard">Übersicht</a><p id="loadout-shown" tabindex="-1"></p>',
    dialog(
        'loadout-label-modal',
        `<form id="loadout-label-form" class="no-track"><p data-copy-unsaved hidden></p>
        <div data-stored-label hidden><strong data-stored-name></strong><span data-stored-link></span></div>
        <input type="text" name="name" id="loadout-name" required><div data-link-field><input type="url" name="erkulUrl"></div>
        <button type="submit">Speichern</button></form>`,
    ),
    dialog(
        'loadout-parts-modal',
        '<strong id="loadout-parts-slot"></strong><div id="loadout-parts"></div>',
    ),
    dialog(
        'loadout-move-modal',
        `<form id="loadout-move-form" class="no-track"><strong data-move-subject></strong>
        <select id="loadout-move-target" name="target" required><option value="">Slot wählen</option></select>
        <div data-move-replaced hidden><ul></ul></div><button type="submit">Übertragen</button></form>`,
    ),
    dialog(
        'loadout-value-report-modal',
        `<form id="loadout-value-report-form" class="no-track"><select id="loadout-value-report-value" name="value"></select>
        <input type="text" name="shown" id="loadout-value-report-shown" required><textarea name="text"></textarea>
        <button type="submit">Melden</button></form>`,
    ),
    dialog(
        'loadout-delete-modal',
        '<form id="loadout-delete-form" class="no-track"><strong data-delete-name></strong><p data-delete-missions hidden><span data-delete-mission-names></span></p><button type="submit">Löschen</button></form>',
    ),
    dialog(
        'unsaved-changes-modal',
        '<button type="button" id="unsaved-stay-btn">Bleiben</button><button type="button" id="unsaved-leave-btn">Verlassen</button>',
    ),
].join('');

const TEXTS = [
    'conflict',
    'load-error',
    'saved',
    'moved',
    'move-unsaved',
    'move-stayed',
    'move-submit',
    'move-replace',
    'note-deleted',
    'note-saved',
    'labelled',
    'copied',
    'created',
    'deleted',
    'activated',
    'value-reported',
    'input-dropped',
    'change-lost',
    'note-title',
    'note-question',
    'share-title',
    'share-question',
    'share-confirm',
    'shared',
    'end-question',
    'end-confirm',
    'share-ended',
    'link-copied',
    'link-error',
]
    .map((name) => `data-${name}="${name}"`)
    .join(' ');

/** The page's scripts, linked once for every run. */
const script = () =>
    (script.linked ??= `${linkModules(
        ['kernel/krt-number-input.js', 'kernel/krt-overflow-menu.js', 'loadout/ship-loadouts.js'],
        STUBS,
    )}
    __modules['/js/kernel/event-delegation.js'].krtEvents.on('click', 'close-modal-display', (el) =>
        __modules['/js/kernel/krt-modal.js'].krtModal.close(el.dataset.modalId));`);

/**
 * Opens the page on a loadout.
 *
 * @param {object} [options] the run
 * @param {(request: { method: string, url: string, at: number }) =>
 *     { delay: number, lost?: boolean | 'answer', fails?: boolean }} [options.net] how long an answer
 *     takes, and whether the request or its answer gets lost or the server fails to handle it
 * @param {string} [options.loadout] the loadout on view
 * @param {string[]} [options.slots] the slots of the ship
 * @param {boolean} [options.reportsRemoval] see {@link BrowserPage}
 * @param {boolean} [options.isPhone] whether the window is so narrow that the values open from a bar
 * @param {(server: LoadoutServer) => void} [options.stored] changes what is stored at first
 */
export function openLoadoutPage({
    slots,
    net = () => ({ delay: 20 }),
    loadout = 'l1',
    reportsRemoval = true,
    isPhone = false,
    stored = () => {},
} = {}) {
    const server = new LoadoutServer(slots);
    stored(server);
    const requests = [];
    const said = [];
    const toasts = new Set();
    let pending = 0;
    const page = new BrowserPage({
        url: `${ORIGIN}${PAGE}?loadout=${loadout}`,
        reportsRemoval,
        conceals: (element) =>
            isPhone &&
            element.id === 'loadout-values-all' &&
            !element.parentNode.classList.contains('is-open'),
        covers(element) {
            const question = find('.krt-confirm-overlay');
            return !!question && !question.contains(element);
        },
        markup: `<meta name="krt-live-sync-sections" content="loadouts">
            <main><div class="page-title"><h1>Schiff</h1></div>${AROUND}
            <div id="loadout-editor" data-live-sync-topic="topic" data-page-url="${PAGE}" ${TEXTS}>${server.editor(loadout)}</div></main>`,
        globals: {
            krtI18nText: (value, key) => value || key,
            krtToastI18n: {},
            krtFetchI18n: {},
        },
        async fetch(url, init) {
            const method = init.method || 'GET';
            const request = {
                method,
                url: url.pathname.replace(PAGE, '') + url.search,
                at: page.clock.now,
                body: init.body ? JSON.parse(init.body) : undefined,
            };
            requests.push(request);
            const probe = method === 'HEAD';
            const { delay, lost = false, fails = false } = probe ? { delay: 1 } : net(request);
            if (!probe) pending += 1;
            const wait = (ms) => new Promise((resolve) => page.clock.set(resolve, ms));
            try {
                await wait(delay / 2);
                if (lost === true) throw new TypeError('lost');
                const found = fails
                    ? refused(500, 'broken')
                    : server.handle(method, url, request.body);
                request.status = found.status;
                await wait(delay / 2);
                if (lost === 'answer') throw new TypeError('lost');
                return found;
            } finally {
                if (!probe) pending -= 1;
            }
        },
    });
    page.observers.add({
        records: [],
        takeRecords() {
            return this.records.splice(0);
        },
        report(records) {
            records
                .flatMap((record) => record.addedNodes || [])
                .filter((node) => node.classList.contains('notification-toast'))
                .forEach((toast) => {
                    if (toasts.has(toast)) return;
                    toasts.add(toast);
                    const error = toast.classList.contains('error-toast');
                    said.push({ error, text: toast.querySelector('p').textContent });
                });
        },
    });
    page.run(script());

    const find = (selector) => page.document.querySelector(selector);
    const inSlot = (slot, selector) => find(`#loadout-slot-${slot} ${selector}`);
    const button = (name) => (slot) => inSlot(slot, `[data-trigger="${name}"]`);
    const it = {
        page,
        server,
        requests,
        said,
        find,
        errors: () => said.filter(({ error }) => error).map(({ text }) => text),
        quality: (slot) => find(`#loadout-quality-${slot}`),
        option(value) {
            const option = page.document.createElement('option');
            option.setAttribute('value', value);
            return option;
        },
        note: (slot) => find(`#loadout-note-${slot}`),
        noteSave: (slot) => inSlot(slot, '[data-note-form] [type="submit"]'),
        partOpen: button('loadout-part-open'),
        moveOpen: button('loadout-entry-move'),
        empty: button('loadout-slot-empty'),
        noteDelete: button('loadout-note-delete'),
        action: (name) => find(`[data-trigger="loadout-${name}"]`),
        /** Presses an entry of the menu; answers whether the press reached it. */
        async menu(name) {
            const toggle = find('#loadout-more-toggle');
            if (toggle?.getAttribute('aria-expanded') === 'false') await page.click(toggle);
            return page.click(it.action(name));
        },
        tab: (id) => find(`[data-loadout-tab][href="${PAGE}${id ? `?loadout=${id}` : ''}"]`),
        save: () => find('#loadout-draft [type="submit"]'),
        submit: (id) => find(`#${id} [type="submit"]`),
        shown: () => find('#loadout-draft')?.dataset.loadoutId || '',
        state: () => JSON.parse(find('#loadout-draft').dataset.state).current,
        writes: (method, end) =>
            requests.filter((it) => it.method === method && it.url.split('?')[0].endsWith(end)),
        /** The dialogs and questions the member sees. */
        dialogs: () => [
            ...page.document
                .querySelectorAll('.krt-modal-overlay')
                .filter((el) => el.classList.contains('is-open')),
            ...page.document.querySelectorAll('.krt-confirm-overlay'),
        ],
        /** Whether leaving the page asks first. */
        asksToLeave() {
            const before = page.asked;
            page.navigate('/dashboard');
            const asks = page.asked > before;
            page.left = null;
            return asks;
        },
        /** Types text into a field, one key after the other. */
        async type(field, text, pause = 0) {
            await page.click(field);
            for (const char of text) {
                await page.key(char);
                if (pause) await page.clock.pass(pause);
            }
        },
        /** Lets time pass until no answer is open. */
        async idle() {
            for (let turn = 0; turn < 200; turn += 1) {
                await page.clock.pass(200);
                if (pending === 0) {
                    await page.clock.pass(200);
                    if (pending === 0) return;
                }
            }
            throw new Error('the page never comes to rest');
        },
    };
    return it;
}
