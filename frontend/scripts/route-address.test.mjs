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

/** Tests that an id stays one part of every address it is written into. */

import assert from 'node:assert/strict';
import { readdirSync, readFileSync } from 'node:fs';
import test from 'node:test';
import { fileURLToPath } from 'node:url';
import { load } from './route-harness.mjs';

const SCRIPTS = fileURLToPath(
    new URL('../src/main/resources/static/js/traderoute/', import.meta.url),
);

const { flownAgain, missionRoutesUrl, ownEntryUrl, storedRouteUrl } = load(
    ['flight-entry', 'route-address'],
    ['flownAgain', 'missionRoutesUrl', 'ownEntryUrl', 'storedRouteUrl'],
);

const PAGE = 'https://basetool.example/trade-routes';
const STRANGE = 'a/../b?c=d&e#f%2F"<';

/** Names what stands for a value in a path without being an id: a base address or a fixed word. */
const NO_ID = /^(?:\w*(?:kind|way|how)|[A-Z_]+|this\.url|url|entries|\w+\(.*\))$/;

test('an id with special characters stays one parameter of the page that plans a flight again', () => {
    const { pathname, searchParams, hash } = new URL(flownAgain(STRANGE), PAGE);

    assert.equal(pathname, '/trade-routes');
    assert.deepEqual([...searchParams], [['flown', STRANGE]]);
    assert.equal(hash, '');
});

test('an id with special characters stays one segment of an address', () => {
    const lastOf = (address) => {
        const { pathname, search, hash } = new URL(address, PAGE);
        assert.equal(search + hash, '');
        const segments = pathname.split('/');
        return [segments.length, decodeURIComponent(segments.at(-1))];
    };
    const depth = (address) => new URL(address, PAGE).pathname.split('/').length;

    for (const address of [
        ownEntryUrl,
        (id) => storedRouteUrl('saved', { id }),
        (id) => storedRouteUrl('unit', { id }),
        (id) => storedRouteUrl('mission', { id, missionId: STRANGE }),
    ]) {
        assert.deepEqual(lastOf(address(STRANGE)), [depth(address('plain')), STRANGE]);
    }
    assert.equal(depth(missionRoutesUrl(STRANGE)), depth(missionRoutesUrl('plain')));
});

test('no script of the route tool writes a value into an address as it is', () => {
    const raw = readdirSync(SCRIPTS)
        .filter((name) => name.endsWith('.js'))
        .flatMap((name) =>
            [
                ...readFileSync(`${SCRIPTS}${name}`, 'utf8').matchAll(
                    /`(?:\$\{[^`{}]+\}|\/)[^`\s<>]*`/g,
                ),
            ]
                .flatMap(([address]) => [...address.matchAll(/(?:\/|[?&]\w+=)\$\{([^{}]+)\}/g)])
                .map(([, value]) => value)
                .filter((value) => !NO_ID.test(value) && !/[vV]ersion$/.test(value))
                .map((value) => `${name}: ${value}`),
        );

    assert.deepEqual(raw, []);
});
