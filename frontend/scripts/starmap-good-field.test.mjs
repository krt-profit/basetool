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
 * Tests of the starmap's field for a commodity or item with the shipped combobox and search
 * (REQ-MAP-023): choosing, emptying, „Keine Ware", and what the list says while it searches.
 */

import assert from 'node:assert/strict';
import vm from 'node:vm';
import { addSelect, comboboxOf, FormElement, formPage } from './fake-form.mjs';
import { flattenModule } from './flatten-module.mjs';
import { TEXTS } from './starmap-dictionary.mjs';

const source = flattenModule('starmap/starmap-good-picker.js', {
    '/js/kernel/krt-fetch.js': 'const krtFetch = window.krtFetch;',
});

/** Opens the field and hands out what the page heard of it. */
function open(search) {
    const { document, window, getComputedStyle, form, elapse } = formPage();
    window.krtMapI18n = TEXTS;
    window.krtComboboxI18n = {
        noResults: 'no users',
        loading: 'searching',
        failed: 'search failed',
    };
    window.krtFetch = { getJson: search };
    const sides = ['BUY', 'SELL'].map(
        (value) => new FormElement('input', { value, checked: value === 'BUY' }),
    );
    const context = vm.createContext({
        document,
        window,
        getComputedStyle,
        Event,
        select: addSelect(form, 'good', 'Keine Ware'),
        sides: new FormElement('div', { querySelectorAll: () => sides }),
        chosen: [],
    });
    const { picker, chosen } = vm.runInContext(
        `(() => { ${source}
        const picker = new GoodPicker(select, sides, (good) => { chosen.push(good?.id ?? null); picker.show(good); });
        return { picker, chosen }; })()`,
        context,
    );
    return { picker, chosen, field: comboboxOf(form, 'good', elapse) };
}

const search = (url) =>
    Promise.resolve(
        url.startsWith('/catalog/')
            ? [{ id: 'g1', name: 'Gold' }]
            : [{ id: 'i1', name: 'Golden Rifle' }],
    );

{
    const { field, chosen } = open(search);
    await field.type('gol');
    assert.deepEqual(field.rows(), ['Gold', 'Golden Rifle']);
    field.choose('Gold');
    assert.deepEqual(chosen.splice(0).join(), 'g1');

    await field.type('');
    assert.equal(JSON.stringify(chosen.splice(0)), '[null]', 'an emptied field filters no more');

    await field.type('gol');
    field.choose('Golden Rifle');
    chosen.length = 0;
    await field.type('sil');
    assert.equal(chosen.length, 0, 'typing alone changes no filter');
    await field.open();
    field.choose('Keine Ware');
    assert.equal(JSON.stringify(chosen.splice(0)), '[null]');
    assert.equal(field.input.value, '');
}

{
    let settle = {};
    const { field } = open(() => new Promise((ok, fail) => (settle = { ok, fail })));
    await field.type('gol');
    assert.deepEqual(field.rows(), ['searching']);
    settle.fail(new Error('down'));
    await field.settle();
    assert.deepEqual(field.rows(), ['search failed'], 'a failure is never „no hits"');
}

{
    const { field } = open(() => Promise.resolve([]));
    await field.type('xyz');
    assert.deepEqual(field.rows(), ['noHits{0}'], 'the field finds goods, not users');
}
