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
 * Regression tests for a member who types, presses and opens dialogs on the loadout page while
 * answers are under way, late or lost (REQ-LOADOUT-032). The page's scripts are the real ones; the
 * browser and the server are modelled.
 */

import assert from 'node:assert/strict';
import test from 'node:test';
import { focused, named, openLoadoutPage } from './loadout-page.mjs';

/** The longest time until an unreachable tool is asked whether it answers again. */
const PROBE_MS = 8000;

/** Answers slowly to what matches and at once to the rest. */
const slow = (method, end, delay = 1000) => {
    return (request) => ({
        delay: request.method === method && request.url.split('?')[0].endsWith(end) ? delay : 20,
    });
};

/** Checks what holds on the page at any time. */
function sound({ page, dialogs }) {
    assert.deepEqual(page.failures, []);
    assert.ok(dialogs().length <= 1, 'two dialogs lie over each other');
}

for (const reportsRemoval of [true, false]) {
    const browser = reportsRemoval ? 'Chromium' : 'Firefox';
    for (const delay of [60, 120, 180, 240, 300, 400]) {
        test(`a quality typed while the last answer arrives after ${delay} ms stays (${browser})`, async () => {
            const it = openLoadoutPage({ reportsRemoval, net: () => ({ delay }) });
            await it.type(it.quality('nose'), '700', 120);
            await it.type(it.quality('wing'), '850', 120);
            assert.equal(it.quality('wing').value, '850');
            await it.page.tabTo(it.tab('l2'));
            await it.idle();
            await it.page.click(it.save());
            await it.idle();
            assert.equal(it.server.quality('l1', 'nose'), 700);
            assert.equal(it.server.quality('l1', 'wing'), 850);
            assert.deepEqual(it.errors(), []);
        });
    }
}

test('an answer leaves the caret in the middle of a note', async () => {
    const it = openLoadoutPage({ net: slow('POST', '/draft') });
    await it.type(it.quality('nose'), '700');
    await it.type(it.note('wing'), 'ab');
    it.page.active.setSelectionRange(1, 1);
    await it.idle();
    await it.page.key('x');
    assert.equal(it.note('wing').value, 'axb');
});

test('an answer waits until the input method has composed the text', async () => {
    const it = openLoadoutPage({ net: slow('POST', '/draft', 300) });
    await it.type(it.quality('nose'), '700');
    await it.page.click(it.note('wing'));
    await it.page.compose('k');
    await it.page.clock.pass(1000);
    await it.page.compose('か');
    sound(it);
    assert.equal(it.state().entries[0].quality, null);
    await it.page.confirm();
    await it.page.key('!');
    await it.idle();
    sound(it);
    assert.equal(it.note('wing').value, 'か!');
    assert.equal(it.state().entries[0].quality, 700);
});

test('leaving asks while a save waits for an edit', async () => {
    const it = openLoadoutPage({ net: slow('POST', '/draft') });
    await it.type(it.quality('nose'), '700');
    await it.page.click(it.quality('wing'));
    await it.idle();
    await it.type(it.quality('wing'), '800');
    await it.page.click(it.save());
    assert.equal(it.asksToLeave(), true);
    await it.page.click(it.find('#elsewhere'));
    assert.equal(it.page.left, null);
    assert.equal(it.dialogs()[0]?.id, 'unsaved-changes-modal');
});

test('a member who chose to leave goes without a second question', async () => {
    const it = openLoadoutPage({ net: slow('PUT', '/equipment') });
    await it.type(it.quality('nose'), '700');
    await it.page.tabTo(it.tab('l2'));
    await it.idle();
    await it.page.click(it.save());
    await it.page.click(it.find('#elsewhere'));
    await it.page.click(it.find('#unsaved-leave-btn'));
    assert.equal(it.page.left, 'http://localhost/dashboard');
    assert.equal(it.page.asked, 0);
});

test('leaving asks again when the page stayed after the choice to leave', async () => {
    const it = openLoadoutPage();
    await it.type(it.quality('nose'), '700');
    await it.page.tabTo(it.tab('l2'));
    await it.idle();
    for (const leaves of [true, false]) {
        const { navigate } = it.page;
        if (!leaves) it.page.navigate = () => {};
        await it.page.click(it.find('#elsewhere'));
        await it.page.click(it.find('#unsaved-leave-btn'));
        it.page.navigate = navigate;
        await it.page.click(it.find('#unsaved-stay-btn'));
        assert.equal(it.asksToLeave(), true);
    }
});

test('leaving asks while a save is under way and after it got lost', async () => {
    const it = openLoadoutPage({
        net: ({ method }) => ({ delay: method === 'PUT' ? 1000 : 20, lost: method === 'PUT' }),
    });
    await it.type(it.quality('nose'), '700');
    await it.page.tabTo(it.tab('l2'));
    await it.idle();
    await it.page.click(it.save());
    assert.equal(it.asksToLeave(), true);
    await it.idle();
    assert.equal(it.asksToLeave(), true);
    assert.equal(it.state().entries[0].quality, 700);
});

test('leaving asks while a dialog saves beside an unsaved edit', async () => {
    const it = openLoadoutPage({ net: slow('PUT', '/label') });
    await it.type(it.quality('nose'), '700');
    await it.page.tabTo(it.tab('l2'));
    await it.idle();
    await it.menu('label');
    await it.type(it.find('#loadout-name'), 'x');
    await it.page.click(it.submit('loadout-label-form'));
    assert.equal(it.asksToLeave(), true);
    await it.idle();
    assert.equal(it.asksToLeave(), true);
    assert.equal(it.shown(), 'l1');
});

test('a move goes to the loadout its dialog was opened for', async () => {
    const it = openLoadoutPage({ net: slow('POST', '/copies') });
    await it.menu('copy');
    await it.type(it.find('#loadout-name'), 'Kopie');
    await it.page.click(it.submit('loadout-label-form'));
    await it.page.escape();
    await it.page.click(it.moveOpen('nose'));
    await it.page.choose(it.find('#loadout-move-target'), 'wing');
    await it.idle();
    sound(it);
    assert.equal(it.dialogs()[0]?.id, 'loadout-move-modal');
    await it.page.click(it.submit('loadout-move-form'));
    await it.idle();
    assert.deepEqual(
        it.requests.filter(({ url }) => url.endsWith('/moves')).map(({ url }) => url),
        ['/l1/moves'],
    );
});

test('a part goes to the loadout its dialog was opened for', async () => {
    const it = openLoadoutPage({ net: slow('POST', '/copies') });
    await it.menu('copy');
    await it.type(it.find('#loadout-name'), 'Kopie');
    await it.page.click(it.submit('loadout-label-form'));
    await it.page.escape();
    await it.page.click(it.partOpen('nose'));
    await it.idle();
    await it.page.click(it.find('[data-trigger="loadout-part-pick"][data-item-id="part-b"]'));
    await it.idle();
    assert.equal(it.shown(), 'l1');
    assert.equal(it.state().entries[0].itemId, 'part-b');
});

test('a late answer to a deletion keeps the work in another loadout', async () => {
    const it = openLoadoutPage({ loadout: 'l2', net: slow('DELETE', '/l2') });
    await it.menu('delete');
    await it.page.click(it.submit('loadout-delete-form'));
    await it.page.escape();
    await it.page.click(it.tab('l1'));
    await it.page.clock.pass(500);
    if (it.shown() !== 'l1') await it.idle();
    await it.type(it.quality('nose'), '700');
    await it.type(it.note('wing'), 'Notiz');
    await it.idle();
    sound(it);
    assert.equal(it.shown(), 'l1');
    assert.equal(it.quality('nose').value, '700');
    assert.equal(it.note('wing').value, 'Notiz');
    assert.equal(it.server.loadouts.has('l2'), false);
});

