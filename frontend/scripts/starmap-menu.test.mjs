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
 * Tests of the map menu (REQ-MAP-031, REQ-UI-017): its button names the current view, the choices are
 * heard and remembered, and a browser without storage still shows the map.
 */

import assert from 'node:assert/strict';
import vm from 'node:vm';
import { flattenModule } from './flatten-module.mjs';
import { TEXTS } from './starmap-dictionary.mjs';

/** An element that knows the parts a test gives it and keeps what is set on it. */
class FakeElement {
    constructor(parts = {}, dataset = {}) {
        this.parts = parts;
        this.dataset = dataset;
        this.attributes = {};
        this.listeners = {};
        this.hidden = false;
        this.innerHTML = '';
        this.focused = 0;
    }

    querySelector(selector) {
        return this.parts[selector];
    }

    querySelectorAll() {
        return [];
    }

    addEventListener(type, listener) {
        this.listeners[type] = listener;
    }

    setAttribute(name, value) {
        this.attributes[name] = value;
    }

    hasAttribute(name) {
        return name in this.attributes;
    }

    contains(el) {
        return el === this || Object.values(this.parts).includes(el);
    }

    closest() {
        return this;
    }

    focus() {
        this.focused += 1;
    }
}

const page = new FakeElement();
const context = vm.createContext({
    window: {
        addEventListener() {},
        krtMapI18n: TEXTS,
        krtI18nText: (value) => value,
    },
    document: page,
    HTMLElement: FakeElement,
});
const source = flattenModule(['starmap/starmap-menu.js', 'starmap/starmap-choices.js']);
const { renderMenu, bindMenu, readChoices, storeChoices } = vm.runInContext(
    `(() => { ${source}\nreturn { renderMenu, bindMenu, readChoices, storeChoices }; })()`,
    context,
);

/** Builds the menu as the template renders it, closed. */
function menu() {
    const parts = {
        '[aria-controls]': new FakeElement(),
        '.map-menu__panel': new FakeElement(),
        '[data-map-view-name]': new FakeElement(),
        '[data-map-views]': new FakeElement(),
        '[data-map-layers-title]': new FakeElement(),
        '[data-map-layers]': new FakeElement(),
        '[data-map-stars]': new FakeElement(),
    };
    parts['.map-menu__panel'].hidden = true;
    return { parts, root: new FakeElement(parts) };
}

{
    const { parts, root } = menu();
    const state = { views: ['top', 'schema'], view: 'schema', layers: [], stars: true };
    renderMenu(root, state);
    assert.equal(parts['[data-map-view-name]'].textContent, 'view.schema{0}');
    assert.match(parts['[aria-controls]'].attributes['aria-label'], /^menuview\.schema/);
    assert.match(
        parts['[data-map-views]'].innerHTML.toString(),
        /data-map-view="top" aria-pressed="false".*data-map-view="schema" aria-pressed="true"/,
    );
    assert.equal(parts['[data-map-layers-title]'].hidden, true, 'no layer, no heading');
    assert.equal(parts['[data-map-stars]'].checked, true);
    renderMenu(root, {
        ...state,
        layers: [
            { id: 'own', name: '<b>', on: true },
            { id: 'unit', name: 'Unit', on: false },
        ],
    });
    assert.equal(parts['[data-map-layers-title]'].hidden, false);
    const switches = String(parts['[data-map-layers]'].innerHTML);
    assert.match(switches, /data-map-layer="own" checked><span>&lt;b&gt;</);
    assert.match(switches, /data-map-layer="unit"><span>Unit/);
}

{
    const { parts, root } = menu();
    const heard = [];
    bindMenu(root, {
        onView: (view) => heard.push(view),
        onLayer: (id, on) => heard.push([id, on]),
        onStars: (on) => heard.push(['stars', on]),
    });
    const button = parts['[aria-controls]'];
    const panel = parts['.map-menu__panel'];
    button.listeners.click();
    assert.equal(panel.hidden, false);
    assert.equal(button.attributes['aria-expanded'], 'true');
    panel.listeners.click({ target: new FakeElement({}, { mapView: 'schema' }) });
    const layer = new FakeElement({}, { mapLayer: 'own' });
    layer.checked = false;
    panel.listeners.change({ target: layer });
    const stars = new FakeElement();
    stars.attributes['data-map-stars'] = '';
    stars.checked = false;
    panel.listeners.change({ target: stars });
    assert.deepEqual(heard, ['schema', ['own', false], ['stars', false]]);
    page.listeners.pointerdown({ target: panel });
    assert.equal(panel.hidden, false, 'a choice leaves the menu open');
    let claimed = 0;
    root.listeners.keydown({ key: 'Escape', preventDefault: () => (claimed += 1) });
    assert.equal(claimed, 1, 'the page leaves this Escape to the menu');
    assert.equal(panel.hidden, true);
    assert.equal(button.focused, 1, 'Escape gives the focus back');
    button.listeners.click();
    page.listeners.pointerdown({ target: new FakeElement() });
    assert.equal(panel.hidden, true, 'a click outside closes it');
}

{
    const kept = {};
    const storage = () => ({
        getItem: (key) => kept[key] ?? null,
        setItem: (key, value) => {
            kept[key] = value;
        },
    });
    const same = (actual, expected) =>
        assert.equal(JSON.stringify(actual), JSON.stringify(expected));
    const noFilter = { kinds: {}, equipment: [] };
    const measure = { ship: null, avoid: false };
    const first = { view: null, layers: {}, stars: true, filter: noFilter, measure };
    same(readChoices(storage), first);
    const chosen = {
        view: 'schema',
        layers: { own: false },
        stars: false,
        filter: noFilter,
        measure: { ship: { own: null, type: 'gladius', drive: null }, avoid: true },
    };
    storeChoices(storage, chosen);
    same(readChoices(storage), chosen);
    kept.starmap_choices = '{"view":7,"layers":{"own":"yes"},"stars":"no"}';
    same(readChoices(storage), first);
    kept.starmap_choices = '{"measure":{"ship":{"own":"a","type":"b"},"avoid":1}}';
    same(readChoices(storage), first);
    kept.starmap_choices = 'null';
    same(readChoices(storage), first);
    kept.starmap_choices = '{';
    same(readChoices(storage), first);
    const refused = () => {
        throw new Error('denied');
    };
    same(readChoices(refused), first);
    assert.doesNotThrow(() => storeChoices(refused, chosen));
}
