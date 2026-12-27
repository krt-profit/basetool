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

/** Opens the starmap on a running flight for the node tests. */

import { readFileSync } from 'node:fs';
import { bundleModule } from './flatten-module.mjs';
import { flight, later } from './flight-harness.mjs';
import { stop } from './route-harness.mjs';
import { open } from './starmap-page-harness.mjs';

export const ID = '00000000-0000-0000-0000-000000000001';
export const ROUTE = 'starmap-route';
export const BODY = 'starmap-route-body';

/** What tells the style sheet how high the row of buttons is. */
export const ROOM = '--map-actions-height';

/** Lets everything that is due run, without a timer. */
export const settle = () => new Promise((resolve) => setImmediate(resolve));

/** Copies a value into the realm of the page. */
export const copy = (value) => (value === null ? null : JSON.parse(JSON.stringify(value)));

/** Builds a flight over places of the map. */
export function flying(extra = {}) {
    const built = flight(['a', 'b', 'c'], { id: ID, ...extra });
    const places = ['lorville', 'twin-a', 'sun'];
    built.route.stops = places.map((placeId, index) => stop('abc'[index], [], { placeId }));
    return built;
}

/** Marks the loading jobs of a flight as done. */
export const ticked = (state) => ({
    ...state,
    loadingJobs: state.loadingJobs.map((each) => ({ ...each, actualScu: 10, actualPrice: 5 })),
});

/** The real layer of the flight view, whose opening only tells the test what it works with. */
const LAYER = readFileSync(
    new URL('../src/main/resources/static/js/traderoute/flight-layer.js', import.meta.url),
    'utf8',
).replace('export function openFlight(', 'function openInLayer(');

/** The script the route tool adds to the page, on stand-ins for the browser and the other pages. */
const VIEW = bundleModule('traderoute/starmap-route.js', {
    '/js/kernel/krt-fetch.js': 'export const krtFetch = window.krtFetch;',
    '/js/kernel/krt-live-sync.js': 'export const krtLiveSync = window.liveSync;',
    '/js/kernel/toast.js':
        'export const showFrontendErrorToast = (text) => window.toasts.push(text);\nexport const showFrontendSuccessToast = showFrontendErrorToast;',
    '/js/traderoute/rating-report.js': 'export const openReportDialog = () => {};',
    '/js/kernel/krt-modal.js':
        'export const krtModal = { open() {}, close: () => window.closeView?.() };',
    '/js/kernel/krt-searchable-select.js': 'export const krtSearchableSelect = () => {};',
    '/js/traderoute/flight-layer.js': `${LAYER}
export const openFlight = (ports) => window.views.push(ports);
window.cancelOpening = () => dropWish();
`,
    '/js/traderoute/route-reads.js': `import { StopRatings } from '/js/traderoute/rating-objects.js';
export const readRatings = async () => new StopRatings(await window.readRated());
export const readRouteChoices = () => window.readChoices();`,
    '/js/traderoute/browser-flight.js': `
import { FlightStore } from '/js/traderoute/flight-store.js';
export const timers = {
    later: (run, delay) => window.setTimeout(run, delay),
    cancel: (handle) => window.clearTimeout(handle),
};
export const flightAt = (home) => new FlightStore({
    home,
    attempt: { meet: () => false },
    fetch: window.flightFetch,
    online: () => window.connected,
    visible: () => document.visibilityState !== 'hidden',
    now: () => window.now(),
    ...timers,
});
`,
    '/js/traderoute/member-flight.js': `
import { flightAt } from '/js/traderoute/browser-flight.js';
export const memberFlight = flightAt('/flight');
window.memberFlight = memberFlight;
`,
    '/js/kernel/krt-map-extensions.js':
        'export const extendMap = (start) => window.mapExtensions.push(start);',
});

const TEXTS = `
window.krtRouteI18n = new Proxy({}, { get: (_t, key) => \`\${String(key)}<{0}|{1}>\` });
window.toasts = [];
window.connected = true;
window.now = () => Date.now();
window.views = [];
window.reads = 0;
window.readRated = () => Promise.reject(new Error('down'));
window.readChoices = async () => { window.reads += 1; return { limits: { historySteps: 50 } }; };
window.flightFetch = {
    getJson: async (url) => window.serve('GET', { url }),
    write: async (request) => window.serve(request.method, request),
};
`;

/** A backend that holds the member's flight. */
export class Backend {
    constructor(state) {
        this.state = state;
        this.steps = [];
        this.counters = [];
        this.fails = false;
        this.code = null;
        /** What the server refuses everything about the flight with, null while it answers. */
        this.refusal = null;
    }

    /** Answers a request. */
    async serve(method, request) {
        if (this.refusal) return this.refuse(method, request);
        if (method === 'GET') {
            if (!this.fails) return copy(this.state);
            const status = this.code ? 404 : 503;
            throw Object.assign(new Error('refused'), { status, problem: { code: this.code } });
        }
        const answer = this.step(request.payload);
        if (!answer.ok) request.onError(answer.status, {});
        return answer;
    }

    /** Refuses a request, as the page hears it. */
    refuse(method, { onError, onLost }) {
        const { status, code = null } = this.refusal;
        const problem = { code, detail: `refused ${status}` };
        if (method === 'GET') throw Object.assign(new Error('refused'), { status, problem });
        if (status >= 500) onLost();
        else onError(status, problem);
        return { ok: false, status, body: null };
    }

    /** Moves the convoy unless the member saw an older state. */
    step({ fromStep, toStep, stepCounter }) {
        this.counters.push(stepCounter);
        this.steps.push(`${fromStep}>${toStep}`);
        const outdated = this.state.step !== fromStep || this.state.stepCounter !== stepCounter;
        if (this.state.step !== toStep) {
            if (outdated) return { ok: false, status: 409, body: null };
            this.state = later(this.state, { step: toStep });
        }
        return { ok: true, status: 200, body: copy(this.state) };
    }
}

/** Opens the starmap on a flight. */
export async function openFlight(
    state,
    { backend = new Backend(state), real = null, readRated = null, ...options } = {},
) {
    const page = await open({
        parts: real ? { [BODY]: real.getElementById(BODY) } : {},
        address: `?flight=${ID}`,
        ...options,
        scripts: [
            TEXTS,
            (window) => {
                window.serve = (method, request) => backend.serve(method, request);
                if (readRated) window.readRated = readRated;
                window.focusOf = real && (() => real.activeElement);
            },
            "if (window.focusOf) Object.defineProperty(document, 'activeElement', { get: () => window.focusOf() });",
            VIEW,
        ],
    });
    const list = () => page.element(BODY).markup;
    /** Reads what a drawn button carries. */
    const drawn = (what) => {
        const [, mapFlightStep] = list().match(
            new RegExp(`data-map-flight="${what}" data-map-flight-step="(\\d+)"`),
        );
        return { mapFlight: what, mapFlightStep };
    };
    return {
        ...page,
        backend,
        list,
        drawn,
        press: (what, dataset = drawn(what)) => page.click(BODY, dataset),
        /** Taps a button without waiting for a timer. */
        tap: async (what) => {
            const target = {
                dataset: drawn(what),
                closest: (selector) => (selector.includes('button') ? target : null),
            };
            page.element(BODY).fire('click', { target });
            await settle();
        },
        /** Reads the flight anew, as the bar of the page does after a signal. */
        signal: async () => {
            page.window.memberFlight.read();
            await page.rest();
        },
    };
}
