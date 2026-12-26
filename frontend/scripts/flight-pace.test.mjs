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

/** Tests that the buttons of a convoy take one tap at a time (REQ-TRADE-156). */

import assert from 'node:assert/strict';
import test from 'node:test';
import { flight } from './flight-harness.mjs';
import { load } from './route-harness.mjs';

const { FlightPace } = load(['flight-pace'], ['FlightPace']);

/** The buttons of a stop and of a leg. */
const DONE = [{ act: 'on' }];
const FLYING = [{ act: 'back' }, { act: 'on' }];

/** A pace with timers the test runs. */
function pacing() {
    const timers = new Map();
    let handles = 0;
    const drawn = [];
    const pace = new FlightPace(
        {
            later: (run) => {
                handles += 1;
                timers.set(handles, run);
                return handles;
            },
            cancel: (handle) => timers.delete(handle),
        },
        () => drawn.push(pace.locked),
    );
    return { pace, timers, drawn };
}

test('a second write waits for the answer to the first', async () => {
    const { pace, drawn } = pacing();
    const { promise, resolve } = Promise.withResolvers();
    const first = pace.send('on', () => promise);
    assert.deepEqual(drawn, [true]);
    assert.equal(pace.sending, 'on');
    assert.equal(await pace.send('back', () => assert.fail('it is not sent')), null);
    resolve({ ok: true });
    assert.deepEqual(await first, { ok: true });
    assert.equal(pace.locked, false);
});

test('the buttons rest for a moment once they mean something else', () => {
    const { pace, timers, drawn } = pacing();
    const runAll = () => [...timers.values()].forEach((run) => run());
    pace.follow(flight(['a', 'b']), DONE);
    pace.follow(flight(['a', 'b'], { step: 1 }), FLYING);
    assert.equal(pace.locked, true);
    assert.equal(timers.size, 1);
    runAll();
    assert.deepEqual(drawn, [false]);
    timers.clear();

    pace.follow(flight(['a', 'b'], { step: 1 }), FLYING);
    pace.follow(flight(['a', 'b'], { step: 1 }), []);
    assert.equal(pace.locked, false, 'the same buttons and none are nothing new');
    pace.follow(flight(['a', 'b'], { step: 1 }), DONE);
    assert.equal(pace.locked, true, 'other buttons at the same step');
    runAll();
    pace.follow(flight(['a', 'b'], { step: 3 }), DONE);
    assert.equal(pace.locked, true, 'the same buttons at another step');
    runAll();
    pace.follow(flight(['a', 'b'], { step: 3, id: 'another' }), DONE);
    assert.equal(pace.locked, true, 'the same step of another flight');
});

test('a flight that is left draws nothing any more', () => {
    const { pace, timers } = pacing();
    pace.follow(flight(['a', 'b']), DONE);
    pace.leave();
    assert.equal(timers.size, 0);
    assert.equal(pace.locked, false);
});
