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
 * Regression tests for the notes and the move dialog of the loadout page (REQ-LOADOUT-009,
 * REQ-LOADOUT-018): what is typed outlives a new rendering, a conflict keeps it, and a move names
 * what goes before it is sent. The page's scripts are the real ones; the browser and the server are
 * modelled.
 */

import assert from 'node:assert/strict';
import test from 'node:test';
import { openLoadoutPage } from './loadout-page.mjs';

/** Opens the page with a stored note in the slot „nose". */
const openNoted = (options) =>
    openLoadoutPage({ stored: (server) => server.setNote('l1', 'nose', 'alt'), ...options });

/** Replaces the text of the note. */
async function write(it, text) {
    await it.page.click(it.note('nose'));
    it.page.active.select();
    for (const char of text) await it.page.key(char);
}

async function save(it) {
    await it.page.click(it.noteSave('nose'));
    await it.idle();
}

/** Answers the open question. */
const answer = (it, isYes) =>
    it.page.click(it.find(isYes ? '.krt-confirm-ok' : '.krt-confirm-cancel'));

const notice = (it, name) => it.find(`#loadout-slot-nose [data-note-${name}]`);

/** Starts reading a note changed in another tab, before the member touches the editor. */
async function startPeerRefresh() {
    const it = openNoted();
    it.server.setNote('l1', 'nose', 'fremd');
    const editor = it.find('#loadout-editor');
    it.page.window.peerChanged(
        ['loadouts'],
        () =>
            !editor.contains(it.page.document.activeElement) &&
            !editor.querySelector('form[data-krt-unsaved]'),
    );
    await it.page.clock.pass(0);
    assert.match(it.writes('GET', '')[0].url, /fragment=editor/);
    return it;
}

test('a note edited during a peer refresh keeps its version even after losing focus', async () => {
    const it = await startPeerRefresh();
    await write(it, 'neu');
    await it.page.tabTo(it.find('#elsewhere'));
    await it.idle();
    await save(it);
    const [request] = it.writes('PUT', '/notes/n1');
    assert.deepEqual(request.body, { text: 'neu', version: 1 });
    assert.equal(request.status, 409);
    assert.equal(it.server.note('l1', 'nose'), 'fremd');
    assert.equal(it.note('nose').value, 'neu');
    assert.equal(notice(it, 'stored-text').textContent, 'fremd');
});

test('a note focused during a peer refresh stays in place until the next read', async () => {
    const it = await startPeerRefresh();
    const note = it.note('nose');
    await it.page.tabTo(note);
    await it.idle();
    assert.ok(it.note('nose') === note);
    assert.equal(note.value, 'alt');
    await it.page.tabTo(it.find('#elsewhere'));
    it.page.window.peerChanged(['loadouts']);
    await it.idle();
    assert.equal(it.note('nose').value, 'fremd');
    assert.deepEqual([...it.page.window.broadcasts], []);
});

test('what is typed outlives a new rendering and makes leaving ask', async () => {
    const it = openNoted();
    await write(it, 'neu');
    it.page.window.peerChanged(['loadouts']);
    await it.idle();
    assert.equal(it.note('nose').value, 'neu');
    assert.equal(it.note('nose').defaultValue, 'alt');
    assert.equal(it.asksToLeave(), true);
});

test('typed text stays while the notes cannot be read, and is told once its slot is gone', async () => {
    const it = openNoted();
    await write(it, 'neu');
    it.server.showsNotes = false;
    it.page.window.peerChanged(['loadouts']);
    await it.idle();
    assert.equal(it.note('nose'), null);
    assert.equal(it.asksToLeave(), true);
    it.server.showsNotes = true;
    it.page.window.peerChanged(['loadouts']);
    await it.idle();
    assert.equal(it.note('nose').value, 'neu');
    it.server.slots = ['wing'];
    it.server.change('l1', ({ entries }) => entries.shift());
    it.page.window.peerChanged(['loadouts']);
    await it.idle();
    assert.deepEqual(it.errors(), ['input-dropped neu']);
    assert.equal(it.asksToLeave(), false);
});

test('the first note is created, shown and told to the other pages', async () => {
    const it = openLoadoutPage();
    await it.type(it.note('nose'), 'neu');
    await save(it);
    assert.deepEqual(it.writes('POST', '/notes')[0].body, { slot: 'nose', text: 'neu' });
    assert.equal(it.server.note('l1', 'nose'), 'neu');
    assert.equal(it.asksToLeave(), false);
});

test('a note changed elsewhere keeps the typed text, and the next save replaces it', async () => {
    const it = openNoted();
    await write(it, 'neu');
    it.server.setNote('l1', 'nose', 'fremd');
    await save(it);
    assert.equal(it.note('nose').value, 'neu');
    assert.equal(notice(it, 'stored').hidden, false);
    assert.equal(notice(it, 'stored-text').textContent, 'fremd');
    assert.equal(notice(it, 'changed').hidden, false);
    assert.equal(notice(it, 'gone').hidden, true);
    await save(it);
    assert.equal(it.server.note('l1', 'nose'), 'neu');
});

test('a note deleted elsewhere is created anew by the next save', async () => {
    const it = openNoted();
    await write(it, 'neu');
    it.server.loadouts.get('l1').notes.clear();
    await save(it);
    assert.equal(it.note('nose').value, 'neu');
    assert.equal(notice(it, 'stored').hidden, false);
    assert.equal(notice(it, 'gone').hidden, false);
    assert.equal(notice(it, 'changed').hidden, true);
    await save(it);
    assert.equal(it.server.note('l1', 'nose'), 'neu');
});

