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

/** Tests of what keeps an open starmap current: reads, rooms, changed systems and rows. */

import assert from 'node:assert/strict';
import vm from 'node:vm';
import { flattenModule } from './flatten-module.mjs';

const timers = new Map();
const rooms = new Map();
let nextTimer = 1;
const context = vm.createContext({
    window: {
        krtMapI18n: new Proxy({}, { get: (_target, key) => String(key) }),
        krtI18nText: (value) => value,
        setTimeout: (run, wait) => {
            timers.set(nextTimer, { run, wait });
            return nextTimer++;
        },
        clearTimeout: (id) => timers.delete(id),
        liveSync: { subscribe: (topic, handlers) => rooms.set(topic, handlers) },
    },
});
const load = (module, name) =>
    vm.runInContext(
        `(() => { ${flattenModule(`starmap/${module}.js`, {
            '/js/kernel/krt-live-sync.js': 'const krtLiveSync = window.liveSync;',
        })}\nreturn ${name}; })()`,
        context,
    );
const MapRead = load('starmap-read', 'MapRead');
const joinRoom = load('starmap-live-rooms', 'joinRoom');
const MapUpdates = load('starmap-updates', 'MapUpdates');
const LiveRows = load('starmap-live-rows', 'LiveRows');

const rest = () => new Promise((resolve) => setImmediate(resolve));

/** Runs every timer that waits. */
function elapse() {
    const due = [...timers.values()];
    timers.clear();
    due.forEach(({ run }) => run());
}

{
    const reads = [];
    const read = new MapRead(
        () => new Promise((resolve, reject) => reads.push({ resolve, reject })),
        () => {},
    );
    read.load();
    read.again();
    read.again();
    assert.equal(reads.length, 1);
    reads[0].resolve('old');
    await rest();
    assert.equal(reads.length, 2, 'a change during a read is read once after it');
    reads[1].reject(Object.assign(new Error('slow down'), { status: 429, retryAfter: 7 }));
    await rest();
    assert.equal(read.answer, 'old');
    read.again();
    assert.equal(reads.length, 2, 'a change does not go around a refusal');
    assert.deepEqual(
        [...timers.values()].map(({ wait }) => wait),
        [7_000],
    );
    elapse();
    assert.equal(reads.length, 3);
    read.again();
    read.rest();
    reads[2].resolve('new');
    await rest();
    assert.equal(reads.length, 3, 'what nobody needs is not read again');

    const refusal = Object.assign(new Error('slow down'), { status: 429, retryAfter: 7 });
    read.load();
    reads[3].reject(refusal);
    await rest();
    read.load();
    assert.equal(reads.length, 4, 'nobody goes around a refusal');
    elapse();
    assert.equal(reads.length, 5, 'it is read when the refusal ends');

    read.rest();
    reads[4].reject(refusal);
    await rest();
    elapse();
    assert.equal(reads.length, 5, 'a refusal nobody waits for is not tried again');
    read.load();
    assert.equal(reads.length, 6);

    reads[5].reject(refusal);
    await rest();
    read.rest();
    read.load();
    assert.equal(reads.length, 6, 'who comes back waits for the end of the refusal');
    elapse();
    assert.equal(reads.length, 7);
}

{
    const heard = [];
    joinRoom('catalogue', {
        catalogue: () => heard.push('prices'),
        starmap: () => heard.push('map'),
    });
    const room = rooms.get('catalogue');
    room.onChanged(['loaners', 'toString']);
    assert.equal(timers.size, 0, 'a section the map does not show reads nothing');
    room.onChanged(['catalogue']);
    room.onChanged(['catalogue', 'starmap']);
    assert.equal(timers.size, 1);
    const [{ wait }] = timers.values();
    assert.ok(wait >= 1_500 && wait <= 3_000, 'peers do not read at the same moment');
    assert.deepEqual(heard, []);
    elapse();
    assert.deepEqual(heard, ['prices', 'map'], 'a burst is read once');
    room.onResync();
    elapse();
    assert.equal(heard.length, 4, 'a lost connection reads everything');
}

{
    const known = new Map([
        ['stanton', 'a'],
        ['pyro', null],
    ]);
    const system = (id, checksum) => ({ id, checksum });
    let systems = [system('stanton', 'a'), system('pyro', 'z')];
    const read = [];
    const applied = [];
    const updates = new MapUpdates({
        readOverview: () => Promise.resolve({ systems }),
        readSystem: (id) => {
            read.push(id);
            return Promise.resolve({ id });
        },
        known: () => known,
        onState: () => {},
        onApply: (overview, changed) => applied.push([overview.systems.length, changed.length]),
    });
    updates.look();
    await rest();
    assert.equal(updates.waiting, false, 'a system that still loads brings its changes itself');
    systems = [system('stanton', 'a'), system('pyro', 'z'), system('nyx', 'n')];
    updates.look();
    await rest();
    assert.equal(updates.waiting, true, 'a new system is a change');
    updates.apply();
    assert.equal(updates.waiting, false, 'the hint goes while it is read');
    await rest();
    assert.deepEqual([read, applied], [['nyx'], [[3, 1]]]);
    known.set('nyx', 'n');
    assert.equal(updates.waiting, false);
    systems = [system('pyro', 'z'), system('nyx', 'n')];
    updates.look();
    await rest();
    assert.equal(updates.waiting, true, 'so is one that is gone');
}

{
    const known = new Map([['stanton', 'a']]);
    let stored = 'b';
    const answers = [];
    const updates = new MapUpdates({
        readOverview: () => Promise.resolve({ systems: [{ id: 'stanton', checksum: stored }] }),
        readSystem: (id) => {
            const checksum = stored;
            return new Promise((resolve) => answers.push(() => resolve({ id, checksum })));
        },
        known: () => known,
        onState: () => {},
        onApply: (_overview, [system]) => known.set(system.id, system.checksum),
    });
    updates.look();
    await rest();
    updates.apply();
    await rest();
    stored = 'c';
    updates.look();
    await rest();
    answers[0]();
    await rest();
    assert.equal(known.get('stanton'), 'b');
    assert.equal(updates.waiting, true, 'a change during the swap is not lost');
    updates.apply();
    await rest();
    answers[1]();
    await rest();
    assert.equal(known.get('stanton'), 'c');
    assert.equal(updates.waiting, false);
}

{
    let settled = 0;
    const rows = new LiveRows(() => (settled += 1));
    const arrange = (...list) =>
        [
            ...rows.arrange(
                list,
                ([id]) => id,
                ([, price, amount]) => [price, amount],
            ),
        ].map(({ row: [id], changed }) => `${id}${changed.map(Number).join('')}`);
    assert.deepEqual(arrange(['a', 1, 1], ['b', 2, 2]), ['a', 'b']);
    assert.deepEqual(arrange(['c', 1, 1], ['b', 2, 3], ['a', 1, 1]), ['a', 'b01', 'c']);
    assert.deepEqual(arrange(['c', 1, 1], ['b', 9, 3], ['a', 1, 1]), ['a', 'b11', 'c']);
    assert.equal(timers.size, 1, 'the last change counts');
    elapse();
    assert.equal(settled, 1);
    assert.deepEqual(arrange(['b', 9, 3], ['c', 1, 1]), ['b', 'c'], 'what is gone leaves');
    rows.forget();
    assert.deepEqual(
        arrange(['c', 5, 1], ['b', 9, 3]),
        ['c', 'b'],
        'opened anew it is sorted anew',
    );
}
