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
 * Regression tests for the texts of the page „Loaner-Matrix" (REQ-HANGAR-029): the refresh an
 * administrator's own write starts keeps every other open editor with the chips its picker holds
 * unsaved, a failed write keeps its own, kept chips are saved against the version they were made
 * against, and „Abbrechen" drops an editor's draft for the chips last rendered. The texts module and the type picker run in a vm context over a small fake DOM; the
 * section seam is a stand-in that answers like the server and re-renders the tab as the server
 * renders it.
 */

import assert from 'node:assert/strict';
import vm from 'node:vm';
import { flattenModule } from './flatten-module.mjs';

let failures = 0;

/**
 * Runs one named case, recording rather than throwing so every case reports.
 *
 * @param {string} name the case
 * @param {() => Promise<void>} fn the case body
 */
async function test(name, fn) {
    try {
        await fn();
        console.log(`ok - ${name}`);
    } catch (e) {
        failures += 1;
        console.error(`not ok - ${name}\n${e.stack}`);
    }
}

/**
 * The stand-ins of the modules that reach the network, the toasts or the delegated handlers. The
 * markup stand-in keeps a built chip's name, the first value of the chip's template.
 */
const STUBS = {
    '/js/kernel/event-delegation.js':
        'const krtEvents = { on(type, name, handler) { __page.handlers[`${type}:${name}`] = handler; } };',
    '/js/kernel/krt-fetch.js': 'const krtFetch = { getJson() { return Promise.resolve([]); } };',
    '/js/kernel/krt-html.js': [
        'function krtHtml(_strings, ...values) { return values; }',
        'krtHtml.set = (el, values) => {',
        "  const name = document.createElement('span');",
        '  name.textContent = String(values[0]);',
        '  el.append(name);',
        '};',
    ].join('\n'),
    '/js/kernel/krt-searchable-select.js': 'function krtSearchableSelect() {}',
    '/js/kernel/krt-unsaved-marks.js': "const UNSAVED_CLEARED_EVENT = 'krt:unsaved-cleared';",
    '/js/kernel/toast.js': [
        'function showFrontendErrorToast(m) { __page.errors.push(m); }',
        'function showFrontendSuccessToast(m) { __page.successes.push(m); }',
    ].join('\n'),
};

/** The ship types the fake server knows, by id. */
const NAMES = {
    nautilus: 'Nautilus',
    polaris: 'Polaris',
    carrack: 'Carrack',
    idris: 'Idris',
    kraken: 'Kraken',
};

