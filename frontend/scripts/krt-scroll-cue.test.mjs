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
 * Tests of the faded edges of what scrolls (REQ-UI-009): the marks follow the scroll position, the size
 * of the row or column and of its parts, and parts that come and go, also in a row that a fragment
 * swap brings in.
 */

import assert from 'node:assert/strict';
import vm from 'node:vm';
import { flattenModule } from './flatten-module.mjs';

const source = flattenModule('kernel/krt-scroll-cue.js');

/** An element whose parts together are wider than itself or not. */
class Row {
    constructor(selector, clientWidth, parts) {
        Object.assign(this, { selector, clientWidth, scrollLeft: 0, listeners: {} });
        this.children = parts.map((width) => ({ width, closest: () => this }));
        this.classes = new Set();
        this.classList = {
            toggle: (name, on) => (on ? this.classes.add(name) : this.classes.delete(name)),
        };
    }

    get scrollWidth() {
        return Math.max(
            this.clientWidth,
            this.children.reduce((sum, { width }) => sum + width, 0),
        );
    }

    closest() {
        return this;
    }

    matches(selector) {
        return selector.split(', ').includes(this.selector);
    }

    addEventListener(type, listen) {
        assert.equal(this.listeners[type], undefined, 'a row keeps its one listener');
        this.listeners[type] = listen;
    }

    scrollTo(left) {
        this.scrollLeft = left;
        this.listeners.scroll();
    }

    /** The clipped edges in the order start, end. */
    edges() {
        return ['is-clipped-start', 'is-clipped-end'].filter((name) => this.classes.has(name));
    }
}

/** A row turned upright: its parts together are higher than itself or not. */
class Column extends Row {
    get clientHeight() {
        return 300;
    }

    get scrollHeight() {
        return this.children.reduce((sum, { height }) => sum + height, 0);
    }

    scrollDown(top) {
        this.scrollTop = top;
        this.listeners.scroll();
    }
}

/** The document, or a container, that holds rows. */
function root(rows) {
    return {
        querySelectorAll: (selector) => rows.filter((row) => row.matches(selector)),
    };
}

/** Starts the cues over rows and tells their observers what the browser would. */
function start(rows) {
    const sized = new Set();
    const changed = new Map();
    let measure;
    let swapped;
    const context = vm.createContext({
        HTMLElement: Row,
        Element: Object,
        document: {
            ...root(rows),
            addEventListener(type, listen) {
                assert.equal(type, 'krt:swapped');
                swapped = listen;
            },
        },
        ResizeObserver: class {
            constructor(run) {
                measure = run;
            }

            observe(target) {
                sized.add(target);
            }

            unobserve(target) {
                sized.delete(target);
            }
        },
        MutationObserver: class {
            constructor(run) {
                this.run = run;
            }

            observe(target, options) {
                assert.equal(options.childList, true);
                changed.set(target, this.run);
            }
        },
    });
    vm.runInContext(`(() => { ${source}\ninitScrollCues(); })()`, context);
    return {
        sized,
        /** Announces that a container, or none, got new content. */
        swap: (container) => swapped({ detail: { container } }),
        /** Gives a part of a row, or the row itself, another size. */
        resize: (target) => sized.has(target) && measure([{ target }]),
        /** Renders the parts of a row anew. */
        replace: (row, widths) => {
            const removedNodes = row.children;
            row.children = widths.map((width) => ({ width, closest: () => row }));
            const addedNodes = row.children;
            changed.get(row)([{ target: row, removedNodes, addedNodes }]);
        },
    };
}

const [CLIPPED_START, CLIPPED_END] = ['is-clipped-start', 'is-clipped-end'];

for (const selector of ['.tab-nav', '.map-top__row--chips']) {
    const row = new Row(selector, 300, [200, 200]);
    const page = start([row]);
    assert.deepEqual(row.edges(), [CLIPPED_END], `${selector} at its start`);
    row.scrollTo(50);
    assert.deepEqual(row.edges(), [CLIPPED_START, CLIPPED_END], `${selector} in between`);
    row.scrollTo(100);
    assert.deepEqual(row.edges(), [CLIPPED_START], `${selector} at its end`);

    row.scrollLeft = 0;
    row.children[1].width = 50;
    page.resize(row.children[1]);
    assert.deepEqual(row.edges(), [], `${selector} with a narrower part`);
    row.clientWidth = 200;
    page.resize(row);
    assert.deepEqual(row.edges(), [CLIPPED_END], `${selector} on a narrower page`);
}

{
    const row = new Row('.map-top__row--chips', 300, []);
    const page = start([row]);
    assert.deepEqual(row.edges(), []);
    page.replace(row, [200, 200]);
    assert.deepEqual(row.edges(), [CLIPPED_END], 'parts that came are seen');
    const [first] = row.children;
    first.width = 20;
    page.resize(first);
    assert.deepEqual(row.edges(), [], 'and followed when they change their size');
    page.replace(row, [50]);
    assert.equal(page.sized.size, 2, 'parts that left are let go');
}

{
    const page = start([]);
    const row = new Row('.tab-nav', 300, [200, 200]);
    page.swap(root([row]));
    assert.deepEqual(row.edges(), [CLIPPED_END], 'a row that a swap brings in is marked');
    row.scrollTo(100);
    assert.deepEqual(row.edges(), [CLIPPED_START], 'and followed');
    page.swap(root([row]));
    page.swap(null);
}

{
    const page = start([]);
    const column = new Column('.measure', 300, [300, 300]);
    for (const part of column.children) part.height = 200;
    column.scrollTop = 0;
    page.swap(root([column]));
    assert.deepEqual(column.edges(), [CLIPPED_END], 'a column that a swap brings in is marked');
    column.scrollDown(100);
    assert.deepEqual(column.edges(), [CLIPPED_START], 'and followed downwards');
}

for (const name of ['.measure', '.map-section']) {
    const column = new Column(name, 300, [300, 300]);
    column.scrollTop = 0;
    for (const part of column.children) part.height = 200;
    const page = start([column]);
    assert.deepEqual(column.edges(), [CLIPPED_END], 'a column fades at its lower edge');
    column.scrollDown(50);
    assert.deepEqual(column.edges(), [CLIPPED_START, CLIPPED_END]);
    column.scrollDown(100);
    assert.deepEqual(column.edges(), [CLIPPED_START], 'and at its upper one');
    column.scrollTop = 0;
    column.children[1].height = 50;
    page.resize(column.children[1]);
    assert.deepEqual(column.edges(), [], 'not when everything shows');
}

{
    const row = new Row('.other', 300, [400]);
    start([row]);
    assert.deepEqual(row.edges(), [], 'any other row is left alone');
}

console.log('ok - the faded edges of a scrolling row');
