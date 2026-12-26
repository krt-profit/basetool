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
 * Regression tests for the KRT confirmation dialog (toast.js) on the shared dialog contract
 * (krt-modal.js): which key answers which question, where the focus goes, and what happens to a
 * question whose dialog closes (REQ-UI-013).
 */

import assert from 'node:assert/strict';
import test from 'node:test';
import { BrowserPage } from './browser-page.mjs';
import { flattenModule } from './flatten-module.mjs';

const MARKUP = `
    <main><button type="button" id="opener">Löschen</button></main>
    <dialog class="krt-modal-overlay is-hidden" id="host">
        <div class="krt-modal"><button type="button" id="inside">Entfernen</button></div>
    </dialog>
    <dialog class="krt-modal-overlay is-hidden" id="other">
        <div class="krt-modal">
            <input type="text" id="field">
            <button type="button" class="krt-modal-close" data-modal-dismiss>X</button>
        </div>
    </dialog>`;

/**
 * Opens a page with a button and two dialogs, where a press on `#opener` or `#inside` asks.
 *
 * @returns {object} the page, its parts and the answers so far, each with the control that asked
 */
function openPage() {
    const page = new BrowserPage({
        url: 'http://localhost/',
        markup: MARKUP,
        fetch: () => Promise.reject(new TypeError('offline')),
        globals: { krtToastI18n: { confirmTitle: 'Bestätigen', confirm: 'Ja', cancel: 'Nein' } },
    });
    page.run(
        `${flattenModule(['kernel/krt-modal.js', 'kernel/toast.js'])}
        window.ask = showKrtConfirm;
        window.tell = showFrontendSuccessToast;`,
    );
    const { document, window } = page;
    const answers = [];
    const ask = async (name) => answers.push([name, await window.ask()]);
    const byId = (id) => document.getElementById(id);
    for (const id of ['opener', 'inside']) byId(id).addEventListener('click', () => ask(id));
    return {
        page,
        answers,
        ask,
        byId,
        modal: window.krtModal,
        tell: window.tell,
        questions: () => document.querySelectorAll('.krt-confirm-overlay'),
        top: (part) => document.querySelectorAll(`.krt-confirm-${part}`).at(-1),
        has: (element) => page.active === element,
    };
}

/** Opens a page and asks from its button with the enter key. */
async function openQuestion() {
    const it = openPage();
    await it.page.tabTo(it.byId('opener'));
    await it.page.enter();
    return it;
}

for (const [how, isYes, answer] of [
    ['a click on the confirm button', true, ({ page, top }) => page.click(top('ok'))],
    ['a click on the cancel button', false, ({ page, top }) => page.click(top('cancel'))],
    ['a click beside it', false, ({ page, top }) => page.click(top('overlay'))],
    ['Enter', true, ({ page }) => page.enter()],
    ['Escape', false, ({ page }) => page.escape()],
]) {
    test(`${how} answers a question with ${isYes} and gives the focus back`, async () => {
        const it = await openQuestion();
        assert.ok(it.has(it.top('ok')), 'the confirm button has the focus at once');
        await answer(it);
        assert.deepEqual(it.answers, [['opener', isYes]]);
        assert.equal(it.questions().length, 0);
        assert.ok(it.has(it.byId('opener')));
    });
}

test('Enter on the cancel button cancels', async () => {
    const it = await openQuestion();
    await it.page.tab();
    assert.ok(it.has(it.top('cancel')));
    await it.page.enter();
    assert.deepEqual(it.answers, [['opener', false]]);
    assert.equal(it.questions().length, 0);
});

test('Enter answers nothing while no button has the focus', async () => {
    const it = await openQuestion();
    await it.page.click(it.top('message'));
    assert.ok(!it.has(it.top('ok')) && !it.has(it.top('cancel')));
    await it.page.enter();
    assert.deepEqual(it.answers, []);
    assert.equal(it.questions().length, 1);
});

test('the tab key stays on the buttons of the question', async () => {
    const it = await openQuestion();
    for (const isBack of [false, true]) {
        for (const part of ['cancel', 'ok']) {
            await it.page.tab(isBack);
            assert.ok(it.has(it.top(part)));
        }
    }
});

test('the Enter that opened a question does not confirm it while it is held', async () => {
    const it = await openQuestion();
    await it.page.enter(true);
    await it.page.enter(true);
    assert.deepEqual(it.answers, []);
    await it.page.enter();
    assert.deepEqual(it.answers, [['opener', true]]);
});

test('the Enter that answered a question does not ask again while it is held', async () => {
    const it = await openQuestion();
    await it.page.enter();
    await it.page.enter(true);
    await it.page.enter(true);
    assert.equal(it.questions().length, 0);
    await it.page.enter();
    assert.equal(it.questions().length, 1);
});

for (const [key, isYes] of [
    ['enter', true],
    ['escape', false],
]) {
    test(`the ${key} key answers only the upper one of two questions`, async () => {
        const it = await openQuestion();
        const lower = it.top('ok');
        it.ask('second');
        assert.ok(it.has(it.top('ok')) && !it.has(lower));
        await it.page[key]();
        assert.deepEqual(it.answers, [['second', isYes]]);
        assert.ok(it.has(lower));
        await it.page.escape();
        assert.deepEqual(it.answers.at(-1), ['opener', false]);
        assert.ok(it.has(it.byId('opener')));
    });
}

test('a dialog above a question takes the keys', async () => {
    const it = await openQuestion();
    it.modal.open('other');
    assert.ok(it.modal.topmost() === it.byId('other'));
    await it.page.enter();
    await it.page.escape();
    assert.deepEqual(it.answers, []);
    assert.ok(!it.modal.isOpen('other'));
    assert.ok(it.has(it.top('ok')));
});

for (const [how, hide] of [
    ['closes', (it) => it.modal.close('host')],
    ['is hidden by its class', (it) => it.byId('host').classList.remove('is-open')],
]) {
    test(`a question whose dialog ${how} is cancelled`, async () => {
        const it = openPage();
        await it.page.tabTo(it.byId('opener'));
        it.modal.open('host');
        await it.page.click(it.byId('inside'));
        assert.equal(it.questions().length, 1);
        hide(it);
        await it.page.clock.pass(1);
        assert.deepEqual(it.answers, [['inside', false]]);
        assert.equal(it.questions().length, 0);
        assert.equal(it.page.modals.length, 0);
    });
}

test('a question leaves the dialog under it open and usable', async () => {
    const it = openPage();
    await it.page.tabTo(it.byId('opener'));
    it.modal.open('host');
    await it.page.click(it.byId('inside'));
    await it.page.escape();
    assert.ok(it.modal.isOpen('host'));
    assert.ok(it.has(it.byId('inside')));
    it.modal.close('host');
    assert.ok(it.has(it.byId('opener')));
    assert.deepEqual(it.answers, [['inside', false]]);
});

test('a toast shown over a question moves into the dialog under it', async () => {
    const it = openPage();
    it.modal.open('host');
    await it.page.click(it.byId('inside'));
    it.tell('Gespeichert');
    const toast = it.page.document.querySelector('.notification-toast');
    assert.ok(toast.closest('.krt-confirm-overlay'));
    await it.page.escape();
    assert.ok(toast.closest('dialog') === it.byId('host'));
});
