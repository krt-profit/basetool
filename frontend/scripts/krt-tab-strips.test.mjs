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
 * Regression tests for the tab strips: the current tab is scrolled into view when the page opens
 * and when a swap brings a strip in, and a tab wider than its strip shows its beginning
 * (REQ-UI-009).
 */

import assert from 'node:assert/strict';
import vm from 'node:vm';
import { flattenModule } from './flatten-module.mjs';

const PADDING = 12;

class HTMLElement {}

/**
 * A strip of tabs 200 px wide whose tabs move with its scroll position.
 *
 * @param {number[]} widths the width of each tab
 * @param {number} current the index of the current tab
 * @returns {HTMLElement} the fake strip
 */
function strip(widths, current) {
    const element = new HTMLElement();
    element.clientWidth = 200;
    element.scrollWidth = 2 * PADDING + widths.reduce((sum, width) => sum + width, 0);
    element.position = 0;
    Object.defineProperty(element, 'scrollLeft', {
        get: () => element.position,
        set: (left) => {
            element.position = Math.min(
                Math.max(left, 0),
                element.scrollWidth - element.clientWidth,
            );
        },
    });
    element.getBoundingClientRect = () => ({ left: 50, right: 250, width: 200 });
    let start = PADDING;
    element.children = widths.map((width) => {
        const tab = new HTMLElement();
        const offset = start;
        start += width;
        tab.parentElement = element;
        tab.getBoundingClientRect = () => {
            const left = 50 + offset - element.position;
            return { left, right: left + width, width };
        };
        return tab;
    });
    element.current = element.children[current];
    return element;
}

/**
 * A document or container that holds strips.
 *
 * @param {HTMLElement[]} strips the strips
 * @returns {{querySelectorAll(selector: string): HTMLElement[]}} the fake root
 */
function root(strips) {
    return { querySelectorAll: () => strips.map((it) => it.current) };
}

/**
 * Opens a page with the given strips.
 *
 * @param {HTMLElement[]} strips the strips of the page
 * @returns {(container: object) => void} announces a swap of a container
 */
function open(strips) {
    let swapped = () => {};
    const context = vm.createContext({
        HTMLElement,
        getComputedStyle: () => ({ paddingInlineStart: `${PADDING}px` }),
        document: {
            ...root(strips),
            addEventListener(type, fn) {
                assert.equal(type, 'krt:swapped');
                swapped = fn;
            },
        },
    });
    vm.runInContext(`${flattenModule('kernel/krt-tab-strips.js')}\nrevealCurrentTabs();`, context);
    return (container) => swapped({ detail: { container } });
}

/** @param {HTMLElement} it the strip whose current tab must be visible as a whole */
function assertInside(it) {
    const tab = it.current.getBoundingClientRect();
    assert.ok(tab.left >= 50 && tab.right <= 250, `tab from ${tab.left} to ${tab.right}`);
}

const opened = strip([100, 100, 100, 100], 3);
const swap = open([opened]);
assertInside(opened);

const brought = strip([100, 100, 100, 100], 1);
brought.current = brought.children[2];
swap(root([brought]));
assertInside(brought);

const wide = strip([100, 100, 600], 2);
swap(root([wide]));
assert.equal(wide.current.getBoundingClientRect().left, 50 + PADDING);

const visible = strip([100, 80, 100], 0);
swap(root([visible]));
assert.equal(visible.position, 0);

swap(null);

console.log('krt-tab-strips: all assertions passed');
