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
 * Regression tests for work under way on the loadout page of one ship (REQ-LOADOUT-032): whatever is
 * edited, switched, marked active, saved or rendered anew, and however late or never the answers
 * come, nothing typed is lost without a word and nothing is saved to another loadout. The page's
 * modules and the transport are real; the server, the document and the dialogs are small models.
 */

import assert from 'node:assert/strict';
import vm from 'node:vm';
import { flattenModule, UI_STUBS } from './flatten-module.mjs';

const STUBS = {
    ...UI_STUBS,
    '/js/kernel/toast.js': [
        'function showFrontendErrorToast(m) { __page.errors.push(m); }',
        'function showFrontendSuccessToast() {}',
        'function showKrtConfirm() { return Promise.resolve(false); }',
    ].join('\n'),
    '/js/kernel/event-delegation.js':
        'const krtEvents = { on(type, name, handler) { __page.handlers[name] = handler; } };',
    '/js/kernel/krt-i18n.js': 'function krtI18nText(value, key) { return value || key; }',
    '/js/kernel/krt-press.js': 'function pressSettled() { return Promise.resolve(); }',
    '/js/kernel/krt-live-sync.js':
        'const krtLiveSync = { createReceiver(cfg) { __page.peer = cfg.refresh; return { beginRefresh: () => () => {} }; } };',
    '/js/kernel/unsaved-changes.js': [
        'function armUnsavedChanges() { __page.armed = true; }',
        'function resetUnsavedChanges() { __page.armed = false; }',
        'function hasUnsavedChanges() { return __page.armed; }',
    ].join('\n'),
    '/js/loadout/loadout-values-bar.js': 'function initValuesBar() {}',
    '/js/loadout/ship-loadout-move.js': 'function initMoveDialog() {}',
    '/js/loadout/ship-loadout-parts.js': 'function initPartDialog() {}',
    '/js/loadout/ship-loadout-share.js': 'function initSharing() {}',
    '/js/loadout/ship-loadout-value-report.js': 'function initValueReport() {}',
    '/js/loadout/ship-loadout-notes.js':
        'function initNotes() { return { unsavedForm: () => null }; }',
};

const ORIGIN = 'http://localhost';
const LOADOUTS = ['one', 'two'];
const SLOTS = ['nose', 'wing'];

/** An element with data, listeners and a place in the page or none. */
class HTMLElement {
    constructor(props = {}) {
        this.dataset = {};
        this.listeners = {};
        this.isConnected = true;
        Object.assign(this, props);
    }

    addEventListener(type, fn) {
        (this.listeners[type] ??= []).push(fn);
    }

    /** Runs the listeners of an event and returns it. */
    emit(type, props = {}) {
        const event = {
            type,
            target: this,
            prevented: false,
            stopped: false,
            preventDefault: () => (event.prevented = true),
            stopPropagation: () => (event.stopped = true),
            ...props,
        };
        (this.listeners[type] || []).forEach((fn) => fn(event));
        return event;
    }

    querySelector() {
        return null;
    }

    querySelectorAll() {
        return [];
    }

    contains() {
        return false;
    }

    closest() {
        return null;
    }

    focus() {}

    scrollIntoView() {}
}
class HTMLInputElement extends HTMLElement {
    reportValidity() {
        return true;
    }

    closest() {
        return { getAttribute: () => this.slot };
    }
}
class HTMLAnchorElement extends HTMLElement {
    closest(selector) {
        return selector === 'a[data-loadout-tab]' ? this : null;
    }
}

/** The stored loadouts of one ship and the answers of the page's endpoints. */
class Server {
    stored = Object.fromEntries(LOADOUTS.map((id) => [id, { version: 1, qualities: {} }]));

    workspace(id, { equipmentVersion, saved, current }) {
        const changes = SLOTS.filter((slot) => saved[slot] !== current[slot]).length;
        return JSON.stringify({ id, changes, state: { equipmentVersion, saved, current } });
    }

