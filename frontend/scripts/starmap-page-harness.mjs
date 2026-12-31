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
import { TEXTS } from './starmap-dictionary.mjs';

/** The builder of markup, which an extension of the page shares with it. */
const MARKUP_SCRIPT = `(() => { ${flattenModule('kernel/krt-html.js')} })()`;

const source = flattenModule('starmap/starmap.js', {
    '/js/kernel/krt-html.js': 'const krtHtml = window.krtHtml;',
    '/js/kernel/krt-fetch.js': 'const krtFetch = window.krtFetch;',
    '/js/kernel/krt-catalog-search.js': '',
    '/js/kernel/krt-live-sync.js': 'const krtLiveSync = window.liveSync;',
    '/js/kernel/krt-combobox-sources.js': 'const krtComboboxRemoteSources = window.goodSources;',
    '/js/kernel/krt-searchable-select.js': 'const krtSearchableSelect = window.offerGoods;',
    '/js/starmap/starmap-globe-loader.js':
        'const offersGlobe = () => window.loadGlobe !== null; const loadGlobe = () => window.loadGlobe();',
    '/js/kernel/krt-map-extensions.js': 'const mapStarters = () => window.mapExtensions;',
});

/** The page's script. Its `Math` is a local value: painting a planet looks it up millions of times, and a
 * look-up in the globals of a context is slow. */
const PAGE_SCRIPT = `((Math) => { ${source} })(Math)`;

/** The map area of the page, in pixels. */
export const AREA = { width: 1000, height: 800 };

