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

/** The segments of „Alle · Schiffe · Loaner" that carry a count, with the stats attribute of each. */
const KIND_COUNTS = [
    ['SHIP', 'data-kind-ship'],
    ['LOANER', 'data-kind-loaner'],
];

/**
 * Copies the counts of the filter „Alle · Schiffe · Loaner" the swapped list carries on its stats
 * element into the filter's segments (REQ-HANGAR-042); a count that could not be read keeps the
 * segment's number.
 *
 * @param {HTMLFormElement | null} filterForm the list's filter form, absent without the filter
 * @param {Element} stats the swapped list's stats element
 */
export function syncKindCounts(filterForm, stats) {
    if (!filterForm) return;
    KIND_COUNTS.forEach(([value, name]) => {
        const count = stats.getAttribute(name);
        const input = filterForm.querySelector(`input[name="kind"][value="${value}"]`);
        const label = input ? input.closest('label') : null;
        const badge = label ? label.querySelector('.krt-segmented__count') : null;
        if (badge && count !== null && count !== '') badge.textContent = count;
    });
}
