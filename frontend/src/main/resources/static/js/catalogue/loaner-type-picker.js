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

/* global LOANER_MATRIX_MSG */

import { krtEvents } from '/js/kernel/event-delegation.js';
import { krtFetch } from '/js/kernel/krt-fetch.js';
import { krtHtml } from '/js/kernel/krt-html.js';
import { krtSearchableSelect } from '/js/kernel/krt-searchable-select.js';
import { formatLoanerMessage } from '/js/catalogue/loaner-matrix-format.js';

/** The type picker's search, which offers a loaner text only flight-ready game types. */
const SEARCH_URL = '/admin/loaner-matrix/ship-types';

/** The chips of a picker, each with the ship type it stands for. */
const CHIPS = '[data-loaner-picker-chips] [data-ship-type-id]';

/**
 * One chip of a type picker.
 *
 * @typedef {{ id: string, name: string }} LoanerPickerChip
 */

/**
 * The chips a text's picker holds that nobody saved, with the text's version the first of those
 * edits was made against, by text id; kept across every re-render of the tab (REQ-HANGAR-029).
 *
 * @type {Map<string, { version: string, chips: LoanerPickerChip[] }>}
 */
const drafts = new Map();

/**
 * The chips each picker held as the server rendered it, with its text's version then, read just
 * before the picker's first change.
 *
 * @type {WeakMap<Element, { version: string, chips: LoanerPickerChip[] }>}
 */
const rendered = new WeakMap();

/**
 * Searches the ship types a text of the select's kind may map to (REQ-HANGAR-029).
 *
 * @param {HTMLSelectElement} select the picker's search select
 * @param {string} query the part of the name typed
 * @returns {Promise<Array<{value: string, label: string}>>} the options, empty on a failed read
 */
function searchShipTypes(select, query) {
    const kind = select.dataset.loanerKind || 'SHIP';
    return krtFetch
        .getJson(`${SEARCH_URL}?kind=${encodeURIComponent(kind)}&q=${encodeURIComponent(query)}`)
        .then((list) => {
            const options = /** @type {ApiDto<'LoanerShipTypeOptionDto'>[] | null} */ (list);
            return (options || []).map((option) => ({
                value: option.id || '',
                label: option.name || '',
            }));
        })
        .catch(() => []);
}

/**
 * Turns the search selects below a root into comboboxes; a select already turned is skipped.
 *
 * @param {ParentNode} root the container to scan
 */
export function enhanceLoanerTypePickers(root) {
    root.querySelectorAll('select[data-loaner-picker-add]').forEach((node) => {
        const select = /** @type {HTMLSelectElement} */ (node);
        krtSearchableSelect(select, {
            remoteSource: (query) => searchShipTypes(select, query),
            explicitChoice: true,
        });
    });
}

/**
 * Reads the chips a picker holds with the names they show.
 *
 * @param {Element} scope the picker or an element around it
 * @returns {LoanerPickerChip[]} the chips in their order
 */
function chipsOf(scope) {
    return Array.from(scope.querySelectorAll(CHIPS)).map((node) => {
        const chip = /** @type {HTMLElement} */ (node);
        const name = chip.querySelector('span');
        return { id: chip.dataset.shipTypeId || '', name: name ? name.textContent || '' : '' };
    });
}

/**
 * Reads the ship types a picker holds.
 *
 * @param {Element} scope the picker or an element around it
 * @returns {string[]} the chosen ship type ids in their order
 */
export function chosenShipTypeIds(scope) {
    return chipsOf(scope).map((chip) => chip.id);
}

/**
 * Reads the ship types the server rendered as a picker's chips.
 *
 * @param {Element} picker the picker
 * @returns {string | null} their ids, space-separated; null for a picker without a chip list
 */
function savedIds(picker) {
    const chips = /** @type {HTMLElement | null} */ (
        picker.querySelector('[data-loaner-picker-chips]')
    );
    return chips ? chips.dataset.chosen || '' : null;
}

/**
 * Tells whether chips hold other ship types than the server rendered for their picker.
 *
 * @param {Element} picker the picker
 * @param {LoanerPickerChip[]} chips the chips to compare
 * @returns {boolean} true when they differ from the saved ones
 */
function unsaved(picker, chips) {
    const saved = savedIds(picker);
    return saved !== null && chips.map((chip) => chip.id).join(' ') !== saved;
}

/**
 * Tells whether a picker shows: one in a closed editor does not.
 *
 * @param {Element} picker the picker
 * @returns {boolean} true unless an editor around it is hidden
 */
function shown(picker) {
    const editor = /** @type {HTMLElement | null} */ (picker.closest('[data-loaner-editor]'));
    return !editor || !editor.hidden;
}

/**
 * Returns the text row a picker belongs to.
 *
 * @param {Element} picker the picker
 * @returns {HTMLElement | null} the row
 */
function textRowOf(picker) {
    return /** @type {HTMLElement | null} */ (picker.closest('[data-loaner-text]'));
}

/**
 * Records the chips a picker holds and its text's version as the server rendered them, unless they
 * are recorded already; called before every change of the picker's chips.
 *
 * @param {Element} picker the picker about to change
 */
function keepRendered(picker) {
    if (!rendered.has(picker)) {
        const row = textRowOf(picker);
        rendered.set(picker, {
            version: row ? row.dataset.version || '0' : '0',
            chips: chipsOf(picker),
        });
    }
}

/**
 * Tells whether a container shows a type picker whose chips differ from the ones the server
 * rendered, so a peer's change must not re-render it yet; a picker in a closed editor does not
 * count.
 *
 * @param {Element} container the section container to test
 * @returns {boolean} true while a shown picker holds chips nobody saved
 */
