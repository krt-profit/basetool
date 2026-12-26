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

/** Tests that the starmap page hands its scripts every text they ask for (REQ-MAP-013). */

import assert from 'node:assert/strict';
import { readdirSync, readFileSync } from 'node:fs';
import { TEXT_KEYS } from './starmap-dictionary.mjs';

const SCRIPTS = new URL('../src/main/resources/static/js/starmap/', import.meta.url);

/** The call of a text up to the bracket that closes it. */
const CALL = /\b(mapText|countText)\(((?:[^()]|\((?:[^()]|\([^()]*\))*\))*)\)/g;

/** How many of the first arguments name texts. */
const NAMING = { mapText: 1, countText: 2 };

/**
 * Splits the arguments of a call at the commas that stand outside strings and brackets.
 *
 * @param {string} text the arguments
 * @returns {string[]} one text for each
 */
function argumentsOf(text) {
    return text.match(/(?:'[^']*'|`[^`]*`|\([^()]*\)|\[[^\]]*\]|[^,'`([])+/g) ?? [];
}

const asked = [];
for (const file of readdirSync(SCRIPTS)) {
    const source = readFileSync(new URL(file, SCRIPTS), 'utf8');
    for (const [, name, args] of source.matchAll(CALL)) {
        for (const argument of argumentsOf(args).slice(0, NAMING[name])) {
            const plain = argument.replace(/`[^`]*`/g, '');
            for (const [, literal] of plain.matchAll(/(?<![!=]== )'([^']*)'/g)) {
                asked.push({ file, key: literal, exists: TEXT_KEYS.has(literal) });
            }
            for (const [, prefix] of argument.matchAll(/`([^`$]+)\$\{/g)) {
                const exists = [...TEXT_KEYS].some((key) => key.startsWith(prefix));
                asked.push({ file, key: `${prefix}…`, exists });
            }
        }
    }
}

assert.ok(TEXT_KEYS.size > 100, 'the template names its texts');
assert.ok(asked.length > 80, 'the scripts name theirs');
assert.deepEqual(
    asked.filter(({ exists }) => !exists).map(({ file, key }) => `${file}: ${key}`),
    [],
    'every text a script asks for stands in the page',
);
