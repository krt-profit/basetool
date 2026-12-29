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
 * Tests of what another part of the app adds to the starmap page (ADR-0483): its layer, its part of
 * panel, address and notes, and what the map does for it.
 */

import assert from 'node:assert/strict';
import { open } from './starmap-page-harness.mjs';

/** An extension that keeps a word in the address and hears of everything. */
function wordExtension() {
    const heard = { arrived: [], rendered: 0, moved: 0, measured: 0, retried: [], map: null };
    const state = { word: null, notes: [], heading: null };
    const start = (map) => {
        heard.map = map;
        map.addLayer({
            id: 'word',
            name: 'Word',
            order: 50,
            on: true,
            fixed: true,
            supply: () => ({
                badges: [{ on: 'lorville', text: 'W', state: 'planned', look: 'route' }],
            }),
        });
        return {
            arrive: (params) => {
                state.word = params.get('word');
                heard.arrived.push(state.word);
            },
            get address() {
                return state.word === null ? {} : { word: state.word };
            },
            get heading() {
                return state.heading;
            },
            get notes() {
                return state.notes;
            },
            retry: (what) => {
                heard.retried.push(what);
                return what === 'word';
            },
            moved: () => (heard.moved += 1),
            measured: () => (heard.measured += 1),
            render: () => (heard.rendered += 1),
        };
    };
    return { start, heard, state };
}

{
    const { start, heard, state } = wordExtension();
    const page = await open({ extensions: [start], address: '?object=lorville&word=hello' });
    assert.deepEqual(heard.arrived, ['hello'], 'it reads the address once at the start');
    assert.equal(heard.moved, 0, 'an object of the address is no step of the member');
    assert.ok(heard.rendered > 0);
    assert.match(page.visited.at(-1), /object=lorville/);
    assert.match(page.visited.at(-1), /word=hello/, 'its part of the address stays');
    assert.match(page.drawing.markup, />W</, 'its layer shows');

    state.heading = 'The word';
    await page.click('starmap-list', { mapId: 'sun' });
    assert.equal(heard.moved, 1);
    assert.equal(page.element('starmap-list-grip').textContent, 'The word');
    assert.match(page.visited.at(-1), /object=sun&.*word=hello/, 'a step keeps its part');

    state.word = 'other';
    await page.back();
    assert.deepEqual(heard.arrived, ['hello', 'hello'], 'it follows the member back');
    assert.match(page.visited.at(-1), /word=hello/);

    state.notes = [{ name: 'The word', retry: 'word', state: 'failed' }];
    heard.map.render();
    assert.match(page.element('starmap-alerts').markup, /data-map-retry="word"/);
    await page.click('starmap-alerts', { mapRetry: 'word' });
    assert.deepEqual(heard.retried, ['word']);
}

{
    const { start, heard } = wordExtension();
    const page = await open({ extensions: [start] });
    const { map } = heard;
    const visited = page.visited.length;
    assert.equal(map.complete(), true);
    map.enter('stanton');
    assert.equal(page.visited.length, visited, 'it enters a level without a step in the history');
    assert.equal(heard.moved, 0);
    map.show('Not there');
    assert.match(page.element('starmap-message').markup, /Not there/);
    map.open('lorville');
    assert.equal(heard.moved, 1, 'what the member chooses through it is a step');
    assert.doesNotMatch(page.element('starmap-message').markup, /Not there/);
    await page.click('starmap-measure-toggle', {});
    assert.equal(map.measuring(), true);
    assert.equal(heard.measured, 1, 'it hears that the member measures');
    map.endMeasuring();
    assert.equal(map.measuring(), false);
}

{
    const { start, heard } = wordExtension();
    await open({ extensions: [start] });
    const unread = heard.map.reading(
        () => new Promise(() => {}),
        () => {},
    );
    void unread.load();
    assert.equal(unread.isRunning, true);
    unread.rest();
    assert.equal(unread.isRunning, false, 'nobody waits for a reading that was given up');

    let states = 0;
    const reading = heard.map.reading(
        () => Promise.resolve('answer'),
        () => (states += 1),
    );
    await reading.load();
    assert.equal(reading.answer, 'answer', 'an extension reads like the map does');
    assert.equal(states, 2);
}
