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
 * Tests that every page which chooses its tab in the browser brings the tab into view (REQ-UI-009).
 */

import assert from 'node:assert/strict';
import { readdirSync, readFileSync } from 'node:fs';
import test from 'node:test';
import { fileURLToPath } from 'node:url';

const SCRIPTS = fileURLToPath(new URL('../src/main/resources/static/js/', import.meta.url));

/** The scripts that mark one tab of a strip as the open one. */
const CHOOSING = [
    'bank/bank-account-detail.js',
    'bank/org-unit-bank.js',
    'identity/member-edit.js',
    'joborder/orders-detail-production.js',
    'leadership/leitung.js',
    'mission/mission-detail-tabs.js',
    'operation/operation-detail.js',
];

/** The scripts that draw a strip, each with the one that shows a tab of it. */
const DRAWN = {
    'traderoute/mission-route-panel.js': 'traderoute/mission-route-panel.js',
    'traderoute/route-result.js': 'traderoute/route-view.js',
};

const read = (path) => readFileSync(`${SCRIPTS}${path}`, 'utf8');

const all = readdirSync(SCRIPTS, { recursive: true })
    .map((path) => path.replaceAll('\\', '/'))
    .filter((path) => path.endsWith('.js'))
    .sort();

const marksTab = (source) =>
    source.search(/classList\.toggle\('active'[^\n]*\n[^\n]*'aria-selected'/);

/**
 * Reads the function around a place; Prettier puts its closing brace at its own indent.
 *
 * @param {string} source the script
 * @param {number} at the place
 * @returns {string} the function
 */
function functionAround(source, at) {
    const heads = [...source.slice(0, at).matchAll(/^( *)(?:async )?function \w+\(/gm)];
    const { 1: indent, index } = heads.at(-1);
    return source.slice(index, source.indexOf(`\n${indent}}\n`, index));
}

test('every script with a tab strip of its own is known', () => {
    assert.deepEqual(
        all.filter((path) => marksTab(read(path)) >= 0),
        CHOOSING,
    );
    assert.deepEqual(
        all.filter((path) => read(path).includes('class="tab-nav')),
        Object.keys(DRAWN),
    );
});

for (const path of CHOOSING) {
    test(`${path} brings the tab it opens into view`, () => {
        const source = read(path);
        const around = functionAround(source, marksTab(source));

        assert.ok(around.includes("'aria-selected'"), 'the function that marks the tab was found');
        assert.match(around, /\brevealTab\(/);
    });
}

for (const [drawing, showing] of Object.entries(DRAWN)) {
    test(`${showing} brings the tab of ${drawing} into view`, () => {
        assert.match(read(showing), /^ .*\brevealTab\(/m);
    });
}
