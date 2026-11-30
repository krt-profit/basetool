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
 * Reads the ship types a picker holds.
 *
 * @param {Element} scope the picker or an element around it
 * @returns {string[]} the chosen ship type ids in their order
 */
export function chosenShipTypeIds(scope) {
    return Array.from(scope.querySelectorAll('[data-loaner-picker-chips] [data-ship-type-id]')).map(
        (chip) => /** @type {HTMLElement} */ (chip).dataset.shipTypeId || '',
    );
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
    return Array.from(container.querySelectorAll('[data-loaner-picker]')).some((node) => {
        const editor = /** @type {HTMLElement | null} */ (node.closest('[data-loaner-editor]'));
        const chips = /** @type {HTMLElement | null} */ (
            node.querySelector('[data-loaner-picker-chips]')
        );
        if ((editor && editor.hidden) || !chips) {
            return false;
        }
        return chosenShipTypeIds(node).join(' ') !== (chips.dataset.chosen || '');
    });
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
 * empties again, and a chip's remove button drops it. The searches are turned into comboboxes by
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
        addChip(picker, chosen.value, chosen.label);
        controller.setValue('');
    });
    krtEvents.on('click', 'loaner-picker-remove', (el) => {
        el.closest('[data-ship-type-id]')?.remove();
    });
}
