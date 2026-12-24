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

/** Lets the member choose the commodity or item of the filter and what to do with it (REQ-MAP-023). */

import '/js/kernel/krt-catalog-search.js';
import { krtComboboxRemoteSources } from '/js/kernel/krt-combobox-sources.js';
import { krtSearchableSelect } from '/js/kernel/krt-searchable-select.js';

/** @import { Good } from '/js/starmap/starmap-good.js' */

/** The searches that find goods, by what they find. */
const SOURCES = /** @type {const} */ ({
    commodity: 'remote-materials',
    item: 'remote-game-items',
});

/** Separates the type of a good from its id in the value of an option. */
const TYPE_END = ':';

/**
 * Searches commodities and items at once.
 *
 * @param {string} query what the member typed
 * @returns {Promise<{ value: string, label: string }[]>} the options, commodities first
 */
async function searchGoods(query) {
    const found = await Promise.all(
        Object.entries(SOURCES).map(async ([type, source]) =>
            (await krtComboboxRemoteSources[source](query)).map(({ value, label }) => ({
                value: `${type}${TYPE_END}${value}`,
                label,
            })),
        ),
    );
    return found.flat();
}

/** The field for the good and the switch between buying and selling. */
export class GoodPicker {
    /**
     * @param {HTMLSelectElement} select the field, which a combobox replaces
     * @param {HTMLElement} sides the switch with its two radio buttons
     * @param {(good: Good | null) => void} onChoice takes what the member chose
     */
    constructor(select, sides, onChoice) {
        const { id } = select;
        krtSearchableSelect(select, { remoteSource: searchGoods });
        this.field = /** @type {HTMLInputElement} */ (document.getElementById(id));
        this.sides = /** @type {HTMLInputElement[]} */ ([
            ...sides.querySelectorAll('input[type="radio"]'),
        ]);
        this.field.addEventListener('change', () => onChoice(this.choice()));
        sides.addEventListener('change', () => {
            const good = this.choice();
            if (good !== null) onChoice(good);
        });
    }

    /** @returns {Good | null} what the fields say, or null without a good */
    choice() {
        const { value, label } = this.selection();
        if (value === '') return null;
        const [type, id] = value.split(TYPE_END);
        const sells = this.sides.some((side) => side.checked && side.value === 'SELL');
        return type === 'commodity'
            ? { type, id, side: sells ? 'SELL' : 'BUY', name: label }
            : { type: 'item', id, side: 'BUY', name: label };
    }

    /**
     * Shows the good of the filter. An item cannot be sold.
     *
     * @param {Good | null} good the good, or null for none
     */
    show(good) {
        const value = good === null ? '' : `${good.type}${TYPE_END}${good.id}`;
        const label = good?.name ?? '';
        const shown = this.selection();
        if (shown.value !== value || shown.label !== label) {
            this.field.krtCombobox?.setValue(value, label);
        }
        for (const side of this.sides) {
            if (good !== null) side.checked = side.value === good.side;
            side.disabled = good?.type === 'item' && side.value === 'SELL';
        }
    }

    /** @returns {{ value: string, label: string }} what the field holds */
    selection() {
        return this.field.krtCombobox?.selection() ?? { value: '', label: '' };
    }
}
