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
 * Regression tests for the price matrix (REQ-UI-014): the cells show the price the tool computes
 * with, the rings and the spread follow it, the last reported price stands in the cell's hint, and
 * the keyboard reaches every cell.
 */

import assert from 'node:assert/strict';
import vm from 'node:vm';
import { linkModules } from './flatten-module.mjs';
import { miniDocument } from './mini-dom.mjs';

const SOURCE = linkModules('catalogue/materials-matrix.js', {
    '/js/kernel/krt-fetch.js':
        'export const krtFetch = { getJson: () => Promise.resolve(window.testGrid) };',
    '/js/kernel/krt-localised-name.js': 'export function localisedName(name) { return name; }',
});

const PAGE = `
<div id="matrixConfig" data-data-url="/data" data-label-material="Material"
     data-label-unsorted="Unsortiert" data-label-spread="Spanne"
     data-label-last-both="Zuletzt: Verkauf {0}, Einkauf {1}"
     data-label-last-sell="Zuletzt: Verkauf {0}" data-label-last-buy="Zuletzt: Einkauf {0}"></div>
<div id="matrixResult" aria-busy="true"><div id="tableContainer"><div id="matrixScroll" class="scroller"><table id="matrixTable"><colgroup id="matrixColgroup"></colgroup>
<thead id="matrixHead"></thead><tbody id="matrixBody"></tbody></table></div></div></div>
<div id="matrixCellHint" class="scu-hint__bubble"></div>`;

const TERMINALS = ['A', 'B', 'C'].map((name) => ({ name, starSystemName: 'Stanton' }));

/** A row whose cells are given as `[terminal, average or last sale, last sale, purchase, last purchase]`. */
function row(materialName, ...cells) {
    const prices = {};
    for (const [terminal, priceSell, lastPriceSell, priceBuy = null, lastPriceBuy = null] of cells)
        prices[terminal] = { priceSell, lastPriceSell, priceBuy, lastPriceBuy };
    return { materialName, prices };
}

const GRID = {
    terminals: TERMINALS,
    groups: [
        {
            kind: 'Metal',
            rows: [
                row('Agricium', ['A', 540, 600, 520, 500], ['B', 555, 560, 505, 510]),
                row('Gold', ['A', 90, 90], ['C', null, null, 70, 80]),
            ],
        },
        { kind: 'Gas', rows: [row('Hydrogen', ['C', 12, 11])] },
    ],
};

/** Enough rows to scroll beyond the drawn part. */
const LONG_GRID = {
    terminals: TERMINALS,
    groups: [
        {
            kind: 'Metal',
            rows: Array.from({ length: 60 }, (_, i) =>
                row(`Ore ${i}`, ['A', 100 + i, 90 + i], ['B', 200, 200], ['C', 300, 300]),
            ),
        },
    ],
};

/** The layout: the sizes of the visible part of the table, its head and its cells, in pixels. */
const VIEW = { width: 260, height: 300 };
const HEAD = { width: 100, height: 80 };
const CELL = { width: 100, height: 52 };

/**
 * Lays an element of the table out by its line, its column, how high a line is and how far the table
 * is scrolled.
 */
function boxOf(element, scroller, lineHeight) {
    const box = (left, top, width, height) => ({
        left,
        top,
        width,
        height,
        right: left + width,
        bottom: top + height,
    });
    if (element === scroller) return box(0, 0, VIEW.width, VIEW.height);
    if (element.matches('.mtx-corner')) return box(0, 0, HEAD.width, HEAD.height);
    const line = Number(element.closest('tr')?.getAttribute('data-line') ?? 0);
    const col = Number(element.getAttribute('data-col') ?? -1);
    const top = HEAD.height + line * lineHeight - scroller.scrollTop;
    return col < 0
        ? box(0, top, HEAD.width, lineHeight)
        : box(HEAD.width + col * CELL.width - scroller.scrollLeft, top, CELL.width, lineHeight);
}