test('a late answer leaves a dialog that was opened again', async () => {
    const it = openLoadoutPage({ net: slow('POST', '/copies') });
    await it.menu('copy');
    await it.type(it.find('#loadout-name'), 'Kopie');
    await it.page.click(it.submit('loadout-label-form'));
    await it.page.escape();
    await it.menu('label');
    await it.type(it.find('#loadout-name'), 'neu');
    await it.idle();
    assert.equal(it.dialogs()[0]?.id, 'loadout-label-modal');
    assert.ok(it.find('#loadout-name').value.includes('neu'));
    await it.page.click(it.submit('loadout-label-form'));
    await it.idle();
    assert.ok(it.server.loadouts.get('l1').name.includes('neu'));
    assert.equal(it.dialogs().length, 0);
});

test('a second report outlives the answer to the first', async () => {
    const it = openLoadoutPage({ net: slow('POST', '/value-reports') });
    const report = async (shown) => {
        await it.page.click(it.action('value-report-open'));
        await it.type(it.find('#loadout-value-report-shown'), shown);
    };
    await report('11');
    await it.page.click(it.submit('loadout-value-report-form'));
    await it.page.escape();
    await report('22');
    await it.idle();
    assert.equal(it.find('#loadout-value-report-shown').value, '22');
    assert.equal(it.dialogs().length, 1);
    await it.page.click(it.submit('loadout-value-report-form'));
    await it.idle();
    assert.deepEqual(
        it.server.reports.map(({ shown }) => shown),
        [11, 22],
    );
});

test('a late answer to a move leaves the next move open', async () => {
    const it = openLoadoutPage({ net: slow('POST', '/moves') });
    await it.page.click(it.moveOpen('nose'));
    await it.page.choose(it.find('#loadout-move-target'), 'wing');
    await it.page.click(it.submit('loadout-move-form'));
    await it.page.escape();
    await it.page.click(it.moveOpen('wing'));
    await it.idle();
    assert.equal(it.dialogs()[0]?.id, 'loadout-move-modal');
    await it.page.choose(it.find('#loadout-move-target'), 'nose');
    await it.page.click(it.submit('loadout-move-form'));
    await it.idle();
    assert.equal(it.dialogs().length, 0);
    assert.deepEqual(it.errors(), []);
});

test('a press on Save counts when an answer arrives before the pointer lifts', async () => {
    const it = openLoadoutPage({ net: slow('POST', '/draft', 600) });
    await it.type(it.quality('nose'), '700');
    await it.page.tabTo(it.tab('l2'));
    await it.idle();
    await it.type(it.quality('wing'), '800');
    await it.page.tabTo(it.tab('l2'));
    await it.page.press(it.save());
    await it.page.clock.pass(800);
    await it.page.release();
    await it.idle();
    assert.equal(it.server.quality('l1', 'nose'), 700);
    assert.equal(it.server.quality('l1', 'wing'), 800);
});

test('a tab that waits for an answer gives way to a dialog', async () => {
    const it = openLoadoutPage({ net: slow('POST', '/draft') });
    await it.type(it.quality('nose'), '700');
    await it.page.click(it.tab('l2'));
    await it.page.click(it.action('value-report-open'));
    await it.idle();
    sound(it);
    assert.equal(it.dialogs()[0]?.id, 'loadout-value-report-modal');
    assert.equal(it.shown(), 'l1');
});

test('the answer to the active mark leaves the focus in the field', async () => {
    const it = openLoadoutPage({ loadout: 'l2', net: () => ({ delay: 100 }) });
    await it.page.click(it.action('activate'));
    await it.type(it.quality('nose'), '750', 120);
    await it.page.tabTo(it.tab('l1'));
    await it.idle();
    assert.equal(it.state().entries[0].quality, 750);
    assert.equal(it.server.active.loadoutId, 'l2');
});

test('a second press on the active mark finds it done', async () => {
    const it = openLoadoutPage({ loadout: 'l2', net: slow('GET', '', 300) });
    await it.type(it.note('nose'), 'Notiz');
    await it.page.click(it.action('activate'));
    await it.page.clock.pass(100);
    await it.page.click(it.action('activate'));
    await it.idle();
    assert.equal(it.writes('PUT', '/active').length, 1);
    assert.deepEqual(it.errors(), []);
});

test('two loadouts marked active in a row end at the last one', async () => {
    const it = openLoadoutPage({
        loadout: 'l2',
        net: slow('PUT', '/active', 300),
        stored: (server) => (server.active = { loadoutId: '', version: 4 }),
    });
    await it.page.click(it.action('activate'));
    await it.page.click(it.tab('l1'));
    await it.page.clock.pass(100);
    await it.page.click(it.action('activate'));
    await it.idle();
    assert.equal(it.server.active.loadoutId, 'l1');
    assert.deepEqual(it.errors(), []);
});

test('a second press on the note finds it saved', async () => {
    const it = openLoadoutPage({ net: slow('POST', '/draft', 300) });
    await it.type(it.note('nose'), 'Notiz');
    await it.page.click(it.noteSave('nose'));
    await it.page.clock.pass(100);
    await it.page.click(it.noteSave('nose'));
    await it.idle();
    assert.equal(it.server.note('l1', 'nose'), 'Notiz');
    assert.equal(it.find('#loadout-slot-nose [data-note-stored]').hidden, true);
    assert.deepEqual(
        it.requests.filter(({ status }) => status >= 400),
        [],
    );
});

test('text added to a note while it saves is saved by the next press', async () => {
    const it = openLoadoutPage({ net: slow('POST', '/notes', 300) });
    await it.type(it.note('nose'), 'eins');
    await it.page.click(it.noteSave('nose'));
    await it.type(it.note('nose'), '');
    it.page.active.setSelectionRange(4, 4);
    for (const char of ' zwei') await it.page.key(char);
    await it.page.click(it.noteSave('nose'));
    await it.idle();
    assert.equal(it.server.note('l1', 'nose'), 'eins zwei');
    assert.deepEqual(
        it.requests.filter(({ status }) => status >= 400),
        [],
    );
    assert.equal(it.asksToLeave(), false);
});

test('two presses on Save store one version', async () => {
    const it = openLoadoutPage({ net: slow('POST', '/draft', 300) });
    await it.type(it.quality('nose'), '700');
    await it.page.tabTo(it.tab('l2'));
    await it.idle();
    await it.type(it.quality('wing'), '800');
    await it.page.click(it.save());
    await it.page.clock.pass(305);
    await it.page.click(it.save());
    await it.idle();
    assert.equal(it.writes('PUT', '/equipment').length, 1);
    assert.equal(it.said.filter(({ text }) => text === 'saved').length, 1);
});

for (const [name, select, choice] of [
    ['paint', '#loadout-paint-select', 'red'],
    ['origin', '#loadout-acquisition-nose', 'LOOTED'],
]) {
    test(`a choice of the ${name} that got lost goes back`, async () => {
        const it = openLoadoutPage({
            net: ({ url }) => ({ delay: 20, lost: url.endsWith('/draft') }),
        });
        const before = it.find(select).value;
        await it.page.choose(it.find(select), choice);
        await it.idle();
        assert.equal(it.find(select).value, before);
        assert.equal(it.asksToLeave(), false);
    });
}

for (const [name, select, choice] of [
    ['paint', '#loadout-paint-select', 'red'],
    ['comparison', '#loadout-basis', 'own-1'],
    ['origin', '#loadout-acquisition-nose', 'LOOTED'],
]) {
    for (const isPhone of [false, true]) {
        test(`a choice of the ${name} keeps the focus${isPhone ? ' on a phone' : ''}`, async () => {
            const it = openLoadoutPage({ isPhone });
            await it.page.click(it.action('values-toggle'));
            await it.page.choose(it.find(select), choice);
            await it.idle();
            assert.equal(it.find(select).value, choice);
            assert.ok(
                it.page.active === it.find(select),
                `the focus is on ${named(it.page.active)}`,
            );
        });
    }
}

for (const action of ['values-toggle', 'value-report-open']) {
    for (const isPhone of [false, true]) {
        test(`an answer keeps the focus on ${action}${isPhone ? ' on a phone' : ''}`, async () => {
            const it = openLoadoutPage({ isPhone, net: slow('POST', '/draft') });
            await it.page.click(it.action('values-toggle'));
            await it.type(it.quality('nose'), '700');
            const pressed = it.action(action);
            await it.page.tabTo(pressed);
            await it.idle();
            assert.equal(pressed.isConnected, false);
            assert.ok(
                it.page.active === it.action(action),
                `the focus is on ${named(it.page.active)}`,
            );
        });
    }
}

