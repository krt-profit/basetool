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

/** Tests of the layer a flight opens in: one view at a time, whoever asks for it (REQ-TRADE-155). */

import assert from 'node:assert/strict';
import test from 'node:test';
import vm from 'node:vm';
import { flattenModule, UI_STUBS } from './flatten-module.mjs';
import { flight, load as loading } from './flight-harness.mjs';
import { FLIGHT, openFlight, REST } from './flight-page.mjs';
import { miniDocument } from './mini-dom.mjs';

const LAYER = 'flight-layer';
const FINISH = `POST ${FLIGHT}/flight-1/finish`;

/** Builds a flight at its last stop, with every job ticked. */
const atEnd = () =>
    flight(['a', 'b'], {
        step: 2,
        loadingJobs: [loading('sell', 1, 'SALE', { actualScu: 10, actualPrice: 9 })],
    });

/** Asks the planner for the flight view, as its address does. */
const ask = (page) => page.changeHash('#flight');

/** Counts how often the layer opened. */
const openings = ({ did }) => did.opened.filter((id) => id === LAYER).length;

test('asking twice while the flight is read opens one view', async () => {
    const page = await openFlight(flight(['a', 'b']));
    page.document.getElementById(LAYER).fire('close');
    ask(page);
    ask(page);
    await page.settle();
    assert.equal(openings(page), 2, 'the one before and one more');
    page.document.getElementById(LAYER).fire('close');
    ask(page);
    await page.settle();
    assert.equal(openings(page), 3, 'and it opens again afterwards');
});

test('an opening that fails does not stand in the way of the next', async () => {
    const page = await openFlight(null);
    page.held.state = flight(['a', 'b']);
    ask(page);
    await page.settle();
    assert.equal(openings(page), 1);
});

test('a view that opens again leaves the one before', async () => {
    const page = await openFlight(flight(['a', 'b']));
    const { addresses, closed } = page.did;
    const left = addresses.length;
    ask(page);
    await page.settle();
    assert.equal(openings(page), 2);
    assert.equal(addresses.length, left + 1, 'the one before hears that it is closed');
    page.held.state = null;
    await page.signal();
    assert.deepEqual(closed, [LAYER], 'only the open one closes the layer');
    page.document.getElementById(LAYER).fire('close');
    assert.equal(page.window.location.hash, '');
    assert.equal(addresses.length, left + 1, 'an absent hash is not removed twice');
});

test('the late close of a view that is gone leaves the open one alone', async () => {
    const page = await openFlight(flight(['a', 'b']));
    const layer = page.document.getElementById(LAYER);
    const left = page.did.addresses.length;
    layer.open = true;
    layer.fire('close');
    assert.match(page.text(), /Terminal a/);
    assert.equal(page.did.addresses.length, left);
    layer.open = false;
    layer.fire('close');
    assert.equal(page.did.addresses.length, left + 1);
});

test('leaving the address of the flight cancels its opening', async () => {
    const page = await openFlight(null);
    page.held.state = flight(['a', 'b']);
    ask(page);
    page.changeHash('');
    await page.settle();
    assert.equal(openings(page), 0);
});

test('the late end of a view that is gone leaves the open one alone', async () => {
    const entry = Promise.withResolvers();
    const page = await openFlight(atEnd(), {
        [FINISH]: () => ({ body: { historyEntryId: 'e1' } }),
        [`GET ${FLIGHT}-history/e1`]: () => ({ status: 404 }),
    });
    const { getJson } = page.window.krtFetch;
    page.window.krtFetch.getJson = async (url) => {
        if (url.endsWith('/flight-history/e1')) await entry.promise;
        return getJson(url);
    };
    await page.press('[data-flight-act="finish"]');
    page.held.state = flight(['b', 'a'], { id: 'flight-2' });
    ask(page);
    await page.settle();
    entry.resolve();
    await page.settle();
    assert.match(page.text(), /flight\.position<1\|2> Terminal b/);
    assert.deepEqual(page.did.closed, []);
    assert.ok(!page.did.successes.some((text) => text.startsWith('flight.over')));
});

test('a view that is closed waits for nothing', async () => {
    const page = await openFlight(flight(['a', 'b'], { step: 1 }), {}, { rested: false });
    const waiting = () => Object.values(page.did.timers).filter(({ delay }) => delay === REST);
    assert.equal(waiting().length, 1, 'its buttons rest at first');
    page.document.getElementById(LAYER).fire('close');
    assert.equal(waiting().length, 0);
});

/** Loads the layer on stand-ins, whose view counts how often it reads its ratings. */
function bareLayer() {
    const source = flattenModule(['traderoute/flight-layer.js', 'kernel/last-wish.js'], {
        ...UI_STUBS,
        '/js/kernel/krt-html.js': '',
        '/js/traderoute/flight-view.js':
            'class FlightView { ratings = { refresh() { did.rated += 1; }, redraw() { did.drawn += 1; } }; leave() {} }',
        '/js/traderoute/route-text.js': 'const routeText = (key) => key;',
    });
    const document = miniDocument(
        ['', '-title', '-content'].map((end) => `<div id="${LAYER}${end}"></div>`).join(''),
    );
    const did = { rated: 0, drawn: 0 };
    const names = 'askLast, drawOpenFlight, openFlight, rateOpenFlight';
    const layer = vm.runInNewContext(`(() => { ${source}\nreturn { ${names} }; })()`, {
        document,
        did,
    });
    return {
        ...layer,
        did,
        open: () => layer.openFlight({ store: { flight: null, listen: () => () => {} } }),
        close: () => document.getElementById(LAYER).fire('close'),
    };
}

test('only an open flight reads its ratings again', () => {
    const { did, open, close, rateOpenFlight } = bareLayer();
    assert.equal(rateOpenFlight(), false);
    open();
    assert.equal(rateOpenFlight(), true);
    assert.equal(did.rated, 1);
    close();
    assert.equal(rateOpenFlight(), false);
    assert.equal(did.rated, 1);
});

test('only an open flight is drawn again', () => {
    const { did, open, close, drawOpenFlight } = bareLayer();
    drawOpenFlight();
    assert.equal(did.drawn, 0);
    open();
    drawOpenFlight();
    assert.equal(did.drawn, 1);
    assert.equal(did.rated, 0, 'which reads nothing');
    close();
    drawOpenFlight();
    assert.equal(did.drawn, 1);
});

test('opening another flight or closing the view takes back what is under way', async () => {
    const { askLast, open, close } = bareLayer();
    const read = Promise.withResolvers();
    const opening = askLast({ what: 'flight' }, () => read.promise);
    open();
    read.resolve('choices');
    assert.equal(await opening, null);

    const entry = Promise.withResolvers();
    const reading = askLast({ what: 'entry' }, () => entry.promise);
    close();
    entry.resolve('entry');
    assert.equal(await reading, null, 'closing the view takes back what was pressed in it');
});
