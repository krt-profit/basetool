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

/** Opens a route page on its real templates for the node tests, with a backend made of answers. */

import { readFileSync } from 'node:fs';
import vm from 'node:vm';
import { bundleModule } from './flatten-module.mjs';
import { miniDocument } from './mini-dom.mjs';
import { CHOICES, SHIPS, TEXTS } from './route-harness.mjs';

const TEMPLATES = new URL('../src/main/resources/templates/traderoute/', import.meta.url);

/** What stands in for the modules that need a browser. */
const STUBS = {
    '/js/kernel/krt-fetch.js': 'export const krtFetch = window.krtFetch;',
    '/js/kernel/krt-live-sync.js': 'export const krtLiveSync = window.krtLiveSync;',
    '/js/kernel/krt-modal.js': 'export const krtModal = window.krtModal;',
    '/js/kernel/krt-small-map.js': 'export const smallMap = () => window.smallMap;',
    '/js/kernel/krt-searchable-select.js':
        'export const krtSearchableSelect = (field, options) => { field.searchable = options; };',
    '/js/kernel/toast.js': ['showFrontendErrorToast', 'showFrontendSuccessToast', 'showKrtConfirm']
        .map((name) => `export const ${name} = window.toasts.${name};`)
        .join('\n'),
};

/** The stand-ins of a page whose requests and toasts go through the real modules. */
const { '/js/kernel/krt-fetch.js': _fetch, '/js/kernel/toast.js': _toast, ...BROWSER_ONLY } = STUBS;

/** Answers like a server the browser reaches, or like none for the status 0. */
function response({ status, body, headers }) {
    if (status === 0) throw new TypeError('Failed to fetch');
    return new Response(status === 204 || body === null ? null : JSON.stringify(body), {
        status,
        headers: { 'Content-Type': 'application/json', ...headers },
    });
}

/**
 * Reads the markup of a template below `templates/traderoute`. The opening tag of a dialog, which
 * the shared wrapper would replace, gets the dialog's id and, where the page names it, its title.
 */
const template = (name) =>
    readFileSync(new URL(`${name}.html`, TEMPLATES), 'utf8')
        .replace(/<th:block (?=th:replace="[^"]*modalId='([^']+)')/g, '<th:block id="$1" ')
        .replace(/<th:block [^>]*titleId='([^']+)'[^>]*>/g, '$&<h2 id="$1"></h2>');

/** The compiled scripts of the pages opened so far. */
const scripts = new Map();

/** Bundles the scripts of a page once. */
function scriptOf(entries, real) {
    const key = JSON.stringify([entries, real]);
    if (!scripts.has(key)) {
        const files = entries.map((name) => `traderoute/${name}.js`);
        scripts.set(key, new vm.Script(bundleModule(files, real ? BROWSER_ONLY : STUBS)));
    }
    return scripts.get(key);
}

/** Tells an input from another field, as the scripts ask a browser. */
class InputElement {
    static [Symbol.hasInstance](element) {
        return element?.tagName === 'INPUT';
    }
}

/** Counts everything of the document as a node, as the press handling asks a browser. */
class PageNode {
    static ELEMENT_NODE = 1;

    static [Symbol.hasInstance](element) {
        return element?.nodeType !== undefined;
    }
}

/** Names a dialog, which a script hands over as its id or as its element. */
const idOf = (dialog) => dialog.id ?? dialog;

/** Waits until every promise that is due has run. */
export const settle = async () => {
    for (let round = 0; round < 5; round += 1) {
        await new Promise((resolve) => setImmediate(resolve));
    }
};

/** Joins rooms, whose listeners `topics` holds as one per room, until the last one leaves. */
function rooms(topics) {
    const listeners = new Map();
    return (topic, hear) => {
        const all = listeners.get(topic) ?? new Set();
        listeners.set(topic, all.add(hear));
        topics[topic] = {
            onChanged: (sections) => all.forEach((one) => one.onChanged(sections)),
            onResync: () => all.forEach((one) => one.onResync?.()),
            onDenied: () => all.forEach((one) => one.onDenied?.()),
        };
        return {
            unsubscribe: () => {
                all.delete(hear);
                if (all.size === 0) delete topics[topic];
            },
        };
    };
}