test('a save whose answer got lost is not reported as a change made elsewhere', async () => {
    let lost = true;
    const it = openLoadoutPage({
        net: ({ method }) => ({ delay: 20, lost: method === 'PUT' && lost && 'answer' }),
    });
    await it.type(it.quality('nose'), '700');
    await it.page.tabTo(it.tab('l2'));
    await it.idle();
    await it.page.click(it.save());
    await it.idle();
    lost = false;
    await it.page.click(it.save());
    await it.idle();
    assert.equal(it.find('#loadout-conflict').textContent, '');
    assert.equal(it.asksToLeave(), false);
    assert.equal(it.server.quality('l1', 'nose'), 700);
    assert.equal(it.said.at(-1).text, 'saved');
});

test('a save that another page overtook is still told', async () => {
    const it = openLoadoutPage();
    await it.type(it.quality('nose'), '700');
    await it.page.tabTo(it.tab('l2'));
    await it.idle();
    it.server.change('l1', ({ entries }) => (entries[1].quality = 5));
    await it.page.click(it.save());
    await it.idle();
    assert.notEqual(it.find('#loadout-conflict').textContent, '');
    await it.page.click(it.action('draft-rebase'));
    await it.idle();
    await it.page.click(it.save());
    await it.idle();
    assert.equal(it.server.quality('l1', 'nose'), 700);
    assert.equal(it.server.quality('l1', 'wing'), 5);
});

test('typed text whose field is gone is told', async () => {
    const it = openLoadoutPage();
    await it.type(it.quality('nose'), '70');
    it.server.change('l1', ({ entries }) => (entries[0].itemId = null));
    it.page.window.peerChanged(['loadouts']);
    await it.idle();
    assert.equal(it.quality('nose'), null);
    assert.deepEqual(it.errors(), ['input-dropped 70']);
    assert.equal(it.asksToLeave(), false);
});

test('typed text whose loadout another page deleted is told', async () => {
    const it = openLoadoutPage();
    await it.type(it.note('nose'), 'Notiz');
    await it.type(it.quality('wing'), '70');
    it.server.loadouts.delete('l1');
    it.page.window.peerChanged(['loadouts']);
    await it.idle();
    assert.equal(it.shown(), '');
    ['input-dropped Notiz', 'input-dropped 70'].forEach((text) =>
        assert.ok(it.errors().includes(text), `the messages are ${it.errors()}`),
    );
    assert.equal(it.asksToLeave(), false);
});

test('an own deletion tells only what was typed after its confirmation', async () => {
    const it = openLoadoutPage({ net: slow('DELETE', '/l1') });
    await it.type(it.note('nose'), 'davor');
    await it.menu('delete');
    await it.page.click(it.submit('loadout-delete-form'));
    await it.page.escape();
    await it.type(it.note('wing'), 'danach');
    await it.idle();
    assert.equal(it.shown(), '');
    assert.deepEqual(it.errors(), ['input-dropped danach']);
});

test('an own deletion tells of an edit made after its confirmation', async () => {
    const it = openLoadoutPage({ net: slow('DELETE', '/l1') });
    await it.menu('delete');
    await it.page.click(it.submit('loadout-delete-form'));
    await it.page.escape();
    await it.page.click(it.empty('nose'));
    await it.idle();
    assert.equal(it.shown(), '');
    assert.deepEqual(it.errors(), ['change-lost']);
});

test('an own deletion names a quality typed after its confirmation once', async () => {
    const it = openLoadoutPage({ net: slow('DELETE', '/l1', 400) });
    await it.menu('delete');
    await it.page.click(it.submit('loadout-delete-form'));
    await it.page.escape();
    await it.type(it.quality('nose'), '987', 60);
    await it.idle();
    assert.equal(it.shown(), '');
    assert.deepEqual(it.errors(), ['input-dropped 987']);
});

test('the default loadout comes later when it got lost after an own deletion', async () => {
    const it = openLoadoutPage({
        net: ({ method, at }) => ({ delay: 20, lost: method === 'GET' && at < PROBE_MS }),
    });
    await it.menu('delete');
    await it.page.click(it.submit('loadout-delete-form'));
    await it.idle();
    assert.equal(it.shown(), 'l1');
    await it.page.clock.pass(2 * PROBE_MS);
    assert.equal(it.shown(), '');
    assert.equal(it.asksToLeave(), false);
});

test('the default loadout that got lost again comes the next time the tool answers', async () => {
    let answersAgain = 0;
    const it = openLoadoutPage({
        net: ({ method }) => ({ delay: 20, lost: method === 'GET' && answersAgain < 2 }),
    });
    it.page.document.addEventListener('krt:reachable', () => (answersAgain += 1));
    await it.menu('delete');
    await it.page.click(it.submit('loadout-delete-form'));
    await it.page.clock.pass(PROBE_MS);
    assert.equal(answersAgain, 1);
    assert.equal(it.shown(), 'l1');
    await it.page.clock.pass(PROBE_MS);
    assert.equal(answersAgain, 2);
    assert.equal(it.shown(), '');
    assert.equal(it.asksToLeave(), false);
});

test('a default loadout the server fails to load is told, and the deleted one stays', async () => {
    const it = openLoadoutPage({
        net: ({ method }) => ({ delay: 20, fails: method === 'GET' }),
    });
    await it.menu('delete');
    await it.page.click(it.submit('loadout-delete-form'));
    await it.page.clock.pass(2 * PROBE_MS);
    assert.equal(it.shown(), 'l1');
    assert.deepEqual(it.errors(), ['load-error']);
});

test('an own deletion says nothing of an edit made before its confirmation', async () => {
    const it = openLoadoutPage({
        net: ({ method }) => ({ delay: { POST: 600, DELETE: 1400 }[method] || 20 }),
    });
    await it.page.click(it.empty('nose'));
    await it.menu('delete');
    await it.page.click(it.submit('loadout-delete-form'));
    await it.idle();
    assert.equal(it.shown(), '');
    assert.deepEqual(it.errors(), []);
});

test('discarded changes are not told', async () => {
    const it = openLoadoutPage({ net: slow('GET', '', 300) });
    await it.page.click(it.empty('wing'));
    await it.idle();
    await it.type(it.quality('nose'), '70');
    await it.page.click(it.action('draft-drop'));
    await it.idle();
    assert.equal(it.quality('nose').value, '');
    assert.deepEqual(it.errors(), []);
    assert.equal(it.asksToLeave(), false);
});

test('a deletion whose answer got lost ends with the next press', async () => {
    let lost = 'answer';
    const it = openLoadoutPage({
        net: ({ method }) => ({ delay: 20, lost: method === 'DELETE' && lost }),
    });
    await it.menu('delete');
    await it.page.click(it.submit('loadout-delete-form'));
    await it.idle();
    assert.equal(it.dialogs()[0]?.id, 'loadout-delete-modal');
    lost = false;
    const told = it.errors().length;
    await it.page.click(it.submit('loadout-delete-form'));
    await it.idle();
    assert.equal(it.dialogs().length, 0);
    assert.equal(it.shown(), '');
    assert.equal(it.said.at(-1).text, 'deleted');
    assert.equal(it.errors().length, told);
});

for (const [name, stored] of [
    ['new', null],
    ['changed', 'alt'],
]) {
    test(`a ${name} note whose answer got lost is saved by the next press`, async () => {
        let lost = 'answer';
        const it = openLoadoutPage({
            net: ({ url }) => ({ delay: 20, lost: url.includes('/notes') && lost }),
            stored: (server) => stored && server.setNote('l1', 'nose', stored),
        });
        await it.type(it.note('nose'), ' nu\u0308 ');
        await it.page.click(it.noteSave('nose'));
        await it.idle();
        assert.equal(it.asksToLeave(), true);
        lost = false;
        await it.page.click(it.noteSave('nose'));
        await it.idle();
        assert.equal(it.find('#loadout-slot-nose [data-note-stored]').hidden, true);
        assert.equal(it.note('nose').value, it.server.note('l1', 'nose'));
        assert.equal(it.said.at(-1).text, 'note-saved');
        assert.deepEqual([...it.page.window.broadcasts], ['topic loadouts']);
        assert.equal(it.asksToLeave(), false);
    });
}

