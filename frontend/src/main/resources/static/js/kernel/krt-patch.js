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
 * Draws markup over an earlier drawing and touches only what differs between the two, so the focus,
 * a typed text, an opened `details` and what another script added to an element stay.
 */

import { krtHtml } from '/js/kernel/krt-html.js';

/**
 * What each element was last drawn with.
 *
 * @type {WeakMap<Element, Element>}
 */
const drawn = new WeakMap();

/**
 * Whether one node can become another by changing it.
 *
 * @param {Node} one a node
 * @param {Node} other another one
 * @returns {boolean} true for two texts and for two elements of the same tag and id
 */
function alike(one, other) {
    return (
        one.nodeName === other.nodeName &&
        /** @type {Element} */ (one).id === /** @type {Element} */ (other).id
    );
}

/**
 * Shows the value the markup states in a field, unless the member types in it.
 *
 * @param {Element} live the shown element
 * @param {Element} next the element of the new markup
 */
function patchValue(live, next) {
    if (live.nodeName === 'SELECT') {
        /** @type {HTMLSelectElement} */ (live).value = /** @type {HTMLSelectElement} */ (
            next
        ).value;
    }
    if (live.nodeName === 'INPUT' && live !== document.activeElement) {
        /** @type {HTMLInputElement} */ (live).value = next.getAttribute('value') ?? '';
    }
}

/**
 * Changes an element into the one of the new markup.
 *
 * @param {Element} live the shown element
 * @param {Element} last the element it was drawn from
 * @param {Element} next the element of the new markup
 */
function patchElement(live, last, next) {
    for (const name of last.getAttributeNames()) {
        if (!next.hasAttribute(name)) live.removeAttribute(name);
    }
    for (const name of next.getAttributeNames()) {
        const value = /** @type {string} */ (next.getAttribute(name));
        if (last.getAttribute(name) !== value) live.setAttribute(name, value);
    }
    patchChildren(live, last, next);
    patchValue(live, next);
}

/**
 * Changes the content of an element into the one of the new markup.
 *
 * @param {Element} live the shown element
 * @param {Element} last the element it was drawn from
 * @param {Element} next the element of the new markup
 */
function patchChildren(live, last, next) {
    const shown = [...live.childNodes];
    const before = [...last.childNodes];
    const wanted = [...next.childNodes];
    if (shown.length !== before.length) {
        live.replaceChildren(...wanted.map((node) => node.cloneNode(true)));
        return;
    }
    wanted.forEach((node, index) => {
        if (index >= before.length) live.append(node.cloneNode(true));
        else if (!alike(before[index], node)) {
            /** @type {ChildNode} */ (shown[index]).replaceWith(node.cloneNode(true));
        } else if (before[index].isEqualNode(node)) return;
        else if (node.nodeType === Node.ELEMENT_NODE) {
            patchElement(
                /** @type {Element} */ (shown[index]),
                /** @type {Element} */ (before[index]),
                /** @type {Element} */ (node),
            );
        } else /** @type {CharacterData} */ (shown[index]).data = node.textContent ?? '';
    });
    for (const node of shown.slice(wanted.length)) /** @type {ChildNode} */ (node).remove();
}

/**
 * Draws markup into an element. The first drawing replaces what the element holds.
 *
 * @param {Element} element the element
 * @param {KrtHtml} markup its new content
 */
export function patchHtml(element, markup) {
    const next = /** @type {Element} */ (element.cloneNode(false));
    krtHtml.set(next, markup);
    const last = drawn.get(element);
    if (last) patchChildren(element, last, next);
    else element.replaceChildren(...[...next.childNodes].map((node) => node.cloneNode(true)));
    drawn.set(element, next);
}
