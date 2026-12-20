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
 * Regression tests for the recipe view's request of values at crafting qualities (REQ-INV-074):
 * which groups count at a branch, and that a position outside the branch sends no quality.
 */

import assert from 'node:assert/strict';
import vm from 'node:vm';
import { flattenModule } from './flatten-module.mjs';

const context = vm.createContext({ Map, Set, JSON });
vm.runInContext(
    flattenModule('personalinventory/personal-inventory-blueprint-quality-request.js'),
    context,
);
const fn = (/** @type {string} */ name) => vm.runInContext(name, context);
const keyOf = fn('keyOf');
const qualityRequest = fn('qualityRequest');

/**
 * A recipe position.
 *
 * @param {'mandatory' | 'optional'} root the first step
 * @param {number} index the option index of a mandatory group, the cost index of an optional one
 * @returns {object} the position
 */
function position(root, index) {
    return root === 'mandatory'
        ? { tierIndex: 0, slotPath: [{ type: 'mandatory' }, { type: 'option', index }] }
        : { tierIndex: 0, slotPath: [{ type: 'optional', index }] };
}

/**
 * A group with one P4K modifier at its own position.
 *
 * @param {'mandatory' | 'optional'} root the first step
 * @param {number} index the index
 * @returns {object} the group
 */
function group(root, index) {
    const at = position(root, index);
    return {
        recipePosition: at,
        modifiers: [{ propertyKey: 'health', valueKind: 'MULTIPLIER', recipePosition: at }],
    };
}

/**
 * Runs the request builder and returns its parts as plain JSON.
 *
 * @param {object} branch the branch
 * @returns {{ chosenGroups: object[], qualities: { position: object, quality: number }[] }} the
 *     request
 */
function request(branch) {
    return JSON.parse(JSON.stringify(qualityRequest(branch)));
}

const tests = [];
const test = (name, body) => tests.push({ name, body });

test('every mandatory group of a recipe that fills them all sends its quality', () => {
    const groups = [group('mandatory', 0), group('mandatory', 1)];
    const qualities = new Map([
        [keyOf(position('mandatory', 0)), 800],
        [keyOf(position('mandatory', 1)), 200],
    ]);
    const built = request({
        groups,
        recipeWide: [],
        choosing: false,
        chosen: new Set(),
        qualities,
    });
    assert.deepEqual(
        built.qualities.map((q) => q.quality),
        [800, 200],
    );
    assert.deepEqual(built.chosenGroups, []);
});

test('an unchosen option of a choose-n recipe sends no quality', () => {
    const groups = [group('mandatory', 0), group('mandatory', 1)];
    const qualities = new Map([
        [keyOf(position('mandatory', 0)), 800],
        [keyOf(position('mandatory', 1)), 200],
    ]);
    const chosen = new Set([keyOf(position('mandatory', 1))]);
    const built = request({ groups, recipeWide: [], choosing: true, chosen, qualities });
    assert.deepEqual(built.qualities, [{ position: position('mandatory', 1), quality: 200 }]);
    assert.deepEqual(built.chosenGroups, [position('mandatory', 1)]);
});

test('an optional group counts only once it is included', () => {
    const groups = [group('mandatory', 0), group('optional', 0)];
    const qualities = new Map([[keyOf(position('optional', 0)), 900]]);
    const without = request({
        groups,
        recipeWide: [],
        choosing: false,
        chosen: new Set(),
        qualities,
    });
    assert.deepEqual(without.qualities, []);
    const chosen = new Set([keyOf(position('optional', 0))]);
    const withIt = request({ groups, recipeWide: [], choosing: false, chosen, qualities });
    assert.deepEqual(withIt.qualities, [{ position: position('optional', 0), quality: 900 }]);
});

test('a position without a slider value is left to the formula default of Q500', () => {
    const groups = [group('mandatory', 0)];
    const built = request({
        groups,
        recipeWide: [],
        choosing: false,
        chosen: new Set(),
        qualities: new Map(),
    });
    assert.deepEqual(built.qualities, []);
});

test('a modifier without a value kind, as the SC Wiki writes them, sends no quality', () => {
    const at = position('mandatory', 0);
    const groups = [
        { recipePosition: at, modifiers: [{ propertyKey: 'health', recipePosition: at }] },
    ];
    const qualities = new Map([[keyOf(at), 700]]);
    const built = request({
        groups,
        recipeWide: [],
        choosing: false,
        chosen: new Set(),
        qualities,
    });
    assert.deepEqual(built.qualities, []);
});

let failed = 0;
for (const { name, body } of tests) {
    try {
        body();
        console.log(`ok - ${name}`);
    } catch (error) {
        failed += 1;
        console.error(`not ok - ${name}`);
        console.error(error);
    }
}
if (failed > 0) {
    process.exit(1);
}