test('text typed while a repeated save of a note is answered stays', async () => {
    let lost = 'answer';
    const it = openLoadoutPage({
        net: ({ url }) => ({
            delay: url.includes('/notes') ? 600 : 20,
            lost: url.includes('/notes') && lost,
        }),
    });
    await it.type(it.note('nose'), 'neu');
    await it.page.click(it.noteSave('nose'));
    await it.idle();
    lost = false;
    await it.page.click(it.noteSave('nose'));
    await it.type(it.note('nose'), 'er');
    await it.idle();
    assert.equal(it.note('nose').value, 'neuer');
    assert.equal(it.server.note('l1', 'nose'), 'neu');
    assert.equal(it.find('#loadout-slot-nose [data-note-stored]').hidden, true);
    assert.equal(it.asksToLeave(), true);
});

test('a name whose answer got lost is saved by the next press', async () => {
    let lost = 'answer';
    const it = openLoadoutPage({
        net: ({ method }) => ({ delay: 20, lost: method === 'PUT' && lost }),
    });
    await it.menu('label');
    await it.type(it.find('#loadout-name'), ' zwei ');
    await it.page.click(it.submit('loadout-label-form'));
    await it.idle();
    assert.equal(it.asksToLeave(), true);
    lost = false;
    const told = it.errors().length;
    await it.page.click(it.submit('loadout-label-form'));
    await it.idle();
    assert.equal(it.dialogs().length, 0);
    assert.equal(it.errors().length, told);
    assert.equal(it.said.at(-1).text, 'labelled');
    assert.deepEqual([...it.page.window.broadcasts], ['topic loadouts']);
    assert.equal(it.asksToLeave(), false);
});

test('a name another page gave with its own link does not count as saved', async () => {
    const it = openLoadoutPage();
    const link = 'https://example.test/other';
    await it.menu('label');
    await it.type(it.find('[name="erkulUrl"]'), 'https://example.test/own');
    Object.assign(it.server.loadouts.get('l1'), { link, labelVersion: 2 });
    await it.page.click(it.submit('loadout-label-form'));
    await it.idle();
    assert.equal(it.dialogs()[0]?.id, 'loadout-label-modal');
    assert.equal(it.find('[data-stored-link]').textContent, link);
    assert.equal(it.find('[name="erkulUrl"]').value, 'https://example.test/own');
    assert.ok(!it.said.some(({ text }) => text === 'labelled'));
});

test('leaving asks while a dialog holds a report that got lost', async () => {
    const it = openLoadoutPage({
        net: ({ url }) => ({ delay: 20, lost: url.endsWith('/value-reports') }),
    });
    await it.page.click(it.action('value-report-open'));
    await it.type(it.find('#loadout-value-report-shown'), '11');
    await it.page.click(it.submit('loadout-value-report-form'));
    await it.idle();
    assert.equal(it.asksToLeave(), true);
    await it.page.escape();
    assert.equal(it.asksToLeave(), false);
});

/** Collects what fails in the page during a task without a handler, in place of the test runner. */
async function rejections(task) {
    const failures = [];
    const runners = process.rawListeners('unhandledRejection');
    process.removeAllListeners('unhandledRejection');
    process.on('unhandledRejection', ({ message }) => failures.push(message));
    try {
        await task();
        await new Promise((resolve) => setImmediate(resolve));
    } finally {
        process.removeAllListeners('unhandledRejection');
        runners.forEach((runner) => process.on('unhandledRejection', runner));
    }
    return failures;
}

test('an active mark whose outcome could not be shown can be pressed again', async () => {
    const it = openLoadoutPage({ loadout: 'l2', net: slow('PUT', '/active', 300) });
    const { document } = it.page;
    await it.page.click(it.action('activate'));
    const failures = await rejections(async () => {
        document.getElementById = () => {
            throw new Error('no element');
        };
        await it.page.clock.pass(400);
        delete document.getElementById;
        await it.idle();
    });
    assert.deepEqual(failures, ['no element']);
    await it.page.click(it.action('activate'));
    await it.idle();
    assert.equal(it.writes('PUT', '/active').length, 2);
});

test('an answer keeps the focus on Save', async () => {
    const it = openLoadoutPage({ net: slow('POST', '/draft') });
    await it.page.click(it.empty('nose'));
    await it.idle();
    await it.type(it.quality('wing'), '800');
    await it.page.tabTo(it.save());
    await it.idle();
    assert.equal(it.state().entries[1].quality, 800);
    assert.ok(it.page.active === it.save(), `the focus is on ${named(it.page.active)}`);
});

for (const isPhone of [false, true]) {
    test(`saving a note leaves the focus on its button (${isPhone ? 'phone' : 'wide'})`, async () => {
        const it = openLoadoutPage({ isPhone });
        await it.type(it.note('wing'), 'neu');
        await it.page.click(it.noteSave('wing'));
        await it.idle();
        assert.equal(it.server.note('l1', 'wing'), 'neu');
        focused(it, it.noteSave('wing'));
    });
}

test('a deleted note leaves the focus on the line of its slot', async () => {
    const it = openLoadoutPage({ stored: (server) => server.setNote('l1', 'nose', 'alt') });
    await it.page.click(it.noteDelete('nose'));
    await it.page.click(it.find('.krt-confirm-ok'));
    await it.idle();
    assert.equal(it.server.note('l1', 'nose'), undefined);
    focused(it, it.find('#loadout-slot-nose summary'));
});

test('an answer that closes the open menu leaves the focus on its button', async () => {
    const it = openLoadoutPage({ net: slow('POST', '/draft') });
    await it.type(it.quality('nose'), '700');
    await it.page.tabTo(it.find('#loadout-more-toggle'));
    await it.page.enter();
    focused(it, it.action('label'));
    it.page.window.peerChanged(['loadouts']);
    await it.idle();
    focused(it, it.find('#loadout-more-toggle'));
});

/** Confirms a question from its cancel button, which has the focus at first. */
async function confirmByKeys({ page }) {
    await page.tab();
    await page.enter();
}

for (const [how, act] of [
    ['cancelled', (it) => it.page.click(it.find('.krt-confirm-cancel'))],
    ['cancelled with Escape', (it) => it.page.escape()],
    ['cancelled with Enter', (it) => it.page.enter()],
    ['confirmed', (it) => it.page.click(it.find('.krt-confirm-ok'))],
    ['confirmed with Tab and Enter', confirmByKeys],
]) {
    test(`a question that is ${how} gives the focus back`, async () => {
        const it = openLoadoutPage();
        await it.menu('share');
        focused(it, it.find('.krt-confirm-cancel'));
        await act(it);
        focused(it, it.find('#loadout-more-toggle'), 'at once');
        assert.deepEqual(it.dialogs(), [], 'the key opens nothing again');
        await it.idle();
        focused(it, it.find('#loadout-more-toggle'), 'at rest');
        assert.equal(it.writes('PUT', '/share').length, how.startsWith('confirmed') ? 1 : 0);
    });
}

test('a dialog gives the focus to what replaced its opener meanwhile', async () => {
    const it = openLoadoutPage();
    for (const [open, opener] of [
        [() => it.menu('label'), () => it.find('#loadout-more-toggle')],
        [() => it.page.click(it.partOpen('wing')), () => it.partOpen('wing')],
        [() => it.page.click(it.action('value-report-open')), () => it.action('value-report-open')],
    ]) {
        await open();
        const before = opener();
        it.page.window.peerChanged(['loadouts']);
        await it.idle();
        assert.ok(before !== opener(), 'the opener was rendered anew');
        await it.page.escape();
        assert.deepEqual(it.dialogs(), []);
        focused(it, opener());
    }
});

