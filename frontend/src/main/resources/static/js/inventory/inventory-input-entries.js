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

/* global MSG_UNIT_PIECE, MSG_UNIT_SCU */

import { krtEnhanceComboboxes } from '/js/kernel/krt-searchable-select.js';
import { krtEvents } from '/js/kernel/event-delegation.js';
import { krtFocusNewRow } from '/js/kernel/krt-row-focus.js';
import { krtNumberInput } from '/js/kernel/krt-number-input.js';

const ENTRIES_ID = 'inventory-entries';
const TEMPLATE_ID = 'inventoryEntryTemplate';
const LIMIT_HINT_ID = 'inventoryEntriesLimit';
const FALLBACK_MAX_ENTRIES = 50;

/** @type {Array<() => void>} */
const changeListeners = [];

/**
 * The catalog mode every entry of the booking shares (REQ-INV-029).
 *
 * @returns {'material' | 'item'} the checked mode, `material` when none is checked
 */
export function currentCatalogMode() {
    const checked = /** @type {HTMLInputElement | null} */ (
        document.querySelector('input[name="inventoryCatalogMode"]:checked')
    );
    return checked && checked.value === 'item' ? 'item' : 'material';
}

/**
 * The entry rows of the booking in their order (REQ-INV-073).
 *
 * @returns {HTMLElement[]} the rows; empty when the page has no entry list
 */
export function entryRows() {
    const container = document.getElementById(ENTRIES_ID);
    return container
        ? /** @type {HTMLElement[]} */ (Array.from(container.querySelectorAll('[data-entry-row]')))
        : [];
}

/**
 * The control of one field of an entry row: the input, or a combobox's hidden input.
 *
 * @param {Element} row the entry row
 * @param {string} field the field name, such as `materialId` or `amount`
 * @returns {HTMLInputElement | HTMLSelectElement | null} the control, or null when the row has none
 */
export function entryField(row, field) {
    const control = row.querySelector(`[data-entry-field="${field}"]`);
    return control instanceof HTMLInputElement || control instanceof HTMLSelectElement
        ? control
        : null;
}

/**
 * The quantity type of the material an entry row names.
 *
 * @param {Element} row the entry row
 * @returns {string} `PIECE`, `SCU`, or empty when no material is picked
 */
export function entryQuantityType(row) {
    const control = entryField(row, 'materialId');
    if (!control || !control.value) return '';
    if (control.dataset.quantityType) return control.dataset.quantityType;
    if (control instanceof HTMLSelectElement) {
        const option = control.selectedOptions[0];
        return (option && option.getAttribute('data-quantity-type')) || '';
    }
    return '';
}

/**
 * Registers a listener that runs after an entry row was added or removed.
 *
 * @param {() => void} listener the listener
 */
export function onEntriesChanged(listener) {
    changeListeners.push(listener);
}

/**
 * The most entries one booking may carry, as the page states it.
 *
 * @returns {number} the limit
 */
function maxEntries() {
    const container = document.getElementById(ENTRIES_ID);
    const limit = container ? parseInt(container.dataset.maxEntries || '', 10) : NaN;
    return isNaN(limit) || limit < 1 ? FALLBACK_MAX_ENTRIES : limit;
}

/**
 * Shows the cells of the active catalog mode and disables the controls of the other, in every
 * entry row and in the column head, so only the active mode's values are submitted.
 *
 * @param {Element | Document} [root] the part to update; the whole page when omitted
 */
export function applyEntryMode(root = document) {
    const mode = currentCatalogMode();
    root.querySelectorAll('[data-entry-mode]').forEach((cell) => {
        if (!(cell instanceof HTMLElement)) return;
        const active = cell.dataset.entryMode === mode;
        cell.hidden = !active;
        cell.querySelectorAll('input, select, textarea').forEach((control) => {
            /** @type {HTMLInputElement} */ (control).disabled = !active;
        });
    });
    const rows =
        root instanceof HTMLElement && root.matches('[data-entry-row]') ? [root] : entryRows();
    rows.forEach((row) => updateEntryUnit(row));
}

