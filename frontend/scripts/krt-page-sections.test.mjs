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
 * Regression tests for the page-section module (ADR-0289): the real transport of krt-fetch.js runs
 * in a vm context over a fake DOM with a scripted fetch and a recording live-sync stand-in, so a
 * write's re-render, broadcast, version propagation and conflict handling are proven together.
 */

import assert from 'node:assert/strict';
import vm from 'node:vm';
import { flattenModule, UI_STUBS } from './flatten-module.mjs';

const STUBS = {
    '/js/kernel/just-disabled.js': UI_STUBS['/js/kernel/just-disabled.js'],
    '/js/kernel/krt-modal.js':
        'const krtModal = { open() {}, close() {}, isOpen() { return false; }, topmost() { return null; }, layerRoot() { return null; } };',
    '/js/kernel/toast.js': [
        'function showFrontendErrorToast(m) { __ui.errors.push(m); }',
        'function showFrontendSuccessToast(m) { __ui.successes.push(m); }',
        'function showKrtConfirm(title) { __ui.confirms.push(title); return Promise.resolve(false); }',
    ].join('\n'),
    '/js/kernel/krt-live-sync.js': [
        'const krtLiveSync = {',
        '  sendChanged(topic, keys) { __live.sent.push({ topic, keys: [].concat(keys) }); },',
        '  createReceiver(cfg) {',
        '    __live.receivers.push(cfg);',
        '    return {',
        '      apply(keys) { cfg.refresh(keys && keys.length ? keys : Object.keys(cfg.sections)); },',
        '      retarget() {},',
        '      beginRefresh() {',
        '        const at = __live.refreshes.push(null) - 1;',
        '        return (keys) => { __live.refreshes[at] = keys; };',
        '      },',
        '    };',
        '  },',
        '};',
    ].join('\n'),
};

const SOURCE = `${flattenModule('kernel/krt-page-sections.js', STUBS)}\nwindow.krtPageSections = krtPageSections;`;
const WITH_RECEIVER = `${flattenModule('kernel/krt-page-sections.js', UI_STUBS)}\nwindow.krtPageSections = krtPageSections;`;

let failures = 0;

/** Runs one named async case, recording rather than throwing so every case reports. */
async function test(name, fn) {
    try {
        await fn();
        console.log(`ok - ${name}`);
    } catch (e) {
        failures += 1;
        console.error(`not ok - ${name}\n${e.stack}`);
    }
}

const JSON_TYPE = { 'Content-Type': 'application/json' };
const PROBLEM_TYPE = { 'Content-Type': 'application/problem+json' };

/**
 * A fake element: attributes, an innerHTML sink and a fixed list of version-carrying children.
 *
 * @param {string} id the element id
 * @param {number} children how many [data-version] descendants it holds
 */
function fakeElement(id, children = 0) {
    const attrs = new Map([['data-version', '1']]);
    const versioned = Array.from({ length: children }, () => {
        const child = {
            attrs: new Map([['data-version', '1']]),
            setAttribute(k, v) {
                child.attrs.set(k, v);
            },
            getAttribute: (k) => (child.attrs.has(k) ? child.attrs.get(k) : null),
        };
        return child;
    });
    return {
        id,
        attrs,
        versioned,
        innerHTML: `old ${id}`,
        setAttribute(k, v) {
            attrs.set(k, v);
        },
        getAttribute: (k) => (attrs.has(k) ? attrs.get(k) : null),
        hasAttribute: (k) => attrs.has(k),
        removeAttribute: (k) => attrs.delete(k),
        matches: () => false,
        querySelector: () => null,
        querySelectorAll: (sel) => (sel === '[data-version]' ? versioned : []),
        addEventListener() {},
        contains: () => false,
        closest: () => null,
    };
}

/**
 * Builds a fresh script context whose fetch answers writes from `writes` and fragments from the
 * container the fragment query names.
 *
 * @param {Array<Response>} writes the responses to hand the PATCHes, one per call
 * @param {Record<string, string>} serverKeys the rendered section keys by topic class, as the head's
 *     meta elements carry them
 * @param {string[]} failing the fragments the server cannot render
 * @param {string} source the page sections with a recording or real live-sync receiver
 */