test('a dialog whose opener is gone gives the focus to the name of the loadout', async () => {
    const it = openLoadoutPage({ stored: (server) => server.setNote('l1', 'gone', 'alt') });
    await it.page.click(it.action('note-move'));
    it.server.loadouts.get('l1').notes.clear();
    it.page.window.peerChanged(['loadouts']);
    await it.idle();
    await it.page.escape();
    focused(it, it.find('#loadout-shown'));
});

test('a refused name leaves the focus on the button of its dialog', async () => {
    const it = openLoadoutPage();
    await it.menu('label');
    await it.type(it.find('#loadout-name'), 'Neu');
    Object.assign(it.server.loadouts.get('l1'), { name: 'Fremd', labelVersion: 2 });
    await it.page.click(it.submit('loadout-label-form'));
    await it.page.clock.pass(10);
    assert.ok(!it.page.active, 'the browser takes the focus from a disabled button');
    await it.idle();
    assert.equal(it.dialogs()[0]?.id, 'loadout-label-modal');
    focused(it, it.submit('loadout-label-form'));
});

for (const [what, form, prepare] of [
    ['copy', 'loadout-label-form', (it) => it.type(it.find('#loadout-name'), 'Kopie')],
    ['delete', 'loadout-delete-form', () => {}],
]) {
    test(`a loadout that cannot be loaded after „${what}" leaves the focus on the menu`, async () => {
        const it = openLoadoutPage({
            net: ({ method }) => ({ delay: 20, lost: method === 'GET' }),
        });
        await it.menu(what);
        await prepare(it);
        await it.page.click(it.submit(form));
        await it.idle();
        assert.equal(it.shown(), 'l1');
        focused(it, it.find('#loadout-more-toggle'));
    });
}

test('a member who went on keeps the focus when the answer to a save arrives', async () => {
    const it = openLoadoutPage({ net: slow('PUT', '/equipment') });
    await it.page.click(it.empty('nose'));
    await it.idle();
    await it.page.click(it.save());
    await it.page.tabTo(it.partOpen('wing'));
    await it.idle();
    assert.equal(it.server.loadouts.get('l1').holds.entries[0].itemId, null);
    focused(it, it.partOpen('wing'));
});

test('an answer that waited for a press on Save leaves the focus and the button alone', async () => {
    const it = openLoadoutPage({
        net: ({ url }) => ({ delay: url.endsWith('/draft') ? 300 : 20 }),
    });
    await it.page.click(it.empty('nose'));
    await it.idle();
    await it.page.press(it.save());
    it.page.window.peerChanged(['loadouts']);
    await it.page.clock.pass(100);
    await it.page.release();
    await it.page.clock.pass(100);
    assert.ok(!it.save().disabled, 'the save has a request of its own');
    focused(it, it.save());
    await it.idle();
    assert.equal(it.server.loadouts.get('l1').holds.entries[0].itemId, null);
});

test('a conflict told twice leaves the focus on the button of its notice', async () => {
    const it = openLoadoutPage();
    await it.page.click(it.empty('nose'));
    await it.idle();
    it.server.change('l1', (holds) => (holds.paint = 'red'));
    await it.page.click(it.save());
    await it.idle();
    await it.page.click(it.save());
    await it.page.tabTo(it.action('draft-rebase'));
    await it.idle();
    assert.equal(it.writes('POST', '/draft/conflict').length, 2);
    focused(it, it.action('draft-rebase'));
});

test('a dialog that waits for a save keeps its loadout on view while a copy arrives', async () => {
    const it = openLoadoutPage({ net: slow('PUT', '/equipment') });
    await it.page.click(it.empty('nose'));
    await it.idle();
    await it.page.click(it.save());
    await it.menu('copy');
    await it.type(it.find('#loadout-name'), 'Kopie');
    await it.page.click(it.submit('loadout-label-form'));
    await it.page.clock.pass(100);
    await it.menu('label');
    await it.idle();
    sound(it);
    assert.equal(it.shown(), 'l1');
    assert.ok(it.tab('l3'), 'the copy has a tab');
    assert.equal(it.find('#loadout-name').value, 'Name l1');
    await it.page.escape();
    focused(it, it.find('#loadout-more-toggle'));
});

for (const action of ['copy', 'share']) {
    test(`the name above the editor is right when „${action}" closes while a loadout loads`, async () => {
        const it = openLoadoutPage({
            net: ({ method }) => ({ delay: ['DELETE', 'GET'].includes(method) ? 1000 : 20 }),
        });
        await it.menu('delete');
        await it.page.click(it.submit('loadout-delete-form'));
        await it.page.escape();
        await it.menu(action);
        await it.page.clock.pass(1200);
        assert.ok(it.find('#loadout-editor').inert, 'the default loadout loads');
        await it.page.escape();
        await it.idle();
        assert.equal(it.shown(), '');
        focused(it, it.find('#loadout-shown'));
        assert.equal(it.page.active.textContent, 'Standard');
    });
}

test('the changes put onto a new state lead the focus to Save', async () => {
    const it = openLoadoutPage();
    await it.page.click(it.empty('nose'));
    await it.idle();
    it.server.change('l1', (holds) => (holds.paint = 'red'));
    await it.page.click(it.save());
    await it.idle();
    await it.page.click(it.action('draft-rebase'));
    await it.idle();
    focused(it, it.save());
    await it.page.enter();
    await it.idle();
    const { holds } = it.server.loadouts.get('l1');
    assert.deepEqual([holds.entries[0].itemId, holds.paint], [null, 'red']);
});

test('a quality whose request and field are gone is told once the tool answers again', async () => {
    const it = openLoadoutPage({
        net: ({ url, at }) => ({ delay: 100, lost: url.endsWith('/draft') && at > 50 }),
    });
    await it.page.click(it.empty('nose'));
    await it.type(it.quality('nose'), '153');
    await it.page.tabTo(it.partOpen('wing'));
    await it.idle();
    assert.equal(it.quality('nose'), null);
    assert.deepEqual(it.errors(), [], 'no error shows while the tool is unreachable');
    assert.ok(it.asksToLeave());
    await it.page.clock.pass(PROBE_MS);
    assert.deepEqual(it.errors(), ['input-dropped 153']);
});

/** Mounts a part into the empty nose, empties it again and types a quality whose request fails. */
async function typeIntoGoneField(failure, prepare = () => {}) {
    let isBroken = false;
    const it = openLoadoutPage({
        stored: (server) => server.change('l1', ({ entries }) => (entries[0].itemId = null)),
        net: () => ({ delay: 100, ...(isBroken && failure) }),
    });
    prepare(it);
    const mount = async () => {
        await it.page.click(it.partOpen('nose'));
        await it.idle();
        await it.page.click(it.action('part-pick'));
        await it.idle();
    };
    await mount();
    await it.page.click(it.empty('nose'));
    await it.type(it.quality('nose'), '153');
    await it.page.tabTo(it.partOpen('wing'));
    isBroken = true;
    await it.idle();
    isBroken = false;
    assert.equal(it.quality('nose'), null);
    return { it, mount };
}

test('leaving asks no more once a lost quality is told', async () => {
    const { it } = await typeIntoGoneField({ lost: true });
    assert.ok(it.asksToLeave());
    await it.page.clock.pass(PROBE_MS);
    assert.deepEqual(it.errors(), ['input-dropped 153']);
    assert.equal(it.asksToLeave(), false);
});

test('a refused quality whose field is gone is told at once and fills no other part', async () => {
    const { it, mount } = await typeIntoGoneField({ fails: true });
    assert.ok(it.errors().includes('input-dropped 153'), `the messages are ${it.errors()}`);
    assert.equal(it.asksToLeave(), false);
    await mount();
    assert.equal(it.quality('nose').value, '');
});

