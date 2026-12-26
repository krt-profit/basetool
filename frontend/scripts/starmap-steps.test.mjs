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
 * Tests of the starmap page as a whole (REQ-MAP-013, REQ-MAP-025, REQ-MAP-027): what a key, a wheel
 * or a click changes in map, list and breadcrumb, and what a screen reader hears of it.
 */

import assert from 'node:assert/strict';
import vm from 'node:vm';
import { FakeElement, fakePage } from './fake-page.mjs';
import { flattenModule } from './flatten-module.mjs';
import { TEXTS } from './starmap-dictionary.mjs';

const source = flattenModule('starmap/starmap.js', {
    '/js/kernel/krt-fetch.js': 'const krtFetch = window.krtFetch;',
    '/js/kernel/krt-catalog-search.js': '',
    '/js/kernel/krt-live-sync.js': 'const krtLiveSync = window.liveSync;',
    '/js/kernel/krt-combobox-sources.js': 'const krtComboboxRemoteSources = window.goodSources;',
    '/js/kernel/krt-searchable-select.js': 'const krtSearchableSelect = window.offerGoods;',
    '/js/starmap/starmap-globe-loader.js':
        'const offersGlobe = () => window.loadGlobe !== null; const loadGlobe = () => window.loadGlobe();',
});

/** The map area of the page, in pixels. */
const AREA = { width: 1000, height: 800 };

/** The height of a row of the place list, in pixels. */
const ROW_HEIGHT = 48;

/** An element that finds the parts it is given and stacks the rows of its markup. */
class PagePart extends FakeElement {
    constructor(id = '', parts = {}) {
        super(id);
        this.parts = parts;
        this.markup = '';
        this.scrollTop = 0;
        this.style = { setProperty() {}, removeProperty() {} };
        this.classes = new Set();
        this.classList = {
            toggle: (name, on) => (on ? this.classes.add(name) : this.classes.delete(name)),
        };
        this.focused = 0;
        this.clientWidth = AREA.width;
        this.clientHeight = AREA.height;
    }

    set innerHTML(value) {
        this.markup = String(value);
    }

    set textContent(value) {
        this.markup = value;
    }

    get textContent() {
        return this.markup ?? '';
    }

    querySelector(selector) {
        if (selector === '[aria-current]' && /aria-current/.test(this.markup)) {
            return { getBoundingClientRect: () => this.currentRow(), focus() {} };
        }
        return this.parts[selector] ?? null;
    }

    focus() {
        this.focused += 1;
    }

    append(child) {
        this.markup += child.markup;
    }

    getContext() {
        return null;
    }

    toDataURL() {
        return '';
    }

    toggleAttribute() {}

    setPointerCapture() {}

    getBoundingClientRect() {
        return { left: 0, top: 0, right: 0, bottom: this.clientHeight };
    }

    /** Tells where the row of the chosen object stands on screen. */
    currentRow() {
        const [before] = this.markup.split('aria-current');
        const index = before.match(/data-map-id/g).length - 1;
        const top = index * ROW_HEIGHT - this.scrollTop;
        return { top, bottom: top + ROW_HEIGHT };
    }
}

/** One object of an answer at a position in kilometres. */
function object(id, kind, [x, y, z], extra = {}) {
    return {
        id,
        name: id,
        kind,
        position: { x: x * 1000, y: y * 1000, z: z * 1000 },
        drawn: true,
        shownAtFirst: true,
        ...extra,
    };
}

/** The longest a member waits without noticing, in milliseconds. */
const MOMENT = 1000;

const TWINS = ['twin-a', 'twin-b', 'twin-c'];

const SYSTEM = {
    id: 'stanton',
    checksum: 'a',
    tones: {},
    objects: [
        object('sun', 'CELESTIAL_BODY', [0, 0, 0], { body: 'STAR' }),
        object('hurston', 'CELESTIAL_BODY', [10_000_000, 0, 0], { body: 'PLANET', radius: 1e6 }),
        object('lorville', 'STATION', [10_000_500, 0, 900], {
            bodyId: 'hurston',
            uexNames: [{ name: 'Lorville', code: 'LORV-01', nickname: null }],
            terminals: [{ id: 't1', name: 'TDD - Trade and Development' }],
        }),
        object('derelict', 'INSTALLATION', [10_000_900, 300, 0], {
            bodyId: 'hurston',
            shownAtFirst: false,
            nameDe: 'Verlassene Außenstelle',
        }),
        ...TWINS.map((id) => object(id, 'OUTPOST', [0, -20_000_000, 0])),
    ],
};

const OVERVIEW = {
    systems: [
        {
            id: 'stanton',
            name: 'Stanton',
            checksum: 'a',
            counts: [{ kind: 'STATION', count: 4, shownAtFirst: 4 }],
        },
    ],
    connections: [],
};

/** Waits until every promise that is due has run. */
const settle = () => new Promise((resolve) => setImmediate(resolve));

/** Names what a read of a place asks for: the place, then the part below it. */
function placeRead(url) {
    const { pathname, searchParams } = new URL(url, 'https://map.test');
    return [searchParams.get('id'), ...pathname.split('/').slice(3)].join('/');
}

/** Opens the page over one system and hands out its parts and what a member does with them. */
async function open({
    readSystem = () => Promise.resolve(SYSTEM),
    readPlace = () => Promise.resolve({}),
    readStock = () => Promise.resolve({ entries: 0, sections: [] }),
    readMatches = () => Promise.resolve({ sections: [] }),
    goodSources = {},
    loadGlobe = null,
    stored = null,
    onStore = () => {},
    address = '',
    readObject = (id) =>
        SYSTEM.objects.some((object) => object.id === id)
            ? Promise.resolve({ id, systemId: 'stanton' })
            : Promise.reject(Object.assign(new Error('missing'), { status: 404 })),
    overview = () => OVERVIEW,
} = {}) {
    const { document, globals } = fakePage({ path: '/starmap', search: address });
    const returning = new Map();
    document.hidden = false;
    globals.window.addEventListener = (type, listen) => returning.set(type, listen);
    document.addEventListener = (type, listen) => returning.set(type, listen);
    const menu = Object.fromEntries(
        [
            '[aria-controls]',
            '.map-menu__panel',
            '[data-map-view-name]',
            '[data-map-views]',
            '[data-map-layers-title]',
            '[data-map-layers]',
            '[data-map-stars]',
        ].map((selector) => [selector, new PagePart(selector)]),
    );
    const filter = Object.fromEntries(
        [
            '[aria-controls]',
            '.map-menu__panel',
            '[data-map-filter-count]',
            '[data-map-equipment]',
            '[data-map-kinds]',
            '[data-map-with-stock]',
            '[data-map-stock-hint]',
        ].map((selector) => [selector, new PagePart(selector)]),
    );
    const stockSwitches = ['stock-own', 'stock-unit'].map((mapLayer) =>
        Object.assign(new PagePart(mapLayer), { dataset: { mapLayer } }),
    );
    const sides = ['BUY', 'SELL'].map((value) =>
        Object.assign(new PagePart(value), { value, checked: value === 'BUY', disabled: false }),
    );
    const picked = { value: '', label: '' };
    const priced = { value: '', label: '' };
    const drawing = new PagePart('drawing');
    const observers = [];
    const elements = {
        'starmap-menu': new PagePart('starmap-menu', menu),
        'starmap-filter': Object.assign(new PagePart('starmap-filter', filter), {
            querySelectorAll: () => stockSwitches,
        }),
        'starmap-sides': Object.assign(new PagePart('starmap-sides'), {
            querySelectorAll: () => sides,
        }),
        'starmap-canvas': new PagePart('starmap-canvas', {
            '.map-starfield': new PagePart('stars'),
            '[data-map-surfaces]': new PagePart('surfaces'),
            '[data-map-scene]': drawing,
        }),
    };
    const element = (id) => (elements[id] ??= new PagePart(id));
    document.getElementById = element;
    document.documentElement = { lang: 'de' };
    document.createElement = () => new PagePart();
    document.createElementNS = () => new PagePart();
    element('starmap-details').hidden = true;
    element('starmap-updates').hidden = true;
    element('starmap').dataset.hangarTopic = 'hangar:me';
    element('starmap-places').dataset.sheet = 'half';
    element('starmap-details').dataset.sheet = 'half';
    /** The history of the browser: the addresses, the last one on screen. */
    const visited = [address];
    const { location } = globals.window;
    const goTo = (url) => {
        location.search = url.slice(location.pathname.length);
        visited[visited.length - 1] = location.search;
    };
    const rooms = new Map();
    const waiting = { frames: [], timers: new Map(), started: 0 };
    const motion = { reduced: true };
    /** @type {string[]} */
    const asked = [];
    Object.assign(globals.window, {
        krtMapI18n: TEXTS,
        krtI18nText: (value) => value,
        krtFetch: {
            getJson: (url) => {
                asked.push(url);
                return url.endsWith('/overview')
                    ? Promise.resolve(overview())
                    : url.includes('/objects?')
                      ? readObject(url.split('/objects?id=')[1])
                      : url.includes('/matches/')
                        ? readMatches(url.split('/matches/')[1])
                        : url.includes('/places')
                          ? (url.includes('/stock') ? readStock : readPlace)(placeRead(url))
                          : readSystem(url);
            },
        },
        history: {
            pushState: (_state, _title, url) => {
                visited.push('');
                goTo(url);
            },
            replaceState: (_state, _title, url) => goTo(url),
        },
        liveSync: { subscribe: (topic, handlers) => rooms.set(topic, handlers) },
        requestAnimationFrame: (step) => waiting.frames.push(step),
        cancelAnimationFrame: () => {},
        getComputedStyle: () => ({ getPropertyValue: () => '#808080' }),
        matchMedia: (query) => ({ matches: motion.reduced && query.includes('reduced-motion') }),
        setTimeout: (run, delay = 0) => {
            waiting.started += 1;
            waiting.timers.set(waiting.started, { run, delay });
            return waiting.started;
        },
        clearTimeout: (id) => waiting.timers.delete(id),
        localStorage: {
            getItem: () => JSON.stringify(stored),
            setItem: (_key, value) => onStore(JSON.parse(value)),
        },
        loadGlobe,
        goodSources,
        offerGoods: (select, { remoteSource }) => {
            const held = select.id === 'starmap-good' ? picked : priced;
            select.searchGoods = remoteSource;
            select.krtCombobox = {
                setValue: (value, label = '') =>
                    Object.assign(
                        held,
                        value && label ? { value, label } : { value: '', label: '' },
                    ),
                selection: () => ({ ...held }),
            };
        },
    });
    const clock = { now: 0 };
    const context = vm.createContext({
        ...globals,
        performance: { now: () => clock.now },
        URLSearchParams,
        HTMLElement: FakeElement,
        ResizeObserver: class {
            constructor(run) {
                this.run = run;
            }

            observe() {
                observers.push(this.run);
                this.run();
            }
        },
    });
    vm.runInContext(`(() => { ${source} })()`, context);
    /** Runs the timers whose time comes within some milliseconds. */
    const elapse = (within) => {
        for (const [id, { run, delay }] of [...waiting.timers]) {
            if (delay <= within && waiting.timers.delete(id)) run();
        }
    };
    /** Lets loading, frames and short timers finish. */
    const rest = async () => {
        for (let round = 0; round < 6; round++) {
            await settle();
            for (const step of waiting.frames.splice(0)) step(clock.now);
            elapse(MOMENT);
        }
    };
    await rest();
    const canvas = element('starmap-canvas');
    /** Clicks within a region on an element that carries data attributes. */
    const clickOn = async (region, dataset) => {
        const target = new PagePart();
        target.dataset = dataset;
        const names = Object.keys(dataset).map(
            (key) => `[data-${key.replace(/[A-Z]/g, (letter) => `-${letter.toLowerCase()}`)}]`,
        );
        target.closest = (selector) =>
            selector.split(',').some((one) => names.includes(one.trim())) ? target : null;
        region.fire('click', { target });
        await rest();
    };
    const click = (id, dataset) => clickOn(element(id), dataset);
    const pressView = (view) => {
        const target = new PagePart();
        target.dataset = { mapView: view };
        target.closest = () => target;
        menu['.map-menu__panel'].fire('click', { target });
    };
    const spin = (deltaY, [clientX, clientY]) => {
        clock.now += 1000;
        canvas.fire('wheel', { deltaY, deltaMode: 0, clientX, clientY });
        for (const step of waiting.frames.splice(0)) step(clock.now);
    };
    /** Gives the map area another size, as the browser does when a panel opens beside it. */
    const resize = async (width, height) => {
        [canvas.clientWidth, canvas.clientHeight] = [width, height];
        for (const run of observers) run();
        await rest();
    };
    return {
        resize,
        visited,
        /** Goes one step back in the history of the browser. */
        back: async () => {
            visited.pop();
            location.search = visited.at(-1);
            returning.get('popstate')();
            await rest();
        },
        /** Tells the page that others changed something, and waits until it has followed. */
        changed: async (topic, sections) => {
            rooms.get(topic).onChanged(sections);
            elapse(3_000);
            await rest();
        },
        /** Tells the page that a room is there again after a lost connection. */
        reconnected: async (topic) => {
            rooms.get(topic).onResync();
            elapse(3_000);
            await rest();
        },
        rooms,
        /** Tells the page that its window has the focus again. */
        windowFocused: () => returning.get('focus')(),
        /** Tells the page that its tab is in front again or no longer. */
        tabShown: (shown) => {
            document.hidden = !shown;
            returning.get('visibilitychange')();
        },
        /** Whether the map draws the chosen place within its area. */
        chosenInView: () => {
            const [, x, y] =
                /is-selected[^>]*translate\((-?[\d.]+) (-?[\d.]+)\)/.exec(drawing.markup) ?? [];
            return x > 0 && y > 0 && x < canvas.clientWidth && y < canvas.clientHeight;
        },
        /** Taps the map at a point. */
        tap: async ([clientX, clientY]) => {
            const press = { button: 0, pointerId: 1, pointerType: 'mouse', clientX, clientY };
            canvas.fire('pointerdown', press);
            canvas.fire('pointerup', press);
            await rest();
        },
        /** Drags the map by a distance. */
        drag: async (dx, dy) => {
            const from = { button: 0, pointerId: 1, pointerType: 'mouse', clientX: 0, clientY: 0 };
            const to = { ...from, clientX: dx, clientY: dy };
            canvas.fire('pointerdown', from);
            canvas.fire('pointermove', to);
            canvas.fire('pointerup', to);
            await rest();
        },
        /** Finds the markers of a symbol on the map, in pixels. */
        markers: (symbol) =>
            drawing.markup
                .split('<g class="map-marker')
                .filter((mark) => mark.includes(`#krt-map-${symbol}"`))
                .map((mark) =>
                    /translate\((-?[\d.]+) (-?[\d.]+)\)/.exec(mark).slice(1).map(Number),
                ),
        element,
        drawing,
        asked,
        rest,
        /** Counts the timers that wait for some milliseconds. */
        timersOf: (wanted) =>
            [...waiting.timers.values()].filter(({ delay }) => delay === wanted).length,
        /** Lets some seconds pass. */
        pass: async (seconds) => {
            elapse(seconds * 1000);
            await rest();
        },
        click,
        type: async (term) => {
            element('starmap-search').value = term;
            element('starmap-search').fire('input', {});
            await rest();
        },
        choose: async (view) => {
            pressView(view);
            await rest();
        },
        /** Chooses a view and draws one frame, without a rest after it. */
        showView: (view) => {
            pressView(view);
            for (const step of waiting.frames.splice(0)) step(clock.now);
        },
        /** What the field for a commodity or item shows, and its two directions. */
        picked,
        sides,
        findGoods: (query) => element('starmap-good').searchGoods(query),
        /** Chooses a commodity or item in the field, or none. */
        pick: async (value, label = '') => {
            Object.assign(picked, { value, label });
            element('starmap-good').fire('change', {});
            await rest();
        },
        /** Chooses a commodity in the details of an area, or none. */
        price: async (value, label = '') => {
            Object.assign(priced, { value, label });
            element('starmap-area-good').fire('change', {});
            await rest();
        },
        priced,
        /** Presses a key in the filter panel, which another part may have taken before. */
        key: (key, defaultPrevented) =>
            element('starmap-filter').fire('keydown', { key, defaultPrevented }),
        /** Chooses to buy or to sell. */
        turn: async (side) => {
            for (const radio of sides) radio.checked = radio.value === side;
            element('starmap-sides').fire('change', {});
            await rest();
        },
        /** Switches a layer in the menu. */
        layer: async (mapLayer, checked) => {
            const target = Object.assign(new PagePart(), { dataset: { mapLayer }, checked });
            menu['.map-menu__panel'].fire('change', { target });
            await rest();
        },
        layers: () => menu['[data-map-layers]'].markup,
        /** The row of a system or object in the list. */
        row: (id) =>
            new RegExp(`data-map-id="${id}"[^]*?</button>`).exec(
                element('starmap-list').markup,
            )?.[0] ?? '',
        /** The parts of the filter by selector. */
        filter,
        /** Presses a button of the filter panel. */
        step: (mapFilter) => clickOn(filter['.map-menu__panel'], { mapFilter }),
        done: () => clickOn(filter['.map-menu__panel'], { mapFilterDone: '' }),
        stockSwitches,
        /** Switches one of the switches for stock in the filter panel. */
        stock: async (dataset, checked) => {
            const target = Object.assign(new PagePart(), { dataset, checked });
            target.hasAttribute = (name) => name === 'data-map-with-stock' && !dataset.mapLayer;
            filter['.map-menu__panel'].fire('change', { target });
            await rest();
        },
        view: () => menu['[data-map-view-name]'].textContent,
        views: () => menu['[data-map-views]'].markup,
        voice: () => element('starmap-voice').textContent,
        list: () => element('starmap-list').markup,
        crumbs: () => element('starmap-crumbs').markup,
        press: async (key) => {
            canvas.fire('keydown', { key, repeat: false });
            await rest();
        },
        /** Moves the map with the pointer held and draws one frame, without a rest after it. */
        haul: (dx, dy) => {
            const at = { button: 0, pointerId: 1, pointerType: 'mouse', clientX: 0, clientY: 0 };
            canvas.fire('pointerdown', at);
            canvas.fire('pointermove', { ...at, clientX: dx, clientY: dy });
            for (const step of waiting.frames.splice(0)) step(clock.now);
        },
        /** Presses a key and draws one frame, without a rest after it. */
        keyDown: (key) => {
            canvas.fire('keydown', { key, repeat: false });
            for (const step of waiting.frames.splice(0)) step(clock.now);
        },
        /** Moves the clock on while no timer runs out. */
        moveClock: (milliseconds) => {
            clock.now += milliseconds;
        },
        /** Lets the member have smooth movements. */
        allowMovement: () => {
            motion.reduced = false;
        },
        /** Lets the timers of a time run out and draws what they ask for. */
        drawAfter: (milliseconds) => {
            elapse(milliseconds);
            for (const step of waiting.frames.splice(0)) step(clock.now);
        },
        wheel: async (deltaY, at) => {
            spin(deltaY, at);
            await rest();
        },
        /** Turns the wheel and draws one frame, without a rest after it. */
        spin,
    };
}