    answer(method, url, payload) {
        const [, id, action] =
            /^\/page\/([^/?]+)(\/.*)?$/.exec(url.pathname) || /** @type {any} */ ([]);
        if (method === 'GET') {
            const shown = url.searchParams.get('loadout');
            const { version, qualities } = this.stored[shown];
            return this.workspace(shown, {
                equipmentVersion: version,
                saved: qualities,
                current: qualities,
            });
        }
        if (action === '/draft') {
            const { draft, edit } = payload;
            const current = { ...draft.current };
            if (edit) current[edit.slots[0]] = edit.quality;
            return this.workspace(id, { ...draft, current });
        }
        if (action === '/equipment') {
            const loadout = this.stored[id];
            const { equipmentVersion, ...qualities } = payload;
            if (loadout.version !== equipmentVersion) return null;
            loadout.version += 1;
            loadout.qualities = qualities;
        }
        return '{}';
    }
}

/**
 * Opens the page on the loadout „one".
 *
 * @param {(request: { method: string, url: string }) => Promise<boolean>} arrives waits until a
 *     request is answered, and tells whether its answer arrives
 */
function open(arrives) {
    const page = { handlers: {}, errors: [], armed: false, pending: 0 };
    const server = new Server();
    const elements = {};
    const conflict = new HTMLElement();
    let fields = [];
    const document = new HTMLElement();
    const editor = new HTMLElement({
        id: 'loadout-editor',
        dataset: {
            pageUrl: '/page',
            liveSyncTopic: 'loadouts',
            loadError: 'loadError',
            conflict: 'conflict',
        },
    });
    const tabs = LOADOUTS.map(
        (id) => new HTMLAnchorElement({ id, href: `${ORIGIN}/page?loadout=${id}` }),
    );
    editor.querySelectorAll = (selector) => (selector === 'a[data-loadout-tab]' ? tabs : []);
    /** Renders the save bar and one quality field for each slot. */
    const render = (json) => {
        const { id, changes, state } = JSON.parse(json);
        const bar = new HTMLElement({
            dataset: { loadoutId: id, changes: String(changes), state: JSON.stringify(state) },
            replaceWith: (other) => (elements['loadout-draft'] = other),
        });
        elements['loadout-draft'] = bar;
        fields.forEach((field) => (field.isConnected = false));
        fields = SLOTS.map((slot) => {
            const value = String(state.current[slot] ?? '');
            return new HTMLInputElement({
                id: `loadout-quality-${slot}`,
                slot,
                value,
                defaultValue: value,
                dataset: { trigger: 'loadout-quality' },
            });
        });
        fields.forEach((field) => (elements[field.id] = field));
    };
    const workspace = new HTMLElement();
    [workspace, editor].forEach((place) =>
        Object.defineProperty(place, 'innerHTML', { set: render }),
    );
    Object.assign(elements, {
        'loadout-editor': editor,
        'loadout-workspace': workspace,
        'loadout-conflict': conflict,
    });
    render(server.answer('GET', new URL(`${ORIGIN}/page?loadout=one`)));
    Object.assign(document, {
        body: new HTMLElement(),
        getElementById: (id) => elements[id] || null,
        querySelector(selector) {
            if (selector === '#loadout-editor') return editor;
            return selector.startsWith('meta[name="krt-live-sync-sections"]')
                ? { getAttribute: () => 'loadouts' }
                : null;
        },
        dispatchEvent: ({ type, detail }) => document.emit(type, { detail }),
    });
    const location = new URL(`${ORIGIN}/page?loadout=one`);
    const context = vm.createContext({
        __page: page,
        AbortController,
        AbortSignal,
        URL,
        HTMLElement,
        HTMLInputElement,
        HTMLAnchorElement,
        HTMLSelectElement: class extends HTMLElement {},
        HTMLButtonElement: class extends HTMLElement {},
        HTMLDetailsElement: class extends HTMLElement {},
        Element: HTMLElement,
        ErrorEvent: class {
            constructor(_type, { error }) {
                page.failure = error;
            }
        },
        CustomEvent: class {
            constructor(type, { detail }) {
                Object.assign(this, { type, detail });
            }
        },
        document,
        location,
        history: {
            state: null,
            replaceState: (_state, _title, url) => (location.href = new URL(url, ORIGIN).href),
        },
        console: { warn() {}, error() {} },
        addEventListener() {},
        dispatchEvent() {},
        scrollTo() {},
        setTimeout,
        async fetch(path, init = {}) {
            const url = new URL(path, ORIGIN);
            const method = init.method || 'GET';
            page.pending += 1;
            try {
                const reaches = await arrives({ method, url: url.pathname + url.search });
                const answer = server.answer(method, url, init.body && JSON.parse(init.body));
                const returns = reaches && (await arrives({ method, url: 'answer' }));
                if (!returns) throw new TypeError('lost');
                return answer === null
                    ? Response.json({ code: 'OPTIMISTIC_LOCK' }, { status: 409 })
                    : new Response(answer);
            } finally {
                page.pending -= 1;
            }
        },
    });
    context.window = context;
    vm.runInContext(flattenModule('loadout/ship-loadouts.js', STUBS), context);

    const bar = () => elements['loadout-draft'];
    /** What a member can do; an inert editor takes neither clicks nor input. */
    const member = {
        /** Types a quality; answers whether the field took it. */
        type(slot, quality) {
            const field = elements[`loadout-quality-${slot}`];
            if (editor.inert) return null;
            field.value = String(quality);
            editor.emit('input', { target: field });
            return field;
        },
        /** Leaves a field: the browser reports a change only for the element that was typed into. */
        leave(typedInto) {
            const field = elements[typedInto.id];
            if (field === typedInto && field.value !== field.defaultValue) {
                page.handlers['loadout-quality'](field);
            }
            editor.emit('focusout', { target: field });
        },
        /** Marks a loadout active. */
        activate(id) {
            if (editor.inert) return;
            const button = new HTMLElement({ dataset: { loadoutId: id, activeVersion: '1' } });
            void page.handlers['loadout-activate'](button);
        },
        /** Clicks a tab; the click reaches the question about leaving unless the page takes it. */
        choose(id) {
            if (!editor.inert) tabs.find((tab) => tab.id === id).click();
        },
        save() {
            if (!editor.inert && Number(bar().dataset.changes) > 0) {
                editor.emit('submit', { target: bar(), submitter: null });
            }
        },
        drop: () => void page.handlers['loadout-draft-drop'](),
        /** Another page saved something; the page renders anew unless it holds unsaved work. */
        peer() {
            if (!page.armed) page.peer(['loadouts']);
        },
    };
    tabs.forEach((tab) => {
        tab.click = () => {
            const event = editor.emit('click', { target: tab, button: 0 });
            if (!event.stopped && !event.prevented && page.armed) page.questions += 1;
        };
    });
    page.questions = 0;
    return {
        page,
        server,
        member,
        shown: () => bar().dataset.loadoutId,
        holds: (slot) => [
            String(JSON.parse(bar().dataset.state).current[slot]),
            elements[`loadout-quality-${slot}`].value,
        ],
        address: () => location.searchParams.get('loadout'),
    };
}