/** Loads the page's script and waits for its first grid. */
async function open(grid = GRID, lineHeight = CELL.height) {
    const document = miniDocument(PAGE);
    const MiniElement = document.body.constructor;
    const proto = MiniElement.prototype;
    const scroller = document.getElementById('matrixScroll');
    Object.assign(scroller, {
        scrollTop: 0,
        clientWidth: VIEW.width,
        clientHeight: VIEW.height,
    });
    proto.getBoundingClientRect = function boxOfThis() {
        return boxOf(this, scroller, lineHeight);
    };
    const shown = [];
    proto.scrollIntoView = function showThis(how) {
        shown.push({ cell: this, how });
    };
    const focus = proto.plainFocus ?? proto.focus;
    proto.plainFocus = focus;
    proto.focus = function focusAndTell() {
        focus.call(this);
        this.fire('focusin');
    };
    const bubble = document.getElementById('matrixCellHint');
    bubble.style.setProperty = () => {};
    document.documentElement.clientWidth = 1000;
    document.documentElement.clientHeight = 800;
    document.getElementsByClassName = () => [];
    const heard = [];
    const window = {
        testGrid: grid,
        krtI18nText: (value) => value ?? '',
        addEventListener: (type, hear) => type === 'scroll' && heard.push(hear),
        requestAnimationFrame: (draw) => draw(),
    };
    const context = vm.createContext({
        document,
        window,
        CSS: { escape: (value) => value },
        Element: MiniElement,
        HTMLElement: MiniElement,
        localStorage: { getItem: () => null, setItem() {} },
        Intl,
        console,
    });
    vm.runInContext(SOURCE, context);
    await new Promise((resolve) => setImmediate(resolve));
    const cell = (line, col) =>
        document.querySelector(`tr[data-line="${line}"] [data-col="${col}"]`);
    const at = () => {
        const { activeElement } = document;
        const line = activeElement.closest('tr')?.getAttribute('data-line');
        return `${line}:${activeElement.getAttribute('data-col')}`;
    };
    const press = (key) => document.activeElement.fire('keydown', { key });
    /** Scrolls the table as a wheel does. */
    const scroll = (top, left = 0) => {
        scroller.scrollTop = top;
        scroller.scrollLeft = left;
        heard.forEach((hear) => hear());
        scroller.fire('scroll');
    };
    return { document, bubble, cell, at, press, scroll, shown };
}

const textOf = (element, selector) => element.querySelector(selector)?.textContent ?? null;

{
    const { document, cell } = await open();
    assert.equal(textOf(cell(1, 0), '.price-sell'), '+540', 'the cell shows the average');
    assert.equal(textOf(cell(1, 0), '.price-buy'), '−520');
    assert.equal(
        textOf(cell(1, 0), '.mtx-last'),
        'Zuletzt: Verkauf 600, Einkauf 500',
        'the hint names the last reported prices',
    );
    assert.equal(textOf(cell(2, 0), '.mtx-last'), 'Zuletzt: Verkauf 90');
    assert.equal(textOf(cell(2, 2), '.mtx-last'), 'Zuletzt: Einkauf 80');
    assert.equal(textOf(cell(2, 1), '.mtx-last'), null, 'an untraded cell has no hint');

    assert.ok(cell(1, 1).matches('.is-best-sell'), 'the ring follows the average');
    assert.ok(!cell(1, 0).matches('.is-best-sell'), 'not the higher last price');
    assert.ok(cell(1, 1).matches('.is-best-buy'));
    assert.ok(!cell(1, 0).matches('.is-best-buy'));
    assert.equal(textOf(cell(1, 0).parentNode, '.mtx-spread'), 'Spanne 50');
    assert.equal(document.getElementById('matrixTable').getAttribute('aria-rowcount'), '7');
    assert.equal(cell(1, 0).parentNode.getAttribute('aria-rowindex'), '4');
    assert.deepEqual(
        document.querySelectorAll('thead tr').map((line) => line.getAttribute('aria-rowindex')),
        ['1', '2'],
        'the head counts as well',
    );
    const name = document.querySelector('tr[data-line="1"] th');
    assert.equal(name.getAttribute('scope'), 'row', 'the material heads its row');
    assert.equal(textOf(name, '.mtx-name__text'), 'Agricium');
}

{
    const { document, bubble, cell, at, press } = await open();
    const stops = document.querySelectorAll('[tabindex="0"]');
    assert.equal(stops.length, 1, 'the grid is one tab stop');
    assert.equal(cell(1, 0).getAttribute('tabindex'), '0');

    cell(1, 0).focus();
    assert.ok(bubble.matches('.is-open'), 'the focus opens the hint');
    assert.equal(bubble.textContent, 'Zuletzt: Verkauf 600, Einkauf 500');

    press('ArrowRight');
    assert.equal(at(), '1:1');
    assert.equal(document.querySelectorAll('[tabindex="0"]').length, 1);
    press('End');
    assert.equal(at(), '1:2');
    assert.ok(!bubble.matches('.is-open'), 'an untraded cell shows no hint');
    press('ArrowRight');
    assert.equal(at(), '1:2', 'the last terminal is the edge');
    press('ArrowDown');
    press('ArrowDown');
    assert.equal(at(), '4:2', 'the category head is passed over');
    press('ArrowDown');
    assert.equal(at(), '4:2', 'the last row is the edge');
    press('PageUp');
    assert.equal(at(), '1:2', 'a page key stops at the first row');
    press('PageDown');
    assert.equal(at(), '4:2');
    press('Home');
    assert.equal(at(), '4:0');
    press('ArrowLeft');
    assert.equal(at(), '4:-1', 'the keys reach the name of the material');
    press('ArrowLeft');
    assert.equal(at(), '4:-1', 'which is the edge');
    press('ArrowUp');
    assert.equal(at(), '2:-1', 'and move from name to name');
    press('ArrowRight');
    assert.equal(at(), '2:0');

    cell(1, 0).focus();
    document.dispatchEvent({ type: 'keydown', key: 'Escape' });
    assert.ok(!bubble.matches('.is-open'), 'Escape closes the hint');
    assert.equal(at(), '1:0', 'and keeps the focus');
}

