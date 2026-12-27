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

/** Keeps the keyboard focus on the button of a stop while the route around it is drawn anew. */

/**
 * What a button of a stop is about.
 *
 * @typedef {{ routeEdit?: string, routeRate?: string, stop?: string, terminal?: string,
 *     commodity?: string, side?: string }} About
 */

/**
 * Reads what a button is about.
 *
 * @param {Element} button the button
 * @returns {About} the parts of its data that name it
 */
function aboutOf(button) {
    const { routeEdit, routeRate, stop, terminal, commodity, side } = /** @type {HTMLElement} */ (
        button
    ).dataset;
    return { routeEdit, routeRate, stop, terminal, commodity, side };
}

/**
 * Names what a button is about wherever its stop stands.
 *
 * @param {About} about the parts of its data that name it
 * @returns {string} the same text for the same button of any stop
 */
const apartFromStop = (about) => JSON.stringify({ ...about, stop: undefined });

/**
 * Finds the button that stands for a former one. A moved stop is found by its terminal, the nearest
 * one where the route visits that terminal twice; every other button only at its own stop.
 *
 * @param {Element} root where the route is drawn
 * @param {About} about what the former button was about
 * @returns {HTMLButtonElement | null} the button, or null when it is gone
 */
function successorOf(root, about) {
    const attribute = about.routeRate === undefined ? 'data-route-edit' : 'data-route-rate';
    const same = [
        .../** @type {NodeListOf<HTMLButtonElement>} */ (root.querySelectorAll(`[${attribute}]`)),
    ].filter((button) => apartFromStop(aboutOf(button)) === apartFromStop(about));
    const distance = (/** @type {HTMLButtonElement} */ { dataset }) =>
        Math.abs(Number(dataset.stop ?? 0) - Number(about.stop ?? 0));
    const [nearest] = same.toSorted((one, other) => distance(one) - distance(other));
    if (!nearest) return null;
    return about.terminal || distance(nearest) === 0 ? nearest : null;
}

/**
 * The focus of a button that is locked for now: what the button is about, and what has the focus
 * meanwhile.
 *
 * @type {WeakMap<Element, { about: About, at: Element }>}
 */
const parked = new WeakMap();

/**
 * Draws a route and gives the focus back to the button of a stop that had it. While that button is
 * locked, the fallback has the focus and gives it back once the button can be pressed again.
 *
 * @param {Element} root where the route is drawn
 * @param {() => void} draw draws it
 * @param {string} fallback the selector of what takes the focus of a button that is gone or locked
 */
export function keepFocus(root, draw, fallback) {
    const { activeElement } = document;
    const held = activeElement && root.contains(activeElement) ? activeElement : null;
    const waiting = parked.get(root);
    parked.delete(root);
    const about = held && (waiting?.at === held ? waiting.about : aboutOf(held));
    draw();
    if (!held || !about) return;
    if (!about.routeEdit && !about.routeRate) {
        if (!root.contains(held)) focusOn(root, fallback);
        return;
    }
    const kept =
        document.activeElement === held &&
        JSON.stringify(aboutOf(held)) === JSON.stringify(about) &&
        !(/** @type {HTMLButtonElement} */ (held).disabled);
    if (kept) return;
    const next = successorOf(root, about);
    if (next && !next.disabled) {
        next.focus();
        return;
    }
    const at = focusOn(root, fallback);
    if (next && at) parked.set(root, { about, at });
}

/**
 * Moves the focus.
 *
 * @param {Element} root where the route is drawn
 * @param {string} selector finds what takes the focus
 * @returns {Element | null} what took it
 */
function focusOn(root, selector) {
    const target = /** @type {HTMLElement | null} */ (root.querySelector(selector));
    target?.focus();
    return target;
}