/** One simple selector: a tag, an id, classes and attributes, each optional. */
const COMPOUND = /^([a-z]+)?((?:#[\w-]+|\.[\w-]+|\[[\w-]+(?:="[^"]*")?\])*)$/i;

/** One part of a simple selector. */
const PART = /#([\w-]+)|\.([\w-]+)|\[([\w-]+)(?:="([^"]*)")?\]/g;

/**
 * Turns a `data-*` attribute name into its `dataset` key.
 *
 * @param {string} name the attribute name
 * @returns {string} the key
 */
function datasetKey(name) {
    return name.slice(5).replace(/-([a-z])/g, (_, c) => c.toUpperCase());
}

/**
 * A fake element that answers the selectors the modules use: simple selectors of a tag, an id,
 * classes and attributes, alone or in a descendant chain. Its `data-*` attributes live in `dataset`,
 * so a write to either is seen by both.
 */
class FakeElement {
    /** @param {string} tag the tag name */
    constructor(tag) {
        this.tagName = tag.toUpperCase();
        this.attributes = {};
        this.dataset = {};
        this.children = [];
        this.parent = null;
        this.hidden = false;
        this.className = '';
        this.textContent = '';
    }

    setAttribute(name, value) {
        if (name === 'hidden') {
            this.hidden = true;
        } else if (name === 'class') {
            this.className = String(value);
        } else if (name.startsWith('data-')) {
            this.dataset[datasetKey(name)] = String(value);
        } else {
            this.attributes[name] = String(value);
        }
    }

    getAttribute(name) {
        if (name.startsWith('data-')) {
            const key = datasetKey(name);
            return key in this.dataset ? this.dataset[key] : null;
        }
        return name in this.attributes ? this.attributes[name] : null;
    }

    /** @param {...FakeElement} nodes the children to append */
    append(...nodes) {
        nodes.forEach((node) => {
            node.parent = this;
            this.children.push(node);
        });
        return this;
    }

    /** @param {...FakeElement} nodes the children that replace the present ones */
    replaceChildren(...nodes) {
        this.children.forEach((child) => {
            child.parent = null;
        });
        this.children = [];
        return this.append(...nodes);
    }

    remove() {
        this.parent.children = this.parent.children.filter((child) => child !== this);
        this.parent = null;
    }

    matches(selector) {
        const compound = COMPOUND.exec(selector);
        if (!compound) {
            throw new Error(`the fake DOM does not answer the selector ${selector}`);
        }
        if (compound[1] && compound[1].toUpperCase() !== this.tagName) {
            return false;
        }
        return Array.from(compound[2].matchAll(PART)).every(([, id, cls, attr, value]) => {
            if (id) return this.getAttribute('id') === id;
            if (cls) return this.className.split(/\s+/).includes(cls);
            const actual = this.getAttribute(attr);
            return actual !== null && (value === undefined || actual === value);
        });
    }

    closest(selector) {
        for (let node = this; node; node = node.parent) {
            if (node.matches(selector)) return node;
        }
        return null;
    }

    descendants() {
        return this.children.flatMap((child) => [child, ...child.descendants()]);
    }

    querySelectorAll(selector) {
        const parts = selector.trim().split(/\s+/);
        const last = parts.pop();
        return this.descendants().filter((node) => {
            if (!node.matches(last)) return false;
            let scope = node.parent;
            for (let i = parts.length - 1; i >= 0; i -= 1) {
                while (scope && scope !== this && !scope.matches(parts[i])) scope = scope.parent;
                if (!scope || scope === this) return false;
                scope = scope.parent;
            }
            return true;
        });
    }

    querySelector(selector) {
        return this.querySelectorAll(selector)[0] || null;
    }
}

/**
 * Builds a fake element.
 *
 * @param {string} tag the tag name
 * @param {Record<string, string | number>} [attributes] its attributes
 * @param {...(FakeElement | string)} children its children; a string is its text
 * @returns {FakeElement} the element
 */
function el(tag, attributes = {}, ...children) {
    const element = new FakeElement(tag);
    Object.entries(attributes).forEach(([name, value]) => element.setAttribute(name, value));
    children.forEach((child) => {
        if (typeof child === 'string') {
            element.textContent = child;
        } else {
            element.append(child);
        }
    });
    return element;
}

/**
 * Renders a type picker as the server does, with the input its combobox would add.
 *
 * @param {string[]} types the ship types the server rendered as chips
 * @returns {FakeElement} the picker
 */
function typePicker(types) {
    return el(
        'div',
        { 'data-loaner-picker': '' },
        el(
            'ul',
            { 'data-loaner-picker-chips': '', 'data-chosen': types.join(' ') },
            ...types.map((id) =>
                el(
                    'li',
                    { class: 'chip chip--data chip-picker__chip', 'data-ship-type-id': id },
                    el('span', {}, NAMES[id]),
                    el('button', { 'data-trigger': 'loaner-picker-remove' }),
                ),
            ),
        ),
        el('select', { 'data-loaner-picker-add': '' }),
        el('input', { 'data-combobox-value': '' }),
    );
}

/**
 * A text as the fake server holds it.
 *
 * @typedef {{ version: number, status: string, types: string[] }} ServerText
 */

/**
 * Renders the tab „Texte" as the server does: every text with its view and its closed editor.
 *
 * @param {Record<string, ServerText>} server the texts by id
 * @returns {FakeElement} the panel
 */
function textsPanel(server) {
    const rows = Object.entries(server).map(([id, text]) =>
        el(
            'tr',
            {
                'data-loaner-text': '',
                'data-loaner-filterable': '',
                'data-text-id': id,
                'data-version': text.version,
                'data-text': id,
                'data-status': text.status,
            },
            el(
                'td',
                {},
                el(
                    'div',
                    { 'data-loaner-view': '' },
                    ...text.types.map((type) => el('span', { class: 'chip' }, NAMES[type])),
                ),
                el('div', { 'data-loaner-editor': '', hidden: '' }, typePicker(text.types)),
            ),
            el(
                'td',
                {},
                el(
                    'span',
                    { 'data-loaner-view': '' },
                    el('button', { 'data-trigger': 'loaner-text-edit' }),
                    el('button', { 'data-trigger': 'loaner-text-ignore' }),
                ),
                el(
                    'span',
                    { 'data-loaner-editor': '', hidden: '' },
                    el('button', { 'data-trigger': 'loaner-text-cancel' }),
                    el('button', { 'data-trigger': 'loaner-text-save' }),
                ),
            ),
        ),
    );
    return el(
        'section',
        { 'data-loaner-texts-panel': '' },
        ...rows,
        el('p', { 'data-loaner-no-match': '', hidden: '' }),
    );
}

/**
 * Renders the open texts of the tab „Revisionen" as the server does.
 *
 * @param {Record<string, ServerText>} server the texts by id
 * @returns {FakeElement} the card
 */
function openTexts(server) {
    const open = Object.entries(server).filter(([, text]) => text.status === 'OPEN');
    return el(
        'section',
        { 'data-loaner-open-texts': '' },
        ...open.map(([id, text]) =>
            el(
                'tr',
                { 'data-loaner-text': '', 'data-text-id': id, 'data-version': text.version },
                el('td', {}, el('input', { 'data-loaner-select': '' })),
                el('td', {}, typePicker(text.types)),
                el('td', {}, el('button', { 'data-trigger': 'loaner-text-ignore' })),
            ),
        ),
        el('span', { 'data-loaner-selected-count': '', 'data-selectable': open.length }),
        el('button', { 'data-trigger': 'loaner-texts-confirm-selected' }),
    );
}

/** The tabs this test renders, by the section key the page's seam re-renders. */
const TABS = {
    'loaner-texts': { container: 'loaner-texts', render: textsPanel },
    'loaner-revisions': { container: 'loaner-revisions', render: openTexts },
};

/**
 * Applies a write the way the server does.
 *
 * @param {Record<string, ServerText>} server the texts by id
 * @param {string} url the write's route
 * @param {any} payload the write's body
 */
function applyWrite(server, url, payload) {
    const route = /\/texts\/([^/]+)\/(mapping|ignore)$/.exec(url);
    const writes = route
        ? [{ id: route[1], shipTypeIds: route[2] === 'mapping' ? payload.shipTypeIds : null }]
        : payload.texts;
    writes.forEach(({ id, shipTypeIds }) => {
        const text = server[id];
        text.version += 1;
        text.status = shipTypeIds ? 'CONFIRMED' : 'IGNORED';
        text.types = shipTypeIds ? Array.from(shipTypeIds) : text.types;
    });
}

/**
 * Loads the texts module and the type picker on one tab, wired as the page wires them, over the
 * texts the fake server holds.
 *
 * @param {'loaner-texts' | 'loaner-revisions'} tab the section key of the tab shown
 * @param {Record<string, ServerText>} server the texts by id; the cases change it as a peer would
 */
function page(tab, server) {
    const body = el('body');
    const container = el('div', { id: TABS[tab].container }, TABS[tab].render(server));
    body.append(container);

    const state = { handlers: {}, errors: [], successes: [], writes: [] };
    /** @type {Record<string, Function[]>} */
    const listeners = {};
    const document = {
        addEventListener(type, listener) {
            (listeners[type] ??= []).push(listener);
        },
        dispatchEvent(event) {
            (listeners[event.type] ?? []).forEach((listener) => listener(event));
            return true;
        },
        querySelectorAll: (selector) => body.querySelectorAll(selector),
        querySelector: (selector) => body.querySelector(selector),
        createElement: (tag) => el(tag),
    };
    class CustomEvent {
        constructor(type, init = {}) {
            this.type = type;
            this.detail = init.detail;
        }
    }
    const context = vm.createContext({
        __page: state,
        document,
        CustomEvent,
        HTMLInputElement: class HTMLInputElement {},
        LOANER_MATRIX_MSG: {
            pickerRemove: '{0} entfernen',
            pickFirst: 'pick',
            selectedCount: '{0} von {1}',
            textConfirmed: '{0} bestätigt',
            textRemapped: '{0} neu zugeordnet',
            textIgnored: '{0} ignoriert',
            textsConfirmed: '{0} bestätigt',
            writeError: 'error',
        },
        LOANER_MATRIX_CONFLICT: {},
    });
    vm.runInContext(flattenModule('catalogue/loaner-texts.js', STUBS), context);

    const sections = {
        write(opts) {
            state.writes.push(opts);
            return Promise.resolve({ ok: true });
        },
        refresh(keys) {
            const list = Array.isArray(keys) ? keys : [keys];
            list.forEach((key) => {
                const shown = TABS[key] && body.querySelector(`#${TABS[key].container}`);
                if (shown) {
                    shown.replaceChildren(TABS[key].render(server));
                    document.dispatchEvent(
                        new CustomEvent('krt:swapped', { detail: { container: shown } }),
                    );
                }
            });
            return Promise.resolve(list.map(() => true));
        },
    };
    vm.runInContext('initLoanerTypePickers', context)();
    vm.runInContext('initLoanerTexts', context)(sections);

    /**
     * @param {string} id the text
     * @returns {FakeElement | null} its row
     */
    const row = (id) => body.querySelector(`[data-text-id="${id}"]`);
    /**
     * Activates a control of a text's row, as a click does.
     *
     * @param {string} id the text
     * @param {string} trigger the control's `data-trigger`
     */
    const press = (id, trigger) => {
        const control = row(id).querySelector(`[data-trigger="${trigger}"]`);
        state.handlers[`click:${trigger}`](control, { type: 'click', target: control });
    };
    return {
        state,
        row,
        press,
        /**
         * Picks a ship type in a text's picker search, as the combobox announces it.
         *
         * @param {string} id the text
         * @param {string} type the ship type
         */
        pick(id, type) {
            const input = row(id).querySelector('[data-combobox-value]');
            input.krtCombobox = {
                selection: () => ({ value: type, label: NAMES[type] }),
                setValue() {},
            };
            (listeners.change ?? []).forEach((listener) =>
                listener({ type: 'change', target: input }),
            );
        },
        /**
         * Removes a chip from a text's picker with its remove button.
         *
         * @param {string} id the text
         * @param {string} type the chip's ship type
         */
        drop(id, type) {
            const remove = row(id).querySelector(
                `[data-ship-type-id="${type}"] [data-trigger="loaner-picker-remove"]`,
            );
            state.handlers['click:loaner-picker-remove'](remove, { type: 'click', target: remove });
        },
        /**
         * @param {string} id the text
         * @returns {string} the ship types its picker holds, space-separated, with their names
         */
        chips(id) {
            return row(id)
                .querySelectorAll('[data-loaner-picker-chips] [data-ship-type-id]')
                .map(
                    (chip) =>
                        `${chip.dataset.shipTypeId}:${chip.querySelector('span').textContent}`,
                )
                .join(' ');
        },
        /**
         * @param {string} id the text
         * @returns {boolean} whether its editor shows
         */
        editing(id) {
            return !row(id).querySelector('[data-loaner-editor]').hidden;
        },
        /**
         * Answers the oldest pending write as the kernel's section seam does: a success re-renders
         * the sections the write names and then runs its success callback; a failure leaves the page
         * as it is.
         *
         * @param {number} [status] the HTTP status
         * @returns {Promise<any>} the write's options
         */
        async answer(status = 200) {
            const opts = state.writes.shift();
            if (status !== 200) {
                return opts;
            }
            applyWrite(server, opts.url, opts.payload);
            if (opts.refresh) {
                await sections.refresh(opts.refresh);
            }
            if (opts.onSuccess) {
                await opts.onSuccess({});
            }
            return opts;
        },
    };
}

/**
 * @param {string} status the text's state
 * @param {string[]} types the ship types it maps to or its proposal
 * @param {number} [version] its counter
 * @returns {ServerText} the text
 */
function text(status, types, version = 3) {
    return { version, status, types };
}

await test('saving one open editor keeps the other open with its unsaved chips', async () => {
    const p = page('loaner-texts', {
        nautilus: text('CONFIRMED', ['nautilus']),
        polaris: text('CONFIRMED', ['polaris']),
    });
    p.press('nautilus', 'loaner-text-edit');
    p.press('polaris', 'loaner-text-edit');
    p.pick('nautilus', 'carrack');
    p.pick('polaris', 'idris');
    p.drop('polaris', 'polaris');

    p.press('nautilus', 'loaner-text-save');
    await p.answer();

    assert.equal(p.editing('polaris'), true);
    assert.equal(p.chips('polaris'), 'idris:Idris');
    assert.equal(p.editing('nautilus'), false);
    assert.equal(p.chips('nautilus'), 'nautilus:Nautilus carrack:Carrack');
});

await test('an editor whose save failed keeps its chips when another text is saved', async () => {
    const p = page('loaner-texts', {
        nautilus: text('CONFIRMED', ['nautilus']),
        polaris: text('CONFIRMED', ['polaris']),
    });
    p.press('nautilus', 'loaner-text-edit');
    p.press('polaris', 'loaner-text-edit');
    p.pick('nautilus', 'carrack');
    p.pick('polaris', 'idris');

    p.press('nautilus', 'loaner-text-save');
    await p.answer(500);
    p.press('polaris', 'loaner-text-save');
    await p.answer();

    assert.equal(p.editing('nautilus'), true);
    assert.equal(p.chips('nautilus'), 'nautilus:Nautilus carrack:Carrack');
    assert.equal(p.editing('polaris'), false);
});

await test('kept chips are saved against the version they were made against', async () => {
    const server = {
        nautilus: text('CONFIRMED', ['nautilus']),
        polaris: text('CONFIRMED', ['polaris'], 4),
    };
    const p = page('loaner-texts', server);
    p.press('nautilus', 'loaner-text-edit');
    p.press('polaris', 'loaner-text-edit');
    p.pick('nautilus', 'carrack');
    p.pick('polaris', 'idris');
    server.polaris = text('CONFIRMED', ['kraken'], 8);

    p.press('nautilus', 'loaner-text-save');
    await p.answer();
    p.press('polaris', 'loaner-text-save');
    const save = p.state.writes[0];

    assert.equal(save.payload.version, 4);
    assert.equal(Array.from(save.payload.shipTypeIds).join(' '), 'polaris idris');
});

await test('a cancelled editor shows the saved chips again after a refresh', async () => {
    const p = page('loaner-texts', {
        nautilus: text('CONFIRMED', ['nautilus']),
        polaris: text('CONFIRMED', ['polaris']),
    });
    p.press('nautilus', 'loaner-text-edit');
    p.press('polaris', 'loaner-text-edit');
    p.pick('nautilus', 'carrack');
    p.pick('polaris', 'idris');
    p.press('polaris', 'loaner-text-cancel');

    p.press('nautilus', 'loaner-text-save');
    await p.answer();
    p.press('polaris', 'loaner-text-edit');

    assert.equal(p.chips('polaris'), 'polaris:Polaris');
    assert.equal(p.row('polaris').dataset.version, '3');
});

await test('a cancelled editor opens again with the saved chips and no draft', async () => {
    const p = page('loaner-texts', {
        nautilus: text('CONFIRMED', ['nautilus']),
        polaris: text('CONFIRMED', ['polaris']),
    });
    p.press('nautilus', 'loaner-text-edit');
    p.press('polaris', 'loaner-text-edit');
    p.drop('polaris', 'polaris');
    p.pick('polaris', 'idris');
    p.press('polaris', 'loaner-text-cancel');
    p.press('polaris', 'loaner-text-edit');

    assert.equal(p.chips('polaris'), 'polaris:Polaris');

    p.pick('nautilus', 'carrack');
    p.press('nautilus', 'loaner-text-save');
    await p.answer();

    assert.equal(p.editing('polaris'), true);
    assert.equal(p.chips('polaris'), 'polaris:Polaris');
});

await test('cancelling a kept draft returns to the chips and version last rendered', async () => {
    const server = {
        nautilus: text('CONFIRMED', ['nautilus']),
        polaris: text('CONFIRMED', ['polaris'], 4),
    };
    const p = page('loaner-texts', server);
    p.press('nautilus', 'loaner-text-edit');
    p.press('polaris', 'loaner-text-edit');
    p.pick('nautilus', 'carrack');
    p.pick('polaris', 'idris');
    server.polaris = text('CONFIRMED', ['kraken'], 8);
    p.press('nautilus', 'loaner-text-save');
    await p.answer();
    p.press('polaris', 'loaner-text-cancel');
    p.press('polaris', 'loaner-text-edit');

    assert.equal(p.chips('polaris'), 'kraken:Kraken');
    assert.equal(p.row('polaris').dataset.version, '8');
});

await test('ignoring an open text keeps the unsaved chips of the other open texts', async () => {
    const p = page('loaner-revisions', {
        nautilus: text('OPEN', ['nautilus']),
        polaris: text('OPEN', ['polaris']),
    });
    p.pick('polaris', 'idris');

    p.press('nautilus', 'loaner-text-ignore');
    await p.answer();

    assert.equal(p.row('nautilus'), null);
    assert.equal(p.chips('polaris'), 'polaris:Polaris idris:Idris');
});

if (failures > 0) {
    console.error(`${failures} loaner texts test(s) failed`);
    process.exit(1);
}
