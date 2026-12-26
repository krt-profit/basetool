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

/** Puts the fetched lines about loadouts into the rows and units of a page. */

import { krtFetch } from '/js/kernel/krt-fetch.js';

/**
 * Fills one place. A control of the place that had the focus gives it to its successor.
 *
 * @param {HTMLElement} place the place
 * @param {Node[]} nodes the new content
 */
function fill(place, nodes) {
    const active = document.activeElement;
    const focused = active instanceof HTMLElement && place.contains(active) ? active : null;
    place.replaceChildren(...nodes);
    if (!focused) return;
    const successor = focused.id
        ? `#${CSS.escape(focused.id)}`
        : `[data-url="${CSS.escape(focused.dataset.url || '')}"]`;
    const next = place.querySelector(successor);
    if (next instanceof HTMLElement) next.focus({ preventScroll: true });
}

/**
 * Puts each fetched line into the place of its name.
 *
 * @param {ParentNode} group the rows or units with the places
 * @param {string} html the fetched lines
 * @returns {Set<string>} the names of the lines the answer held
 */
export function placeLoadoutLines(group, html) {
    /** @type {Set<string>} */
    const names = new Set();
    krtFetch
        .parseTrustedDocument(html)
        .querySelectorAll('[data-loadout-line]')
        .forEach((line) => {
            const name = line.getAttribute('data-loadout-line') || '';
            names.add(name);
            const place = /** @type {HTMLElement | null} */ (
                group.querySelector(`[data-loadout-place="${CSS.escape(name)}"]`)
            );
            if (place) fill(place, [...line.childNodes]);
        });
    return names;
}
