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
 * Proves that the ESLint bans of eslint.config.mjs fire: planted sources are linted as if they lived
 * under static/js, and each banned shape must be reported (REQ-FE-031, ADR-0239).
 */

import assert from 'node:assert/strict';
import { fileURLToPath } from 'node:url';
import { ESLint } from 'eslint';

const CWD = fileURLToPath(new URL('..', import.meta.url));
const eslint = new ESLint({ cwd: CWD });

let failures = 0;

/** Runs one named async case, recording rather than throwing so every case reports. */
async function test(name, fn) {
    try {
        await fn();
        console.log(`ok - ${name}`);
    } catch (e) {
        failures += 1;
        console.error(`not ok - ${name}\n${e.stack}`);
    }
}

/**
 * Lints `code` as the given static/js file and returns the rule ids it reported.
 *
 * @param {string} code the planted source
 * @param {string} file the file name under static/js the source pretends to be
 * @returns {Promise<string[]>} the reported rule ids
 */
async function rulesFor(code, file = 'planted.js') {
    const [result] = await eslint.lintText(code, {
        filePath: `${CWD}src/main/resources/static/js/${file}`,
    });
    return result.messages.map((m) => m.ruleId);
}

const BANNED = {
    'a bare fetch': ["fetch('/a');", 'no-restricted-globals'],
    'window.fetch': ["window.fetch('/a');", 'no-restricted-properties'],
    'globalThis.fetch': ["globalThis.fetch('/a');", 'no-restricted-properties'],
    'an XMLHttpRequest': ['new XMLHttpRequest();', 'no-restricted-globals'],
    'window.XMLHttpRequest': ['new window.XMLHttpRequest();', 'no-restricted-properties'],
    'Promise.try': ['Promise.try(() => 1);', 'no-restricted-properties'],
    'RegExp.escape': ["RegExp.escape('a');", 'no-restricted-properties'],
    'a Float16Array': ['new Float16Array(1);', 'no-restricted-globals'],
    'an innerHTML assignment, even of an empty string': [
        "document.body.innerHTML = '';",
        'no-restricted-syntax',
    ],
    'an innerHTML assignment of krtHtml': [
        'document.body.innerHTML = krtHtml`<b></b>`;',
        'no-restricted-syntax',
    ],
    'an outerHTML assignment': ["document.body.outerHTML = '<b></b>';", 'no-restricted-syntax'],
    insertAdjacentHTML: [
        "document.body.insertAdjacentHTML('beforeend', '<b></b>');",
        'no-restricted-syntax',
    ],
    'a DOMParser parse': [
        "new DOMParser().parseFromString('<b></b>', 'text/html');",
        'no-restricted-syntax',
    ],
    'a contextual fragment': [
        "document.createRange().createContextualFragment('<b></b>');",
        'no-restricted-syntax',
    ],
    'document.write': ["document.write('<b></b>');", 'no-restricted-syntax'],
    'a srcdoc assignment': ["document.body.srcdoc = '<b></b>';", 'no-restricted-syntax'],
    'a created script element': ["document.createElement('script');", 'no-restricted-syntax'],
    'a Trusted Types policy outside the two helpers': [
        "window.trustedTypes.createPolicy('default', {});",
        'no-restricted-syntax',
    ],
    'krtHtml called as a function': ["krtHtml(['<b></b>']);", 'no-restricted-syntax'],
    eval: ["eval('1');", 'no-eval'],
    'a string timer': ["setTimeout('alert(1)', 1);", 'no-implied-eval'],
    'new Function': ["new Function('return 1');", 'no-new-func'],
};

for (const [name, [code, rule]] of Object.entries(BANNED)) {
    await test(`${name} is rejected in a page script`, async () => {
        assert.ok((await rulesFor(code)).includes(rule), `${rule} not reported for ${code}`);
    });
}

await test('the builder and its sinks pass in a page script', async () => {
    const code = [
        "import { krtHtml } from '/js/kernel/krt-html.js';",
        "const el = document.getElementById('a');",
        'krtHtml.set(el, krtHtml`<li title="${window.name}">${[krtHtml`<b></b>`]}</li>`);',
        'el.replaceChildren();',
        "window.krtFetch.setTrustedHtml(el, '<b></b>');",
    ].join('\n');
    assert.deepEqual(await rulesFor(code), []);
});

await test('only the two helpers write to an HTML sink or create a policy', async () => {
    const sink = "document.body.innerHTML = '';\nwindow.trustedTypes.createPolicy('x', {});";
    assert.deepEqual(await rulesFor(sink, 'kernel/krt-html.js'), []);
    assert.deepEqual(await rulesFor(sink, 'kernel/krt-fetch.js'), []);
    assert.ok(
        (await rulesFor('document.body.innerHTML = window.name;', 'kernel/krt-html.js')).includes(
            'no-unsanitized/property',
        ),
    );
    assert.ok(
        (await rulesFor("document.write('');", 'kernel/krt-html.js')).includes(
            'no-restricted-syntax',
        ),
    );
});

await test('the transport may call fetch but still not XMLHttpRequest', async () => {
    assert.deepEqual(await rulesFor("fetch('/a');", 'kernel/krt-fetch.js'), []);
    assert.ok(
        (await rulesFor('new XMLHttpRequest();', 'kernel/krt-fetch.js')).includes(
            'no-restricted-globals',
        ),
    );
});

