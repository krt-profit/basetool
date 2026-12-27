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
 * A small document for the node tests of form controls: elements with children, bubbling events and
 * a focus, enough to run the shipped combobox.
 */

/** An element of the document. */
export class FormElement {
    /**
     * @param {string} tag its tag
     * @param {object} [props] its properties
     */
    constructor(tag, props = {}) {
        this.tagName = tag.toUpperCase();
        this.id = '';
        this.name = '';
        this.value = '';
        this.hidden = false;
        this.dataset = {};
        this.style = {};
        this.attributes = new Map();
        this.listeners = new Map();
        this.children = [];
        this.parentNode = null;
        this.offsetTop = 0;
        this.offsetHeight = 0;
        this.scrollTop = 0;
        this.scrollHeight = 0;
        this.clientHeight = 0;
        const classes = new Set();
        this.classList = {
            add: (name) => classes.add(name),
            remove: (name) => classes.delete(name),
            toggle: (name, on) => (on ? classes.add(name) : classes.delete(name)),
            contains: (name) => classes.has(name),
        };
        Object.assign(this, props);
    }

    get textContent() {
        return this.text ?? this.children.map((child) => child.textContent).join('');
    }

    set textContent(text) {
        this.children = [];
        this.text = text === '' ? undefined : text;
    }

    appendChild(child) {
        child.parentNode = this;
        this.children.push(child);
        return child;
    }

    replaceChild(next, old) {
        next.parentNode = this;
        this.children[this.children.indexOf(old)] = next;
    }

    setAttribute(name, value) {
        this.attributes.set(name, String(value));
    }

    getAttribute(name) {
        return this.attributes.get(name) ?? null;
    }

    removeAttribute(name) {
        this.attributes.delete(name);
    }

    addEventListener(type, listen) {
        this.listeners.set(type, [...(this.listeners.get(type) ?? []), listen]);
    }

    /**
     * Runs the listeners of an event here and, when it bubbles, above.
     *
     * @param {Event} event the event
     */
    dispatchEvent(event) {
        for (let at = this; at; at = event.bubbles ? at.parentNode : null) {
            (at.listeners.get(event.type) ?? []).forEach((listen) => listen(event));
        }
    }

    querySelector() {
        return null;
    }

    querySelectorAll() {
        return [];
    }

    closest() {
        return null;
    }

    getBoundingClientRect() {
        return { top: 0, bottom: 0, left: 0, right: 0, width: 0, height: 0 };
    }

    setCustomValidity(text) {
        this.validity = text;
    }

    select() {}
}

/**
 * Builds a document with one form.
 *
 * @returns {{ document: object, window: object, form: FormElement, elapse: () => void,
 *     getComputedStyle: () => object }} the globals,
 *     the form and what runs every timer that waits
 */
export function formPage() {
    const form = new FormElement('form');
    const timers = new Map();
    let started = 0;
    const find = (at, id) =>
        at.id === id ? at : at.children.reduce((found, one) => found ?? find(one, id), null);
    const document = new FormElement('document', {
        readyState: 'complete',
        activeElement: null,
        documentElement: { lang: 'de' },
        getElementById: (id) => find(form, id),
        createElement: (tag) => new FormElement(tag),
        createTextNode: (textContent) => new FormElement('text', { text: textContent }),
    });
    const window = new FormElement('window', {
        innerHeight: 800,
        krtI18nText: (value) => value,
        removeEventListener() {},
        setTimeout: (run) => {
            timers.set(++started, run);
            return started;
        },
        clearTimeout: (id) => timers.delete(id),
    });
    return {
        document,
        window,
        getComputedStyle: () => ({}),
        form,
        elapse: () => {
            for (const [id, run] of [...timers]) if (timers.delete(id)) run();
        },
    };
}

/**
 * Adds a select with a first option for none.
 *
 * @param {FormElement} form where it stands
 * @param {string} id its id
 * @param {string} none what the option for none says
 * @returns {FormElement} the select
 */
export function addSelect(form, id, none) {
    const empty = new FormElement('option', { text: none });
    return form.appendChild(new FormElement('select', { id, options: [empty], required: false }));
}

/**
 * Drives the combobox that replaced a select, as a member does.
 *
 * @param {FormElement} form the form
 * @param {string} id the id of the select
 * @param {() => void} elapse runs the timers that wait
 * @returns {object} what a member sees and does
 */
export function comboboxOf(form, id, elapse) {
    const [hidden, input, listbox] = form.children.find(
        ({ children }) => children[0]?.id === id,
    ).children;
    const fire = (type, extra = {}) => {
        const event = Object.assign(new Event(type, { bubbles: true, cancelable: true }), extra);
        input.dispatchEvent(event);
        return event;
    };
    const settle = async () => {
        elapse();
        await new Promise((resolve) => setImmediate(resolve));
    };
    return {
        hidden,
        input,
        rows: () => listbox.children.map((row) => row.textContent),
        isOpen: () => !listbox.hidden,
        type: async (text) => {
            input.value = text;
            fire('input');
            await settle();
        },
        press: (key) => fire('keydown', { key }),
        open: async () => {
            if (!listbox.hidden) fire('click');
            fire('click');
            await settle();
        },
        choose: (text) =>
            listbox.children
                .find((row) => row.textContent === text)
                .dispatchEvent(new Event('click', { bubbles: true })),
        settle,
    };
}
