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

/** Tests of the tab *Läden* (REQ-MAP-018): the shops, and the items of an open one page by page. */

import assert from 'node:assert/strict';
import vm from 'node:vm';
import { flattenModule } from './flatten-module.mjs';
import { TEXTS } from './starmap-dictionary.mjs';

/** The reads that wait for their answer. */
const reads = [];
const timers = [];
const context = vm.createContext({
    URLSearchParams,
    Intl,
    HTMLElement: class {},
    document: { activeElement: null, documentElement: { lang: 'de' } },
    window: {
        addEventListener() {},
        krtMapI18n: TEXTS,
        krtI18nText: (value) => value,
        setTimeout: (run) => timers.push(run),
        clearTimeout: () => timers.splice(0),
    },
    krtFetchStub: {
        getJson: (url) => new Promise((resolve, reject) => reads.push({ url, resolve, reject })),
    },
});
const { ShopsTab, HTMLElement } = vm.runInContext(
    `(() => { ${flattenModule('starmap/starmap-shops-tab.js', {
        '/js/kernel/krt-fetch.js': 'const krtFetch = krtFetchStub;',
    })}\nreturn { ShopsTab, HTMLElement }; })()`,
    context,
);

const rest = () => new Promise((resolve) => setImmediate(resolve));

/** An element of the page that knows its data attributes and what a search in it finds. */
class FakeElement extends HTMLElement {
    constructor(dataset = {}) {
        super();
        this.dataset = dataset;
        this.listeners = {};
        this.attributes = {};
        this.markup = '';
        this.scrollTop = 300;
    }

    set innerHTML(value) {
        this.markup = String(value);
    }

    addEventListener(type, listener) {
        this.listeners[type] = listener;
    }

    setAttribute(name, value) {
        this.attributes[name] = value;
    }

    contains() {
        return false;
    }

    querySelectorAll() {
        return [];
    }

    closest(selector) {
        return this.matches(selector) ? this : null;
    }

    matches(selector) {
        const [, wanted] = /="(.*)"/.exec(selector) ?? [];
        if (wanted) return this.dataset.more === wanted;
        const name = selector
            .slice('[data-'.length, -1)
            .replace(/-(\w)/g, (_m, c) => c.toUpperCase());
        return name in this.dataset;
    }
}

const SHOPS = {
    shops: [
        {
            id: 'arms',
            name: 'Arms <desk>',
            kind: 'PERSONAL_WEAPON',
            terminalKind: 'ITEM',
            itemCount: 1001,
        },
        { id: 'bar', name: 'Bar', kind: 'BAR', terminalKind: null, itemCount: 0 },
        { id: 'pumps', name: 'Pumps', kind: null, terminalKind: 'FUEL', itemCount: null },
        { id: 'service', name: 'Resupply', kind: null, itemCount: 0, shopCount: 7 },
    ],
};

/** Opens the shops of a place. */
async function openTab() {
    reads.length = 0;
    timers.length = 0;
    const said = [];
    const tab = new ShopsTab((text) => said.push(text));
    const body = new FakeElement();
    const region = new FakeElement();
    let renders = 0;
    const count = new FakeElement();
    body.querySelector = (selector) =>
        tab.opened ? (selector === '[data-shop-count]' ? count : region) : null;
    const again = () => {
        renders += 1;
        body.innerHTML = tab.render({}, SHOPS);
        tab.fill(body, SHOPS);
    };
    tab.bind(body, again);
    const read = tab.read('lorville');
    reads.shift().resolve(SHOPS);
    await read;
    again();
    return {
        tab,
        body,
        region,
        count,
        said,
        render: again,
        renders: () => renders,
        /** Presses a key in the search field and tells whether the tab took it. */
        key: (key, value) => {
            const field = new FakeElement({ shopSearch: '' });
            field.value = value;
            let taken = false;
            body.listeners.keydown({ key, target: field, preventDefault: () => (taken = true) });
            return { taken, value: field.value };
        },
        click: (dataset) => body.listeners.click({ target: new FakeElement(dataset) }),
        type: (value) => {
            const field = new FakeElement({ shopSearch: '' });
            field.value = value;
            body.listeners.input({ target: field });
        },
        answer: async (answer, index = 0) => {
            const [read] = reads.splice(index, 1);
            if (answer === null) read.reject(new Error('down'));
            else read.resolve(answer);
            await rest();
            return read.url;
        },
    };
}

