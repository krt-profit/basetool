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
 * A value that was held back from a field.
 *
 * @typedef {object} HeldValue
 * @property {Element} last what the field counts as drawn from
 * @property {string | null} value the value of the markup, null for none
 * @property {string} typed what the member had typed by then
 */

/**
 * The values that were held back from the fields a member types in.
 *
 * @type {WeakMap<Element, HeldValue>}
 */
const held = new WeakMap();

/** Marks what a field counts as drawn from while its value is held back, so no markup equals it. */
const HELD = 'data-value-held';

/**
 * Reads the id of a node.
 *
 * @param {Node} node the node
 * @returns {string} its id, empty for a text and for an element without one
 */
const idOf = (node) => /** @type {Element} */ (node).id ?? '';

/**
 * Finds the earlier node each new one is a further state of: the one with its id, and without an id the
 * one at its place among those without.
 *
 * @param {Node[]} before the nodes of the last markup
 * @param {Node[]} wanted the nodes of the new markup
 * @returns {number[]} the position of the earlier node for each new one, -1 for one that is new
 */
function predecessors(before, wanted) {
    /** @type {Map<string, number>} */
    const named = new Map();
    /** @type {number[]} */
    const nameless = [];
    before.forEach((node, index) => {
        if (idOf(node)) named.set(idOf(node), index);
        else nameless.push(index);
    });
    return wanted.map((node) => {
        const id = idOf(node);
        const index = (id ? named.get(id) : nameless.shift()) ?? -1;
        named.delete(id);
        return before[index]?.nodeName === node.nodeName ? index : -1;
    });
}

/**
 * Whether a member is typing in an element.
 *
 * @param {Element} live the shown element
 * @param {Element} last the element it was drawn from
 * @returns {boolean} true for an input with the focus whose value is not the drawn one
 */
const isTypedIn = (live, last) =>
    live.nodeName === 'INPUT' &&
    live === document.activeElement &&
    /** @type {HTMLInputElement} */ (live).value !== (last.getAttribute('value') ?? '');

/**
 * Shows the value the markup states in a field the member does not type in.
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
    if (live.nodeName === 'INPUT') {
        /** @type {HTMLInputElement} */ (live).value = next.getAttribute('value') ?? '';
    }
}

/**
 * Writes the `value` attribute of an element.
 *
 * @param {Element} element the element
 * @param {string | null} value the value, null for none
 */
function writeValue(element, value) {
    if (value === null) element.removeAttribute('value');
    else element.setAttribute('value', value);
}

/**
 * Gives a field the value that was held back from it, once the member leaves it. What they typed since
 * stays.
 *
 * @param {Event} event the blur event of the field
 */
function catchUp(event) {
    const field = /** @type {HTMLInputElement} */ (event.target);
    const due = held.get(field);
    if (!due) return;
    held.delete(field);
    const { last, value, typed } = due;
    const untouched = field.value === typed;
    writeValue(field, value);
    writeValue(last, value);
    last.removeAttribute(HELD);
    if (untouched) field.value = value ?? '';
}

/**
 * Holds the value of the markup back from a field the member types in, since scripts that format a field
 * follow its attribute. The markup then counts as drawn with the value the field has.
 *
 * @param {Element} live the shown field
 * @param {Element} last the element it was drawn from
 * @param {Element} next the element of the new markup
 */
function holdBack(live, last, next) {
    const value = next.getAttribute('value');
    const shown = last.getAttribute('value');
    if (value === shown) {
        held.delete(live);
        return;
    }
    writeValue(next, shown);
    next.setAttribute(HELD, '');
    const { value: typed } = /** @type {HTMLInputElement} */ (live);
    held.set(live, { last: next, value, typed });
    live.addEventListener('blur', catchUp, { once: true });
}

/**
 * Changes an element into the one of the new markup.
 *
 * @param {Element} live the shown element
 * @param {Element} last the element it was drawn from
 * @param {Element} next the element of the new markup
 * @param {boolean} fresh whether a field the member types in changes as well
 */
