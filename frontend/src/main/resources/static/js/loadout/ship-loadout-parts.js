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

/** The dialog that lists the parts a slot takes (REQ-LOADOUT-028). */

import { krtEvents } from '/js/kernel/event-delegation.js';
import { krtFetch } from '/js/kernel/krt-fetch.js';
import { krtModal } from '/js/kernel/krt-modal.js';
import { krtTableSort } from '/js/kernel/krt-table-sort.js';
import { slotsOf } from '/js/loadout/ship-loadout-draft.js';

const PARTS_MODAL = 'loadout-parts-modal';
const NAME = 'name';

/**
 * Wires the part dialog.
 *
 * @param {{ sections: KrtPageSections, text: (name: string) => string,
 *     draft: import('/js/loadout/ship-loadout-draft.js').LoadoutDraft }} page the page and its
 *     unsaved state
 */
export function initPartDialog({ sections, text, draft }) {
    const list = document.getElementById('loadout-parts');
    const title = document.getElementById('loadout-parts-slot');

    /**
     * The slots the dialog is open for; a new list with each opening.
     *
     * @type {string[]}
     */
    let slots = [];

    krtEvents.on('click', 'loadout-part-open', async (button) => {
        const row = button.closest('details');
        if (!(row instanceof HTMLElement) || !list || !title) return;
        const asked = slotsOf(button);
        slots = asked;
        title.textContent = row.dataset.slotName || '';
        krtFetch.setTrustedHtml(list, '');
        krtModal.open(PARTS_MODAL);
        const result = await sections.write({
            method: 'POST',
            url: `${draft.loadoutUrl()}/parts`,
            payload: {
                slot: asked[0],
                entries: draft.entries(),
                mounted: row.dataset.itemId || null,
            },
            accept: 'text/html',
            toast: false,
            errorMessage: text('loadError'),
        });
        if (slots !== asked || !krtModal.isOpen(PARTS_MODAL)) return;
        if (!result.ok || typeof result.body !== 'string') {
            krtModal.close(PARTS_MODAL);
            return;
        }
        krtFetch.setTrustedHtml(list, result.body);
        wireTable();
    });

    krtEvents.on('click', 'loadout-part-pick', async (button) => {
        krtModal.close(PARTS_MODAL);
        await draft.edit({ kind: 'MOUNT', slots, itemId: button.dataset.itemId });
    });
}

/** Makes the list searchable and sortable and puts the focus into the search. */
function wireTable() {
    const table = document.getElementById('loadout-part-table');
    const search = document.getElementById('loadout-part-search');
    if (!(table instanceof HTMLTableElement) || !(search instanceof HTMLInputElement)) return;
    const firstValue = table.querySelector('th.num button[data-sort-key]');
    krtTableSort.attach(table, {
        initial: firstValue
            ? { key: firstValue.getAttribute('data-sort-key') || NAME, dir: 'desc' }
            : { key: NAME, dir: 'asc' },
        valueOf: partValue,
        tiebreak: byName,
    });
    search.addEventListener('input', () => showMatches(table, search.value));
    search.focus();
}

/**
 * Reads what a part is sorted by.
 *
 * @param {HTMLTableRowElement} row the part's row
 * @param {string} key the column
 * @returns {string | number | null} the value, null when the part states none
 */
function partValue(row, key) {
    if (key === NAME) return row.dataset.name || '';
    const cell = Array.from(row.cells).find((it) => it.dataset.column === key);
    return cell?.dataset.amount ? Number(cell.dataset.amount) : null;
}

/**
 * Orders two parts by name.
 *
 * @param {HTMLTableRowElement} a the first row
 * @param {HTMLTableRowElement} b the second row
 * @returns {number} negative, zero or positive
 */
function byName(a, b) {
    return (a.dataset.name || '').localeCompare(b.dataset.name || '');
}

/**
 * Shows the parts whose name contains the search text.
 *
 * @param {HTMLTableElement} table the list
 * @param {string} query the search text
 */
function showMatches(table, query) {
    const needle = query.trim().toLocaleLowerCase();
    const rows = Array.from(table.tBodies[0].rows);
    rows.forEach((row) => {
        row.hidden = !(row.dataset.name || '').toLocaleLowerCase().includes(needle);
    });
    const none = rows.every((row) => row.hidden);
    table.hidden = none;
    const noMatch = document.getElementById('loadout-part-no-match');
    if (noMatch) noMatch.hidden = !none;
}
