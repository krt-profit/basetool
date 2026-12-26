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
 * Tests of the map symbols a script puts behind place names (REQ-MAP-034): a redrawn place never
 * keeps the link to another object, a long list is read in parts, and a late answer writes nothing
 * into a place that names another object by then.
 */

import assert from 'node:assert/strict';
import { test } from 'node:test';
import vm from 'node:vm';
import { flattenModule } from './flatten-module.mjs';

const STUBS = {
    '/js/kernel/krt-fetch.js': 'const krtFetch = { getJson: (url) => __read(url) };',
};
const SYMBOL = { tab: 'trade', label: 'Show {0} on the map' };

/** A place in a list; it keeps its content when a redraw names another object. */
class Place {
    constructor(id, name = id) {
        this.dataset = { mapObject: id, mapName: name };
        this.content = '';
        this.writes = 0;
    }

    set innerHTML(markup) {
        this.content = String(markup);
        this.writes++;
    }

    set textContent(text) {
        this.content = text;
        this.writes++;
    }

    hasChildNodes() {
        return this.content !== '';
    }

    redraw(id) {
        this.dataset = { mapObject: id, mapName: id };
    }

    /** @returns {string | null} the object the symbol leads to, or null without a symbol */
    leadsTo() {
        return /\?object=([^&]*)&amp;tab=trade"/.exec(this.content)?.[1] ?? null;
    }
}

/**
 * Loads the module.
 *
 * @param {(ids: string[]) => Promise<string[]>} answer which of the asked objects the map shows
 * @returns {{ fn: (name: string) => Function, show: (places: Place[]) => Promise<void>, reads: string[][] }}
 *     its functions, a call for a list of places, and the ids of each read
 */
function load(answer) {
    /** @type {string[][]} */
    const reads = [];
    const context = vm.createContext({
        URLSearchParams,
        window: {},
        __read: (/** @type {string} */ url) => {
            const ids = new URL(url, 'https://map.test').searchParams.getAll('id');
            reads.push(ids);
            return answer(ids);
        },
    });
    vm.runInContext(flattenModule('kernel/krt-map-symbols.js', STUBS), context);
    const fn = (/** @type {string} */ name) => vm.runInContext(name, context);
    const show = (/** @type {Place[]} */ places) =>
        fn('showMapSymbols')({ querySelectorAll: () => places }, SYMBOL);
    return { fn, show, reads };
}

const leads = (/** @type {Place[]} */ places) => places.map((place) => place.leadsTo());

test('a redrawn place loses the link to its former object before the map answers', async () => {
    let answer = Promise.resolve(['a', 'b']);
    const page = load(() => answer);
    const places = [new Place('a'), new Place('b')];
    await page.show(places);
    assert.deepEqual(leads(places), ['a', 'b']);

    places[0].redraw('hidden');
    answer = new Promise((resolve) => setImmediate(() => resolve(['b'])));
    const shown = page.show(places);
    assert.deepEqual(leads(places), [null, 'b'], 'only the former object loses its symbol at once');
    await shown;
    assert.deepEqual(leads(places), [null, 'b']);
});

test('a place the map no longer shows, or a silent map, leaves no symbol', async () => {
    const answers = [['a', 'b'], ['b'], null];
    const page = load(() => {
        const next = answers.shift();
        return next ? Promise.resolve(next) : Promise.reject(new Error('down'));
    });
    const places = [new Place('a'), new Place('b')];
    await page.show(places);
    await page.show(places);
    assert.deepEqual(leads(places), [null, 'b'], 'the object became hidden');
    await page.show(places);
    assert.deepEqual(leads(places), [null, null], 'the map did not answer');
});

test('a symbol that is right already is not written again', async () => {
    const page = load((ids) => Promise.resolve(ids));
    const place = new Place('a');
    await page.show([place]);
    await page.show([place]);
    assert.equal(place.writes, 1, 'the focus on the link stays');

    place.dataset.mapName = 'Renamed';
    await page.show([place]);
    assert.match(place.content, /Show Renamed on the map/);

    place.textContent = '';
    await page.show([place]);
    assert.equal(place.leadsTo(), 'a', 'a place a redraw emptied gets its symbol again');
});

test('a late answer writes nothing into a place that names another object by then', async () => {
    /** @type {((ids: string[]) => void)[]} */
    const pending = [];
    const page = load(() => new Promise((resolve) => pending.push(resolve)));
    const place = new Place('a');
    const first = page.show([place]);
    place.redraw('b');
    pending[0](['a', 'b']);
    await first;
    assert.equal(place.leadsTo(), null, 'the answer was for another object');

    const older = page.show([place]);
    const newer = page.show([place]);
    pending[2](['b']);
    await newer;
    pending[1]([]);
    await older;
    assert.equal(place.leadsTo(), 'b', 'the last read decides');
});

test('a place that names another object while the map is read loses its symbol', async () => {
    /** @type {((ids: string[]) => void)[]} */
    const pending = [];
    const page = load(() => new Promise((resolve) => pending.push(resolve)));
    const place = new Place('a');
    const first = page.show([place]);
    pending[0](['a']);
    await first;

    const second = page.show([place]);
    place.redraw('b');
    pending[1](['a', 'b']);
    await second;
    assert.equal(place.leadsTo(), null, 'the link to the former object is gone');
});

test('more objects than one read takes are asked for in parts that fail on their own', async () => {
    const page = load((ids) =>
        ids.includes('p-150') ? Promise.reject(new Error('down')) : Promise.resolve(ids),
    );
    const places = Array.from({ length: 250 }, (_, at) => new Place(`p-${at}`));
    await page.show([...places, new Place('p-0')]);

    assert.deepEqual(
        page.reads.map((ids) => ids.length),
        [100, 100, 50],
    );
    assert.equal(new Set(page.reads.flat()).size, 250, 'each object is asked for once');
    assert.equal(places[99].leadsTo(), 'p-99');
    assert.equal(places[100].leadsTo(), null);
    assert.equal(places[249].leadsTo(), 'p-249');
});

test('the room for a symbol stands without the name, and a name carries its room', async () => {
    const page = load(() => Promise.resolve([]));
    const room = String(page.fn('mapRoom')('Port <1>', 'o-1'));
    assert.equal(room, '<span data-map-object="o-1" data-map-name="Port &lt;1&gt;"></span>');
    assert.equal(
        String(page.fn('mapName')('Port <1>', 'o-1')),
        `<span class="place-name">Port &lt;1&gt;${room}</span>`,
    );
    assert.equal(String(page.fn('mapName')('Port', null)), 'Port');
});