test('a lost quality is told at once when another answer came right after the loss', async () => {
    const { it } = await typeIntoGoneField({ lost: true }, ({ page }) =>
        page.observers.add({
            records: [],
            takeRecords() {
                return this.records.splice(0);
            },
            report(records) {
                const added = records.flatMap((record) => record.addedNodes || []);
                if (!added.some((node) => node.dataset?.state === 'down')) return;
                page.run(`__modules['/js/kernel/krt-maintenance.js'].krtMaintenance.observe({
                    status: 200, headers: { get: () => null } });`);
            },
        }),
    );
    assert.deepEqual(it.errors(), ['input-dropped 153']);
    assert.equal(it.asksToLeave(), false);
});
test('typed text does not move into the field of another part', async () => {
    const it = openLoadoutPage();
    await it.type(it.quality('nose'), '70');
    it.server.change('l1', ({ entries }) => (entries[0].itemId = 'part-c'));
    it.page.window.peerChanged(['loadouts']);
    await it.idle();
    assert.deepEqual(it.errors(), ['input-dropped 70']);
    focused(it, it.find('#loadout-slot-nose > summary'));
    await it.page.key('5');
    assert.equal(it.quality('nose').value, '');
});

test('a held Enter removes one entry without a slot and saves nothing', async () => {
    const it = openLoadoutPage({
        stored: (server) => ['a', 'b', 'c'].forEach((slot) => server.setLooseEntry('l1', slot)),
    });
    const left = () => it.page.document.querySelectorAll('[data-trigger="loadout-slot-reset"]');
    await it.page.tabTo(left()[0]);
    await it.page.enter();
    await it.idle();
    for (let repeat = 0; repeat < 3; repeat += 1) {
        await it.page.enter(true);
        await it.idle();
    }
    assert.equal(left().length, 2);
    await it.page.enter();
    await it.idle();
    assert.equal(left().length, 1);
});

for (const [what, list, action] of [
    ['note', 'loadout-loose-notes', 'note-delete'],
    ['entry', 'loadout-loose-entries', 'slot-reset'],
]) {
    test(`removing one ${what} without a slot after the other keeps the focus in the list`, async () => {
        const it = openLoadoutPage({
            stored: (server) =>
                ['a', 'b', 'c'].forEach((slot) =>
                    what === 'note'
                        ? server.setNote('l1', slot, `l1${slot}`)
                        : server.setLooseEntry('l1', slot),
                ),
        });
        const button = (slot) =>
            it.find(`#${list} [data-slot="${slot}"] [data-trigger="loadout-${action}"]`);
        const remove = async (slot) => {
            await it.page.tabTo(button(slot));
            await it.page.enter();
            if (what === 'note') await confirmByKeys(it);
            await it.idle();
        };
        await remove('b');
        focused(it, button('c'));
        await remove('c');
        focused(it, button('a'));
        await remove('a');
        focused(it, it.find('#loadout-shown'));
    });
}

test('discarding takes back a press on another tab that still waits', async () => {
    const it = openLoadoutPage({ net: slow('POST', '/notes') });
    await it.page.click(it.empty('nose'));
    await it.idle();
    await it.type(it.note('wing'), 'l1n');
    await it.page.click(it.noteSave('wing'));
    await it.page.click(it.tab('l2'));
    await it.page.click(it.action('draft-drop'));
    await it.idle();
    assert.equal(it.shown(), 'l1');
    assert.equal(it.server.note('l1', 'wing'), 'l1n');
});

test('a dialog that waited for a save shows what is stored by then', async () => {
    const it = openLoadoutPage({ net: slow('PUT', '/equipment') });
    await it.page.click(it.empty('nose'));
    await it.idle();
    await it.page.click(it.save());
    await it.menu('label');
    Object.assign(it.server.loadouts.get('l1'), { name: 'Anderswo', labelVersion: 2 });
    await it.idle();
    assert.equal(it.find('#loadout-name').value, 'Anderswo');
    await it.type(it.find('#loadout-name'), '!');
    await it.page.click(it.submit('loadout-label-form'));
    await it.idle();
    assert.equal(it.server.loadouts.get('l1').name, '!Anderswo');
    assert.deepEqual(it.errors(), []);
});

test('a move that waited for a save does not take another note', async () => {
    const it = openLoadoutPage({
        net: slow('PUT', '/equipment'),
        stored: (server) => server.setNote('l1', 'gone', 'l1a'),
    });
    await it.page.click(it.empty('nose'));
    await it.idle();
    await it.page.click(it.save());
    await it.page.click(it.action('note-move'));
    it.server.loadouts.get('l1').notes.delete('gone');
    it.server.setNote('l1', 'gone', 'l1b');
    await it.idle();
    assert.equal(it.dialogs().length, 0);
});

test('of two dialogs that wait for a save, the one pressed last opens', async () => {
    const it = openLoadoutPage({ net: slow('PUT', '/equipment') });
    await it.page.click(it.empty('nose'));
    await it.idle();
    await it.page.click(it.save());
    await it.menu('label');
    await it.page.click(it.moveOpen('wing'));
    await it.idle();
    assert.deepEqual(
        it.dialogs().map(({ id }) => id),
        ['loadout-move-modal'],
    );
});

test('a dialog that waited for a save does not open while another loadout loads', async () => {
    const delays = { DELETE: 500, PUT: 1500, GET: 2000 };
    const it = openLoadoutPage({ net: ({ method }) => ({ delay: delays[method] ?? 20 }) });
    await it.page.click(it.empty('nose'));
    await it.idle();
    await it.menu('delete');
    await it.page.click(it.submit('loadout-delete-form'));
    await it.page.escape();
    await it.page.click(it.save());
    await it.menu('label');
    await it.page.clock.pass(1800);
    assert.ok(it.find('#loadout-editor').inert, 'the default loadout loads');
    assert.equal(it.dialogs().length, 0);
    await it.idle();
    assert.equal(it.shown(), '');
    assert.equal(it.dialogs().length, 0);
});

test('a deletion that got lost leaves the focus on the button of its dialog', async () => {
    const it = openLoadoutPage({
        net: ({ method }) => ({ delay: 20, lost: method === 'DELETE' }),
    });
    await it.menu('delete');
    await it.page.click(it.submit('loadout-delete-form'));
    await it.idle();
    assert.equal(it.dialogs()[0]?.id, 'loadout-delete-modal');
    focused(it, it.submit('loadout-delete-form'));
});

/** A repeatable source of numbers from 0 up to, not including, a bound. */
function randomOf(seed) {
    let state = seed;
    return (bound) => {
        state = (Math.imul(state, 1664525) + 1013904223) >>> 0;
        return Math.floor((state / 2 ** 32) * bound);
    };
}

/** The digit that marks what was typed for a loadout; copies take the digits of their source. */
const digitOf = (id) => Number(id.slice(1)) % 10;

/**
 * The controls that go with what they did, as REQ-LOADOUT-032 lists them. Only they, and another
 * loadout on view, move the focus to the loadout's name.
 */
const GONE_WHEN_DONE = [
    '#loadout-draft-save',
    '[data-trigger="loadout-draft-drop"]',
    '[data-trigger="loadout-activate"]',
    '[data-trigger="loadout-share-end"]',
    '[data-trigger="loadout-share-copy"]',
    'a[data-loadout-tab]',
];

/**
 * The controls whose place another one takes: a button of a line in a list the same one of the next
 * line, the one that reapplies unsaved changes the save.
 */
const FOLLOWED = [
    ['[data-trigger="loadout-draft-rebase"]', '#loadout-draft-save'],
    ...['loadout-loose-notes', 'loadout-loose-entries'].flatMap((list) =>
        ['note-move', 'note-delete', 'entry-move', 'slot-reset'].map((name) => {
            const button = `#${list} [data-trigger="loadout-${name}"]`;
            return [button, button];
        }),
    ),
];

/**
 * Follows the focus from now on.
 *
 * @param {ReturnType<typeof openLoadoutPage>} it the page
 * @returns {(what: string) => void} checks where the focus is once the member has done something
 */