await test('the maintenance probe may call fetch but still not XMLHttpRequest', async () => {
    assert.deepEqual(await rulesFor("fetch('/favicon.ico');", 'kernel/krt-maintenance.js'), []);
    assert.ok(
        (await rulesFor('new XMLHttpRequest();', 'kernel/krt-maintenance.js')).includes(
            'no-restricted-globals',
        ),
    );
});

await test('the shared read path and ES2025 syntax pass', async () => {
    const code = [
        "window.krtFetch.getJson('/a').then((list) => list);",
        'const s = new Set([1]).union(new Set([2]));',
        'const it = [1, 2].values().map((n) => n * 2).toArray();',
        'console.log(s, it);',
    ].join('\n');
    assert.deepEqual(await rulesFor(code), []);
});

await test('the modern-syntax rules report their shapes', async () => {
    const rules = await rulesFor(
        [
            "const a = 'x' + window.name;",
            'parseInt(a);',
            'const b = Object.prototype.hasOwnProperty.call({}, a);',
            'let c = window.c;',
            'c = c || 1;',
            '[1].forEach(function (n) { console.log(n, b, c); });',
        ].join('\n'),
    );
    for (const rule of [
        'prefer-template',
        'radix',
        'prefer-object-has-own',
        'logical-assignment-operators',
        'prefer-arrow-callback',
    ]) {
        assert.ok(rules.includes(rule), `${rule} not reported`);
    }
});

await test('a domain module may import the vendored library, the kernel may not', async () => {
    const vendored = "import { a } from '/js/vendor/three.js';\nconsole.log(a);";
    assert.deepEqual(await rulesFor(vendored, 'bank/planted.js'), []);
    assert.ok(
        (await rulesFor(vendored, 'kernel/planted.js')).includes('no-restricted-imports'),
        'the kernel is on every page and imports no library',
    );
});

await test('a module imports only its own domain and the kernel, by absolute path', async () => {
    const own = "import { a } from '/js/bank/a.js';\nconsole.log(a);";
    const kernel = "import { a } from '/js/kernel/a.js';\nconsole.log(a);";
    assert.deepEqual(await rulesFor(own, 'bank/planted.js'), []);
    assert.deepEqual(await rulesFor(kernel, 'bank/planted.js'), []);
    for (const specifier of ['/js/mission/a.js', './a.js', '../mission/a.js', 'lodash']) {
        const code = `import { a } from '${specifier}';\nconsole.log(a);`;
        assert.ok(
            (await rulesFor(code, 'bank/planted.js')).includes('no-restricted-imports'),
            `${specifier} not rejected in a bank module`,
        );
    }
    assert.ok(
        (await rulesFor(own, 'kernel/planted.js')).includes('no-restricted-imports'),
        'the kernel imports no domain module',
    );
    assert.ok(
        (await rulesFor("export { a } from '/js/mission/a.js';", 'bank/planted.js')).includes(
            'no-restricted-imports',
        ),
        'a re-export crosses the boundary too',
    );
});

const loaders = [
    ['starmap/starmap-globe-loader.js', '/js/starmap/starmap-globe.js'],
    ['starmap/planner-map-loader.js', '/js/starmap/starmap-small-map.js'],
    ['traderoute/planner-results-loader.js', '/js/traderoute/planner-results.js'],
    ['traderoute/planner-flight-loader.js', '/js/traderoute/planner-flight.js'],
];

for (const [loader, target] of loaders) {
    await test(`${loader} loads exactly its versioned target once`, async () => {
        const call = `import('${target}');`;
        assert.deepEqual(await rulesFor(call, loader), []);
        for (const code of [
            '',
            `${call}\n${call}`,
            'import(window.name);',
            `import('${target}?v=1');`,
            `import('${target}', {});`,
            "import('/js/starmap/starmap-list.js');",
            ...loaders
                .filter(([, path]) => path !== target)
                .map(([, path]) => `import('${path}');`),
        ]) {
            const rules = await rulesFor(code, loader);
            assert.ok(rules.includes('basetool/on-demand-import'), `${code} passes in ${loader}`);
        }
        for (const file of [
            'starmap/starmap.js',
            'traderoute/planted.js',
            'bank/planted.js',
            'kernel/krt-html.js',
            'kernel/krt-client-error.js',
        ]) {
            assert.ok((await rulesFor(call, file)).includes('no-restricted-syntax'), file);
        }
        for (const code of ["document.body.innerHTML = '';", "document.createElement('script');"]) {
            assert.ok(
                (await rulesFor(`${call}\n${code}`, loader)).includes('no-restricted-syntax'),
            );
        }
    });
}

await test('a dynamic import is rejected, a classic script cannot import at all', async () => {
    assert.ok(
        (await rulesFor("import('/js/bank/a.js');", 'bank/planted.js')).includes(
            'no-restricted-syntax',
        ),
    );
    const classic = await rulesFor(
        "import { a } from '/js/kernel/a.js';",
        'kernel/krt-client-error.js',
    );
    assert.deepEqual(classic, [null]);
});

if (failures > 0) {
    console.error(`${failures} failed`);
    process.exit(1);
}
