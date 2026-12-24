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
 * Opens the starmap page over one star system for the node tests: a member's clicks, keys, zooms and
 * typing, and what map, list, details and voice show of it.
 */

import vm from 'node:vm';
import { FakeElement, fakePage } from './fake-page.mjs';
import { flattenModule } from './flatten-module.mjs';

const source = flattenModule('starmap/starmap.js', {
    '/js/kernel/krt-fetch.js': 'const krtFetch = window.krtFetch;',
    '/js/kernel/krt-searchable-select.js': 'const krtSearchableSelect = () => {};',
    '/js/starmap/starmap-globe-loader.js':
        'const offersGlobe = () => window.loadGlobe !== null; const loadGlobe = () => window.loadGlobe();',
});

/** The map area of the page, in pixels. */
export const AREA = { width: 1000, height: 800 };

/** An element that finds the parts it is given and remembers what was scrolled into view. */
class PagePart extends FakeElement {
    constructor(id = '', parts = {}) {
        super(id);
        this.parts = parts;
        this.markup = '';
        this.scrollTop = 0;
        this.scrolled = [];
        this.style = { setProperty() {}, removeProperty() {} };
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
            return { scrollIntoView: () => this.scrolled.push(this.scrollTop), focus() {} };
        }
        return this.parts[selector] ?? null;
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

    closest() {
        return null;
    }

    focus() {}

    setPointerCapture() {}

    getBoundingClientRect() {
        return { left: 0, top: 0 };
    }
}

/** A field of options that keeps what was chosen until its markup is written again. */
class SelectPart extends PagePart {
    set innerHTML(value) {
        this.markup = String(value);
        this.options = [...this.markup.matchAll(/<option value="([^"]*)"( selected)?>/g)].map(
            ([, option, selected]) => this.option(option, selected !== undefined),
        );
        this.value = (this.options.find((each) => each.defaultSelected) ?? this.options[0])?.value;
    }

    option(value, defaultSelected) {
        const choose = (selected) => {
            if (selected) this.value = value;
            else if (this.value === value) this.value = this.options[0].value;
        };
        return {
            value,
            defaultSelected,
            set selected(selected) {
                choose(selected);
            },
        };
    }

    querySelectorAll(selector) {
        return selector.includes('option') ? this.options : [];
    }
}

/** The live region, which remembers every text it was given. */
class VoicePart extends PagePart {
    set textContent(value) {
        super.textContent = value;
        (this.said ??= []).push(value);
    }

    get textContent() {
        return super.textContent;
    }
}