function harness(writes = [], serverKeys = {}, failing = [], source = SOURCE) {
    const calls = [];
    const elements = {
        '#a': fakeElement('a', 2),
        '#b': fakeElement('b', 1),
    };
    const ui = { errors: [], successes: [], confirms: [] };
    const live = { sent: [], receivers: [], refreshes: [] };
    const reports = { warnings: [], errors: [] };
    const context = {
        console: {
            warn: (m) => reports.warnings.push(m),
            log() {},
            error: (m) => reports.errors.push(m),
        },
        Response,
        Headers,
        AbortController,
        AbortSignal,
        URL,
        Promise,
        Map,
        Error,
        Array,
        Object,
        CustomEvent: class {},
        addEventListener() {},
        __ui: ui,
        __live: live,
        document: {
            querySelector(sel) {
                const meta =
                    /^meta\[name="krt-live-sync-sections"\]\[data-topic-class="([A-Z_]+)"\]$/.exec(
                        sel,
                    );
                if (meta) {
                    return meta[1] in serverKeys
                        ? { getAttribute: (k) => (k === 'content' ? serverKeys[meta[1]] : null) }
                        : null;
                }
                return elements[sel] || null;
            },
            querySelectorAll: (sel) => (elements[sel] ? [elements[sel]] : []),
            addEventListener() {},
            dispatchEvent() {},
            createElement: () => ({ setAttribute() {} }),
            head: { appendChild() {} },
        },
        fetch(url, init) {
            calls.push({ url, method: init.method });
            if (init.method === 'GET') {
                const fragment = new URL(url, 'https://example.test').searchParams.get('fragment');
                const status = failing.includes(fragment) ? 500 : 200;
                return Promise.resolve(new Response(`fresh ${fragment}`, { status }));
            }
            return Promise.resolve(writes.shift());
        },
    };
    context.window = context;
    context.location = { origin: 'https://example.test', reload() {}, assign() {} };
    context.window.location = context.location;
    context.window.scrollY = 0;
    context.window.scrollTo = () => {};
    vm.createContext(context);
    vm.runInContext(source, context);
    context.window.krtI18nText = (v, k) => v || k;
    return {
        krtPageSections: context.krtPageSections,
        calls,
        elements,
        ui,
        live,
        reports,
        context,
    };
}

/** The declaration every case starts from. */
function declaration(overrides = {}) {
    return Object.assign(
        {
            dictName: 'DICT',
            dict: () => ({
                ok: 'Saved',
                err: 'Failed',
                'conflict.title': 'Conflict',
                'refresh.error': 'Refresh failed',
            }),
            keys: {
                successKey: 'ok',
                errorKey: 'err',
                conflictTitleKey: 'conflict.title',
                refreshErrorKey: 'refresh.error',
            },
            sections: {
                a: { container: '#a', fragmentValue: 'frag-a' },
                b: { container: '#b', fragmentValue: 'frag-b' },
            },
            pageUrl: () => '/page/1',
            topic: 'room:1',
        },
        overrides,
    );
}

/** Copies a value out of the vm realm so deep equality compares plain structure. */
const plain = (value) => JSON.parse(JSON.stringify(value));

const fragmentCalls = (h) => h.calls.filter((c) => c.method === 'GET');

await test('a successful write re-renders the named sections and broadcasts once', async () => {
    const h = harness([new Response('{"version":7}', { status: 200, headers: JSON_TYPE })]);
    const sections = h.krtPageSections.create(declaration());
    const result = await sections.write({
        method: 'PATCH',
        url: '/api/x',
        payload: {},
        sectionKey: 'a',
        refresh: ['a', 'b'],
    });
    assert.equal(result.ok, true);
    assert.equal(h.live.sent.length, 1);
    assert.deepEqual(plain(h.live.sent[0]), { topic: 'room:1', keys: ['a', 'b'] });
    assert.equal(fragmentCalls(h).length, 2);
    assert.equal(h.elements['#a'].innerHTML, 'fresh frag-a');
    assert.equal(h.elements['#b'].innerHTML, 'fresh frag-b');
    assert.deepEqual(h.ui.successes, ['Saved']);
});

await test('a failed section refresh reports only the affected container', async () => {
    const h = harness([], {}, ['frag-a']);
    const config = declaration();
    const unavailable = [];
    for (const section of Object.values(config.sections)) {
        section.onError = (container) => unavailable.push(container.id);
    }
    const sections = h.krtPageSections.create(config);
    await sections.refresh(['a', 'b'], { broadcast: false });
    assert.deepEqual(unavailable, ['a']);
    assert.equal(h.elements['#b'].innerHTML, 'fresh frag-b');
});

await test('a 409 shows the conflict confirm and neither re-renders nor broadcasts', async () => {
    const h = harness([
        new Response('{"code":"OPTIMISTIC_LOCK","detail":"stale"}', {
            status: 409,
            headers: PROBLEM_TYPE,
        }),
    ]);
    const sections = h.krtPageSections.create(declaration());
    const result = await sections.write({
        method: 'PATCH',
        url: '/api/x',
        payload: {},
        sectionKey: 'a',
        refresh: ['a'],
    });
    assert.equal(result.ok, false);
    assert.equal(result.status, 409);
    assert.deepEqual(h.ui.confirms, ['Conflict']);
    assert.equal(h.live.sent.length, 0);
    assert.equal(fragmentCalls(h).length, 0);
    assert.equal(h.elements['#a'].innerHTML, 'old a');
});

