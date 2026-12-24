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

/** Tests of the tab *Bestand* (REQ-MAP-020): its blocks, its rows and long sections page by page. */

import assert from 'node:assert/strict';
import vm from 'node:vm';
import { flattenModule } from './flatten-module.mjs';

/** The reads that wait for their answer. */
const reads = [];
const context = vm.createContext({
    Intl,
    HTMLElement: class {},
    document: { documentElement: { lang: 'de' } },
    window: {
        krtMapI18n: new Proxy({}, { get: (_target, key) => `${String(key)}{0}` }),
        krtI18nText: (value) => value,
    },
    krtFetchStub: {
        getJson: (url) => new Promise((resolve, reject) => reads.push({ url, resolve, reject })),
    },
});
const { StockTab, HTMLElement } = vm.runInContext(
    `(() => { ${flattenModule('starmap/starmap-stock-tab.js', {
        '/js/kernel/krt-fetch.js': 'const krtFetch = krtFetchStub;',
    })}\nreturn { StockTab, HTMLElement }; })()`,
    context,
);

const rest = () => new Promise((resolve) => setImmediate(resolve));

/** Answers the oldest read, or lets it fail. */
async function answer(value) {
    const { url, resolve, reject } = reads.shift();
    if (value === null) reject(new Error('down'));
    else resolve(value);
    await rest();
    return url;
}

const row = (name, extra = {}) => ({ name, amount: 1, unit: 'PIECE', ...extra });
const section = (id, rows, extra = {}) => ({
    section: id,
    block: id.startsWith('OWN') ? 'OWN' : 'UNIT',
    allUnits: false,
    entries: rows.length,
    totalRows: rows.length,
    rows,
    ...extra,
});

/** Reads a stock and renders it. */
async function show(tab, stock, place = 'lorville') {
    const read = tab.read(place);
    await answer(stock);
    return String(tab.render({ id: place }, await read));
}

{
    const tab = new StockTab();
    const markup = await show(tab, {
        entries: 5,
        sections: [
            section('OWN_LAGER', [row('Gold', { amount: 107.125, unit: 'SCU' })], {
                entries: 1234,
            }),
            section('OWN_SHIPS', [{ name: 'Hull <C>', detail: 'MISC' }]),
            section('OWN_REFINERY_ORDERS', [
                { name: 'Tin', state: 'READY' },
                {
                    name: '',
                    state: 'RUNNING',
                    dueAt: new Date(Date.now() + 2.5 * 3_600_000).toISOString(),
                },
            ]),
            section(
                'UNIT_LAGER',
                [
                    row('Gold', { amount: 150, unit: 'SCU', ownAmount: 100, orgUnit: 'IRI' }),
                    row('Gold', { amount: 20, unit: 'SCU', orgUnit: 'SKB' }),
                ],
                { allUnits: true },
            ),
        ],
    });
    const [, own, unit] = markup.split('<h3');
    assert.match(own, /stock\.mine[^]*stock\.OWN_LAGER[^]*tab-count">1\.234</);
    assert.match(own, /Gold<[^]*unit\.SCU107,125</);
    assert.match(own, /Hull &lt;C&gt;<[^]*MISC/);
    assert.match(own, /Tin<[^]*stock\.ready[^]*stock\.order[^]*stock\.runningin 2 Std/);
    assert.match(unit, /stock\.allUnits/);
    assert.match(
        unit,
        /IRI · stock\.ownstock\.unit\.SCU100<[^]*unit\.SCU150[^]*SKB<[^]*unit\.SCU20/,
    );
    assert.match(
        own,
        /href="[^"]*inventory\?storage=my&amp;locationIds=lorville">stock\.OWN_LAGER/,
    );
    assert.match(
        unit,
        /href="[^"]*inventory\?storage=all&amp;locationIds=lorville">stock\.UNIT_LAGER/,
    );
    assert.doesNotMatch(markup, /data-more/);
    const pages = {
        OWN_INVENTORY: 'personal-inventory\\?locationId=lorville',
        OWN_SHIPS: 'hangar\\?locationId=lorville',
        OWN_REFINERY_ORDERS: 'refinery-orders\\?locationId=lorville&amp;onlyMine=true',
        UNIT_REFINERY_ORDERS: 'refinery-orders\\?locationId=lorville',
    };
    for (const [id, page] of Object.entries(pages)) {
        const one = await show(new StockTab(), { entries: 1, sections: [section(id, [row('A')])] });
        assert.match(one, new RegExp(`href="[^"]*${page}">stock\\.${id}`));
    }
    assert.equal(tab.count({}, null), 0);
    assert.equal(tab.count({}, { entries: 5 }), 5);

    const pinned = await show(tab, {
        entries: 1,
        sections: [section('UNIT_LAGER', [row('Gold', { orgUnit: 'IRI' })])],
    });
    assert.match(pinned, /stock\.oneUnitIRI/);

    const alone = await show(tab, { entries: 1, sections: [section('OWN_LAGER', [row('Gold')])] });
    assert.match(alone, /stock\.mine/);
    assert.doesNotMatch(alone, /stock\.(oneUnit|allUnits)/, 'without a unit there is no block');

    assert.doesNotMatch(pinned, /place-list__sub/, 'the heading names the unit already');
}

{
    const tab = new StockTab();
    const page = (from) => Array.from({ length: 20 }, (_none, i) => row(`Item ${from + i}`));
    const long = (from) => section('OWN_INVENTORY', page(from), { entries: 45, totalRows: 45 });
    const stock = { entries: 45, sections: [long(0)] };
    let renders = 0;
    let listen = (_event) => {};
    tab.bind({ addEventListener: (_type, listener) => (listen = listener) }, () => (renders += 1));
    const more = () => {
        const button = new HTMLElement();
        button.dataset = { more: 'OWN_INVENTORY' };
        button.closest = () => button;
        listen({ target: button });
    };
    assert.match(await show(tab, stock), /Item 19<[^]*data-more="OWN_INVENTORY"[^]*more25/);

    more();
    assert.match(String(tab.render({ id: 'lorville' }, stock)), /Item 19<[^]*details\.loading/);
    assert.equal(await answer(long(20)), '/starmap/places/lorville/stock/OWN_INVENTORY?page=1');
    assert.equal(renders, 2);
    assert.match(String(tab.render({ id: 'lorville' }, stock)), /Item 0<[^]*Item 39<[^]*more5/);
    more();
    await answer(null);
    assert.match(
        String(tab.render({ id: 'lorville' }, stock)),
        /Item 39<[^]*details\.failed[^]*data-more/,
    );

    const again = tab.read('lorville');
    await answer(stock);
    assert.equal(await answer(long(20)), '/starmap/places/lorville/stock/OWN_INVENTORY?page=1');
    await again;
    assert.match(
        String(tab.render({ id: 'lorville' }, stock)),
        /Item 39</,
        'a new read keeps what was opened',
    );

    const late = tab.read('lorville');
    const next = tab.read('orison');
    const [first, second] = reads.splice(0);
    second.resolve({ entries: 1, sections: [section('OWN_INVENTORY', [row('Lamp')])] });
    const orison = await next;
    first.resolve({ entries: 1, sections: [section('OWN_INVENTORY', [row('Late')])] });
    await late;
    assert.match(
        String(tab.render({ id: 'orison' }, orison)),
        /Lamp/,
        'a late answer changes nothing',
    );

    const elsewhere = tab.read('orison');
    await answer(stock);
    await elsewhere;
    assert.equal(reads.length, 0, 'another place starts with its first rows');
}
