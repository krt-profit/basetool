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

/** Tests of the edit steps of a tab (REQ-TRADE-049, REQ-TRADE-050). */

import assert from 'node:assert/strict';
import test from 'node:test';
import { load } from './route-harness.mjs';

const { RouteHistory } = load(['route-history'], ['RouteHistory']);

const step = (id) => ({ job: { id }, what: 'step.remove', how: 'replan' });
const ids = (history) => [history.current()?.job.id ?? null, history.at, history.length];

test('undo and redo walk the steps without asking for anything', () => {
    const history = new RouteHistory(50);
    history.add(step('a'));
    history.add(step('b'));

    assert.deepEqual(ids(history), ['b', 2, 2]);
    history.undo();
    assert.deepEqual(ids(history), ['a', 1, 2]);
    history.undo();
    assert.deepEqual(ids(history), [null, 0, 2]);
    assert.equal(history.canUndo(), false);
    history.undo();
    history.redo();
    history.redo();
    history.redo();
    assert.deepEqual(ids(history), ['b', 2, 2]);
    assert.equal(history.canRedo(), false);
});

test('a new step after an undo drops the undone ones', () => {
    const history = new RouteHistory(50);
    ['a', 'b', 'c'].forEach((id) => history.add(step(id)));
    history.undo();
    history.undo();
    history.add(step('d'));

    assert.deepEqual(ids(history), ['d', 2, 2]);
    history.undo();
    assert.equal(history.current().job.id, 'a');
});

test('the oldest step drops out over the limit, and undo ends at the oldest kept one', () => {
    const history = new RouteHistory(2);
    ['a', 'b'].forEach((id) => history.add(step(id)));
    assert.equal(history.dropped, 0);
    history.add(step('c'));

    assert.deepEqual([history.dropped, history.at, history.length], [1, 3, 3]);
    history.undo();
    history.undo();
    assert.deepEqual(ids(history), ['b', 2, 3]);
    assert.equal(history.canUndo(), false);
});

test('restoring the computed route is a step that undo takes back', () => {
    const history = new RouteHistory(50);
    history.add(step('a'));
    history.add({ job: null, what: 'restore', how: 'none' });

    assert.deepEqual([history.current().job, history.at, history.isEdited()], [null, 2, false]);
    history.undo();
    assert.equal(history.current().job.id, 'a');
    assert.equal(history.isEdited(), true);
});

test('a history survives the storage of the tab', () => {
    const history = new RouteHistory(2);
    ['a', 'b', 'c'].forEach((id) => history.add(step(id)));
    history.undo();
    const read = RouteHistory.from(JSON.parse(JSON.stringify(history)), 2);

    assert.deepEqual(ids(read), ids(history));
    assert.equal(read.dropped, 1);
    assert.deepEqual(ids(RouteHistory.from({ steps: 'none' }, 2)), [null, 0, 0]);
});