const items = (count, from = 0) =>
    Array.from({ length: count }, (_none, i) => ({
        itemId: `item-${from + i}`,
        name: `Item ${from + i}`,
        buyPrice: 10,
        reportedAt: new Date(Date.now() - 172_800_000).toISOString(),
    }));

{
    const page = await openTab();
    const rows = page.body.markup.split('<li>').slice(1);
    assert.match(
        rows[0],
        /<button[^>]*data-shop-id="arms"[^]*Arms &lt;desk&gt;[^]*shopKind\.PERSONAL_WEAPON/,
    );
    assert.match(rows[0], /1\.001/);
    assert.doesNotMatch(rows[1], /<button|place-list__value/, 'a shop without items is only named');
    assert.match(rows[1], /shopKind\.BAR/);
    assert.match(rows[2], /shopKind\.FUEL\{0\}<\/span>/, 'a single shop has no number');
    assert.match(rows[3], /shopKind\.ITEM\{0\} · shop\.times7/, 'folded shops say how many');
    assert.doesNotMatch(rows[3], /<button/, 'and open nothing');
    assert.equal(page.tab.count({ shopCount: 3 }), 3);
}

{
    const page = await openTab();
    page.click({ shopId: 'arms' });
    assert.match(page.body.markup, /data-shop-search/);
    assert.equal(page.body.scrollTop, 0, 'a shop opens at its top');
    assert.match(page.region.markup, /details\.loading/);
    assert.equal(page.region.attributes['aria-busy'], 'true');
    assert.equal(
        await page.answer({ content: items(50), totalElements: 1001 }),
        '/starmap/places/shops/items?id=lorville&shopId=arms&query=&page=0',
    );
    assert.match(page.region.markup, /Item 49<[^]*data-more[^]*more951/);
    assert.match(page.region.markup, /auec10<[^]*vor 2 Tagen/);

    assert.deepEqual(page.said, ['shop.items1.001'], 'a screen reader hears the count alone');
    assert.doesNotMatch(page.body.markup, /aria-live/);
    assert.doesNotMatch(page.region.markup, /aria-disabled/);

    page.click({ more: 'items' });
    assert.match(page.region.markup, /Item 49</, 'what is there stays while more is read');
    assert.match(
        page.region.markup,
        /<button[^>]*aria-disabled="true" data-more="items"/,
        'the button stays as well',
    );
    page.click({ more: 'items' });
    assert.equal(reads.length, 1, 'and does nothing while it waits');
    assert.equal(
        await page.answer({ content: items(50, 50), totalElements: 1001 }),
        '/starmap/places/shops/items?id=lorville&shopId=arms&query=&page=1',
    );
    assert.match(page.region.markup, /Item 0<[^]*Item 99<[^]*more901/);
    assert.match(page.region.markup, /tabindex="-1" data-first-new="items"><[^<]*Item 50</);
    assert.equal(page.region.markup.match(/data-first-new/g).length, 1);
    assert.equal(page.said.length, 1, 'more items are not counted again');

    page.click({ more: 'items' });
    await page.answer(null);
    assert.match(page.region.markup, /Item 99<[^]*details\.failed[^]*data-more/);
    page.click({ more: 'items' });
    assert.match(await page.answer({ content: items(1, 100), totalElements: 101 }), /page=2$/);
    assert.doesNotMatch(page.region.markup, /data-more/, 'nothing is left');

    page.click({ shopBack: '', shopId: 'arms' });
    assert.match(page.body.markup, /data-shop-id="arms"/);
    assert.doesNotMatch(page.body.markup, /data-shop-search/);
}