export function holdsEditedPicker(container) {
    return Array.from(container.querySelectorAll('[data-loaner-picker]')).some(
        (picker) => shown(picker) && unsaved(picker, chipsOf(picker)),
    );
}

/**
 * Keeps a picker's chips as its text's draft while they differ from the saved ones and drops the
 * draft once they match again; a kept draft keeps the version its first edit was made against.
 *
 * @param {HTMLElement} picker the picker whose chips changed
 */
function remember(picker) {
    const row = textRowOf(picker);
    if (!row) {
        return;
    }
    const id = row.dataset.textId || '';
    const chips = chipsOf(picker);
    if (!unsaved(picker, chips)) {
        drafts.delete(id);
        return;
    }
    const kept = drafts.get(id);
    drafts.set(id, { version: kept ? kept.version : row.dataset.version || '0', chips });
}

/**
 * Writes the drafts back into the shown pickers of a re-rendered part of the page, each with the
 * text's version it was made against, so saving it over a peer's change meets the conflict dialog.
 * A draft the saved chips now match, and one whose text no shown picker of the page holds, is
 * dropped.
 *
 * @param {ParentNode} root the re-rendered part of the page
 */
export function restoreLoanerPickerDrafts(root) {
    root.querySelectorAll('[data-loaner-picker]').forEach((node) => {
        const picker = /** @type {HTMLElement} */ (node);
        const row = textRowOf(picker);
        const id = row ? row.dataset.textId || '' : '';
        const draft = drafts.get(id);
        const list = picker.querySelector('[data-loaner-picker-chips]');
        if (!row || !draft || !list || !shown(picker)) {
            return;
        }
        if (!unsaved(picker, draft.chips)) {
            drafts.delete(id);
            return;
        }
        showChips(picker, list, draft.chips);
        row.dataset.version = draft.version;
    });
    const held = new Set(
        Array.from(document.querySelectorAll('[data-loaner-picker]'))
            .filter(shown)
            .map((picker) => {
                const row = textRowOf(picker);
                return row ? row.dataset.textId || '' : '';
            }),
    );
    Array.from(drafts.keys())
        .filter((id) => !held.has(id))
        .forEach((id) => drafts.delete(id));
}

/**
 * Drops a text's draft and puts each of its row's pickers back to the chips and the version the
 * server last rendered, as cancelling its editor does.
 *
 * @param {HTMLElement} row the text row
 */
export function discardLoanerPickerDraft(row) {
    drafts.delete(row.dataset.textId || '');
    row.querySelectorAll('[data-loaner-picker]').forEach((node) => {
        const picker = /** @type {HTMLElement} */ (node);
        const saved = rendered.get(picker);
        const list = picker.querySelector('[data-loaner-picker-chips]');
        if (!saved || !list) {
            return;
        }
        showChips(picker, list, saved.chips);
        row.dataset.version = saved.version;
    });
}

/**
 * Replaces the chips a picker shows.
 *
 * @param {HTMLElement} picker the picker
 * @param {Element} list its chip list
 * @param {LoanerPickerChip[]} chips the chips to show, in their order
 */
function showChips(picker, list, chips) {
    keepRendered(picker);
    list.replaceChildren();
    chips.forEach((chip) => addChip(picker, chip.id, chip.name));
}

/**
 * Adds a chosen ship type to its picker's chips unless it is there already.
 *
 * @param {HTMLElement} picker the picker
 * @param {string} id the ship type
 * @param {string} name the ship type's name
 */
function addChip(picker, id, name) {
    const chips = picker.querySelector('[data-loaner-picker-chips]');
    if (!chips || chosenShipTypeIds(picker).includes(id)) {
        return;
    }
    const label = formatLoanerMessage(LOANER_MATRIX_MSG.pickerRemove, name);
    const chip = document.createElement('li');
    chip.className = 'chip chip--data chip-picker__chip';
    chip.dataset.shipTypeId = id;
    krtHtml.set(
        chip,
        krtHtml`<span>${name}</span><button type="button" class="chip-picker__remove" data-trigger="loaner-picker-remove" aria-label="${label}" title="${label}"><svg class="krt-icon" aria-hidden="true"><use href="#krt-icon-close"/></svg></button>`,
    );
    chips.append(chip);
}

/**
 * Wires every type picker of the page: a type picked in the search joins the chips and the search
 * empties again, and a chip's remove button drops it; either keeps the picker's draft for
 * {@link restoreLoanerPickerDrafts}. The searches are turned into comboboxes by
 * {@link enhanceLoanerTypePickers} once their picker is shown.
 */
export function initLoanerTypePickers() {
    document.addEventListener('change', (event) => {
        const hidden = /** @type {HTMLElement & { krtCombobox?: KrtComboboxController }} */ (
            event.target
        );
        const picker = /** @type {HTMLElement | null} */ (hidden.closest('[data-loaner-picker]'));
        const controller = hidden.krtCombobox;
        if (!picker || !controller) {
            return;
        }
        const chosen = controller.selection();
        if (!chosen.value) {
            return;
        }
        keepRendered(picker);
        addChip(picker, chosen.value, chosen.label);
        remember(picker);
        controller.setValue('');
    });
    krtEvents.on('click', 'loaner-picker-remove', (el) => {
        const picker = /** @type {HTMLElement | null} */ (el.closest('[data-loaner-picker]'));
        if (!picker) {
            return;
        }
        keepRendered(picker);
        el.closest('[data-ship-type-id]')?.remove();
        remember(picker);
    });
}