{
    const page = await open();
    assert.match(page.crumbs(), /aria-current="true">overview/);
    assert.match(page.list(), /data-map-id="stanton"/);
    assert.match(page.drawing.markup, /stanton/i, 'the map draws the overview');
    assert.equal(page.element('starmap-up').getAttribute('aria-disabled'), 'true');

    page.element('starmap-list').scrollTop = 240;
    page.element('starmap-places').scrollTop = 60;
    await page.press('ArrowRight');
    assert.equal(page.voice(), 'Stanton, body.SYSTEM{0}, places4');
    await page.press('Enter');
    assert.equal(page.voice(), 'Stanton · places4', 'a new level is named');
    assert.match(page.crumbs(), /aria-current="true">Stanton/);
    assert.equal(page.element('starmap-up').getAttribute('aria-disabled'), 'false');
    assert.equal(
        page.element('starmap-canvas').getAttribute('aria-label'),
        'canvasStanton · places4',
    );
    assert.equal(page.element('starmap-list').scrollTop, 0, 'a new level is listed from its top');
    assert.equal(page.element('starmap-places').scrollTop, 0, 'a low sheet scrolls as a whole');

    page.element('starmap-list').scrollTop = 90;
    await page.click('starmap-list', { mapId: 'twin-b' });
    assert.equal(page.voice(), 'selectedtwin-b');
    assert.equal(
        page.element('starmap-list').scrollTop,
        90,
        'a choice on the level keeps the list',
    );
    await page.press('Escape');
    assert.equal(page.voice(), 'cleared{0}');
    assert.match(page.crumbs(), /aria-current="true">Stanton/, 'the level stays');

    await page.click('starmap-list', { mapId: 'lorville' });
    assert.equal(page.voice(), 'hurston · place{0}. selectedlorville');
    await page.click('starmap-crumbs', { mapLevel: '' });
    assert.match(page.crumbs(), /aria-current="true">overview/);
    assert.equal(page.voice(), 'overview{0}');
}

{
    const page = await open();
    const list = page.element('starmap-list');
    list.clientHeight = ROW_HEIGHT;
    const isShown = () => {
        const { top, bottom } = list.currentRow();
        return top >= 0 && bottom <= list.clientHeight;
    };
    await page.click('starmap-list', { mapId: 'hurston' });
    await page.tap(page.markers('station')[0]);
    assert.equal(page.voice(), 'selectedlorville');
    assert.ok(list.scrollTop > 0 && isShown(), 'a place chosen on the map shows its row');
    list.fire('wheel');
    list.scrollTop = 0;
    page.element('starmap-places').fire('wheel');
    await page.wheel(100, [10, 10]);
    assert.equal(list.scrollTop, 0, 'a member who scrolls the list keeps it where it is');
    await page.type('twin');
    await page.click('starmap-list', { mapId: 'twin-c' });
    assert.ok(isShown(), 'so does a hit of the search');
}

{
    const page = await open();
    await page.click('starmap-list', { mapId: 'hurston' });
    const [whole] = page.markers('station');
    page.element('starmap-controls').getBoundingClientRect = () => ({
        left: AREA.width - 200,
        top: 300,
        right: AREA.width,
        bottom: AREA.height,
    });
    await page.resize(AREA.width, AREA.height);
    const [fitted] = page.markers('station');
    assert.ok(fitted[0] < whole[0] - 50, 'the level leaves the buttons on the map their room');
}

