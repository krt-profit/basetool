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
 * Regression tests for the loadout page of one ship (REQ-LOADOUT-027): what the name dialog does
 * after a refused save, when the focus moves above the editor, and the heading of a ship whose type
 * changed. The page's scripts are the real ones; the browser and the server are modelled.
 */

import assert from 'node:assert/strict';
import test from 'node:test';
import { focused, openLoadoutPage } from './loadout-page.mjs';

/** Opens the name dialog on the loadout and types a name. */
async function openNaming(options) {
    const it = openLoadoutPage(options);
    await it.menu('label');
    it.page.active.select();
    for (const char of 'Neu') await it.page.key(char);
    return it;
}

async function save(it) {
    await it.page.click(it.submit('loadout-label-form'));
    await it.idle();
}

/** Names the loadout as another page would. */
function nameElsewhere({ server }, name) {
    const loadout = server.loadouts.get('l1');
    loadout.name = name;
    loadout.labelVersion += 1;
}

test('the delete dialog names the missions with that choice, and none without', async () => {
    const it = openLoadoutPage({
        stored: (server) => (server.loadouts.get('l1').missions = 'Aurora, Borealis'),
    });
    await it.menu('delete');
    assert.equal(it.find('[data-delete-missions]').hidden, false);
    assert.equal(it.find('[data-delete-mission-names]').textContent, 'Aurora, Borealis');
    await it.page.escape();
    await it.page.click(it.tab('l2'));
    await it.idle();
    await it.menu('delete');
    assert.equal(it.find('[data-delete-missions]').hidden, true);
});

test('a stale save shows what is stored and takes over its counter', async () => {
    const it = await openNaming();
    nameElsewhere(it, 'Geleitschutz');
    await save(it);
    assert.equal(it.find('[data-stored-label]').hidden, false);
    assert.equal(it.find('[data-stored-name]').textContent, 'Geleitschutz');
    assert.equal(it.find('#loadout-name').value, 'Neu');
    await save(it);
    assert.equal(it.server.loadouts.get('l1').name, 'Neu');
    assert.deepEqual(it.dialogs(), []);
});

test('the refusal is handled only once the counter is fresh', async () => {
    const it = await openNaming({
        net: ({ method }) => ({ delay: method === 'GET' ? 1000 : 20 }),
    });
    nameElsewhere(it, 'Geleitschutz');
    await it.page.click(it.submit('loadout-label-form'));
    await it.page.clock.pass(100);
    assert.equal(it.submit('loadout-label-form').disabled, true);
    await it.idle();
    assert.equal(it.submit('loadout-label-form').disabled, false);
});

test('a stale save whose refresh fails names nothing as stored', async () => {
    const it = await openNaming({
        net: ({ method }) => ({ delay: 20, lost: method === 'GET' }),
    });
    nameElsewhere(it, 'Geleitschutz');
    await save(it);
    assert.equal(it.find('[data-stored-label]').hidden, true);
    assert.equal(it.dialogs()[0].id, 'loadout-label-modal');
    assert.equal(it.errors().includes('conflict'), false);
});

test('a loadout that can no longer be named closes the dialog and says why', async () => {
    const it = await openNaming();
    nameElsewhere(it, 'Geleitschutz');
    const loadout = it.server.loadouts.get('l1');
    const { handle } = it.server;
    it.server.handle = (method, ...rest) => {
        if (method === 'GET') it.server.loadouts.delete(loadout.id);
        return handle.call(it.server, method, ...rest);
    };
    await save(it);
    assert.deepEqual(it.dialogs(), []);
    assert.deepEqual(it.errors(), ['conflict']);
});

test('a refusal whose dialog the member closed is told', async () => {
    const it = await openNaming({
        net: ({ method }) => ({ delay: method === 'PUT' ? 1000 : 20 }),
    });
    nameElsewhere(it, 'Geleitschutz');
    await it.page.click(it.submit('loadout-label-form'));
    await it.page.escape();
    await it.idle();
    assert.deepEqual(it.dialogs(), []);
    assert.deepEqual(it.errors(), ['conflict']);
});

test('the focus moves above the editor only when another loadout is shown', async () => {
    let lost = true;
    const it = openLoadoutPage({
        net: ({ method }) => ({ delay: 20, lost: method === 'GET' && lost }),
    });
    await it.page.click(it.tab('l2'));
    await it.idle();
    assert.equal(it.shown(), 'l1');
    focused(it, it.tab('l2'));
    lost = false;
    await it.page.click(it.tab('l2'));
    await it.idle();
    assert.equal(it.shown(), 'l2');
    focused(it, it.find('#loadout-shown'));
    assert.equal(it.page.active.textContent, 'Name l2');
});

test('a press on the tab already on view keeps the focus on it', async () => {
    const it = openLoadoutPage({ net: () => ({ delay: 20 }) });
    await it.page.click(it.tab('l1'));
    await it.idle();
    assert.equal(it.shown(), 'l1');
    focused(it, it.tab('l1'));
});

test('a loadout that cannot be shown after a copy leaves the address', async () => {
    const it = openLoadoutPage({ net: ({ method }) => ({ delay: 20, lost: method === 'GET' }) });
    const before = it.page.location.href;
    await it.menu('copy');
    await it.type(it.find('#loadout-name'), 'Kopie');
    await save(it);
    assert.equal(it.shown(), 'l1');
    assert.equal(it.page.location.href, before);
});

test('activating another loadout right after an edit keeps the edit', async () => {
    const it = openLoadoutPage({
        loadout: 'l2',
        net: ({ url }) => ({ delay: url.endsWith('/draft') ? 1000 : 20 }),
    });
    await it.type(it.quality('nose'), '700');
    await it.page.click(it.action('activate'));
    await it.idle();
    assert.equal(it.shown(), 'l2');
    assert.equal(it.state().entries[0].quality, 700);
    assert.equal(it.server.active.loadoutId, 'l2');
});

test('a tab pressed right after an edit asks and never takes the edit along', async () => {
    const it = openLoadoutPage({
        net: ({ url }) => ({ delay: url.endsWith('/draft') ? 1000 : 20 }),
    });
    await it.type(it.quality('nose'), '700');
    await it.page.click(it.tab('l2'));
    await it.idle();
    assert.equal(it.dialogs()[0]?.id, 'unsaved-changes-modal');
    assert.equal(it.shown(), 'l1');
    assert.equal(it.state().entries[0].quality, 700);
});

test('an edit outlives a rendering whose answer is lost', async () => {
    let lost = false;
    const it = openLoadoutPage({
        net: ({ url }) => ({ delay: 20, lost: lost && url.endsWith('/draft') }),
    });
    await it.type(it.quality('nose'), '700');
    await it.page.tabTo(it.tab('l2'));
    await it.idle();
    lost = true;
    it.page.window.peerChanged(['loadouts']);
    await it.idle();
    assert.equal(it.state().entries[0].quality, 700);
    assert.equal(it.asksToLeave(), true);
});

test('the heading follows the ship type of a swapped editor', async () => {
    const it = openLoadoutPage();
    it.server.heading = 'Arrow';
    it.page.window.peerChanged(['loadouts']);
    await it.idle();
    assert.equal(it.find('.page-title h1').textContent, 'Arrow');
});
