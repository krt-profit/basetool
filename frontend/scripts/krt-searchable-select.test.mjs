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

/** Tests of the combobox (REQ-FE-016): what a listener of its `change` event finds chosen. */

import assert from 'node:assert/strict';
import vm from 'node:vm';
import { addSelect, comboboxOf, formPage } from './fake-form.mjs';
import { flattenModule } from './flatten-module.mjs';

const source = flattenModule('kernel/krt-searchable-select.js');

/** Turns a select into the shipped combobox and hands out what its listeners heard. */
function open(config) {
    const { document, window, getComputedStyle, form, elapse } = formPage();
    const select = addSelect(form, 'pick', 'None');
    vm.runInNewContext(`(() => { ${source}\nkrtSearchableSelect(select, config); })()`, {
        document,
        window,
        getComputedStyle,
        Event,
        select,
        config: { noResultsText: 'nothing', loadingText: 'searching', ...config },
    });
    const field = comboboxOf(form, 'pick', elapse);
    const heard = [];
    field.hidden.addEventListener('change', () => {
        heard.push([field.hidden.value, field.hidden.krtCombobox.selection().value]);
    });
    return { field, heard };
}

const FOUND = [
    { value: 'g1', label: 'Gold' },
    { value: 's1', label: 'Silver' },
];

{
    const { field, heard } = open({ remoteSource: async () => FOUND });
    await field.type('Go');
    assert.deepEqual(field.rows(), ['Gold', 'Silver']);
    field.choose('Gold');
    assert.deepEqual(heard.splice(0), [['g1', 'g1']]);

    await field.type('');
    assert.deepEqual(heard.splice(0), [['', '']], 'an emptied field has no choice any more');

    await field.type('Go');
    field.choose('Gold');
    heard.length = 0;
    await field.type('Si');
    assert.deepEqual(heard.splice(0), [['', 'g1']], 'while typing the last choice is still held');
    await field.type('');
    assert.deepEqual(heard.splice(0), [['', '']], 'typed first and emptied then');

    await field.type('Go');
    field.choose('Gold');
    await field.type('Si');
    heard.length = 0;
    await field.open();
    assert.deepEqual(field.rows(), ['None', 'Gold', 'Silver']);
    field.choose('None');
    assert.deepEqual(heard.splice(0), [['', '']], 'the row for none is heard after typing as well');
    assert.equal(field.input.value, '');

    await field.type('Go');
    field.choose('Gold');
    await field.type('Si');
    heard.length = 0;
    const escape = field.press('Escape');
    assert.equal(escape.defaultPrevented, true, 'an open list takes the key');
    assert.deepEqual(heard.splice(0), [['g1', 'g1']]);
    assert.equal(field.press('Escape').defaultPrevented, false, 'a closed one leaves it');
}

{
    const { field, heard } = open({ remoteSource: async () => FOUND, explicitChoice: true });
    await field.type('Go');
    field.choose('Gold');
    heard.length = 0;
    await field.type('Gold');
    assert.deepEqual(heard, [['', '']], 'where only a click chooses, typing takes the choice away');
}

{
    let answer = () => {};
    const { field } = open({
        remoteSource: () => new Promise((_ok, fail) => (answer = fail)),
        failedText: 'failed',
    });
    await field.type('Go');
    assert.deepEqual(field.rows(), ['searching']);
    answer(new Error('down'));
    await field.settle();
    assert.deepEqual(field.rows(), ['failed'], 'a failed search is no empty one');
    await field.open();
    answer(new Error('down'));
    await field.settle();
    assert.deepEqual(field.rows(), ['None', 'failed'], 'and leaves the way to choose nothing');
}

{
    const { field } = open({ remoteSource: () => Promise.reject(new Error('down')) });
    await field.type('Go');
    assert.deepEqual(field.rows(), ['nothing'], 'without a text of its own');
}
