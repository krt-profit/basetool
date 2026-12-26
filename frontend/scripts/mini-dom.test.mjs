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

/** Tests of the small document the node tests of page scripts draw into. */

import assert from 'node:assert/strict';
import test from 'node:test';
import { inspect } from 'node:util';
import { miniDocument } from './mini-dom.mjs';

/** Measures what a failed comparison prints of an element with some rows, on a page with as many. */
function printed(rows) {
    const list = `<ul>${'<li><b>x</b></li>'.repeat(rows)}</ul>`;
    const document = miniDocument(`<main>${list}</main><section id="part">${list}</section>`);
    const options = { depth: 1000, customInspect: false, maxArrayLength: Infinity };
    return inspect(document.getElementById('part'), options).length;
}

test('a failed comparison prints a few lines of an element, however large its page is', () => {
    assert.ok(printed(20) < 2 * printed(2));
});

test('two elements are never the same to a comparison, as it does not see what they hold', () => {
    const [one, other] = miniDocument('<b>x</b><b>y</b>').querySelectorAll('b');
    assert.notDeepEqual(one, other);
});

test('the data attributes of an element can be listed and copied', () => {
    const [row] = miniDocument('<b class="x" data-map-id="a" data-far="">x</b>').querySelectorAll(
        'b',
    );
    assert.deepEqual({ ...row.dataset }, { mapId: 'a', far: '' });
    assert.ok('mapId' in row.dataset);
    assert.ok(!('class' in row.dataset));
});