/** Lets every settled promise run on. */
const tick = () => new Promise((resolve) => setImmediate(resolve));

/** Waits until the page neither waits for an answer nor starts another request. */
async function idle({ page }) {
    for (let quiet = 0; quiet < 3; quiet += 1) {
        await tick();
        if (page.pending > 0) quiet = -1;
    }
}

/** Types a quality and leaves the field at once. */
function edit({ member }, slot, quality) {
    member.leave(member.type(slot, quality));
}

/** Answers a request after some turns of the event loop. */
const after = (turns) => async () => {
    for (let turn = 0; turn < turns; turn += 1) await tick();
    return true;
};

/** A repeatable source of numbers from 0 up to, not including, a bound. */
function randomOf(seed) {
    let state = seed;
    return (bound) => {
        state = (Math.imul(state, 1664525) + 1013904223) >>> 0;
        return Math.floor((state / 2 ** 32) * bound);
    };
}

/**
 * Lets a member do random things and checks the rule once everything has settled. The last digit of
 * a typed number names the loadout it was typed for.
 *
 * @param {number} seed the run
 * @param {number} lossRate how many of a hundred requests or answers get lost
 */
async function randomRun(seed, lossRate) {
    const random = randomOf(seed);
    const it = open(async () => {
        const lost = random(100) < lossRate;
        await after(random(6))();
        return !lost;
    });
    const { page, server, member } = it;
    /** The last number typed for each slot of each loadout, and the words said before it. */
    const typed = new Map();
    let number = 0;
    let inField = null;
    const type = () => {
        const id = it.shown();
        const slot = SLOTS[random(SLOTS.length)];
        number += 1;
        const quality = number * 10 + LOADOUTS.indexOf(id);
        inField = member.type(slot, quality);
        if (inField) typed.set(`${id} ${slot}`, { id, slot, quality, words: page.errors.length });
    };
    const leave = () => {
        if (inField) member.leave(inField);
        inField = null;
    };
    const click = (act) => () => {
        leave();
        act();
    };
    const drop = () => {
        const id = it.shown();
        typed.forEach((one, key) => one.id === id && typed.delete(key));
        member.drop();
    };
    const acts = [
        click(type),
        click(() => {
            type();
            leave();
        }),
        click(() => member.choose(LOADOUTS[random(2)])),
        click(() => member.activate(LOADOUTS[random(2)])),
        click(() => member.save()),
        () => member.peer(),
        ...(random(4) === 0 ? [click(drop)] : []),
    ];
    for (let step = 0; step < 30; step += 1) {
        acts[random(acts.length)]();
        await after(random(5))();
    }
    leave();
    await idle(it);
    const run = `run ${seed} with ${lossRate} % lost`;
    assert.equal(page.failure, undefined, run);
    if (lossRate === 0) assert.deepEqual(page.errors, [], run);
    LOADOUTS.forEach((id, digit) =>
        Object.values(server.stored[id].qualities).forEach((quality) =>
            assert.equal(quality % 10, digit, `${run}: ${quality} is stored in ${id}`),
        ),
    );
    typed.forEach(({ id, slot, quality, words }) => {
        if (server.stored[id].qualities[slot] === quality) return;
        const held = it.shown() === id && it.holds(slot).includes(String(quality));
        assert.ok(held || page.errors.length > words, `${run}: ${quality} of ${id} is lost`);
        if (held) assert.equal(page.armed, true, `${run}: leaving loses ${quality} unasked`);
    });
}