/** The height of a row of the place list, in pixels. */
export const ROW_HEIGHT = 48;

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

    contains(node) {
        return node?.region === this;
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

/** A button in the row of filter chips. */
class ChipButton extends PagePart {
    constructor(row, name, mapFilter) {
        super(name);
        this.row = row;
        this.dataset = { mapFilter };
    }

    focus() {
        if (this.row.document.activeElement === this) return;
        this.row.document.activeElement = this;
        this.row.focusedChips.push(this.id);
    }

    hasAttribute() {
        return false;
    }

    closest() {
        return this;
    }
}

/**
 * The row of filter chips, which remembers what was scrolled into view and which buttons took the
 * focus. New markup makes new buttons, and a replaced one loses the focus.
 */
class ChipsPart extends PagePart {
    /** @type {{ name: string, where: object }[]} */
    seen = [];

    /** The names of the buttons that took the focus. */
    focusedChips = [];

    /** @type {ChipButton[]} */
    buttons = [];

    constructor(id, document) {
        super(id);
        this.document = document;
    }

    set innerHTML(value) {
        this.markup = String(value);
        if (this.contains(this.document.activeElement)) this.document.activeElement = null;
        const names = this.children.map(({ name }) => name);
        this.buttons = [...this.markup.matchAll(/<button[^>]* data-map-filter="([^"]*)"/g)].map(
            ([, step], at) => new ChipButton(this, names[at] ?? 'reset', step),
        );
    }

    contains(element) {
        return this.buttons.includes(element);
    }

    querySelectorAll(selector) {
        return selector === '.filter-chip__remove'
            ? this.buttons.slice(0, this.children.length)
            : this.buttons;
    }

    /** Clicks the button of a step, which takes the focus first unless the browser gives it none. */
    press(step, focuses = true) {
        const target = this.buttons.find(({ dataset }) => dataset.mapFilter === step);
        this.document.activeElement = focuses ? target : null;
        this.fire('click', { target });
    }

    /** Makes a part of the row by its name. */
    partOf(name) {
        return { name, scrollIntoView: (where) => this.seen.push({ name, where }) };
    }

    get children() {
        return [...this.markup.matchAll(/<span class="filter-chip__text" title="([^"]*)"/g)].map(
            ([, name]) => this.partOf(name),
        );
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

/** The key of the stored choices. */
const CHOICES_KEY = 'starmap_choices';

/** The longest a member waits without noticing, in milliseconds. */
const MOMENT = 1000;

export const TWINS = ['twin-a', 'twin-b', 'twin-c'];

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

export const OVERVIEW = {
    systems: [
        {
            id: 'stanton',
            name: 'Stanton',
            checksum: 'a',
            counts: [{ kind: 'STATION', count: 4, shownAtFirst: 4 }],
        },
    ],
    connections: [],
    maxMeasuringPoints: 10,
};

/** Waits until every promise that is due has run. */
const settle = () => new Promise((resolve) => setImmediate(resolve));

/** Names what a read of a place asks for: the place, then the part below it. */
function placeRead({ pathname, searchParams }) {
    return [searchParams.get('id'), ...pathname.split('/').slice(3)].join('/');
}

/** Opens the page over one system and hands out its parts and what a member does with them. */
export async function open({
    readSystem = () => Promise.resolve(SYSTEM),
    readPlace = () => Promise.resolve({}),
    readStock = () => Promise.resolve({ entries: 0, sections: [] }),
    measure = () => Promise.resolve({ ok: false, status: 0, body: null }),
    readShips = () => Promise.resolve({ own: [], types: [] }),
    readDrives = () => Promise.resolve({ fitKnown: true, drives: [] }),
    readMatches = () => Promise.resolve({ sections: [] }),
    goodSources = {},
    tab = new Map(),
    pageWidth = AREA.width,
    loadGlobe = null,
    stored = null,
    avoided = null,
    onStore = () => {},
    address = '',
    state = null,
    prepare = () => {},
    readObject = (id) =>
        SYSTEM.objects.some((object) => object.id === id)
            ? Promise.resolve({ id, systemId: 'stanton' })
            : Promise.reject(Object.assign(new Error('missing'), { status: 404 })),
    overview = () => OVERVIEW,
    extensions = [],
    scripts = [],
    parts = {},
    readRoute = () => Promise.reject(new Error('no route')),
} = {}) {
    const { document, globals } = fakePage({ path: '/starmap', search: address });
    const returning = new Map();
    document.hidden = false;
    const listen = (type, hear) => {
        const earlier = returning.get(type);
        returning.set(type, (event) => {
            earlier?.(event);
            hear(event);
        });
    };
    Object.assign(globals.window, { addEventListener: listen });
    Object.assign(document, { addEventListener: listen });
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
        'starmap-voice': new VoicePart('starmap-voice'),
        'starmap-chips': new ChipsPart('starmap-chips', document),
        'starmap-measure-ship': new SelectPart('starmap-measure-ship'),
        'starmap-measure-drive': new SelectPart('starmap-measure-drive'),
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
        ...parts,
    };
    const element = (id) => (elements[id] ??= new PagePart(id));
    document.getElementById = element;
    document.documentElement = { lang: 'de' };
    document.createElement = () => new PagePart();
    document.createElementNS = () => new PagePart();
    element('starmap').clientWidth = pageWidth;
    element('starmap-details').hidden = true;
    element('starmap-updates').hidden = true;
    element('starmap').dataset.hangarTopic = 'hangar:me';
    element('starmap-route').dataset.ratingsEnabled = 'true';
    element('starmap-places').dataset.sheet = 'half';
    element('starmap-details').dataset.sheet = 'half';
    /** The history of the browser: the addresses, the last one on screen. */
    const visited = [address];
    /** The state of each of them, and the entries the member went back from. */
    const states = [state];
    const undone = [];
    const { location } = globals.window;
    const goTo = (next, url) => {
        states[states.length - 1] = structuredClone(next);
        if (url === undefined) return;
        location.search = url.slice(location.pathname.length);
        visited[visited.length - 1] = location.search;
    };
    /** The listeners of each room. */
    const rooms = new Map();
    const waiting = { frames: [], timers: new Map(), started: 0 };
    const motion = { reduced: true };
    /** @type {string[]} */
    const asked = [];
    /** @type {string[][]} */
    const measured = [];
    /** @type {object[]} */
    const conditions = [];
    const kept = new Map([
        [CHOICES_KEY, JSON.stringify(stored)],
        ['trade_route_avoidances', JSON.stringify(avoided)],
    ]);
    Object.assign(globals.window, {
        mapExtensions: extensions,
        krtMapI18n: TEXTS,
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
                if (url.startsWith('/api/proxy/')) return readRoute(url);
                const address = new URL(url, 'https://map.test');
                const { pathname, searchParams } = address;
                const part = pathname.split('/')[2];
                if (pathname === '/starmap/measurements/ships') return readShips();
                if (pathname === '/starmap/measurements/drives') {
                    return readDrives(searchParams.get('shipTypeId'));
                }
                if (pathname === '/starmap/overview') return Promise.resolve(overview());
                if (pathname === '/starmap/objects') return readObject(searchParams.get('id'));
                if (part === 'matches') return readMatches(url.split('/matches/')[1]);
                if (part === 'places') {
                    const isStock = pathname.startsWith('/starmap/places/stock');
                    return (isStock ? readStock : readPlace)(placeRead(address));
                }
                if (part === 'systems') return readSystem(url);
                throw new Error(`the page asks for an unknown address: ${url}`);
            },
        },
        history: {
            get state() {
                return states.at(-1);
            },
            pushState: (next, _title, url) => {
                undone.length = 0;
                visited.push('');
                states.push(null);
                goTo(next, url);
            },
            replaceState: (next, _title, url) => goTo(next, url),
        },
        liveSync: {
            subscribe: (topic, handlers) => {
                const listeners = rooms.get(topic) ?? new Set();
                rooms.set(topic, listeners.add(handlers));
                return {
                    unsubscribe: () => {
                        listeners.delete(handlers);
                        if (listeners.size === 0) rooms.delete(topic);
                    },
                };
            },
        },
        queueMicrotask,
        requestAnimationFrame: (step) => waiting.frames.push(step),
        cancelAnimationFrame: () => {},
        getComputedStyle: ({ tokens }) => ({
            getPropertyValue: (name) => tokens?.[name] ?? '#808080',
        }),
        matchMedia: (query) => ({ matches: motion.reduced && query.includes('reduced-motion') }),
        setTimeout: (run, delay = 0) => {
            waiting.started += 1;
            waiting.timers.set(waiting.started, { run, delay });
            return waiting.started;
        },
        clearTimeout: (id) => waiting.timers.delete(id),
        localStorage: {
            getItem: (key) => kept.get(key) ?? null,
            setItem: (key, value) => {
                kept.set(key, value);
                if (key === CHOICES_KEY) onStore(JSON.parse(value));
            },
        },
        sessionStorage: {
            getItem: (key) => tab.get(key) ?? null,
            setItem: (key, value) => tab.set(key, value),
            removeItem: (key) => tab.delete(key),
        },
        loadGlobe,
        goodSources,
        offerGoods: (select, { remoteSource, noResultsText }) => {
            select.noResultsText = noResultsText;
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
        HTMLInputElement: FakeElement,
        HTMLSelectElement: class {},
        Node: FakeElement,
        ResizeObserver: class {
            constructor(run) {
                this.run = run;
            }

            observe(part) {
                const sizeOf = () => `${part.clientWidth} x ${part.clientHeight}`;
                observers.push({ run: this.run, sizeOf, seen: sizeOf() });
                queueMicrotask(() => this.run());
            }
        },
    });
    prepare(element);
    vm.runInContext(MARKUP_SCRIPT, context);
    for (const script of scripts) {
        if (typeof script === 'function') script(globals.window);
        else vm.runInContext(script, context);
    }
    vm.runInContext(PAGE_SCRIPT, context);
    /** Runs the timers whose time comes within some milliseconds. */
    const elapse = (within) => {
        for (const [id, { run, delay }] of [...waiting.timers]) {
            if (delay <= within && waiting.timers.delete(id)) run();
        }
    };
    /** Draws the frame the page asked for. */
    const drawFrame = () => {
        for (const step of waiting.frames.splice(0)) step(clock.now);
    };
    /** Lets loading, frames and short timers finish. */
    const rest = async () => {
        for (let round = 0; round < 6; round++) {
            await settle();
            drawFrame();
            elapse(MOMENT);
        }
    };
    await rest();
    const canvas = element('starmap-canvas');
    /** Makes a button of a region that carries data attributes. */
    const buttonOf = (region, dataset) => {
        const target = Object.assign(new PagePart(), { region, isConnected: true });
        target.dataset = dataset;
        const names = [
            'button',
            ...Object.keys(dataset).map(
                (key) => `[data-${key.replace(/[A-Z]/g, (letter) => `-${letter.toLowerCase()}`)}]`,
            ),
        ];
        target.closest = (selector) =>
            selector.split(',').some((one) => names.includes(one.trim())) ? target : null;
        return target;
    };
    /** Clicks within a region on a button that carries data attributes. */
    const clickOn = async (region, dataset) => {
        region.fire('click', { target: buttonOf(region, dataset) });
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
        drawFrame();
    };
    /** Gives the map area another size, as the browser does when a panel opens beside it. */
    const resize = async (width, height) => {
        [canvas.clientWidth, canvas.clientHeight] = [width, height];
        const changed = observers.filter(({ sizeOf, seen }) => sizeOf() !== seen);
        for (const one of changed) one.seen = one.sizeOf();
        for (const run of new Set(changed.map((one) => one.run))) run();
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
        document,
        visited,
        /** Goes one step back in the history of the browser. */
        back: async () => {
            undone.push([visited.pop(), states.pop()]);
            location.search = visited.at(-1);
            returning.get('popstate')();
            await rest();
        },
        /** Goes one step forward again. */
        forward: async () => {
            const [query, next] = undone.pop();
            visited.push(query);
            states.push(next);
            location.search = query;
            returning.get('popstate')();
            await rest();
        },
        /** What a reload of the page finds in the address bar. */
        entry: () => ({ address: visited.at(-1), state: states.at(-1) }),
        /** Tells the page that others changed something, and waits until it has followed. */
        changed: async (topic, sections) => {
            rooms.get(topic).forEach(({ onChanged }) => onChanged(sections));
            elapse(3_000);
            await rest();
        },
        /** Tells the page that a room is there again after a lost connection. */
        reconnected: async (topic) => {
            rooms.get(topic).forEach(({ onResync }) => onResync());
            elapse(3_000);
            await rest();
        },
        rooms,
        /** Tells the page that its window has the focus again. */
        windowFocused: () => returning.get('focus')(),
        /** Tells the page that the browser has a connection again. */
        online: () => returning.get('online')(),
        /** Tells the page that its tab is in front again or no longer. */
        tabShown: (shown) => {
            document.hidden = !shown;
            document.visibilityState = shown ? 'visible' : 'hidden';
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
        window: globals.window,
        drawing,
        asked,
        measured,
        conditions,
        /** Reads what the browser remembers of the page. */
        remembered: () => JSON.parse(kept.get(CHOICES_KEY)),
        /** Changes a field of the measurement. */
        change: async (id, change) => {
            const target = Object.assign(element(id), change);
            element('starmap-measure').fire('change', { target });
            await rest();
        },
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
        /** Presses a button of a region and hands out what releases it there, which is its click. */
        hold: (id, dataset) => {
            const target = buttonOf(element(id), dataset);
            returning.get('pointerdown')({ isPrimary: true, button: 0, target });
            return async () => {
                returning.get('pointerup')({ isPrimary: true });
                returning.get('click')({ target });
                element(id).fire('click', { target });
                await rest();
            };
        },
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
            drawFrame();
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
        /** Lists what the live region has said. */
        said: () => element('starmap-voice').said,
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
            drawFrame();
        },
        /** Presses a key and draws one frame, without a rest after it. */
        keyDown: (key) => {
            canvas.fire('keydown', { key, repeat: false });
            drawFrame();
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
            drawFrame();
        },
        wheel: async (deltaY, at) => {
            spin(deltaY, at);
            await rest();
        },
        /** Turns the wheel and draws one frame, without a rest after it. */
        spin,
    };
}

/** Opens the page in a view; the drawing of *3D* does nothing here. */
export const openIn = (view, options) =>
    open({
        stored: { view },
        loadGlobe: () =>
            Promise.resolve({
                GlobeDrawing: class {
                    draw() {}
                },
            }),
        ...options,
    });