/**
 * Adapts an entry row's amount field to what it counts: whole pieces for a game item or a
 * piece material, three decimals and the SCU hint for an SCU material.
 *
 * @param {Element} row the entry row
 */
export function updateEntryUnit(row) {
    const amount = entryField(row, 'amount');
    const unit = row.querySelector('[data-role="amount-unit"]');
    const hint = row.querySelector('.scu-hint');
    const type = currentCatalogMode() === 'item' ? 'PIECE' : entryQuantityType(row);
    if (amount) amount.setAttribute('step', type === 'PIECE' ? '1' : '0.001');
    if (unit) {
        unit.textContent =
            type === 'PIECE' ? `(${MSG_UNIT_PIECE})` : type === 'SCU' ? `(${MSG_UNIT_SCU})` : '';
    }
    if (hint) hint.classList.toggle('is-hidden', type !== 'SCU');
}

/**
 * Mirrors the picked game item's label into its row's hidden name field.
 *
 * @param {HTMLInputElement | HTMLSelectElement} control the game item control of a row
 */
export function syncGameItemNameEcho(control) {
    const row = control.closest('[data-entry-row]');
    const echo = row ? entryField(row, 'gameItemName') : null;
    if (!echo) return;
    let label = '';
    const wrapper = control.closest('.krt-combobox');
    if (wrapper) {
        const textbox = /** @type {HTMLInputElement | null} */ (
            wrapper.querySelector('.krt-combobox__input')
        );
        label = textbox ? textbox.value.trim() : '';
    } else if (control instanceof HTMLSelectElement && control.selectedOptions[0]) {
        label = String(control.selectedOptions[0].textContent).trim();
    }
    echo.value = label;
}

/**
 * Renumbers the field names and ids of every entry row; the first row keeps the plain ids
 * (`materialId`, `amount`, …), the others carry their position as a suffix.
 */
function reindexEntryRows() {
    entryRows().forEach((row, index) => {
        const suffix = index === 0 ? '' : `-${index}`;
        row.querySelectorAll('[data-entry-field]').forEach((control) => {
            const field = control.getAttribute('data-entry-field');
            if (control instanceof HTMLInputElement || control instanceof HTMLSelectElement) {
                control.name = `entries[${index}].${field}`;
                control.id = `${field}${suffix}`;
            }
        });
        row.querySelectorAll('label[data-entry-label]').forEach((label) => {
            /** @type {HTMLLabelElement} */ (label).htmlFor =
                `${label.getAttribute('data-entry-label')}${suffix}`;
        });
        const unit = row.querySelector('[data-role="amount-unit"]');
        if (unit) toggleId(unit, 'amount-unit', index === 0);
        const hint = row.querySelector('.scu-hint');
        if (hint) toggleId(hint, 'amount-scu-hint', index === 0);
    });
    syncEntryControls();
}

/**
 * Gives an element an id or takes it away.
 *
 * @param {Element} element the element
 * @param {string} id the id
 * @param {boolean} present whether the element carries the id
 */
function toggleId(element, id, present) {
    if (present) {
        element.id = id;
    } else {
        element.removeAttribute('id');
    }
}

/**
 * Enables the remove buttons while more than one row is left and the add buttons while the limit
 * is not reached, and shows the limit hint once it is.
 */
function syncEntryControls() {
    const rows = entryRows();
    const full = rows.length >= maxEntries();
    rows.forEach((row) => {
        const remove = row.querySelector('[data-trigger="inv-input-remove-entry"]');
        if (remove instanceof HTMLButtonElement) remove.disabled = rows.length <= 1;
    });
    document.querySelectorAll('[data-trigger="inv-input-add-entry"]').forEach((button) => {
        /** @type {HTMLButtonElement} */ (button).disabled = full;
    });
    const hint = document.getElementById(LIMIT_HINT_ID);
    if (hint) hint.hidden = !full;
}

