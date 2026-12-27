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

/** Tests of drawing markup over an earlier drawing without touching what a member works with. */

import assert from 'node:assert/strict';
import test from 'node:test';
import vm from 'node:vm';
import { bundleModule } from './flatten-module.mjs';
import { miniDocument } from './mini-dom.mjs';

/** Draws markup into an element whose page is new. */
function drawing() {
    const document = miniDocument('<div id="root"></div>');
    Object.assign(globalThis, { document, window: {}, Node: { ELEMENT_NODE: 1 } });
    const { patchHtml, krtHtml } = vm.runInThisContext(
        bundleModule(['kernel/krt-patch.js', 'kernel/krt-html.js'], {}),
    );
    const root = document.getElementById('root');
    return {
        document,
        root,
        draw: (...parts) => patchHtml(root, krtHtml`${parts.map((part) => part(krtHtml))}`),
        fresh: (part) => patchHtml(root, krtHtml`${part(krtHtml)}`, { fresh: true }),
        find: (selector) => root.querySelector(selector),
    };
}

/** Writes a row with an id and a field. */
const row =
    (id, value = '') =>
    (krtHtml) =>
        krtHtml`<li id="${id}"><input value="${value}"></li>`;

/** Writes a paragraph without an id. */
const text = (words) => (krtHtml) => krtHtml`<p>${words}</p>`;

const idsOf = (root) => root.children.map(({ id, textContent }) => id || textContent);

test('an element with an id stays the same one wherever it goes', () => {
    const { root, draw, find } = drawing();
    draw(row('a'), row('b'), row('c'));
    const [a, b, c] = ['#a', '#b', '#c'].map(find);
    for (const order of ['cab', 'bca', 'xbac', 'cb', 'abc']) {
        draw(...[...order].map((id) => row(id)));
        assert.deepEqual(idsOf(root), [...order]);
        assert.ok(find('#b') === b, order);
        if (!['cb', 'abc'].includes(order)) assert.ok(find('#a') === a, order);
        assert.ok(find('#c') === c, order);
    }
});

test('the element with the focus never leaves the document, whatever goes around it', () => {
    const { document, root, draw, find } = drawing();
    draw(text('one'), row('a'), row('b'), row('c'));
    const field = find('#b input');
    field.focus();
    for (const parts of [
        [row('b'), row('a'), text('one'), row('c')],
        [row('x'), row('c'), text('one'), text('two'), row('b')],
        [row('c'), row('b'), row('x')],
        [row('b')],
    ]) {
        draw(...parts);
        assert.ok(document.activeElement === field);
        assert.ok(find('#b input') === field);
        assert.equal(root.children.length, parts.length);
    }
});

test('an element without an id is matched by its place among those without', () => {
    const { root, draw } = drawing();
    draw(text('one'), text('two'));
    const [one, two] = root.children;
    draw(row('a'), text('one'), row('b'), text('changed'), text('three'));
    assert.deepEqual(idsOf(root), ['a', 'one', 'b', 'changed', 'three']);
    assert.ok(root.children[1] === one);
    assert.ok(root.children[3] === two);
});

test('an element whose tag changed is a new one', () => {
    const { draw, find } = drawing();
    draw((krtHtml) => krtHtml`<p id="a">one</p>`);
    const before = find('#a');
    draw((krtHtml) => krtHtml`<div id="a">one</div>`);
    assert.ok(find('#a') !== before);
    assert.equal(find('#a').nodeName, 'DIV');
});

test('a field a member types in keeps its value and its attribute', () => {
    const { draw, find } = drawing();
    draw(row('a', '8'));
    const field = find('#a input');
    field.focus();
    field.value = '12';
    draw(row('a', '9'));
    assert.equal(field.value, '12');
    assert.equal(field.getAttribute('value'), '8');
});

test('a field nobody types in takes the new value', () => {
    for (const focused of [true, false]) {
        const { draw, find } = drawing();
        draw(row('a', '8'));
        const field = find('#a input');
        if (focused) field.focus();
        else field.value = '12';
        draw(row('a', '9'));
        assert.equal(field.value, '9');
        assert.equal(field.getAttribute('value'), '9');
    }
});

/** Draws a value into a field while a member types another one in it. */
function heldBack(typed, value) {
    const page = drawing();
    page.draw(row('a', '8'));
    const field = page.find('#a input');
    field.focus();
    field.value = typed;
    page.draw(row('a', value));
    assert.equal(field.getAttribute('value'), '8');
    return { ...page, field };
}

test('a value held back from a field in use is drawn with the next markup', () => {
    const { document, draw, field } = heldBack('12', '12');
    document.body.focus();
    draw(row('a', '12'));
    assert.equal(field.getAttribute('value'), '12');
    assert.equal(field.value, '12');
});

test('a field takes the value held back from it once the member leaves it', () => {
    const { draw, field } = heldBack('12', '9');
    draw(row('a', '10'));
    field.fire('blur');
    assert.equal(field.value, '10');
    assert.equal(field.getAttribute('value'), '10');
});

test('what a member typed on after the drawing stays when they leave the field', () => {
    const { draw, field } = heldBack('12', '9');
    field.value = '123';
    field.fire('blur');
    assert.equal(field.value, '123');
    assert.equal(field.getAttribute('value'), '9');
    field.fire('blur');
    draw(row('a', '9'));
    assert.equal(field.value, '123');
});

test('a value held back is dropped when the markup states the drawn one again', () => {
    const { draw, field } = heldBack('12', '9');
    draw(row('a', '8'));
    field.fire('blur');
    assert.equal(field.value, '12');
    assert.equal(field.getAttribute('value'), '8');
});

test('a value the markup took away goes once the member leaves the field', () => {
    const { draw, find } = drawing();
    draw((krtHtml) => krtHtml`<input id="a" value="8">`);
    const field = find('#a');
    field.focus();
    field.value = '12';
    draw((krtHtml) => krtHtml`<input id="a">`);
    assert.equal(field.value, '12');
    field.fire('blur');
    assert.equal(field.value, '');
    assert.equal(field.getAttribute('value'), null);
});

test('a fresh drawing shows its values also in a field in use', () => {
    const { root, draw, find, fresh } = drawing();
    draw(row('a', '8'));
    const field = find('#a input');
    field.focus();
    field.value = '12';
    fresh(row('a', '9'));
    assert.equal(field.value, '9');
    assert.equal(field.getAttribute('value'), '9');
    assert.equal(root.children.length, 1);
});
