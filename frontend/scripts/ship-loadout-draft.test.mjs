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
 * Regression tests for the unsaved state of the loadout page (REQ-LOADOUT-032): what an edit, a
 * refused save, a refresh and discarding send, when leaving the page asks first, and what stays
 * open, focused and compared while answers arrive. The page's scripts are the real ones; the browser
 * and the server are modelled.
 */

import assert from 'node:assert/strict';
import test from 'node:test';
import { openLoadoutPage } from './loadout-page.mjs';

const drafts = ({ requests }) => requests.filter(({ url }) => url === '/l1/draft');
const bodies = (it) => drafts(it).map(({ body }) => body);
const slowDrafts = ({ url }) => ({ delay: url.endsWith('/draft') ? 1000 : 20 });

/** Opens the page and empties the slot „nose", so one change is not saved. */
async function openChanged(options) {
    const it = openLoadoutPage(options);
    await it.page.click(it.empty('nose'));
    await it.idle();
    return it;
}

/** Another page's change renders the whole editor anew. */
async function hearPeer(it) {
    it.page.window.peerChanged(['loadouts']);
    await it.idle();
}

test('an edit sends the unsaved state and makes leaving ask', async () => {
    const it = openLoadoutPage();
    const stored = it.state();
    assert.equal(it.asksToLeave(), false);
    await it.page.click(it.empty('nose'));
    await it.idle();
    assert.deepEqual(bodies(it), [
        {
            draft: { equipmentVersion: 1, saved: stored, current: stored },
            edit: { kind: 'EMPTY', slots: ['nose'] },
            basis: 'DEFAULT',
        },
    ]);
    assert.equal(it.state().entries[0].itemId, null);
    assert.equal(it.asksToLeave(), true);
});

test('the panel of a run changes every slot of it with one edit', async () => {
    const it = openLoadoutPage({
        stored: (server) => (server.isRun = true),
    });
    it.find('#loadout-run-nose').open = true;
    await it.page.choose(it.find('#loadout-acquisition-run'), 'LOOTED');
    await it.idle();
    assert.deepEqual(bodies(it)[0].edit, {
        kind: 'ACQUIRE',
        slots: ['nose', 'wing'],
        itemId: 'part-a',
        acquisition: 'LOOTED',
    });
});

test('a quality is sent as a number, an emptied one as none and a wrong one not at all', async () => {
    const it = openLoadoutPage();
    const enter = async (text) => {
        await it.page.click(it.quality('nose'));
        it.page.active.select();
        if (text) for (const char of text) await it.page.key(char);
        else await it.page.key('Backspace');
        await it.page.tabTo(it.tab('l2'));
        await it.idle();
    };
    await enter('900');
    assert.deepEqual(bodies(it)[0].edit, {
        kind: 'QUALITY',
        slots: ['nose'],
        blueprintGuid: 'b',
        position: 1,
        quality: 900,
    });
    await enter('');
    assert.equal(bodies(it)[1].edit.quality, null);
    await enter('1200');
    assert.equal(bodies(it).length, 2);
    assert.equal(it.asksToLeave(), true);
});

test('a save sends the whole state with its counter and ends without a question', async () => {
    const it = await openChanged();
    const { entries, paint, assignments } = it.state();
    await it.page.click(it.save());
    await it.idle();
    assert.deepEqual(it.writes('PUT', '/equipment')[0].body, {
        equipmentVersion: 1,
        entries,
        paint,
        assignments,
    });
    assert.equal(it.asksToLeave(), false);
    assert.equal(it.page.active, it.find('#loadout-shown'));
});

test('a stale save names what changed elsewhere and keeps the changes', async () => {
    const it = await openChanged();
    it.server.change('l1', ({ entries }) => (entries[1].quality = 5));
    await it.page.click(it.save());
    await it.idle();
    assert.equal(it.requests.at(-1).url, '/l1/draft/conflict');
    assert.equal(it.requests.at(-1).body.current.entries[0].itemId, null);
    assert.notEqual(it.find('#loadout-conflict').textContent, '');
    assert.equal(it.state().entries[0].itemId, null);
    assert.equal(it.asksToLeave(), true);
});

test('a refresh puts the unsaved state back', async () => {
    const it = await openChanged();
    await hearPeer(it);
    const { draft, edit } = bodies(it).at(-1);
    assert.equal(draft.current.entries[0].itemId, null);
    assert.equal(edit, null);
    assert.equal(it.state().entries[0].itemId, null);
    assert.equal(it.asksToLeave(), true);
});

test('the comparison goes with every edit and outlives a new rendering', async () => {
    const it = openLoadoutPage();
    await it.page.choose(it.find('#loadout-basis'), 'own-1');
    await it.idle();
    await hearPeer(it);
    await it.page.click(it.empty('nose'));
    await it.idle();
    assert.deepEqual(
        bodies(it).map(({ basis }) => basis),
        ['own-1', 'own-1', 'own-1'],
    );
    assert.equal(it.find('#loadout-basis').value, 'own-1');
});