/** Keeps values like a browser's storage. */
function storage() {
    const held = new Map();
    return {
        getItem: (key) => held.get(key) ?? null,
        setItem: (key, value) => held.set(key, String(value)),
        removeItem: (key) => held.delete(key),
    };
}

/**
 * Opens a page.
 *
 * @param {object} page the page
 * @param {string[]} page.templates the templates its elements come from
 * @param {string | string[]} page.entry the scripts it loads, below `static/js/traderoute`
 * @param {Record<string, (payload: any) => { status?: number, body?: unknown, headers?: object,
 *     after?: Promise<unknown> }>} page.answers the backend, one answer per `METHOD address`, held back
 *     until `after`; anything else is a 404
 * @param {Record<string, string>} [page.data] the data of the page's root element
 * @param {string} [page.root] the id of that element
 * @param {string} [page.topic] the member's room, which the bar of a running flight hears
 * @param {string} [page.path] the path of its address
 * @param {string} [page.hash] the fragment of its address
 * @param {object} [page.work] the working state the tab kept
 * @param {object} [page.form] the form values the browser kept
 * @param {string} [page.around] further markup of the page
 * @param {boolean} [page.narrow] whether the page has the width of a phone
 * @param {Record<string, Promise<any>>} [page.slow] the reads that wait, each with what it answers
 * @param {object} [page.map] what reads and draws the small maps
 * @param {boolean} [page.real] whether requests and toasts go through the real modules of the kernel;
 *     an answer with the status 0 is a lost connection
 * @param {boolean} [page.agrees] what the member answers when the page asks, until `say` changes it to
 *     another answer or to the promise of one
 * @returns {Promise<any>} the document, what was asked and shown, and the exports of the scripts
 */
