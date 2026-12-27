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
 * when it changed, its fields show what the state says even when the markup stays, a redraw never
 * puts the keyboard focus on a button that does something else than the one it was on, and it waits for
 * a press on the part (REQ-FE-038).
 */

import assert from 'node:assert/strict';
import vm from 'node:vm';
import { flattenModule } from './flatten-module.mjs';
import { miniDocument } from './mini-dom.mjs';

const source = flattenModule('starmap/starmap-region.js');
globalThis.window = globalThis;
/** What the page listens to on its window. */
const heard = {};
globalThis.addEventListener = (type, hear) => (heard[type] = hear);
globalThis.HTMLSelectElement = class {};
globalThis.Node = class {
    static [Symbol.hasInstance](value) {
        return value !== null && typeof value === 'object';
    }
};
globalThis.document = { activeElement: null };
const { updateRegion, krtHtml } = vm.runInThisContext(
    `(() => { ${source}\nreturn { updateRegion, krtHtml }; })()`,
);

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
        querySelectorAll: (selector) => (selector === '[data-map-tone]' ? [] : fields),
        contains: () => false,
    };
}

{
    const field = { type: 'checkbox', defaultChecked: true, checked: true };
    const region = regionOf([field]);
    updateRegion(region, 'a');
    updateRegion(region, 'a');
    assert.equal(region.writes(), 1, 'equal markup is written once');
    field.checked = false;
    updateRegion(region, 'a');
    assert.equal(region.writes(), 1);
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

/** Shows markup in a region, sets the focus on an entry and tells who has it after the next markup. */
function heirAfter(before, focused, after, { attributes = '', nameHeir = undefined } = {}) {
    const page = miniDocument(`<div id="region"${attributes}></div><button id="other">x</button>`);
    globalThis.document = page;
    const region = page.getElementById('region');
    updateRegion(region, before);
    (focused === null ? page.getElementById('other') : page.querySelector(focused)).focus();
    updateRegion(region, after, nameHeir && { nameHeir: () => page.querySelector(nameHeir) });
    const { activeElement } = page;
    return activeElement === region ? 'region' : activeElement;
}

/** Names an entry by its data values. */
const dataOf = (entry) => ({ ...entry.dataset });

const BACK = krtHtml`<button data-act="back" data-step="1">Back</button>`;
const ON = krtHtml`<button data-act="on" data-step="1">On</button>`;

{
    const list = krtHtml`<button data-map-id="sun">s</button><button data-map-id="hurston">h</button>`;
    const heir = heirAfter(list, '[data-map-id="hurston"]', krtHtml`<p>a</p>${list}`);
    assert.deepEqual(dataOf(heir), { mapId: 'hurston' }, 'the focus stays on the same entry');
}

{
    const heir = heirAfter(krtHtml`${BACK}${ON}`, '[data-act="on"]', krtHtml`<i>x</i>${BACK}${ON}`);
    assert.deepEqual(dataOf(heir), { act: 'on', step: '1' }, 'not on one that shares a value');
}

{
    const other = krtHtml`<button data-act="on" data-step="2">On</button>`;
    assert.equal(
        heirAfter(ON, '[data-act="on"]', krtHtml`${BACK}${other}`),
        'region',
        'an entry that is gone hands it to the region, where Enter does nothing',
    );
    const heir = heirAfter(ON, '[data-act="on"]', krtHtml`${BACK}<p tabindex="-1">x</p>`, {
        nameHeir: 'p',
    });
    assert.equal(heir.nodeName, 'P', 'else to the one its owner names');
}

{
    const link = krtHtml`<a href="/x">x</a>`;
    assert.equal(
        heirAfter(link, 'a', krtHtml`<p>a</p>${BACK}${link}`).getAttribute?.('href'),
        '/x',
        'a link without data is the one that leads to the same page',
    );
    assert.equal(
        heirAfter(link, 'a', krtHtml`${BACK}<a href="/y">x</a><p tabindex="-1">x</p>`),
        'region',
        'not one that leads elsewhere, nor anything else without data',
    );
}

{
    const links = (price, ...at) =>
        krtHtml`${at.map((shop) => krtHtml`<p>${shop} ${price}</p><a href="/iron" id="${shop}">iron</a>`)}`;
    const before = links(1, 'a', 'b', 'c');
    assert.equal(
        heirAfter(before, '#b', links(2, 'a', 'b', 'c')).id,
        'b',
        'of several equal entries the one in the same place among them keeps the focus',
    );
    assert.equal(heirAfter(before, '#c', links(2, 'a', 'b')).id, 'b', 'or the last one left');
}

{
    const heir = heirAfter(
        krtHtml`<button data-map-id="a">a</button>`,
        'button',
        krtHtml`<button data-map-id="b">b</button><button data-map-id="c" aria-current="true">c</button>`,
    );
    assert.deepEqual(
        dataOf(heir),
        { mapId: 'c' },
        'the current entry stands in for one that is gone',
    );
}

{
    const heir = heirAfter(
        krtHtml`<button data-shop-back="" data-shop-id="a">x</button>`,
        'button',
        krtHtml`<button data-shop-id="b">b</button><button data-shop-id="a">a</button>`,
    );
    assert.deepEqual(dataOf(heir), { shopId: 'a' }, 'the way back leads to the entry it is about');
    assert.equal(
        heirAfter(
            krtHtml`<button data-shop-id="a">a</button>`,
            'button',
            krtHtml`<button data-shop-back="" data-shop-id="a">x</button>`,
        ),
        'region',
        'opening an entry does not stand on the button that closes it',
    );
}

{
    const box = (checked) =>
        krtHtml`<input type="checkbox" data-map-layer="a"${checked ? krtHtml` checked` : ''}>`;
    const heir = heirAfter(box(false), 'input', box(true));
    assert.deepEqual(dataOf(heir), { mapLayer: 'a' }, 'a switch keeps it like a button');
}

{
    const title = krtHtml`<button data-close="">x</button><h2 tabindex="-1" data-title="">a</h2>`;
    const heir = heirAfter(title, 'h2', krtHtml`<p>a</p>${title}`);
    assert.equal(heir.nodeName, 'H2', 'so does a heading');
}

{
    const more = (waits) =>
        krtHtml`<button data-more="items"${waits ? krtHtml` aria-disabled="true"` : ''}>m</button>`;
    const first = (what) => krtHtml`<div tabindex="-1" data-first-new="${what}">r</div>`;
    const heirOf = (waits, after) => heirAfter(more(waits), 'button', after);
    assert.deepEqual(
        dataOf(heirOf(false, krtHtml`${first('items')}${more(false)}`)),
        { more: 'items' },
        'a button nobody pressed keeps the focus',
    );
    assert.deepEqual(
        dataOf(heirOf(true, krtHtml`${first('items')}${more(false)}`)),
        { firstNew: 'items' },
        'one that waited hands it to the first new row',
    );
    assert.deepEqual(
        dataOf(heirOf(true, krtHtml`${first('other')}${more(false)}`)),
        { more: 'items' },
        'or keeps it when the reading failed',
    );
    assert.equal(heirOf(true, krtHtml`<button data-map-id="a">a</button>`), 'region');
}

{
    const [before, after] = [BACK, krtHtml`${ON}`];
    assert.equal(heirAfter(before, null, after).id, 'other', 'a focus elsewhere is left alone');
    assert.equal(
        heirAfter(before, '#region', after, { attributes: ' tabindex="-1"' }),
        'region',
        'and one on the region itself stays there',
    );
    const current = krtHtml`<button aria-current="true" data-act="on">On</button>`;
    assert.equal(
        heirAfter(before, '#region', current, { attributes: ' tabindex="-1"' }),
        'region',
        'also beside a current entry',
    );
    assert.equal(heirAfter(before, 'button', krtHtml``).nodeName, 'BODY', 'nothing holds none');
}

/** Lets the timers and promises that are due run. */
const settle = (delay = 0) => new Promise((resolve) => setTimeout(resolve, delay));

/** A part with a button *Back* that is pressed, and what the part has shown since. */
function pressedRegion() {
    const page = miniDocument('<div id="region"></div><button id="other">x</button>');
    globalThis.document = page;
    const region = page.getElementById('region');
    updateRegion(region, BACK);
    const target = page.querySelector('[data-act="back"]');
    heard.pointerdown({ isPrimary: true, button: 0, target });
    const shown = [];
    const show = (markup, name) =>
        updateRegion(region, markup, { onShown: () => shown.push(name) });
    return { page, region, target, shown, show };
}

const release = () => heard.pointerup({ isPrimary: true });

{
    const { region, target, shown, show } = pressedRegion();
    show(ON, 'older');
    show(krtHtml`${ON}<p>new</p>`, 'newest');
    assert.ok(region.contains(target), 'a redraw leaves a pressed button where it is');
    assert.deepEqual(shown, [], 'and nothing acts on what is not shown');
    release();
    heard.click({ target });
    assert.ok(region.contains(target), 'its click finds it');
    await settle();
    assert.equal(region.textContent, 'Onnew', 'then the newest state shows');
    assert.deepEqual(shown, ['newest'], 'once');
}

{
    const { region, target, shown, show } = pressedRegion();
    show(ON, 'waits');
    release();
    heard.click({ target });
    show(krtHtml`<p>answer</p>`, 'answer');
    assert.equal(region.textContent, 'answer', 'what the click itself leads to shows at once');
    await settle();
    assert.equal(region.textContent, 'answer');
    assert.deepEqual(shown, ['answer'], 'and replaces the redraw that waited');
}

{
    const { region, shown, show } = pressedRegion();
    show(ON, 'on');
    show(BACK, 'back');
    release();
    await settle(150);
    assert.equal(region.textContent, 'Back', 'a press without a click ends the wait as well');
    assert.deepEqual(shown, ['back'], 'also with the markup that is there');
}

{
    const { page, region, show } = pressedRegion();
    heard.pointercancel({ isPrimary: true });
    await settle();
    heard.pointerdown({ isPrimary: true, button: 0, target: page.getElementById('other') });
    show(ON, 'on');
    assert.equal(region.textContent, 'On', 'a press elsewhere holds nothing');
    release();
    await settle(150);
}

{
    const { region, target, show } = pressedRegion();
    release();
    heard.click({ target });
    await settle();
    heard.compositionstart({ target });
    show(ON, 'on');
    assert.equal(region.textContent, 'Back', 'text an input method composes waits like a press');
    heard.compositionend();
    await settle();
    assert.equal(region.textContent, 'On');
}

console.log('ok - the parts of the starmap page');
