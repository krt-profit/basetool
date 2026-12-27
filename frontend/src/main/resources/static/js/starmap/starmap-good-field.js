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

/** A field that finds commodities and items by name (REQ-MAP-019, REQ-MAP-023). */

import '/js/kernel/krt-catalog-search.js';
import { krtComboboxRemoteSources } from '/js/kernel/krt-combobox-sources.js';
import { krtSearchableSelect } from '/js/kernel/krt-searchable-select.js';
import { mapText } from '/js/starmap/starmap-text.js';

/** @import { Good } from '/js/starmap/starmap-good.js' */

/** @typedef {Omit<Good, 'side'>} FoundGood */

/**
 * The searches that find goods, by what they find.
 *
 * @type {Record<Good['type'], string>}
 */
const SOURCES = { commodity: 'remote-materials', item: 'remote-game-items' };

/** Separates the type of a good from its id in the value of an option. */
const TYPE_END = ':';

/** The field. */
export class GoodField {
    /**
     * @param {HTMLSelectElement} select the select a combobox replaces
     * @param {Good['type'][]} types what it finds, in the order of its options
     * @param {() => void} onChange hears that the member chose or cleared a good
     */
    constructor(select, types, onChange) {
        const { id } = select;
        /** The value of the good the page knows of; the combobox also tells of typing alone. */
        this.known = '';
        krtSearchableSelect(select, {
            noResultsText: mapText('noHits'),
            remoteSource: async (query) => {
                const found = await Promise.all(
                    types.map(async (type) =>
                        (await krtComboboxRemoteSources[SOURCES[type]](query)).map(
                            ({ value, label }) => ({ value: `${type}${TYPE_END}${value}`, label }),
                        ),
                    ),
                );
                return found.flat();
            },
        });
        this.input = /** @type {HTMLInputElement} */ (document.getElementById(id));
        this.input.addEventListener('change', () => {
            const { value } = this.selection;
            if (value === this.known) return;
            this.known = value;
            onChange();
        });
    }

    /** @returns {FoundGood | null} what the member chose, or null without a good */
    get good() {
        const { value, label } = this.selection;
        if (value === '') return null;
        const [type, id] = value.split(TYPE_END);
        return { type: /** @type {Good['type']} */ (type), id, name: label };
    }

    /**
     * Shows a good.
     *
     * @param {FoundGood | null} good the good, or null for none
     */
    show(good) {
        const value = good === null ? '' : `${good.type}${TYPE_END}${good.id}`;
        const label = good?.name ?? '';
        const shown = this.selection;
        this.known = value;
        if (shown.value !== value || shown.label !== label) {
            this.input.krtCombobox?.setValue(value, label);
        }
    }

    /** @returns {{ value: string, label: string }} what the combobox holds */
    get selection() {
        return this.input.krtCombobox?.selection() ?? { value: '', label: '' };
    }
}
