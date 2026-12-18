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

import { krtNumberInput } from '/js/kernel/krt-number-input.js';

/** The refinery units one SCU holds. */
const UNITS_PER_SCU = 100;

/** The decimals of the SCU field, its `step="0.001"`. */
const SCU_FRACTION_DIGITS = 3;

/**
 * Shows the SCU amount of a goods row, its output units divided by {@link UNITS_PER_SCU}, in the
 * row's read-only SCU field (REQ-REFINERY-030).
 *
 * Both fields are enhanced before they are read and written: a `krt:swapped` handler runs before
 * the number-input observer has seen the swapped-in fields, and that observer reads text it did not
 * write as display text, where the German group separator would turn `0.290` into 290.
 *
 * @param {number | string | null} index the row index, as a number or its `data-index` text
 */
export function showGoodScu(index) {
    const units = document.getElementById(`outputQuantity_${index}`);
    const scu = document.getElementById(`outputQuantityScu_${index}`);
    if (!(units instanceof HTMLInputElement) || !(scu instanceof HTMLInputElement)) return;
    krtNumberInput.enhance(units);
    krtNumberInput.enhance(scu);
    const amount = Number.parseInt(units.value, 10);
    scu.value = Number.isNaN(amount) ? '' : (amount / UNITS_PER_SCU).toFixed(SCU_FRACTION_DIGITS);
}