function followFocus(it) {
    const { document } = it.page;
    const editor = it.find('#loadout-editor');
    const wrong = [];
    let last = null;
    let control = null;
    const shownOf = (selector) =>
        document.querySelectorAll(selector).filter((one) => one.getClientRects().length > 0);
    const isGone = ({ element, loadoutId }) => {
        if (it.shown() !== loadoutId) return true;
        const [followed, next] = FOLLOWED.find(([selector]) => element.matches(selector)) ?? [];
        if (followed) return shownOf(followed).length + shownOf(next).length === 0;
        const kind = GONE_WHEN_DONE.find((selector) => element.matches(selector));
        const isSame = (one) => one.getAttribute('href') === element.getAttribute('href');
        return !!kind && !shownOf(kind).some(isSame);
    };
    document.addEventListener(
        'focusin',
        ({ target }) => {
            if (target.id === 'loadout-shown') {
                if (!isGone(control))
                    wrong.push(`the name took the focus of ${named(control.element)}`);
                return;
            }
            last = target;
            if (editor.contains(target)) control = { element: target, loadoutId: it.shown() };
        },
        true,
    );
    return (what) => {
        assert.ok(wrong.length === 0, `${what}: ${wrong[0]}`);
        // While another loadout loads, the editor takes no focus; a disabled button gets it back.
        if (editor.inert || (last.disabled && last.isConnected)) return;
        assert.ok(it.page.active, `${what}: the focus of ${named(last)} is nowhere`);
    };
}

/**
 * Lets a member do random things in random order and checks the rules after each of them and at the
 * end.
 *
 * @param {number} seed the run
 * @param {number} lossRate how many of a hundred requests or answers get lost
 */