{
    const page = await openTab();
    page.click({ shopId: 'arms' });
    await page.answer({ content: items(50), totalElements: 1001 });
    const frame = page.body.markup;
    page.type('a+b ');
    page.type('rifle & co ');
    assert.equal(timers.length, 1, 'a letter replaces the wait of the one before');
    timers.shift()();
    assert.equal(page.body.markup, frame, 'the search field is not written again');
    page.type('gone');
    timers.shift()();
    assert.equal(reads.length, 2);
    const late = page.answer({ content: items(3), totalElements: 3 }, 0);
    assert.match(await late, /query=rifle\+%26\+co&page=0$/);
    assert.match(page.region.markup, /Item 49</, 'an overtaken answer is dropped');
    await page.answer({ content: [], totalElements: 0 });
    assert.match(page.region.markup, /shop\.noHitsgone/);
    assert.equal(page.said.at(-1), 'shop.noHitsgone');
    page.type('one');
    timers.shift()();
    await page.answer({ content: items(1), totalElements: 1 });
    assert.equal(page.said.at(-1), 'shop.item{0}');

    page.type('late');
    assert.deepEqual(page.key('a', 'late'), { taken: false, value: 'late' });
    assert.deepEqual(page.key('Escape', 'late'), { taken: true, value: '' }, 'Escape clears it');
    assert.equal(timers.length, 0, 'what was typed is not searched any more');
    assert.match(await page.answer({ content: items(2), totalElements: 2 }), /query=&page=0$/);
    assert.deepEqual(
        page.key('Escape', ''),
        { taken: false, value: '' },
        'an empty field leaves Escape to the panel',
    );
}

{
    const page = await openTab();
    page.click({ shopId: 'arms' });
    await page.answer({
        content: [
            { name: 'Old', buyPrice: 5, sellPrice: 2.5, old: true },
            { name: 'Listed', buyPrice: null, sellPrice: null },
        ],
        totalElements: 2,
    });
    const rows = page.region.markup.split('<li>').slice(1);
    assert.match(rows[0], /auec5<[^]*trade\.sellauec2,50<[^]*shop\.oldage\.unknown/);
    assert.match(rows[1], /text-muted">shop\.unpriced/);
    assert.doesNotMatch(rows[1], /place-list__sub/);

    page.click({ shopBack: '', shopId: 'arms' });
    page.click({ shopId: 'arms' });
    const seen = page.renders();
    page.tab.read('elsewhere');
    await page.answer({ content: items(1), totalElements: 1 });
    assert.equal(page.renders(), seen, 'the items of a place that is left change nothing');
    assert.equal(page.tab.opened, null);
}

{
    const page = await openTab();
    page.click({ shopId: 'arms' });
    await page.answer({ content: items(50), totalElements: 60 });
    page.click({ more: 'items' });
    await page.answer({ content: items(10, 50), totalElements: 60 });
    assert.equal(page.count.textContent, 'shop.items1.001');
    const said = page.said.length;

    const again = page.tab.read('lorville', true);
    const [cheap, ...others] = items(50).reverse();
    assert.equal(await page.answer(SHOPS), '/starmap/places/shops?id=lorville');
    assert.match(
        await page.answer({ content: [{ ...cheap, buyPrice: 4 }, ...others], totalElements: 60 }),
        /page=0$/,
    );
    assert.match(await page.answer({ content: items(10, 50), totalElements: 60 }), /page=1$/);
    await again;
    page.render();
    const rows = page.region.markup.split('<li>').slice(1);
    assert.equal(rows.length, 60, 'as many items as before');
    assert.match(rows[0], /Item 0</);
    assert.match(rows[49], /Item 49<[^]*place-list__price is-updated">[^<]*4</);
    assert.equal(page.region.markup.match(/is-updated/g).length, 1);
    assert.equal(page.tab.opened, 'arms', 'the shop stays open');
    assert.equal(page.said.length, said);
}

{
    const page = await openTab();
    page.click({ shopId: 'arms' });
    await page.answer({ content: items(50), totalElements: 160 });
    const again = page.tab.read('lorville', true);
    await page.answer(SHOPS);
    page.click({ more: 'items' });
    const pressed = page.answer({ content: items(50, 50), totalElements: 160 }, 1);
    assert.match(await pressed, /page=1$/);
    assert.match(await page.answer({ content: items(50), totalElements: 160 }), /page=0$/);
    assert.match(await page.answer({ content: items(50, 50), totalElements: 160 }), /page=1$/);
    await again;
    page.render();
    assert.match(page.region.markup, /Item 99</, 'a page asked for meanwhile stays');

    const failing = page.tab.read('lorville', true);
    await page.answer(SHOPS);
    const failed = assert.rejects(failing, 'the tab hears that the items are the old ones');
    await page.answer(null);
    await failed;
    page.render();
    assert.equal(page.tab.opened, 'arms');
    assert.match(page.region.markup, /Item 99</, 'and they stay');
}
