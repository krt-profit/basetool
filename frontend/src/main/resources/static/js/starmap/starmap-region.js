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
 * changed, so a screen reader hears a note once, and the keyboard focus stays on the same entry. A
 * redraw never puts it on a button that does something else than the one it was on.
 */

import { krtHtml } from '/js/kernel/krt-html.js';

/** @type {WeakMap<Element, string>} */
const shownMarkup = new WeakMap();

/**
 * The entry that held the focus before a change.
 *
 * @typedef {object} HeldEntry
 * @property {DOMStringMap} data its data attributes
 * @property {string | null} href where it leads, null for no link
 * @property {boolean} waited whether it is a button that waited for what it asked for
 */

/**
 * Lets a region take the focus without being a stop of the Tab key.
 *
 * @param {HTMLElement} region the region
 * @returns {HTMLElement} the region
 */
function focusable(region) {
    if (!region.hasAttribute('tabindex')) region.setAttribute('tabindex', '-1');
    return region;
}

/**
 * Finds what takes the focus of an entry a region replaced. The same entry is the one whose data values
 * were all on the replaced one, so the way back out of an entry leads to it; a link without data is the
 * same as one to the same address. A button that waited for
 * more rows hands the focus to the first of them, which carries `data-first-new` with the button's
 * `data-more`. The region itself takes the focus of an entry that is gone, as Enter does nothing there.
 *
 * @param {HTMLElement} region the region after the change
 * @param {HeldEntry} held the replaced entry
 * @param {(() => HTMLElement | null) | undefined} nameHeir names the element that takes the focus of an
 *     entry that is gone
 * @returns {HTMLElement | null} the same entry, else the named one, else the current one, else the
 *     region, or null for an empty one
 */
function heirOf(region, { data, href, waited }, nameHeir) {
    const entries = /** @type {HTMLElement[]} */ ([
        ...region.querySelectorAll('button, input, a[href], [tabindex]'),
    ]);
    const isSame = (/** @type {HTMLElement} */ entry) => {
        const own = Object.entries(entry.dataset);
        return own.length > 0
            ? own.every(([key, value]) => data[key] === value)
            : href !== null && entry.getAttribute('href') === href;
    };
    const isNew = (/** @type {HTMLElement} */ { dataset }) =>
        data.more !== undefined && dataset.firstNew === data.more;
    return (
        (waited && entries.find(isNew)) ||
        entries.find(isSame) ||
        nameHeir?.() ||
        entries.find((entry) => entry.hasAttribute('aria-current')) ||
        (region.hasChildNodes() ? focusable(region) : null)
    );
}

/**
 * Puts the fields of a region back to what its markup says. A choice of the member changes a field
 * but not the markup, so equal markup alone does not tell what the field shows.
 *
 * @param {HTMLElement} region the region
 */
function restoreFields(region) {
    for (const field of region.querySelectorAll(
        'option, input[type="checkbox"], input[type="radio"]',
    )) {
        if ('defaultSelected' in field) {
            const option = /** @type {HTMLOptionElement} */ (field);
            option.selected = option.defaultSelected;
        } else {
            const box = /** @type {HTMLInputElement} */ (field);
            box.checked = box.defaultChecked;
        }
    }
}

/**
 * Shows markup in a region. Its options, switches and radios show what the markup says afterwards,
 * also when it stays the same.
 *
 * @param {HTMLElement} region the region
 * @param {KrtHtml} markup the markup
 * @param {() => HTMLElement | null} [nameHeir] names, after the change, the element that takes the focus
 *     of an entry that is gone, or null for none
 * @returns {boolean} whether the region changed
 */
export function updateRegion(region, markup, nameHeir) {
    const text = String(markup);
    if (shownMarkup.get(region) === text) {
        restoreFields(region);
        return false;
    }
    const active = /** @type {HTMLElement | null} */ (document.activeElement);
    const held =
        active && active !== region && region.contains(active)
            ? {
                  data: { ...active.dataset },
                  href: active.getAttribute('href'),
                  waited: active.getAttribute('aria-disabled') === 'true',
              }
            : null;
    shownMarkup.set(region, text);
    krtHtml.set(region, markup);
    if (held) heirOf(region, held, nameHeir)?.focus({ preventScroll: true });
    return true;
}