function patchElement(live, last, next, fresh) {
    const typedIn = !fresh && isTypedIn(live, last);
    if (typedIn) holdBack(live, last, next);
    else held.delete(live);
    for (const name of last.getAttributeNames()) {
        if (!next.hasAttribute(name)) live.removeAttribute(name);
    }
    for (const name of next.getAttributeNames()) {
        if (name === HELD) continue;
        const value = /** @type {string} */ (next.getAttribute(name));
        if (last.getAttribute(name) !== value) live.setAttribute(name, value);
    }
    patchChildren(live, last, next, fresh);
    if (!typedIn) patchValue(live, next);
}

/**
 * Brings the children of an element into an order. The one with the focus stays in the document, as moving
 * it would drop the focus.
 *
 * @param {Element} parent the element
 * @param {ChildNode[]} nodes its children, some of which may be new
 */
function arrange(parent, nodes) {
    if (nodes.length === 0) return;
    const held = nodes.findIndex((node) => node.contains(document.activeElement));
    if (held < 0 && nodes[0] !== parent.firstChild) parent.prepend(nodes[0]);
    const fixed = Math.max(held, 0);
    for (let at = fixed - 1; at >= 0; at -= 1) {
        if (nodes[at].nextSibling !== nodes[at + 1]) nodes[at + 1].before(nodes[at]);
    }
    for (let at = fixed + 1; at < nodes.length; at += 1) {
        if (nodes[at - 1].nextSibling !== nodes[at]) nodes[at - 1].after(nodes[at]);
    }
}

/**
 * Changes a node into the one of the new markup.
 *
 * @param {Node} live the shown node
 * @param {Node} last the node it was drawn from
 * @param {Node} next the node of the new markup
 * @param {boolean} fresh whether a field the member types in changes as well
 */
function patchNode(live, last, next, fresh) {
    if (last.isEqualNode(next)) return;
    if (next.nodeType === Node.ELEMENT_NODE) {
        patchElement(
            /** @type {Element} */ (live),
            /** @type {Element} */ (last),
            /** @type {Element} */ (next),
            fresh,
        );
    } else /** @type {CharacterData} */ (live).data = next.textContent ?? '';
}

/**
 * Changes the content of an element into the one of the new markup.
 *
 * @param {Element} live the shown element
 * @param {Element} last the element it was drawn from
 * @param {Element} next the element of the new markup
 * @param {boolean} fresh whether a field the member types in changes as well
 */
function patchChildren(live, last, next, fresh) {
    const shown = [...live.childNodes];
    const before = [...last.childNodes];
    const wanted = [...next.childNodes];
    if (shown.length !== before.length) {
        live.replaceChildren(...wanted.map((node) => node.cloneNode(true)));
        return;
    }
    const earlier = predecessors(before, wanted);
    const nodes = wanted.map((node, index) =>
        earlier[index] < 0
            ? /** @type {ChildNode} */ (node.cloneNode(true))
            : shown[earlier[index]],
    );
    const staying = new Set(nodes);
    for (const node of shown) if (!staying.has(node)) node.remove();
    arrange(live, nodes);
    earlier.forEach((from, index) => {
        if (from >= 0) patchNode(shown[from], before[from], wanted[index], fresh);
    });
}

/**
 * Draws markup into an element. The first drawing replaces what the element holds. A field the member
 * types in takes its new value once they leave it, or at once in a fresh drawing. What they typed over an
 * unchanged value stays.
 *
 * @param {Element} element the element
 * @param {KrtHtml} markup its new content
 * @param {{ fresh?: boolean }} [how] whether the drawing is a fresh one
 */
export function patchHtml(element, markup, { fresh = false } = {}) {
    const next = /** @type {Element} */ (element.cloneNode(false));
    krtHtml.set(next, markup);
    const last = drawn.get(element);
    if (last) patchChildren(element, last, next, fresh);
    else element.replaceChildren(...[...next.childNodes].map((node) => node.cloneNode(true)));
    drawn.set(element, next);
}
