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
 * Regression tests for the number fields of a swapped-in fragment (REQ-UI-037): krt-number-input.js
 * runs in a vm context on a German page whose fake DOM queues mutation records until the test
 * delivers them, as a browser does in a later microtask, so a `krt:swapped` handler runs while the
 * records of the swap are still pending.
 */

import assert from 'node:assert/strict';
import vm from 'node:vm';
import { flattenModule } from './flatten-module.mjs';

const SOURCE = flattenModule('kernel/krt-number-input.js', {
    '/js/kernel/krt-i18n.js': 'function krtI18nText(value, key) { return value || key; }',
});

const NUMBER_FIELD = 'input[data-number-input]';
const STANDARD_NUMBER_FIELD = `${NUMBER_FIELD}:not([data-number-input="exact-whole"])`;

let failures = 0;

/** Runs one named case, recording rather than throwing so every case reports. */
function test(name, fn) {
    try {
        fn();
        console.log(`ok - ${name}`);
    } catch (e) {
        failures += 1;
        console.error(`not ok - ${name}\n${e.stack}`);
    }
}

/** An element of the fake DOM: attributes, children and the two selectors the module uses. */
class FakeElement {
    constructor(tag, attributes = {}) {
        this.tag = tag;
        this.attributes = new Map(Object.entries(attributes));
        this.children = [];
    }

    getAttribute(name) {
        return this.attributes.has(name) ? this.attributes.get(name) : null;
    }

    hasAttribute(name) {
        return this.attributes.has(name);
    }

    setAttribute(name, value) {
        this.attributes.set(name, String(value));
    }

    get dataset() {
        return { numberInput: this.getAttribute('data-number-input') ?? undefined };
    }

    matches(selector) {
        const numberField = this.tag === 'input' && this.hasAttribute('data-number-input');
        if (selector === NUMBER_FIELD) {
            return numberField;
        }
        if (selector === STANDARD_NUMBER_FIELD) {
            return numberField && this.getAttribute('data-number-input') !== 'exact-whole';
        }
        throw new Error(`unexpected selector ${selector}`);
    }

    querySelectorAll(selector) {
        return this.children.flatMap((child) => [
            ...(child.matches(selector) ? [child] : []),
            ...child.querySelectorAll(selector),
        ]);
    }
}

/**
 * A text input: its native `value` is the text it shows, starting from the `value` attribute, and
 * its native `valueAsNumber` is NaN, as for every `type="text"` field.
 */
class FakeInput extends FakeElement {
    constructor(attributes) {
        super('input', attributes);
        this.text = this.defaultValue;
        this.selectionStart = null;
        this.validationMessage = '';
    }

    addEventListener() {}

    get defaultValue() {
        return this.getAttribute('value') ?? '';
    }

    get value() {
        return this.text;
    }

    set value(text) {
        this.text = String(text);
    }

    get valueAsNumber() {
        return NaN;
    }

    setCustomValidity(message) {
        this.validationMessage = message;
    }

    setSelectionRange() {}
}

/**
 * Loads the module on a fresh German page. `beforeLoad` runs first, so a `document` listener it
 * registers precedes the module's own listeners in registration order.
 *
 * @param {(document: object) => void} beforeLoad registers listeners ahead of the module
 */
function harness(beforeLoad) {
    const observers = [];
    class FakeMutationObserver {
        constructor(callback) {
            this.callback = callback;
            this.pending = [];
            observers.push(this);
        }

        observe() {}

        takeRecords() {
            return this.pending.splice(0);
        }
    }

    const windowListeners = [];
    const documentListeners = [];
    const body = new FakeElement('body');
    const document = {
        documentElement: { lang: 'de' },
        activeElement: null,
        querySelectorAll: (selector) => body.querySelectorAll(selector),
        addEventListener(type, fn, capture = false) {
            documentListeners.push({ type, fn, capture: capture === true });
        },
    };
    const context = {
        Element: FakeElement,
        HTMLInputElement: FakeInput,
        MutationObserver: FakeMutationObserver,
        document,
        addEventListener(type, fn, capture = false) {
            windowListeners.push({ type, fn, capture: capture === true });
        },
    };
    context.window = context;
    beforeLoad(document);
    vm.createContext(context);
    vm.runInContext(SOURCE, context);

    return {
        /** Inserts a fragment's field into the page and queues its mutation record. */
        insert(field) {
            body.children.push(field);
            observers.forEach((observer) =>
                observer.pending.push({ type: 'childList', target: body, addedNodes: [field] }),
            );
        },
        /** Delivers the queued mutation records, as the browser does in a later microtask. */
        deliverMutations() {
            observers.forEach((observer) => {
                const records = observer.takeRecords();
                if (records.length > 0) {
                    observer.callback(records);
                }
            });
        },
        /**
         * Dispatches `krt:swapped` on `document` along its DOM path: the capture listeners of
         * `window` first, then the listeners of `document`.
         */
        swapped() {
            const event = { type: 'krt:swapped', detail: { container: body } };
            windowListeners
                .filter((listener) => listener.type === event.type && listener.capture)
                .forEach((listener) => listener.fn(event));
            documentListeners
                .filter((listener) => listener.type === event.type)
                .forEach((listener) => listener.fn(event));
        },
    };
}

