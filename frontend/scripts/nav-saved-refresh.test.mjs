/**
 * Tests what a navigation change does once the server answered: a stored one takes over the stored
 * keys and versions and re-reads the lists, and says that it is saved and the display is old when
 * they cannot be read (REQ-UI-032, REQ-FE-036). The nav modules run on the real transport in a vm
 * context with a scripted fetch.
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
    '/js/kernel/krt-reorder.js':
        'const krtReorder = { attach(options) { lists.push(options); return { syncBounds() {} }; } };',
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
const HIDDEN = 'PUT /navigation/hidden';
const FAVOURITES = 'PUT /navigation/favourites';
const BOTH = 'PUT /navigation/favourites-and-hidden';
const ORDER_RESET = 'POST /navigation/order/member/reset';
const TAB_BAR = 'PUT /navigation/tab-bar/member';
const GROUPS = 'PUT /navigation/order/member/groups';
const RESET = 'POST /navigation/reset';

const UNHIDE = ['nav-unhide', { entryKey: 'missions.list', label: 'Einsätze' }];
const SWAP = ['tabbar-swap', { tabbarMode: 'member', slotIndex: '0', direction: '1' }];
const NOT_REFRESHED = ['error', 'saved, display old'];
const CONFLICT = ['error', 'other window'];

/** Ends the selector of a move control and names its item and its direction. */
const MOVE_CONTROL = /-key="([^"]+)"\] \[data-reorder-move="(up|down)"\]$/;

/** An element that only carries data attributes. */
class FakeElement {
    /** @param {Record<string, string>} dataset the data attributes */
    constructor(dataset) {
        this.dataset = dataset;
        this.disabled = false;
    }

    /** Takes the focus the transport gives back after a held entry. */
    focus() {}

    /** @returns {FakeElement} the element itself, which carries every attribute the modules look up */
    closest() {
        return this;
    }

