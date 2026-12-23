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
 * Builds the committed copy of three.js below static/js/vendor from node_modules (ADR-0484): the
 * module, its core and its orbit controls, minified, each importing the others by the absolute
 * asset path the page's import map knows (REQ-FE-035), and the licence text beside them.
 *
 * `node scripts/vendor-three.mjs` writes the files, `--check` compares them with a fresh build and
 * fails on a difference.
 */

import { mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { minify } from 'terser';

const ASSET_FOLDER = '/js/vendor/';

/** Each script of the vendored copy with its source in the package `three`. */
export const SCRIPTS = {
    'three-core.js': 'build/three.core.js',
    'three.js': 'build/three.module.js',
    'three-orbit-controls.js': 'examples/jsm/controls/OrbitControls.js',
};

/** The licence text of the vendored copy; the package calls it LICENSE. */
export const LICENSE_FILE = 'three.LICENSE.txt';

/** What the sources import, and the vendored script each specifier stands for. */
const VENDORED_SPECIFIERS = new Map([
    ['three', 'three.js'],
    ['./three.core.js', 'three-core.js'],
]);

/** An import or re-export statement up to its specifier, which is group 2. */
const IMPORT_FROM = /^((?:import|export)\b[^;'"]*?\bfrom\s*)'([^']+)'/gm;

const LICENSE_HEADER = /\/\*\*\s*\* @license[\s\S]*?\*\//;

/**
 * Rewrites the import specifiers of a source to the asset paths of the vendored copy.
 *
 * @param {string} source the ES module
 * @returns {string} the module with absolute specifiers
 * @throws {Error} when the module imports something the vendored copy does not hold
 */
export function rewriteSpecifiers(source) {
    return source.replace(IMPORT_FROM, (_statement, head, specifier) => {
        const script = VENDORED_SPECIFIERS.get(specifier);
        if (script === undefined) {
            throw new Error(`three.js imports "${specifier}", which is not vendored`);
        }
        return `${head}'${ASSET_FOLDER}${script}'`;
    });
}

/**
 * Builds the vendored files from the installed package.
 *
 * @param {(path: string) => string} readPackageFile reads a file of the package `three`
 * @returns {Promise<Map<string, string>>} file name below static/js/vendor to its content
 */
export async function buildVendoredFiles(readPackageFile) {
    const header = readPackageFile(SCRIPTS['three.js']).match(LICENSE_HEADER);
    if (header === null) {
        throw new Error('three.js carries no licence header');
    }
    const files = new Map([[LICENSE_FILE, readPackageFile('LICENSE')]]);
    for (const [name, sourcePath] of Object.entries(SCRIPTS)) {
        const { code } = await minify(rewriteSpecifiers(readPackageFile(sourcePath)), {
            module: true,
            format: { comments: false, preamble: header[0] },
        });
        files.set(name, `${code}\n`);
    }
    return files;
}

/**
 * Compares a fresh build with the committed files.
 *
 * @param {Map<string, string>} built the fresh build
 * @param {(name: string) => string | null} readCommitted reads a committed file, null when missing
 * @returns {string[]} the names that differ or are missing
 */
export function staleFiles(built, readCommitted) {
    return [...built].filter(([name, text]) => readCommitted(name) !== text).map(([name]) => name);
}

/**
 * Reads a text file with LF line ends, whatever the checkout or the package used.
 *
 * @param {URL} url the file
 * @returns {string | null} its text, or null when it does not exist
 */
function readText(url) {
    try {
        return readFileSync(url, 'utf8').replaceAll('\r\n', '\n');
    } catch (error) {
        if (error instanceof Error && 'code' in error && error.code === 'ENOENT') {
            return null;
        }
        throw error;
    }
}

/**
 * Reads a file of the installed package `three`.
 *
 * @param {string} path its path in the package
 * @returns {string} its text
 */
export function readInstalledPackage(path) {
    const text = readText(new URL(`../node_modules/three/${path}`, import.meta.url));
    if (text === null) {
        throw new Error(`node_modules/three/${path} is missing; run npm ci`);
    }
    return text;
}

const VENDOR_FOLDER = new URL('../src/main/resources/static/js/vendor/', import.meta.url);

/**
 * Reads a committed file of the vendored copy.
 *
 * @param {string} name its name below static/js/vendor
 * @returns {string | null} its text, or null when it does not exist
 */
export function readVendored(name) {
    return readText(new URL(name, VENDOR_FOLDER));
}

if (process.argv[1] === fileURLToPath(import.meta.url)) {
    const built = await buildVendoredFiles(readInstalledPackage);
    if (process.argv.includes('--check')) {
        const stale = staleFiles(built, readVendored);
        if (stale.length > 0) {
            console.error(
                `static/js/vendor differs from a fresh build of three.js: ${stale.join(', ')}. Run ./gradlew :frontend:vendorThree and commit the result.`,
            );
            process.exitCode = 1;
        }
    } else {
        mkdirSync(VENDOR_FOLDER, { recursive: true });
        for (const [name, text] of built) {
            writeFileSync(new URL(name, VENDOR_FOLDER), text);
        }
    }
}
