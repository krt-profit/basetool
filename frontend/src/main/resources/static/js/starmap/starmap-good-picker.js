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

import { GoodField } from '/js/starmap/starmap-good-field.js';

/** @import { Good } from '/js/starmap/starmap-good.js' */

/** The field for the good and the switch between buying and selling. */
export class GoodPicker {
    /**
     * @param {HTMLSelectElement} select the field, which a combobox replaces
     * @param {HTMLElement} sides the switch with its two radio buttons
     * @param {(good: Good | null) => void} onChoice takes what the member chose
     */
    constructor(select, sides, onChoice) {
        this.field = new GoodField(select, ['commodity', 'item'], () => onChoice(this.choice()));
        this.sides = /** @type {HTMLInputElement[]} */ ([
            ...sides.querySelectorAll('input[type="radio"]'),
        ]);
        sides.addEventListener('change', () => {
            const good = this.choice();
            if (good !== null) onChoice(good);
        });
    }

    /** @returns {Good | null} what the fields say, or null without a good */
    choice() {
        const { good } = this.field;
        if (good === null) return null;
        const sells = this.sides.some((side) => side.checked && side.value === 'SELL');
        return { ...good, side: sells && good.type === 'commodity' ? 'SELL' : 'BUY' };
    }

    /**
     * Shows the good of the filter. An item cannot be sold.
     *
     * @param {Good | null} good the good, or null for none
     */
    show(good) {
        this.field.show(good);
        for (const side of this.sides) {
            if (good !== null) side.checked = side.value === good.side;
            side.disabled = good?.type === 'item' && side.value === 'SELL';
        }
    }
}