await test('propagateVersion writes the response version to every element of the section', async () => {
    const h = harness([new Response('{"version":9}', { status: 200, headers: JSON_TYPE })]);
    const sections = h.krtPageSections.create(declaration());
    await sections.write({
        method: 'PATCH',
        url: '/api/x',
        payload: {},
        sectionKey: 'a',
        propagateVersion: true,
    });
    const a = h.elements['#a'];
    assert.equal(a.getAttribute('data-version'), '9');
    assert.deepEqual(
        a.versioned.map((el) => el.getAttribute('data-version')),
        ['9', '9'],
    );
    assert.equal(h.elements['#b'].getAttribute('data-version'), '1');
    assert.equal(h.live.sent.length, 0);
});

await test('without propagateVersion the section versions stay untouched', async () => {
    const h = harness([new Response('{"version":9}', { status: 200, headers: JSON_TYPE })]);
    const sections = h.krtPageSections.create(declaration());
    await sections.write({ method: 'PATCH', url: '/api/x', payload: {}, sectionKey: 'a' });
    assert.equal(h.elements['#a'].getAttribute('data-version'), '1');
});

await test('refresh runs before the caller onSuccess', async () => {
    const h = harness([new Response('{}', { status: 200, headers: JSON_TYPE })]);
    const sections = h.krtPageSections.create(declaration());
    let seen = null;
    await sections.write({
        method: 'PATCH',
        url: '/api/x',
        payload: {},
        sectionKey: 'a',
        refresh: 'a',
        onSuccess() {
            seen = h.elements['#a'].innerHTML;
        },
    });
    assert.equal(seen, 'fresh frag-a');
});

await test('a peer frame re-renders only the named section and does not echo', async () => {
    const h = harness();
    const sections = h.krtPageSections.create(declaration({ receiver: {} }));
    assert.equal(h.live.receivers.length, 1);
    assert.equal(h.live.receivers[0].topic, 'room:1');
    sections.receiver.apply(['b']);
    await new Promise((resolve) => setTimeout(resolve, 0));
    assert.equal(fragmentCalls(h).length, 1);
    assert.match(fragmentCalls(h)[0].url, /fragment=frag-b/);
    assert.equal(h.elements['#a'].innerHTML, 'old a');
    assert.equal(h.elements['#b'].innerHTML, 'fresh frag-b');
    assert.equal(h.live.sent.length, 0);
});

/**
 * Runs live updates with the real receiver and swap, advancing one coalescing timer at a time.
 *
 * @param {object} [options] extra section wiring for the test
 */
function livePage({ alias = false, expand, refresh } = {}) {
    const h = harness([], {}, [], WITH_RECEIVER);
    const { context } = h;
    const events = new EventTarget();
    const timers = [];
    const reads = [];
    context.CustomEvent = CustomEvent;
    context.setTimeout = (fn) => timers.push(fn);
    let pill = null;
    Object.assign(context.document, {
        addEventListener: events.addEventListener.bind(events),
        dispatchEvent: events.dispatchEvent.bind(events),
        getElementById: (id) => (pill?.id === id ? pill : null),
        createElement: () =>
            Object.assign(new EventTarget(), {
                remove() {
                    pill = null;
                },
            }),
        body: {
            appendChild(button) {
                pill = button;
            },
        },
    });
    const config = declaration({
        topic: null,
        receiver: {
            retargetable: true,
            expand,
            refresh(keys, run) {
                reads.push(refresh ? refresh(keys, run) : run(keys));
            },
        },
    });
    config.sections.a.refreshWhileModalOpen = true;
    if (alias) config.sections.alias = config.sections.a;
    if (refresh) config.sections.deleted = { container: '#b', signal: true };
    const sections = h.krtPageSections.create(config);
    return {
        ...h,
        sections,
        reads,
        timers,
        get pill() {
            return pill;
        },
    };
}

/** Adds a form with a save button and a second focusable control to the first section. */
function editableSection({ elements }) {
    const form = fakeElement('edit');
    const save = {};
    const field = {};
    form.contains = (node) => node === save || node === field;
    elements['#a'].contains = form.contains;
    elements['#a'].querySelector = (selector) =>
        selector === 'form[data-krt-unsaved]' && form.hasAttribute('data-krt-unsaved')
            ? form
            : null;
    return { form, save, field };
}

await test('a resync waits for edits made while its fragment was loading', async () => {
    const h = livePage();
    const { sections, timers, context, elements, reads } = h;
    const { form, save } = editableSection(h);
    sections.receiver.apply(null);
    timers.shift()();
    assert.equal(fragmentCalls(h).length, 2);
    context.markUnsaved(form);
    assert.deepEqual(plain(await reads[0]), [false, true]);
    assert.equal(elements['#a'].innerHTML, 'old a');
    assert.equal(elements['#b'].innerHTML, 'fresh frag-b');
    assert.ok(h.pill);
    h.pill.dispatchEvent(new Event('click'));
    assert.equal(fragmentCalls(h).length, 2);
    context.document.activeElement = save;
    context.clearUnsaved(form);
    assert.deepEqual(plain(await reads[1]), [true]);
    assert.equal(fragmentCalls(h).length, 3);
    assert.equal(elements['#a'].innerHTML, 'fresh frag-a');
    assert.equal(h.pill, null);
});

