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
 * A page for node tests of scripts whose faults lie in how a browser treats a member's hands: focus
 * and caret, the events of a focused field that leaves the document, a press whose element is
 * replaced before it ends, modal dialogs, and the microtasks that run between two listeners of one
 * event. Time is simulated, so a test decides what happens before an answer arrives.
 */

import vm from 'node:vm';

const VOID = new Set(['input', 'meta', 'br', 'link', 'use', 'img', 'hr']);
const ENTITIES = { amp: '&', lt: '<', gt: '>', quot: '"', '#39': "'", '#x2F': '/' };

/** Lets every promise that is settled run on, as a browser does when its call stack is empty. */
const settle = () => new Promise((resolve) => setImmediate(resolve));

/**
 * Decodes the entities the pages under test use.
 *
 * @param {string} text the markup text
 * @returns {string} the text
 */
function decode(text) {
    return text.replace(/&([^;]+);/g, (whole, name) => ENTITIES[name] ?? whole);
}

/** The simulated time and its timers. */
class Clock {
    now = 0;
    #timers = new Map();
    #next = 1;
    #render;

    /**
     * @param {() => void} render does what the browser does between two tasks when it renders the page
     */
    constructor(render) {
        this.#render = render;
    }

    set(run, delay = 0) {
        const id = this.#next++;
        this.#timers.set(id, { at: this.now + Math.max(0, delay), id, run });
        return id;
    }

    clear(id) {
        this.#timers.delete(id);
    }

