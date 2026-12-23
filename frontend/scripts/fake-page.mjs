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
 * A page of inert elements for the node tests of page scripts: every id a script asks for answers
 * with an element of its own, which keeps attributes and listeners and does nothing else.
 */

/** An element that keeps its attributes, properties and listeners. */
export class FakeElement {
    /** @param {string} [id] the element's id */
    constructor(id = '') {
        this.id = id;
        this.attributes = new Map();
        this.listeners = {};
        this.dataset = {};
        this.value = '';
        this.textContent = '';
        this.hidden = false;
        this.disabled = false;
        this.checked = false;
    }

    getAttribute(name) {
        return this.attributes.has(name) ? this.attributes.get(name) : null;
    }

    setAttribute(name, value) {
        this.attributes.set(name, String(value));
    }

    removeAttribute(name) {
        this.attributes.delete(name);
    }

    addEventListener(type, fn) {
        (this.listeners[type] ||= []).push(fn);
    }

    /**
     * Runs the listeners of an event.
     *
     * @param {string} type the event's type
     * @param {object} [event] the event's properties
     */
    fire(type, event = {}) {
        const fired = { target: this, submitter: null, preventDefault() {}, ...event };
        (this.listeners[type] || []).forEach((fn) => fn(fired));
    }

    querySelector() {
        return null;
    }

    querySelectorAll() {
        return [];
    }

    contains() {
        return false;
    }
}

/**
 * Builds the globals of a page.
 *
 * @param {{ path: string, search?: string, selectors?: Record<string, string> }} page the address
 *     and the ids of the elements a script finds by selector
 * @returns {{ element: (id: string) => FakeElement, globals: object, document: FakeElement }} the
 *     page's elements by id and the globals to run a script with
 */
export function fakePage({ path, search = '', selectors = {} }) {
    const elements = new Map();
    const element = (id) => {
        if (!elements.has(id)) elements.set(id, new FakeElement(id));
        return elements.get(id);
    };
    const document = new FakeElement();
    document.readyState = 'complete';
    document.body = new FakeElement();
    document.getElementById = element;
    document.querySelector = (selector) =>
        selector in selectors ? element(selectors[selector]) : null;
    const window = new FakeElement();
    window.location = { pathname: path, search };
    return {
        element,
        document,
        globals: { document, window, URLSearchParams, console, setTimeout() {}, clearTimeout() {} },
    };
}