/**
 * Copies the location of one row into another, so a new entry starts where the last one is stored.
 *
 * @param {Element} from the row to copy from
 * @param {Element} to the row to copy into
 */
function copyLocation(from, to) {
    const source = entryField(from, 'locationId');
    const target = entryField(to, 'locationId');
    if (!source || !target || !source.krtCombobox || !target.krtCombobox) return;
    const selection = source.krtCombobox.selection();
    if (selection.value) {
        target.krtCombobox.setValue(selection.value, selection.label, selection.data);
    }
}

/**
 * Tells every listener that the number of rows changed.
 */
function announceChange() {
    changeListeners.forEach((listener) => listener());
}

/**
 * Appends an empty entry row that starts at the last row's location (REQ-INV-073); its amount is
 * enhanced as a number field at once, so a value written into it is read as canonical (REQ-UI-037).
 *
 * @returns {HTMLElement | null} the new row, or null at the limit or without an entry list
 */
export function addEntryRow() {
    const container = document.getElementById(ENTRIES_ID);
    const template = document.getElementById(TEMPLATE_ID);
    const rows = entryRows();
    if (!container || !(template instanceof HTMLTemplateElement) || rows.length >= maxEntries()) {
        return null;
    }
    const fragment = /** @type {DocumentFragment} */ (template.content.cloneNode(true));
    const row = fragment.querySelector('[data-entry-row]');
    if (!(row instanceof HTMLElement)) return null;
    container.appendChild(fragment);
    krtNumberInput.enhanceWithin(row);
    reindexEntryRows();
    krtEnhanceComboboxes(row);
    applyEntryMode(row);
    const last = rows[rows.length - 1];
    if (last) copyLocation(last, row);
    announceChange();
    return row;
}

/**
 * Removes an entry row unless it is the last one.
 *
 * @param {Element} row the row to remove
 * @returns {HTMLElement | null} the row that took its place, or the new last row
 */
export function removeEntryRow(row) {
    const rows = entryRows();
    const index = rows.indexOf(/** @type {HTMLElement} */ (row));
    if (index < 0 || rows.length <= 1) return null;
    row.remove();
    reindexEntryRows();
    announceChange();
    const left = entryRows();
    return left[Math.min(index, left.length - 1)] || null;
}

/**
 * Marks the entry a refused booking names and focuses its first editable control.
 *
 * @param {number} position the one-based position of the entry
 * @returns {boolean} true when the booking has such an entry
 */
export function markRefusedEntry(position) {
    const row = entryRows()[position - 1];
    if (!row) return false;
    row.querySelectorAll('input:not([type="hidden"]), select').forEach((control) => {
        if (!(/** @type {HTMLInputElement} */ (control).disabled)) {
            control.setAttribute('aria-invalid', 'true');
        }
    });
    krtFocusNewRow(row);
    return true;
}

/**
 * Clears the refusal marks of the row a control belongs to.
 *
 * @param {Event} event the input or change event
 */
function clearRefusal(event) {
    const target = event.target instanceof Element ? event.target : null;
    const row = target ? target.closest('[data-entry-row]') : null;
    if (!row) return;
    row.querySelectorAll('[aria-invalid="true"]').forEach((control) => {
        control.removeAttribute('aria-invalid');
    });
}

/**
 * Wires the entry list: the add buttons, the remove buttons and the refusal marks.
 */
function initEntryList() {
    const container = document.getElementById(ENTRIES_ID);
    if (!container) return;
    container.addEventListener('input', clearRefusal);
    container.addEventListener('change', clearRefusal);
    krtEvents.on('click', 'inv-input-add-entry', () => krtFocusNewRow(addEntryRow()));
    krtEvents.on('click', 'inv-input-remove-entry', (button) => {
        const row = button.closest('[data-entry-row]');
        if (row) krtFocusNewRow(removeEntryRow(row));
    });
    syncEntryControls();
}

initEntryList();
