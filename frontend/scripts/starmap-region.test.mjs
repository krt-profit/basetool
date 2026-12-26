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
 * Tests of the parts of the starmap page that follow its state (REQ-MAP-028): a part is written only
 * when it changed, and its fields show what the state says even when the markup stays.
 */

import assert from 'node:assert/strict';
import vm from 'node:vm';
import { flattenModule } from './flatten-module.mjs';

const source = flattenModule('starmap/starmap-region.js');
globalThis.window = globalThis;
globalThis.document = { activeElement: null };
const { updateRegion } = vm.runInThisContext(`(() => { ${source}\nreturn { updateRegion }; })()`);

/** A region with fields, which its markup would make. */
function regionOf(fields) {
    let writes = 0;
    return {
        set innerHTML(_value) {
            writes += 1;
        },
        set textContent(_value) {
            writes += 1;
        },
        writes: () => writes,
        querySelectorAll: () => fields,
    };
}

{
    const field = { type: 'checkbox', defaultChecked: true, checked: true };
    const region = regionOf([field]);
    assert.equal(updateRegion(region, 'a'), true);
    assert.equal(updateRegion(region, 'a'), false);
    assert.equal(region.writes(), 1, 'equal markup is written once');
    field.checked = false;
    assert.equal(updateRegion(region, 'a'), false);
    assert.equal(field.checked, true, 'a switch goes back to what the state says');
}

{
    const options = [
        { defaultSelected: false, selected: false },
        { defaultSelected: true, selected: false },
    ];
    const region = regionOf(options);
    updateRegion(region, 'b');
    updateRegion(region, 'b');
    assert.deepEqual(
        options.map(({ selected }) => selected),
        [false, true],
        'so does a list of options',
    );
}

console.log('ok - the parts of the starmap page');