export async function openPage({
    templates,
    entry,
    answers,
    data = {},
    root,
    topic,
    path = '/trade-routes',
    hash = '',
    work,
    form,
    narrow = false,
    slow = {},
    map = null,
    agrees = true,
    real = false,
    around = '',
}) {
    const document = miniDocument(around + templates.map(template).join(''));
    for (const [key, value] of Object.entries(data)) {
        document.getElementById(root).dataset[key] = value;
    }
    if (topic) document.getElementById('flight-bar').dataset.liveSyncTopic = topic;
    const did = {
        asked: [],
        errors: [],
        successes: [],
        opened: [],
        closed: [],
        addresses: [],
        timers: [],
        topics: {},
        heard: {},
        receivers: {},
        swapped: [],
        observed: [],
        watched: new Map(),
        questions: [],
    };
    const answer = (method, url, payload, sent = {}) => {
        did.asked.push({
            call: `${method} ${url}`,
            payload: structuredClone(payload),
            headers: { ...sent },
        });
        const {
            status = 200,
            body = null,
            headers = {},
            after,
        } = answers[`${method} ${url}`]?.(payload) ?? { status: 404, body: { code: 'NOT_FOUND' } };
        return {
            status,
            body: structuredClone(body),
            headers,
            ok: status > 0 && status < 400,
            after,
        };
    };
    let sure = agrees;
    const tab = storage();
    const browser = storage();
    if (work) tab.setItem('trade_route_work', JSON.stringify(work));
    if (form) browser.setItem('trade_route_request', JSON.stringify(form));
    const window = {
        smallMap: map,
        krtRouteI18n: TEXTS,
        krtI18nText: (value) => value,
        addEventListener: (type, run) => (did.heard[type] ??= []).push(run),
        navigator: { onLine: true },
        matchMedia: (query) => ({
            matches: narrow === query.includes('max-width'),
            addEventListener() {},
        }),
        sessionStorage: tab,
        localStorage: browser,
        location: {
            hash,
            origin: 'https://basetool.test',
            pathname: path,
            search: '',
            assign: (address) => did.addresses.push(address),
        },
        history: {
            state: null,
            replaceState: (_state, _title, address) => did.addresses.push(address),
        },
        setTimeout: (run, delay) => did.timers.push({ run, delay }),
        clearTimeout: (handle) => delete did.timers[handle - 1],
        krtFetch: {
            write: async (request) => {
                const { method, url, payload, onSuccess, onError, errorMessage } = request;
                const { ok, status, body, headers, after } = answer(
                    method,
                    url,
                    payload,
                    request.headers,
                );
                await after;
                if (status === 0) request.onNetworkError?.();
                else if (ok) onSuccess?.(body);
                else if (!(await onError?.(status, body, { headers: new Headers(headers) })))
                    did.errors.push(body?.detail ?? errorMessage);
                return { ok, status, body };
            },
            swap: async ({ container }) => {
                did.swapped.push(container);
                return true;
            },
            getJson: async (url) => {
                if (slow[url]) return slow[url];
                const { ok, status, body, after } = answer('GET', url);
                await after;
                if (ok) return body;
                throw Object.assign(new Error('read'), { status, problem: body });
            },
        },
        krtLiveSync: {
            subscribe: rooms(did.topics),
            createReceiver: (receiver) => {
                did.receivers[receiver.topic] = receiver;
                return { apply() {}, retarget() {} };
            },
        },
        krtModal: {
            open: (dialog) => did.opened.push(idOf(dialog)),
            close: (dialog) => did.closed.push(idOf(dialog)),
            layerRoot: () => document.body,
        },
        toasts: {
            showFrontendErrorToast: (text) => did.errors.push(text),
            showFrontendSuccessToast: (text) => did.successes.push(text),
            showKrtConfirm: async (_title, text) => {
                did.questions.push(text);
                return sure;
            },
        },
    };
    Object.assign(globalThis, {
        document,
        window,
        location: window.location,
        Node: PageNode,
        HTMLInputElement: InputElement,
    });
    globalThis.MutationObserver = class {
        constructor(changed) {
            did.observed.push(changed);
        }

        observe() {}
    };
    globalThis.IntersectionObserver = class {
        constructor(seen) {
            this.seen = seen;
        }

        observe(element) {
            did.watched.set(element, this.seen);
        }

        disconnect() {
            for (const [element, seen] of did.watched) {
                if (seen === this.seen) did.watched.delete(element);
            }
        }
    };
    if (real) {
        Object.assign(window, { krtToastI18n: {} });
        Object.assign(globalThis, {
            setTimeout: window.setTimeout,
            fetch: async (url, { method = 'GET', body, headers } = {}) =>
                response(answer(method, url, body && JSON.parse(body), headers)),
        });
    }
    const module = scriptOf([entry].flat(), real).runInThisContext();

    await settle();
    return {
        module,
        window,
        document,
        did,
        asked: (call) => did.asked.filter((request) => request.call === call),
        kept: () => JSON.parse(tab.getItem('trade_route_work')),
        form: () => JSON.parse(browser.getItem('trade_route_request')),
        tab,
        scrollTo: async () => {
            for (const seen of new Set(did.watched.values())) seen([{ isIntersecting: true }]);
            await settle();
        },
        say: (answered) => {
            sure = answered;
        },
        resize: (phone) => {
            narrow = phone;
        },
        press: async (selector) => {
            const button = document.querySelector(selector);
            if (!button) throw new Error(`${selector} is not on the page`);
            button.click();
            await settle();
        },
    };
}

/** The answers every page needs before it shows a route. */
export const READS = {
    'GET /api/proxy/trade-routes/choices': () => ({ body: CHOICES }),
    'GET /api/proxy/trade-routes/choices/ships': () => ({ body: SHIPS }),
    'GET /api/proxy/trade-routes/saved': () => ({ body: [{}, {}] }),
    'GET /api/proxy/trade-routes/ratings?terminalId=a&terminalId=b': () => ({ body: {} }),
    'GET /api/proxy/trade-routes/choices/ship-types/cutlass/drives': () => ({
        body: { drives: [] },
    }),
};
