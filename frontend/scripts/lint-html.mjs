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
 * The template lint: every `.html` file under the Thymeleaf template root is checked with HTMLHint's
 * rule engine against `.htmlhintrc`, and any finding, or a root without templates, fails the run.
 * It calls HTMLHint's library API, so the htmlhint command line and its file walker are not used.
 */

import { readdirSync, readFileSync } from 'node:fs';
import { join, relative } from 'node:path';
import { fileURLToPath } from 'node:url';
import htmlhint from 'htmlhint';

const { HTMLHint } = htmlhint;

/** The template root, relative to the frontend project directory. */
export const TEMPLATE_ROOT = 'src/main/resources/templates';

/** The rule set, relative to the frontend project directory. */
export const RULESET_FILE = '.htmlhintrc';

/**
 * @typedef {object} Finding
 * @property {string} file absolute path of the template
 * @property {number} line 1-based line of the finding
 * @property {number} col 1-based column of the finding
 * @property {string} rule the HTMLHint rule id that fired
 * @property {string} message HTMLHint's description of the finding
 */

/**
 * Lists every `.html` file below a directory, subdirectories included.
 *
 * @param {string} root the directory to walk
 * @returns {string[]} the absolute paths, sorted
 */
export function listTemplates(root) {
    return readdirSync(root, { recursive: true, withFileTypes: true })
        .filter((entry) => entry.isFile() && entry.name.endsWith('.html'))
        .map((entry) => join(entry.parentPath, entry.name))
        .sort();
}

/**
 * Reads an HTMLHint rule set; the file is plain JSON, so a comment in it fails the parse.
 *
 * @param {string} file path of the rule set
 * @returns {Record<string, unknown>} rule id to its setting
 */
export function readRuleset(file) {
    return JSON.parse(readFileSync(file, 'utf8'));
}

/**
 * Checks each file against the rule set. A leading `<!-- htmlhint … -->` directive applies to its
 * own file only: `HTMLHint.verify` writes it into the rule set it is given, so each file gets a copy.
 *
 * @param {string[]} files absolute paths of the templates
 * @param {Record<string, unknown>} ruleset rule id to its setting, left unchanged
 * @returns {Finding[]} every finding, in file order
 */
export function lintFiles(files, ruleset) {
    return files.flatMap((file) =>
        HTMLHint.verify(readFileSync(file, 'utf8'), { ...ruleset }).map((hint) => ({
            file,
            line: hint.line,
            col: hint.col,
            rule: hint.rule.id,
            message: hint.message,
        })),
    );
}

if (process.argv[1] === fileURLToPath(import.meta.url)) {
    const project = fileURLToPath(new URL('..', import.meta.url));
    const files = listTemplates(join(project, TEMPLATE_ROOT));
    const findings = lintFiles(files, readRuleset(join(project, RULESET_FILE)));
    for (const finding of findings) {
        console.error(
            `${relative(project, finding.file)}:${finding.line}:${finding.col} ${finding.message} (${finding.rule})`,
        );
    }
    console.log(`HTMLHint: ${files.length} template(s), ${findings.length} finding(s)`);
    process.exit(files.length > 0 && findings.length === 0 ? 0 : 1);
}
