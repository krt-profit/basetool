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
 * Reads the options of a list as comparable text.
 *
 * @param {Iterable<HTMLOptionElement>} options the options
 * @returns {string} the values and labels in order
 */
function signature(options) {
    return JSON.stringify(
        Array.from(options, (option) => [option.value, (option.textContent || '').trim()]),
    );
}

/**
 * Takes over the places the swapped list offers. The control keeps its own choice while that is
 * offered, so a change made during the load survives; otherwise it takes the list's.
 *
 * @param {HTMLSelectElement} select the location filter's control
 * @param {HTMLElement} results the swapped list container
 */
function syncOffer(select, results) {
    const offer = /** @type {HTMLTemplateElement | null} */ (
        results.querySelector('template[data-location-offer]')
    );
    if (!offer) return;
    const offered = /** @type {HTMLOptionElement[]} */ (
        Array.from(offer.content.querySelectorAll('option'))
    );
    if (signature(offered) === signature(select.options)) return;
    const kept =
        offered.find((option) => option.value === select.value) ||
        offered.find((option) => option.hasAttribute('selected'));
    select.replaceChildren(...offered.map((option) => option.cloneNode(true)));
    select.value = kept ? kept.value : '';
}

/**
 * Keeps the places of a list's location filter in step with the list: every swap of the list brings
 * the current offer along (REQ-HANGAR-045, REQ-INV-076, REQ-REFINERY-031).
 *
 * @param {HTMLElement | null} form the filter form that holds the control
 * @param {HTMLElement | null} results the list container
 */
export function bindLocationFilter(form, results) {
    const select = /** @type {HTMLSelectElement | null} */ (
        form ? form.querySelector('select[data-location-filter]') : null
    );
    if (!select || !results) return;
    document.addEventListener('krt:swapped', (event) => {
        const detail = /** @type {CustomEvent} */ (event).detail;
        if (detail && detail.container === results) syncOffer(select, results);
    });
}
