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
 * Writes the parts of the starmap page that follow its state. A part is written only when it
 * changed, so a screen reader hears a note once, and the keyboard focus stays on the same entry.
 */

import { krtHtml } from '/js/kernel/krt-html.js';

/** @type {WeakMap<Element, string>} */
const shownMarkup = new WeakMap();

/**
 * Finds the entry of a region that takes the focus of an entry it replaced.
 *
 * @param {HTMLElement} region the region after the change
 * @param {DOMStringMap} held the data attributes of the replaced entry
 * @returns {HTMLElement | undefined} the same entry, else the current one, else the first
 */
function heirOf(region, held) {
    const entries = /** @type {HTMLElement[]} */ ([
        ...region.querySelectorAll('button, a[href], [tabindex]'),
    ]);
    const same = (/** @type {HTMLElement} */ entry) =>
        Object.entries(held).some(([key, value]) => entry.dataset[key] === value);
    return (
        entries.find(same) ||
        entries.find((entry) => entry.hasAttribute('aria-current')) ||
        entries[0]
    );
}

/**
 * Shows markup in a region.
 *
 * @param {HTMLElement} region the region
 * @param {KrtHtml} markup the markup
 * @returns {boolean} whether the region changed
 */
export function updateRegion(region, markup) {
    const text = String(markup);
    if (shownMarkup.get(region) === text) return false;
    const active = /** @type {HTMLElement | null} */ (document.activeElement);
    const held = active && region.contains(active) ? { ...active.dataset } : null;
    shownMarkup.set(region, text);
    krtHtml.set(region, markup);
    if (held) heirOf(region, held)?.focus({ preventScroll: true });
    return true;
}
