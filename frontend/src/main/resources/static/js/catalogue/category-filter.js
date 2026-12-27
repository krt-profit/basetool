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

/**
 * The category filter a trading page shows.
 *
 * @returns {HTMLSelectElement | null} the select
 */
function categorySelect() {
    return /** @type {HTMLSelectElement | null} */ (document.getElementById('categoryFilter'));
}

/**
 * The category the trading list is limited to, its subgroups included (REQ-TRADE-047).
 *
 * @returns {string | null} the category's id, or `null` for all categories
 */
export function chosenCategory() {
    const select = categorySelect();
    return select && select.value !== '' ? select.value : null;
}

/**
 * The group of a result row under category heads. Category names need not be unique, so the id
 * tells two groups apart.
 *
 * @param {HTMLTableRowElement} row the row, carrying `data-category-id`
 * @returns {string} the category's id, empty for the shared group of the rows without one
 */
export function categoryGroupOf(row) {
    return row.getAttribute('data-category-id') || '';
}

/**
 * Chooses a saved category again; one the page no longer offers leaves all categories.
 *
 * @param {unknown} saved the saved id
 */
export function restoreCategory(saved) {
    const select = categorySelect();
    if (select && Array.from(select.options).some((option) => option.value === saved)) {
        select.value = String(saved);
    }
}
