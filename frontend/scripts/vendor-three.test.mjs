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
 * Holds the build of the vendored three.js (ADR-0484): specifiers become asset paths, an unknown
 * import and a changed file are reported, and the committed copy loads as one module graph.
 */

import assert from 'node:assert/strict';
import { registerHooks } from 'node:module';
import test from 'node:test';
import {
    LICENSE_FILE,
    SCRIPTS,
    buildVendoredFiles,
    readVendored,
    rewriteSpecifiers,
    staleFiles,
} from './vendor-three.mjs';

const VENDOR_FOLDER = new URL('../src/main/resources/static/js/vendor/', import.meta.url);

/** A package of three tiny modules in the shape of three.js. */
const PACKAGE = {
    LICENSE: 'The MIT License\n',
    'build/three.core.js': 'const longName = 1;\nexport { longName as Vector3 };\n',
    'build/three.module.js':
        "/**\n * @license\n * SPDX-License-Identifier: MIT\n */\nimport { Vector3 } from './three.core.js';\nexport { Vector3 } from './three.core.js';\nexport const REVISION = Vector3;\n",
    'examples/jsm/controls/OrbitControls.js':
        "import {\n\tVector3,\n\tREVISION\n} from 'three';\nexport const OrbitControls = Vector3 + REVISION;\n",
};

test('every specifier becomes the asset path of a vendored script', () => {
    assert.equal(
        rewriteSpecifiers(
            "import {\n\tRay\n} from 'three';\nexport { Ray } from './three.core.js';\nconst from = 'three';\n",
        ),
        "import {\n\tRay\n} from '/js/vendor/three.js';\nexport { Ray } from '/js/vendor/three-core.js';\nconst from = 'three';\n",
    );
});

test('an import that is not vendored stops the build', () => {
    assert.throws(
        () => rewriteSpecifiers("import { x } from './three.extra.js';"),
        /three\.extra\.js/,
    );
});

test('the build minifies each script, keeps the licence and is repeatable', async () => {
    const read = (/** @type {keyof typeof PACKAGE} */ path) => PACKAGE[path];
    const built = await buildVendoredFiles(read);

    assert.deepEqual([...built.keys()].sort(), [...Object.keys(SCRIPTS), LICENSE_FILE].sort());
    for (const name of Object.keys(SCRIPTS)) {
        assert.match(built.get(name) ?? '', /^\/\*\*\n \* @license\n/);
    }
    assert.doesNotMatch(built.get('three-core.js') ?? '', /longName/);
    assert.match(
        built.get('three-orbit-controls.js') ?? '',
        /^import\{.*\}from"\/js\/vendor\/three\.js"/m,
    );
    assert.deepEqual(await buildVendoredFiles(read), built);
});

test('a changed and a missing file are stale', () => {
    const built = new Map([
        ['a.js', '1'],
        ['b.js', '2'],
        ['c.js', '3'],
    ]);
    const committed = new Map([
        ['a.js', '1'],
        ['b.js', 'edited'],
    ]);

    assert.deepEqual(
        staleFiles(built, (name) => committed.get(name) ?? null),
        ['b.js', 'c.js'],
    );
});

test('the committed scripts load as one module graph', async () => {
    registerHooks({
        resolve: (specifier, context, next) =>
            specifier.startsWith('/js/vendor/')
                ? {
                      url: new URL(specifier.slice('/js/vendor/'.length), VENDOR_FOLDER).href,
                      format: 'module',
                      shortCircuit: true,
                  }
                : next(specifier, context),
    });

    const three = await import('/js/vendor/three.js');
    const { OrbitControls } = await import('/js/vendor/three-orbit-controls.js');

    assert.equal(new three.Vector3(3, 4, 0).length(), 5);
    assert.ok(OrbitControls.prototype instanceof three.Controls);
    assert.match(readVendored(LICENSE_FILE) ?? '', /Permission is hereby granted/);
});
