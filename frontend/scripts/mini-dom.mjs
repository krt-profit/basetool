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
 * A small document for the node tests of page scripts that draw markup, find it again and keep the
 * focus. It parses the well-formed markup of the templates and scripts and matches selectors made of
 * tags, ids, classes, attributes, `:has()`, `:not()`, `:disabled`, `:checked` and descendants.
 */

const VOID_TAGS = new Set(['input', 'br', 'hr', 'img', 'link']);
const ENTITIES = { amp: '&', lt: '<', gt: '>', quot: '"', '#39': "'", '#x2F': '/' };
const TOKEN =
    /<!--[\s\S]*?-->|<\/([\w:-]+)\s*>|<([\w:-]+)((?:\s+[^\s=>/]+(?:="[^"]*")?)*)\s*(\/?)>/g;
const ATTRIBUTE = /([^\s=]+)(?:="([^"]*)")?/g;
const SIMPLE =
    /:(has|not)\(((?:[^()]|\([^()]*\))*)\)|:(disabled|checked|focus)|\[([\w-]+)(?:="([^"]*)")?\]|\.([\w-]+)|#([\w-]+)|([\w-]+|\*)/gy;

const decode = (text) => text.replace(/&(\w+|#\w+);/g, (whole, name) => ENTITIES[name] ?? whole);
const attributeOf = (name) =>
    `data-${name.replace(/[A-Z]/g, (letter) => `-${letter.toLowerCase()}`)}`;
const dataNameOf = (attribute) =>
    attribute.slice('data-'.length).replace(/-([a-z])/g, (_whole, letter) => letter.toUpperCase());

/** Splits a selector at a separator outside of brackets. */
function split(selector, separator) {
    const parts = [''];
    let depth = 0;
    for (const char of selector.trim()) {
        if ('(['.includes(char)) depth += 1;
        if (')]'.includes(char)) depth -= 1;
        if (depth === 0 && char === separator) parts.push('');
        else parts[parts.length - 1] += char;
    }
    return parts.map((part) => part.trim()).filter(Boolean);
}

/** The paths of the selectors asked for so far, as every element of a search asks for the same one. */
const paths = new Map();

/** Finds the paths of a selector, each as its steps from the outermost to the element. */
function pathsOf(selector) {
    if (!paths.has(selector)) {
        paths.set(
            selector,
            split(selector, ',').map((path) => split(path, ' ')),
        );
    }
    return paths.get(selector);
}

/** Numbers the elements, so that no two are the same to a comparison. */
let serial = 0;

/**
 * Gives a node properties a failed assertion does not print. It prints and compares every enumerable one
 * to any depth, so it would print the whole page for each node inside an element.
 */
function hide(node, properties) {
    for (const [name, value] of Object.entries(properties)) {
        Object.defineProperty(node, name, { value, writable: true });
    }
}

/** A text of the document. */
class MiniText {
    constructor(data) {
        this.data = data;
        this.nodeType = 3;
        this.nodeName = '#text';
        hide(this, { parentNode: null });
    }

    get textContent() {
        return this.data;
    }

    cloneNode() {
        return new MiniText(this.data);
    }

    isEqualNode(other) {
        return other.nodeType === 3 && other.data === this.data;
    }

    contains(node) {
        return node === this;
    }
}

/** An element of the document. */
class MiniElement {
    constructor(tag, page) {
        serial += 1;
        this.serial = serial;
        this.nodeType = 1;
        this.nodeName = tag.toUpperCase();
        this.tagName = this.nodeName;
        this.clientWidth = 0;
        this.scrollWidth = 0;
        this.scrollLeft = 0;
        this.attributes = new Map();
        const dataset = new Proxy(
            {},
            {
                get: (_target, name) => this.getAttribute(attributeOf(String(name))) ?? undefined,
                set: (_target, name, value) => {
                    this.setAttribute(attributeOf(String(name)), value);
                    return true;
                },
                has: (_target, name) => this.hasAttribute(attributeOf(String(name))),
                ownKeys: () =>
                    this.getAttributeNames()
                        .filter((name) => name.startsWith('data-'))
                        .map(dataNameOf),
                getOwnPropertyDescriptor: (_target, name) => {
                    const value = this.getAttribute(attributeOf(String(name)));
                    return value === null
                        ? undefined
                        : { value, writable: true, enumerable: true, configurable: true };
                },
            },
        );
        const classList = {
            add: (name) => classList.toggle(name, true),
            remove: (name) => classList.toggle(name, false),
            contains: (name) => this.className.split(/\s+/).includes(name),
            toggle: (name, on) => {
                const names = new Set(this.className.split(/\s+/).filter(Boolean));
                if (on ?? !names.has(name)) names.add(name);
                else names.delete(name);
                this.className = [...names].join(' ');
            },
        };
        hide(this, {
            page,
            parentNode: null,
            childNodes: [],
            listeners: {},
            style: {},
            dataset,
            classList,
        });
    }

    get children() {
        return this.childNodes.filter((node) => node.nodeType === 1);
    }

    get childElementCount() {
        return this.children.length;
    }

    get tBodies() {
        return this.children.filter(({ nodeName }) => nodeName === 'TBODY');
    }

    get rows() {
        return this.querySelectorAll('tr');
    }

    get parentElement() {
        return this.parentNode;
    }

    getAttribute(name) {
        return this.attributes.get(name) ?? null;
    }

    getAttributeNames() {
        return [...this.attributes.keys()];
    }

    setAttribute(name, value) {
        this.attributes.set(name, String(value));
    }

    removeAttribute(name) {
        this.attributes.delete(name);
    }

    hasChildNodes() {
        return this.childNodes.length > 0;
    }

    hasAttribute(name) {
        return this.attributes.has(name);
    }

    toggleAttribute(name, on = !this.hasAttribute(name)) {
        if (on) this.setAttribute(name, '');
        else this.removeAttribute(name);
    }

    get id() {
        return this.getAttribute('id') ?? '';
    }

    set id(value) {
        this.setAttribute('id', value);
    }

    get className() {
        return this.getAttribute('class') ?? '';
    }

    set className(value) {
        this.setAttribute('class', value);
    }

    get value() {
        if (this.nodeName === 'SELECT') {
            const options = this.querySelectorAll('option');
            const chosen = options.find(
                (option) => option.chosen ?? option.hasAttribute('selected'),
            );
            return (chosen ?? options[0])?.getAttribute('value') ?? '';
        }
        return this.typed ?? this.getAttribute('value') ?? '';
    }

    set value(value) {
        if (this.nodeName !== 'SELECT') {
            this.typed = String(value);
            return;
        }
        for (const option of this.querySelectorAll('option')) {
            option.chosen = option.getAttribute('value') === String(value);
        }
    }

    get selectedOptions() {
        const { value } = this;
        return this.querySelectorAll('option').filter(
            (option) => (option.getAttribute('value') ?? '') === value,
        );
    }

    get textContent() {
        return this.childNodes.map((node) => node.textContent).join('');
    }

    set textContent(value) {
        this.replaceChildren(...(value === '' ? [] : [new MiniText(String(value))]));
    }

    set innerHTML(value) {
        this.replaceChildren(...this.page.parse(String(value)));
    }

    get firstChild() {
        return this.childNodes[0] ?? null;
    }

    prepend(node) {
        this.adopt(node);
        this.childNodes.unshift(node);
    }

    adopt(node) {
        node.remove?.();
        node.parentNode = this;
        return node;
    }

    append(...nodes) {
        for (const node of nodes) {
            this.adopt(node);
            this.childNodes.push(node);
        }
    }

    appendChild(node) {
        this.append(node);
        return node;
    }

    replaceChildren(...nodes) {
        for (const node of [...this.childNodes]) this.drop(node);
        this.append(...nodes);
    }

    put(node, old) {
        this.adopt(node);
        const at = this.childNodes.indexOf(old);
        this.drop(old);
        this.childNodes.splice(at, 0, node);
    }

    drop(node) {
        this.childNodes = this.childNodes.filter((child) => child !== node);
        node.parentNode = null;
        const { page } = this;
        if (page.active && !page.document.body.contains(page.active)) page.active = null;
    }

    cloneNode(deep = false) {
        const copy = new MiniElement(this.nodeName.toLowerCase(), this.page);
        for (const [name, value] of this.attributes) copy.setAttribute(name, value);
        if (deep) copy.append(...this.childNodes.map((node) => node.cloneNode(true)));
        return copy;
    }

    isEqualNode(other) {
        return (
            other.nodeName === this.nodeName &&
            other.attributes.size === this.attributes.size &&
            [...this.attributes].every(([name, value]) => other.getAttribute(name) === value) &&
            other.childNodes.length === this.childNodes.length &&
            this.childNodes.every((node, index) => node.isEqualNode(other.childNodes[index]))
        );
    }

    get isConnected() {
        return this.page.document.body.contains(this);
    }

    contains(node) {
        for (let at = node; at; at = at.parentNode) if (at === this) return true;
        return false;
    }

    matches(selector) {
        return pathsOf(selector).some((steps) => {
            let left = steps.length - 1;
            if (!this.fits(steps[left])) return false;
            let at = this.parentNode;
            while (left > 0 && at) {
                if (at.fits(steps[left - 1])) left -= 1;
                at = at.parentNode;
            }
            return left === 0;
        });
    }

    fits(compound) {
        SIMPLE.lastIndex = 0;
        while (SIMPLE.lastIndex < compound.length) {
            const at = SIMPLE.lastIndex;
            const found = SIMPLE.exec(compound);
            if (!found) throw new Error(`Unsupported selector ${compound} at ${at}`);
            const next = SIMPLE.lastIndex;
            const [, test, inner, state, attribute, value, name, id, tag] = found;
            const fits =
                test === 'has'
                    ? this.querySelector(inner) !== null
                    : test === 'not'
                      ? !this.matches(inner)
                      : state
                        ? state === 'focus'
                            ? this.page.active === this
                            : this[state]
                        : attribute
                          ? value === undefined
                              ? this.hasAttribute(attribute)
                              : this.getAttribute(attribute) === value
                          : name
                            ? this.className.split(/\s+/).includes(name)
                            : id
                              ? this.id === id
                              : tag === '*' || this.nodeName === tag.toUpperCase();
            if (!fits) return false;
            SIMPLE.lastIndex = next;
        }
        return true;
    }

    closest(selector) {
        for (let at = this; at; at = at.parentNode) if (at.matches(selector)) return at;
        return null;
    }

    querySelectorAll(selector) {
        return this.children.flatMap((child) => [
            ...(child.matches(selector) ? [child] : []),
            ...child.querySelectorAll(selector),
        ]);
    }

    querySelector(selector) {
        return this.querySelectorAll(selector)[0] ?? null;
    }

    addEventListener(type, hear) {
        (this.listeners[type] ??= []).push(hear);
    }

    removeEventListener(type, hear) {
        this.listeners[type] = (this.listeners[type] ?? []).filter((each) => each !== hear);
    }

    /** Sends an event that bubbles. */
    fire(type, extra = {}) {
        const event = { type, target: this, preventDefault() {}, ...extra };
        for (let at = this; at; at = at.parentNode) {
            at[`on${type}`]?.(event);
            for (const hear of at.listeners[type] ?? []) hear(event);
        }
    }

    /** Nothing is laid out. */
    get offsetParent() {
        return null;
    }

    /** Presses the element unless it is disabled. */
    click() {
        if (!this.disabled) this.fire('click');
    }

    focus() {
        this.page.active = this;
    }

    scrollIntoView() {}

    /** @returns {{ top: number, bottom: number }} the edges, which no layout sets */
    getBoundingClientRect() {
        return { top: 0, bottom: 0 };
    }

    /** Whether a box is ticked: as its attribute says until a script or a member ticks it. */
    get checked() {
        return this.ticked ?? this.hasAttribute('checked');
    }

    set checked(value) {
        this.ticked = Boolean(value);
    }

    /** Takes back what was entered into the fields of a form. */
    reset() {
        for (const field of this.querySelectorAll('input, textarea')) {
            field.typed = undefined;
            field.ticked = undefined;
        }
        for (const option of this.querySelectorAll('option')) option.chosen = undefined;
    }
}

/** What a text and an element do among their siblings. */
const AMONG_SIBLINGS = {
    nextSibling: {
        get() {
            const { childNodes = [] } = this.parentNode ?? {};
            return childNodes[childNodes.indexOf(this) + 1] ?? null;
        },
    },
    remove: {
        value() {
            this.parentNode?.drop(this);
        },
    },
    before: {
        value(node) {
            const { parentNode } = this;
            parentNode.adopt(node);
            parentNode.childNodes.splice(parentNode.childNodes.indexOf(this), 0, node);
        },
    },
    after: {
        value(node) {
            const { parentNode } = this;
            parentNode.adopt(node);
            parentNode.childNodes.splice(parentNode.childNodes.indexOf(this) + 1, 0, node);
        },
    },
    replaceWith: {
        value(node) {
            this.parentNode.put(node, this);
        },
    },
};
for (const { prototype } of [MiniText, MiniElement]) {
    Object.defineProperties(prototype, AMONG_SIBLINGS);
}

for (const name of ['hidden', 'disabled', 'open']) {
    Object.defineProperty(MiniElement.prototype, name, {
        get() {
            return this.hasAttribute(name);
        },
        set(on) {
            this.toggleAttribute(name, Boolean(on));
        },
    });
}
for (const name of ['min', 'max', 'type', 'placeholder']) {
    Object.defineProperty(MiniElement.prototype, name, {
        get() {
            return this.getAttribute(name) ?? '';
        },
        set(value) {
            this.setAttribute(name, value);
        },
    });
}

/** A document with a body. */
class MiniPage {
    constructor() {
        this.active = null;
        const page = this;
        const body = new MiniElement('body', this);
        const heard = {};
        this.document = {
            body,
            documentElement: { lang: 'de' },
            addEventListener: (type, hear) => (heard[type] ??= []).push(hear),
            dispatchEvent: (event) => {
                for (const hear of heard[event.type] ?? []) hear(event);
            },
            createElement: (tag) => new MiniElement(tag, page),
            getElementById: (id) => body.querySelector(`#${id}`),
            querySelector: (selector) => body.querySelector(selector),
            querySelectorAll: (selector) => body.querySelectorAll(selector),
            get activeElement() {
                return page.active ?? body;
            },
        };
    }

    /** Parses well-formed markup into nodes. */
    parse(markup) {
        const root = new MiniElement('root', this);
        let open = root;
        let at = 0;
        const text = (until) => {
            if (until > at) open.append(new MiniText(decode(markup.slice(at, until))));
        };
        for (const found of markup.matchAll(TOKEN)) {
            const [whole, closed, opened, attributes = '', selfClosed] = found;
            text(found.index);
            at = found.index + whole.length;
            if (closed) {
                if (open.nodeName !== closed.toUpperCase())
                    throw new Error(`</${closed}> closes <${open.nodeName.toLowerCase()}>`);
                open = open.parentNode;
            } else if (opened) {
                const element = new MiniElement(opened, this);
                for (const [, name, value = ''] of attributes.matchAll(ATTRIBUTE)) {
                    element.setAttribute(name, decode(value));
                }
                open.append(element);
                if (!selfClosed && !VOID_TAGS.has(opened)) open = element;
            }
        }
        text(markup.length);
        return [...root.childNodes];
    }
}

/**
 * Opens a document.
 *
 * @param {string} markup what its body holds
 * @returns {{ body: MiniElement }} the document
 */
export function miniDocument(markup) {
    const { document } = new MiniPage();
    document.body.innerHTML = markup;
    return document;
}
