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
 * Tests how the list of the mission templates follows the rooms of its owners (REQ-FE-015): the page
 * sections and the live-sync socket are the real ones over a fake relay that says after every join
 * that a change was missed.
 */

import assert from 'node:assert/strict';
import { test } from 'node:test';
import vm from 'node:vm';
import { bundleModule } from './flatten-module.mjs';

const STUBS = {
    '/js/kernel/krt-drafts.js': 'export function registerDraftAdapter() {}',
    '/js/kernel/krt-fetch.js': [
        'export const krtFetch = __page;',
        'export const krtSessionGate = {};',
    ].join('\n'),
    '/js/kernel/krt-maintenance.js': 'export const krtMaintenance = {};',
    '/js/kernel/toast.js': 'export function showKrtConfirm() { return true; }',
    '/js/kernel/unsaved-changes.js': 'export function hasUnsavedChanges() { return false; }',
    '/js/mission/mission-template-draft.js': 'export const TEMPLATE_DRAFT_KEY = "draft";',
    '/js/mission/mission-template-editor.js':
        'export function createMissionTemplateEditor() { return __page.editor; }',
    '/js/mission/mission-template-source.js': 'export function templateFromSourceMission() {}',
};

const SOURCE = bundleModule('mission/mission-templates.js', STUBS);

/**
 * Opens the page on the templates of the owner alpha.
 *
 * @param {(owner: string) => boolean | Promise<boolean>} isRead whether the list of an owner can be read
 * @returns {Promise<object>} the reads and joins by owner, the error line, and the page's controls
 */
