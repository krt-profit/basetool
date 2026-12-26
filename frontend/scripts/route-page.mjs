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
    .map((line) => /^(\/api\/\S+) ([A-Z]+) ->/.exec(line))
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

/**
 * Reads the markup of a template below `templates/traderoute`. The opening tag of a dialog, which
 * the shared wrapper would replace, gets the dialog's id.
 */
const template = (name) =>
    readFileSync(new URL(`${name}.html`, TEMPLATES), 'utf8').replace(
        /<th:block (?=th:replace="[^"]*modalId='([^']+)')/g,
        '<th:block id="$1" ',
    );

/** Tells an input from another field, as the scripts ask a browser. */
class InputElement {
    static [Symbol.hasInstance](element) {
        return element?.tagName === 'INPUT';
    }
}

/** The codes of a refused write whose page can be loaded anew. */
const STALE = ['OPTIMISTIC_LOCK', 'PESSIMISTIC_LOCK'];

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

/** Waits until every promise that is due has run. */
export const settle = async () => {
    for (let round = 0; round < 5; round += 1) {
        await new Promise((resolve) => setImmediate(resolve));
    }
};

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
 * @param {string} page.entry the script it loads, below `static/js/traderoute`
 * @param {Record<string, (payload: any) => { status?: number, body?: unknown, headers?: object }>} page.answers
 *     the backend, one answer per `METHOD address`, or a promise of one; the status 0 is a lost
 *     connection, and anything else is a 404. An address the frontend does not serve fails the test.
 *     After a lost connection or an answer of the edge, error messages stay silent until the next
 *     regular answer
 * @param {Record<string, string>} [page.data] the data of the page's root element
 * @param {string} [page.root] the id of that element
 * @param {string} [page.hash] the fragment of its address
 * @param {object} [page.work] the working state the tab kept
 * @param {object} [page.form] the form values the browser kept
 * @param {string} [page.around] further markup of the page
 * @param {boolean} [page.narrow] whether the page has the width of a phone
 * @param {Record<string, Promise<any>>} [page.slow] the reads that wait, each with what it answers
 * @param {boolean} [page.agrees] what the member answers when the page asks
 * @returns {Promise<any>} the document, what was asked and shown, the messages the member sees in the
 *     lines of the page and of a dialog, and the exports of the scripts
 */
export async function openPage({
    templates,
    entry,
    answers,
    data = {},
    root,
    hash = '',
    work,
    form,
    narrow = false,
    slow = {},
    agrees = true,
    around = '',
}) {
    const document = miniDocument(around + templates.map(template).join(''));
    for (const [key, value] of Object.entries(data)) {
        document.getElementById(root).dataset[key] = value;
    }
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
        receivers: {},
        swapped: [],
        observed: [],
        questions: [],
        widths: [],
    };
    let isDown = false;
    const showError = (text) => (isDown ? did.muted : did.errors).push(text);
    const answer = async (method, url, payload) => {
        if (!isServed(method, url)) {
            setImmediate(() => {
                throw new Error(`the frontend does not serve ${method} ${url}`);
            });
        }
        did.asked.push({ call: `${method} ${url}`, payload: structuredClone(payload) });
        const {
            status = 200,
            body = null,
            headers = {},
        } = (await answers[`${method} ${url}`]?.(payload)) ?? {
            status: 404,
            body: { code: 'NOT_FOUND' },
        };
        isDown = isMaintenance(status, headers);
        return { status, body: structuredClone(body), headers, ok: status >= 200 && status < 400 };
    };
    /** Shows a refusal nobody took care of; one of an older state offers to load the page anew. */
    const refuse = (status, body, errorMessage) => {
        showError(body?.detail ?? errorMessage);
        if (status === 409 && STALE.includes(body?.code) && agrees) did.reloads += 1;
    };
    const tab = storage();
    const shown = new Set();
    const browser = storage();
    if (work) tab.setItem('trade_route_work', JSON.stringify(work));
    if (form) browser.setItem('trade_route_request', JSON.stringify(form));
    const window = {
        krtRouteI18n: TEXTS,
        krtI18nText: (value) => value,
        addEventListener() {},
        matchMedia: () => {
            const query = {
                matches: !narrow,
                addEventListener: (_type, hear) =>
                    did.widths.push((matches) => {
                        query.matches = matches;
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
            pathname: '/trade-routes',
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
            write: async (options) => {
                const { method, url, payload, onSuccess, errorMessage } = options;
                const { ok, status, body, headers } = await answer(method, url, payload);
                if (status === 0) {
                    if (!(await options.onNetworkError?.())) showError(errorMessage);
                    return { ok: false, status, body: null };
                }
                if (ok) onSuccess?.(body);
                else if (
                    !(await options.onError?.(status, body, { headers: new Headers(headers) }))
                )
                    refuse(status, body, errorMessage);
                return { ok, status, body };
            },
            swap: async ({ container }) => {
                did.swapped.push(container);
                return true;
            },
            getJson: async (url) => {
                if (slow[url]) return slow[url];
                const { ok, status, body } = await answer('GET', url);
                if (ok) return body;
                throw Object.assign(new Error('read'), { status, problem: body });
            },
        },
        krtLiveSync: {
            subscribe: (topic, hear) => (did.topics[topic] = hear),
            createReceiver: (receiver) => {
                did.receivers[receiver.topic] = receiver;
                return { apply() {}, beginRefresh: () => () => {}, retarget() {} };
            },
        },
        krtModal: {
            open: (id) => {
                did.opened.push(id);
                shown.add(id);
            },
            close: (id) => {
                did.closed.push(id);
                shown.delete(id);
                document.getElementById(id)?.fire('close');
            },
            isOpen: (id) => shown.has(id),
            topmost: () => (shown.size > 0 ? [...shown].at(-1) : null),
        },
        toasts: {
            showFrontendErrorToast: showError,
            showFrontendSuccessToast: (text) => did.successes.push(text),
            showKrtConfirm: async (_title, text) => {
                did.questions.push(text);
                return agrees;
            },
        },
    };
    Object.assign(globalThis, {
        document,
        window,
        location: window.location,
        Node: { ELEMENT_NODE: 1 },
        HTMLInputElement: InputElement,
    });
    globalThis.MutationObserver = class {
        constructor(changed) {
            did.observed.push(changed);
        }

        observe() {}
    };
    const module = vm.runInThisContext(bundleModule(`traderoute/${entry}.js`, STUBS));
    await settle();
    return {
        module,
        document,
        answers,
        did,
        asked: (call) => did.asked.filter((request) => request.call === call),
        kept: () => JSON.parse(tab.getItem('trade_route_work')),
        form: () => JSON.parse(browser.getItem('trade_route_request')),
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
        resize: (isWide) => did.widths.forEach((hear) => hear(isWide)),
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