await test('an echo cannot cancel a save’s refresh when closing returns focus to its opener', async () => {
    const h = livePage();
    const { sections, timers, context, elements, reads } = h;
    const opener = {};
    elements['#a'].contains = (node) => node === opener;
    const peer = Promise.withResolvers();
    const local = Promise.withResolvers();
    const fetchOther = context.fetch;
    let moneyReads = 0;
    context.fetch = (url, init) => {
        if (!url.includes('fragment=frag-a')) return fetchOther(url, init);
        moneyReads += 1;
        return moneyReads === 1 ? local.promise : peer.promise;
    };
    sections.receiver.apply(['a', 'b']);
    const saved = sections.refresh('a', { broadcast: false });
    timers.shift()();
    local.resolve(new Response('funded', { headers: { 'X-Live-Sync-Mark': 'server.1' } }));
    const shown = await saved;
    context.document.activeElement = opener;
    peer.resolve(new Response('funded'));
    await Promise.all(reads);
    assert.equal(elements['#a'].innerHTML, 'funded');
    assert.equal(elements['#a'].getAttribute('data-live-sync-mark'), 'server.1');
    assert.equal(elements['#b'].innerHTML, 'fresh frag-b');
    assert.deepEqual(plain(shown), [true]);
    assert.equal(moneyReads, 1);
    assert.equal(timers.length, 0);
    assert.equal(h.pill, null);
});

await test('a later change to the same container waits for the save and keeps the focus guard', async () => {
    const h = livePage({ alias: true });
    const { sections, timers, context, elements, reads } = h;
    const saved = sections.refresh('a', { broadcast: false });
    sections.receiver.apply(['alias']);
    timers.shift()();
    assert.deepEqual(plain(await saved), [true]);
    assert.equal(reads.length, 0);
    const field = {};
    elements['#a'].contains = (node) => node === field;
    context.document.activeElement = field;
    timers.shift()();
    assert.ok(h.pill);
    assert.equal(reads.length, 0);
    context.document.activeElement = null;
    h.pill.dispatchEvent(new Event('click'));
    assert.deepEqual(plain(await reads[0]), [true]);
    assert.equal(h.pill, null);
    assert.equal(timers.length, 0);
});

await test('a failed local read leaves its echo one guarded attempt without retrying forever', async () => {
    const { sections, timers, context, reads } = livePage();
    context.fetch = async () => new Response('', { status: 500 });
    sections.receiver.apply(['a']);
    const saved = sections.refresh('a', { broadcast: false });
    timers.shift()();
    assert.deepEqual(plain(await saved), [false]);
    assert.equal(reads.length, 0);
    timers.shift()();
    assert.deepEqual(plain(await reads[0]), [false]);
    assert.equal(timers.length, 0);
});

await test('another room for the same container waits and keeps its own change', async () => {
    const h = livePage();
    const other = h.krtPageSections.create(
        declaration({ topic: null, receiver: { retargetable: true } }),
    );
    const saved = other.refresh('a', { broadcast: false });
    h.sections.receiver.apply(['a']);
    h.timers.shift()();
    assert.deepEqual(plain(await saved), [true]);
    assert.equal(h.reads.length, 0);
    h.timers.shift()();
    assert.deepEqual(plain(await h.reads[0]), [true]);
    assert.equal(h.timers.length, 0);
});

for (const trigger of ['updates button', 'form reset']) {
    await test(`releasing a change via the ${trigger} cannot cancel a local read`, async () => {
        const h = livePage();
        const { sections, context, elements, reads } = h;
        const form = fakeElement('edit');
        elements['#a'].contains = (node) => node === form;
        context.document.activeElement = form;
        sections.receiver.apply(['a']);
        const saved = sections.refresh('a');
        context.document.activeElement = null;
        if (trigger === 'updates button') {
            h.pill.dispatchEvent(new Event('click'));
        } else {
            context.markUnsaved(form);
            context.clearUnsaved(form);
        }
        assert.deepEqual(plain(await saved), [true]);
        assert.equal(reads.length, 0);
        assert.equal(h.pill, null);
    });
}

await test('releasing a deferred change consumes the older timer entry for that section only', async () => {
    const h = livePage();
    const { field } = editableSection(h);
    const { sections, context, timers, reads } = h;
    sections.receiver.apply(['a', 'b']);
    context.document.activeElement = field;
    sections.receiver.apply(['a']);
    context.document.activeElement = null;
    h.pill.dispatchEvent(new Event('click'));
    timers.shift()();
    assert.deepEqual(plain(await Promise.all(reads)), [[true], [true]]);
    assert.equal(fragmentCalls(h).length, 2);
    assert.equal(h.pill, null);
});

