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
 * Tests for the kernel modules that keep presses and late answers apart: the openings of a dialog
 * (own-dialog.js), the last press that waits (last-wish.js) and the run that happens once
 * (run-once.js).
 */

import assert from 'node:assert/strict';
import test from 'node:test';
import vm from 'node:vm';
import { flattenModule } from './flatten-module.mjs';

const STUBS = {
    '/js/kernel/krt-modal.js': [
        'const krtModal = {',
        '  open(id, options) { __page.modal = id; __page.options = options; },',
        '  close() { __page.modal = null; },',
        '  isOpen(id) { return __page.modal === id; },',
        '  topmost() { return __page.modal; },',
        '};',
    ].join('\n'),
    '/js/kernel/toast.js': 'function showFrontendErrorToast(m) { __page.errors.push(m); }',
};

/** Loads the modules on a page without a dialog. */
function load() {
    const page = { modal: null, question: null, errors: [] };
    const context = vm.createContext({
        __page: page,
        document: { querySelector: () => page.question },
    });
    vm.runInContext(flattenModule(['kernel/own-dialog.js', 'kernel/run-once.js'], STUBS), context);
    const named = 'openOwnDialog, isCovered, askLast, dropWish, tellFailure, ReadFailure, runOnce';
    return { page, ...vm.runInContext(`({ ${named} })`, context) };
}

/** A read that is answered on demand. */
function later() {
    const read = {};
    read.answer = new Promise((resolve, reject) => Object.assign(read, { resolve, reject }));
    return read;
}

test('an opening closes the dialog only while it shows', () => {
    const { page, openOwnDialog } = load();
    const first = openOwnDialog('dialog', { focus: 'field' });
    assert.equal(page.options.focus, 'field');
    assert.equal(first.isShown(), true);
    const second = openOwnDialog('dialog');
    assert.equal(first.isShown(), false);
    first.close();
    assert.equal(page.modal, 'dialog');
    second.close();
    assert.equal(page.modal, null);
    assert.equal(second.isShown(), false);
});

test('an opening of one dialog leaves the count of another alone', () => {
    const { page, openOwnDialog } = load();
    const first = openOwnDialog('one');
    openOwnDialog('two');
    page.modal = 'one';
    assert.equal(first.isShown(), true);
});

test('the page is covered by a dialog and by a question', () => {
    const { page, openOwnDialog, isCovered } = load();
    assert.equal(isCovered(), false);
    openOwnDialog('dialog').close();
    page.question = {};
    assert.equal(isCovered(), true);
    page.question = null;
    openOwnDialog('dialog');
    assert.equal(isCovered(), true);
});

test('only the last press that waits gets its answer', async () => {
    const { askLast } = load();
    const [one, two] = [later(), later()];
    const first = askLast({ what: 'tab', of: 'one' }, () => one.answer);
    const second = askLast({ what: 'tab', of: 'two' }, () => two.answer);
    two.resolve('two');
    one.resolve('one');
    assert.equal(await first, null);
    assert.equal(await second, 'two');
});

test('the same press does not wait twice', async () => {
    const { askLast } = load();
    const read = later();
    const first = askLast({ what: 'tab' }, () => read.answer);
    assert.equal(await askLast({ what: 'tab' }, () => assert.fail('read twice')), null);
    read.resolve('found');
    assert.equal(await first, 'found');
    assert.equal(await askLast({ what: 'tab' }, async () => 'again'), 'again');
});

test('a repeated press takes over where it was asked from', async () => {
    const { askLast, dropWish } = load();
    const read = later();
    const wish = { what: 'tab', of: 'one', from: 'panel', unitId: 'alpha' };
    const waiting = askLast(wish, () => read.answer);
    await askLast({ what: 'tab', of: 'one', from: 'card', unitId: 'beta' }, () =>
        assert.fail('read twice'),
    );
    dropWish(({ from }) => from === 'panel');
    read.resolve('found');

    assert.equal(await waiting, 'found');
    assert.deepEqual([wish.from, wish.unitId], ['card', 'beta']);
});

test('a dialog that opens takes the waiting press back', async () => {
    const { askLast, openOwnDialog } = load();
    const read = later();
    const waiting = askLast({ what: 'tab' }, () => read.answer);
    openOwnDialog('dialog');
    read.resolve('found');
    assert.equal(await waiting, null);
});

test('a waiting press can be taken back by what it belongs to', async () => {
    const { askLast, dropWish } = load();
    const read = later();
    const waiting = askLast({ what: 'tab', of: 'one' }, () => read.answer);
    dropWish(({ of }) => of === 'two');
    read.resolve('found');
    assert.equal(await waiting, 'found');
});

test('a waiting press can be taken back by the part of the page it came from', async () => {
    const { askLast, dropWish } = load();
    const read = later();
    const waiting = askLast({ what: 'tab', of: 'one', from: 'list' }, () => read.answer);
    dropWish(({ from }) => from === 'list');
    read.resolve('found');
    assert.equal(await waiting, null);
});

test('a read can ask whether the page still waits for it', async () => {
    const { askLast, dropWish } = load();
    const read = later();
    const asked = [];
    const waiting = askLast({ what: 'tab' }, async (isDue) => {
        asked.push(isDue());
        await read.answer;
        asked.push(isDue());
    });
    dropWish();
    read.resolve();
    await waiting;
    assert.deepEqual(asked, [true, false]);
});

test('a failed read is told, unless another press took over', async () => {
    const { page, askLast, ReadFailure } = load();
    assert.equal(
        await askLast({ what: 'tab' }, async () => {
            throw new ReadFailure('not found');
        }),
        null,
    );
    assert.deepEqual(page.errors, ['not found']);
    const read = later();
    const first = askLast({ what: 'one' }, () => read.answer);
    const second = askLast({ what: 'two' }, async () => 'two');
    read.reject(new ReadFailure('late'));
    assert.equal(await first, null);
    assert.equal(await second, 'two');
    assert.deepEqual(page.errors, ['not found']);
});

test('a fault that is no failed read is not swallowed', async () => {
    const { askLast } = load();
    const broken = askLast({ what: 'tab' }, async () => {
        throw new TypeError('broken');
    });
    await assert.rejects(broken, { message: 'broken' });
});

test('a second run gets the outcome of the first until that is done', async () => {
    const { runOnce } = load();
    const read = later();
    let runs = 0;
    const task = () => {
        runs += 1;
        return read.answer;
    };
    const both = [runOnce('close one', task), runOnce('close one', task)];
    assert.equal(await runOnce('close two', async () => 'other'), 'other');
    read.resolve('closed');
    assert.deepEqual(await Promise.all(both), ['closed', 'closed']);
    assert.equal(runs, 1);
    await runOnce('close one', task);
    assert.equal(runs, 2);
});

test('a run that failed can start again', async () => {
    const { runOnce } = load();
    await assert.rejects(
        runOnce('close', async () => {
            throw new Error('lost');
        }),
    );
    assert.equal(await runOnce('close', async () => 'closed'), 'closed');
});
