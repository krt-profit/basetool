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
<div id="tableContainer"><div id="matrixScroll"><table id="matrixTable"><colgroup id="matrixColgroup"></colgroup>
<thead id="matrixHead"></thead><tbody id="matrixBody"></tbody></table></div></div>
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

/** Loads the page's script and waits for its first grid. */
async function open() {
    const document = miniDocument(PAGE);
    const MiniElement = document.body.constructor;
    const proto = MiniElement.prototype;
    proto.getBoundingClientRect = () => ({ left: 0, top: 0, bottom: 0, width: 0, height: 0 });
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
    const window = {
        testGrid: GRID,
        krtI18nText: (value) => value ?? '',
        addEventListener() {},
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
        document.querySelector(`tr[data-line="${line}"] td[data-col="${col}"]`);
    const at = () => {
        const { activeElement } = document;
        const line = activeElement.closest('tr')?.getAttribute('data-line');
        return `${line}:${activeElement.getAttribute('data-col')}`;
    };
    const press = (key) => document.activeElement.fire('keydown', { key });
    return { document, bubble, cell, at, press };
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
}

{
    const { document, bubble, cell, at, press } = await open();
    const stops = document.querySelectorAll('td[tabindex="0"]');
    assert.equal(stops.length, 1, 'the grid is one tab stop');
    assert.equal(cell(1, 0).getAttribute('tabindex'), '0');

    cell(1, 0).focus();
    assert.ok(bubble.matches('.is-open'), 'the focus opens the hint');
    assert.equal(bubble.textContent, 'Zuletzt: Verkauf 600, Einkauf 500');

    press('ArrowRight');
    assert.equal(at(), '1:1');
    assert.equal(document.querySelectorAll('td[tabindex="0"]').length, 1);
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

    cell(1, 0).focus();
    press('Escape');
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

console.log('materials-matrix: all assertions passed');