/**
 * Reads the text a field shows, past the canonical `value` of an enhanced field.
 *
 * @param {FakeInput} field the field
 * @returns {string} the shown text
 */
function shown(field) {
    return Object.getOwnPropertyDescriptor(FakeInput.prototype, 'value').get.call(field);
}

test('a krt:swapped handler that sets a decimal in a swapped-in field keeps it', () => {
    const field = new FakeInput({ 'data-number-input': '', step: '0.001', min: '0' });
    const h = harness((document) =>
        document.addEventListener('krt:swapped', () => {
            field.value = '0.290';
        }),
    );
    h.insert(field);

    h.swapped();
    assert.equal(field.value, '0.29');
    assert.equal(shown(field), '0,29');

    h.deliverMutations();
    assert.equal(field.value, '0.29', 'the later observer delivery keeps the value');
    assert.equal(shown(field), '0,29');
});

test('a krt:swapped handler reads the number of a swapped-in field', () => {
    const field = new FakeInput({ 'data-number-input': '', value: '1500000' });
    let read = NaN;
    const h = harness((document) =>
        document.addEventListener('krt:swapped', () => {
            read = field.valueAsNumber;
        }),
    );
    h.insert(field);

    h.swapped();
    assert.equal(read, 1500000);
    assert.equal(shown(field), '1.500.000');
});

test('only ungrouped whole fields treat either separator as a decimal point', () => {
    const fields = { 'data-number-input': 'exact-whole', 'data-number-allow-zero': '' };
    const grouped = new FakeInput(fields);
    const plain = new FakeInput({ ...fields, 'data-number-ungrouped': '' });
    const h = harness(() => {});
    h.insert(grouped);
    h.insert(plain);
    h.swapped();

    grouped.value = '1.500';
    assert.equal(grouped.value, '1500');
    assert.equal(shown(grouped), '1.500');
    assert.ok(Number.isNaN(grouped.valueAsNumber));
    grouped.value = '9007199254740993';
    assert.equal(grouped.value, '9007199254740993');
    assert.ok(Number.isNaN(grouped.valueAsNumber));
    for (const text of ['1.500', '1,500', '5%', '1,0.0', '1,', '5.00000000000000001']) {
        plain.value = text;
        assert.equal(shown(plain), text);
        assert.equal(plain.value, '');
        assert.ok(Number.isNaN(plain.valueAsNumber));
        assert.ok(plain.validationMessage);
    }
    for (const text of ['05.00', '5,0', '5']) {
        plain.value = text;
        assert.equal(plain.value, '5');
        assert.equal(plain.valueAsNumber, 5);
        assert.equal(shown(plain), '5');
        assert.equal(plain.validationMessage, '');
    }
});

test('ungrouped whole fields expose only exact numbers and validate numeric assignments', () => {
    const field = new FakeInput({
        'data-number-input': 'exact-whole',
        'data-number-ungrouped': '',
        'data-number-allow-zero': '',
    });
    const h = harness(() => {});
    h.insert(field);
    h.swapped();

    assert.ok(Number.isNaN(field.valueAsNumber));
    field.valueAsNumber = 0;
    assert.equal(field.value, '0');
    assert.equal(field.valueAsNumber, 0);
    field.valueAsNumber = 1.5;
    assert.equal(shown(field), '1.5');
    assert.ok(field.validationMessage);
    assert.ok(Number.isNaN(field.valueAsNumber));
    field.value = '9007199254740993';
    assert.ok(Number.isNaN(field.valueAsNumber));
    assert.equal(field.value, '9007199254740993');
    field.valueAsNumber = NaN;
    assert.equal(shown(field), '');
    assert.equal(field.validationMessage, '');
});

if (failures > 0) {
    console.error(`${failures} failed`);
    process.exit(1);
}
