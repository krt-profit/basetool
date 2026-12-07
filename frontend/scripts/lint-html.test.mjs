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
 * Proves the template lint: it finds every template of a planted tree, reports the findings of the
 * project's rule set with their position, and keeps one file's inline directive out of the next.
 */

import assert from 'node:assert/strict';
import { mkdirSync, mkdtempSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';
import {
    RULESET_FILE,
    TEMPLATE_ROOT,
    lintFiles,
    listTemplates,
    readRuleset,
} from './lint-html.mjs';

let failures = 0;

/** Runs one named case, recording rather than throwing so every case reports. */
function test(name, fn) {
    try {
        fn();
        console.log(`ok - ${name}`);
    } catch (e) {
        failures += 1;
        console.error(`not ok - ${name}\n${e.stack}`);
    }
}

const project = fileURLToPath(new URL('..', import.meta.url));
const ruleset = readRuleset(join(project, RULESET_FILE));
const root = mkdtempSync(join(tmpdir(), 'lint-html-'));

/** Writes a planted file below the temporary root and returns its absolute path. */
function plant(path, text) {
    const file = join(root, path);
    mkdirSync(join(file, '..'), { recursive: true });
    writeFileSync(file, text);
    return file;
}

try {
    const clean = plant('a.html', '<div id="one"><p>text</p></div>\n');
    const duplicateId = plant('nested/deeper/b.html', '<div id="x"></div>\n<span id="x"></span>\n');
    const unpaired = plant('nested/c.html', '<section>\n<p>open\n</section>\n');
    plant('nested/notes.txt', '<div id="x"></div><div id="x"></div>\n');

    test('every .html file is listed, nested ones included, and nothing else', () => {
        assert.deepEqual(listTemplates(root), [clean, unpaired, duplicateId].sort());
    });

    test('the project rule set parses and enables the structural rules', () => {
        for (const rule of ['tag-pair', 'id-unique', 'attr-no-duplication', 'tagname-lowercase']) {
            assert.equal(ruleset[rule], true, rule);
        }
    });

    test('a clean template has no finding', () => {
        assert.deepEqual(lintFiles([clean], ruleset), []);
    });

    test('a duplicate id is reported with its file and position', () => {
        const findings = lintFiles([duplicateId], ruleset);
        assert.deepEqual(
            findings.map(({ file, line, rule }) => ({ file, line, rule })),
            [{ file: duplicateId, line: 2, rule: 'id-unique' }],
        );
    });

    test('an unpaired tag is reported', () => {
        assert.ok(lintFiles([unpaired], ruleset).some((finding) => finding.rule === 'tag-pair'));
    });

    test("one file's inline directive does not reach the next file", () => {
        const disabling = plant(
            'd.html',
            '<!-- htmlhint id-unique:false -->\n<i id="y"></i><b id="y"></b>\n',
        );
        const findings = lintFiles([disabling, duplicateId], ruleset);
        assert.deepEqual(
            findings.map(({ file, rule }) => ({ file, rule })),
            [{ file: duplicateId, rule: 'id-unique' }],
        );
        assert.equal(ruleset['id-unique'], true);
    });

    test('the real template root holds templates', () => {
        assert.ok(listTemplates(join(project, TEMPLATE_ROOT)).length > 0);
    });
} finally {
    rmSync(root, { recursive: true, force: true });
}

if (failures > 0) {
    console.error(`${failures} failure(s)`);
    process.exit(1);
}