async function randomRun(seed, lossRate) {
    const random = randomOf(seed);
    const it = openLoadoutPage({
        reportsRemoval: seed % 2 === 0,
        isPhone: seed % 4 > 1,
        stored(stored) {
            if (seed % 5 === 0)
                ['gone', 'lost'].forEach((at) => stored.setNote('l1', at, 'l1gone'));
            if (seed % 7 < 2) ['gone', 'lost'].forEach((at) => stored.setLooseEntry('l1', at));
        },
        net: () => {
            const roll = random(100);
            const lost = roll < lossRate / 2 ? true : roll < lossRate && 'answer';
            const fails = !lost && roll < 1.5 * lossRate;
            return { delay: random(4) === 0 ? 600 + random(1500) : 20 + random(400), lost, fails };
        },
    });
    const { page, server } = it;
    const run = `run ${seed} with ${lossRate} % lost`;
    const typed = new Map();
    let number = 0;
    const hasPeers = seed % 3 > 0;
    let peers = 0;
    let naming = null;
    /** The note a member was asked about last, whose text goes with it. */
    let asked = '';
    const words = () => it.said.length;
    const checkFocus = followFocus(it);
    await page.tabTo(it.tab('l1'));

    /** Remembers what a member put into a field, and what was said until then. */
    const keep = (kind, slot, value) => {
        const id = it.shown();
        typed.set(`${id} ${kind} ${slot}`, { id, kind, slot, value, words: words() });
    };
    const isStored = ({ id, kind, slot, value }) =>
        value === (kind === 'quality' ? server.quality(id, slot) : server.note(id, slot));
    /** Forgets what a loadout stores, before another page or a deletion replaces it. */
    const settle = (id) =>
        typed.forEach((one, key) => one.id === id && isStored(one) && typed.delete(key));
    const { delete: remove } = server.loadouts;
    server.loadouts.delete = (id) => {
        settle(id);
        typed.forEach((one) => {
            const field = one.kind === 'quality' && it.quality(one.slot);
            one.isSent = one.id !== it.shown() || field !== page.active;
        });
        return remove.call(server.loadouts, id);
    };
    /**
     * Remembers what a field holds after a member typed into it, which is all of it unless another
     * loadout loads in place of a deleted one by now.
     */
    const keepTyped = (kind, slot, id, text) => {
        const field = kind === 'quality' ? it.quality(slot) : it.note(slot);
        if (!field || it.shown() !== id) return;
        const isClosed = it.find('#loadout-editor').inert && !server.loadouts.has(id);
        if (!isClosed) assert.equal(field.value, text, `${run}: ${text} was typed`);
        if (field.value) keep(kind, slot, kind === 'quality' ? Number(field.value) : field.value);
    };
    const quality = async () => {
        const slot = ['nose', 'wing'][random(2)];
        const id = it.shown();
        const field = it.quality(slot);
        if (!field || !page.reaches(field)) return;
        number = (number + 1) % 90;
        const text = String((number + 10) * 10 + digitOf(id));
        await page.click(field);
        if (page.active !== it.quality(slot)) return;
        typed.delete(`${id} quality ${slot}`);
        page.active.select();
        const { blueprint } = page.active.dataset;
        const isSame = () => it.quality(slot)?.dataset.blueprint === blueprint;
        const before = words();
        let entered = '';
        for (const char of text) {
            if (!isSame()) break;
            await page.key(char);
            entered += char;
            await page.clock.pass([0, 60, 120][random(3)]);
        }
        if (isSame()) keepTyped('quality', slot, id, text);
        else if (it.shown() === id && it.quality(slot)) {
            const isTold = it.said.slice(before).some(({ text }) => text.endsWith(` ${entered}`));
            assert.ok(isTold, `${run}: ${entered} went with its part`);
        }
    };
    /** Types a text with an input method, which shows it before the member confirms it. */
    const compose = async (text) => {
        for (const shown of [text.slice(0, 2), text]) {
            await page.compose(shown);
            await page.clock.pass(random(700));
        }
        await page.confirm();
    };
    /** Chooses an option; the focus stays on the choice while its loadout can be edited. */
    const choose = async (selector, value) => {
        const id = it.shown();
        if (!(await page.choose(it.find(selector), value))) return;
        await page.clock.pass(random(900));
        const select = it.find(selector);
        if (it.shown() !== id || !select || !page.reaches(select)) return;
        const isHeld = page.active === select;
        assert.ok(isHeld, `${run}: ${selector} lost the focus to ${named(page.active)}`);
    };
    const note = async () => {
        const slot = ['nose', 'wing'][random(2)];
        const id = it.shown();
        const field = it.note(slot);
        if (!field || !page.reaches(field)) return;
        number = (number + 1) % 90;
        const text = `${it.shown()}n${number}`;
        await page.click(field);
        if (page.active !== it.note(slot)) return;
        typed.delete(`${id} note ${slot}`);
        page.active.select();
        if (random(3) === 0) await compose(text);
        else {
            for (const char of text) {
                await page.key(char);
                await page.clock.pass([0, 60][random(2)]);
            }
        }
        keepTyped('note', slot, id, text);
    };
    const press = async (element) => {
        const way = random(4);
        if (way === 0 && element && page.reaches(element)) {
            await page.tabTo(element);
            if (page.active !== element) return false;
            await page.enter();
            return true;
        }
        if (way < 3) return page.click(element);
        const reached = await page.press(element);
        await page.clock.pass(random(700));
        await page.release();
        return reached;
    };
    const twice = async (find) => {
        await press(find());
        if (random(3) === 0) {
            await page.clock.pass(random(250));
            await press(find());
        }
    };
    /** Answers the question on view, if there is one. */
    const answer = async () => {
        const [yes, no] = ['ok', 'cancel'].map((one) => it.find(`.krt-confirm-${one}`));
        if (!yes) return;
        await page.clock.pass(random(100));
        await [() => press(yes), () => press(no), () => page.enter(), () => page.escape()][
            random(4)
        ]();
        typed.delete(asked);
    };
    const name = async (action) => {
        if (!(await it.menu(action))) return;
        const field = it.find('#loadout-name');
        if (!page.reaches(field)) return;
        number += 1;
        const text = `name${number}`;
        await page.click(field);
        page.active.select();
        for (const char of text) await page.key(char);
        naming = { text };
        await page.clock.pass(random(500));
        if (naming?.text === text && page.reaches(field)) {
            assert.equal(field.value, text, `${run}: the dialog lost ${text}`);
        }
        if (random(4) > 0) await twice(() => it.submit('loadout-label-form'));
        if (random(3) === 0) await page.escape();
        naming = null;
    };
    const someSlot = () => ['nose', 'wing'][random(2)];
    /** Presses the button that deletes a note; the page asks before it does. */
    const deleteNote = async (button) => {
        const slot = button?.closest('form[data-slot]')?.dataset.slot;
        const note = `${it.shown()} note ${slot}`;
        if (await press(button)) asked = note;
    };
    /** Presses a button that discards what is not saved. */
    const drop = async (button) => {
        const id = it.shown();
        if (!(await press(button))) return;
        typed.forEach((one, key) => one.id === id && one.kind === 'quality' && typed.delete(key));
    };
    const looseEntry = (name) => it.find(`#loadout-loose-entries [data-trigger="loadout-${name}"]`);
    const acts = [
        answer,
        answer,
        () => deleteNote(it.noteDelete(someSlot())),
        () => deleteNote(it.action('note-delete')),
        async () => {
            if (!(await press(it.action('note-move')))) return;
            await page.choose(it.find('#loadout-move-target'), someSlot());
            await press(it.submit('loadout-move-form'));
        },
        () => it.menu('share'),
        () => press(it.action('share-end')),
        () => press(it.action('share-copy')),
        () => press(it.action('values-toggle')),
        () => press(it.find('#loadout-more-toggle')),
        async () => {
            const slot = someSlot();
            const id = it.shown();
            if (await press(it.empty(slot))) typed.delete(`${id} quality ${slot}`);
        },
        () => random(3) === 0 && drop(it.action('draft-drop')),
        () =>
            random(2) === 0 &&
            drop(it.find('#loadout-conflict [data-trigger="loadout-draft-drop"]')),
        () => press(looseEntry('slot-reset')),
        async () => {
            if (!(await press(looseEntry('entry-move')))) return;
            const slot = someSlot();
            const id = it.shown();
            await page.choose(it.find('#loadout-move-target'), slot);
            if (await press(it.submit('loadout-move-form'))) typed.delete(`${id} quality ${slot}`);
        },
        quality,
        quality,
        quality,
        note,
        () => twice(() => it.noteSave(['nose', 'wing'][random(2)])),
        () => twice(it.save),
        () => twice(it.save),
        () => twice(() => it.action('activate')),
        () => press(it.tab(['', 'l1', 'l2', 'l3'][random(4)])),
        () => press(it.tab(['l1', 'l2'][random(2)])),
        () => choose('#loadout-paint-select', ['', 'red', 'blue'][random(3)]),
        () => choose('#loadout-basis', ['', 'DEFAULT', 'own-1'][random(3)]),
        () => {
            const slot = ['nose', 'wing'][random(2)];
            const isCrafted = random(3) > 0;
            if (!isCrafted) typed.delete(`${it.shown()} quality ${slot}`);
            return choose(`#loadout-acquisition-${slot}`, isCrafted ? 'CRAFTED' : 'UNKNOWN');
        },
        () => page.escape(),
        () => page.click(it.find('#unsaved-stay-btn')),
        () => name('label'),
        () => (random(2) === 0 ? name('copy') : undefined),
        async () => {
            const id = it.shown();
            if (!(await page.click(it.moveOpen(['nose', 'wing'][random(2)])))) return;
            await page.choose(it.find('#loadout-move-target'), ['nose', 'wing'][random(2)]);
            await page.clock.pass(random(300));
            const before = it.requests.length;
            await press(it.submit('loadout-move-form'));
            it.requests.slice(before).forEach((request) => {
                if (request.url.endsWith('/moves')) {
                    assert.equal(request.url, `/${id}/moves`, `${run}: the move went elsewhere`);
                }
            });
            typed.forEach((one, key) => one.kind === 'quality' && typed.delete(key));
        },
        async () => {
            const slot = ['nose', 'wing'][random(2)];
            const id = it.shown();
            if (!(await page.click(it.partOpen(slot)))) return;
            await page.clock.pass(random(900));
            if (await press(it.find('[data-trigger="loadout-part-pick"][data-item-id="part-b"]'))) {
                typed.delete(`${id} quality ${slot}`);
            }
        },
        async () => {
            if (!(await page.click(it.action('value-report-open')))) return;
            await it.type(it.find('#loadout-value-report-shown'), '5');
            await press(it.submit('loadout-value-report-form'));
        },
        async () => {
            const id = it.shown();
            if (random(4) > 0 || !(await it.menu('delete'))) return;
            if (random(2) === 0 && (await press(it.submit('loadout-delete-form')))) {
                typed.forEach((one, key) => one.id === id && typed.delete(key));
            }
        },
        () => {
            if (!hasPeers) return;
            peers += 1;
            const id = [it.shown(), 'l1', 'l2'][random(3)];
            if (!server.loadouts.has(id)) return;
            const at = random(2);
            settle(id);
            [
                () => server.loadouts.delete(id),
                () => server.setNote(id, ['nose', 'wing'][at], `${id}peer`),
                () => server.change(id, ({ entries }) => (entries[at].quality = digitOf(id))),
                () =>
                    server.change(id, ({ entries }) =>
                        Object.assign(entries[at], { itemId: null, quality: null }),
                    ),
                () => server.change(id, (holds) => (holds.paint = 'blue')),
            ][random(5)]();
            if (random(3) > 0) page.window.peerChanged(['loadouts']);
        },
        () => press(it.action('draft-rebase')),
    ];
    for (let step = 0; step < 32; step += 1) {
        const act = acts[random(acts.length)];
        const said = act.name || String(act).replace(/\s+/g, ' ').slice(0, 120);
        const what = `${run}, step ${step}, ${said}`;
        await act();
        checkFocus(what);
        assert.ok(it.dialogs().length <= 1, `${run}: two dialogs`);
        await page.clock.pass([0, 30, 200, 900][random(4)]);
        checkFocus(what);
        assert.ok(it.dialogs().length <= 1, `${run}: two dialogs`);
        assert.deepEqual(page.failures, [], run);
    }
    await it.idle();
    checkFocus(`${run}, at rest`);
    while (it.dialogs().length > 0) await page.escape();
    checkFocus(`${run}, without a dialog`);
    await page.tabTo(it.tab(''));
    await it.idle();
    await page.clock.pass(PROBE_MS);
    assert.deepEqual(page.failures, [], run);
    assert.equal(it.find('#loadout-editor').inert, false, `${run}: the editor stays closed`);
    assert.ok(!it.requests.some(({ url }) => url.startsWith('//')), `${run}: a request names none`);
    if (lossRate === 0 && peers === 0) {
        // An edit made while a move of the same loadout is under way starts from the state before it.
        const moved = it.writes('POST', '/moves').length > 0;
        const own = it.requests.filter(
            ({ status, url }) =>
                (status === 409 && !(moved && url.endsWith('/equipment'))) ||
                (status === 404 && server.loadouts.has(url.split('/')[1])),
        );
        assert.deepEqual(own, [], `${run}: the member's own success was refused`);
    }
    server.loadouts.forEach(({ id, holds, notes }) => {
        if (digitOf(id) > 2) return;
        holds.entries.forEach(({ quality: stored }) => {
            const own = stored === null || stored % 10 === digitOf(id);
            assert.ok(own, `${run}: ${stored} is stored in ${id}`);
        });
        notes.forEach(({ text }) =>
            assert.ok(text.startsWith(id), `${run}: ${text} is stored in ${id}`),
        );
    });
    typed.forEach(({ id, kind, slot, value, isSent, words: until }) => {
        if (isStored({ id, kind, slot, value })) return;
        const field = kind === 'quality' ? it.quality(slot) : it.note(slot);
        const held = it.shown() === id && field?.value === String(value);
        // The unsaved state of a loadout that is gone is told as a whole.
        const isState = kind === 'quality' && isSent && !server.loadouts.has(id);
        const told = it.said
            .slice(until)
            .some(
                ({ text }) =>
                    text.includes(String(value)) ||
                    (isState && ['conflict', 'change-lost'].includes(text)),
            );
        assert.ok(held || told, `${run}: ${value} of ${id} is lost`);
        if (held) assert.ok(it.asksToLeave(), `${run}: leaving loses ${value} unasked`);
    });
}

for (const lossRate of [0, 8]) {
    test(`random work keeps the rules with ${lossRate} % of the answers lost`, async () => {
        const [first, last] = (process.env.LOADOUT_SEEDS || '1-150').split('-').map(Number);
        for (let seed = first; seed <= last; seed += 1) await randomRun(seed, lossRate);
    });
}
