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

/** Tests of the quick access's entity search: which kinds it asks for and what a hit says. */

import assert from 'node:assert/strict';
import vm from 'node:vm';
import { flattenModule } from './flatten-module.mjs';

/** The reads that wait for their answer. */
const reads = [];
const timers = [];
const context = vm.createContext({
    URLSearchParams,
    AbortController,
    document: { documentElement: { lang: 'de' } },
    window: {
        setTimeout: (run) => timers.push(run),
        clearTimeout: () => timers.splice(0),
    },
    krtFetchStub: {
        getJson: (url) => new Promise((resolve) => reads.push({ url, resolve })),
    },
});
const { createEntitySearch } = vm.runInContext(
    `(() => { ${flattenModule('kernel/krt-palette-entity-search.js', {
        '/js/kernel/krt-fetch.js': 'const krtFetch = krtFetchStub;',
    })}\nreturn { createEntitySearch }; })()`,
    context,
);

const rest = () => new Promise((resolve) => setImmediate(resolve));
let settled = 0;
const search = createEntitySearch('/quick-access/search', ['action', 'mission', 'place'], () => {
    settled += 1;
});

/** Types a query, lets the pause end and answers it. */
async function answer(parsed, hits) {
    search.schedule({ help: false, ...parsed });
    timers.splice(0).forEach((run) => run());
    const read = reads.pop();
    read.resolve(hits);
    await rest();
    return { url: read.url, hits: Array.from(search.hitsFor(parsed)) };
}

const place = {
    kind: 'place',
    href: '/starmap?object=1&tab=overview',
    label: 'Lorville',
    crumb: 'Ort',
    foundBy: 'Terminal: TDD',
    icon: 'starmap',
    status: null,
    date: null,
};

const byTerminal = await answer({ kind: 'place', term: 'tdd' }, [place]);
assert.equal(byTerminal.url, '/quick-access/search?q=tdd&kind=place', 'a prefix asks one kind');
assert.equal(byTerminal.hits.length, 1);
assert.equal(byTerminal.hits[0].label, 'Lorville');
assert.match(byTerminal.hits[0].crumb, /^Ort.+Terminal: TDD$/, 'the row names the terminal');
assert.equal(settled, 1);

const byName = await answer({ kind: null, term: 'lor' }, [{ ...place, foundBy: null }]);
assert.equal(byName.url, '/quick-access/search?q=lor&kind=mission&kind=place');
assert.equal(byName.hits[0].crumb, 'Ort', 'the place itself needs no part');

search.schedule({ kind: 'ship', term: 'lor', help: false });
assert.equal(timers.length, 0, 'a kind the page does not offer asks nothing');