await test('a slow sibling does not delay a later change to a completed section', async () => {
    const { sections, timers, context, reads } = livePage();
    const slow = Promise.withResolvers();
    const fetchOther = context.fetch;
    context.fetch = (url, init) =>
        url.includes('fragment=frag-a') ? slow.promise : fetchOther(url, init);
    const saved = sections.refresh(['a', 'b']);
    await new Promise((resolve) => setImmediate(resolve));
    sections.receiver.apply(['b']);
    timers.shift()();
    assert.deepEqual(plain(await reads[0]), [true]);
    slow.resolve(new Response('done'));
    assert.deepEqual(plain(await saved), [true, true]);
});

/** Releases an edit with the save button focused while a failing local read owns the container. */
async function releaseDuringFailure() {
    const h = livePage();
    const { form, save, field } = editableSection(h);
    const { sections, context } = h;
    context.markUnsaved(form);
    context.document.activeElement = save;
    sections.receiver.apply(['a']);
    const read = context.fetch;
    context.fetch = async () => new Response('', { status: 500 });
    const local = sections.refresh('a', { broadcast: false });
    context.fetch = read;
    context.clearUnsaved(form);
    assert.deepEqual(plain(await local), [false]);
    assert.equal(h.reads.length, 0);
    return { h, form, field };
}

await test('a released change still accepts the same save button after a failed local read', async () => {
    const { h } = await releaseDuringFailure();
    h.timers.shift()();
    assert.equal(h.reads.length, 1);
    assert.deepEqual(plain(await h.reads[0]), [true]);
    assert.equal(h.pill, null);
    assert.equal(h.timers.length, 0);
});

for (const event of ['focus moves', 'editing resumes']) {
    await test(`a released change checks again at the write when ${event}`, async () => {
        const { h, form, field } = await releaseDuringFailure();
        h.timers.shift()();
        assert.equal(h.reads.length, 1);
        if (event === 'focus moves') h.context.document.activeElement = field;
        else h.context.markUnsaved(form);
        assert.deepEqual(plain(await h.reads[0]), [false]);
        assert.ok(h.pill);
        assert.equal(h.elements['#a'].innerHTML, 'old a');
    });
}

await test('a newer announcement does not inherit the released change’s focus exception', async () => {
    const { h } = await releaseDuringFailure();
    h.sections.receiver.apply(['a']);
    h.timers.shift()();
    assert.equal(h.reads.length, 0);
    assert.ok(h.pill);
});

for (const status of [200, 500]) {
    await test(`an in-flight live read interrupted by a local ${status} refresh is accounted for`, async () => {
        const { sections, timers, context, reads } = livePage();
        const peer = Promise.withResolvers();
        context.fetch = () => peer.promise;
        sections.receiver.apply(['a']);
        timers.shift()();
        context.fetch = async () => new Response('local', { status });
        const local = sections.refresh('a', { broadcast: false });
        assert.deepEqual(plain(await local), [status === 200]);
        peer.resolve(new Response('outdated'));
        assert.deepEqual(plain(await reads[0]), [false]);
        assert.equal(timers.length, status === 200 ? 0 : 1);
        if (status === 500) {
            timers.shift()();
            assert.deepEqual(plain(await reads[1]), [false]);
            assert.equal(timers.length, 0);
        }
    });
}

/** Holds the presence check until the test releases the signal. */
function delayedPresence() {
    const presence = Promise.withResolvers();
    const h = livePage({
        async refresh(keys, run) {
            if (!keys.includes('deleted')) return run(keys);
            await presence.promise;
            return run(['a', 'b']);
        },
    });
    return { h, presence };
}

/** Starts a controlled local read of the first section. */
function delayedLocal({ sections, context }) {
    const local = Promise.withResolvers();
    const read = context.fetch;
    context.fetch = () => local.promise;
    const saved = sections.refresh('a', { broadcast: false });
    context.fetch = read;
    return { local, saved };
}

await test('a late peer callback checks its actual swap targets and lets the others proceed', async () => {
    const { h, presence } = delayedPresence();
    h.sections.receiver.apply(['deleted']);
    h.timers.shift()();
    const { local, saved } = delayedLocal(h);
    presence.resolve();
    assert.deepEqual(plain(await h.reads[0]), [false, true]);
    assert.equal(h.elements['#b'].innerHTML, 'fresh frag-b');
    local.resolve(new Response('', { status: 500 }));
    assert.deepEqual(plain(await saved), [false]);
    h.timers.shift()();
    assert.deepEqual(plain(await h.reads[1]), [true]);
    assert.equal(h.elements['#a'].innerHTML, 'fresh frag-a');
    assert.equal(h.timers.length, 0);
});

await test('a late callback’s additional target keeps the age of the signal that triggered it', async () => {
    const { h, presence } = delayedPresence();
    h.sections.receiver.apply(['a']);
    const { local, saved } = delayedLocal(h);
    h.sections.receiver.apply(['deleted']);
    h.timers.shift()();
    presence.resolve();
    assert.deepEqual(plain(await h.reads[0]), [false, true]);
    local.resolve(new Response('local'));
    assert.deepEqual(plain(await saved), [true]);
    assert.equal(h.timers.length, 1);
    h.timers.shift()();
    assert.deepEqual(plain(await h.reads[1]), [true]);
    assert.equal(h.elements['#a'].innerHTML, 'fresh frag-a');
});