const cases = {
    async 'marking another loadout active right after an edit keeps the edit on view'() {
        const it = open(after(2));
        edit(it, 'nose', 700);
        it.member.activate('two');
        await idle(it);
        assert.equal(it.shown(), 'one');
        assert.deepEqual(it.holds('nose'), ['700', '700']);
        assert.equal(it.page.armed, true);
    },
    async 'another tab right after an edit asks first and never takes the edit along'() {
        const it = open(({ url }) => after(url.endsWith('/draft') ? 9 : 1)());
        edit(it, 'nose', 700);
        it.member.choose('two');
        await idle(it);
        assert.equal(it.shown(), 'one');
        assert.deepEqual(it.holds('nose'), ['700', '700']);
        assert.equal(it.page.questions, 1);
        it.member.save();
        await idle(it);
        assert.equal(it.server.stored.one.qualities.nose, 700);
        assert.deepEqual(it.server.stored.two.qualities, {});
    },
    async 'text that is typed and not sent outlives marking another loadout active'() {
        const it = open(after(1));
        const field = it.member.type('nose', 700);
        it.member.activate('two');
        await idle(it);
        assert.equal(it.shown(), 'one');
        assert.equal(it.holds('nose')[1], '700');
        it.member.leave(field);
        await idle(it);
        assert.equal(it.holds('nose')[0], '700');
    },
    async 'an edit outlives a rendering whose answer to it is lost'() {
        let lose = false;
        const it = open(async ({ url }) => !(lose && url.endsWith('/draft')));
        edit(it, 'nose', 700);
        await idle(it);
        lose = true;
        it.member.activate('two');
        await idle(it);
        assert.deepEqual(it.page.errors, ['loadError']);
        lose = false;
        edit(it, 'wing', 800);
        await idle(it);
        assert.equal(it.holds('nose')[0], '700');
        assert.equal(it.holds('wing')[0], '800');
    },
    async 'a loadout that could not be loaded leaves the address as it was'() {
        const it = open(async ({ method }) => method !== 'GET');
        it.member.activate('two');
        await idle(it);
        assert.equal(it.shown(), 'one');
        assert.equal(it.address(), 'one');
    },
    async 'random work keeps the rule while every answer comes, early or late'() {
        for (let seed = 1; seed <= 400; seed += 1) await randomRun(seed, 0);
    },
    async 'random work keeps the rule while requests and answers get lost'() {
        for (let seed = 1; seed <= 400; seed += 1) await randomRun(seed, 10);
    },
};

let failures = 0;
for (const [name, run] of Object.entries(cases)) {
    try {
        await run();
        console.log(`ok - ${name}`);
    } catch (e) {
        failures += 1;
        console.error(`not ok - ${name}\n${e.stack}`);
    }
}
if (failures > 0) {
    console.error(`${failures} failed`);
    process.exit(1);
}