test('no comparison is a choice that outlives a new rendering', async () => {
    const it = openLoadoutPage();
    await it.page.choose(it.find('#loadout-basis'), '');
    await it.idle();
    await hearPeer(it);
    assert.deepEqual(
        bodies(it).map(({ basis }) => basis),
        [null, null],
    );
    assert.equal(it.find('#loadout-basis').value, '');
});

test('the default loadout, which the server compares with, needs no second rendering', async () => {
    const it = openLoadoutPage();
    await hearPeer(it);
    assert.deepEqual(bodies(it), []);
});

test('a basis the server no longer offers is given up', async () => {
    const it = openLoadoutPage();
    it.server.bases = ['DEFAULT'];
    await it.page.choose(it.find('#loadout-basis'), 'own-1');
    await it.idle();
    await it.page.click(it.empty('nose'));
    await it.idle();
    assert.equal(bodies(it).at(-1).basis, null);
});

test('a comparison whose answer got lost goes back', async () => {
    let lost = true;
    const it = openLoadoutPage({ net: () => ({ delay: 20, lost }) });
    await it.page.choose(it.find('#loadout-basis'), 'own-1');
    await it.idle();
    assert.equal(it.find('#loadout-basis').value, 'DEFAULT');
    lost = false;
    await it.page.click(it.empty('nose'));
    await it.idle();
    assert.equal(bodies(it).at(-1).basis, 'DEFAULT');
});

test('a comparison chosen while an edit is under way stays chosen', async () => {
    const it = openLoadoutPage({ net: slowDrafts });
    await it.page.click(it.empty('nose'));
    await it.page.choose(it.find('#loadout-basis'), 'own-1');
    await it.idle();
    assert.deepEqual(
        bodies(it).map(({ basis }) => basis),
        ['DEFAULT', 'own-1'],
    );
    assert.equal(it.state().entries[0].itemId, null);
    assert.equal(it.find('#loadout-basis').value, 'own-1');
});

test('discarding shows the stored state and leaves nothing to ask about', async () => {
    const it = await openChanged();
    await it.type(it.quality('wing'), '7');
    await it.page.click(it.action('draft-drop'));
    await it.idle();
    assert.equal(it.state().entries[0].itemId, 'part-a');
    assert.equal(it.quality('wing').value, '');
    assert.equal(it.asksToLeave(), false);
    assert.equal(it.page.active, it.find('#loadout-shown'));
});

test('discarding that cannot read the stored state keeps the changes', async () => {
    const it = await openChanged({
        net: ({ method }) => ({ delay: 20, lost: method === 'GET' }),
    });
    await it.page.click(it.action('draft-drop'));
    await it.idle();
    assert.equal(it.state().entries[0].itemId, null);
    assert.equal(it.asksToLeave(), true);
});

test('discarding also drops an edit that is still under way', async () => {
    const it = await openChanged({ net: slowDrafts });
    await it.page.click(it.empty('wing'));
    await it.page.click(it.action('draft-drop'));
    await it.idle();
    assert.equal(it.state().entries[1].itemId, 'part-a');
    assert.equal(it.asksToLeave(), false);
});

test('an edit answered while the editor is rendered anew is kept', async () => {
    const it = openLoadoutPage({ net: slowDrafts });
    await it.page.click(it.empty('nose'));
    await hearPeer(it);
    assert.equal(it.state().entries[0].itemId, null);
    assert.equal(it.asksToLeave(), true);
});

test('an answer keeps exactly the disclosures open that were open', async () => {
    const it = openLoadoutPage({
        stored: (server) => (server.isUnfolded = false),
    });
    const opened = () =>
        it.page.document.querySelectorAll('#loadout-workspace details[open]').map(({ id }) => id);
    it.find('#loadout-part-values-gun').open = true;
    await it.page.choose(it.find('#loadout-paint-select'), 'red');
    await it.idle();
    assert.deepEqual(opened(), ['loadout-part-values-gun']);
    it.find('#loadout-slot-wing').open = true;
    await it.page.choose(it.find('#loadout-paint-select'), 'blue');
    await it.idle();
    assert.deepEqual(opened(), ['loadout-slot-wing', 'loadout-part-values-gun']);
});

test('a slot that joined a run stays open inside the opened run', async () => {
    const it = openLoadoutPage({
        stored: (server) => (server.isUnfolded = false),
    });
    it.find('#loadout-slot-nose').open = true;
    it.server.isRun = true;
    await it.page.choose(it.find('#loadout-paint-select'), 'red');
    await it.idle();
    assert.equal(it.find('#loadout-run-nose').open, true);
    assert.equal(it.find('#loadout-slot-nose').open, true);
    assert.equal(it.find('#loadout-slot-wing').open, false);
});

test('the focus returns to the disclosure it was in', async () => {
    const it = openLoadoutPage();
    await it.page.click(it.empty('nose'));
    await it.idle();
    assert.equal(it.page.active, it.find('#loadout-slot-nose summary'));
});
