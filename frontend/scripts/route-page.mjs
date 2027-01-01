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

/** What the frontend serves, one `address METHOD -> …` a line. */
const SERVED = readFileSync(
    new URL('../src/test/resources/security/route-gate-snapshot.txt', import.meta.url),
    'utf8',
)
    .split('\n')
    .map((line) => /^(\/\S+) ([A-Z]+) ->/.exec(line))
    .filter(Boolean)
    .map(([, address, method]) => ({
        method,
        address: new RegExp(`^${address.replace(/\{[^}]+\}/g, '[^/]+')}$`),
    }));

/** Whether the frontend serves an address. */
const isServed = (method, url) =>
    SERVED.some((route) => route.method === method && route.address.test(url.split('?')[0]));

/** Whether an answer means that the application did not answer, as the kernel tells it. */
const isMaintenance = (status, headers) =>
    status === 0 ||
    status === 502 ||
    status === 504 ||
    (status === 503 && headers['X-Basetool-Maintenance'] === '1');

/** The answer of the edge for an application that does not answer. */
export const EDGE = { status: 503, headers: { 'X-Basetool-Maintenance': '1' } };

/** What stands in for the modules that need a browser. */
const STUBS = {
    '/js/kernel/krt-fetch.js': 'export const krtFetch = window.krtFetch;',
    '/js/kernel/krt-live-sync.js': 'export const krtLiveSync = window.krtLiveSync;',
    '/js/kernel/krt-modal.js': 'export const krtModal = window.krtModal;',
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
function scriptOf(entries, real, deferredMap) {
    const key = JSON.stringify([entries, real, deferredMap]);
    if (!scripts.has(key)) {
        const files = entries.map((name) => `traderoute/${name}.js`);
        const planner = entries.includes('trade-routes-planner');
        if (planner) files.push('traderoute/planner-results.js', 'traderoute/planner-flight.js');
        if (deferredMap) files.unshift('starmap/planner-map-loader.js');
        const bundle = bundleModule(files, real ? BROWSER_ONLY : STUBS).replace(
            "import('/js/starmap/starmap-small-map.js')",
            "window.loadMap().then(() => __modules['/js/kernel/krt-small-map.js'].offerSmallMap(window.smallMap))",
        );
        const script = planner
            ? bundle.replace(
                  /import\('(\/js\/traderoute\/planner-(?:flight|results)\.js)'\)/g,
                  "window.loadPlanner('$1').then(() => __modules['$1'])",
              )
            : bundle;
        scripts.set(key, new vm.Script(script));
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

/** The code of a refused write whose page can be loaded anew. */
const STALE = 'OPTIMISTIC_LOCK';

/** Makes an answer that arrives when the test says so. */
export function later() {
    let arrive;
    const answer = new Promise((resolve) => (arrive = resolve));
    return {
        answer,
        arrive: async (value) => {
            arrive(value);
            await settle();
        },
    };
}

/**
 * Makes the answers of one address, each of which arrives when the test says so.
 *
 * @returns {{ next: () => Promise<any>, arrive: (nth: number, value: any) => Promise<void>, count: () => number }}
 *     answers the next request, lets the answer to one arrive, and counts the requests
 */
export function laterEach() {
    const answers = [];
    return {
        next: () => {
            answers.push(later());
            return answers.at(-1).answer;
        },
        arrive: (nth, value) => answers[nth].arrive(value),
        count: () => answers.length,
    };
}

/**
 * Reads the texts a page gives its scripts out of the fragment of the template that provides them.
 *
 * @param {string} name the template
 * @param {string} fragment the name of the fragment
 * @returns {Record<string, string>} each text as its name with its placeholders
 */
export function textsOf(name, fragment) {
    const [, inside] = readFileSync(new URL(`${name}.html`, TEMPLATES), 'utf8').split(
        `th:fragment="${fragment}"`,
    );
    const [block] = inside.split('</script>');
    return Object.fromEntries(
        [...block.matchAll(/'([\w.]+)': \/\*\[\[/g)].map(([, key]) => [key, `${key}<{0}|{1}>`]),
    );
}

/** Waits until every promise that is due has run. */
export const settle = async () => {
    for (let round = 0; round < 5; round += 1) {
        await new Promise((resolve) => setImmediate(resolve));
    }
};

/**
 * Lays out a strip of two tabs that is wider than its page: the first tab ends left of what shows and
 * the second begins right of it.
 *
 * @param {any} strip the strip
 * @returns {any} the strip
 */
export function wideStrip(strip) {
    Object.assign(strip, { clientWidth: 200, scrollWidth: 500 });
    const places = [
        [strip, 0, 200],
        [strip.children[0], -100, 0],
        [strip.children[1], 300, 400],
    ];
    for (const [element, left, right] of places) {
        element.getBoundingClientRect = () => ({ left, right, width: right - left });
    }
    return strip;
}

/** The read of the ratings of the stops a and b. */
export const READ_RATINGS = 'GET /api/proxy/trade-routes/ratings?terminalId=a&terminalId=b';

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
 *     until `after`, or a promise of one; the status 0 is a lost connection, and anything else is a 404.
 *     An address the frontend does not serve fails the test. After a lost connection or an answer of the
 *     edge, error messages stay silent until the next regular answer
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
 * @param {() => Promise<void>} [page.loadMap] resolves when the renderer is available
 * @param {object} [page.map] what reads and draws the small maps
 * @param {Record<string, Record<string, string>>} [page.texts] the dictionaries of the page by their
 *     name, one with every text of the route tool when left out
 * @param {(path: string) => Promise<void>} [page.loadPlanner] controls deferred planner imports
 * @param {boolean} [page.real] whether requests and toasts go through the real modules of the kernel
 * @param {boolean} [page.agrees] what the member answers when the page asks, until `say` changes it to
 *     another answer or to the promise of one
 * @returns {Promise<any>} the document, what was asked and shown, the messages the member sees in the
 *     lines of the page and of a dialog, and the exports of the scripts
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
    loadMap,
    agrees = true,
    loadPlanner = async () => {},
    real = false,
    around = '',
    texts = { krtRouteI18n: TEXTS },
}) {
    const document = miniDocument(around + templates.map(template).join(''));
    for (const [key, value] of Object.entries(data)) {
        document.getElementById(root).dataset[key] = value;
    }
    if (topic) document.getElementById('flight-bar').dataset.liveSyncTopic = topic;
    const did = {
        asked: [],
        errors: [],
        muted: [],
        reloads: 0,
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
        widths: [],
    };
    let isDown = false;
    const showError = (text) => (isDown ? did.muted : did.errors).push(text);
    const answer = async (method, url, payload, sent = {}) => {
        if (!isServed(method, url)) {
            setImmediate(() => {
                throw new Error(`the frontend does not serve ${method} ${url}`);
            });
        }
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
        } = (await answers[`${method} ${url}`]?.(payload)) ?? {
            status: 404,
            body: { code: 'NOT_FOUND' },
        };
        const told = structuredClone(body);
        await after;
        isDown = isMaintenance(status, headers);
        return { status, body: told, headers, ok: status >= 200 && status < 400 };
    };
    /** Shows a refusal nobody took care of; one of an older state offers to load the page anew. */
    const refuse = async (status, body, errorMessage) => {
        showError(body?.detail ?? errorMessage);
        if (status === 409 && body?.code === STALE && (await sure)) did.reloads += 1;
    };
    let sure = agrees;
    const tab = storage();
    const shown = new Set();
    const browser = storage();
    if (work) tab.setItem('trade_route_work', JSON.stringify(work));
    if (form) browser.setItem('trade_route_request', JSON.stringify(form));
    const window = {
        smallMap: map,
        loadMap,
        ...texts,
        krtI18nText: (value, key) => value ?? key,
        addEventListener: (type, run) => (did.heard[type] ??= []).push(run),
        navigator: { onLine: true },
        matchMedia: (text) => {
            const isMet = () => narrow === text.includes('max-width');
            const query = {
                matches: isMet(),
                addEventListener: (_type, hear) =>
                    did.widths.push(() => {
                        query.matches = isMet();
                        hear();
                    }),
            };
            return query;
        },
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
            replaceState: (_state, _title, address) => {
                did.addresses.push(address);
                window.location.hash = new URL(address, window.location.origin).hash;
            },
        },
        setTimeout: (run, delay) => did.timers.push({ run, delay }),
        clearTimeout: (handle) => delete did.timers[handle - 1],
        krtFetch: {
            write: async (options) => {
                const { method, url, payload, onSuccess, errorMessage } = options;
                const { ok, status, body, headers } = await answer(
                    method,
                    url,
                    payload,
                    options.headers,
                );
                if (status === 0) {
                    if (!(await options.onNetworkError?.())) showError(errorMessage);
                    return { ok: false, status, body: null };
                }
                if (ok) onSuccess?.(body);
                else if (
                    !(await options.onError?.(status, body, { headers: new Headers(headers) }))
                )
                    await refuse(status, body, errorMessage);
                return { ok, status, body };
            },
            swap: async ({ container }) => {
                did.swapped.push(container);
                return true;
            },
            getJson: async (url) => {
                if (slow[url]) return slow[url];
                const { ok, status, body, after } = await answer('GET', url);
                await after;
                if (ok) return body;
                throw Object.assign(new Error('read'), { status, problem: body });
            },
        },
        krtLiveSync: {
            subscribe: rooms(did.topics),
            createReceiver: (receiver) => {
                did.receivers[receiver.topic] = receiver;
                return { apply() {}, beginRefresh: () => () => {}, retarget() {} };
            },
        },
        krtModal: {
            open: (dialog, { focus } = {}) => {
                if (focus?.closest('.krt-modal-foot')) {
                    throw new Error(`${idOf(dialog)} opens on a button that acts`);
                }
                did.opened.push(idOf(dialog));
                shown.add(idOf(dialog));
            },
            close: (dialog) => {
                const id = idOf(dialog);
                did.closed.push(id);
                shown.delete(id);
                document.getElementById(id)?.fire('close');
            },
            isOpen: (dialog) => shown.has(idOf(dialog)),
            topmost: () => (shown.size > 0 ? [...shown].at(-1) : null),
            layerRoot: () => document.body,
        },
        toasts: {
            showFrontendErrorToast: showError,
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

        takeRecords() {
            return [];
        }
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
                response(await answer(method, url, body && JSON.parse(body), headers)),
        });
    }
    window.loadPlanner = loadPlanner;
    const module = scriptOf([entry].flat(), real, Boolean(loadMap)).runInThisContext();
    if (map && !loadMap) module.offerSmallMap(map);

    await settle();
    return {
        module,
        window,
        document,
        answers,
        did,
        asked: (call) => did.asked.filter((request) => request.call === call),
        kept: () => JSON.parse(tab.getItem('trade_route_work')),
        form: () => JSON.parse(browser.getItem('trade_route_request')),
        tab,
        changeHash: (next) => {
            window.location.hash = next;
            for (const hear of did.heard.hashchange ?? []) hear();
        },
        scrollTo: async () => {
            for (const seen of new Set(did.watched.values())) seen([{ isIntersecting: true }]);
            await settle();
        },
        say: (answered) => {
            sure = answered;
        },
        notice: () => {
            const line = document.querySelector('[data-page-notice]');
            return line.hidden ? null : line.textContent;
        },
        dialogNotice: (id) => {
            const line = document.querySelector(`#${id} [data-dialog-notice]`);
            return line.closest('[hidden]') ? null : line.textContent;
        },
        dismiss: (id) => window.krtModal.close(id),
        dialog: () => window.krtModal.topmost(),
        resize: (isWide) => {
            narrow = !isWide;
            did.widths.forEach((hear) => hear());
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
    'GET /api/proxy/trade-routes/choices/ships?summary=true': () => ({ body: SHIPS }),
    'GET /api/proxy/trade-routes/saved': () => ({ body: [{}, {}] }),
    [READ_RATINGS]: () => ({ body: {} }),
    'GET /api/proxy/trade-routes/choices/ship-types/cutlass/drives': () => ({
        body: { drives: [] },
    }),
};