{
    const page = await open();
    await page.click('starmap-list', { mapId: 'stanton' });
    const listed = () => (page.list().match(/data-map-id="[^"]+"/g) || []).length;
    const whole = listed();
    for (let step = 0; step < 6 && !/, group|^places3/.test(page.voice()); step++) {
        await page.press('ArrowDown');
    }
    assert.equal(page.voice(), 'places3', 'the keyboard stands on the group');
    await page.press('Enter');
    assert.equal(page.voice(), 'nearer{0}', 'a group zoomed into says so');
    for (let step = 0; step < 8 && page.voice() === 'nearer{0}'; step++) await page.press('Enter');
    assert.equal(page.voice(), 'listed3');
    assert.equal(listed(), 3, 'the list shows the places of the group alone');

    const { width, height } = AREA;
    await page.wheel(40, [width / 2, height / 2]);
    assert.equal(page.voice(), 'cleared{0}');
    await page.press('0');
    await page.click('starmap-controls', { mapControl: 'reset' });
    assert.equal(listed(), whole, 'a zoom closes the list of the group on the page as well');
    await page.press('Escape');
    assert.match(page.crumbs(), /aria-current="true">overview/);
}

{
    let answer = () => Promise.reject(new Error('down'));
    const page = await open({ readSystem: () => answer() });
    await page.click('starmap-list', { mapId: 'stanton' });
    assert.match(page.list(), /failedStanton/);
    assert.match(page.element('starmap-alerts').markup, /data-map-retry="stanton"/);
    answer = () => Promise.resolve(SYSTEM);
    await page.click('starmap-alerts', { mapRetry: 'stanton' });
    assert.match(page.list(), /data-map-id="hurston"/);
    assert.equal(page.element('starmap-alerts').markup, '');
    assert.match(page.drawing.markup, /map-body--planet/, 'the map draws what came late');
}

{
    const drawn = [];
    let answer = () => Promise.reject(new Error('offline'));
    let loads = 0;
    const page = await open({
        loadGlobe: () => {
            loads += 1;
            return answer();
        },
    });
    const backdrop = page.element('starmap-globe');
    await page.click('starmap-list', { mapId: 'stanton' });
    assert.equal(loads, 0, 'the flat views load no 3D drawing');
    assert.match(page.views(), /data-map-view="globe" aria-pressed="false"/);

    await page.choose('globe');
    assert.equal(page.view(), 'view.top{0}', 'a drawing that failed to load changes no view');
    assert.match(page.element('starmap-alerts').markup, /failedglobe.*data-map-retry="globe"/s);

    let arrive = () => {};
    answer = () => new Promise((resolve) => (arrive = resolve));
    await page.click('starmap-alerts', { mapRetry: 'globe' });
    assert.match(page.element('starmap-status').markup, /loadingglobe/);
    assert.equal(page.element('starmap-alerts').markup, '');
    assert.equal(page.view(), 'view.top{0}', 'the view on screen stays while the 3D drawing loads');
    await page.choose('globe');
    assert.equal(loads, 2, 'a second choice does not load twice');
    arrive({
        GlobeDrawing: class {
            draw(scene, _size, stars) {
                drawn.push({ scene, stars });
            }
        },
    });
    await page.rest();
    assert.equal(page.view(), 'view.globe{0}');
    assert.equal(page.element('starmap-status').markup, '');
    assert.equal(backdrop.hidden, false);
    assert.equal(drawn.at(-1).stars, true);
    assert.match(page.crumbs(), /aria-current="true">Stanton/, 'a new view keeps the level');

    const count = drawn.length;
    await page.rest();
    assert.equal(drawn.length, count, 'nothing is drawn while nothing changes');
    backdrop.fire('webglcontextrestored', {});
    await page.rest();
    assert.equal(drawn.length, count + 1, 'a restored context is drawn again');

    await page.choose('schema');
    assert.equal(backdrop.hidden, true);
    assert.equal(drawn.length, count + 1);
}

{
    const page = await open({ stored: { view: 'globe' } });
    assert.equal(page.view(), 'view.top{0}', 'without WebGL 2 a remembered 3D opens Aufsicht');
    assert.doesNotMatch(page.views(), /data-map-view="globe"/);
}

{
    let loads = 0;
    const page = await open({
        stored: { view: 'globe' },
        loadGlobe: () => {
            loads += 1;
            return Promise.resolve({
                GlobeDrawing: class {
                    draw() {}
                },
            });
        },
    });
    assert.equal(loads, 1);
    assert.equal(page.view(), 'view.globe{0}', 'a remembered 3D is loaded with the page');
}

{
    const page = await open();
    await page.click('starmap-list', { mapId: 'stanton' });
    const [map, crumbs] = [page.drawing.markup, page.crumbs()];
    const requests = page.asked.length;
    page.element('starmap-places').dataset.sheet = 'peek';
    await page.type('lorv');
    assert.match(page.list(), /data-map-id="lorville"/);
    assert.doesNotMatch(page.list(), /twin-a/);
    assert.equal(page.voice(), 'hit{0}', 'a screen reader hears how much was found');
    assert.equal(page.element('starmap-list-heading').textContent, 'hit{0}');
    assert.equal(page.element('starmap-places').dataset.sheet, 'half', 'the hits can be seen');
    assert.equal(page.drawing.markup, map, 'typing changes nothing on the map');
    assert.equal(page.crumbs(), crumbs);
    assert.equal(page.asked.length, requests, 'the search asks nobody');

    await page.type('aussenstelle');
    await page.click('starmap-list', { mapId: 'derelict' });
    assert.match(page.crumbs(), /aria-current="true">hurston/, 'a hit is gone to');
    assert.match(
        page.drawing.markup,
        /krt-map-installation/,
        'the chosen place shows, its kind off',
    );
    assert.match(page.list(), /is-active" data-map-id="derelict"/, 'the hits stay');
    await page.press('Escape');
    assert.doesNotMatch(page.drawing.markup, /krt-map-installation/);
    await page.type('');
    assert.match(page.list(), /data-map-id="hurston"/, 'without a term the places are back');
}

{
    let answer = () => {};
    const page = await open({ readSystem: () => new Promise((_ok, fail) => (answer = fail)) });
    await page.type('lorville');
    assert.match(page.list(), /loadingStanton/);
    assert.doesNotMatch(page.list(), /noHits/, 'a missing system is no missing place');
    answer(new Error('down'));
    await page.rest();
    assert.match(page.list(), /failedStanton/);
    assert.doesNotMatch(page.list(), /noHits/);
}

{
    const answers = [];
    const page = await open({
        readPlace: (id) => new Promise((resolve, reject) => answers.push({ id, resolve, reject })),
    });
    const [panel, body] = [page.element('starmap-details'), page.element('starmap-details-body')];
    const head = () => page.element('starmap-details-head').markup;
    const tabs = () => page.element('starmap-details-tabs').markup;
    await page.click('starmap-list', { mapId: 'lorville' });
    assert.equal(panel.hidden, false, 'choosing a place opens its details');
    assert.match(
        head(),
        /place-head__title[^>]*>lorville<[^]*kind\.STATION\{0\} · hurston · Stanton/,
    );
    assert.match(body.markup, /details\.loading/, 'the head is there before the rest');

    answers[0].resolve({
        armistice: true,
        monitored: false,
        faction: 'UEE',
        jurisdiction: 'Ungoverned',
        jurisdictionDe: null,
        equipment: [
            { equipment: 'CLINIC', origin: 'UEX' },
            { equipment: 'FREIGHT_ELEVATOR', origin: 'GAME' },
        ],
        furtherAmenities: ['Zoo'],
        refineryYields: [
            { materialId: 'gold', name: 'Gold', percent: 4, weekAveragePercent: 3 },
            { materialId: 'iron', name: 'Iron', percent: -2 },
        ],
        description: 'A <b>big</b> city',
    });
    await page.rest();
    assert.match(head(), /armistice\{0\}<[^]*>Ungoverned<[^]*UEE</);
    assert.doesNotMatch(head(), /monitored/);
    assert.match(body.markup, /title="origin\.UEX\{0\}">equipment\.CLINIC/);
    assert.match(body.markup, /title="origin\.GAME\{0\}">equipment\.FREIGHT_ELEVATOR/);
    assert.match(body.markup, /kv-key">equipment\.CLINIC\{0\}<[^]*kv-val">origin\.UEX/);
    assert.match(body.markup, /title="origin\.GAME\{0\}">Zoo</);
    assert.match(body.markup, /href="\/materials\/gold"[^]*Gold<[^]*\+4 %[^]*yields\.week\+3 %/);
    assert.match(body.markup, /-2 %/);
    assert.match(
        body.markup,
        /lang="en">A &lt;b&gt;big&lt;&#x2F;b&gt; city/,
        'the description comes last, is text and names its language',
    );
    assert.doesNotMatch(body.markup, /unlinked/);
    assert.equal((tabs().match(/data-details-tab/g) || []).length, 1, 'nothing else to show');

    [panel.scrollTop, body.scrollTop] = [120, 300];
    await page.click('starmap-list', { mapId: 'twin-a' });
    assert.deepEqual([panel.scrollTop, body.scrollTop], [0, 0], 'another place starts at its top');
    await page.click('starmap-list', { mapId: 'lorville' });
    answers[1].resolve({ faction: 'late' });
    await page.rest();
    assert.doesNotMatch(head(), /late/, 'an answer for a place that is left is dropped');

    answers[2].reject(new Error('down'));
    await page.rest();
    assert.match(body.markup, /details\.failed[^]*data-details-retry/);
    await page.click('starmap-details-body', { detailsRetry: '' });
    assert.match(
        body.markup,
        /aria-disabled="true" data-details-retry[^]*details\.loading/,
        'the button stays while it waits',
    );
    await page.click('starmap-details-body', { detailsRetry: '' });
    assert.equal(answers.length, 4, 'and does nothing then');
    answers[3].resolve({});
    await page.rest();
    assert.doesNotMatch(body.markup, /details\.failed/);

    panel.fire('keydown', { key: 'Escape', defaultPrevented: true });
    await page.rest();
    assert.equal(panel.hidden, false, 'an Escape a field took closes nothing');
    panel.fire('keydown', { key: 'Escape', defaultPrevented: false });
    await page.rest();
    assert.equal(panel.hidden, true);
    await page.click('starmap-list', { mapId: 'lorville' });
    answers[4].resolve({});
    await page.rest();
    await page.click('starmap-details-head', { detailsClose: '' });
    assert.equal(panel.hidden, true, 'closing brings the list back');
    assert.doesNotMatch(page.list(), /is-active/, 'and forgets the choice');
}

{
    const lost = object('ruin', 'OUTPOST', [0, 5_000_000, 0], {
        drawn: false,
        mark: 'NOT_IN_GAME',
    });
    const kiosk = object('kiosk', 'OUTPOST', [0, 6_000_000, 0], {
        terminals: [{ id: 't-kiosk', name: 'Kiosk' }],
        tradeCount: 1,
    });
    const page = await open({
        readSystem: () => Promise.resolve({ ...SYSTEM, objects: [...SYSTEM.objects, lost, kiosk] }),
    });
    await page.click('starmap-list', { mapId: 'twin-a' });
    assert.match(
        page.element('starmap-details-body').markup,
        /unlinked/,
        'UEX has no place for it',
    );
    await page.click('starmap-list', { mapId: 'kiosk' });
    assert.doesNotMatch(
        page.element('starmap-details-body').markup,
        /unlinked/,
        'a terminal is trade data, with or without a place of UEX',
    );
    await page.click('starmap-list', { mapId: 'ruin' });
    assert.equal(page.element('starmap-details-tabs').hidden, true, 'only the head is left');
    assert.match(page.element('starmap-details-head').markup, /mark\.NOT_IN_GAME/);
    assert.equal(page.element('starmap-details-body').markup, '');
}

{
    const lost = object('ruin', 'OUTPOST', [0, 5_000_000, 0], {
        drawn: false,
        mark: 'NOT_IN_GAME',
    });
    const gold = (amount) => ({
        entries: 1,
        sections: [
            {
                section: 'OWN_LAGER',
                block: 'OWN',
                entries: 1,
                totalRows: 1,
                rows: [{ name: 'Gold', amount, unit: 'SCU' }],
            },
        ],
    });
    const answers = [];
    const page = await open({
        readSystem: () => Promise.resolve({ ...SYSTEM, objects: [...SYSTEM.objects, lost] }),
        readStock: () => new Promise((resolve, reject) => answers.push({ resolve, reject })),
    });
    const [tabs, body] = [
        page.element('starmap-details-tabs'),
        page.element('starmap-details-body'),
    ];
    const stale = page.element('starmap-details-note');
    await page.click('starmap-list', { mapId: 'twin-a' });
    assert.doesNotMatch(tabs.markup, /stock/, 'nothing hints at stock before it is known');
    answers.shift().resolve(gold(5));
    await page.rest();
    assert.match(tabs.markup, /data-details-tab="stock"[^]*tab-count">1</);

    await page.click('starmap-details-tabs', { detailsTab: 'stock' });
    assert.match(body.markup, /Gold<[^]*unit\.SCU5/, 'what is known stays while it is read again');
    answers.shift().resolve(gold(6));
    await page.rest();
    assert.match(body.markup, /unit\.SCU6/);

    page.tabShown(false);
    assert.equal(answers.length, 0, 'a tab that is left reads nothing');
    page.tabShown(true);
    assert.equal(answers.length, 1, 'a tab that is back in front reads again');
    page.windowFocused();
    assert.equal(answers.length, 1, 'one read, whatever tells of the return');
    answers.shift().reject(new Error('down'));
    await page.rest();
    assert.match(body.markup, /unit\.SCU6/, 'what was read stays');
    assert.match(stale.markup, /details\.stale[^]*data-details-retry/, 'with a note beside it');
    await page.click('starmap-details-note', { detailsRetry: '' });
    assert.match(stale.markup, /aria-disabled="true" data-details-retry/);
    await page.click('starmap-details-note', { detailsRetry: '' });
    assert.equal(answers.length, 1, 'the button does nothing while it waits');
    answers.shift().resolve(gold(6));
    await page.rest();
    assert.equal(stale.markup, '');
    page.windowFocused();
    answers.shift().resolve({ entries: 0, sections: [] });
    await page.rest();
    assert.doesNotMatch(tabs.markup, /stock/, 'an empty tab is left out');

    await page.click('starmap-details-tabs', { detailsTab: 'overview' });
    page.windowFocused();
    assert.equal(answers.length, 0, 'another tab reads nothing');

    await page.click('starmap-list', { mapId: 'ruin' });
    answers.shift().resolve(gold(7));
    await page.rest();
    assert.match(body.markup, /unit\.SCU7/, 'a place that left the game shows its stock');
    assert.equal((tabs.markup.match(/data-details-tab/g) || []).length, 1);
    page.windowFocused();
    assert.equal(
        answers.length,
        1,
        'the tab on screen is read again, not the one that is left out',
    );
    answers.shift().reject(new Error('down'));
    await page.rest();
    assert.match(stale.markup, /details\.stale/);
    await page.click('starmap-list', { mapId: 'ruin' });
    assert.match(body.markup, /unit\.SCU7/);
    await page.click('starmap-details-note', { detailsRetry: '' });
    answers.shift().resolve(gold(8));
    await page.rest();
    assert.match(body.markup, /unit\.SCU8/);
    page.windowFocused();
    answers.shift().reject(new Error('down'));
    await page.rest();
    assert.match(stale.markup, /details\.stale/);
    await page.click('starmap-crumbs', { mapLevel: 'stanton' });
    assert.equal(stale.markup, '', 'closed details say nothing');
}

/** A drawing that keeps nothing, in place of the one that needs WebGL. */
const loadGlobe = () =>
    Promise.resolve({
        GlobeDrawing: class {
            draw() {}
        },
    });

{
    const far = object('far-side', 'OUTPOST', [10_000_000, 1000, 0], { bodyId: 'hurston' });
    const near = object('near-side', 'OUTPOST', [10_000_000, -1000, 0], { bodyId: 'hurston' });
    const turned = { ...SYSTEM, objects: [...SYSTEM.objects, far, near] };
    const isBehind = (page, id) =>
        new RegExp(`data-map-id="${id}"[^]*?</button>`).exec(page.list())[0].includes('behind{0}');
    const page = await open({
        loadGlobe,
        stored: { view: 'globe' },
        readSystem: () => Promise.resolve(turned),
    });
    await page.click('starmap-list', { mapId: 'stanton' });
    await page.click('starmap-list', { mapId: 'hurston' });
    assert.equal(isBehind(page, 'far-side'), true, 'a level that is entered names its far side');
    assert.equal(isBehind(page, 'near-side'), false);

    let arrive = () => {};
    const slow = await open({
        loadGlobe,
        stored: { view: 'globe' },
        readSystem: () => new Promise((resolve) => (arrive = resolve)),
    });
    await slow.click('starmap-list', { mapId: 'stanton' });
    assert.match(slow.list(), /loadingStanton/);
    arrive(turned);
    await slow.rest();
    assert.match(slow.list(), /data-map-id="hurston"/, 'what comes late is listed');
    await slow.click('starmap-list', { mapId: 'hurston' });
    assert.equal(isBehind(slow, 'far-side'), true);

    const covered = await open({
        readSystem: () => new Promise((resolve) => (arrive = resolve)),
    });
    await covered.click('starmap-list', { mapId: 'stanton' });
    await covered.resize(0, 0);
    arrive(turned);
    await covered.rest();
    assert.match(covered.list(), /data-map-id="hurston"/, 'also below a panel that covers the map');

    const hidden = await open({ readSystem: () => Promise.resolve(turned) });
    await hidden.resize(0, 0);
    await hidden.click('starmap-list', { mapId: 'stanton' });
    assert.match(hidden.list(), /data-map-id="hurston"/, 'a level is listed without room to draw');
}

{
    const crowd = Array.from({ length: 100 }, (_none, i) =>
        object(`place-${String(i).padStart(2, '0')}`, 'OUTPOST', [10_000_000 + i, 1000, i], {
            bodyId: 'hurston',
        }),
    );
    const readSystem = () => Promise.resolve({ ...SYSTEM, objects: [...SYSTEM.objects, ...crowd] });
    for (const place of ['place-30', 'place-31', 'place-33', 'place-99']) {
        const page = await open({ stored: { view: 'schema' }, readSystem });
        await page.click('starmap-list', { mapId: 'stanton' });
        await page.click('starmap-list', { mapId: 'hurston' });
        await page.click('starmap-list', { mapId: place });
        await page.resize(460, 500);
        assert.ok(page.chosenInView(), `${place} stays in view when the details open`);
    }

    const { width, height } = AREA;
    const page = await open({
        readSystem: () =>
            Promise.resolve({
                ...SYSTEM,
                objects: [...SYSTEM.objects, object('edge', 'GATEWAY', [20_000_000, 0, 0])],
            }),
    });
    await page.click('starmap-list', { mapId: 'stanton' });
    await page.wheel(-240, [width, height / 2]);
    const [marker] = page.markers('gateway');
    assert.ok(marker[0] > width * 0.7 && marker[0] < width, 'the gateway lies near the edge');
    await page.tap(marker);
    assert.deepEqual(page.markers('gateway')[0], marker, 'a tap moves nothing');
    await page.resize(width * 0.6, height);
    assert.ok(page.chosenInView(), 'the details leave the chosen place in view');
    await page.drag(1000, 0);
    assert.equal(page.chosenInView(), false);
    await page.resize(width, height);
    assert.equal(page.chosenInView(), false, 'a map the member moved stays where it is');
}

{
    const crowd = Array.from({ length: 60 }, (_none, i) =>
        object(`row-${String(i).padStart(2, '0')}`, 'OUTPOST', [0, 5_000_000 + i, 0]),
    );
    const page = await open({
        readSystem: () => Promise.resolve({ ...SYSTEM, objects: [...SYSTEM.objects, ...crowd] }),
    });
    await page.click('starmap-list', { mapId: 'stanton' });
    await page.resize(400, 400);
    await page.click('starmap-list', { mapId: 'row-59' });
    await page.choose('schema');
    assert.ok(page.chosenInView(), 'another view shows the chosen place');
}

{
    const day = 86_400_000;
    const ago = (days) => new Date(Date.now() - days * day - 1_000).toISOString();
    const market = object('market', 'STATION', [0, 7_000_000, 0], { tradeCount: 2 });
    const page = await open({
        readSystem: () => Promise.resolve({ ...SYSTEM, objects: [...SYSTEM.objects, market] }),
        readPlace: (what) =>
            Promise.resolve(
                what === 'market/trade'
                    ? {
                          terminals: [
                              {
                                  name: 'Admin',
                                  autoLoad: true,
                                  freightElevator: true,
                                  largestBox: 32,
                                  offers: [
                                      {
                                          materialId: 'tin',
                                          name: 'Tin',
                                          nameDe: 'Zinn',
                                          buyPrice: 1234.5,
                                          stock: 40,
                                          reportedAt: ago(2),
                                          age: 'FRESH',
                                      },
                                      {
                                          materialId: 'gold',
                                          name: 'Gold',
                                          sellPrice: 90,
                                          demand: 7,
                                          reportedAt: ago(20),
                                          age: 'EXPIRED',
                                      },
                                      {
                                          materialId: 'iron',
                                          name: 'Iron',
                                          buyPrice: 4,
                                          stock: 0,
                                          sellPrice: 5,
                                          age: 'STALE',
                                      },
                                  ],
                              },
                              { name: 'TDD', offers: [] },
                          ],
                      }
                    : {},
            ),
    });
    const body = page.element('starmap-details-body');
    await page.click('starmap-list', { mapId: 'market' });
    assert.match(
        page.element('starmap-details-tabs').markup,
        /data-details-tab="trade"[^]*tab-count">2</,
        'the count stands before the prices are read',
    );
    assert.ok(!page.asked.some((url) => url.includes('/trade?')), 'a closed tab reads nothing');
    await page.click('starmap-details-tabs', { detailsTab: 'trade' });
    assert.match(
        body.markup,
        /trade\.autoLoad[^]*equipment\.FREIGHT_ELEVATOR[^]*trade\.largestBox32/,
    );
    assert.doesNotMatch(body.markup, /LOADING_DOCK/);
    const rows = body.markup.split('<li>').slice(1);
    assert.deepEqual(
        rows.map((row) => /href="\/materials\/(\w+)"/.exec(row)[1]),
        ['gold', 'iron', 'tin'],
        'by name',
    );
    assert.match(rows[0], /value text-muted">[^]*trade\.sell[^]*90[^]*age\.EXPIREDvor 20 Tagen/);
    assert.match(rows[0], /trade\.demand7/);
    assert.match(rows[1], /value">[^]*age\.STALEage\.unknown/);
    assert.match(rows[1], /trade\.stock0 · trade\.demand\.unknown/);
    assert.doesNotMatch(rows[2], /trade\.demand/, 'a side without a price has no amount');
    assert.match(rows[2], /Tin<[^]*trade\.stock40[^]*trade\.buy[^]*1\.234,50[^]*>vor 2 Tagen/);
    assert.match(body.markup, /TDD<\/h3>[^]*trade\.none/);
}

{
    const moon = object('aberdeen', 'CELESTIAL_BODY', [10_500_000, 0, 0], {
        body: 'MOON',
        bodyId: 'hurston',
        radius: 1e5,
    });
    const camp = object('camp', 'OUTPOST', [10_500_100, 0, 0], { bodyId: 'aberdeen' });
    const readSystem = () =>
        Promise.resolve({ ...SYSTEM, objects: [...SYSTEM.objects, moon, camp] });
    const at = (section, ...places) => ({
        sections: [{ section, places: places.map((placeId) => ({ placeId, entries: 2 })) }],
    });
    let answer = (what) =>
        Promise.resolve(
            what.endsWith('OWN') ? at('OWN_LAGER', 'camp') : at('UNIT_LAGER', 'twin-a'),
        );
    const reads = [];
    const readMatches = (what) => {
        reads.push(what);
        return answer(what);
    };
    const signs = (text, sign) => text.split(`krt-map-stock-${sign}"`).length - 1;

    const page = await open({ readSystem, readMatches });
    await page.click('starmap-list', { mapId: 'stanton' });
    page.windowFocused();
    await page.rest();
    assert.deepEqual(reads, [], 'with both layers off nobody asks for stock');
    assert.match(page.layers(), /data-map-layer="stock-own"><[^]*data-map-layer="stock-unit"></);

    await page.layer('stock-own', true);
    assert.deepEqual(reads, ['stock?block=OWN']);
    assert.equal(signs(page.drawing.markup, 'own'), 1, 'the planet carries what its moon holds');
    assert.equal(signs(page.drawing.markup, 'unit'), 0);
    for (const id of ['hurston', 'aberdeen', 'camp']) {
        assert.match(page.row(id), /aria-label="sign\.stock-own\{0\}"/, `${id} in words`);
    }
    assert.doesNotMatch(page.row('lorville'), /map-stock/);

    await page.layer('stock-unit', true);
    assert.deepEqual(reads, ['stock?block=OWN', 'stock?block=UNIT']);
    assert.equal(signs(page.drawing.markup, 'unit'), 1, 'the group of the twins carries it');
    await page.click('starmap-crumbs', { mapLevel: '' });
    assert.equal(signs(page.drawing.markup, 'own'), 1, 'a system carries what it holds');
    assert.match(page.row('stanton'), /krt-map-stock-own"[^]*krt-map-stock-unit"/);

    reads.length = 0;
    answer = () => Promise.reject(new Error('down'));
    page.windowFocused();
    await page.rest();
    assert.deepEqual(reads, ['stock?block=OWN', 'stock?block=UNIT'], 'a return reads both again');
    const alerts = page.element('starmap-alerts');
    assert.match(alerts.markup, /failedlayer\.stock-own[^]*data-map-retry="stock-own"/);
    assert.match(page.row('stanton'), /krt-map-stock-own"/, 'the last state stays');
    answer = () => Promise.resolve({ sections: [] });
    await page.click('starmap-alerts', { mapRetry: 'stock-own' });
    assert.doesNotMatch(alerts.markup, /stock-own/);
    assert.doesNotMatch(page.row('stanton'), /krt-map-stock-own"/, 'what is gone loses its sign');
    await page.layer('stock-unit', false);
    assert.equal(alerts.markup, '', 'a layer that is off says nothing');
    assert.doesNotMatch(page.row('stanton'), /map-stock/);

    reads.length = 0;
    let arrive = () => {};
    answer = () => new Promise((resolve) => (arrive = resolve));
    const later = await open({
        readSystem,
        readMatches,
        stored: { layers: { 'stock-unit': true } },
    });
    assert.deepEqual(reads, ['stock?block=UNIT'], 'a remembered layer is read with the page');
    assert.match(later.element('starmap-status').markup, /loadinglayer\.stock-unit/);
    arrive(at('UNIT_LAGER', 'twin-a'));
    await later.rest();
    assert.equal(later.element('starmap-status').markup, '');
    assert.match(later.row('stanton'), /krt-map-stock-unit"/);
}
{
    const reads = [];
    const refused = (retryAfter) => Object.assign(new Error('429'), { status: 429, retryAfter });
    const sections = [{ section: 'OWN_LAGER', places: [{ placeId: 'lorville', entries: 1 }] }];
    let answer = () => Promise.resolve({ sections });
    const page = await open({
        readMatches: (what) => {
            reads.push(what);
            return answer();
        },
    });
    const alerts = page.element('starmap-alerts');
    await page.layer('stock-own', true);
    answer = () => Promise.reject(refused(42));
    page.windowFocused();
    await page.rest();
    assert.match(alerts.markup, /limited\{0\}/);
    assert.doesNotMatch(alerts.markup, /data-map-retry/, 'the map asks again by itself');
    assert.match(page.row('stanton'), /krt-map-stock-own"/, 'the last state stays');
    reads.length = 0;
    await page.pass(41);
    assert.deepEqual(reads, [], 'not before the time the backend named');
    answer = () => Promise.resolve({ sections });
    await page.pass(42);
    assert.deepEqual(reads, ['stock?block=OWN']);
    assert.equal(alerts.markup, '');

    answer = () => Promise.reject(refused(null));
    page.windowFocused();
    await page.rest();
    await page.layer('stock-own', false);
    reads.length = 0;
    await page.pass(600);
    assert.deepEqual(reads, [], 'a layer that was switched off asks no more');

    await page.layer('stock-own', true);
    assert.equal(reads.length, 1);
    await page.layer('stock-own', false);
    await page.layer('stock-own', true);
    page.windowFocused();
    await page.rest();
    assert.equal(reads.length, 1, 'neither a switch nor a return goes around the refusal');
    assert.match(alerts.markup, /limited/);
}

{
    const gear = {
        lorville: ['CLINIC', 'REFUEL'],
        derelict: ['CLINIC'],
        'twin-a': ['REFUEL'],
        'twin-b': ['REFUEL'],
    };
    const readSystem = () =>
        Promise.resolve({
            ...SYSTEM,
            objects: SYSTEM.objects.map((entry) => ({
                ...entry,
                equipment: gear[entry.id] ?? [],
            })),
        });
    const stores = [];
    const page = await open({ readSystem, onStore: (choices) => stores.push(choices) });
    const button = page.filter['[aria-controls]'];
    const badge = page.filter['[data-map-filter-count]'];
    const equipment = page.filter['[data-map-equipment]'];
    const chips = page.element('starmap-chips');
    const listed = () => [...page.list().matchAll(/data-map-id="([^"]+)"/g)].map(([, id]) => id);

    await page.click('starmap-list', { mapId: 'stanton' });
    const [everything, level] = [listed(), page.crumbs()];
    assert.equal(button.getAttribute('aria-label'), 'filter{0}');
    assert.equal(badge.hidden, true);
    assert.equal(chips.markup, '');
    assert.match(
        equipment.markup,
        /aria-pressed="false" data-map-filter="equipment:CLINIC"><span>equipment\.CLINIC\{0\}<\/span><span class="count-tile__count">2</,
    );
    assert.doesNotMatch(equipment.markup, /REFINERY/, 'what no place has is not offered');
    assert.match(
        page.filter['[data-map-kinds]'].markup,
        /aria-pressed="false" data-map-filter="kind:INSTALLATION"><span>kinds\.INSTALLATION\{0\}<\/span><span class="count-tile__count">1</,
    );

    await page.step('equipment:CLINIC');
    assert.deepEqual(listed(), ['stanton', 'hurston', 'lorville'], 'what holds no match leaves');
    assert.equal(page.crumbs(), level, 'a filter changes no level');
    assert.equal(page.voice(), 'Stanton · place{0}', 'and says what it leaves');
    assert.doesNotMatch(page.drawing.markup, /krt-map-outpost/, 'the others leave the map');
    assert.equal(button.getAttribute('aria-label'), 'filter.active1');
    assert.ok(button.classes.has('is-filtered'));
    assert.deepEqual([badge.hidden, badge.textContent], [false, '1']);
    assert.match(
        chips.markup,
        /equipment\.CLINIC\{0\} <button[^>]*data-map-filter="equipment:CLINIC"/,
    );
    assert.doesNotMatch(chips.markup, /filter\.reset/, 'one chip needs no way to remove all');
    assert.match(equipment.markup, /aria-pressed="true" data-map-filter="equipment:CLINIC"/);
    assert.deepEqual(stores.at(-1).filter, { kinds: {}, equipment: ['CLINIC'] });

    assert.match(
        page.list(),
        /filter\.offKind\{0\} <button[^>]*data-map-filter="show:INSTALLATION"/,
    );
    await page.click('starmap-list', { mapFilter: 'show:INSTALLATION' });
    assert.ok(listed().includes('derelict'), 'the match of a kind that was off is shown');
    assert.doesNotMatch(page.list(), /filter\.offKind/);
    assert.match(chips.markup, /filter\.kinds7[^]*filter\.reset/);
    await page.step('equipment:REFUEL');
    assert.deepEqual(listed(), ['stanton', 'hurston', 'lorville'], 'a place must have both');

    await page.type('twin');
    assert.match(page.list(), /filter\.outside3 <button[^>]*data-map-filter="clear"/);
    assert.ok(!listed().includes('twin-a'), 'a hit outside the filter is counted, not listed');
    await page.click('starmap-list', { mapFilter: 'clear' });
    assert.deepEqual(listed().sort(), TWINS);
    assert.doesNotMatch(page.list(), /filter\.outside/);
    await page.type('');

    await page.step('kind:INSTALLATION');
    for (const kind of ['LANDING_ZONE', 'GATEWAY', 'STATION', 'LAGRANGE_POINT']) {
        await page.step(`kind:${kind}`);
    }
    assert.match(chips.markup, /filter\.onlykinds\.OUTPOST/);
    assert.ok(!listed().includes('lorville'));
    const focused = button.focused;
    await page.click('starmap-chips', { mapFilter: 'kinds' });
    assert.deepEqual(listed(), everything);
    assert.equal(chips.markup, '');
    assert.equal(button.focused, focused + 1, 'the last chip hands its focus to the filter');

    await page.step('equipment:REFINERY');
    assert.match(page.list(), /filter\.none/, 'a filter nothing matches says so');
    assert.doesNotMatch(page.list(), />empty\{0\}</, 'and says it once');
    await page.step('reset');
    assert.deepEqual(listed(), everything);
    page.filter['.map-menu__panel'].hidden = true;
    button.fire('click', {});
    assert.equal(button.getAttribute('aria-expanded'), 'true');
    await page.done();
    assert.equal(button.getAttribute('aria-expanded'), 'false');

    const later = await open({
        readSystem,
        stored: { filter: { kinds: {}, equipment: ['CLINIC'] } },
    });
    assert.match(later.element('starmap-chips').markup, /equipment\.CLINIC/, 'it is remembered');
    assert.match(later.row('stanton'), />1</, 'the overview counts the matches');
}

{
    const gold = { name: 'Gold', nameDe: null };
    const offer = (placeId, price, age = 'FRESH', reportedAt = '2020-01-01T00:00:00Z') => ({
        placeId,
        price,
        age,
        reportedAt,
    });
    const reads = [];
    let answer = () =>
        Promise.resolve({
            ...gold,
            offers: [
                offer('twin-b', 60),
                offer('lorville', 55, 'STALE'),
                offer('derelict', 50),
                offer('twin-a', 90, 'EXPIRED'),
                offer('twin-c', null, 'EXPIRED', null),
                offer('unknown-place', 10),
            ],
        });
    const page = await open({
        readMatches: (what) => {
            reads.push(what);
            return answer();
        },
        goodSources: {
            'remote-materials': async (query) => [{ value: 'g1', label: `Gold ${query}` }],
            'remote-game-items': async () => [{ value: 'i1', label: 'Rifle' }],
        },
    });
    const chips = page.element('starmap-chips');
    const heading = page.element('starmap-list-heading');
    const listed = () => [...page.list().matchAll(/data-map-id="([^"]+)"/g)].map(([, id]) => id);
    assert.deepEqual(JSON.parse(JSON.stringify(await page.findGoods('x'))), [
        { value: 'commodity:g1', label: 'Gold x' },
        { value: 'item:i1', label: 'Rifle' },
    ]);

    await page.turn('SELL');
    assert.deepEqual(reads, [], 'a direction without a commodity asks for nothing');
    const panel = page.filter['.map-menu__panel'];
    panel.hidden = false;
    page.key('Escape', true);
    assert.equal(panel.hidden, false, 'a key the list of goods took leaves the panel open');
    page.key('Escape', false);
    assert.equal(panel.hidden, true);
    await page.pick('commodity:g1', 'Gold');
    assert.deepEqual(reads, ['commodity?id=g1&side=SELL']);
    assert.deepEqual(
        listed(),
        ['twin-b', 'lorville', 'twin-a', 'twin-c'],
        'the list keeps the order of the backend, over all systems',
    );
    assert.equal(heading.textContent, 'good.places.SELL4');
    assert.equal(page.voice(), 'good.places.SELL4', 'a new answer is said');
    assert.match(
        page.list(),
        /class="place-facts form-hint">good\.hint\.SELL/,
        'as small as any hint',
    );
    assert.match(page.row('lorville'), /auec55[^]*age\.STALE/);
    assert.doesNotMatch(page.row('twin-b'), /text-muted/);
    assert.match(page.row('twin-a'), /text-muted[^]*auec90[^]*age\.EXPIRED/);
    assert.match(page.row('twin-c'), /text-muted">shop\.unpriced/);
    assert.match(page.list(), /filter\.offKind\{0\}/, 'a match of a kind that is off is told');
    assert.match(chips.markup, /good\.SELLGold <button[^>]*data-map-filter="good"/);
    await page.click('starmap-list', { mapId: 'lorville' });
    assert.equal(heading.textContent, 'good.places.SELL4', 'a choice leaves the list');

    reads.length = 0;
    answer = () => Promise.reject(new Error('down'));
    await page.turn('BUY');
    assert.deepEqual(reads, ['commodity?id=g1&side=BUY']);
    const alerts = page.element('starmap-alerts');
    assert.match(alerts.markup, /failedgood\.searchGold[^]*data-map-retry="good"/);
    assert.equal(listed().length, 4, 'a failed read keeps the last state');
    assert.equal(heading.textContent, 'good.places.SELL4', 'and says whose it is');
    answer = () => Promise.resolve({ ...gold, offers: [offer('lorville', 5)] });
    await page.click('starmap-alerts', { mapRetry: 'good' });
    assert.equal(alerts.markup, '');
    assert.deepEqual(listed(), ['lorville']);
    assert.equal(heading.textContent, 'good.place.BUYGold');
    const said = page.voice();
    page.element('starmap-voice').textContent = '';
    page.windowFocused();
    await page.rest();
    assert.equal(reads.length, 2, 'a return leaves the prices alone');
    await page.changed('catalogue', ['catalogue']);
    assert.equal(reads.length, 3, 'a price sync reads them again');
    assert.notEqual(page.voice(), said, 'without saying them again');

    answer = () => Promise.resolve({ name: 'Rifle', offers: [offer('lorville', 5, 'EXPIRED')] });
    await page.turn('SELL');
    await page.pick('item:i1', 'Rifle');
    assert.equal(reads.at(-1), 'item?id=i1');
    assert.deepEqual([page.sides[0].checked, page.sides[1].disabled], [true, true]);
    assert.match(page.row('lorville'), /shop\.old/);
    assert.match(page.list(), /good\.hint\.item/);

    await page.click('starmap-chips', { mapFilter: 'good' });
    assert.equal(page.picked.value, '', 'the field follows the chip');
    assert.equal(page.sides[1].disabled, false);
    assert.doesNotMatch(page.list(), /good\.hint/);
    assert.equal(chips.markup, '');
    answer = () => Promise.resolve({ ...gold, offers: [] });
    await page.pick('commodity:g1', 'Gold');
    assert.match(page.list(), /noHits/);
    await page.pick('');
    assert.doesNotMatch(page.list(), /noHits/);
}
{
    const at = (section, ...places) => ({
        sections: [{ section, places: places.map((placeId) => ({ placeId, entries: 1 })) }],
    });
    let own = () => Promise.resolve(at('OWN_LAGER', 'lorville'));
    let unit = () => Promise.reject(new Error('down'));
    const page = await open({
        readMatches: (what) => (what.endsWith('OWN') ? own() : unit()),
    });
    const withStock = page.filter['[data-map-with-stock]'];
    const hint = page.filter['[data-map-stock-hint]'];
    const chips = page.element('starmap-chips');
    const alerts = page.element('starmap-alerts');
    const listed = () => [...page.list().matchAll(/data-map-id="([^"]+)"/g)].map(([, id]) => id);
    await page.click('starmap-list', { mapId: 'stanton' });
    const everything = listed();
    assert.deepEqual([withStock.disabled, hint.hidden], [true, false], 'without a stock it rests');

    own = () => Promise.reject(new Error('down'));
    await page.stock({ mapLayer: 'stock-own' }, true);
    assert.deepEqual([withStock.disabled, hint.hidden], [false, true]);
    assert.deepEqual(
        page.stockSwitches.map(({ checked }) => checked),
        [true, false],
        'the switches follow the layers',
    );
    await page.stock({}, true);
    assert.equal(withStock.checked, true);
    assert.match(chips.markup, /filter\.withStock\{0\} <button[^>]*data-map-filter="stock"/);
    assert.match(alerts.markup, /data-map-retry="stock-own"/, 'a failed stock filter says so');
    assert.deepEqual(listed(), everything, 'and leaves the map as it was');
    assert.doesNotMatch(page.list(), /filter\.none|noHits/);

    own = () => Promise.resolve(at('OWN_LAGER', 'lorville'));
    await page.click('starmap-alerts', { mapRetry: 'stock-own' });
    assert.deepEqual(listed(), ['stanton', 'hurston', 'lorville'], 'what holds no match leaves');
    await page.stock({ mapLayer: 'stock-unit' }, true);
    assert.deepEqual(
        listed(),
        ['stanton', 'hurston', 'lorville'],
        'a block that was never read leaves the filter as it was',
    );
    unit = () => Promise.resolve(at('UNIT_LAGER', 'twin-a'));
    await page.click('starmap-alerts', { mapRetry: 'stock-unit' });
    assert.deepEqual(
        listed()
            .filter((id) => !['stanton', 'sun', 'hurston'].includes(id))
            .sort(),
        ['lorville', 'twin-a'],
        'either of the blocks that are on',
    );
    own = () => Promise.reject(new Error('down'));
    page.windowFocused();
    await page.rest();
    assert.ok(listed().includes('lorville'), 'a failed read keeps the last state');

    await page.layer('stock-own', false);
    assert.ok(!listed().includes('lorville'), 'the menu switches the same layer');
    await page.layer('stock-unit', false);
    assert.deepEqual(listed(), everything);
    assert.deepEqual([withStock.checked, withStock.disabled], [false, true]);
    assert.equal(chips.markup, '');

    await page.layer('stock-unit', true);
    await page.stock({}, true);
    await page.step('reset');
    assert.deepEqual(listed(), everything);
    assert.equal(page.stockSwitches[1].checked, true, 'a reset leaves the layers');
}

{
    const at = (section, places) => ({
        section,
        places: Object.entries(places).map(([placeId, entries]) => ({ placeId, entries })),
    });
    const offers = {
        BUY: [
            ['twin-a', 1, 'FRESH'],
            ['lorville', 3, 'EXPIRED'],
            ['derelict', 4, 'STALE'],
        ],
        SELL: [['lorville', null, 'FRESH']],
    };
    let readOffers = (side) =>
        Promise.resolve({
            name: 'Gold',
            offers: offers[side].map(([placeId, price, age]) => ({ placeId, price, age })),
        });
    let readOwn = () =>
        Promise.resolve({
            sections: [
                at('OWN_LAGER', { lorville: 13, derelict: 1, 'twin-a': 5 }),
                at('OWN_SHIPS', { 'twin-a': 2 }),
            ],
        });
    const remembered = [];
    const page = await open({
        readSystem: () =>
            Promise.resolve({
                ...SYSTEM,
                objects: SYSTEM.objects.map((one) =>
                    ['derelict', 'twin-a'].includes(one.id)
                        ? { ...one, equipment: ['REFINERY'] }
                        : one,
                ),
            }),
        readMatches: (what) =>
            what.startsWith('stock')
                ? what.endsWith('OWN')
                    ? readOwn()
                    : Promise.resolve({ sections: [at('UNIT_LAGER', { lorville: 1 })] })
                : readOffers(what.split('side=')[1]),
        onStore: (choices) => remembered.push(choices),
    });
    const body = page.element('starmap-details-body');
    const head = page.element('starmap-details-head');
    const note = page.element('starmap-message');
    const chips = page.element('starmap-chips');
    const goods = page.element('starmap-area-goods');
    const listed = () => [...page.list().matchAll(/data-map-id="([^"]+)"/g)].map(([, id]) => id);
    const tile = (step) =>
        new RegExp(`data-map-filter="${step}">.*?count-tile__count">(\\d+)<`).exec(
            body.markup,
        )?.[1];
    const line = (section) =>
        new RegExp(`data-map-filter="from:${section}"[^]*?</button>`).exec(body.markup)?.[0];
    const reads = () => page.asked.filter((url) => url.includes('/matches/')).length;

    await page.click('starmap-list', { mapId: 'stanton' });
    assert.match(page.row('stanton'), /area\.aboutStanton/);
    assert.equal(reads(), 0, 'nothing is read before somebody looks');
    await page.click('starmap-list', { mapId: 'stanton' });
    assert.match(head.markup, /Stanton.*body\.SYSTEM\{0\} · places5/s);
    assert.equal(page.element('starmap-details').hidden, false);
    assert.equal(page.element('starmap-details-tabs').hidden, true);
    assert.equal(goods.hidden, false);
    assert.deepEqual(
        [tile('only:STATION'), tile('only:OUTPOST'), tile('only:INSTALLATION')],
        ['1', '3', '1'],
        'a kind that is off counts as well',
    );
    assert.equal(tile('only:GATEWAY'), undefined, 'what does not occur is left out');
    assert.equal(tile('want:REFINERY'), '2');
    assert.match(line('OWN,OWN_LAGER'), /area\.atarea\.entries19|area\.at/);
    assert.match(line('OWN,OWN_SHIPS'), /area\.entries2/);

    await page.click('starmap-list', { mapId: 'hurston' });
    assert.equal(page.element('starmap-details').hidden, true, 'another level closes them');
    assert.equal(goods.hidden, true);
    await page.click('starmap-list', { mapId: 'hurston' });
    assert.match(head.markup, /hurston.*body\.PLANET\{0\} · Stanton · places2/s);
    assert.equal(tile('want:REFINERY'), '1');
    assert.match(line('OWN,OWN_LAGER'), /area\.entries14/);
    assert.equal(line('OWN,OWN_SHIPS'), undefined, 'a source without stock here is not named');
    assert.match(line('UNIT,UNIT_LAGER'), /area\.entry/);

    const before = listed();
    await page.click('starmap-details-body', { mapFilter: 'want:REFINERY' });
    assert.equal(page.element('starmap-details').hidden, true, 'a count leads back to the map');
    assert.match(chips.markup, /filter-chip is-added">equipment\.REFINERY/);
    assert.match(note.markup, /filter\.setequipment\.REFINERY.*data-map-undo/s);
    assert.ok(!listed().includes('lorville'));
    await page.pass(3);
    assert.match(chips.markup, /filter-chip">equipment\.REFINERY/, 'the chip calms down');
    assert.notEqual(note.markup, '', 'the note stays');
    const button = page.filter['[aria-controls]'];
    const { focused } = button;
    await page.click('starmap-message', { mapUndo: '' });
    assert.deepEqual([listed(), chips.markup, note.markup], [before, '', '']);
    assert.equal(button.focused, focused + 1, 'the focus goes where a removed chip leaves it');

    await page.click('starmap-list', { mapId: 'hurston' });
    await page.click('starmap-details-body', { mapFilter: 'want:REFINERY' });
    await page.click('starmap-list', { mapId: 'hurston' });
    await page.click('starmap-details-body', { mapFilter: 'only:INSTALLATION' });
    assert.equal(page.timersOf(3_000), 1, 'the chip of the last count stands out its full time');
    await page.pass(3);
    assert.doesNotMatch(chips.markup, /is-added/);
    await page.step('reset');

    await page.click('starmap-list', { mapId: 'hurston' });
    await page.click('starmap-details-body', { mapFilter: 'only:INSTALLATION' });
    assert.deepEqual(listed(), ['hurston', 'derelict']);
    await page.step('reset');
    assert.equal(note.markup, '', 'the next step takes the note away');

    await page.click('starmap-list', { mapId: 'hurston' });
    await page.click('starmap-details-body', { mapFilter: 'from:UNIT,UNIT_LAGER' });
    assert.deepEqual(remembered.at(-1).layers, { 'stock-unit': true });
    assert.match(chips.markup, /filter\.sourcestock\.UNIT_LAGER.*filter\.withStock/s);
    assert.deepEqual(listed(), ['hurston', 'lorville']);
    await page.click('starmap-message', { mapUndo: '' });
    assert.deepEqual(remembered.at(-1).layers, { 'stock-unit': false }, 'its layer goes again');
    await page.click('starmap-list', { mapId: 'hurston' });
    await page.click('starmap-details-body', { mapFilter: 'from:UNIT,UNIT_LAGER' });
    await page.click('starmap-chips', { mapFilter: 'source' });
    assert.doesNotMatch(chips.markup, /filter\.source/);
    await page.step('reset');
    await page.layer('stock-unit', false);

    await page.layer('stock-own', true);
    await page.click('starmap-list', { mapId: 'hurston' });
    await page.click('starmap-details-body', { mapFilter: 'from:UNIT,UNIT_LAGER' });
    assert.match(chips.markup, /filter\.source/);
    await page.layer('stock-unit', false);
    assert.doesNotMatch(chips.markup, /filter\.source/, 'a source goes with its block');
    assert.match(chips.markup, /filter\.withStock/, 'the other block still filters');
    assert.ok(listed().includes('lorville'));
    await page.step('reset');

    await page.click('starmap-list', { mapId: 'stanton' });
    await page.click('starmap-list', { mapId: 'stanton' });
    await page.click('starmap-details-body', { mapFilter: 'from:OWN,OWN_SHIPS' });
    assert.deepEqual(
        listed().filter((id) => !['stanton', 'sun', 'hurston'].includes(id)),
        ['twin-a'],
        'only the places of the source match',
    );
    await page.click('starmap-message', { mapUndo: '' });
    assert.deepEqual(remembered.at(-1).layers['stock-own'], true, 'a layer that was on stays on');
    assert.ok(listed().includes('lorville'));

    await page.click('starmap-list', { mapId: 'hurston' });
    await page.click('starmap-list', { mapId: 'hurston' });
    await page.price('commodity:g1', 'Gold');
    assert.equal(page.picked.value, 'commodity:g1', 'the commodity filters the map');
    assert.match(body.markup, /area\.pricesGold/);
    assert.match(
        body.markup,
        /data-map-id="derelict"[^]*area\.BUY[^]*auec4[^]*age\.STALE/,
        'the best price of the area, not of all systems and never an expired one',
    );
    assert.doesNotMatch(body.markup, /area\.SELL/, 'an unknown price is no best price');
    await page.price('');
    assert.equal(page.priced.value, '', 'an emptied field stays empty');
    assert.equal(chips.markup, '');
    assert.doesNotMatch(body.markup, /area\.prices/, 'the prices go with the commodity');
    await page.price('commodity:g1', 'Gold');
    await page.pick('');
    assert.equal(page.priced.value, '', 'the field follows the filter of the map');
    assert.doesNotMatch(body.markup, /area\.prices/);
    await page.price('commodity:g1', 'Gold');
    readOffers = () => Promise.reject(new Error('down'));
    readOwn = () => Promise.reject(new Error('down'));
    const prices = () => page.asked.filter((url) => url.includes('side=SELL')).length;
    const askedPrices = prices();
    page.windowFocused();
    await page.rest();
    assert.equal(prices(), askedPrices, 'a return leaves the prices alone');
    await page.changed('catalogue', ['catalogue']);
    assert.equal(prices(), askedPrices + 1, 'a price sync reads them again');
    assert.match(body.markup, /data-map-id="derelict"/, 'a failed read keeps the last prices');
    assert.match(body.markup, /details\.failed[^]*data-area-retry/);
    await page.price('commodity:s1', 'Silver');
    assert.match(body.markup, /area\.pricesSilver/);
    assert.doesNotMatch(
        body.markup,
        /data-map-id="derelict"/,
        'the price of the commodity before is not the one of the new',
    );
    assert.match(body.markup, /details\.failed[^]*data-area-retry/);
    const asked = reads();
    await page.click('starmap-details-body', { areaRetry: '' });
    assert.ok(reads() > asked);
    await page.click('starmap-details-body', { mapId: 'derelict' });
    assert.match(head.markup, /derelict/);
    assert.equal(goods.hidden, true);
    assert.match(page.element('starmap-details-body').markup, /unlinked/);
}

{
    const readMatches = (what) =>
        Promise.resolve(what.startsWith('stock') ? { sections: [] } : { name: 'Gold', offers: [] });
    const page = await open({ readMatches });
    assert.deepEqual(page.visited, [''], 'the overview has no address of its own');
    await page.click('starmap-list', { mapId: 'stanton' });
    await page.click('starmap-list', { mapId: 'lorville' });
    assert.deepEqual(page.visited, ['', '?object=stanton', '?object=lorville&tab=overview']);
    await page.click('starmap-details-tabs', { detailsTab: 'overview' });
    await page.step('want:CLINIC');
    await page.step('kind:INSTALLATION');
    await page.pick('commodity:g1', 'Gold');
    await page.turn('SELL');
    await page.type('Lorville');
    await page.layer('stock-own', true);
    await page.stock({}, true);
    assert.equal(page.visited.length, 3, 'a filter is no step of the history');
    assert.equal(
        decodeURIComponent(page.visited.at(-1)),
        '?object=lorville&tab=overview&show=INSTALLATION&equipment=CLINIC&commodity=g1&side=SELL',
        'search text and stock stay out of the address',
    );

    const other = await open({ address: page.visited.at(-1), readMatches });
    assert.match(other.element('starmap-details-head').markup, /lorville/);
    assert.match(
        other.element('starmap-chips').markup,
        /good\.SELLGold[^]*equipment\.CLINIC[^]*filter\.kinds7/,
    );
    assert.deepEqual(other.visited, [page.visited.at(-1)], 'opening a link is no step');

    await page.back();
    assert.equal(page.element('starmap-details').hidden, true);
    assert.match(page.crumbs(), /Stanton/);
    assert.match(page.element('starmap-chips').markup, /equipment\.CLINIC/, 'filters stay');
    await page.back();
    assert.doesNotMatch(page.crumbs(), /Stanton/, 'the first entry is the overview');

    const level = await open();
    await level.click('starmap-list', { mapId: 'stanton' });
    await level.click('starmap-list', { mapId: 'hurston' });
    await level.click('starmap-list', { mapId: 'lorville' });
    await level.back();
    assert.equal(level.element('starmap-details').hidden, true, 'back to the level alone');
    assert.match(level.crumbs(), /hurston/);
}

{
    const remembered = { filter: { kinds: { STATION: false }, equipment: ['REFINERY'] } };
    const stores = [];
    const opened = (address) =>
        open({ stored: remembered, address, onStore: (choices) => stores.push(choices.filter) });
    const chips = (page) => page.element('starmap-chips').markup;

    const plain = await opened('?object=hurston');
    assert.match(chips(plain), /REFINERY/, 'a link without filters leaves the remembered ones');
    assert.match(plain.visited.at(-1), /hide=STATION&equipment=REFINERY/);
    assert.equal(plain.element('starmap-details').hidden, true, 'a level opens without details');

    const filtered = await opened('?equipment=CLINIC,NONSENSE');
    assert.doesNotMatch(chips(filtered), /REFINERY|filter\.kinds/);
    assert.deepEqual(stores.at(-1), { kinds: {}, equipment: ['CLINIC'] });

    const good = await opened('?commodity=g1');
    assert.doesNotMatch(chips(good), /REFINERY|filter\.kinds/, 'every member sees the same places');
    assert.deepEqual(stores.at(-1), remembered.filter, 'a commodity is not remembered');

    for (const status of [404, 400]) {
        const unknown = await open({
            address: '?object=hurston&tab=overview&commodity=nonsense',
            stored: remembered,
            onStore: (choices) => stores.push(choices.filter),
            readMatches: (what) =>
                what.startsWith('stock')
                    ? Promise.resolve({ sections: [] })
                    : Promise.reject(Object.assign(new Error('unknown'), { status })),
        });
        assert.match(unknown.element('starmap-message').markup, /good\.notFound/);
        assert.doesNotMatch(unknown.element('starmap-alerts').markup, /data-map-retry/);
        assert.doesNotMatch(chips(unknown), /good/, 'an unknown commodity filters nothing');
        assert.doesNotMatch(unknown.element('starmap-details-body').markup, /area\.prices/);
        assert.doesNotMatch(unknown.visited.at(-1), /commodity/);
        assert.deepEqual(stores.at(-1), remembered.filter);
    }
}

{
    const found = { id: 'lorville', systemId: 'stanton' };
    let answer = () => Promise.reject(new Error('down'));
    const page = await open({ address: '?object=old-id&tab=stock', readObject: () => answer() });
    const alerts = page.element('starmap-alerts');
    assert.match(alerts.markup, /failedtarget[^]*data-map-retry="target"/);
    assert.deepEqual(page.visited, ['?object=old-id&tab=stock'], 'the link stays until it opens');
    answer = () => Promise.resolve(found);
    await page.click('starmap-alerts', { mapRetry: 'target' });
    assert.match(page.element('starmap-details-head').markup, /lorville/, 'a moved id redirects');
    assert.deepEqual(page.visited, ['?object=lorville&tab=overview'], 'under its present id');

    const missing = await open({ address: '?object=nowhere' });
    assert.match(missing.element('starmap-message').markup, /notFound/);
    assert.deepEqual(missing.visited, ['']);
    await missing.click('starmap-list', { mapId: 'stanton' });
    assert.equal(missing.element('starmap-message').markup, '');

    const area = await open({ address: '?object=hurston&tab=overview' });
    assert.match(area.element('starmap-details-head').markup, /hurston[^]*body\.PLANET/);
    assert.equal(area.element('starmap-area-goods').hidden, false);

    await area.click('starmap-list', { mapId: 'lorville' });
    await area.back();
    assert.match(area.element('starmap-details-head').markup, /hurston/, 'back to its details');

    const stock = await open({
        address: '?object=lorville&tab=stock',
        readStock: () =>
            Promise.resolve({
                entries: 1,
                sections: [
                    {
                        section: 'OWN_LAGER',
                        block: 'OWN',
                        entries: 1,
                        totalRows: 1,
                        rows: [{ name: 'Gold', amount: 5, unit: 'SCU' }],
                    },
                ],
            }),
    });
    assert.match(stock.element('starmap-details-body').markup, /Gold</, 'the tab opens once known');
    assert.equal(stock.visited.at(-1), '?object=lorville&tab=stock');
    assert.equal(
        stock.asked.filter((url) => url === '/starmap/places/stock?id=lorville').length,
        1,
    );

    const without = await open({ address: '?object=lorville&tab=stock' });
    assert.equal(without.visited.at(-1), '?object=lorville&tab=overview');

    const gone = await open({
        address: '?object=lost',
        readObject: () => Promise.resolve({ id: 'lost', systemId: 'stanton' }),
    });
    assert.match(gone.element('starmap-message').markup, /notFound/, 'its system came without it');

    const limited = await open({
        address: '?object=lost',
        readObject: () => Promise.reject(Object.assign(new Error('slow'), { status: 429 })),
    });
    const searches = () => limited.asked.filter((url) => url.includes('/objects?')).length;
    await limited.click('starmap-list', { mapId: 'stanton' });
    await limited.pass(90);
    assert.equal(searches(), 1, 'an object nobody waits for is not searched again');

    let load = () => {};
    const slow = await open({
        address: '?object=lorville',
        readObject: () => Promise.resolve(found),
        readSystem: () => new Promise((resolve) => (load = resolve)),
    });
    assert.match(slow.crumbs(), /Stanton/, 'its system opens before it is loaded');
    await slow.click('starmap-crumbs', { mapLevel: '' });
    load(SYSTEM);
    await slow.rest();
    assert.equal(slow.element('starmap-details').hidden, true, 'who goes elsewhere stays there');
    assert.equal(slow.visited.at(-1), '');
}

{
    let checksum = 'a';
    let objects = SYSTEM.objects;
    let down = false;
    const systems = () => ({ ...OVERVIEW, systems: [{ ...OVERVIEW.systems[0], checksum }] });
    const placeReads = () =>
        page.asked.filter((url) => url === '/starmap/places?id=lorville').length;
    const page = await open({
        overview: systems,
        readSystem: () =>
            down
                ? Promise.reject(new Error('down'))
                : Promise.resolve({ ...SYSTEM, checksum, objects }),
    });
    const hint = page.element('starmap-updates');
    const press = async () => {
        hint.fire('click', {});
        await page.rest();
    };
    await page.click('starmap-list', { mapId: 'hurston' });
    await page.click('starmap-list', { mapId: 'lorville' });
    await page.step('kind:INSTALLATION');
    const place = page.visited.at(-1);

    checksum = 'b';
    await page.changed('catalogue', ['catalogue']);
    assert.equal(hint.hidden, true, 'a price sync raises no hint');
    checksum = 'a';
    await page.changed('catalogue', ['catalogue', 'starmap']);
    assert.equal(hint.hidden, true, 'nor does a write that changed no map object');

    checksum = 'b';
    objects = objects.map((one) => (one.id === 'derelict' ? { ...one, name: 'Renamed' } : one));
    await page.changed('catalogue', ['starmap']);
    assert.equal(hint.hidden, false);
    assert.equal(page.voice(), 'updates{0}');
    assert.doesNotMatch(page.list(), /Renamed/, 'the map waits for the member');
    down = true;
    await press();
    assert.equal(hint.hidden, true);
    const alerts = page.element('starmap-alerts');
    assert.match(alerts.markup, /failedupdates\.name[^]*data-map-retry="updates"/);
    down = false;
    const placeBefore = placeReads();
    await page.click('starmap-alerts', { mapRetry: 'updates' });
    assert.equal(placeReads(), placeBefore + 1, 'the open details are read again');
    assert.match(page.list(), /Renamed/);
    assert.equal(alerts.markup, '');
    assert.equal(hint.hidden, true);
    assert.equal(page.visited.at(-1), place, 'selection, tab and filters stay');
    assert.match(page.element('starmap-details-head').markup, /lorville/);

    checksum = 'c';
    objects = objects.filter(({ id }) => !['hurston', 'lorville'].includes(id));
    const steps = page.visited.length;
    await page.reconnected('catalogue');
    assert.equal(hint.hidden, false, 'a lost connection compares as well');
    await press();
    assert.match(page.crumbs(), /Stanton/);
    assert.equal(page.element('starmap-details').hidden, true, 'what is gone closes');
    assert.equal(page.visited.at(-1).includes('object=stanton'), true);
    assert.equal(page.visited.length, steps, 'the member took no step');
}

{
    const named = (id) => ({ ...OVERVIEW.systems[0], id, name: id, counts: [] });
    let answer = () => {
        throw new Error('down');
    };
    let system = SYSTEM;
    const page = await open({
        overview: () => answer(),
        readSystem: () => Promise.resolve({ ...system, checksum: 'a' }),
    });
    const hint = page.element('starmap-updates');
    answer = () => ({ ...OVERVIEW, systems: [named('stanton')] });
    await page.changed('catalogue', ['starmap']);
    assert.equal(hint.hidden, true, 'a map that failed to load is not told to be old');
    await page.click('starmap-alerts', { mapRetry: 'all' });
    await page.type('lorville');
    assert.match(page.list(), /data-map-id="lorville"/);

    system = { ...SYSTEM, id: 'pyro', name: 'Pyro', objects: [] };
    answer = () => ({ ...OVERVIEW, systems: [named('pyro')] });
    await page.changed('catalogue', ['starmap']);
    hint.fire('click', {});
    await page.rest();
    assert.doesNotMatch(page.list(), /data-map-id="lorville"/, 'a system that is gone leaves');
    const systemReads = () => page.asked.filter((url) => url.includes('/systems/')).length;
    const before = systemReads();
    await page.type('');
    await page.click('starmap-list', { mapId: 'pyro' });
    assert.equal(systemReads(), before);
    assert.doesNotMatch(page.list(), /loading/, 'a new system is there already');
}

{
    const market = {
        ...SYSTEM.objects.find(({ id }) => id === 'lorville'),
        id: 'market',
        name: 'Market',
        tradeCount: 1,
    };
    const trades = [];
    const stocks = [];
    const page = await open({
        address: '?object=market&tab=trade',
        readObject: () => Promise.resolve({ id: 'market', systemId: 'stanton' }),
        readSystem: () => Promise.resolve({ ...SYSTEM, objects: [...SYSTEM.objects, market] }),
        readPlace: (what) =>
            what.endsWith('/trade')
                ? new Promise((resolve) => trades.push(resolve))
                : Promise.resolve({}),
        readStock: () => new Promise((resolve, reject) => stocks.push({ resolve, reject })),
    });
    const body = page.element('starmap-details-body');
    const sells = (price) => ({
        terminals: [
            { id: 't', name: 'TDD', offers: [{ materialId: 'g', name: 'Gold', buyPrice: price }] },
        ],
    });
    assert.equal(trades.length, 1);
    await page.click('starmap-details-tabs', { detailsTab: 'overview' });
    await page.changed('catalogue', ['catalogue']);
    await page.click('starmap-details-tabs', { detailsTab: 'trade' });
    trades[0](sells(1));
    await page.rest();
    assert.doesNotMatch(body.markup, /Gold</, 'an answer from before the change is dropped');
    trades[1](sells(2));
    await page.rest();
    assert.match(body.markup, /place-list__price">[^<]*2</);

    const stock = {
        entries: 1,
        sections: [
            {
                section: 'OWN_LAGER',
                block: 'OWN',
                entries: 1,
                totalRows: 1,
                rows: [{ name: 'Tin', amount: 5, unit: 'SCU' }],
            },
        ],
    };
    stocks.shift().resolve(stock);
    await page.rest();
    await page.click('starmap-details-tabs', { detailsTab: 'stock' });
    await page.changed('inventory', ['stock']);
    stocks.shift().reject(new Error('down'));
    await page.rest();
    assert.match(body.markup, /Tin</, 'a read that is due again keeps what is there');
    stocks.shift().resolve(stock);
    await page.rest();
    assert.match(body.markup, /Tin</);
}

{
    const row = (name, amount) => ({ name, amount, unit: 'SCU' });
    let rows = [row('Gold', 5), row('Tin', 3)];
    let offers = [
        ['lorville', 5],
        ['twin-a', 7],
    ];
    const page = await open({
        readStock: () =>
            Promise.resolve({
                entries: 2,
                sections: [{ section: 'OWN_LAGER', block: 'OWN', entries: 2, totalRows: 2, rows }],
            }),
        readMatches: (what) =>
            Promise.resolve(
                what.startsWith('stock')
                    ? { sections: [] }
                    : {
                          name: 'Gold',
                          offers: offers.map(([placeId, price]) => ({ placeId, price })),
                      },
            ),
    });
    const body = page.element('starmap-details-body');
    const reads = (part) => page.asked.filter((url) => url.includes(part)).length;
    const total = () => reads('/stock') + reads('/matches/');
    let before = total();
    for (const [topic, section] of [
        ['inventory', 'stock'],
        ['refinery', 'queue'],
        ['hangar:me', 'ships'],
    ]) {
        await page.changed(topic, [section]);
    }
    assert.equal(total(), before, 'nothing about stock is on screen');

    await page.layer('stock-own', true);
    await page.layer('stock-unit', true);
    before = [reads('block=OWN'), reads('block=UNIT')];
    await page.changed('hangar:me', ['ships']);
    assert.deepEqual([reads('block=OWN'), reads('block=UNIT')], [before[0] + 1, before[1]]);
    await page.changed('inventory', ['stock-levels']);
    assert.deepEqual([reads('block=OWN'), reads('block=UNIT')], [before[0] + 1, before[1]]);
    await page.changed('refinery', ['queue']);
    assert.deepEqual([reads('block=OWN'), reads('block=UNIT')], [before[0] + 2, before[1] + 1]);

    await page.click('starmap-list', { mapId: 'stanton' });
    await page.click('starmap-list', { mapId: 'lorville' });
    await page.click('starmap-details-tabs', { detailsTab: 'stock' });
    assert.match(page.visited.at(-1), /tab=stock/);
    assert.doesNotMatch(body.markup, /is-updated/);
    rows = [row('Tin', 9), row('Lamp', 1), row('Gold', 5)];
    await page.changed('inventory', ['stock']);
    assert.match(
        body.markup,
        /Gold<[^]*?place-list__value">[^]*Tin<[^]*?place-list__value is-updated">[^]*Lamp</,
        'rows stay in place and the changed value stands out',
    );
    await page.pass(3);
    assert.doesNotMatch(body.markup, /is-updated/);

    await page.pick('commodity:g1', 'Gold');
    const order = () => [...page.list().matchAll(/data-map-id="([^"]+)"/g)].map(([, id]) => id);
    assert.deepEqual(order(), ['lorville', 'twin-a']);
    offers = [
        ['twin-a', 2],
        ['lorville', 5],
    ];
    await page.changed('catalogue', ['catalogue']);
    assert.deepEqual(order(), ['lorville', 'twin-a'], 'no row jumps');
    assert.match(page.row('twin-a'), /is-updated/);
    assert.doesNotMatch(page.row('lorville'), /is-updated/);
    await page.pick('');
    await page.pick('commodity:g1', 'Gold');
    assert.deepEqual(order(), ['twin-a', 'lorville'], 'chosen anew it is sorted again');
}

for (const view of ['top', 'schema', 'globe']) {
    const readSystem = () =>
        Promise.resolve({
            ...SYSTEM,
            objects: SYSTEM.objects.map((entry) => ({
                ...entry,
                equipment: entry.id === 'lorville' ? ['CLINIC'] : [],
            })),
        });
    const readMatches = () =>
        Promise.resolve({
            sections: [{ section: 'OWN_LAGER', places: [{ placeId: 'lorville', entries: 2 }] }],
        });
    const loadGlobe = () =>
        Promise.resolve({
            GlobeDrawing: class {
                draw() {}
            },
        });
    const page = await open({ readSystem, readMatches, loadGlobe });
    await page.choose(view);
    assert.equal(page.view(), `view.${view}{0}`);
    await page.click('starmap-list', { mapId: 'stanton' });
    const outposts = /map-group|krt-map-outpost/;
    assert.match(page.drawing.markup, outposts, view);

    await page.step('equipment:CLINIC');
    assert.doesNotMatch(page.drawing.markup, outposts, `${view} leaves out the others`);

    await page.layer('stock-own', true);
    assert.match(page.drawing.markup, /krt-map-stock-own"/, `${view} signs the stock`);

    await page.click('starmap-list', { mapId: 'lorville' });
    assert.match(page.row('lorville'), /aria-current="true"/, view);
    assert.match(page.drawing.markup, /is-selected[^]*krt-map-station/, `${view} marks the choice`);
}

/** How long the map rests before its names look for new spots, in milliseconds. */
const SETTLE = 200;

/** How long a name stays shown or away at least while the map moves, in milliseconds. */
const HOLD = 300;

/** Matches the name of the planet on the map. */
const HURSTON_NAME = /text-anchor="\w+">hurston/;

{
    const page = await open();
    await page.click('starmap-list', { mapId: 'stanton' });
    /** Which side of the planet its name stands on, or undefined without a name. */
    const side = () => /text-anchor="(\w+)">hurston/.exec(page.drawing.markup)?.[1];
    assert.equal(side(), 'start', 'the name stands to the right of the planet');
    page.haul(100, 0);
    assert.equal(side(), 'start', 'a name that still fits stays while the map moves');
    page.haul(130, 0);
    assert.equal(side(), undefined, 'one that no longer fits is left out, not moved elsewhere');
    page.drawAfter(SETTLE - 1);
    assert.equal(side(), undefined, 'the movement may go on');
    page.haul(5, 0);
    assert.equal(page.timersOf(SETTLE), 1, 'every step of a movement starts the wait anew');
    page.drawAfter(SETTLE);
    assert.ok(side() && side() !== 'start', 'at rest it finds another spot');

    page.spin(-10, [500, 400]);
    assert.equal(page.timersOf(SETTLE), 1, 'the wheel moves the map as well');
}

{
    const page = await open();
    await page.click('starmap-list', { mapId: 'stanton' });
    await page.press('+');
    page.haul(150, 0);
    assert.doesNotMatch(page.drawing.markup, HURSTON_NAME, 'its name is left out');
    page.keyDown('-');
    assert.match(page.drawing.markup, HURSTON_NAME, 'a cut places the names at once');
    assert.equal(page.timersOf(SETTLE), 0, 'nothing waits after a cut');
    page.allowMovement();
    page.keyDown('+');
    assert.equal(page.timersOf(SETTLE), 1, 'after a smooth movement they wait');
}

{
    const page = await open();
    await page.click('starmap-list', { mapId: 'stanton' });
    const level = page.crumbs();
    for (let turn = 0; turn < 40 && page.crumbs() === level; turn++) page.spin(-240, [732, 400]);
    assert.equal(page.timersOf(SETTLE), 1, 'the wheel is still turning');
    assert.match(page.drawing.markup, /lorville<\/text>/, 'a new level has its names at once');
}

{
    const page = await open({ loadGlobe });
    await page.choose('globe');
    await page.choose('top');
    await page.click('starmap-list', { mapId: 'stanton' });
    page.haul(230, 0);
    assert.doesNotMatch(page.drawing.markup, HURSTON_NAME, 'its name is left out');
    page.showView('globe');
    assert.match(page.drawing.markup, HURSTON_NAME, 'another view has its names at once');
}

{
    const page = await open();
    await page.click('starmap-list', { mapId: 'stanton' });
    page.haul(230, 0);
    assert.doesNotMatch(page.drawing.markup, HURSTON_NAME, 'its name is left out');
    page.moveClock(HOLD - 1);
    page.haul(-230, 0);
    assert.doesNotMatch(page.drawing.markup, HURSTON_NAME, 'it stays away for a moment');
    page.moveClock(1);
    page.haul(5, 0);
    assert.match(page.drawing.markup, HURSTON_NAME, 'then it is back while the map still moves');
    assert.equal(page.timersOf(SETTLE), 1, 'the map does not rest yet');

    page.moveClock(HOLD - 1);
    page.haul(225, 0);
    assert.match(page.drawing.markup, HURSTON_NAME, 'one that has just come back stays');
    page.moveClock(1);
    page.haul(5, 0);
    assert.doesNotMatch(page.drawing.markup, HURSTON_NAME, 'until its moment is over');
}