await test('a swap exception releases its waiting live update', async () => {
    const { sections, timers, context, reads } = livePage();
    const failed = Promise.withResolvers();
    const swap = context.krtFetch.swap;
    context.krtFetch.swap = () => failed.promise;
    const saved = sections.refresh('a');
    context.krtFetch.swap = swap;
    sections.receiver.apply(['a']);
    timers.shift()();
    failed.reject(new Error('swap failed'));
    await assert.rejects(saved, /swap failed/);
    assert.equal(reads.length, 0);
    timers.shift()();
    assert.deepEqual(plain(await reads[0]), [true]);
});

await test('a superseded local read cannot release the next one’s waiting update', async () => {
    const { sections, timers, context, reads } = livePage();
    const first = Promise.withResolvers();
    const next = Promise.withResolvers();
    context.fetch = () => first.promise;
    const stale = sections.refresh('a');
    sections.receiver.apply(['a']);
    context.fetch = () => next.promise;
    const current = sections.refresh('a');
    first.resolve(new Response('stale'));
    assert.deepEqual(plain(await stale), [false]);
    timers.shift()();
    next.resolve(new Response('current'));
    assert.deepEqual(plain(await current), [true]);
    assert.equal(reads.length, 0);
    assert.equal(timers.length, 0);
});

await test('a refresh tells the receiver only which sections reached the page', async () => {
    const h = harness([], {}, ['frag-b']);
    const sections = h.krtPageSections.create(declaration({ receiver: {} }));
    const refresh = sections.refresh(['a', 'b'], { broadcast: false });
    assert.ok(h.live.refreshes.every((keys) => keys === null));
    assert.deepEqual(plain(await refresh), [true, false]);
    assert.deepEqual(plain(h.live.refreshes).flat(), ['a']);
});

await test('a conflict handler that waits keeps the write waiting', async () => {
    const h = harness([
        new Response('{"code":"OPTIMISTIC_LOCK"}', { status: 409, headers: PROBLEM_TYPE }),
    ]);
    const sections = h.krtPageSections.create(declaration());
    let release = () => {};
    let done = false;
    const write = sections
        .write({
            method: 'PATCH',
            url: '/api/x',
            payload: {},
            onConflict: () =>
                new Promise((resolve) => {
                    release = () => resolve(false);
                }),
        })
        .then(() => {
            done = true;
        });
    await new Promise((resolve) => setTimeout(resolve, 10));
    assert.equal(done, false);
    assert.deepEqual(h.ui.confirms, []);
    release();
    await write;
    assert.deepEqual(h.ui.confirms, ['Conflict']);
});

await test('the receiver hands a fallback-first room on to its subscription', async () => {
    const h = harness();
    h.krtPageSections.create(declaration({ receiver: { fallbackFirst: true } }));
    h.krtPageSections.create(declaration({ receiver: {} }));
    assert.equal(h.live.receivers[0].fallbackFirst, true);
    assert.equal(h.live.receivers[1].fallbackFirst, undefined);
});

await test('the receiver can widen the sections a peer change re-renders', async () => {
    const h = livePage({ expand: (keys) => keys.concat(['a']) });
    h.sections.receiver.apply(['b']);
    h.timers.shift()();
    assert.deepEqual(plain(await h.reads[0]), [true, true]);
    assert.equal(fragmentCalls(h).length, 2);
});

await test('a change still respects the active view when its timer fires', () => {
    let active = 'a';
    const h = livePage({ expand: (keys) => keys.filter((key) => key === active) });
    h.sections.receiver.apply(['a']);
    active = 'b';
    h.timers.shift()();
    assert.equal(h.reads.length, 0);
});

await test('a dependent section waits without holding up the directly changed section', async () => {
    const h = livePage({ expand: (keys) => [...new Set([...keys, 'a'])] });
    h.sections.receiver.apply(['b']);
    const saved = h.sections.refresh('a', { broadcast: false });
    h.timers.shift()();
    assert.deepEqual(plain(await saved), [true]);
    assert.deepEqual(plain(await h.reads[0]), [true]);
    assert.equal(h.elements['#b'].innerHTML, 'fresh frag-b');
    assert.equal(fragmentCalls(h).length, 2);
});

await test('a newer change to a dependency supersedes an older direct change in one batch', async () => {
    const h = livePage({ expand: (keys) => [...new Set([...keys, 'a'])] });
    h.sections.receiver.apply(['a']);
    const saved = h.sections.refresh('a', { broadcast: false });
    h.sections.receiver.apply(['b']);
    h.timers.shift()();
    assert.deepEqual(plain(await saved), [true]);
    assert.deepEqual(plain(await h.reads[0]), [true]);
    assert.equal(h.timers.length, 1);
    h.timers.shift()();
    assert.deepEqual(plain(await h.reads[1]), [true]);
    assert.equal(fragmentCalls(h).filter(({ url }) => url.includes('fragment=frag-a')).length, 2);
});

