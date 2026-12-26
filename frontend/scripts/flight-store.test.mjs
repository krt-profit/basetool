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

/** Tests of what a page holds of the member's flight and how it writes to it. */

import assert from 'node:assert/strict';
import test from 'node:test';
import { flight, later, load as job } from './flight-harness.mjs';
import { load } from './route-harness.mjs';

const { FlightStore } = load(['flight-store'], ['FlightStore']);

const FLIGHT = '/api/proxy/trade-routes/flight';

/** Lets everything that is due run. */
const settle = () => new Promise((resolve) => setImmediate(resolve));

/** A server whose answers the test hands out one by one. */
function server() {
    const open = [];
    const sent = [];
    const wait = (call, payload) => {
        sent.push({ call, payload });
        const answer = Promise.withResolvers();
        open.push(answer);
        return answer.promise;
    };
    return {
        sent,
        calls: () => sent.map(({ call }) => call),
        answer: async (status, body = null) => {
            await settle();
            assert.ok(open.length > 0, 'nobody asked');
            open.shift().resolve({ status, body });
            await settle();
        },
        waiting: () => open.length,
        fetch: {
            getJson: async (url) => {
                const { status, body } = await wait(`GET ${url}`);
                if (status === 200 || status === 204) return body;
                throw Object.assign(new Error('read'), { status });
            },
            write: async ({ method, url, payload, onError, onNetworkError }) => {
                const { status, body } = await wait(`${method} ${url}`, payload);
                if (status === 0) onNetworkError();
                else if (status >= 400) onError(status, body);
                return { ok: status >= 200 && status < 300, status, body };
            },
        },
    };
}

/** Opens a store that holds a flight already. */
async function opened(state, online = () => true) {
    const backend = server();
    const store = new FlightStore({ fetch: backend.fetch, online });
    const heard = [];
    store.listen((shown, change) => heard.push({ shown, ...change }));
    const read = store.read();
    await backend.answer(state ? 200 : 204, state);
    await read;
    backend.sent.length = 0;
    return { store, backend, heard };
}

test('a member who flies nothing holds no flight, a read without an answer says nothing', async () => {
    const { store, backend } = await opened(null);
    assert.equal(store.known, true);
    assert.equal(store.flight, null);

    const lost = store.read();
    await backend.answer(503);
    assert.equal(await lost, false);
    assert.equal(store.known, true);
});

test('a signal shows the change of another device and names it as such', async () => {
    const before = flight(['a', 'b']);
    const { store, backend, heard } = await opened(before);
    assert.equal(heard.at(-1).foreign, false);

    store.read();
    await backend.answer(200, later(before, { step: 1 }));

    assert.equal(heard.length, 2);
    assert.equal(heard.at(-1).shown.step, 1);
    assert.equal(heard.at(-1).foreign, true);
});

test('the echo of an own write and a state that stayed tell nobody', async () => {
    const before = flight(['a', 'b']);
    const { store, backend, heard } = await opened(before);
    const moved = later(before, { step: 1 });
    const write = store.move(1);
    await backend.answer(200, moved);
    assert.deepEqual(await write, { ok: true, body: moved });
    assert.equal(heard.at(-1).foreign, false);

    store.read();
    await backend.answer(200, structuredClone(moved));
    assert.equal(heard.length, 2);
});

test('the route an own edit brought about is no foreign change, the one after it is', async () => {
    const before = flight(['a', 'b']);
    const { store, backend, heard } = await opened(before);
    store.awaited = true;
    for (const routeCounter of [1, 2]) {
        store.read();
        await backend.answer(200, later(before, { routeCounter }, routeCounter));
    }
    assert.deepEqual(
        heard.slice(1).map(({ foreign }) => foreign),
        [false, true],
    );
});

test('newer prices show without a word about another device', async () => {
    const before = flight(['a', 'b']);
    const { store, backend, heard } = await opened(before);
    store.read();
    await backend.answer(200, { ...before, pricesChanged: true });
    assert.equal(heard.at(-1).shown.pricesChanged, true);
    assert.equal(heard.at(-1).foreign, false);
});

test('a read that a write overtook is thrown away and repeated', async () => {
    const before = flight(['a', 'b']);
    const { store, backend } = await opened(before);
    const read = store.read();
    await settle();
    const write = store.move(1);
    await settle();
    assert.deepEqual(backend.calls(), [`GET ${FLIGHT}`, `POST ${FLIGHT}/flight-1/position`]);

    await backend.answer(200, before);
    assert.equal(backend.waiting(), 1, 'the repeated read waits for the write');
    const moved = later(before, { step: 1 });
    await backend.answer(200, moved);
    await write;
    assert.equal(store.flight.step, 1);
    await backend.answer(200, moved);
    assert.equal(await read, true);
    assert.equal(store.flight.step, 1);
});

