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

/** Tests of the one press of a page that waits for a read (REQ-TRADE-112). */

import assert from 'node:assert/strict';
import test from 'node:test';
import vm from 'node:vm';
import { flattenModule } from './flatten-module.mjs';

/** Loads the module with a list of the errors it tells. */
function load() {
    const source = flattenModule(['kernel/last-wish.js'], {
        '/js/kernel/toast.js': 'const showFrontendErrorToast = (text) => told.push(text);',
    });
    const told = [];
    const exported = '{ askLast, dropWish, ReadFailure }';
    return {
        ...vm.runInNewContext(`(() => { ${source}\nreturn ${exported}; })()`, { told }),
        told,
    };
}

/** Builds a wish that counts how often it hears that nothing comes of it. */
function heard(what) {
    const wish = { what, dropped: 0, onDropped: () => (wish.dropped += 1) };
    return wish;
}

test('a wish hears at once that it was taken back or that another took its place', async () => {
    for (const end of [
        ({ dropWish }) => assert.equal(dropWish(), true),
        ({ askLast }) => void askLast({ what: 'other' }, async () => 'other'),
    ]) {
        const page = load();
        const read = Promise.withResolvers();
        const wish = heard('flight');
        const asked = page.askLast(wish, () => read.promise);
        end(page);
        assert.equal(wish.dropped, 1);
        read.resolve('late');
        assert.equal(await asked, null);
        assert.equal(wish.dropped, 1);
    }
});

test('a repeated wish and one that is not meant leave the waiting one alone', async () => {
    const page = load();
    const read = Promise.withResolvers();
    const wish = heard('flight');
    const again = heard('flight');
    const asked = page.askLast(wish, () => read.promise);
    assert.equal(await page.askLast(again, () => assert.fail('it waits already')), null);
    assert.equal(
        page.dropWish(({ what }) => what === 'other'),
        false,
    );
    read.resolve('found');
    assert.equal(await asked, 'found');
    assert.equal(page.dropWish(), false);
    assert.deepEqual([wish.dropped, again.dropped], [0, 0]);
});

test('a wish hears that its read failed, and the member hears why', async () => {
    const page = load();
    const wish = heard('flight');
    const lost = () => Promise.reject(new page.ReadFailure('lost'));
    assert.equal(await page.askLast(wish, lost), null);
    assert.deepEqual([wish.dropped, page.told], [1, ['lost']]);
});