    /** Lets time pass; every timer runs with the promises before it settled. */
    async pass(ms) {
        const until = this.now + ms;
        for (;;) {
            await settle();
            this.#render();
            const due = [...this.#timers.values()]
                .filter((timer) => timer.at <= until)
                .sort((a, b) => a.at - b.at || a.id - b.id)[0];
            if (!due) break;
            this.#timers.delete(due.id);
            this.now = Math.max(this.now, due.at);
            due.run();
        }
        this.now = until;
    }
}

/**
 * Splits a selector list or a compound selector at a character outside brackets.
 *
 * @param {string} text the selector
 * @param {RegExp} at the separator, matched against one character
 * @returns {string[]} the parts
 */
function splitOutside(text, at) {
    const parts = [''];
    let depth = 0;
    let quoted = false;
    for (const char of text) {
        if (char === '"') quoted = !quoted;
        if (!quoted && '(['.includes(char)) depth += 1;
        if (!quoted && ')]'.includes(char)) depth -= 1;
        if (!quoted && depth === 0 && at.test(char)) parts.push('');
        else parts[parts.length - 1] += char;
    }
    return parts.map((part) => part.trim()).filter(Boolean);
}

const SIMPLE =
    /^(?:\*|([a-z][a-z0-9]*)|#([\w-]+)|\.([\w-]+)|\[([\w-]+)(?:="([^"]*)")?\]|:(scope|modal|disabled)|:not\(([^)]*)\))/i;

/** Parsed compound selectors, by their text. */
const compounds = new Map();

/**
 * Parses a compound selector such as `a.tab[href]:not(.x)`.
 *
 * @param {string} text the selector
 * @returns {((element: any, scope: any) => boolean)[]} its tests
 */
function parseCompound(text) {
    const known = compounds.get(text);
    if (known) return known;
    const tests = [];
    let rest = text;
    while (rest) {
        const match = SIMPLE.exec(rest);
        if (!match) throw new Error(`selector not modelled: ${text}`);
        const [whole, tag, id, className, attribute, value, pseudo, not] = match;
        rest = rest.slice(whole.length);
        if (tag) tests.push((el) => el.localName === tag.toLowerCase());
        else if (id) tests.push((el) => el.id === id);
        else if (className) tests.push((el) => el.classList.contains(className));
        else if (attribute) {
            tests.push((el) =>
                value === undefined
                    ? el.hasAttribute(attribute)
                    : el.getAttribute(attribute) === value,
            );
        } else if (pseudo === 'scope') tests.push((el, scope) => el === scope);
        else if (pseudo === 'modal') tests.push((el) => el.isModal === true);
        else if (pseudo === 'disabled') tests.push((el) => el.disabled === true);
        else if (not !== undefined) tests.push((el, scope) => !matches(el, not, scope));
    }
    compounds.set(text, tests);
    return tests;
}

/**
 * Tells whether an element matches a selector list.
 *
 * @param {any} element the element
 * @param {string} selector the selectors
 * @param {any} [scope] what `:scope` stands for
 * @returns {boolean} true when one of them matches
 */
function matches(element, selector, scope) {
    return splitOutside(selector, /,/).some((one) => {
        const steps = splitOutside(one.replace(/\s*>\s*/g, ' > '), /\s/);
        const from = (el, index) => {
            if (!el || !(el instanceof Element)) return false;
            if (!parseCompound(steps[index]).every((test) => test(el, scope))) return false;
            if (index === 0) return true;
            if (steps[index - 1] === '>') return from(el.parentNode, index - 2);
            for (let up = el.parentNode; up; up = up.parentNode) {
                if (from(up, index - 1)) return true;
            }
            return false;
        };
        return from(element, steps.length - 1);
    });
}

/** Something that takes listeners. */
class Target {
    listeners = [];

    addEventListener(type, handler, options) {
        const capture = options === true || !!options?.capture;
        this.listeners.push({ type, handler, capture, once: !!options?.once });
    }

    removeEventListener(type, handler) {
        this.listeners = this.listeners.filter((it) => it.type !== type || it.handler !== handler);
    }
}

/** An event with its way through the document. */
class PageEvent {
    defaultPrevented = false;
    stopped = false;

    constructor(type, init = {}) {
        this.type = type;
        Object.assign(this, init);
    }

    preventDefault() {
        this.defaultPrevented = true;
    }

    stopPropagation() {
        this.stopped = true;
    }

    stopImmediatePropagation() {
        this.stopped = true;
        this.stoppedNow = true;
    }
}

/** Runs every step of a delivery at once, as an event that a script dispatches. */
function finish(steps) {
    for (const _step of steps);
}

class Node extends Target {
    parentNode = null;
    childNodes = [];

    constructor(ownerDocument) {
        super();
        this.ownerDocument = ownerDocument;
    }

    get parentElement() {
        return this.parentNode instanceof Element ? this.parentNode : null;
    }

    get isConnected() {
        for (let up = this; up; up = up.parentNode) if (up === this.ownerDocument) return true;
        return false;
    }

    contains(other) {
        for (let up = other; up; up = up.parentNode) if (up === this) return true;
        return false;
    }

    /** Lists the elements below, in document order. */
    *below() {
        for (const child of this.childNodes) {
            if (!(child instanceof Element)) continue;
            yield child;
            yield* child.below();
        }
    }

    querySelectorAll(selector) {
        return [...this.below()].filter((el) => matches(el, selector, this));
    }

    querySelector(selector) {
        for (const el of this.below()) if (matches(el, selector, this)) return el;
        return null;
    }

    get children() {
        return this.childNodes.filter((child) => child instanceof Element);
    }

    get textContent() {
        return this.childNodes.map((child) => child.textContent).join('');
    }

    set textContent(text) {
        this.replaceChildren(...(text === '' ? [] : [String(text)]));
    }

    append(...nodes) {
        nodes.forEach((node) => insert(this, node, this.childNodes.length));
    }

    appendChild(node) {
        this.append(node);
        return node;
    }

    replaceChildren(...nodes) {
        [...this.childNodes].forEach(detach);
        this.append(...nodes);
    }

    replaceWith(...nodes) {
        const parent = this.parentNode;
        let at = parent.childNodes.indexOf(this);
        detach(this);
        nodes.forEach((node) => {
            insert(parent, node, at);
            at += 1;
        });
    }

    remove() {
        detach(this);
    }
}

class Text extends Node {
    constructor(ownerDocument, text) {
        super(ownerDocument);
        this.data = text;
    }

    get textContent() {
        return this.data;
    }

    cloneNode() {
        return new Text(this.ownerDocument, this.data);
    }
}

class DocumentFragment extends Node {
    cloneNode() {
        const copy = new DocumentFragment(this.ownerDocument);
        copy.append(...this.childNodes.map((child) => child.cloneNode(true)));
        return copy;
    }
}

/**
 * Takes a node out of its place. A focused field below it reports its change first, while it still
 * stands in the document, where the browser does so.
 *
 * @param {Node} node the node
 */
function detach(node) {
    if (!node.parentNode) return;
    const { page } = node.ownerDocument;
    const { active } = page;
    if (active && node.contains(active) && node.isConnected) {
        page.active = null;
        if (page.composed) {
            page.composed = null;
            page.failures.push(new Error(`the composition in ${active.id} broke off`));
        }
        if (page.reportsRemoval) finish(page.reportLeft(active));
    }
    if (!node.parentNode) return;
    const siblings = node.parentNode.childNodes;
    siblings.splice(siblings.indexOf(node), 1);
    node.parentNode = null;
}

/**
 * Puts a node, a text or the nodes of a fragment below another one.
 *
 * @param {Node} parent the new parent
 * @param {Node | string} node what to put there
 * @param {number} at the place among the children
 */
function insert(parent, node, at) {
    if (node instanceof DocumentFragment) {
        [...node.childNodes].forEach((child, index) => insert(parent, child, at + index));
        return;
    }
    const child = node instanceof Node ? node : new Text(parent.ownerDocument, String(node));
    detach(child);
    child.parentNode = parent;
    parent.childNodes.splice(at, 0, child);
    if (child instanceof Element) {
        parent.ownerDocument.page.record({
            type: 'childList',
            target: parent,
            addedNodes: [child],
        });
    }
}

const kebab = (name) => `data-${name.replace(/[A-Z]/g, (c) => `-${c.toLowerCase()}`)}`;

class Element extends Node {
    attributes = new Map();
    style = { setProperty() {}, removeProperty() {} };

    constructor(ownerDocument, localName) {
        super(ownerDocument);
        this.localName = localName;
        this.tagName = localName.toUpperCase();
        this.dataset = new Proxy(
            {},
            {
                get: (_all, name) =>
                    typeof name === 'string'
                        ? (this.getAttribute(kebab(name)) ?? undefined)
                        : undefined,
                set: (_all, name, value) => {
                    this.setAttribute(kebab(name), value);
                    return true;
                },
                has: (_all, name) => this.hasAttribute(kebab(name)),
                deleteProperty: (_all, name) => {
                    this.removeAttribute(kebab(name));
                    return true;
                },
            },
        );
        const list = () => (this.getAttribute('class') || '').split(/\s+/).filter(Boolean);
        const write = (names) => this.setAttribute('class', names.join(' '));
        this.classList = {
            contains: (name) => list().includes(name),
            add: (...names) => write([...new Set([...list(), ...names])]),
            remove: (...names) => write(list().filter((name) => !names.includes(name))),
            toggle: (name, on = !list().includes(name)) =>
                on ? this.classList.add(name) : this.classList.remove(name),
        };
    }

    getAttribute(name) {
        return this.attributes.get(name) ?? null;
    }

    hasAttribute(name) {
        return this.attributes.has(name);
    }

    setAttribute(name, value) {
        const oldValue = this.getAttribute(name);
        this.attributes.set(name, String(value));
        this.ownerDocument.page.record({
            type: 'attributes',
            target: this,
            attributeName: name,
            oldValue,
        });
    }

    removeAttribute(name) {
        this.attributes.delete(name);
    }

    toggleAttribute(name, on) {
        if (on) this.setAttribute(name, '');
        else this.removeAttribute(name);
    }

    closest(selector) {
        for (let up = this; up instanceof Element; up = up.parentNode) {
            if (matches(up, selector)) return up;
        }
        return null;
    }

    matches(selector) {
        return matches(this, selector);
    }

    set innerHTML(markup) {
        const place = this instanceof HTMLTemplateElement ? this.content : this;
        [...place.childNodes].forEach(detach);
        parse(this.ownerDocument, String(markup), place);
    }

    cloneNode(deep) {
        const copy = this.ownerDocument.createElement(this.localName);
        this.attributes.forEach((value, name) => copy.attributes.set(name, value));
        if (deep) copy.append(...this.childNodes.map((child) => child.cloneNode(true)));
        return copy;
    }

    getClientRects() {
        return isShown(this) ? [{}] : [];
    }

    getBoundingClientRect() {
        return { left: 0, right: 0, top: 0, bottom: 0, height: 0 };
    }

    scrollIntoView() {}
}

for (const [property, attribute] of [
    ['id', 'id'],
    ['className', 'class'],
    ['title', 'title'],
    ['name', 'name'],
    ['lang', 'lang'],
    ['target', 'target'],
]) {
    Object.defineProperty(Element.prototype, property, {
        get() {
            return this.getAttribute(attribute) || '';
        },
        set(value) {
            this.setAttribute(attribute, value);
        },
    });
}
for (const property of ['hidden', 'disabled', 'open', 'required']) {
    Object.defineProperty(Element.prototype, property, {
        get() {
            return this.hasAttribute(property);
        },
        set(value) {
            this.toggleAttribute(property, value);
        },
    });
}

class HTMLElement extends Element {
    dispatchEvent(event) {
        finish(this.ownerDocument.page.deliver(this, event));
        return !event.defaultPrevented;
    }

    get inert() {
        return this.hasAttribute('inert');
    }

    set inert(on) {
        this.toggleAttribute('inert', on);
        const { page } = this.ownerDocument;
        if (on && page.active && this.contains(page.active)) finish(page.moveFocus(null));
    }

    focus() {
        finish(this.ownerDocument.page.moveFocus(this));
    }

    click() {
        finish(this.ownerDocument.page.clickSteps(this));
    }
}

/** What a member types into: its text, the caret, and what the form control last reported. */
class TextControl extends HTMLElement {
    shown = null;
    selectionStart = 0;
    selectionEnd = 0;
    selectionDirection = 'none';
    message = '';
    /** The text before the first key of the member since the last report, null without one. */
    before = null;

    get form() {
        return this.closest('form');
    }

    get type() {
        return this.getAttribute('type') || 'text';
    }

    get value() {
        return this.shown ?? this.defaultValue;
    }

    set value(text) {
        const changed = String(text) !== this.value;
        this.shown = String(text);
        if (!changed) return;
        const focused = this.ownerDocument.activeElement === this;
        const caret = focused || this instanceof HTMLTextAreaElement ? this.shown.length : 0;
        this.setSelectionRange(caret, caret);
    }

    setSelectionRange(start, end, direction = 'none') {
        const { length } = this.shown ?? this.defaultValue;
        this.selectionStart = Math.min(start, length);
        this.selectionEnd = Math.min(end, length);
        this.selectionDirection = direction;
    }

    select() {
        this.setSelectionRange(0, Number.MAX_SAFE_INTEGER);
    }

    setCustomValidity(message) {
        this.message = message;
    }

    reportValidity() {
        return this.message === '' && !(this.required && this.value === '');
    }
}

class HTMLInputElement extends TextControl {
    get defaultValue() {
        return this.getAttribute('value') || '';
    }
}
/** The browser's own text of a field, which a script can wrap on a single element. */
const TEXT = Object.getOwnPropertyDescriptor(TextControl.prototype, 'value');
Object.defineProperty(HTMLInputElement.prototype, 'value', TEXT);

class HTMLTextAreaElement extends TextControl {
    get defaultValue() {
        return this.textContent;
    }

    set defaultValue(text) {
        this.textContent = text;
    }
}

class HTMLSelectElement extends HTMLElement {
    chosen = null;

    get options() {
        return [...this.below()].filter((el) => el instanceof HTMLOptionElement);
    }

    get form() {
        return this.closest('form');
    }

    get selected() {
        const { options } = this;
        if (options.includes(this.chosen)) return this.chosen;
        return options.find((option) => option.defaultSelected) || options[0] || null;
    }

    get selectedOptions() {
        const chosen = [this.selected].filter(Boolean);
        return Object.assign(chosen, { item: (index) => chosen[index] ?? null });
    }

    get value() {
        return this.selected?.value ?? '';
    }

    set value(value) {
        this.chosen = this.options.find((option) => option.value === value) || null;
    }

    reportValidity() {
        return !(this.required && this.value === '');
    }
}

class HTMLOptionElement extends HTMLElement {
    get value() {
        return this.getAttribute('value') ?? this.textContent;
    }

    get text() {
        return this.textContent.trim();
    }

    get defaultSelected() {
        return this.hasAttribute('selected');
    }

    get selected() {
        return this.closest('select')?.selected === this;
    }
}

class HTMLButtonElement extends HTMLElement {
    get type() {
        return this.getAttribute('type') || 'submit';
    }

    get value() {
        return this.getAttribute('value') || '';
    }

    get form() {
        return this.closest('form');
    }
}

class HTMLAnchorElement extends HTMLElement {
    get href() {
        return new URL(this.getAttribute('href') || '', this.ownerDocument.page.location.href).href;
    }

    get protocol() {
        return new URL(this.href).protocol;
    }
}

class HTMLFormElement extends HTMLElement {
    get elements() {
        const controls = [...this.below()].filter((el) => el.matches(CONTROLS));
        return Object.assign(controls, {
            namedItem: (name) => controls.find((it) => it.name === name || it.id === name) || null,
        });
    }

    reset() {
        this.elements.forEach((control) => {
            if (control instanceof TextControl) {
                control.shown = null;
                control.before = null;
            }
            if (control instanceof HTMLSelectElement) control.chosen = null;
        });
        finish(this.ownerDocument.page.deliver(this, new PageEvent('reset')));
    }
}

class HTMLTemplateElement extends HTMLElement {
    constructor(ownerDocument, localName) {
        super(ownerDocument, localName);
        this.content = new DocumentFragment(ownerDocument);
    }
}

class HTMLDialogElement extends HTMLElement {
    get isModal() {
        return this.ownerDocument.page.modals.includes(this);
    }

    showModal() {
        this.open = true;
        this.ownerDocument.page.modals.push(this);
    }

    close() {
        this.open = false;
        const { page } = this.ownerDocument;
        page.modals = page.modals.filter((dialog) => dialog !== this);
        if (page.active && this.contains(page.active)) page.active = null;
        queueMicrotask(() => finish(page.deliver(this, new PageEvent('close'))));
    }
}

class HTMLDetailsElement extends HTMLElement {}
class HTMLTableElement extends HTMLElement {}

const CONTROLS = 'input, select, textarea, button';
const FOCUSABLE = 'a[href], button, input, select, textarea, summary, [tabindex], dialog';
const CLASSES = {
    a: HTMLAnchorElement,
    button: HTMLButtonElement,
    details: HTMLDetailsElement,
    dialog: HTMLDialogElement,
    form: HTMLFormElement,
    input: HTMLInputElement,
    option: HTMLOptionElement,
    select: HTMLSelectElement,
    table: HTMLTableElement,
    template: HTMLTemplateElement,
    textarea: HTMLTextAreaElement,
};

/**
 * Tells whether an element is laid out: hidden neither by an attribute nor by the style sheets, a
 * closed disclosure or a closed dialog.
 *
 * @param {Element} element the element
 * @returns {boolean} true when the member sees it
 */
function isShown(element) {
    if (!element.isConnected) return false;
    const { conceals } = element.ownerDocument.page;
    for (let el = element; el instanceof Element; el = el.parentNode) {
        if (el.hidden || conceals(el)) return false;
        if (el.classList.contains('krt-modal-overlay') && !el.classList.contains('is-open')) {
            return false;
        }
        const around = el.parentNode;
        const folded = around instanceof HTMLDetailsElement && !around.open;
        if (folded && el.localName !== 'summary') return false;
    }
    return true;
}

/**
 * Builds the nodes of a markup text.
 *
 * @param {Document} ownerDocument the document
 * @param {string} markup the markup
 * @param {Node} into the parent
 */
function parse(ownerDocument, markup, into) {
    const tokens = /<!--[\s\S]*?-->|<(\/?)([a-zA-Z][\w-]*)((?:[^>"]|"[^"]*")*)>|([^<]+)/g;
    let parent = into;
    const parents = [];
    for (const [, closing, tag, rest, text] of markup.matchAll(tokens)) {
        if (text !== undefined) {
            if (text.trim()) parent.append(decode(text.trim()));
        } else if (tag && closing) {
            parent = parents.pop();
        } else if (tag) {
            const element = ownerDocument.createElement(tag.toLowerCase());
            for (const [, name, value] of rest.matchAll(/([\w:-]+)(?:="([^"]*)")?/g)) {
                element.attributes.set(name, decode(value ?? ''));
            }
            parent.append(element);
            if (!VOID.has(element.localName) && !rest.endsWith('/')) {
                parents.push(parent);
                parent = element instanceof HTMLTemplateElement ? element.content : element;
            }
        }
    }
}

class Document extends Node {
    constructor(page) {
        super(null);
        this.ownerDocument = this;
        this.page = page;
        this.documentElement = this.createElement('html');
        this.head = this.createElement('head');
        this.body = this.createElement('body');
        this.append(this.documentElement);
        this.documentElement.append(this.head, this.body);
    }

    createElement(localName) {
        return new (CLASSES[localName] || HTMLElement)(this, localName);
    }

    getElementById(id) {
        if (id === '') return null;
        for (const el of this.below()) if (el.id === id) return el;
        return null;
    }

    get activeElement() {
        return this.page.active || this.body;
    }

    dispatchEvent(event) {
        finish(this.page.deliver(this, event));
        return !event.defaultPrevented;
    }
}

/** The address of a page as its scripts see it: setting it leaves the page. */
class PageLocation {
    #page;

    constructor(page) {
        this.#page = page;
    }

    get href() {
        return this.#page.location.href;
    }

    set href(target) {
        this.assign(target);
    }

    get origin() {
        return this.#page.location.origin;
    }

    get pathname() {
        return this.#page.location.pathname;
    }

    get search() {
        return this.#page.location.search;
    }

    assign(target) {
        this.#page.navigate(new URL(target, this.href).href);
    }

    reload() {
        this.#page.navigate(this.href);
    }
}

/** A tab with one page, its member and its connection. */
export class BrowserPage {
    active = null;
    modals = [];
    asked = 0;
    left = null;
    failures = [];
    observers = new Set();
    pressed = null;
    /**
     * What an input method composes in the focused field: the place its next text takes, and the text
     * so far.
     *
     * @type {{ start: number, end: number, text: string } | null}
     */
    composed = null;

    /**
     * Opens a page.
     *
     * @param {object} options the page
     * @param {string} options.url its address
     * @param {string} options.markup what its body holds
     * @param {(url: URL, init: any) => Promise<object>} options.fetch answers a request
     * @param {boolean} [options.reportsRemoval] whether a focused field reports its change when it
     *     leaves the document, as Chromium does and Firefox does not
     * @param {Record<string, unknown>} [options.globals] what else its scripts find on the window
     * @param {(element: Element) => boolean} [options.conceals] whether its style sheets hide an
     *     element
     * @param {(element: Element) => boolean} [options.covers] whether something lies over an element
     *     that leaves it no press
     */
    constructor({
        url,
        markup,
        fetch,
        reportsRemoval = true,
        globals = {},
        conceals = () => false,
        covers = () => false,
    }) {
        this.clock = new Clock(() => this.#dropFocus());
        this.conceals = conceals;
        this.covers = covers;
        this.reportsRemoval = reportsRemoval;
        this.location = new URL(url);
        this.document = new Document(this);
        this.window = new Target();
        parse(this.document, markup, this.document.body);
        const page = this;
        class MutationObserver {
            constructor(report) {
                this.report = report;
                this.records = [];
            }

            observe(_target, { attributeFilter } = {}) {
                this.attributeFilter = attributeFilter;
                page.observers.add(this);
            }

            takeRecords() {
                return this.records.splice(0);
            }
        }
        const { window, clock } = this;
        const { location } = this;
        Object.assign(window, {
            Node,
            Element,
            HTMLElement,
            HTMLInputElement,
            HTMLTextAreaElement,
            HTMLSelectElement,
            HTMLOptionElement,
            HTMLButtonElement,
            HTMLAnchorElement,
            HTMLFormElement,
            HTMLTemplateElement,
            HTMLDialogElement,
            HTMLDetailsElement,
            HTMLTableElement,
            MutationObserver,
            document: this.document,
            location: new PageLocation(this),
            history: {
                state: null,
                replaceState: (_state, _title, next) => {
                    location.href = new URL(next, location.href).href;
                },
            },
            CustomEvent: PageEvent,
            Event: PageEvent,
            ErrorEvent: PageEvent,
            FormData: class {
                constructor(form) {
                    this.fields = new Map(form.elements.map((it) => [it.name, it.value]));
                }

                get(name) {
                    return this.fields.get(name) ?? null;
                }
            },
            DOMParser: class {
                parseFromString(text) {
                    const parsed = new DocumentFragment(page.document);
                    parse(page.document, text, parsed);
                    return Object.assign(parsed, {
                        getElementById: (id) =>
                            [...parsed.below()].find((el) => el.id === id) || null,
                    });
                }
            },
            CSS: { escape: (text) => text },
            URL,
            URLSearchParams,
            AbortController,
            AbortSignal,
            Date: { now: () => clock.now },
            console: { warn() {}, error() {}, log() {} },
            scrollY: 0,
            scrollTo() {},
            setTimeout: (run, delay) => clock.set(run, delay),
            clearTimeout: (id) => clock.clear(id),
            requestAnimationFrame: (run) => clock.set(run, 16),
            navigator: { clipboard: { writeText: async () => {} } },
            getComputedStyle: (el) => ({
                overflowX: 'visible',
                overflowY: 'visible',
                display:
                    el.classList.contains('krt-modal-overlay') && !el.classList.contains('is-open')
                        ? 'none'
                        : 'block',
            }),
            addEventListener: (...args) => Target.prototype.addEventListener.apply(window, args),
            removeEventListener: (...args) =>
                Target.prototype.removeEventListener.apply(window, args),
            dispatchEvent: (event) => {
                if (event.type === 'error') this.failures.push(event.error);
                finish(this.deliver(window, event));
            },
            fetch: async (path, init = {}) => {
                try {
                    return await fetch(new URL(path, location.origin), init);
                } finally {
                    // An answer takes time, in which the browser renders the page.
                    this.#dropFocus();
                }
            },
            ...globals,
        });
        window.window = window;
        this.context = vm.createContext(window);
    }

    /** Runs a classic script and reports the document as loaded. */
    run(script) {
        vm.runInContext(script, this.context);
        finish(this.deliver(this.document, new PageEvent('DOMContentLoaded')));
    }

    /** Hands a change of the document to the observers, which hear it in a microtask. */
    record(record) {
        this.observers?.forEach((observer) => {
            const { attributeFilter } = observer;
            const isAttribute = record.type === 'attributes';
            if (isAttribute && attributeFilter?.includes(record.attributeName) === false) return;
            observer.records.push(record);
            if (observer.records.length > 1) return;
            queueMicrotask(() => {
                const records = observer.takeRecords();
                if (records.length > 0) observer.report(records);
            });
        });
    }

    /**
     * Delivers an event through capture and bubble; each step is one listener.
     *
     * @param {Target} target what the event happened to
     * @param {PageEvent} event the event
     */
    *deliver(target, event) {
        event.target = target;
        const way = [];
        for (let up = target; up; up = up.parentNode) way.push(up);
        if (target !== this.window) way.push(this.window);
        const passes = [
            ...[...way].reverse().map((at) => [at, true]),
            ...way.map((at) => [at, false]),
        ];
        for (const [at, capture] of passes) {
            for (const listener of [...at.listeners]) {
                if (listener.type !== event.type || listener.capture !== capture) continue;
                event.currentTarget = at;
                if (listener.once) at.listeners = at.listeners.filter((it) => it !== listener);
                try {
                    listener.handler.call(at, event);
                } catch (error) {
                    this.failures.push(error);
                }
                yield;
                if (event.stoppedNow) return;
            }
            if (event.stopped) return;
        }
    }

    /** Reports that a field lost the focus, and its change where a member typed one. */
    *reportLeft(field) {
        if (field instanceof TextControl && field.before !== null) {
            const { before } = field;
            field.before = null;
            if (before !== field.value) yield* this.deliver(field, new PageEvent('change'));
        }
        yield* this.deliver(field, new PageEvent('focusout'));
    }

    /** Moves the focus; an element that cannot take it leaves it where it is. */
    *moveFocus(element) {
        if (element === this.active) return;
        if (element && !this.takesFocus(element)) return;
        const last = this.active;
        if (this.composed) yield* this.endComposition();
        this.active = null;
        if (last) yield* this.reportLeft(last);
        if (!element?.isConnected || this.active) return;
        this.active = element;
        yield* this.deliver(element, new PageEvent('focusin'));
    }

    /** Takes the focus from an element that is disabled or hidden by now, as a browser does. */
    #dropFocus() {
        if (this.active && !this.takesFocus(this.active)) finish(this.moveFocus(null));
    }

    takesFocus(element) {
        const modal = this.modals.at(-1);
        if (!element.matches(FOCUSABLE) || element.disabled) return false;
        if (!isShown(element) || element.closest('[inert]')) return false;
        return !modal || modal.contains(element);
    }

    /** Whether the member's pointer and keys reach an element. */
    reaches(element) {
        const modal = this.modals.at(-1);
        if (!isShown(element) || element.closest('[inert]') || this.covers(element)) return false;
        return !modal || modal.contains(element);
    }

    /**
     * Clicks an element and does what the browser does when no listener prevents it.
     *
     * @param {Element} element the element
     * @param {number} [detail] how often the pointer was pressed, 0 for a key or a script
     */
    *clickSteps(element, detail = 0) {
        if (element.disabled || element.closest('button')?.disabled) return;
        const event = new PageEvent('click', { button: 0, detail });
        yield* this.deliver(element, event);
        if (event.defaultPrevented) return;
        const summary = element.closest('summary');
        if (summary) summary.parentNode.open = !summary.parentNode.open;
        const anchor = element.closest('a[href]');
        if (anchor) this.navigate(anchor.href);
        const button = element.closest('button');
        if (button?.type === 'submit' && button.form) yield* this.submitSteps(button.form, button);
    }

    *submitSteps(form, submitter) {
        if (!form.isConnected) return;
        const valid = form.elements.every((it) => it.reportValidity?.() !== false);
        if (!valid) return;
        const event = new PageEvent('submit', { submitter });
        yield* this.deliver(form, event);
        if (!event.defaultPrevented) this.failures.push(new Error(`${form.id} left the page`));
    }

    /** Leaves the page unless it asks to stay. */
    navigate(target) {
        const event = new PageEvent('beforeunload');
        finish(this.deliver(this.window, event));
        if (event.defaultPrevented) {
            this.asked += 1;
            return;
        }
        this.left = String(target);
        finish(this.deliver(this.window, new PageEvent('pagehide')));
    }

    /** Runs the steps of something the member does, with the promises between two listeners. */
    async #act(steps) {
        for (const _step of steps) await settle();
        await settle();
    }

    /** Presses the pointer on an element; answers whether the press reached it. */
    async press(element) {
        if (!element || !this.reaches(element)) return false;
        this.pressed = element;
        const at = { isPrimary: true, button: 0 };
        await this.#act(this.deliver(element, new PageEvent('pointerdown', at)));
        if (element.closest(CONTROLS)?.disabled) return true;
        await this.#act(this.moveFocus(element.closest(FOCUSABLE)));
        return true;
    }

    /** Ends the press; the click comes only when its element is still within reach. */
    async release() {
        const element = this.pressed;
        this.pressed = null;
        if (!element) return;
        const stands = element.isConnected && this.reaches(element);
        const place = stands ? element : this.document.body;
        const at = { isPrimary: true, button: 0 };
        await this.#act(this.deliver(place, new PageEvent('pointerup', at)));
        if (stands) await this.#act(this.clickSteps(element, 1));
    }

    /** Clicks an element; answers whether the click reached it. */
    async click(element) {
        const reached = await this.press(element);
        await this.release();
        return reached;
    }

    /** Moves the focus with the keyboard. */
    async tabTo(element) {
        await this.#act(this.moveFocus(element));
    }

    /**
     * Presses the tab key; the focus goes to the next control in the order of the document unless a
     * script takes the key.
     *
     * @param {boolean} [isBack] whether Shift is held
     */
    async tab(isBack = false) {
        const event = new PageEvent('keydown', { key: 'Tab', shiftKey: isBack });
        await this.#act(this.deliver(this.document.activeElement, event));
        if (event.defaultPrevented) return;
        const stops = this.document
            .querySelectorAll(FOCUSABLE)
            .filter((element) => element.localName !== 'dialog' && this.takesFocus(element));
        const at = stops.indexOf(this.active);
        await this.tabTo(stops.at(isBack ? Math.max(at, 0) - 1 : (at + 1) % stops.length));
    }

    /**
     * Presses the enter key; it clicks the focused button or link, and from an input the first
     * submit button of its form, shown or not, unless a script takes the key.
     *
     * @param {boolean} [repeat] whether the key was held down before
     */
    async enter(repeat = false) {
        const event = new PageEvent('keydown', { key: 'Enter', repeat });
        await this.#act(this.deliver(this.document.activeElement, event));
        if (event.defaultPrevented) return;
        const pressed = this.active?.matches('input')
            ? this.active.form?.elements.find((it) => it.matches('button') && it.type === 'submit')
            : this.active?.closest('button, a[href], summary');
        if (pressed) await this.#act(this.clickSteps(pressed));
    }

    /** Ends the composition in the focused field and keeps its text. */
    *endComposition() {
        const { text } = this.composed;
        this.composed = null;
        yield* this.deliver(this.active, new PageEvent('compositionend', { data: text }));
    }

    /** Lets an input method show text in the focused field that the member has not confirmed. */
    async compose(text) {
        const field = this.active;
        if (!(field instanceof TextControl) || !this.reaches(field)) return;
        if (!this.composed) {
            const { selectionStart: start, selectionEnd: end } = field;
            this.composed = { start, end, text: '' };
            await this.#act(this.deliver(field, new PageEvent('compositionstart')));
        }
        const { start, end } = this.composed;
        field.setSelectionRange(start, end);
        Object.assign(this.composed, { end: start + text.length, text });
        await this.#insert(field, text, true);
    }

    /** Confirms what an input method shows. */
    async confirm() {
        if (this.composed) await this.#act(this.endComposition());
    }

    /** Types one character into the focused field. */
    async key(char) {
        const field = this.active;
        if (!(field instanceof TextControl) || !this.reaches(field)) return;
        await this.#insert(field, char, false);
    }

    /** Puts text in place of the marked one and reports it. */
    async #insert(field, text, isComposing) {
        field.before ??= field.value;
        const shown = TEXT.get.call(field);
        const caret = field.selectionStart + text.length;
        field.shown = shown.slice(0, field.selectionStart) + text + shown.slice(field.selectionEnd);
        field.setSelectionRange(caret, caret);
        const inputType = isComposing ? 'insertCompositionText' : 'insertText';
        const init = { inputType, data: text, isComposing };
        await this.#act(this.deliver(field, new PageEvent('input', init)));
    }

    /** Chooses an option, as a member does in the list the select opens. */
    async choose(select, value) {
        if (!select || !this.reaches(select)) return false;
        await this.tabTo(select);
        select.value = value;
        await this.#act(this.deliver(select, new PageEvent('input')));
        await this.#act(this.deliver(select, new PageEvent('change')));
        return true;
    }

    /**
     * Presses Escape, which the topmost dialog takes unless a script does.
     *
     * @param {boolean} [repeat] whether the key was held down before
     */
    async escape(repeat = false) {
        const event = new PageEvent('keydown', { key: 'Escape', repeat });
        await this.#act(this.deliver(this.document.activeElement, event));
        const dialog = this.modals.at(-1);
        if (event.defaultPrevented || !dialog) return;
        await this.#act(this.deliver(dialog, new PageEvent('cancel')));
    }
}