async function open(isRead) {
    class HTMLElement {
        constructor(more = {}) {
            Object.assign(this, { dataset: {}, listeners: {}, hidden: true }, more);
        }
        addEventListener(type, run) {
            this.listeners[type] = run;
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
        matches() {
            return false;
        }
        closest() {
            return null;
        }
    }
    class HTMLSelectElement extends HTMLElement {}
    class HTMLButtonElement extends HTMLElement {}
    class HTMLAnchorElement extends HTMLElement {
        closest() {
            return this;
        }
    }
    const pages = [];
    const reads = [];
    const joins = [];
    const timers = [];
    const sockets = [];
    class WebSocket {
        static OPEN = 1;
        static CONNECTING = 0;
        readyState = WebSocket.OPEN;
        listeners = {};
        constructor() {
            sockets.push(this);
        }
        addEventListener(type, run) {
            this.listeners[type] = run;
        }
        send(frame) {
            joins.push(JSON.parse(frame).topic.split(':')[1]);
        }
        hear(message) {
            this.listeners.message({ data: JSON.stringify(message) });
        }
    }
    const scope = new HTMLSelectElement({ value: 'alpha' });
    const error = new HTMLElement();
    const remove = new HTMLButtonElement();
    const edit = new HTMLButtonElement({
        dataset: { templateId: 'one' },
        closest() {
            return this;
        },
        focus() {
            context.document.activeElement = this;
        },
    });
    const create = new HTMLButtonElement({
        focus() {
            context.document.activeElement = this;
        },
    });
    let deleted = false;
    let pill = null;
    const byId = {
        'mission-template-workspace': new HTMLElement({
            dataset: { listUrl: '/missions/templates/list', listError: 'not read' },
        }),
        'mission-template-editor': new HTMLElement(),
        'mission-template-list': new HTMLElement({ contains: (node) => node === edit }),
        'mission-template-list-error': error,
    };
    const bySelector = {
        '#mission-template-scope': scope,
        '[data-testid="mission-template-create"]': create,
        '#mission-template-list': byId['mission-template-list'],
    };
    const context = vm.createContext({
        __page: {
            getJson: () => ({ id: 'one', owningOrgUnitId: scope.value, version: 1 }),
            async write({ method, onSuccess }) {
                assert.equal(method, 'DELETE');
                deleted = true;
                announce(scope.value);
                await onSuccess();
            },
            async swap({ url }, canApply) {
                const params = new URLSearchParams(url.split('?')[1]);
                const owner = params.get('ownerId');
                pages.push(Number(params.get('page')));
                reads.push(owner);
                const sequence = reads.length;
                const ok = await isRead(owner);
                if (!ok || sequence !== reads.length || (canApply && !canApply())) return false;
                edit.isConnected = !deleted;
                return true;
            },
            editor: {
                form: new HTMLElement({
                    querySelector: (sel) => (sel === '[data-template-delete]' ? remove : null),
                }),
                draftAdapter: {},
                open() {},
                close() {},
            },
        },
        HTMLElement,
        HTMLSelectElement,
        HTMLButtonElement,
        HTMLAnchorElement,
        WebSocket,
        URL,
        console: { warn() {}, error: console.error },
        location: { protocol: 'https:', host: 'example.test' },
        setTimeout: (run) => timers.push(run),
        clearTimeout() {},
        document: {
            activeElement: null,
            addEventListener() {},
            body: { appendChild: (element) => (pill = element) },
            createElement: () =>
                new HTMLElement({
                    remove() {
                        pill = null;
                    },
                }),
            getElementById: (id) => byId[id] ?? (pill?.id === id ? pill : null),
            querySelector: (selector) => bySelector[selector] ?? null,
            querySelectorAll: (sel) => (bySelector[sel] ? [bySelector[sel]] : []),
        },
    });
    context.window = context;
    vm.runInContext(SOURCE, context);
    const [socket] = sockets;
    const announce = (owner) =>
        socket.hear({
            type: 'changed',
            topic: `mission-templates:${owner}`,
            sections: ['list'],
        });
    let answered = 0;
    const settle = async () => {
        for (let round = 0; round < 10; round += 1) {
            for (; answered < joins.length; answered += 1) {
                const topic = `mission-templates:${joins[answered]}`;
                socket.hear({ type: 'subscribed', topic, missed: true });
            }
            timers.splice(0).forEach((run) => run());
            await new Promise((resolve) => setImmediate(resolve));
        }
    };
    await settle();
    return {
        reads,
        joins,
        error,
        scope,
        pages,
        async deleteTemplate() {
            await byId['mission-template-workspace'].listeners.click({ target: edit });
            await remove.listeners.click();
        },
        edit,
        create,
        document: context.document,
        async paginate(index) {
            const link = new HTMLAnchorElement({ href: `https://example.test/?page=${index}` });
            await byId['mission-template-list'].listeners.click({
                target: link,
                preventDefault() {},
                stopPropagation() {},
            });
        },
        focusList() {
            const list = byId['mission-template-list'];
            list.contains = (node) => node === list;
            context.document.activeElement = list;
        },
        resume() {
            context.document.activeElement = null;
            pill.listeners.click();
        },
        settle,
        choose: async (owner) => {
            scope.value = owner;
            scope.listeners.change();
            await settle();
        },
        change: async (owner) => {
            announce(owner);
            await settle();
        },
    };
}

test('a delete removes the template before returning focus even when its echo is due', async () => {
    const started = Promise.withResolvers();
    const local = Promise.withResolvers();
    const echo = Promise.withResolvers();
    let deleting = false;
    const page = await open(() => {
        if (!deleting) return true;
        if (page.reads.length > 2) return echo.promise;
        started.resolve();
        return local.promise;
    });
    deleting = true;
    const done = page.deleteTemplate();
    await started.promise;
    await page.settle();
    local.resolve(true);
    await done;
    echo.resolve(true);
    await page.settle();
    assert.equal(page.edit.isConnected, false);
    assert.equal(page.document.activeElement, page.create);
    assert.equal(page.error.hidden, true);
    assert.deepEqual(page.reads, ['alpha', 'alpha']);
});

test('a peer response delayed by focus leaves the owner and error state alone', async () => {
    let focus = false;
    const page = await open(() => {
        if (focus) page.focusList();
        return true;
    });
    focus = true;
    await page.change('alpha');
    assert.equal(page.error.hidden, true);
    assert.deepEqual(page.joins, ['alpha']);
    focus = false;
    page.resume();
    await page.settle();
    assert.deepEqual(page.reads, ['alpha', 'alpha', 'alpha']);
});

test('a pending peer update does not hide a failed page change or retry the wrong page', async () => {
    let readable = true;
    const page = await open(() => readable);
    page.focusList();
    await page.change('alpha');

    readable = false;
    await page.paginate(1);
    assert.equal(page.error.textContent, 'not read');

    readable = true;
    page.resume();
    await page.settle();
    assert.deepEqual(page.pages, [0, 1, 0]);
});

test('a list that cannot be read is read once per announced change', async () => {
    const page = await open(() => false);

    assert.deepEqual(page.reads, ['alpha']);
    assert.equal(page.error.textContent, 'not read');

    await page.change('alpha');
    assert.deepEqual(page.reads, ['alpha', 'alpha']);
    assert.deepEqual(page.joins, ['alpha']);
});

test('an owner whose list cannot be read leaves the page with the one before, in its room', async () => {
    const page = await open((owner) => owner === 'alpha');
    page.reads.length = 0;

    await page.choose('bravo');

    assert.equal(page.scope.value, 'alpha');
    assert.deepEqual(page.joins, ['alpha', 'bravo', 'alpha']);
    assert.deepEqual(page.reads, ['bravo', 'alpha']);
    await page.change('alpha');
    assert.deepEqual(page.reads, ['bravo', 'alpha', 'alpha']);
});

test('when both lists fail the choice reads each owner once and stops', async () => {
    const page = await open(() => false);
    page.reads.length = 0;

    await page.choose('bravo');

    assert.deepEqual(page.reads, ['bravo', 'alpha']);
    assert.deepEqual(page.joins, ['alpha', 'bravo', 'alpha']);
    assert.equal(page.scope.value, 'alpha');
    assert.equal(page.error.textContent, 'not read');
});