test('writes go out one after the other', async () => {
    const before = flight(['a', 'b'], {
        loadingJobs: [job('one', 0, 'PURCHASE'), job('two', 0, 'PURCHASE')],
    });
    const { store, backend } = await opened(before);
    const [one, two] = before.loadingJobs;
    const first = store.tick(one, { ticked: true, scu: 10, price: 5 });
    const second = store.tick(two, { ticked: true, scu: 10, price: 5 });
    await settle();
    assert.equal(backend.sent.length, 1);
    assert.deepEqual(backend.sent[0].payload, { ticked: true, scu: 10, price: 5, version: 0 });
    await backend.answer(200, later(before, {}));
    await backend.answer(200, later(before, {}, 2));
    assert.equal((await first).ok && (await second).ok, true);
});

test('a tick without an answer counts when the flight shows its values', async () => {
    const before = flight(['a', 'b']);
    const { store, backend, heard } = await opened(before);
    const [buy, sell] = before.loadingJobs;
    const done = later(before, {
        loadingJobs: [{ ...buy, actualScu: 8, actualPrice: 5, version: 1 }, sell],
    });
    const write = store.tick(buy, { ticked: true, scu: 8, price: 5 });
    await backend.answer(0);
    await backend.answer(200, done);
    assert.deepEqual(await write, { ok: true });
    assert.equal(heard.at(-1).foreign, false);
    assert.deepEqual(backend.calls(), [`PUT ${FLIGHT}/flight-1/loading-jobs/buy`, `GET ${FLIGHT}`]);
});

test('a repeated tick that answers 409 counts, one with other values does not', async () => {
    const before = flight(['a', 'b']);
    const [buy, sell] = before.loadingJobs;
    const done = later(before, {
        loadingJobs: [{ ...buy, actualScu: 8, actualPrice: 5, version: 1 }, sell],
    });
    for (const [scu, outcome] of [
        [8, { ok: true }],
        [9, { ok: false, reason: 'changed', message: 'stale' }],
    ]) {
        const { store, backend } = await opened(before);
        const write = store.tick(buy, { ticked: true, scu, price: 5 });
        await backend.answer(409, { detail: 'stale' });
        await backend.answer(200, done);
        assert.deepEqual(await write, outcome);
        assert.equal(store.flight.loadingJobs[0].actualScu, 8);
    }
});

test('a refusal of the state as it is names its reason and is no foreign change', async () => {
    for (const code of [
        'TRADE_ROUTE_FLIGHT_CARGO_ABOARD',
        'TRADE_ROUTE_BASE_NOT_USABLE',
        'TRADE_ROUTE_FLIGHT_NOT_PLANNABLE',
    ]) {
        const { store, backend } = await opened(flight(['a', 'b']));
        const asked = backend.calls().length;
        const write = store.writeRoute('POST', 'ships');
        await backend.answer(409, { code, detail: 'why' });
        assert.deepEqual(await write, { ok: false, reason: 'refused', message: 'why' });
        assert.equal(backend.calls().length, asked + 1);
    }
});

test('without a connection nothing is sent and nothing is kept for later', async () => {
    let online = false;
    const { store, backend } = await opened(flight(['a', 'b']), () => online);
    const refused = await store.tick(store.flight.loadingJobs[0], { ticked: false });
    assert.deepEqual(refused, { ok: false, reason: 'offline' });
    online = true;
    await settle();
    assert.deepEqual(backend.sent, []);
});

test('a write nobody answers is not sent again, even when the flight cannot be read either', async () => {
    const { store, backend } = await opened(flight(['a', 'b']));
    const write = store.move(1);
    await backend.answer(0);
    await backend.answer(503);
    assert.deepEqual(await write, { ok: false, reason: 'offline' });
    assert.equal(store.flight.step, 0);
    assert.equal(backend.sent.length, 2);
});

test('a refused value names the reason of the server and changes nothing', async () => {
    const { store, backend } = await opened(flight(['a', 'b']));
    const write = store.tick(store.flight.loadingJobs[0], { ticked: true, scu: 999, price: 5 });
    await backend.answer(400, { detail: 'too much' });
    assert.deepEqual(await write, { ok: false, reason: 'refused', message: 'too much' });
    assert.equal(backend.sent.length, 1);
});

test('an end nobody confirmed counts once the flight is gone', async () => {
    const { store, backend, heard } = await opened(flight(['a', 'b'], { routeCounter: 4 }));
    const write = store.end('abandon');
    await backend.answer(0);
    assert.deepEqual(backend.sent[0], {
        call: `POST ${FLIGHT}/flight-1/abandon`,
        payload: { routeCounter: 4 },
    });
    await backend.answer(204);
    assert.deepEqual(await write, { ok: true });
    assert.equal(heard.at(-1).shown, null);
    assert.equal(heard.at(-1).foreign, false);
});

test('a write to a flight that ended elsewhere says so', async () => {
    const { store, backend } = await opened(flight(['a', 'b']));
    const write = store.writeRoute('POST', 'undo');
    await backend.answer(404, { detail: 'gone' });
    await backend.answer(204);
    assert.deepEqual(await write, { ok: false, reason: 'ended', message: 'gone' });
});

test('a listener that left hears nothing more', async () => {
    const before = flight(['a', 'b']);
    const { store, backend } = await opened(before);
    let heard = 0;
    const leave = store.listen(() => (heard += 1));
    leave();
    store.read();
    await backend.answer(200, later(before, { step: 1 }));
    assert.equal(heard, 0);
});
