/**
 * Tests what a stored navigation change does when the lists cannot be read again: the member is
 * told that the change is saved and the display is old (REQ-UI-032, REQ-FE-036). The nav modules
 * run on the real transport in a vm context with a scripted fetch.
 */

import assert from 'node:assert/strict';
import test from 'node:test';
import vm from 'node:vm';
import { flattenModule, UI_STUBS } from './flatten-module.mjs';

const STUBS = {
    ...UI_STUBS,
    '/js/kernel/event-delegation.js':
        'const krtEvents = { on(type, name, handler) { handlers[name] = handler; } };',
    '/js/kernel/krt-i18n.js': 'function krtI18nText(value, key) { return value || key; }',
    '/js/kernel/krt-reorder.js': 'const krtReorder = {};',
    '/js/kernel/nav-appearance.js': 'function applyAppearance() {}',
    '/js/kernel/toast.js': `
        function showFrontendErrorToast(text) { toast('error', text); }
        function showFrontendSuccessToast(text) { toast('success', text); }
        function showKrtConfirm() { return Promise.resolve(false); }`,
};

/** What the nav modules import: one instance each, as in the browser. */
const IMPORTED = [
    'dataset-version',
    'event-delegation',
    'krt-fetch',
    'krt-reorder',
    'nav-appearance',
    'nav-favourite-order',
    'nav-preferences',
    'toast',
].map((name) => `/js/kernel/${name}.js`);

const MENU = 'GET /navigation/menu';
const NOT_REFRESHED = ['error', 'saved, display old'];

/** An element that only carries data attributes. */
class FakeElement {
    /** @param {Record<string, string>} dataset the data attributes */
    constructor(dataset) {
        this.dataset = dataset;
        this.disabled = false;
    }

    /** @returns {FakeElement} the element itself, which carries every attribute the modules look up */
    closest() {
        return this;
    }
}

/**
 * @param {number} status the HTTP status
 * @param {object} [body] the JSON body
 * @returns {Response} the answer
 */
function json(status, body = {}) {
    return new Response(JSON.stringify(body), {
        status,
        headers: { 'Content-Type': 'application/json' },
    });
}

/**
 * The script of a nav module with everything it imports; a function scope keeps its own names apart
 * from those of the modules it shares.
 *
 * @param {string} module the module below `static/js/kernel`
 * @returns {string} the script text
 */
function scriptOf(module) {
    const shared = flattenModule(
        IMPORTED.map((path) => path.replace('/js/', '')),
        STUBS,
    );
    const nothing = Object.fromEntries(IMPORTED.map((path) => [path, '']));
    return `${shared}\n(() => {\n${flattenModule(`kernel/${module}`, nothing)}\n})();`;
}

/**
 * Loads a nav module on a page whose stored state hides the missions page under version 7.
 *
 * @param {string} module the module below `static/js/kernel`
 * @param {Record<string, Response>} answers the answer by method and path
 * @returns {object} the page: its state element, toasts, requests and a way to press a control
 */
function load(module, answers) {
    const state = new FakeElement({
        version: '3',
        keys: '',
        hiddenVersion: '7',
        hiddenKeys: 'missions.list',
        orderMemberVersion: '2',
        tabbarMemberVersion: '4',
        conflict: 'other window',
        hiddenError: 'not hidden',
    });
    const fresh = new FakeElement({ version: '3', hiddenVersion: '8' });
    const stateOnly = (element) => (selector) =>
        selector === '[data-favourites-state]' ? element : null;
    const handlers = {};
    const toasts = [];
    const requests = [];
    const context = vm.createContext({
        handlers,
        toast: (kind, text) => toasts.push([kind, text]),
        Response,
        URL,
        console: { warn() {} },
        setTimeout,
        HTMLElement: FakeElement,
        HTMLButtonElement: FakeElement,
        ErrorEvent: class {},
        CustomEvent: class {},
        DOMParser: class {
            parseFromString() {
                return { querySelector: stateOnly(fresh) };
            }
        },
        addEventListener() {},
        dispatchEvent() {},
        location: { origin: 'https://example.test' },
        krtFetchI18n: { refreshFailed: NOT_REFRESHED[1] },
        document: {
            querySelector: stateOnly(state),
            querySelectorAll: () => [],
            getElementById: () => null,
            addEventListener() {},
            dispatchEvent() {},
        },
        fetch(url, init) {
            const request = `${init.method} ${url}`;
            requests.push({ request, body: init.body && JSON.parse(init.body) });
            return Promise.resolve(answers[request]);
        },
    });
    context.window = context;
    vm.runInContext(scriptOf(module), context);
    return {
        state,
        toasts,
        requests,
        async press(name, dataset) {
            const control = new FakeElement(dataset);
            handlers[name](control);
            while (control.disabled) {
                await new Promise((resolve) => setImmediate(resolve));
            }
        },
    };
}

const UNHIDE = ['nav-unhide', { entryKey: 'missions.list', label: 'Einsätze' }];
const HIDDEN = 'PUT /navigation/hidden';

test('showing a page again sends the version the page was rendered with and takes the new state', async () => {
    const page = load('nav-edit.js', { [HIDDEN]: json(200), [MENU]: new Response('') });

    await page.press(...UNHIDE);

    assert.deepEqual(page.requests, [
        { request: HIDDEN, body: { keys: [], version: 7 } },
        { request: MENU, body: undefined },
    ]);
    assert.equal(page.state.dataset.hiddenVersion, '8');
    assert.equal(page.state.dataset.hiddenKeys, '');
    assert.deepEqual(page.toasts, []);
});

test('a stored change whose lists cannot be read again says so', async () => {
    const page = load('nav-edit.js', {
        [HIDDEN]: json(200),
        [MENU]: new Response('', { status: 500 }),
    });

    await page.press(...UNHIDE);

    assert.deepEqual(page.toasts, [NOT_REFRESHED]);
});

test('a refused change says why', async () => {
    const stale = load('nav-edit.js', { [HIDDEN]: json(409), [MENU]: new Response('') });
    await stale.press(...UNHIDE);
    assert.deepEqual(stale.toasts, [['error', 'other window']]);

    const failed = load('nav-edit.js', { [HIDDEN]: json(500) });
    await failed.press(...UNHIDE);
    assert.deepEqual(failed.toasts, [['error', 'not hidden']]);
});

test('the default order says so', async () => {
    const page = load('nav-order.js', {
        'POST /navigation/order/member/reset': json(200),
        [MENU]: new Response('', { status: 500 }),
    });

    await page.press('nav-order-reset', { mode: 'member' });

    assert.deepEqual(page.toasts, [NOT_REFRESHED]);
});

test('the automatic tab bar says so', async () => {
    const page = load('nav-tabbar.js', {
        'PUT /navigation/tab-bar/member': json(200),
        [MENU]: new Response('', { status: 500 }),
    });

    await page.press('tabbar-reset', { tabbarMode: 'member' });

    assert.deepEqual(page.toasts, [NOT_REFRESHED]);
});

test('the full reset does not claim success over old lists', async () => {
    const page = load('nav-reset.js', {
        'POST /navigation/reset': json(200, { appearance: {} }),
        [MENU]: new Response('', { status: 500 }),
    });

    await page.press('nav-reset-confirm', { done: 'reset done' });

    assert.deepEqual(page.toasts, [NOT_REFRESHED]);
});
