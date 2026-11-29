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

/* global LOANER_MATRIX_MSG, LOANER_MATRIX_CONFLICT */

import { krtEvents } from '/js/kernel/event-delegation.js';
import { showFrontendErrorToast, showFrontendSuccessToast } from '/js/kernel/toast.js';
import { chosenShipTypeIds, enhanceLoanerTypePickers } from '/js/catalogue/loaner-type-picker.js';

/** The texts' write routes, below which each text's mapping and ignore lie. */
const TEXTS_URL = '/admin/loaner-matrix/texts';

/** Both tabs show the texts, so every write re-renders both where they are on the page. */
const REFRESH = ['loaner-revisions', 'loaner-texts'];

/**
 * What the tab „Texte" filters by, kept across every re-render of the tab.
 *
 * @type {{ status: string, query: string }}
 */
const filter = { status: '', query: '' };

/**
 * The texts whose editor is open on the tab „Texte", kept across every re-render.
 *
 * @type {Set<string>}
 */
const editing = new Set();

/**
 * The open texts selected for a confirmation, kept across every re-render.
 *
 * @type {Set<string>}
 */
const selected = new Set();

/**
 * Fills the placeholders of a message.
 *
 * @param {string} template the message with {0}, {1}, … placeholders
 * @param {...(string | number)} values the values in placeholder order
 * @returns {string} the filled message
 */
function format(template, ...values) {
    return values.reduce(
        (/** @type {string} */ text, value, index) =>
            text.replace(`{${index}}`, () => String(value)),
        template,
    );
}

/**
 * Returns the text row around an element.
 *
 * @param {Element} el an element inside the row
 * @returns {HTMLElement | null} the row
 */
function rowOf(el) {
    return /** @type {HTMLElement | null} */ (el.closest('[data-loaner-text]'));
}

/**
 * Reads the text's counter the row shows.
 *
 * @param {HTMLElement} row the text row
 * @returns {number} the counter
 */
function versionOf(row) {
    return Number(row.dataset.version || '0');
}

/**
 * Opens or closes a row's editor on the tab „Texte"; an opened editor's search becomes a combobox.
 *
 * @param {HTMLElement} row the text row
 * @param {boolean} open whether the editor shows
 */
function setEditing(row, open) {
    row.querySelectorAll('[data-loaner-view]').forEach((el) => {
        /** @type {HTMLElement} */ (el).hidden = open;
    });
    row.querySelectorAll('[data-loaner-editor]').forEach((el) => {
        /** @type {HTMLElement} */ (el).hidden = !open;
    });
    const id = row.dataset.textId || '';
    if (open) {
        editing.add(id);
        enhanceLoanerTypePickers(row);
    } else {
        editing.delete(id);
    }
}

/**
 * Shows only the rows of the tab „Texte" that match the state filter and the search, and says
 * when none does.
 */
function applyFilter() {
    const panel = document.querySelector('[data-loaner-texts-panel]');
    if (!panel) {
        return;
    }
    const search = /** @type {HTMLInputElement | null} */ (
        panel.querySelector('#loaner-text-search')
    );
    if (search && search.value !== filter.query) {
        search.value = filter.query;
    }
    panel.querySelectorAll('input[name="loaner-text-filter"]').forEach((node) => {
        const radio = /** @type {HTMLInputElement} */ (node);
        radio.checked = radio.value === filter.status;
    });
    const query = filter.query.trim().toLowerCase();
    const rows = Array.from(panel.querySelectorAll('[data-loaner-filterable]'));
    let shown = 0;
    rows.forEach((node) => {
        const row = /** @type {HTMLElement} */ (node);
        const names = Array.from(row.querySelectorAll('[data-loaner-view] .chip')).map(
            (chip) => chip.textContent || '',
        );
        const haystack = [row.dataset.text || '', ...names].join(' ').toLowerCase();
        row.hidden =
            (filter.status !== '' && row.dataset.status !== filter.status) ||
            (query !== '' && !haystack.includes(query));
        if (!row.hidden) {
            shown += 1;
        }
    });
    const none = /** @type {HTMLElement | null} */ (panel.querySelector('[data-loaner-no-match]'));
    if (none) {
        none.hidden = shown > 0 || rows.length === 0;
    }
}

/**
 * Brings the open-texts card up to date: the selection the administrator made, the count in its
 * foot and whether „Ausgewählte bestätigen" can run.
 */
function updateSelection() {
    const card = document.querySelector('[data-loaner-open-texts]');
    if (!card) {
        return;
    }
    let count = 0;
    card.querySelectorAll('[data-loaner-select]').forEach((node) => {
        const box = /** @type {HTMLInputElement} */ (node);
        const row = rowOf(box);
        const id = row ? row.dataset.textId || '' : '';
        if (selected.has(id)) {
            box.checked = true;
            count += 1;
        }
    });
    const counter = /** @type {HTMLElement | null} */ (
        card.querySelector('[data-loaner-selected-count]')
    );
    if (counter) {
        counter.textContent = format(
            LOANER_MATRIX_MSG.selectedCount,
            count,
            counter.dataset.selectable || '0',
        );
    }
    const confirm = /** @type {HTMLButtonElement | null} */ (
        card.querySelector('[data-trigger="loaner-texts-confirm-selected"]')
    );
    if (confirm) {
        confirm.disabled = count === 0;
    }
}

/**
 * Brings a re-rendered tab back to where the administrator was: the open editors, the selection,
 * the filter and the comboboxes of the open texts.
 *
 * @param {ParentNode} root the re-rendered part of the page
 */