    /**
     * @param {string} name the attribute's name
     * @returns {string | null} whether a star is pressed, else the navigation mode of a list
     */
    getAttribute(name) {
        return name === 'aria-pressed' ? (this.dataset.pressed ?? null) : 'main';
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
 * The script of nav modules with everything they import; a function scope keeps the names of each
 * apart from those of the modules it shares.
 *
 * @param {string[]} modules the modules below `static/js/kernel`
 * @returns {string} the script text
 */
function scriptOf(modules) {
    const shared = flattenModule(
        IMPORTED.map((path) => path.replace('/js/', '')),
        STUBS,
    );
    const nothing = Object.fromEntries(IMPORTED.map((path) => [path, '']));
    const own = modules.map(
        (module) => `(() => {\n${flattenModule(`kernel/${module}`, nothing)}\n})();`,
    );
    return [shared, ...own].join('\n');
}

/**
 * The answer that renders the navigation.
 *
 * @param {Record<string, string>} state the data attributes of its state element
 * @returns {Response} the answer
 */
function menu(state) {
    return new Response(JSON.stringify(state));
}

/** @returns {Response} an answer without the navigation */
function unreadable() {
    return new Response('', { status: 500 });
}

/** Lets every pending promise reaction run. */
function settled() {
    return new Promise((resolve) => setImmediate(resolve));
}

/**
 * Loads nav modules on a page that hides the missions page and has one favourite.
 *
 * @param {string | string[]} modules the modules below `static/js/kernel`
 * @param {Record<string, (Response | Error)[]>} answers the answers in turn by method and path
 * @param {string} [favourites] the stored favourites
 * @returns {object} the page: its state element, lists, toasts, requests and a way to press a control
 */
function load(modules, answers, favourites = 'orders.list') {
    const state = new FakeElement({
        loaded: 'true',
        version: '3',
        keys: favourites,
        hiddenVersion: '7',
        hiddenKeys: 'missions.list',
        orderMemberVersion: '2',
        tabbarMemberVersion: '4',
        tabbarMemberStored: 'a b c',
        conflict: CONFLICT[1],
        hiddenError: 'not hidden',
        orderError: 'not ordered',
    });
    const list = new FakeElement({});
    list.innerHTML = 'old lists';
    const live = new FakeElement({ announceShown: '{name} shown' });
    const containers = {
        '#sidebar .nav-mode[data-nav-mode]': list,
        '#sidebar .nav-favourites[data-favourites-mode]': new FakeElement({}),
    };
    const reordered = [];
    const controls = new Set();
    const focused = [];
    const focusable = (name) =>
        Object.assign(new FakeElement({}), {
            getClientRects: () => [{}],
            focus: () => focused.push([name, list.innerHTML]),
        });
    const moveControl = (selector) => {
        const name = MOVE_CONTROL.exec(selector)?.slice(1).join(' ');
        return controls.has(name) ? focusable(name) : null;
    };
    const single = {
        '[data-trigger="nav-edit-toggle"]': focusable('toggle'),
        '[data-favourites-state]': state,
        '[data-nav-live]': live,
    };
    const handlers = {};
    const toasts = [];
    const requests = [];
    const lists = [];
    const closed = [];
    const context = vm.createContext({
        handlers,
        lists,
        toast: (kind, text) => toasts.push([kind, text]),
        Response,
        URL,
        CSS: { escape: (key) => key },
        console: { warn() {} },
        setTimeout,
        HTMLElement: FakeElement,
        HTMLButtonElement: FakeElement,
        ErrorEvent: class {},
        CustomEvent: class {
            constructor(type, init) {
                this.type = type;
                this.detail = init?.detail;
            }
        },
        DOMParser: class {
            parseFromString(text) {
                const fresh = text ? new FakeElement(JSON.parse(text)) : null;
                return {
                    querySelector(selector) {
                        if (selector === '[data-favourites-state]') {
                            return fresh;
                        }
                        return selector.startsWith('.nav-mode') ? { innerHTML: 'new lists' } : null;
                    },
                };
            }
        },
        addEventListener() {},
        dispatchEvent() {},
        location: { origin: 'https://example.test' },
        krtModal: { close: (dialog) => closed.push(dialog.id) },
        krtFetchI18n: { refreshFailed: NOT_REFRESHED[1] },
        document: {
            querySelector: (selector) => single[selector] ?? moveControl(selector),
            querySelectorAll: (selector) => [containers[selector] ?? []].flat(),
            getElementById: (id) => (id === 'navigation-reset-modal' ? { id } : null),
            addEventListener() {},
            dispatchEvent(event) {
                if (event.type === 'krt:nav-favourites-reordered') {
                    reordered.push(event.detail.keys.join(' '));
                }
            },
        },
        async fetch(url, init) {
            const request = `${init.method} ${url}`;
            requests.push([request, init.body && JSON.parse(init.body)]);
            const answer = answers[request].shift();
            if (answer instanceof Error) {
                throw answer;
            }
            return answer;
        },
    });
    context.window = context;
    vm.runInContext(scriptOf([modules].flat()), context);
    return {
        state: state.dataset,
        list,
        live,
        reordered,
        controls,
        focused,
        /**
         * Hands the first item's move up to the groups or the favourites as krtReorder does.
         *
         * @param {'groups' | 'favourites'} kind the moved list
         * @param {string[]} keys the keys in their new order
         * @param {boolean} [isConnected] whether the moved rows are still on the page
         * @returns {Promise<boolean>} whether the move was stored
         */
        async move(kind, keys, isConnected = true) {
            const rows = keys.map((key) =>
                Object.assign(new FakeElement({ groupKey: key, entryKey: key }), { isConnected }),
            );
            return lists[kind === 'groups' ? 0 : 1].persist({ row: rows[0], rows, from: 1, to: 0 });
        },
        toasts,
        closed,
        requests,
        /** @returns {Array<[string, object]>} the requests that wrote */
        writes: () => requests.filter(([request]) => request !== MENU),
        async press(name, dataset) {
            const control = new FakeElement(dataset);
            handlers[name](control);
            while (control.disabled) {
                await settled();
            }
            await settled();
        },
    };
}

test('a stored change shows the lists as the server has them and announces itself', async () => {
    const page = load('nav-edit.js', {
        [HIDDEN]: [json(200, { keys: [], version: 8 })],
        [MENU]: [menu({ loaded: 'true', hiddenVersion: '9', hiddenKeys: 'hangar.overview' })],
    });

    await page.press(...UNHIDE);

    assert.deepEqual(page.requests, [
        [HIDDEN, { keys: [], version: 7 }],
        [MENU, undefined],
    ]);
    assert.equal(page.list.innerHTML, 'new lists');
    assert.equal(page.state.hiddenVersion, '9');
    assert.equal(page.state.hiddenKeys, 'hangar.overview');
    assert.equal(page.live.textContent, 'Einsätze shown');
    assert.deepEqual(page.toasts, []);
});

test('the full reset reports success once the lists are read', async () => {
    const page = load('nav-reset.js', {
        [RESET]: [json(200, { appearance: {} })],
        [MENU]: [menu({ loaded: 'true' })],
    });

    await page.press('nav-reset-confirm', { done: 'reset done' });

    assert.equal(page.list.innerHTML, 'new lists');
    assert.deepEqual(page.toasts, [['success', 'reset done']]);
});

for (const [name, answer] of [
    ['an error', unreadable],
    ['no navigation', () => new Response('')],
    ['a navigation without preferences', () => menu({ loaded: 'false', hiddenVersion: '0' })],
    ['a lost connection', () => new TypeError('offline')],
]) {
    test(`a stored change says that the display is old after ${name}`, async () => {
        const page = load('nav-edit.js', {
            [HIDDEN]: [json(200, { keys: [], version: 8 })],
            [MENU]: [answer()],
        });

        await page.press(...UNHIDE);

        assert.deepEqual(page.toasts, [NOT_REFRESHED]);
        assert.equal(page.list.innerHTML, 'old lists');
        assert.equal(page.live.textContent, undefined);
        assert.equal(page.state.loaded, 'true');
        assert.equal(page.state.hiddenVersion, '8');
        assert.equal(page.state.hiddenKeys, '');
        assert.equal(page.state.keys, 'orders.list');
    });
}

for (const { name, module, press, writes } of [
    {
        name: 'hidden pages',
        module: 'nav-edit.js',
        press: UNHIDE,
        writes: [
            [HIDDEN, { keys: [], version: 7 }, { keys: [], version: 8 }],
            [HIDDEN, { keys: [], version: 8 }, { keys: [], version: 9 }],
        ],
    },
    {
        name: 'favourites',
        module: 'nav-edit.js',
        press: ['nav-clear-favourites', {}],
        writes: [
            [FAVOURITES, { keys: [], version: 3 }, { keys: [], version: 4 }],
            [FAVOURITES, { keys: [], version: 4 }, { keys: [], version: 5 }],
        ],
    },
    {
        name: 'favourites and hidden pages',
        module: 'nav-edit.js',
        press: ['nav-hide', { entryKey: 'orders.list' }],
        writes: [
            [
                BOTH,
                {
                    favourites: { keys: [], version: 3 },
                    hidden: { keys: ['missions.list', 'orders.list'], version: 7 },
                },
                {
                    favourites: { keys: [], version: 4 },
                    hidden: { keys: ['missions.list', 'orders.list'], version: 8 },
                },
            ],
            [
                HIDDEN,
                { keys: ['missions.list', 'orders.list'], version: 8 },
                { keys: ['missions.list', 'orders.list'], version: 9 },
            ],
        ],
    },
    {
        name: 'the order',
        module: 'nav-order.js',
        press: ['nav-order-reset', { mode: 'member' }],
        writes: [
            [ORDER_RESET, { version: 2 }, { scopes: {}, version: 3 }],
            [ORDER_RESET, { version: 3 }, { scopes: {}, version: 4 }],
        ],
    },
    {
        name: 'the tab bar',
        module: 'nav-tabbar.js',
        press: SWAP,
        writes: [
            [
                TAB_BAR,
                { slots: ['b', 'a', 'c'], version: 4 },
                { slots: ['b', 'a', 'c'], version: 5 },
            ],
            [
                TAB_BAR,
                { slots: ['a', 'b', 'c'], version: 5 },
                { slots: ['a', 'b', 'c'], version: 6 },
            ],
        ],
    },
]) {
    test(`${name}: the next change starts from the stored one although no list was read`, async () => {
        const answers = { [MENU]: [unreadable(), unreadable()] };
        writes.forEach(([request, , stored]) => (answers[request] ??= []).push(json(200, stored)));
        const page = load(module, answers);

        await page.press(...press);
        await page.press(...press);

        assert.deepEqual(
            page.writes(),
            writes.map(([request, body]) => [request, body]),
        );
        assert.deepEqual(page.toasts, [NOT_REFRESHED, NOT_REFRESHED]);
    });
}

test('of two quick changes the second starts from the stored first', async () => {
    const page = load('nav-edit.js', {
        [HIDDEN]: [
            json(200, { keys: [], version: 8 }),
            json(200, { keys: ['hangar.overview'], version: 9 }),
        ],
        [MENU]: [unreadable(), menu({ loaded: 'true' })],
    });

    await Promise.all([
        page.press(...UNHIDE),
        page.press('nav-hide', { entryKey: 'hangar.overview' }),
    ]);

    assert.deepEqual(page.writes(), [
        [HIDDEN, { keys: [], version: 7 }],
        [HIDDEN, { keys: ['hangar.overview'], version: 8 }],
    ]);
});

test('the full reset takes over every section and does not claim success over old lists', async () => {
    const page = load('nav-reset.js', {
        [RESET]: [
            json(200, {
                favourites: { keys: [], version: 4 },
                hidden: { keys: [], version: 8 },
                order: { member: { scopes: {}, version: 3 }, admin: { scopes: {}, version: 1 } },
                tabBars: {
                    member: { slots: [null, null, null], version: 5 },
                    admin: { slots: [null, null, null], version: 6 },
                },
                appearance: {},
            }),
        ],
        [MENU]: [unreadable()],
    });

    await page.press('nav-reset-confirm', { done: 'reset done' });

    assert.deepEqual(page.toasts, [NOT_REFRESHED]);
    const { version, keys, hiddenVersion, hiddenKeys } = page.state;
    assert.deepEqual([version, keys, hiddenVersion, hiddenKeys], ['4', '', '8', '']);
    assert.equal(page.state.orderMemberVersion, '3');
    assert.equal(page.state.orderAdminVersion, '1');
    assert.equal(page.state.tabbarMemberVersion, '5');
    assert.equal(page.state.tabbarMemberStored, '- - -');
    assert.equal(page.state.tabbarAdminVersion, '6');
});

for (const [module, press, request] of [
    ['nav-edit.js', UNHIDE, HIDDEN],
    ['nav-order.js', ['nav-order-reset', { mode: 'member' }], ORDER_RESET],
    ['nav-tabbar.js', SWAP, TAB_BAR],
]) {
    test(`${module}: a conflict is told and nothing else when the connection is lost`, async () => {
        const page = load(module, { [request]: [json(409)], [MENU]: [new TypeError('offline')] });

        await page.press(...press);

        assert.equal(page.requests.length, 2);
        assert.deepEqual(page.toasts, [CONFLICT]);
        assert.equal(page.list.innerHTML, 'old lists');
    });
}

for (const [module, press, request] of [
    ['nav-edit.js', UNHIDE, HIDDEN],
    ['nav-order.js', ['nav-order-reset', { mode: 'member' }], ORDER_RESET],
    ['nav-tabbar.js', SWAP, TAB_BAR],
]) {
    test(`${module}: a held entry is told by its message and the lists are not read again`, async () => {
        const held = { code: 'PESSIMISTIC_LOCK', detail: 'held by another write' };
        const page = load(module, { [request]: [json(409, held)] });

        await page.press(...press);

        assert.equal(page.requests.length, 1);
        assert.deepEqual(page.toasts, [['error', 'held by another write']]);
        assert.equal(page.list.innerHTML, 'old lists');
    });
}

test('the full reset keeps its question open for a held entry', async () => {
    const held = { code: 'PESSIMISTIC_LOCK', detail: 'held by another write' };
    const page = load('nav-reset.js', { [RESET]: [json(409, held), json(500)] });

    await page.press('nav-reset-confirm', { error: 'not reset' });
    assert.deepEqual(page.toasts, [['error', 'held by another write']]);
    assert.deepEqual(page.closed, []);

    await page.press('nav-reset-confirm', { error: 'not reset' });
    assert.deepEqual(page.closed, ['navigation-reset-modal']);
});

for (const [kind, request] of [
    ['groups', GROUPS],
    ['favourites', FAVOURITES],
]) {
    test(`a held move of the ${kind} is told by its message and goes back`, async () => {
        const held = { code: 'PESSIMISTIC_LOCK', detail: 'held by another write' };
        const page = load('nav-order.js', {
            [request]: [json(409, held)],
            [MENU]: [menu({ loaded: 'true' })],
        });

        assert.equal(await page.move(kind, ['orders.list', 'hangar.overview']), false);

        assert.deepEqual(
            page.requests.map(([sent]) => sent),
            [request, MENU],
        );
        assert.deepEqual(page.toasts, [['error', 'held by another write']]);
        assert.equal(page.list.innerHTML, 'new lists');
    });
}

for (const [module, press, request, field, versions] of [
    ['nav-edit.js', UNHIDE, HIDDEN, 'hiddenVersion', [7, 9]],
    [
        'nav-order.js',
        ['nav-order-reset', { mode: 'member' }],
        ORDER_RESET,
        'orderMemberVersion',
        [2, 9],
    ],
    ['nav-tabbar.js', SWAP, TAB_BAR, 'tabbarMemberVersion', [4, 9]],
]) {
    test(`${module}: a change queued behind a conflict starts from the lists read again`, async () => {
        const page = load(module, {
            [request]: [json(409), json(500)],
            [MENU]: [settled().then(() => menu({ loaded: 'true', [field]: '9' }))],
        });

        await Promise.all([page.press(...press), page.press(...press)]);

        assert.deepEqual(
            page.writes().map(([, body]) => body.version),
            versions,
        );
    });
}

test('a refused change says why', async () => {
    const page = load('nav-edit.js', { [HIDDEN]: [json(500)] });

    await page.press(...UNHIDE);

    assert.deepEqual(page.toasts, [['error', 'not hidden']]);
});

test('a move that cannot be saved offline ends as not saved', async () => {
    const page = load('nav-order.js', {
        [GROUPS]: [new TypeError('offline')],
        [MENU]: [new TypeError('offline')],
    });

    assert.equal(await page.move('groups', ['fleet']), false);
    assert.deepEqual(page.toasts, [['error', 'not ordered']]);
});

const STAR_MODULES = ['nav-favourites.js', 'nav-order.js'];

for (const [name, isConnected, answers] of [
    [
        'read again',
        false,
        () => [
            menu({ loaded: 'true', version: '4', keys: 'a b c' }),
            menu({ loaded: 'true', version: '5', keys: 'b a c' }),
        ],
    ],
    ['not read again', true, () => [unreadable(), unreadable()]],
]) {
    test(`a move made while a star is being saved keeps the star, lists ${name}`, async () => {
        const page = load(
            STAR_MODULES,
            {
                [FAVOURITES]: [
                    json(200, { keys: ['a', 'b', 'c'], version: 4 }),
                    json(200, { keys: ['b', 'a', 'c'], version: 5 }),
                ],
                [MENU]: answers(),
            },
            'a b',
        );

        const star = page.press('nav-favourite-toggle', { entryKey: 'c' });
        const moved = page.move('favourites', ['b', 'a'], isConnected);
        await star;

        assert.equal(await moved, true);
        assert.deepEqual(page.writes(), [
            [FAVOURITES, { keys: ['a', 'b', 'c'], version: 3 }],
            [FAVOURITES, { keys: ['b', 'a', 'c'], version: 4 }],
        ]);
        assert.deepEqual(page.reordered, ['b a c']);
    });
}

test('a move made while a favourite is being removed does not bring it back', async () => {
    const page = load(
        STAR_MODULES,
        {
            [FAVOURITES]: [
                json(200, { keys: ['a', 'c'], version: 4 }),
                json(200, { keys: ['c', 'a'], version: 5 }),
            ],
            [MENU]: [unreadable()],
        },
        'a b c',
    );

    const star = page.press('nav-favourite-toggle', { entryKey: 'b', pressed: 'true' });
    const moved = page.move('favourites', ['c', 'b', 'a']);
    await star;

    assert.equal(await moved, true);
    assert.deepEqual(page.writes(), [
        [FAVOURITES, { keys: ['a', 'c'], version: 3 }],
        [FAVOURITES, { keys: ['c', 'a'], version: 4 }],
    ]);
    assert.deepEqual(page.reordered, ['c a']);
});

for (const { kind, writes } of [
    {
        kind: 'groups',
        writes: [
            [GROUPS, { keys: ['b', 'a'], version: 2 }, { scopes: {}, version: 3 }],
            [GROUPS, { keys: ['a', 'b'], version: 3 }, { scopes: {}, version: 4 }],
        ],
    },
    {
        kind: 'favourites',
        writes: [
            [FAVOURITES, { keys: ['b', 'a'], version: 3 }, { keys: ['b', 'a'], version: 4 }],
            [FAVOURITES, { keys: ['a', 'b'], version: 4 }, { keys: ['a', 'b'], version: 5 }],
        ],
    },
]) {
    test(`${kind}: a second move starts from the stored first`, async () => {
        const [[request, , first], [, , second]] = writes;
        const page = load(
            'nav-order.js',
            { [request]: [json(200, first), json(200, second)] },
            'a b',
        );

        assert.equal(await page.move(kind, ['b', 'a']), true);
        assert.equal(await page.move(kind, ['a', 'b']), true);

        assert.deepEqual(
            page.requests,
            writes.map(([path, body]) => [path, body]),
        );
        assert.deepEqual(page.toasts, []);
    });

    test(`${kind}: a move stored after its list was replaced shows the stored order`, async () => {
        const [[request, , first]] = writes;
        const answers = (menuAnswer) => ({ [request]: [json(200, first)], [MENU]: [menuAnswer] });
        const page = load('nav-order.js', answers(menu({ loaded: 'true' })), 'a b');

        assert.equal(await page.move(kind, ['b', 'a'], false), true);

        assert.equal(page.list.innerHTML, 'new lists');
        assert.deepEqual(page.toasts, []);

        const unread = load('nav-order.js', answers(unreadable()), 'a b');

        assert.equal(await unread.move(kind, ['b', 'a'], false), true);

        assert.deepEqual(unread.toasts, [NOT_REFRESHED]);
    });

    test(`${kind}: the focus stays with the moved item when its list was replaced`, async () => {
        const [[request, , stored]] = writes;
        const page = load(
            'nav-order.js',
            {
                [request]: [json(200, stored), json(200, stored)],
                [MENU]: [menu({ loaded: 'true' }), menu({ loaded: 'true' })],
            },
            'a b',
        );

        page.controls.add('b up');
        await page.move(kind, ['b', 'a'], false);
        page.controls.clear();
        await page.move(kind, ['b', 'a'], false);

        assert.deepEqual(page.focused, [
            ['b up', 'new lists'],
            ['toggle', 'new lists'],
        ]);
    });
}
