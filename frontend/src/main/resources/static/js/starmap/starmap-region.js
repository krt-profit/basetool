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
 * redraw never puts it on a button that does something else than the one it was on, and it waits for a
 * press on the part, so the pressed control hears its click (REQ-FE-038).
 */

import { krtHtml } from '/js/kernel/krt-html.js';
import { awaitsInput, pressSettled } from '/js/kernel/krt-press.js';
import { applyTones } from '/js/starmap/starmap-tones.js';

/** @type {WeakMap<Element, string>} */
const shownMarkup = new WeakMap();

/**
 * The newest redraw of each region that waits for a press on it.
 *
 * @type {WeakMap<Element, () => void>}
 */
const waitingRedraws = new WeakMap();

/**
 * What goes with a change of a region.
 *
 * @typedef {object} RegionChange
 * @property {() => HTMLElement | null} [nameHeir] names, after the change, the element that takes the
 *     focus of an entry that is gone, or null for none
 * @property {() => void} [onShown] runs each time the region shows the markup, also when it stayed the
 *     same; what reads the region or acts on what it shows belongs here
 */

/**
 * The entry that held the focus before a change.
 *
 * @typedef {object} HeldEntry
 * @property {DOMStringMap} data its data attributes
 * @property {string | null} href where it leads, null for no link
 * @property {boolean} waited whether it is a button that waited for what it asked for
 * @property {number} place its place among the entries of the region that count as the same
 */

/** What can hold the focus in a region. */
const ENTRIES = 'button, input, a[href], [tabindex]';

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
 * Finds the entries of a region that count as the same as one: those whose data values are all on it, so
 * the way back out of an entry leads to it; a link without data is the same as one to the same address.
 *
 * @param {HTMLElement} region the region
 * @param {Pick<HeldEntry, 'data' | 'href'>} entry the entry
 * @returns {HTMLElement[]} the entries in their order
 */
function sameEntries(region, { data, href }) {
    const entries = /** @type {HTMLElement[]} */ ([...region.querySelectorAll(ENTRIES)]);
    return entries.filter((entry) => {
        const own = Object.entries(entry.dataset);
        return own.length > 0
            ? own.every(([key, value]) => data[key] === value)
            : href !== null && entry.getAttribute('href') === href;
    });
}

/**
 * Finds what takes the focus of an entry a region replaced. Of several same entries it is the one in the
 * same place among them, or the last one when fewer are left. A button that waited for more rows hands
 * the focus to the first of them, which carries `data-first-new` with the button's `data-more`. The
 * region itself takes the focus of an entry that is gone, as Enter does nothing there.
 *
 * @param {HTMLElement} region the region after the change
 * @param {HeldEntry} held the replaced entry
 * @param {(() => HTMLElement | null) | undefined} nameHeir names the element that takes the focus of an
 *     entry that is gone
 * @returns {HTMLElement | null} the same entry, else the named one, else the current one, else the
 *     region, or null for an empty one
 */
function heirOf(region, held, nameHeir) {
    const { data, waited, place } = held;
    const entries = /** @type {HTMLElement[]} */ ([...region.querySelectorAll(ENTRIES)]);
    const same = sameEntries(region, held);
    const isNew = (/** @type {HTMLElement} */ { dataset }) =>
        data.more !== undefined && dataset.firstNew === data.more;
    return (
        (waited && entries.find(isNew)) ||
        (same[place] ?? same.at(-1)) ||
        nameHeir?.() ||
        entries.find((entry) => entry.hasAttribute('aria-current')) ||
        (region.hasChildNodes() ? focusable(region) : null)
    );
}

/**
 * Tells what a region needs to know of its entry with the focus before it is replaced.
 *
 * @param {HTMLElement} region the region
 * @returns {HeldEntry | null} the entry, or null when no entry of the region has the focus
 */
function heldEntry(region) {
    const active = /** @type {HTMLElement | null} */ (document.activeElement);
    if (!active || active === region || !region.contains(active)) return null;
    const entry = { data: { ...active.dataset }, href: active.getAttribute('href') };
    return {
        ...entry,
        waited: active.getAttribute('aria-disabled') === 'true',
        place: sameEntries(region, entry).indexOf(active),
    };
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
 * Writes the markup of a region unless it is there.
 *
 * @param {HTMLElement} region the region
 * @param {KrtHtml} markup the markup
 * @param {RegionChange['nameHeir']} nameHeir names the element that takes the focus of an entry that is
 *     gone
 */
function writeRegion(region, markup, nameHeir) {
    const text = String(markup);
    if (shownMarkup.get(region) === text) {
        restoreFields(region);
        return;
    }
    const held = heldEntry(region);
    shownMarkup.set(region, text);
    krtHtml.set(region, markup);
    applyTones(region);
    if (held) heirOf(region, held, nameHeir)?.focus({ preventScroll: true });
}

/**
 * Shows markup in a region, at once or after a press on it. Of several redraws that wait only the newest
 * is drawn. The options, switches and radios of the region show what the markup says afterwards, also when
 * it stays the same.
 *
 * @param {HTMLElement} region the region
 * @param {KrtHtml} markup the markup
 * @param {RegionChange} [change] what goes with the change
 */
export function updateRegion(region, markup, { nameHeir, onShown } = {}) {
    const redraw = () => {
        waitingRedraws.delete(region);
        writeRegion(region, markup, nameHeir);
        onShown?.();
    };
    if (!awaitsInput(region)) {
        redraw();
        return;
    }
    const isWaiting = waitingRedraws.has(region);
    waitingRedraws.set(region, redraw);
    if (!isWaiting) void pressSettled(region).then(() => waitingRedraws.get(region)?.());
}
