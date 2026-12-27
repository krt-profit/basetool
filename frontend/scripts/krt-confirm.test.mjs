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
 * (krt-modal.js): which key answers which question, where the focus goes, what a screen reader is
 * told, and what happens to a question whose dialog closes (REQ-UI-013).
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

/** The page has no error beacon, so a text it lacks shows as its key. */
const STUBS = {
    '/js/kernel/krt-i18n.js': 'function krtI18nText(value, key) { return value || key; }',
};

/**
 * Opens a page with a button and two dialogs, where a press on `#opener` or `#inside` asks.
 *
 * @param {{ entry?: string[], fetch?: (url: string) => Response }} [options] further modules of the
 *     page and what the server answers; it cannot be reached by default
 * @returns {object} the page, its parts and the answers so far, each with the control that asked
 */
function openPage({ entry = [], fetch = () => Promise.reject(new TypeError('offline')) } = {}) {
    const page = new BrowserPage({
        url: 'http://localhost/',
        markup: MARKUP,
        fetch,
        globals: { krtToastI18n: { confirmTitle: 'Bestätigen', confirm: 'Ja', cancel: 'Nein' } },
    });
    page.run(
        `${flattenModule(['kernel/krt-modal.js', 'kernel/toast.js', ...entry], STUBS)}
        window.ask = showKrtConfirm;
        window.maintenance = krtMaintenance;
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
        maintenance: window.maintenance,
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
    ['Enter', false, ({ page }) => page.enter()],
    ['Escape', false, ({ page }) => page.escape()],
]) {
    test(`${how} answers a question with ${isYes} and gives the focus back`, async () => {
        const it = await openQuestion();
        assert.ok(it.has(it.top('cancel')), 'the cancel button has the focus at once');
        await answer(it);
        assert.deepEqual(it.answers, [['opener', isYes]]);
        assert.equal(it.questions().length, 0);
        assert.ok(it.has(it.byId('opener')));
    });
}

test('Tab goes to the confirm button, and Enter there confirms', async () => {
    const it = await openQuestion();
    await it.page.tab();
    assert.ok(it.has(it.top('ok')));
    await it.page.enter();
    assert.deepEqual(it.answers, [['opener', true]]);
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
        for (const part of ['ok', 'cancel']) {
            await it.page.tab(isBack);
            assert.ok(it.has(it.top(part)));
        }
    }
});

test('the Enter that opened a question does not answer it while it is held', async () => {
    const it = await openQuestion();
    await it.page.enter(true);
    await it.page.enter(true);
    assert.deepEqual(it.answers, []);
    await it.page.enter();
    assert.deepEqual(it.answers, [['opener', false]]);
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

for (const key of ['enter', 'escape']) {
    test(`the ${key} key answers only the upper one of two questions`, async () => {
        const it = await openQuestion();
        const lower = it.top('cancel');
        it.ask('second');
        assert.ok(it.has(it.top('cancel')) && !it.has(lower));
        await it.page[key]();
        assert.deepEqual(it.answers, [['second', false]]);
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
    assert.ok(it.has(it.top('cancel')));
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

for (const where of ['on its button', 'on nothing']) {
    test(`Escape on a question stays with it while the focus is ${where}`, async () => {
        const it = openPage();
        const { document } = it.page;
        document.addEventListener('keydown', ({ key }) => {
            if (key === 'Escape') it.modal.close('host');
        });
        it.modal.open('host');
        await it.page.click(it.byId('inside'));
        if (where === 'on nothing') await it.page.click(it.top('message'));
        await it.page.escape();
        assert.deepEqual(it.answers, [['inside', false]]);
        assert.ok(it.modal.isOpen('host'), 'the dialog under the question stays');
        await it.page.escape(true);
        assert.ok(it.modal.isOpen('host'), 'the same press of the key is still held');
        await it.page.escape();
        assert.ok(!it.modal.isOpen('host'), 'the next press is for the dialog');
    });
}

for (const [where, isAsked] of [
    ['a dialog without a question', false],
    ['a dialog above a question', true],
]) {
    test(`Escape on ${where} reaches the page's own listeners`, async () => {
        const it = await (isAsked ? openQuestion() : openPage());
        const heard = [];
        it.page.document.addEventListener('keydown', ({ key }) => heard.push(key));
        it.modal.open('other');
        await it.page.escape();
        assert.deepEqual(heard, ['Escape']);
        assert.ok(!it.modal.isOpen('other'));
        assert.equal(it.questions().length, isAsked ? 1 : 0);
    });
}

test('a screen reader is told the title and the text of a question', async () => {
    const it = openPage();
    const { document, window } = it.page;
    const textOf = (question, name) =>
        document.getElementById(question.getAttribute(name))?.textContent;
    window.ask('Löschen?', 'Das lässt sich nicht zurücknehmen.');
    window.ask('Verwerfen?', '');
    const [first, second] = it.questions();
    assert.equal(first.getAttribute('role'), 'alertdialog');
    assert.equal(textOf(first, 'aria-labelledby'), 'Löschen?');
    assert.equal(textOf(first, 'aria-describedby'), 'Das lässt sich nicht zurücknehmen.');
    assert.equal(textOf(second, 'aria-labelledby'), 'Verwerfen?');
    assert.ok(!second.hasAttribute('aria-describedby'));
});

