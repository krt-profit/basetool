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
 * Tests of the starmap page's list, notes and sheet (REQ-MAP-013, REQ-MAP-025, REQ-MAP-032): every
 * place is a button that names its kind and mark, a missing system says so instead of looking
 * empty, a note is written once, and the sheet follows click, key and drag.
 */

import assert from 'node:assert/strict';
import vm from 'node:vm';
import { flattenModule } from './flatten-module.mjs';

/** A text the tests can tell apart: its key and its placeholder. */
const TEXTS = new Proxy({}, { get: (_target, key) => `${String(key)}{0}` });

const page = { activeElement: null };
const context = vm.createContext({
    window: { krtMapI18n: TEXTS, krtI18nText: (value) => value },
    document: page,
});

/**
 * Loads a module of the starmap and hands out what the tests name.
 *
 * @param {string} entry the module below `starmap/`
 * @param {string[]} names the names to hand out
 * @returns {Record<string, any>} the exports
 */
function load(entry, names) {
    const source = flattenModule(`starmap/${entry}`);
    return vm.runInContext(`(() => { ${source}\nreturn { ${names.join(', ')} }; })()`, context);
}

const { renderPlaceList, listHeading, renderNotes, StarmapModel } = load('starmap-notes.js', [
    'renderPlaceList',
    'listHeading',
    'renderNotes',
    'StarmapModel',
]);

/** An element that keeps its markup and counts how often it was written. */
class FakeRegion {
    constructor() {
        this.dataset = {};
        this.attributes = {};
        this.writes = 0;
        this.markup = '';
    }

    set innerHTML(value) {
        this.writes += 1;
        this.markup = String(value);
    }

    set textContent(value) {
        this.writes += 1;
        this.markup = value;
    }

    setAttribute(name, value) {
        this.attributes[name] = value;
    }

    querySelectorAll() {
        return [];
    }
}

/** Builds the model of one loaded system with a planet, two places and one system to come. */
function model() {
    const under = new StarmapModel();
    under.setOverview({
        systems: [
            { id: 'pyro', name: 'Pyro', counts: [] },
            {
                id: 'stanton',
                name: 'Stanton',
                counts: [{ kind: 'STATION', count: 1, shownAtFirst: 1 }],
            },
        ],
        connections: [],
    });
    under.setSystem({
        id: 'stanton',
        checksum: 'a',
        tones: { hurston: 'hurston' },
        objects: [
            {
                id: 'hurston',
                name: 'Hurston',
                kind: 'CELESTIAL_BODY',
                body: 'PLANET',
                shownAtFirst: true,
            },
            {
                id: 'lorville',
                name: '<Lorville>',
                kind: 'LANDING_ZONE',
                bodyId: 'hurston',
                shownAtFirst: true,
            },
            {
                id: 'lost',
                name: 'Lost',
                kind: 'OUTPOST',
                mark: 'POSITION_UNKNOWN',
                shownAtFirst: true,
            },
        ],
    });
    return under;
}

/** Renders the list and returns its markup. */
function list(state) {
    const target = new FakeRegion();
    renderPlaceList(target, { model: model(), focus: null, selected: null, ...state });
    return target;
}

