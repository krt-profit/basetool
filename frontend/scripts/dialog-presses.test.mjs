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
 * (run-once.js); and for where the focus goes when a dialog (krt-modal.js) or a question (toast.js)
 * closes.
 */

import assert from 'node:assert/strict';
import test from 'node:test';
import vm from 'node:vm';
import { BrowserPage } from './browser-page.mjs';
import { flattenModule, linkModules } from './flatten-module.mjs';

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
    dropWish((of) => of === 'two');
    read.resolve('found');
    assert.equal(await waiting, 'found');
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

const LIST = '<button type="button" id="named">Eins</button><button type="button">Zwei</button>';

/**
 * Opens a page with two buttons in a list and a dialog, with the real dialogs and questions.
 *
 * @returns {{ page: BrowserPage, list: any, buttons: () => any[], lost: any[], modal: any,
 *     ask: () => Promise<boolean> }} the page, what it renders, the controls that got no focus back,
 *     and what opens a dialog or a question
 */
function openPage() {
    const page = new BrowserPage({
        url: 'http://localhost/',
        markup: `<main id="list">${LIST}</main><dialog class="krt-modal-overlay is-hidden" id="dialog">
            <div class="krt-modal"><input type="text" id="field"></div></dialog>`,
        fetch: () => Promise.reject(new TypeError('offline')),
        globals: { krtToastI18n: {} },
    });
    page.run(
        `${linkModules(['kernel/krt-modal.js', 'kernel/toast.js'])}
        window.ask = __modules['/js/kernel/toast.js'].showKrtConfirm;`,
    );
    const list = page.document.getElementById('list');
    const lost = [];
    page.document.addEventListener('krt:focus-lost', ({ detail }) => lost.push(detail.control));
    const { krtModal: modal, ask } = page.window;
    return { page, list, buttons: () => list.querySelectorAll('button'), lost, modal, ask };
}

for (const [how, isYes, act] of [
    ['a press', true, (page) => page.click(page.document.querySelector('.krt-confirm-ok'))],
    ['a press', false, (page) => page.click(page.document.querySelector('.krt-confirm-cancel'))],
    ['Enter', true, (page) => page.enter()],
    ['Escape', false, (page) => page.escape()],
]) {
    test(`a question ${isYes ? 'confirmed' : 'cancelled'} by ${how} gives the focus back`, async () => {
        const { page, buttons, ask, lost } = openPage();
        const [, opener] = buttons();
        const answers = [];
        opener.addEventListener('click', async () => answers.push(await ask()));
        await page.click(opener);
        await page.clock.pass(100);
        assert.ok(page.active.classList.contains('krt-confirm-ok'));
        await act(page);
        assert.ok(page.active === opener);
        assert.ok(!page.document.querySelector('.krt-confirm-overlay'), 'it asks once');
        assert.deepEqual(answers, [isYes]);
        assert.equal(lost.length, 0);
    });
}

/** Opens a question from the second button and waits until it has the focus. */
async function openQuestion() {
    const it = openPage();
    const [, opener] = it.buttons();
    const answers = [];
    opener.addEventListener('click', async () => answers.push(await it.ask()));
    await it.page.tabTo(opener);
    await it.page.enter();
    await it.page.clock.pass(100);
    const part = (name) => it.page.document.querySelector(`.krt-confirm-${name}`);
    return { ...it, opener, answers, part };
}

test('Enter on the cancel button of a question cancels', async () => {
    const { page, opener, answers, part } = await openQuestion();
    await page.tabTo(part('cancel'));
    await page.enter();
    assert.deepEqual(answers, [false]);
    assert.ok(page.active === opener);
    assert.ok(!part('overlay'), 'it asks once');
});

test('Enter confirms a question while none of its buttons has the focus', async () => {
    const { page, answers, part } = await openQuestion();
    await page.click(part('message'));
    assert.ok(!page.active);
    await page.enter();
    assert.deepEqual(answers, [true]);
});

for (const isBack of [false, true]) {
    test(`${isBack ? 'Shift+Tab' : 'Tab'} goes round between the buttons of a question`, async () => {
        const { page, part } = await openQuestion();
        for (const name of ['cancel', 'ok', 'cancel']) {
            await page.tab(isBack);
            assert.ok(page.active === part(name));
        }
    });

    test(`${isBack ? 'Shift+Tab' : 'Tab'} brings the focus back into a question`, async () => {
        const { page, buttons, answers, part } = await openQuestion();
        await page.tabTo(buttons()[0]);
        await page.tab(isBack);
        assert.ok(page.active === part('cancel'));
        await page.enter();
        assert.deepEqual(answers, [false]);
    });
}

test('an Enter key that is held down answers no question', async () => {
    const { page, answers, part } = await openQuestion();
    await page.enter(true);
    await page.tabTo(part('cancel'));
    await page.enter(true);
    assert.deepEqual(answers, []);
    assert.ok(part('overlay'));
    await page.tabTo(part('ok'));
    await page.enter();
    assert.deepEqual(answers, [true]);
});

test('a dialog gives the focus to the element with the id of its opener', async () => {
    const { page, list, buttons, modal, lost } = openPage();
    const [opener] = buttons();
    await page.tabTo(opener);
    modal.open('dialog');
    assert.equal(page.active.id, 'field');
    list.innerHTML = LIST;
    modal.close('dialog');
    assert.ok(page.active !== opener && page.active === buttons()[0]);
    assert.equal(lost.length, 0);
});

test('the page hears of an opener that cannot take the focus back', async () => {
    for (const lose of [
        ({ list }) => (list.innerHTML = LIST),
        ({ buttons }) => (buttons()[1].disabled = true),
    ]) {
        const it = openPage();
        const [, opener] = it.buttons();
        await it.page.tabTo(opener);
        it.modal.open('dialog');
        lose(it);
        it.modal.close('dialog');
        assert.equal(it.lost.length, 1);
        assert.ok(it.lost[0] === opener);
    }
});

test('a dialog that opened while nothing had the focus gives none back', () => {
    const { page, modal, lost } = openPage();
    modal.open('dialog');
    modal.close('dialog');
    assert.ok(!page.active);
    assert.equal(lost.length, 0);
});