await test('resuming a blocked source does not fetch its dependent a second time', async () => {
    const h = livePage({ expand: (keys) => [...new Set([...keys, 'a'])] });
    const saved = h.sections.refresh('b', { broadcast: false });
    h.sections.receiver.apply(['b']);
    h.timers.shift()();
    assert.deepEqual(plain(await saved), [true]);
    assert.deepEqual(plain(await h.reads[0]), [true]);
    h.timers.shift()();
    assert.deepEqual(plain(await h.reads[1]), [true]);
    assert.equal(fragmentCalls(h).filter(({ url }) => url.includes('fragment=frag-a')).length, 1);
});

await test('refresh and notify honour alsoBroadcast and the broadcast opt-out', async () => {
    const h = harness();
    const sections = h.krtPageSections.create(declaration({ alsoBroadcast: ['chart'] }));
    await sections.refresh(['a']);
    sections.notify('b');
    await sections.refresh(['a'], { broadcast: false });
    assert.deepEqual(plain(h.live.sent), [
        { topic: 'room:1', keys: ['a', 'chart'] },
        { topic: 'room:1', keys: ['b', 'chart'] },
    ]);
});

await test('a page without an entity id neither fetches nor broadcasts nor subscribes', async () => {
    const h = harness();
    const sections = h.krtPageSections.create(
        declaration({ pageUrl: () => null, topic: () => null, receiver: {} }),
    );
    assert.equal(sections.receiver, null);
    assert.deepEqual(await sections.refresh(['a']), [false]);
    assert.equal(h.calls.length, 0);
    assert.equal(h.live.sent.length, 0);
});

await test('a custom broadcast replaces the topic broadcast', async () => {
    const h = harness();
    const seen = [];
    const sections = h.krtPageSections.create(
        declaration({ topic: undefined, broadcast: (keys) => seen.push(keys) }),
    );
    sections.notify(['a']);
    assert.deepEqual(plain(seen), [['a']]);
    assert.equal(h.live.sent.length, 0);
});

await test('a receiver driven by events needs no topic', async () => {
    const h = harness();
    h.krtPageSections.create(
        declaration({ topic: undefined, receiver: { events: { changed: 'krt:x-changed' } } }),
    );
    assert.equal(h.live.receivers.length, 1);
});

await test('a page that declares neither dict nor keys still refreshes and receives', async () => {
    const h = harness();
    const sections = h.krtPageSections.create(
        declaration({ dict: undefined, keys: undefined, receiver: {} }),
    );
    sections.receiver.apply(['b']);
    await new Promise((resolve) => setTimeout(resolve, 0));
    assert.equal(h.elements['#b'].innerHTML, 'fresh frag-b');
    await sections.refresh(['a']);
    assert.equal(h.elements['#a'].innerHTML, 'fresh frag-a');
});

await test('sections sharing a container and fragment are fetched once', async () => {
    const h = harness();
    const sections = h.krtPageSections.create(
        declaration({
            sections: {
                a: { container: '#a', fragmentValue: 'frag-a' },
                alias: { container: '#a', fragmentValue: 'frag-a' },
                b: { container: '#b', fragmentValue: 'frag-b' },
            },
        }),
    );
    const flags = await sections.refresh(['a', 'alias', 'b']);
    assert.deepEqual(plain(flags), [true, true, true]);
    assert.equal(fragmentCalls(h).length, 2);
});

await test('a retargetable receiver is built before the topic is known', async () => {
    const h = harness();
    const sections = h.krtPageSections.create(
        declaration({ topic: () => null, receiver: { retargetable: true } }),
    );
    assert.equal(h.live.receivers.length, 1);
    assert.equal(typeof sections.receiver.retarget, 'function');
});

await test('a receiver refresh hook wraps the re-render of a peer change', async () => {
    const h = harness();
    const seen = [];
    const sections = h.krtPageSections.create(
        declaration({
            receiver: {
                refresh(keys, run) {
                    seen.push(keys);
                    return run(keys);
                },
            },
        }),
    );
    sections.receiver.apply(['b']);
    await new Promise((resolve) => setTimeout(resolve, 0));
    assert.deepEqual(plain(seen), [['b']]);
    assert.equal(h.elements['#b'].innerHTML, 'fresh frag-b');
    assert.equal(h.live.sent.length, 0);
});

await test('onConflict replaces the conflict confirm and keeps a 409 away from onError', async () => {
    const h = harness([
        new Response('{"code":"OPTIMISTIC_LOCK"}', { status: 409, headers: PROBLEM_TYPE }),
    ]);
    const sections = h.krtPageSections.create(declaration());
    const seen = [];
    const result = await sections.write({
        method: 'PATCH',
        url: '/api/x',
        payload: {},
        onConflict: (body) => seen.push(`conflict:${body.code}`),
        onError: (status) => seen.push(`error:${status}`),
    });
    assert.equal(result.status, 409);
    assert.deepEqual(plain(seen), ['conflict:OPTIMISTIC_LOCK']);
    assert.deepEqual(h.ui.confirms, []);
});

