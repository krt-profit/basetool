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
 * Regression tests for the message after a refused note of an inventory entry: the reason the server
 * gives, whatever its status, the missing permission, and the general text without a reason.
 */

import assert from 'node:assert/strict';
import test from 'node:test';
import vm from 'node:vm';
import { flattenModule } from './flatten-module.mjs';

const STUBS = {
    '/js/kernel/krt-modal.js': 'const krtModal = { open() {}, close() {} };',
    '/js/kernel/krt-fetch.js': 'const krtFetch = { serialize: (_queue, task) => task() };',
    '/js/kernel/krt-page-sections.js':
        'const krtPageSections = { create: () => ({ write: (options) => __page.writes.push(options) }) };',
    '/js/kernel/toast.js': [
        'function showFrontendErrorToast(m) { __page.errors.push(m); }',
        'function showFrontendSuccessToast() {} function showKrtConfirm() {}',
    ].join('\n'),
    '/js/inventory/inventory-hooks.js': 'const inventoryHooks = {};',
};

/** Saves a note and answers with a refusal; returns the messages. */
function refuse(status, body) {
    const page = { writes: [], errors: [] };
    const context = vm.createContext({
        __page: page,
        noteI18n: { forbidden: 'forbidden', generic: 'generic' },
        document: {
            getElementById: (id) =>
                id === 'noteModalTextarea' ? { value: 'text', focus() {} } : null,
        },
        setTimeout() {},
    });
    vm.runInContext(flattenModule('inventory/inventory-note-modal.js', STUBS), context);
    context.button = { getAttribute: (name) => (name === 'data-id' ? 'entry' : '1') };
    vm.runInContext('openNoteModal(button); saveNote();', context);
    page.writes[0].onError(status, body);
    return page.errors;
}

test('a refused note names the reason of the server', () => {
    assert.deepEqual(refuse(400, { detail: 'Die Anfrage ist nicht lesbar.' }), [
        'Die Anfrage ist nicht lesbar.',
    ]);
    assert.deepEqual(refuse(422, { detail: 'Der Eintrag ist gesperrt.' }), [
        'Der Eintrag ist gesperrt.',
    ]);
});

test('a refused note without a reason, and one without permission, have their own text', () => {
    assert.deepEqual(refuse(500, null), ['generic']);
    assert.deepEqual(refuse(400, {}), ['generic']);
    assert.deepEqual(refuse(403, { detail: 'Access denied' }), ['forbidden']);
});