{
    const overview = list({ loading: 'ready' }).markup;
    assert.match(overview, /data-map-id="stanton"/);
    assert.match(overview, /data-map-id="pyro"/);

    const lists = [{ title: 'Way', rows: [{ id: 'lorville', name: 'Lorville', detail: '4 min' }] }];
    const layered = list({ focus: 'pyro', loading: 'ready', lists }).markup;
    assert.match(layered, /Way.*data-map-id="lorville".*krt-map-landing.*4 min.*empty/s);

    const system = list({ focus: 'stanton', selected: 'lorville', loading: 'ready' });
    assert.equal(system.attributes['aria-busy'], 'false');
    assert.match(system.markup, /&lt;Lorville&gt;/, 'a name is escaped');
    assert.match(system.markup, /is-active" data-map-id="lorville" aria-current="true"/);
    assert.equal((system.markup.match(/aria-current/g) || []).length, 1);
    assert.match(system.markup, /kind\.OUTPOST\{0\} · mark\.POSITION_UNKNOWN/);
    assert.match(system.markup, /data-map-tone="hurston"/);
    const turned = list({ focus: 'stanton', loading: 'ready', behind: new Set(['lorville']) });
    assert.match(turned.markup, /kind\.LANDING_ZONE\{0\} · behind\{0\}/);
    assert.equal(turned.markup.match(/behind/g).length, 1);
    assert.equal(
        (system.markup.match(/<button type="button"/g) || []).length,
        4,
        'the system, the body and both places are reachable by keyboard',
    );
}

{
    const waiting = list({ focus: 'pyro', loading: 'waiting' });
    assert.equal(waiting.attributes['aria-busy'], 'true');
    assert.match(waiting.markup, /loadingPyro/);
    assert.doesNotMatch(waiting.markup, /empty\{0\}/, 'a missing system never looks empty');
    assert.match(list({ focus: 'pyro', loading: 'failed' }).markup, /failedPyro/);
    assert.match(list({ focus: 'pyro', loading: 'ready' }).markup, /empty\{0\}/);
    assert.match(list({ loading: 'failed' }).markup, /failedAll/);
}

{
    const under = model();
    assert.equal(listHeading({ model: under, focus: null }), 'overview{0}');
    assert.equal(listHeading({ model: under, focus: 'hurston' }), 'Hurston · place{0}');
    assert.equal(listHeading({ model: under, focus: 'pyro' }), 'Pyro · places0');
}

{
    const regions = { status: new FakeRegion(), alerts: new FakeRegion() };
    const states = { loading: ['pyro'], failed: ['stanton'] };
    const loader = { overview: 'ready', in: (state) => states[state] };
    renderNotes(regions, loader, model(), []);
    assert.match(regions.status.markup, /loadingPyro/);
    assert.match(regions.alerts.markup, /failedStanton.*data-map-retry="stanton"/s);
    renderNotes(regions, loader, model(), []);
    assert.equal(regions.status.writes, 1, 'an unchanged note is not announced again');
    assert.equal(regions.alerts.writes, 1);
    states.loading = [];
    states.failed = [];
    renderNotes(regions, loader, model(), []);
    assert.equal(regions.status.markup, '');
    assert.equal(regions.alerts.markup, '');
    renderNotes(regions, { overview: 'failed', in: () => [] }, model(), []);
    assert.match(regions.alerts.markup, /failedAll.*data-map-retry="all"/s);
}

{
    const { mapText } = load('starmap-text.js', ['mapText']);
    assert.equal(mapText('failed', "$& and $'"), "failed$& and $'", 'a name is taken as it is');
}

const { updateRegion, krtHtml } = load('starmap-region.js', ['updateRegion', 'krtHtml']);

{
    const focused = [];
    const button = (dataset, current = false, waits = false) => ({
        dataset,
        getAttribute: () => String(waits),
        hasAttribute: () => current,
        focus: () => focused.push(dataset),
    });
    const region = new FakeRegion();
    region.contains = (el) => el === page.activeElement;
    region.querySelectorAll = (selector) =>
        region.buttons.filter(({ tag = 'button' }) => selector.includes(tag));

    page.activeElement = button({ mapId: 'hurston' });
    region.buttons = [button({ mapId: 'sun' }), button({ mapId: 'hurston' })];
    assert.equal(updateRegion(region, krtHtml`<p>a</p>`), true);
    assert.deepEqual(focused.pop(), { mapId: 'hurston' }, 'the focus stays on the same entry');
    assert.equal(updateRegion(region, krtHtml`<p>a</p>`), false);
    assert.equal(region.writes, 1, 'the same markup is not written again');

    region.buttons = [button({ mapId: 'sun' }), button({ mapId: 'arial' }, true)];
    updateRegion(region, krtHtml`<p>b</p>`);
    assert.deepEqual(focused.pop(), { mapId: 'arial' }, 'else it goes to the current entry');

    page.activeElement = button({ detailsTitle: '' });
    region.buttons = [
        button({ detailsClose: '' }),
        { ...button({ detailsTitle: '' }), tag: '[tabindex]' },
    ];
    updateRegion(region, krtHtml`<h2>a</h2>`);
    assert.deepEqual(focused.pop(), { detailsTitle: '' }, 'a heading keeps it like a button');

    const [more, row] = [{ more: 'items' }, { firstNew: 'items' }];
    page.activeElement = button(more);
    region.buttons = [button(row), button(more)];
    updateRegion(region, krtHtml`<p>d</p>`);
    assert.deepEqual(focused.pop(), more, 'a button nobody pressed keeps the focus');
    page.activeElement = button(more, false, true);
    updateRegion(region, krtHtml`<p>e</p>`);
    assert.deepEqual(focused.pop(), row, 'one that waited hands it to the first new row');
    region.buttons = [button({ firstNew: 'other' }), button(more)];
    updateRegion(region, krtHtml`<p>f</p>`);
    assert.deepEqual(focused.pop(), more, 'or keeps it when the reading failed');
    region.buttons = [button({ mapId: 'link' })];
    region.hasAttribute = (name) => name === 'tabindex';
    region.focus = () => focused.push('region');
    updateRegion(region, krtHtml`<p>g</p>`);
    assert.equal(focused.pop(), 'region', 'or gives it to the new content');

    page.activeElement = null;
    updateRegion(region, krtHtml`<p>c</p>`);
    assert.equal(focused.length, 0, 'a focus elsewhere is left alone');
}

const { bindSheet, nearestHeight, steppedHeight, lowerFullSheet, raiseSheet } = load(
    'starmap-sheet.js',
    ['bindSheet', 'nearestHeight', 'steppedHeight', 'lowerFullSheet', 'raiseSheet'],
);

/** Builds a sheet 300 px high on a page of 600 px. */
function sheet() {
    const listeners = {};
    const grip = {
        focused: 0,
        focus() {
            this.focused += 1;
        },
        addEventListener: (type, listener) => {
            listeners[type] = listener;
        },
        setPointerCapture: () => {},
    };
    const panel = {
        dataset: { sheet: 'half' },
        scrollTop: 120,
        offsetHeight: 300,
        querySelector: () => grip,
        style: {
            setProperty: (_name, value) => {
                panel.offsetHeight = parseFloat(value);
            },
            removeProperty: () => {},
        },
    };
    const inside = {};
    bindSheet({ offsetHeight: 600 }, panel, { contains: (el) => el === inside });
    const fire = (type, event = {}) =>
        listeners[type]({ preventDefault: () => {}, pointerId: 1, ...event });
    return { grip, panel, inside, fire };
}

{
    assert.equal(nearestHeight(0.1), 'peek');
    assert.equal(nearestHeight(0.6), 'half');
    assert.equal(nearestHeight(0.75), 'full');
    assert.equal(steppedHeight('full', 'next'), 'peek');
    assert.equal(steppedHeight('full', 'up'), 'full');
    assert.equal(steppedHeight('half', 'down'), 'peek');
}

{
    const h = sheet();
    page.activeElement = h.inside;
    h.fire('click');
    assert.equal(h.panel.dataset.sheet, 'full');
    assert.equal(h.grip.focused, 1, 'the focus leaves the hidden parts of the map');
    h.fire('keydown', { key: 'ArrowDown' });
    assert.equal(h.panel.dataset.sheet, 'half');
    h.fire('keydown', { key: 'Tab' });
    assert.equal(h.panel.dataset.sheet, 'half');
    assert.equal(h.panel.scrollTop, 120, 'an open sheet keeps its place');
    h.fire('keydown', { key: 'ArrowDown' });
    assert.equal(h.panel.dataset.sheet, 'peek');
    assert.equal(h.panel.scrollTop, 0, 'a sheet that shows only its head shows the top of it');
}

{
    const h = sheet();
    page.activeElement = null;
    h.fire('pointerdown', { clientY: 300 });
    h.fire('pointermove', { clientY: 140 });
    h.fire('pointerup');
    assert.equal(h.panel.dataset.sheet, 'full', 'the sheet settles at the nearest height');
    h.fire('click', { detail: 1 });
    assert.equal(h.panel.dataset.sheet, 'full', 'the click that ends a drag does not step');
    h.fire('pointerdown', { clientY: 300 });
    h.fire('pointermove', { clientY: 298 });
    h.fire('pointerup');
    h.fire('click', { detail: 1 });
    assert.equal(h.panel.dataset.sheet, 'peek', 'a press without a drag steps');
    h.panel.dataset.sheet = 'full';
    lowerFullSheet(h.panel);
    assert.equal(h.panel.dataset.sheet, 'half');
    raiseSheet(h.panel);
    assert.equal(h.panel.dataset.sheet, 'half');
    h.panel.dataset.sheet = 'peek';
    raiseSheet(h.panel);
    assert.equal(h.panel.dataset.sheet, 'half');
}

{
    const h = sheet();
    h.fire('pointerdown', { clientY: 300 });
    h.fire('pointermove', { clientY: 140 });
    h.fire('pointerup');
    h.fire('click', { detail: 0 });
    assert.equal(h.panel.dataset.sheet, 'peek', 'Enter after a drag without a click steps');
}

{
    const { SidePanels } = load('starmap-panels.js', ['SidePanels']);
    const focused = [];
    const target = (name, extra = {}) => ({ focus: () => focused.push(name), ...extra });
    const row = target('row', { dataset: { mapId: 'lorville' }, offsetParent: {} });
    const panel = (hidden) => ({
        hidden,
        dataset: {},
        offsetParent: {},
        querySelector: () => ({ addEventListener() {}, setPointerCapture() {} }),
        querySelectorAll: () => [row],
        contains: (element) => element.within === panels.parts[hidden ? 'details' : 'list'],
    });
    const parts = {
        page: {},
        stage: {},
        canvas: target('canvas'),
        list: panel(false),
        details: panel(true),
    };
    const [inList, inDetails] = [{ within: parts.list }, { within: parts.details }];
    page.getElementById = () => target('title');
    const panels = new SidePanels(parts);

    page.activeElement = inList;
    panels.follow('lorville');
    assert.equal(parts.details.hidden, false);
    assert.equal(panels.front, parts.details);
    assert.deepEqual(focused, [], 'beside the details the list keeps the focus');
    page.activeElement = inDetails;
    panels.follow(null);
    assert.equal(panels.front, parts.list);
    assert.equal(focused.pop(), 'row', 'closing goes back to the row of the place');

    page.activeElement = inList;
    parts.list.offsetParent = null;
    panels.follow('lorville');
    assert.equal(focused.pop(), 'title', 'details in place of the list take the focus');
    page.activeElement = inDetails;
    row.offsetParent = null;
    panels.follow(null);
    assert.equal(focused.pop(), 'canvas', 'without a row the map takes it');

    page.activeElement = {};
    panels.follow('lorville');
    panels.follow(null);
    assert.deepEqual(focused, [], 'a focus elsewhere stays');
}