{
    const { document, bubble, cell } = await open();
    cell(1, 1).querySelector('.price-sell').fire('mouseover');
    assert.equal(bubble.textContent, 'Zuletzt: Verkauf 560, Einkauf 510', 'hovering explains too');
    document.getElementById('matrixBody').fire('mouseleave');
    assert.ok(!bubble.matches('.is-open'));

    const rests = { clientX: 40, clientY: 90 };
    cell(1, 1).fire('mouseover', rests);
    cell(1, 0).focus();
    cell(2, 2).fire('mouseover', rests);
    assert.equal(
        bubble.textContent,
        'Zuletzt: Verkauf 600, Einkauf 500',
        'a cell scrolled under the resting pointer leaves the hint with the focus',
    );
    cell(2, 2).fire('mouseover', { clientX: 41, clientY: 90 });
    assert.equal(bubble.textContent, 'Zuletzt: Einkauf 80', 'a moved pointer takes it over');

    cell(2, 0).focus();
    document.querySelector('tr[data-kind="Gas"] .mtx-kind-toggle').fire('click');
    assert.ok(
        document.activeElement.matches('.mtx-kind-toggle'),
        'the pressed head keeps the focus',
    );
    assert.equal(cell(2, 0).getAttribute('tabindex'), '0', 'a new drawing keeps the tab stop');
}

{
    const { document, cell, press, shown } = await open();
    cell(1, 0).focus();
    assert.deepEqual(shown, [], 'a click moves nothing');
    press('ArrowRight');
    assert.equal(shown.length, 1, 'a cell that is only partly in sight is scrolled in');
    assert.equal(shown[0].cell, document.activeElement);
    assert.deepEqual({ ...shown[0].how }, { block: 'nearest', inline: 'nearest' });
    cell(1, 1).fire('keyup', { key: 'Tab' });
    assert.equal(shown.length, 2, 'so is the cell the Tab key came to');
}

{
    const { document, bubble, cell, at, press, scroll } = await open(LONG_GRID);
    cell(3, 1).focus();
    assert.ok(bubble.matches('.is-open'));
    scroll(4 * CELL.height);
    assert.ok(!bubble.matches('.is-open'), 'the hint closes under the head of the table');
    assert.equal(at(), '3:1', 'and the cell keeps the focus');
    scroll(0);
    assert.ok(bubble.matches('.is-open'), 'it comes back with its cell');
    scroll(0, 200);
    assert.ok(!bubble.matches('.is-open'), 'it closes behind the names as well');

    scroll(40 * CELL.height);
    assert.equal(at(), '40:1', 'the focus goes to the first row in sight when its row is gone');
    assert.ok(!bubble.matches('.is-open'), 'without a hint nobody asked for');
    assert.equal(document.querySelectorAll('[tabindex="0"]').length, 1);
    press('ArrowDown');
    assert.equal(at(), '41:1', 'and the keys go on from there');
}

{
    const { document, scroll } = await open(LONG_GRID);
    scroll(30 * CELL.height);
    const stop = document.querySelector('[tabindex="0"]');
    assert.equal(stop.closest('tr').getAttribute('data-line'), '30', 'the tab stop is in sight');
    assert.ok(!document.activeElement.matches('[data-col]'), 'the focus stays where it was');
}

{
    const { document, bubble, cell } = await open();
    cell(1, 1).fire('mouseover', { clientX: 1, clientY: 1 });
    assert.ok(bubble.matches('.is-open'));
    document.dispatchEvent({ type: 'keydown', key: 'Escape' });
    assert.ok(!bubble.matches('.is-open'), 'Escape closes a hovered hint too');
}

{
    const lineHeight = 65.6;
    const { document, cell, scroll, at } = await open(LONG_GRID, lineHeight);
    const spacers = () =>
        document
            .querySelectorAll('[data-krtm-height]')
            .map((spacer) => Number(spacer.getAttribute('data-krtm-height')));
    const drawn = () => document.querySelectorAll('tr[data-line], tr.row-kind').length;
    cell(1, 0).focus();
    scroll(40 * lineHeight);
    assert.equal(at(), '40:0', 'the lines are counted with their real height');
    const [above, below] = spacers();
    assert.ok(Math.abs(above + below + (drawn() - 61) * lineHeight) < 0.01, 'to the fraction');
}

{
    let answer;
    const { document } = await open(new Promise((resolve) => (answer = resolve)));
    const busy = () => document.getElementById('matrixResult').getAttribute('aria-busy');
    assert.equal(busy(), 'true', 'the table is marked while it is read');
    answer(GRID);
    await new Promise((resolve) => setImmediate(resolve));
    assert.equal(busy(), 'false');
    const failed = Promise.reject(new Error('down'));
    const { document: page } = await open(failed);
    assert.equal(page.getElementById('matrixResult').getAttribute('aria-busy'), 'false');
}

console.log('materials-matrix: all assertions passed');