await test('onConflict returning false still shows the conflict confirm', async () => {
    const h = harness([
        new Response('{"code":"OPTIMISTIC_LOCK"}', { status: 409, headers: PROBLEM_TYPE }),
    ]);
    const sections = h.krtPageSections.create(declaration());
    await sections.write({ method: 'PATCH', url: '/api/x', payload: {}, onConflict: () => false });
    assert.deepEqual(h.ui.confirms, ['Conflict']);
});

await test('onError sees a non-409 failure and a page without sections can write', async () => {
    const h = harness([new Response('{}', { status: 500, headers: PROBLEM_TYPE })]);
    const sections = h.krtPageSections.create({ dict: undefined, keys: undefined });
    const seen = [];
    await sections.write({
        method: 'PATCH',
        url: '/api/x',
        payload: {},
        onError: (status) => seen.push(status),
    });
    assert.deepEqual(plain(seen), [500]);
});

await test('submitForm applies the same decoration, refresh and 409 routing as write', async () => {
    const h = harness([
        new Response('{}', { status: 200, headers: JSON_TYPE }),
        new Response('{"code":"OPTIMISTIC_LOCK"}', { status: 409, headers: PROBLEM_TYPE }),
    ]);
    const sections = h.krtPageSections.create(declaration());
    const seen = [];
    const ok = await sections.submitForm({
        method: 'POST',
        url: '/api/x',
        formData: new URLSearchParams({ a: '1' }),
        refresh: ['a'],
        onSuccess: () => seen.push('success'),
    });
    assert.equal(ok.ok, true);
    assert.deepEqual(plain(seen), ['success']);
    assert.deepEqual(plain(h.live.sent), [{ topic: 'room:1', keys: ['a'] }]);
    const failed = await sections.submitForm({
        method: 'POST',
        url: '/api/x',
        formData: new URLSearchParams({ a: '1' }),
        onConflict: (body) => seen.push(`conflict:${body.code}`),
    });
    assert.equal(failed.status, 409);
    assert.deepEqual(plain(seen), ['success', 'conflict:OPTIMISTIC_LOCK']);
});

await test('a conflict string passed to a write wins over the derived one', async () => {
    const h = harness([
        new Response('{"code":"OPTIMISTIC_LOCK"}', { status: 409, headers: PROBLEM_TYPE }),
    ]);
    const sections = h.krtPageSections.create(declaration());
    await sections.write({
        method: 'PATCH',
        url: '/api/x',
        payload: {},
        conflict: { title: 'Own title' },
    });
    assert.deepEqual(h.ui.confirms, ['Own title']);
});

await test('publish is a no-op without a topic', async () => {
    const h = harness();
    h.krtPageSections.publish(null, ['a']);
    h.krtPageSections.publish('room:2', ['a']);
    assert.deepEqual(plain(h.live.sent), [{ topic: 'room:2', keys: ['a'] }]);
});

await test('the section keys the server rendered bound the wired sections', async () => {
    const h = harness([], { ROOM: 'a,b,c' });
    const seam = h.krtPageSections.create(declaration({ topicClass: 'ROOM' }));
    assert.deepEqual(plain(seam.allowedKeys), ['a', 'b', 'c']);
    assert.deepEqual(Object.keys(seam.sections), ['a', 'b']);
    assert.deepEqual(h.reports.errors, []);
});

await test('a wired key the server did not render is reported and dropped', async () => {
    const h = harness([], { ROOM: 'a' });
    const seam = h.krtPageSections.create(declaration({ topicClass: 'ROOM' }));
    assert.deepEqual(Object.keys(seam.sections), ['a']);
    assert.equal(h.reports.errors.length, 1);
    assert.match(h.reports.errors[0], /'b'.*ROOM/);
    assert.deepEqual(await seam.refresh('b', { broadcast: false }), [false]);
});

await test('a topic class without a rendered meta warns and keeps the wiring', async () => {
    const h = harness([], {});
    const seam = h.krtPageSections.create(declaration({ topicClass: 'ROOM' }));
    assert.equal(seam.allowedKeys, null);
    assert.deepEqual(Object.keys(seam.sections), ['a', 'b']);
    assert.equal(h.reports.warnings.length, 1);
});

await test('a page without a topic class reads no server keys', async () => {
    const h = harness([], { ROOM: 'a' });
    const seam = h.krtPageSections.create(declaration());
    assert.equal(seam.allowedKeys, null);
    assert.deepEqual(Object.keys(seam.sections), ['a', 'b']);
    assert.deepEqual(h.reports.warnings, []);
});

if (failures > 0) {
    console.error(`${failures} failed`);
    process.exit(1);
}
