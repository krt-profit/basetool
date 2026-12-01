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

import { currentOnlyOption } from '/js/kernel/krt-current-option.js';
import { showFormHint } from '/js/kernel/krt-form-hint.js';
import { krtNumberInput } from '/js/kernel/krt-number-input.js';
import { formatReorderAnnouncement, krtReorder } from '/js/kernel/krt-reorder.js';

/** @typedef {Record<string, string | number | boolean | null | undefined>} PlanningRow */

/**
 * The option text of a row's ship type that the select does not offer, and the chip shown beside
 * the select while that type is selected.
 *
 * @typedef {{ name: string, chip: string }} CurrentShipType
 */

/**
 * Edits the ordered rows of one planning section.
 *
 * A row's `[data-plan-text]` element shows the row value of that name and hides when it is empty,
 * and while it shows it describes the field beside it; its `[data-ship-type-chip]` element shows
 * the chip of the selected ship type.
 *
 * @param {HTMLElement} list the row container
 * @param {HTMLTemplateElement} template the row markup
 * @param {{
 *     liveRegion: HTMLElement | null,
 *     currentShipType: (id: string) => CurrentShipType,
 *     onMove: () => void,
 * }} options the announcement region, the label of a ship type the select does not offer, and the
 *     draft change callback
 */