for (const [what, meanwhile] of [
    ['changed', ({ server }) => server.setNote('l1', 'nose', 'fremd')],
    ['deleted', ({ server }) => server.loadouts.get('l1').notes.clear()],
]) {
    test(`a note ${what} elsewhere is not called saved when it cannot be shown`, async () => {
        const it = openNoted({
            net: ({ url }) => ({ delay: 20, lost: url.endsWith('/draft') }),
        });
        meanwhile(it);
        await save(it);
        assert.deepEqual(it.said, []);
        assert.equal(it.note('nose').value, 'alt');
    });
}

test('deleting a note that is gone already leaves an empty field without a notice', async () => {
    const it = openNoted();
    it.server.loadouts.get('l1').notes.clear();
    await it.page.click(it.find('#loadout-slot-nose [data-trigger="loadout-note-delete"]'));
    await answer(it, true);
    await it.idle();
    assert.equal(notice(it, 'stored').hidden, true);
    assert.equal(it.note('nose').value, '');
    assert.equal(it.asksToLeave(), false);
});

test('an emptied note is deleted after asking', async () => {
    const it = openNoted();
    await write(it, ' ');
    await it.page.click(it.noteSave('nose'));
    await answer(it, false);
    await it.idle();
    assert.equal(it.server.note('l1', 'nose'), 'alt');
    await it.page.click(it.noteSave('nose'));
    await answer(it, true);
    await it.idle();
    assert.equal(it.server.note('l1', 'nose'), undefined);
    assert.equal(it.asksToLeave(), false);
});

test('a note is deleted with the counter of the save before', async () => {
    const it = openNoted({ net: ({ method }) => ({ delay: method === 'PUT' ? 600 : 20 }) });
    await write(it, 'neu');
    await it.page.click(it.noteSave('nose'));
    await it.page.click(it.find('#loadout-slot-nose [data-trigger="loadout-note-delete"]'));
    await answer(it, true);
    await it.idle();
    assert.equal(it.server.note('l1', 'nose'), undefined);
    assert.deepEqual(it.errors(), []);
    assert.equal(notice(it, 'stored').hidden, true);
});

/** Opens the page of a ship whose slots stand below each other. */
const openShip = (options) =>
    openLoadoutPage({ slots: ['nose', 'Turret', 'turret/gun', 'tail'], ...options });
const targets = (it) =>
    it
        .find('#loadout-move-target')
        .querySelectorAll('option')
        .map(({ value }) => value);
const press = async (it, element) => {
    await it.page.click(element);
    await it.idle();
};

test('a move waits for unsaved changes', async () => {
    const it = openShip();
    await press(it, it.empty('tail'));
    await press(it, it.moveOpen('nose'));
    assert.deepEqual(it.errors(), ['move-unsaved']);
    assert.deepEqual(it.dialogs(), []);
});

test('a move onto an entry names it and every entry below it before it replaces them', async () => {
    const it = openShip({ stored: (server) => (server.stayed = ['Badger']) });
    await press(it, it.moveOpen('nose'));
    assert.deepEqual(targets(it), ['', 'Turret', 'turret/gun', 'tail']);
    await it.page.choose(it.find('#loadout-move-target'), 'Turret');
    assert.deepEqual(
        it.page.document
            .querySelectorAll('[data-move-replaced] li')
            .map(({ textContent }) => textContent),
        ['Turret: part-a', 'turret/gun: part-a'],
    );
    const submit = it.submit('loadout-move-form');
    assert.equal(submit.textContent, 'move-replace');
    await press(it, submit);
    assert.deepEqual(it.writes('POST', '/moves')[0].body, {
        equipmentVersion: 1,
        from: 'nose',
        to: 'Turret',
        replace: true,
    });
    assert.deepEqual(
        it.said.map(({ text }) => text),
        ['moved move-stayed Badger'],
    );
    assert.equal(it.state().entries[0].itemId, null);
});

test('a move onto a free slot replaces nothing', async () => {
    const it = openShip({
        stored: (server) =>
            server.change('l1', (holds) => {
                holds.entries = holds.entries.filter(({ slot }) => slot !== 'tail');
            }),
    });
    const { entries } = it.server.loadouts.get('l1').holds;
    await press(it, it.moveOpen('nose'));
    it.find('#loadout-move-target').append(it.option('tail'));
    await it.page.choose(it.find('#loadout-move-target'), 'tail');
    assert.equal(it.find('[data-move-replaced]').hidden, true);
    assert.equal(it.submit('loadout-move-form').textContent, 'move-submit');
    entries.push({ slot: 'tail', itemId: null, acquisition: 'UNKNOWN', quality: null });
    await press(it, it.submit('loadout-move-form'));
    assert.equal(it.writes('POST', '/moves')[0].body.replace, false);
});

test('a note without a slot is only offered slots without a note', async () => {
    const it = openShip({
        stored: (server) => {
            server.setNote('l1', 'gone', 'alt');
            server.setNote('l1', 'tail', 'belegt');
        },
    });
    await press(it, it.action('note-move'));
    assert.deepEqual(targets(it), ['', 'nose', 'Turret', 'turret/gun']);
    await it.page.choose(it.find('#loadout-move-target'), 'nose');
    await press(it, it.submit('loadout-move-form'));
    assert.deepEqual(it.writes('PUT', '/slot')[0].body, { slot: 'nose', version: 1 });
    assert.equal(it.server.note('l1', 'nose'), 'alt');
});

test('a note without a slot is deleted after asking', async () => {
    const it = openShip({ stored: (server) => server.setNote('l1', 'gone', 'alt') });
    await it.page.click(it.action('note-delete'));
    await answer(it, true);
    await it.idle();
    assert.equal(it.server.note('l1', 'gone'), undefined);
    assert.equal(it.action('note-delete'), null);
});