test('a dialog on top takes the messages with it and hands them back', async () => {
    const it = openPage();
    it.tell('Gespeichert');
    it.maintenance.enter();
    const { document } = it.page;
    const messages = ['.notification-toast', '.krt-maintenance-banner'].map((selector) =>
        document.querySelector(selector),
    );
    const areIn = (place) => messages.every((message) => message.parentNode === place);
    assert.ok(areIn(document.body));
    it.modal.open('host');
    assert.ok(areIn(it.byId('host')));
    await it.page.click(it.byId('inside'));
    assert.ok(areIn(it.top('overlay')));
    await it.page.escape();
    assert.ok(areIn(it.byId('host')));
    it.modal.close('host');
    assert.ok(areIn(document.body));
});

test('a dialog hidden by its class hands its messages back', async () => {
    const it = openPage();
    it.modal.open('host');
    it.tell('Gespeichert');
    const toast = it.page.document.querySelector('.notification-toast');
    assert.ok(toast.parentNode === it.byId('host'));
    it.byId('host').classList.remove('is-open');
    await it.page.clock.pass(1);
    assert.ok(toast.parentNode === it.page.document.body);
});

test('a question the browser closes itself keeps its messages and gives the focus back', async () => {
    const it = await openQuestion();
    it.tell('Gespeichert');
    it.top('overlay').close();
    await it.page.clock.pass(1);
    const { document } = it.page;
    assert.ok(document.querySelector('.notification-toast')?.parentNode === document.body);
    assert.deepEqual(it.answers, [['opener', false]]);
    assert.ok(it.has(it.byId('opener')));
});

test('the focus goes to the control that replaced the opener meanwhile', async () => {
    const it = await openQuestion();
    it.byId('opener').replaceWith(it.byId('opener').cloneNode(true));
    await it.page.escape();
    assert.ok(it.has(it.byId('opener')));
});

test('the page hears of an opener that cannot take the focus back', async () => {
    const it = await openQuestion();
    const lost = [];
    it.page.document.addEventListener('krt:focus-lost', ({ detail }) => lost.push(detail.control));
    it.byId('opener').disabled = true;
    await it.page.escape();
    assert.equal(lost.length, 1);
    assert.ok(lost[0] === it.byId('opener'));
});

/** A page that saves, and a server that refuses every save as stale. */
const STALE = {
    entry: ['kernel/krt-fetch.js'],
    fetch: () =>
        new Response(JSON.stringify({ code: 'OPTIMISTIC_LOCK', detail: 'veraltet' }), {
            status: 409,
            headers: { 'Content-Type': 'application/problem+json' },
        }),
};

/** Saves with a press on a button, answers the question of the stale save and returns the button. */
async function refuseStale(write) {
    const it = openPage(STALE);
    it.modal.open('host');
    const save = it.byId('inside').cloneNode(true);
    save.id = 'save';
    save.addEventListener('click', () => write(it.page.window.krtFetch, save));
    it.byId('inside').replaceWith(save);
    await it.page.tabTo(save);
    await it.page.enter();
    await it.page.clock.pass(100);
    assert.equal(it.questions().length, 1);
    await it.page.escape();
    await it.page.clock.pass(1);
    return { it, save };
}

test('the button of a save refused as stale gets the focus back after the question', async () => {
    const { it, save } = await refuseStale((krtFetch, submitter) =>
        krtFetch.write({ method: 'POST', url: '/save', submitter }),
    );
    assert.ok(it.has(save));
    assert.ok(!save.disabled);
});

test('a button its page disables for the save gets the focus back too', async () => {
    const { it, save } = await refuseStale(async (krtFetch, button) => {
        button.disabled = true;
        await krtFetch.write({ method: 'POST', url: '/save' });
        button.disabled = false;
    });
    assert.ok(it.has(save));
    assert.ok(!save.disabled);
});

for (const [how, disabledForSave] of [
    ['', null],
    [', also when the save disables it again', 'opener'],
    [', also when the page disables another one for the save', 'inside'],
]) {
    test(`a stale save leaves a control alone that was disabled before it${how}`, async () => {
        const it = openPage(STALE);
        const old = it.byId('opener');
        await it.page.tabTo(old);
        old.disabled = true;
        await new Promise((resolve) => setImmediate(resolve));
        assert.ok(it.has(old), 'it has the focus until the browser renders the page');
        if (disabledForSave) it.byId(disabledForSave).disabled = true;
        it.page.window.krtFetch.write({ method: 'POST', url: '/save' });
        await it.page.clock.pass(100);
        assert.equal(it.questions().length, 1);
        assert.ok(old.disabled);
    });
}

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