export function createMissionPlanningRows(list, template, { liveRegion, currentShipType, onMove }) {
    const nameField = '[data-reorder-name-field]';
    /** The rows' hints numbered so far, so each hint has an id its field can name. */
    let hintCount = 0;
    const reorder = krtReorder.attach({
        container: list,
        itemSelector: '[data-planning-row]:has([data-reorder-move])',
        liveRegion,
        async persist() {
            syncOrder();
            onMove();
            return true;
        },
    });

    /** Synchronizes position indicators and move controls with the row order. */
    function syncOrder() {
        reorder.syncBounds();
        Array.from(list.children).forEach((row, index) => {
            const badge = row.querySelector('.ae-num');
            if (badge) badge.textContent = String(index + 1);
        });
    }

    /** @param {HTMLInputElement} field the editable name used in labels and announcements */
    function syncName(field) {
        const row = field.closest('[data-planning-row]');
        if (!(row instanceof HTMLElement)) return;
        const name = field.value.trim() || field.dataset.reorderFallback || '';
        row.dataset.reorderName = name;
        row.querySelectorAll('[data-reorder-move]').forEach((button) => {
            if (!(button instanceof HTMLButtonElement)) return;
            const pattern = (button.dataset.reorderLabel ??= button.title);
            const label = formatReorderAnnouncement(pattern, { name });
            button.setAttribute('aria-label', label);
            button.title = label;
        });
    }

    /**
     * Adds the option of a row's current value that the select does not offer: a ship type with
     * the caller's label and chip, any other value with the select's `data-unknown-label`.
     *
     * @param {HTMLSelectElement} select the row's select
     * @param {string} key the row value the select edits
     * @param {string} value the row's current value
     */
    function addCurrentOption(select, key, value) {
        const current =
            key === 'shipTypeId'
                ? currentShipType(value)
                : select.dataset.unknownLabel === undefined
                  ? null
                  : { name: select.dataset.unknownLabel, chip: '' };
        const option = current && currentOnlyOption(select.options, value, current.name);
        if (!current || !option) return;
        if (current.chip) option.dataset.chip = current.chip;
        select.add(option);
    }

    /** @param {Element} row the row whose ship-type chip follows its selected type */
    function syncShipTypeChip(row) {
        const chip = row.querySelector('[data-ship-type-chip]');
        const select = chip?.parentElement?.querySelector('select');
        if (!(chip instanceof HTMLElement) || !(select instanceof HTMLSelectElement)) return;
        chip.textContent = select.selectedOptions[0]?.dataset.chip || '';
        chip.hidden = chip.textContent === '';
    }

    /**
     * @param {PlanningRow} values initial field values
     * @returns {HTMLElement} the inserted row
     */
    function append(values) {
        const row = /** @type {HTMLElement} */ (
            template.content.firstElementChild?.cloneNode(true)
        );
        krtNumberInput.enhanceWithin(row);
        row.querySelectorAll('[data-plan-field], [name]').forEach((field) => {
            if (!(field instanceof HTMLInputElement || field instanceof HTMLSelectElement)) return;
            const key = field.dataset.planField ?? field.name;
            if (!Object.hasOwn(values, key)) return;
            const value = values[key];
            if (field instanceof HTMLInputElement && field.type === 'checkbox') {
                field.checked = value === true;
                return;
            }
            const text = value == null ? '' : String(value);
            if (field instanceof HTMLSelectElement) addCurrentOption(field, key, text);
            field.value = text;
        });
        row.querySelectorAll('[data-plan-text]').forEach((element) => {
            if (!(element instanceof HTMLElement)) return;
            const value = values[element.dataset.planText || ''];
            element.textContent = value == null ? '' : String(value);
            hintCount += 1;
            element.id = `${list.id || 'plan-rows'}-hint-${hintCount}`;
            const field = element.parentElement?.querySelector('[data-plan-field], [name]');
            if (field) {
                showFormHint(field, element, element.textContent !== '');
            } else {
                element.hidden = element.textContent === '';
            }
        });
        syncShipTypeChip(row);
        list.append(row);
        const field = row.querySelector(nameField);
        if (field instanceof HTMLInputElement) syncName(field);
        return row;
    }

    /**
     * @param {PlanningRow} [values] initial field values
     * @returns {HTMLElement} the inserted row
     */
    function add(values = {}) {
        const row = append(values);
        syncOrder();
        return row;
    }

    /** @param {PlanningRow[]} rows the replacement draft rows */
    function fill(rows) {
        list.replaceChildren();
        rows.forEach(append);
        syncOrder();
    }

    /** @param {Element} row the planning row to remove */
    function remove(row) {
        const adjacent = row.nextElementSibling || row.previousElementSibling;
        row.remove();
        syncOrder();
        (adjacent?.querySelector('input') || list.parentElement?.querySelector('button'))?.focus();
    }

    /**
     * @param {Element} row a planning row
     * @returns {PlanningRow} its field values under the keys `fill` writes
     */
    function fieldsOf(row) {
        /** @type {PlanningRow} */
        const fields = {};
        row.querySelectorAll('[data-plan-field], [name]').forEach((field) => {
            if (!(field instanceof HTMLInputElement || field instanceof HTMLSelectElement)) return;
            const key = field.dataset.planField ?? field.name;
            if (field instanceof HTMLInputElement && field.type === 'checkbox') {
                fields[key] = field.checked;
                return;
            }
            const text = field.value.trim();
            fields[key] =
                field.hasAttribute('data-number-input') && text ? Number(text) : text || null;
        });
        return fields;
    }

    /**
     * @param {Element} row a planning row
     * @returns {PlanningRow} the texts its `[data-plan-text]` elements show, by their key
     */
    function textsOf(row) {
        /** @type {PlanningRow} */
        const texts = {};
        row.querySelectorAll('[data-plan-text]').forEach((element) => {
            if (element instanceof HTMLElement && element.dataset.planText && element.textContent)
                texts[element.dataset.planText] = element.textContent;
        });
        return texts;
    }

    /**
     * Reads every row of the section, empty ones included, under the keys `fill` writes.
     *
     * @returns {PlanningRow[]} the field values per row, in order
     */
    function values() {
        return Array.from(list.children, fieldsOf);
    }

    /**
     * Reads every row for a draft (REQ-FE-041): its field values and the texts it shows, such as
     * the hint naming the ship type a unit left out, so `fill` shows them again on restore.
     *
     * @returns {PlanningRow[]} the field values and shown texts per row, in order
     */
    function draftValues() {
        return Array.from(list.children, (row) => ({ ...fieldsOf(row), ...textsOf(row) }));
    }

    list.addEventListener('input', (event) => {
        const field = event.target;
        if (field instanceof HTMLInputElement && field.matches(nameField)) syncName(field);
    });
    list.addEventListener('change', (event) => {
        const row =
            event.target instanceof HTMLSelectElement
                ? event.target.closest('[data-planning-row]')
                : null;
        if (row) syncShipTypeChip(row);
    });

    return { list, add, fill, remove, values, draftValues };
}