/** One object of an answer at a position in kilometres. */
export function object(id, kind, [x, y, z], extra = {}) {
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

const TWINS = ['twin-a', 'twin-b', 'twin-c'];

export const SYSTEM = {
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

/** Waits until every promise that is due has run. */
const settle = () => new Promise((resolve) => setImmediate(resolve));

/** Opens the page over one system and hands out its parts and what a member does with them. */
export async function open({
    readSystem = () => Promise.resolve(SYSTEM),
    readPlace = () => Promise.resolve({}),
    readStock = () => Promise.resolve({ entries: 0, sections: [] }),
    measure = () => Promise.resolve({ ok: false, status: 0, body: null }),
    readShips = () => Promise.resolve({ own: [], types: [] }),
    readDrives = () => Promise.resolve({ fitKnown: true, drives: [] }),
    tab = new Map(),
    pageWidth = AREA.width,
    loadGlobe = null,
    stored = null,
    avoided = null,
} = {}) {
    const { document, globals } = fakePage({ path: '/starmap' });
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
    const drawing = new PagePart('drawing');
    const observers = [];
    const elements = {
        'starmap-voice': new VoicePart('starmap-voice'),
        'starmap-measure-ship': new SelectPart('starmap-measure-ship'),
        'starmap-measure-drive': new SelectPart('starmap-measure-drive'),
        'starmap-menu': new PagePart('starmap-menu', menu),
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
    element('starmap').clientWidth = pageWidth;
    element('starmap-details').hidden = true;
    element('starmap-places').dataset.sheet = 'half';
    element('starmap-details').dataset.sheet = 'half';
    const waiting = { frames: [], timers: [] };
    /** @type {string[]} */
    const asked = [];
    /** @type {string[][]} */
    const measured = [];
    /** @type {object[]} */
    const conditions = [];
    const kept = new Map([
        ['starmap_choices', JSON.stringify(stored)],
        ['trade_route_avoidances', JSON.stringify(avoided)],
    ]);
    Object.assign(globals.window, {
        krtMapI18n: new Proxy({}, { get: (_target, key) => `${String(key)}{0}` }),
        krtI18nText: (value) => value,
        krtFetch: {
            write: async ({ payload, onError }) => {
                const { points, ...rest } = JSON.parse(JSON.stringify(payload));
                measured.push(points);
                conditions.push(rest);
                const answer = await measure(payload, measured.length);
                const headers = new Map(Object.entries(answer.headers ?? {}));
                if (!answer.ok && answer.status > 0)
                    onError(answer.status, answer.body, { headers });
                return answer;
            },
            getJson: (url) => {
                asked.push(url);
                if (url.endsWith('/measurements/ships')) return readShips();
                if (url.includes('/ship-types/')) return readDrives(url.split('/')[4]);
                return url.endsWith('/overview')
                    ? Promise.resolve({
                          systems: [
                              {
                                  id: 'stanton',
                                  name: 'Stanton',
                                  counts: [{ kind: 'STATION', count: 4, shownAtFirst: 4 }],
                              },
                          ],
                          connections: [],
                      })
                    : url.includes('/places/')
                      ? (url.includes('/stock') ? readStock : readPlace)(
                            url.split('/').slice(3).join('/'),
                        )
                      : readSystem(url);
            },
        },
        requestAnimationFrame: (step) => waiting.frames.push(step),
        cancelAnimationFrame: () => {},
        getComputedStyle: () => ({ getPropertyValue: () => '#808080' }),
        matchMedia: (query) => ({ matches: query.includes('reduced-motion') }),
        setTimeout: (run) => waiting.timers.push(run),
        clearTimeout: () => waiting.timers.splice(0),
        localStorage: {
            getItem: (key) => kept.get(key) ?? null,
            setItem: (key, value) => kept.set(key, value),
        },
        sessionStorage: {
            getItem: (key) => tab.get(key) ?? null,
            setItem: (key, value) => tab.set(key, value),
            removeItem: (key) => tab.delete(key),
        },
        loadGlobe,
    });
    const clock = { now: 0 };
    const context = vm.createContext({
        ...globals,
        performance: { now: () => clock.now },
        HTMLElement: FakeElement,
        HTMLInputElement: FakeElement,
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
    /** Lets loading, frames and timers finish. */
    const rest = async () => {
        for (let round = 0; round < 6; round++) {
            await settle();
            for (const step of waiting.frames.splice(0)) step(clock.now);
            for (const run of waiting.timers.splice(0)) run();
        }
    };
    await rest();
    const canvas = element('starmap-canvas');
    /** Clicks an element that carries data attributes. */
    const click = async (id, dataset) => {
        const target = new PagePart();
        target.dataset = dataset;
        target.closest = () => target;
        element(id).fire('click', { target });
        await rest();
    };
    /** Gives the map area another size, as the browser does when a panel opens beside it. */
    const resize = async (width, height) => {
        [canvas.clientWidth, canvas.clientHeight] = [width, height];
        for (const run of observers) run();
        await rest();
    };
    return {
        resize,
        /** Changes the avoided places in another tab, and tells the page so. */
        avoidElsewhere: async (lists) => {
            kept.set('trade_route_avoidances', JSON.stringify(lists));
            returning.get('storage')({ key: 'trade_route_avoidances' });
            await rest();
        },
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
        measured,
        conditions,
        /** Reads what the browser remembers of the page. */
        remembered: () => JSON.parse(kept.get('starmap_choices')),
        /** Changes a field of the measurement. */
        change: async (id, change) => {
            const target = Object.assign(element(id), change);
            element('starmap-measure').fire('change', { target });
            await rest();
        },
        rest,
        click,
        type: async (term) => {
            element('starmap-search').value = term;
            element('starmap-search').fire('input', {});
            await rest();
        },
        choose: async (view) => {
            const target = new PagePart();
            target.dataset = { mapView: view };
            target.closest = () => target;
            menu['.map-menu__panel'].fire('click', { target });
            await rest();
        },
        view: () => menu['[data-map-view-name]'].textContent,
        views: () => menu['[data-map-views]'].markup,
        /** Lists what the live region has said. */
        said: () => element('starmap-voice').said,
        voice: () => element('starmap-voice').textContent,
        list: () => element('starmap-list').markup,
        crumbs: () => element('starmap-crumbs').markup,
        press: async (key) => {
            canvas.fire('keydown', { key, repeat: false });
            await rest();
        },
        wheel: async (deltaY, [clientX, clientY]) => {
            clock.now += 1000;
            canvas.fire('wheel', { deltaY, deltaMode: 0, clientX, clientY });
            await rest();
        },
    };
}
