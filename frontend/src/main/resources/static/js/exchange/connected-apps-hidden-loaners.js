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

import { localisedName } from '/js/kernel/krt-localised-name.js';

/**
 * A loaner type a held loaner change set hides, with the number of the member's loaners of it.
 *
 * @typedef {{ name: string, count: number }} HiddenLoanerType
 */

/**
 * Groups the hidden loaners of a mass-change result by their type (REQ-XCH-021, REQ-XCH-060).
 *
 * @param {ApiDto<'ShipTypeNameDto'>[] | null | undefined} hiddenLoaners the type of each hidden
 *     loaner in name order, absent for another resource
 * @returns {HiddenLoanerType[]} one entry per type, told apart by its id, in the given order
 */
export function hiddenLoanerTypes(hiddenLoaners) {
    /** @type {Map<string | undefined, HiddenLoanerType>} */
    const byType = new Map();
    for (const type of hiddenLoaners || []) {
        const entry = byType.get(type.id);
        if (entry) {
            entry.count += 1;
        } else {
            byType.set(type.id, { name: localisedName(type.name, type.nameDe), count: 1 });
        }
    }
    return [...byType.values()];
}