function restore(root) {
    root.querySelectorAll('[data-loaner-open-texts]').forEach((card) =>
        enhanceLoanerTypePickers(card),
    );
    root.querySelectorAll('[data-loaner-filterable]').forEach((node) => {
        const row = /** @type {HTMLElement} */ (node);
        if (editing.has(row.dataset.textId || '')) {
            setEditing(row, true);
        }
    });
    const present = new Set(
        Array.from(document.querySelectorAll('[data-loaner-open-texts] [data-loaner-text]')).map(
            (row) => /** @type {HTMLElement} */ (row).dataset.textId || '',
        ),
    );
    Array.from(selected)
        .filter((id) => !present.has(id))
        .forEach((id) => selected.delete(id));
    updateSelection();
    applyFilter();
}

/**
 * Wires the texts of the page „Loaner-Matrix" (REQ-HANGAR-028, REQ-HANGAR-029): the open texts'
 * selection and their confirmation in one step or one at a time, setting a text to ignore, the
 * inline edit of the tab „Texte" and its filter. Every write re-renders both tabs in place and
 * tells the other open pages.
 *
 * @param {KrtPageSections} sections the page's section seam
 */
export function initLoanerTexts(sections) {
    /**
     * Sends one write and names its effect in a toast.
     *
     * @param {HTMLElement} button the control that started it
     * @param {string} url the relay's route
     * @param {unknown} payload the request body
     * @param {string} message the success toast
     */
    function send(button, url, payload, message) {
        sections.write({
            method: 'POST',
            url,
            payload,
            submitter: button,
            toast: false,
            errorMessage: LOANER_MATRIX_MSG.writeError,
            conflict: LOANER_MATRIX_CONFLICT,
            refresh: REFRESH,
            onSuccess() {
                showFrontendSuccessToast(message);
            },
        });
    }

    /**
     * Maps one text to the ship types its picker holds.
     *
     * @param {HTMLElement} button the control that started it
     * @param {string} message the success toast's template
     */
    function map(button, message) {
        const row = rowOf(button);
        if (!row) {
            return;
        }
        const shipTypeIds = chosenShipTypeIds(row);
        if (shipTypeIds.length === 0) {
            showFrontendErrorToast(LOANER_MATRIX_MSG.pickFirst);
            return;
        }
        editing.delete(row.dataset.textId || '');
        send(
            button,
            `${TEXTS_URL}/${encodeURIComponent(row.dataset.textId || '')}/mapping`,
            { version: versionOf(row), shipTypeIds },
            format(message, row.dataset.text || ''),
        );
    }

    krtEvents.on('click', 'loaner-text-confirm', (button) => {
        map(button, LOANER_MATRIX_MSG.textConfirmed);
    });

    krtEvents.on('click', 'loaner-text-save', (button) => {
        const row = rowOf(button);
        const remap =
            row && (row.dataset.status === 'CONFIRMED' || row.dataset.status === 'RESTING');
        map(button, remap ? LOANER_MATRIX_MSG.textRemapped : LOANER_MATRIX_MSG.textConfirmed);
    });

    krtEvents.on('click', 'loaner-text-ignore', (button) => {
        const row = rowOf(button);
        if (!row) {
            return;
        }
        const id = row.dataset.textId || '';
        selected.delete(id);
        editing.delete(id);
        send(
            button,
            `${TEXTS_URL}/${encodeURIComponent(id)}/ignore`,
            { version: versionOf(row) },
            format(LOANER_MATRIX_MSG.textIgnored, row.dataset.text || ''),
        );
    });

    krtEvents.on('click', 'loaner-text-edit', (button) => {
        const row = rowOf(button);
        if (row) {
            setEditing(row, true);
        }
    });

    krtEvents.on('click', 'loaner-text-cancel', (button) => {
        const row = rowOf(button);
        if (row) {
            setEditing(row, false);
        }
    });

    krtEvents.on('click', 'loaner-texts-confirm-selected', (button) => {
        const card = button.closest('[data-loaner-open-texts]');
        if (!card) {
            return;
        }
        const rows = Array.from(card.querySelectorAll('[data-loaner-text]'))
            .map((node) => /** @type {HTMLElement} */ (node))
            .filter((row) => selected.has(row.dataset.textId || ''));
        const texts = rows.map((row) => ({
            id: row.dataset.textId || '',
            version: versionOf(row),
            shipTypeIds: chosenShipTypeIds(row),
        }));
        if (texts.length === 0) {
            return;
        }
        if (texts.some((text) => text.shipTypeIds.length === 0)) {
            showFrontendErrorToast(LOANER_MATRIX_MSG.pickFirst);
            return;
        }
        selected.clear();
        send(
            button,
            `${TEXTS_URL}/confirm`,
            { texts },
            format(LOANER_MATRIX_MSG.textsConfirmed, texts.length),
        );
    });

    document.addEventListener('change', (event) => {
        const input = event.target;
        if (!(input instanceof HTMLInputElement)) {
            return;
        }
        if (input.matches('[data-loaner-select]')) {
            const row = rowOf(input);
            const id = row ? row.dataset.textId || '' : '';
            if (input.checked) {
                selected.add(id);
            } else {
                selected.delete(id);
            }
            updateSelection();
        } else if (input.name === 'loaner-text-filter') {
            filter.status = input.value;
            applyFilter();
        }
    });

    document.addEventListener('input', (event) => {
        const input = event.target;
        if (input instanceof HTMLInputElement && input.id === 'loaner-text-search') {
            filter.query = input.value;
            applyFilter();
        }
    });

    document.addEventListener('krt:swapped', (event) => {
        const detail = /** @type {CustomEvent<{ container?: Element }>} */ (event).detail;
        restore(detail && detail.container ? detail.container : document);
    });

    restore(document);
}
