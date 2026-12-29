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
import { endWrite, flight, later, load as job } from './flight-harness.mjs';
import { load } from './route-harness.mjs';

const { FlightStore, StartAttempt, editAim, editStops } = load(
    ['route-address', 'flight-store', 'start-attempt'],
    ['FlightStore', 'StartAttempt', 'editAim', 'editStops'],
);

const FLIGHT = '/api/proxy/trade-routes/flight';

/** How long the store waits for an answer, in milliseconds. */
const ANSWER_WITHIN = 10_000;

/** How long a write may stay open after it was sent, in milliseconds. */
const OPEN_FOR = 60_000;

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
        take: () => open.shift(),
        fetch: {
            getJson: async (url) => {
                const { status, body } = await wait(`GET ${url}`);
                if (status === 200 || status === 204) return body;
                throw Object.assign(new Error('read'), { status, problem: body });
            },
            write: async ({ method, url, payload, ...heard }) => {
                const { status, body } = await wait(`${method} ${url}`, payload);
                return endWrite(heard, status, body);
            },
        },
    };
}

/** Builds the attempts of a browser tab, whose storage outlives a page. Their ids tell their order. */
const attemptIn = (held) =>
    new StartAttempt(
        FLIGHT,
        () => ({
            getItem: (key) => held.get(key) ?? null,
            setItem: (key, value) => held.set(key, value),
        }),
        () => {
            held.set('made', (held.get('made') ?? 0) + 1);
            return `attempt-${held.get('made')}`;
        },
    );

/** Opens a store that holds a flight already. */
async function opened(state, online = () => true, held = new Map()) {
    const backend = server();
    const timers = new Map();
    const clock = { now: 0 };
    const tab = { visible: true };
    const store = new FlightStore({
        home: FLIGHT,
        fetch: backend.fetch,
        online,
        later: (run, delay) => {
            const handle = Symbol('timer');
            timers.set(handle, { run, delay });
            return handle;
        },
        cancel: (handle) => timers.delete(handle),
        visible: () => tab.visible,
        now: () => clock.now,
        attempt: attemptIn(held),
    });
    const giveUp = async () => {
        await settle();
        const [[handle, { run, delay }]] = timers;
        assert.equal(delay, ANSWER_WITHIN);
        timers.delete(handle);
        run();
        await settle();
    };
    const heard = [];
    store.listen((shown, change) => heard.push({ shown, ...change }));
    const read = store.read();
    await backend.answer(state ? 200 : 204, state);
    await read;
    backend.sent.length = 0;
    const wait = async (delay) => {
        const [[handle, { run }] = []] = [...timers].filter(([, timer]) => timer.delay === delay);
        assert.ok(handle, `nothing waits for ${delay} ms`);
        timers.delete(handle);
        run();
        await settle();
    };
    return { store, backend, heard, timers, clock, tab, giveUp, wait };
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
    const write = store.move(before, 1);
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
    store.follow(editAim(before, editStops(before.route)));
    for (const routeCounter of [1, 2]) {
        store.read();
        await backend.answer(200, later(before, { routeCounter }, routeCounter));
    }
    assert.deepEqual(
        heard.slice(1).map(({ foreign }) => foreign),
        [false, true],
    );
});

test('the ratings of a flight date from its first read, those of another flight from its own', async () => {
    const before = flight(['a', 'b']);
    const { store, backend } = await opened(before);
    const first = store.rated.asked;
    const reread = async (status, state) => {
        store.read();
        await backend.answer(status, state);
        return store.rated.asked;
    };
    assert.equal(await reread(200, later(before, { step: 1, routeCounter: 1 })), first);
    assert.equal(await reread(204, null), first);
    assert.equal(await reread(200, before), first);
    assert.ok((await reread(200, { ...before, id: 'flight-2' })) > first);
});

test('a rating stays lost while its stop is off the route, until the flight shows it again', async () => {
    const bugs = (id) => ({
        object: { scale: 'BUGS', terminalId: id },
        value: 4,
        members: 3,
        ageDays: 1,
        distribution: null,
    });
    const rated = flight(['a', 'b']);
    const state = (stops) => ({ ...rated, route: { ...rated.route, stops } });
    const [a, b] = rated.route.stops;
    const { store, backend } = await opened(state([a, { ...b, bugs: bugs('b') }]));
    const reread = async (...stops) => {
        store.read();
        await backend.answer(200, state(stops));
        return [...store.rated.lost.values()];
    };
    const [lostAt] = await reread(a, b);
    assert.ok(lostAt > store.rated.asked);
    assert.deepEqual(await reread(a), [lostAt]);
    assert.deepEqual(await reread(a, b), [lostAt]);

    assert.deepEqual(await reread(a, { ...b, bugs: bugs('b') }), []);
    assert.deepEqual(await reread(a), []);
    const [lostAway] = await reread(a, b);
    assert.ok(lostAway > lostAt);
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
    const write = store.move(before, 1);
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
    const first = store.tick(before, one, { ticked: true, scu: 10, price: 5 });
    const second = store.tick(before, two, { ticked: true, scu: 10, price: 5 });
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
    const write = store.tick(before, buy, { ticked: true, scu: 8, price: 5 });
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
        const write = store.tick(before, buy, { ticked: true, scu, price: 5 });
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
        'TRADE_ROUTE_MISSION_FINISHED',
        'PESSIMISTIC_LOCK',
    ]) {
        const { store, backend } = await opened(flight(['a', 'b']));
        const write = store.takeShips(store.flight);
        await backend.answer(409, { code, detail: 'why' });
        await backend.answer(200, store.flight);
        assert.deepEqual(await write, { ok: false, reason: 'refused', message: 'why' });
        assert.deepEqual(backend.calls(), [`POST ${FLIGHT}/flight-1/ships`, `GET ${FLIGHT}`]);
    }
});

test('without a connection nothing is sent and nothing is kept for later', async () => {
    let online = false;
    const { store, backend } = await opened(flight(['a', 'b']), () => online);
    const { flight: seen } = store;
    const refused = await store.tick(seen, seen.loadingJobs[0], { ticked: false });
    assert.deepEqual(refused, { ok: false, reason: 'offline' });
    online = true;
    await settle();
    assert.deepEqual(backend.sent, []);
});

test('a write nobody answers is not sent again, even when the flight cannot be read either', async () => {
    const { store, backend } = await opened(flight(['a', 'b']));
    const write = store.move(store.flight, 1);
    await backend.answer(0);
    await backend.answer(503);
    assert.equal((await write).reason, 'unknown');
    assert.equal(store.flight.step, 0);
    assert.equal(backend.sent.length, 2);
});

test('a write the server stored counts although it answered with an error', async () => {
    const before = flight(['a', 'b']);
    for (const status of [500, 503, 504]) {
        const { store, backend, heard } = await opened(before);
        const write = store.move(before, 1);
        await backend.answer(status, { detail: 'broken' });
        await backend.answer(200, later(before, { step: 1 }));
        assert.deepEqual(await write, { ok: true });
        assert.equal(store.flight.step, 1);
        assert.equal(heard.at(-1).foreign, false);
    }
});

test('a change of the route the server stored counts although it answered with an error', async () => {
    const marks = [
        { terminalId: 'a', commodityId: 'gold', side: 'PURCHASE', remainingScu: 3 },
        { terminalId: 'b', commodityId: 'gold', side: 'SALE', remainingScu: 0 },
    ];
    const before = flight(['a', 'b'], {
        undoSteps: 2,
        redoSteps: 1,
        shipStates: [{ aboard: [], valuesChanged: true }],
    });
    for (const [send, stored] of [
        [
            (store) => store.mark(before, marks),
            { route: { ...before.route, marks: marks.toReversed() } },
        ],
        [
            (store) => store.takeShips(before),
            { shipStates: [{ aboard: [], valuesChanged: false }] },
        ],
        [(store) => store.walk(before, 'undo'), { undoSteps: 1, redoSteps: 2 }],
        [(store) => store.walk(before, 'redo'), { undoSteps: 3, redoSteps: 0 }],
    ]) {
        for (const [shown, ok] of [
            [later(before, { ...stored, routeCounter: 1 }), true],
            [before, false],
        ]) {
            const { store, backend } = await opened(before);
            const write = send(store);
            await backend.answer(500, { detail: 'broken' });
            await backend.answer(200, shown);
            assert.equal((await write).ok, ok);
        }
    }
});

/** Sends a write that nobody confirms and that the flight does not show. */
async function unconfirmed(before, send, status = 504) {
    const page = await opened(before);
    const write = send(page.store);
    await page.backend.answer(status, { detail: 'broken' });
    await page.backend.answer(200, before);
    assert.equal((await write).reason, 'unknown');
    const show = async (state) => {
        page.store.read();
        await page.backend.answer(state ? 200 : 204, state);
        return page.heard.at(-1);
    };
    return { ...page, show };
}

/** The flight once its first loading job is ticked. */
const ticked = (before, extra = {}, minute = 1) =>
    later(
        before,
        {
            loadingJobs: [
                { ...before.loadingJobs[0], actualScu: 10, actualPrice: 5, version: 1, ...extra },
                before.loadingJobs[1],
            ],
        },
        minute,
    );
const TICK = { ticked: true, scu: 10, price: 5 };

test('an unconfirmed write the flight does not show may still arrive, and is an own one then', async () => {
    const before = flight(['a', 'b'], { routeCounter: 4 });
    const [buy] = before.loadingJobs;
    for (const status of [0, 500, 502, 503, 504]) {
        for (const [send, arrived, vague] of [
            [(store) => store.tick(before, buy, TICK), ticked(before), null],
            [(store) => store.move(before, 1), later(before, { step: 1 }), null],
            [(store) => store.end(before, 'abandon'), null, 'over'],
            [(store) => store.end(before, 'finish'), null, 'over'],
        ]) {
            const { show } = await unconfirmed(before, send, status);
            const change = await show(arrived);
            assert.deepEqual([change.shown?.step, change.foreign], [arrived?.step, false]);
            assert.deepEqual([change.late, change.vague], [vague === null, vague]);
        }
    }
});

test('a start nobody confirmed may still arrive', async () => {
    const started = flight(['a', 'b'], { startId: 'attempt-1' });
    const request = { jobId: 'job', routeIndex: 0, sourceKind: 'COMPUTED' };
    const { store, backend, heard } = await opened(null);
    const write = store.start(request, null);
    await backend.answer(504, { detail: 'broken' });
    await backend.answer(204);
    assert.equal((await write).reason, 'unknown');
    store.read();
    await backend.answer(200, started);
    assert.deepEqual([heard.at(-1).foreign, heard.at(-1).late], [false, true]);
});

test('an open write that can no longer arrive makes no foreign change an own one', async () => {
    const before = flight(['a', 'b']);
    const [buy] = before.loadingJobs;
    const { show } = await unconfirmed(before, (store) => store.tick(before, buy, TICK));
    const other = await show(ticked(before, { actualScu: 3 }));
    assert.deepEqual([other.foreign, other.late], [true, false]);
    const same = await show(ticked(before, { version: 2 }, 2));
    assert.deepEqual([same.foreign, same.late], [true, false]);
});

test('an open write is announced once', async () => {
    const before = flight(['a', 'b', 'c']);
    const { show } = await unconfirmed(before, (store) => store.move(before, 1));
    assert.equal((await show(later(before, { step: 1 }))).late, true);
    assert.equal((await show(later(before, { step: 0 }, 2))).late, false);
    const again = await show(later(before, { step: 1 }, 3));
    assert.deepEqual([again.foreign, again.late], [true, false]);
});

test('a write asked for again settles the open one without a word', async () => {
    const before = flight(['a', 'b']);
    const [buy] = before.loadingJobs;
    const { store, backend, heard } = await unconfirmed(before, (held) =>
        held.tick(before, buy, TICK),
    );
    const again = store.tick(before, buy, TICK);
    await backend.answer(409, { detail: 'stale' });
    await backend.answer(200, ticked(before));
    assert.deepEqual(await again, { ok: true });
    assert.deepEqual([heard.at(-1).foreign, heard.at(-1).late], [false, false]);
});

test('an open write shows up with the answer to another one', async () => {
    const before = flight(['a', 'b']);
    const [buy] = before.loadingJobs;
    const { store, backend, heard } = await unconfirmed(before, (held) =>
        held.tick(before, buy, TICK),
    );
    const move = store.move(before, 1);
    await backend.answer(200, { ...ticked(before), step: 1 });
    assert.equal((await move).ok, true);
    assert.deepEqual([heard.at(-1).foreign, heard.at(-1).late], [false, true]);
});

test('a refusal that comes too late closes the open write', async () => {
    const before = flight(['a', 'b']);
    const { store, backend, heard, giveUp } = await opened(before);
    const write = store.move(before, 1);
    await settle();
    await giveUp();
    await backend.answer(409, { detail: 'stale' });
    await backend.answer(200, before);
    assert.deepEqual(await write, { ok: false, reason: 'changed', message: 'stale' });
    await backend.answer(200, before);
    store.read();
    await backend.answer(200, later(before, { step: 1 }));
    assert.deepEqual([heard.at(-1).foreign, heard.at(-1).late], [true, false]);
});

test('a refusal that comes after the time is up is told', async () => {
    const before = flight(['a', 'b']);
    const { store, backend, heard, giveUp } = await opened(before);
    const write = store.move(before, 1);
    await settle();
    await giveUp();
    await settle();
    // The hung write is answered after the read that followed it.
    const [hung, read] = [backend.take(), backend.take()];
    read.resolve({ status: 200, body: before });
    assert.equal((await write).reason, 'unknown');
    assert.equal(store.word, 'unknown');

    hung.resolve({ status: 409, body: { detail: 'stale' } });
    await settle();
    await backend.answer(200, before);
    assert.equal(heard.at(-1).lost, true);
    assert.equal(store.word, 'lost');
});

test('a late confirmation counts although another device changed the flight since', async () => {
    const before = flight(['a', 'b', 'c']);
    const { store, backend, heard, giveUp } = await opened(before);
    const write = store.move(before, 1);
    await settle();
    await giveUp();
    const [hung, read] = [backend.take(), backend.take()];
    read.resolve({ status: 200, body: before });
    assert.equal((await write).reason, 'unknown');

    hung.resolve({ status: 200, body: later(before, { step: 1 }) });
    await settle();
    await backend.answer(200, later(before, { step: 2 }, 2));
    assert.deepEqual([heard.at(-1).late, store.word], [true, null]);
});

test('an open write is given up at the first read a minute after it was sent', async () => {
    const before = flight(['a', 'b', 'c']);
    const { store, timers, clock, backend, show } = await unconfirmed(before, (held) =>
        held.move(before, 1),
    );
    const [[, { run, delay }]] = timers;
    assert.equal(delay, OPEN_FOR);
    clock.now = OPEN_FOR - 1;
    assert.equal((await show(later(before, { pricesChanged: true }))).missed, false);
    assert.equal(store.word, 'unknown');

    clock.now = OPEN_FOR;
    run();
    await backend.answer(503);
    assert.equal(store.word, 'unknown', 'a read that fails tells nothing');
    assert.equal((await show(before)).missed, true);
    assert.equal(store.word, 'missed');

    const next = store.tick(store.flight, before.loadingJobs[0], TICK);
    await backend.answer(200, ticked(before, {}, 4));
    assert.equal((await next).ok, true);
    assert.equal(store.word, null, 'the next write that counts takes the word away');
});

/** Opens a store that gave a write up, as nothing told its end for a minute. */
async function givenUp(before, send) {
    const page = await unconfirmed(before, send);
    page.clock.now = OPEN_FOR;
    assert.equal((await page.show(before)).missed, true);
    return page;
}

test('a write that lands after it was given up counts after all, also once its word is away', async () => {
    const before = flight(['a', 'b', 'c']);
    const [buy] = before.loadingJobs;
    for (const putAway of [
        () => {},
        ({ store }) => store.note(),
        async ({ store, backend }) => {
            const other = store.tick(store.flight, buy, TICK);
            await backend.answer(200, ticked(before));
            await other;
        },
    ]) {
        const page = await givenUp(before, (held) => held.move(before, 1));
        await putAway(page);
        const landed = await page.show({ ...page.store.flight, step: 1, lastWriteAt: 'landed' });
        assert.deepEqual([landed.late, landed.foreign], [true, false]);
        assert.equal(page.store.word, null);
    }
});

test('what is said of a write that was given up changes once the flight changed otherwise', async () => {
    const before = flight(['a', 'b', 'c']);
    const { store, show } = await givenUp(before, (held) => held.move(before, 1));
    const other = await show(later(before, { step: 2 }));
    assert.deepEqual([other.foreign, other.lost], [true, true]);
    assert.equal(store.word, 'lost');
});

test('a write whose word the member put away is not brought up again by another change', async () => {
    const before = flight(['a', 'b', 'c']);
    const { store, show } = await givenUp(before, (held) => held.move(before, 1));
    store.note();
    const other = await show(later(before, { step: 2 }));
    assert.deepEqual([other.foreign, other.lost], [true, false]);
    assert.equal(store.word, null);
});

test('a write that was given up says nothing once its flight is over', async () => {
    const before = flight(['a', 'b', 'c']);
    const { store, show } = await givenUp(before, (held) => held.move(before, 1));
    const over = await show(null);
    assert.deepEqual([over.gone, over.lost], [false, false]);
    assert.equal(store.word, null);
});

test('an edit that counts settles an earlier one that was given up', async () => {
    const before = flight(['a', 'b', 'c']);
    const { store, clock, heard } = await opened(before);
    const wanted = editAim(before, editStops(before.route));
    store.conclude(store.follow(wanted), before);
    clock.now = OPEN_FOR;
    store.take(before, true);
    assert.equal(store.word, 'missed');

    const again = store.follow(wanted);
    again.told = true;
    assert.equal(store.conclude(again, later(before, { routeCounter: 1 })), 'counts');
    assert.deepEqual([heard.at(-1).late, store.word], [false, null]);
});

test('what did not count for a flight that is gone says nothing about the next one', async () => {
    const before = flight(['a', 'b']);
    const { store, show } = await unconfirmed(before, (held) => held.move(before, 1));
    assert.equal((await show(null)).gone, true);
    await show({ ...later(before, {}, 2), id: 'flight-2' });
    assert.equal(store.word, null);
});

test('what the member put away stays away until the write ends', async () => {
    const before = flight(['a', 'b', 'c']);
    const { store, show } = await unconfirmed(before, (held) => held.move(before, 1));
    store.note();
    assert.deepEqual([store.word, store.unsure], [null, true]);
    assert.equal((await show(later(before, { step: 2 }))).lost, true);
    assert.equal(store.word, 'lost');
    store.note();
    assert.equal(store.word, null);
});

test('a write that takes too long is open, and its late answer is read', async () => {
    const before = flight(['a', 'b']);
    const { store, backend, timers, giveUp, heard } = await opened(before);
    const late = store.move(before, 1);
    const next = store.move(before, 1);
    await settle();
    assert.equal(backend.sent.length, 1);

    await giveUp();
    assert.deepEqual(backend.calls(), [`POST ${FLIGHT}/flight-1/position`, `GET ${FLIGHT}`]);
    const moved = later(before, { step: 1 });
    await backend.answer(200, moved);
    assert.equal(backend.sent.length, 2, 'the answer given up is the one still open');
    await backend.answer(200, before);
    assert.equal((await late).reason, 'unknown');

    await backend.answer(200, moved);
    assert.equal((await next).ok, true);
    await backend.answer(200, moved);
    assert.equal(store.flight.step, 1);
    assert.equal(heard.at(-1).foreign, false);
    assert.deepEqual(
        [...timers.values()].map(({ delay }) => delay),
        [OPEN_FOR],
        'only the question for the open write is left',
    );
});

test('a refused value names the reason of the server and shows the flight as it is', async () => {
    const before = flight(['a', 'b']);
    const { store, backend } = await opened(before);
    const write = store.tick(before, before.loadingJobs[0], { ticked: true, scu: 999, price: 5 });
    await backend.answer(400, { detail: 'too much' });
    await backend.answer(200, later(before, { step: 1 }));
    assert.deepEqual(await write, { ok: false, reason: 'refused', message: 'too much' });
    assert.equal(store.flight.step, 1);
});

test('a write is about the flight the member saw, whatever the page holds by now', async () => {
    const before = flight(['a', 'b'], { routeCounter: 4 });
    const other = { ...later(before, { routeCounter: 9 }), id: 'flight-2' };
    const [buy] = before.loadingJobs;
    for (const [send, call, payload] of [
        [
            (store) => store.move(before, 1),
            'POST /flight-1/position',
            { fromStep: 0, toStep: 1, stepCounter: 0 },
        ],
        [
            (store) => store.tick(before, buy, { ticked: false }),
            'PUT /flight-1/loading-jobs/buy',
            { ticked: false, version: 0 },
        ],
        [(store) => store.walk(before, 'undo'), 'POST /flight-1/undo', { routeCounter: 4 }],
        [(store) => store.end(before, 'finish'), 'POST /flight-1/finish', { routeCounter: 4 }],
    ]) {
        const { store, backend } = await opened(other);
        const write = send(store);
        await backend.answer(404, { detail: 'gone' });
        await backend.answer(200, other);
        assert.deepEqual(await write, {
            ok: false,
            reason: 'ended',
            message: 'gone',
            isTold: false,
        });
        const [method, path] = call.split(' ');
        assert.deepEqual(backend.sent[0], { call: `${method} ${FLIGHT}${path}`, payload });
        assert.equal(store.flight.id, 'flight-2');
    }
});

test('a flight starts for the one the member was asked about, also when only the flight tells it', async () => {
    const before = flight(['a', 'b']);
    const started = { ...flight(['c', 'd']), id: 'flight-2', startId: 'attempt-1' };
    const request = { jobId: 'job', routeIndex: 0, sourceKind: 'COMPUTED' };
    for (const [shown, reason] of [
        [started, undefined],
        [before, 'unknown'],
    ]) {
        const { store, backend } = await opened(before);
        const write = store.start(request, 'flight-1');
        await backend.answer(504, { detail: 'broken' });
        await backend.answer(200, shown);
        assert.equal((await write).reason, reason);
        assert.deepEqual(backend.sent[0], {
            call: `POST ${FLIGHT}`,
            payload: { ...request, replacesFlightId: 'flight-1', startId: 'attempt-1' },
        });
    }
});

test('an end nobody confirmed counts once the flight is gone', async () => {
    const { store, backend, heard } = await opened(flight(['a', 'b'], { routeCounter: 4 }));
    const write = store.end(store.flight, 'abandon');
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
    const write = store.walk(store.flight, 'undo');
    await backend.answer(404, { detail: 'gone' });
    await backend.answer(204);
    assert.deepEqual(await write, { ok: false, reason: 'ended', message: 'gone', isTold: false });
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

test('an edit asks for the fixed stops ahead, not for those the server fixes itself', () => {
    const fixed = (state, pinned) => ({
        ...state,
        route: {
            ...state.route,
            stops: state.route.stops.map((stop, index) => ({ ...stop, pinned: pinned[index] })),
        },
    });
    const before = fixed(flight(['a', 'b', 'c']), [false, false, false]);
    const aim = editAim(before, editStops(fixed(before, [false, false, true]).route));
    const after = (pinned) => fixed(later(before, { routeCounter: 1 }), pinned);
    assert.equal(aim.reached(after([true, false, true]), 0), true);
    assert.equal(aim.reached(after([true, false, false]), 0), false);

    const onLeg = (state) => ({ ...state, step: 1 });
    assert.equal(aim.reached(onLeg(after([false, true, true])), 0), true);
});

test('an edit counts although the convoy flew on and back since, which left one more stop fixed', () => {
    const stops = (pinned) =>
        flight(['a', 'b', 'c', 'd']).route.stops.map((stop, index) => ({
            ...stop,
            pinned: pinned[index] === 1,
        }));
    const at = (pinned, extra) =>
        flight(['a', 'b', 'c', 'd'], { route: { stops: stops(pinned) }, ...extra });
    for (const [seen, asked, now, counts] of [
        [[0, 0, 0, 0], [0, 0, 1, 0], [0, 1, 1, 0], true],
        [[0, 0, 0, 0], [0, 0, 1, 0], [0, 1, 0, 0], false],
        [[0, 0, 0, 0], [0, 0, 1, 0], [0, 1, 1, 1], false],
        [[0, 0, 1, 0], [0, 0, 0, 0], [0, 0, 1, 0], false],
    ]) {
        const aim = editAim(at(seen), editStops({ stops: stops(asked) }));
        assert.equal(aim.reached(at(now, { routeCounter: 1 }), 0), counts);
    }
});

test('an edit counts whatever is fixed among the stops the convoy left', () => {
    const at = (pinned, extra) => {
        const seen = flight(['a', 'b', 'c', 'd'], { step: 2, ...extra });
        const stops = seen.route.stops.map((stop, index) => ({ ...stop, pinned: pinned[index] }));
        return { ...seen, route: { ...seen.route, stops } };
    };
    const asked = at([true, false, true, false]);
    const aim = editAim(at([false, false, false, false]), editStops(asked.route));
    assert.ok(aim.reached(at([false, true, true, false], { routeCounter: 1 }), 0));
});

test('a start refused late because another flight runs is no word about the one it replaces', async () => {
    const before = flight(['a', 'b']);
    const { store, backend, giveUp, heard } = await opened(before);
    const write = store.start({ jobId: 'job', routeIndex: 0, sourceKind: 'COMPUTED' }, 'flight-1');
    await giveUp();
    const [hung, read] = [backend.take(), backend.take()];
    read.resolve({ status: 200, body: before });
    const { write: start } = await write;

    hung.resolve({ status: 409, body: { detail: 'runs' } });
    await settle();
    await backend.answer(200, { ...before, id: 'other' });
    assert.equal(start.state, 'lost');
    assert.deepEqual([heard.at(-1).lost, heard.at(-1).gone], [true, false]);
    assert.equal(store.word, null);
});

test('a lost write to a flight the page knows to be over does not stay open', async () => {
    const before = flight(['a', 'b']);
    const { store, backend } = await opened(before);
    const start = store.start({ jobId: 'job', routeIndex: 0, sourceKind: 'COMPUTED' }, 'flight-1');
    const tick = store.tick(before, before.loadingJobs[0], TICK);
    await backend.answer(201, { ...before, id: 'flight-2' });
    await start;
    await backend.answer(502);
    await backend.answer(503);
    assert.equal((await tick).reason, 'ended');
    assert.deepEqual([store.word, store.unsure], [null, false]);
});

test('a lost undo does not count when another device changed the route', async () => {
    const before = flight(['a', 'b', 'c'], { undoSteps: 1 });
    const { store, show } = await unconfirmed(before, (held) => held.walk(before, 'undo'));
    const news = await show(later(before, { routeCounter: 1, undoSteps: 2 }));
    assert.deepEqual([news.late, news.lost, news.foreign], [false, true, true]);
    assert.equal(store.word, 'lost');
});

test('only a refusal says that nothing changed, a lost answer that nobody knows', async () => {
    const before = flight(['a', 'b', 'c']);
    for (const [status, reason] of [
        [409, 'changed'],
        [502, 'lost'],
        [0, 'lost'],
    ]) {
        const { store, backend } = await opened(before);
        const write = store.move(before, 1);
        await backend.answer(status, { detail: 'stale' });
        await backend.answer(200, later(before, { step: 2 }));
        assert.equal((await write).reason, reason);
    }
});

const REQUEST = { jobId: 'job', routeIndex: 0, sourceKind: 'COMPUTED' };

test('an attempt to start outlives a reload of the tab until its flight is seen', async () => {
    const tab = new Map();
    const lost = await opened(null, undefined, tab);
    const start = lost.store.start(REQUEST, null);
    await lost.backend.answer(502);
    await lost.backend.answer(204);
    assert.equal((await start).reason, 'unknown');

    const page = await opened(null, undefined, tab);
    page.store.read();
    await page.backend.answer(200, flight(['a', 'b'], { startId: 'attempt-1' }));
    assert.deepEqual([page.heard.at(-1).foreign, page.heard.at(-1).late], [false, true]);

    const next = page.store.start(REQUEST, 'flight-1');
    await page.backend.answer(502);
    await page.backend.answer(204);
    await next;
    assert.equal(page.backend.sent.at(-2).payload.startId, 'attempt-2');
});

test('a start the server refused keeps its attempt, as an earlier request may be under way', async () => {
    const { store, backend } = await opened(null);
    for (const [status, reason] of [
        [502, 'unknown'],
        [400, 'refused'],
        [409, 'changed'],
        [502, 'unknown'],
    ]) {
        const start = store.start(REQUEST, null);
        await backend.answer(status, {});
        await backend.answer(204);
        assert.equal((await start).reason, reason);
        assert.equal(backend.sent.at(-2).payload.startId, 'attempt-1');
    }
});

test('a storage that refuses keeps the attempt on the page', async () => {
    const refuse = () => {
        throw new Error('storage');
    };
    const attempt = new StartAttempt(FLIGHT, refuse, () => 'id');
    assert.equal(attempt.begin(), 'id');
    assert.equal(attempt.meet('other'), false);
    assert.equal(attempt.meet('id'), true);
    assert.equal(attempt.meet(null), false);
});

test('a lost edit that asks for no other stops tells of a changed route, not of the own one', async () => {
    const before = flight(['a', 'b', 'c']);
    for (const stops of [null, editStops(before.route)]) {
        const { store, heard } = await opened(before);
        store.conclude(store.follow(editAim(before, stops)), before);
        store.take(later(before, { routeCounter: 1 }), true);
        const { late, vague, foreign } = heard.at(-1);
        assert.deepEqual([late, vague, foreign], [false, 'route', false]);
    }
});

test('of two writes to one address the page speaks about the later one, and both may count', async () => {
    const before = flight(['a', 'b', 'c']);
    const [buy] = before.loadingJobs;
    const other = { ticked: true, scu: 3, price: 5 };
    for (const [scu, late, word] of [
        [10, true, 'lost'],
        [3, true, null],
        [7, false, 'lost'],
    ]) {
        const { store, backend, show } = await givenUp(before, (held) =>
            held.tick(before, buy, TICK),
        );
        const again = store.tick(before, buy, other);
        await backend.answer(504);
        await backend.answer(200, before);
        assert.equal((await again).reason, 'unknown');
        assert.equal(store.word, 'unknown');
        const news = await show(ticked(before, { actualScu: scu }));
        assert.deepEqual([news.late, news.foreign, store.word], [late, !late, word], scu);
    }
});

test('the time of an earlier write to the same address passes without a word', async () => {
    const before = flight(['a', 'b', 'c']);
    const [buy] = before.loadingJobs;
    const { store, backend, clock, show } = await unconfirmed(before, (held) =>
        held.tick(before, buy, TICK),
    );
    clock.now = OPEN_FOR / 2;
    const again = store.tick(before, buy, TICK);
    await backend.answer(504);
    await backend.answer(200, before);
    await again;
    clock.now = OPEN_FOR;
    const news = await show(later(before, { pricesChanged: true }));
    assert.deepEqual([news.missed, store.word], [false, 'unknown']);
    clock.now = 2 * OPEN_FOR;
    assert.equal((await show(before)).missed, true);
});

test('a step names the state it was made on, so it is over once the convoy moved on and back', async () => {
    const before = flight(['a', 'b', 'c'], { stepCounter: 4 });
    const { store, backend, show } = await unconfirmed(before, (held) => held.move(before, 1));
    assert.deepEqual(backend.sent[0].payload, { fromStep: 0, toStep: 1, stepCounter: 4 });
    const news = await show(later(before, { step: 0, stepCounter: 6 }));
    assert.deepEqual([news.late, news.lost, store.word], [false, true, 'lost']);
});

test('a shared start nobody confirmed is not concluded from the flight the page knew before', async () => {
    const before = flight(['a', 'b']);
    const { store, backend } = await opened(before);
    const start = store.startShared();
    await backend.answer(503);
    await backend.answer(503);
    assert.deepEqual([(await start).reason, store.word], ['unknown', 'unknown']);

    store.read();
    await backend.answer(204);
    assert.deepEqual([store.flight, store.word], [null, 'unknown']);
});

test('a flight that took the place of the known one tells nothing about a shared start either', async () => {
    const before = flight(['a', 'b']);
    const { store, backend } = await opened(before);
    const tick = store.tick(before, before.loadingJobs[0], TICK);
    const start = store.startShared();
    await backend.answer(404, { code: 'TRADE_ROUTE_NO_FLIGHT' });
    await backend.answer(200, { ...before, id: 'flight-2' });
    assert.equal((await tick).reason, 'ended');
    await backend.answer(503);
    await backend.answer(503);
    assert.equal((await start).reason, 'unknown');
});

test('a flight the member may no longer see is gone with everything the page waited for', async () => {
    const before = flight(['a', 'b']);
    const page = await unconfirmed(before, (held) =>
        held.tick(before, before.loadingJobs[0], TICK),
    );
    const { store, backend, heard } = page;
    store.read();
    await backend.answer(403);
    assert.deepEqual(
        [store.flight, store.hidden, store.waits, store.word],
        [null, true, false, null],
    );
    const { foreign, gone, lost } = heard.at(-1);
    assert.deepEqual([foreign, gone, lost], [true, false, false]);

    store.read();
    await backend.answer(200, before);
    assert.equal(store.hidden, false);
});

test('a flight whose place is gone is over like one the server knows nothing of', async () => {
    const before = flight(['a', 'b']);
    for (const [status, body] of [
        [204, null],
        [404, null],
        [404, { code: 'NOT_FOUND' }],
    ]) {
        const page = await unconfirmed(before, (held) =>
            held.tick(before, before.loadingJobs[0], TICK),
        );
        const { store, backend, heard } = page;
        store.read();
        await backend.answer(status, body);
        assert.deepEqual(
            [store.flight, store.hidden, store.waits, store.word],
            [null, false, false, null],
        );
        assert.equal(heard.at(-1).gone, true);
    }
});

test('a server that failed or whose route tool is off says nothing about the flight', async () => {
    const before = flight(['a', 'b']);
    for (const [status, body] of [
        [503, null],
        [404, { code: 'TRADE_ROUTES_DISABLED' }],
    ]) {
        const { store, backend, heard } = await opened(before);
        const told = heard.length;
        const read = store.read();
        await backend.answer(status, body);
        assert.equal(await read, false);
        assert.ok(store.flight !== null);
        assert.equal(heard.length, told);
    }
});

test('a step to a flight that is over is refused, whatever the read after it says', async () => {
    const before = flight(['a', 'b']);
    for (const [status, body, reason] of [
        [200, before, 'changed'],
        [204, null, 'ended'],
        [404, null, 'ended'],
        [403, null, 'hidden'],
        [503, null, 'ended'],
        [404, { code: 'TRADE_ROUTES_DISABLED' }, 'ended'],
    ]) {
        const { store, backend } = await opened(before);
        const step = store.move(before, 1);
        await backend.answer(404, { code: 'TRADE_ROUTE_NO_FLIGHT', detail: 'over' });
        await backend.answer(status, body);
        assert.equal((await step).reason, reason, String(status));
        assert.deepEqual([store.waits, store.word], [false, null]);
    }
});

test('a write while the route tool is off is refused with its reason', async () => {
    const before = flight(['a', 'b']);
    const { store, backend } = await opened(before);
    const off = { code: 'TRADE_ROUTES_DISABLED', detail: 'off' };
    const step = store.move(before, 1);
    await backend.answer(404, off);
    await backend.answer(404, off);
    assert.deepEqual(await step, { ok: false, reason: 'refused', message: 'off' });
    assert.equal(store.waits, false);
});

test('a write to a flight the member may no longer see ends with what the server said', async () => {
    const before = flight(['a', 'b']);
    for (const [status, reason] of [
        [403, 'refused'],
        [404, 'hidden'],
        [503, 'hidden'],
    ]) {
        for (const send of [
            (store) => store.tick(before, before.loadingJobs[0], TICK),
            (store) => store.end(before, 'finish'),
        ]) {
            const { store, backend } = await opened(before);
            const write = send(store);
            await backend.answer(status, { detail: 'not yours' });
            await backend.answer(403);
            const outcome = await write;
            assert.deepEqual([outcome.ok, outcome.reason], [false, reason]);
            assert.deepEqual([store.flight, store.waits], [null, false]);
        }
    }
});

test('the answer that a flight is over holds although nobody can read it', async () => {
    const before = flight(['a', 'b']);
    for (const [code, reason] of [
        ['TRADE_ROUTE_NO_FLIGHT', 'ended'],
        ['NOT_FOUND', 'unknown'],
    ]) {
        const { store, backend } = await opened(before);
        const tick = store.tick(before, before.loadingJobs[0], TICK);
        await backend.answer(404, { code, detail: 'gone' });
        await backend.answer(503);
        assert.equal((await tick).reason, reason, code);
        assert.equal(store.flight === null, reason === 'ended');
    }
});

/** The answer to a write to a flight that is over. */
const OVER = { code: 'TRADE_ROUTE_NO_FLIGHT', detail: 'over' };

/** The pauses between two reads nobody answers, in milliseconds. */
const PAUSES = [5_000, 10_000, 20_000, 40_000, 60_000, 60_000];

/** What a start needs beside the flight it replaces. */
const ROUTE = { jobId: 'job', routeIndex: 0, sourceKind: 'COMPUTED' };

test('a late refusal about the flight before leaves the one that runs alone', async () => {
    const before = flight(['a', 'b']);
    const { store, backend, timers } = await opened(before);
    const start = store.start(ROUTE, before.id);
    const step = store.move(before, 1);
    const next = flight(['a', 'b'], {
        id: 'next',
        startId: 'attempt-1',
        startedFrom: { jobId: 'job', routeIndex: 0 },
    });
    await backend.answer(201, next);
    assert.equal((await start).ok, true);
    await backend.answer(404, OVER);
    await backend.answer(503);
    assert.equal((await step).reason, 'ended');
    assert.equal(store.flight?.id, 'next');
    assert.equal(timers.size, 0);
});

test('after a flight that is over the page finds the one another device started by itself', async () => {
    const before = flight(['a', 'b']);
    const { store, backend, heard, wait, timers } = await opened(before);
    const step = store.move(before, 1);
    await backend.answer(404, OVER);
    await backend.answer(503);
    assert.equal((await step).reason, 'ended');
    assert.equal(store.flight, null);

    await wait(PAUSES[0]);
    await backend.answer(503);
    await wait(PAUSES[1]);
    await backend.answer(200, flight(['a', 'b'], { id: 'next' }));
    assert.equal(store.flight.id, 'next');
    assert.equal(heard.at(-1).foreign, true);
    assert.equal(timers.size, 0, 'and rests then');
});

test('a write without an end is asked for again in growing pauses until somebody answers', async () => {
    const before = flight(['a', 'b']);
    const { store, backend, heard, clock, wait, timers } = await opened(before);
    const step = store.move(before, 1);
    await settle();
    clock.now = 500;
    await backend.answer(503);
    await backend.answer(503);
    assert.equal((await step).reason, 'unknown');
    for (const pause of PAUSES) {
        await wait(pause);
        await backend.answer(503);
        assert.equal(store.word, 'unknown');
    }
    await wait(PAUSES.at(-1));
    await backend.answer(200, later(before, { step: 1 }));
    assert.equal(heard.at(-1).late, true);
    assert.equal(store.waits, false);
    assert.ok([...timers.values()].every(({ delay }) => !PAUSES.includes(delay)));

    void store.move(store.flight, 1);
    await backend.answer(503);
    await backend.answer(503);
    await wait(PAUSES[0]);
    assert.equal(backend.waiting(), 1, 'the next one begins anew');
});

test('a page that waits for nothing does not repeat a read that failed', async () => {
    const before = flight(['a', 'b']);
    const { store, backend, timers } = await opened(before);
    void store.read();
    await backend.answer(503);
    assert.equal(timers.size, 0);

    void store.move(before, 1);
    await backend.answer(404, OVER);
    await backend.answer(503);
    assert.deepEqual(
        [...timers.values()].map(({ delay }) => delay),
        PAUSES.slice(0, 1),
    );
    void store.read();
    await backend.answer(200, flight(['a', 'b'], { id: 'next' }));
    assert.equal(timers.size, 0, 'somebody answered before the pause was over');
    void store.read();
    await backend.answer(503);
    assert.equal(timers.size, 0, 'and the page knows what runs');
});

test('a write confirmed after its time is read again until somebody shows it', async () => {
    const before = flight(['a', 'b']);
    const { store, backend, heard, clock, giveUp, wait } = await opened(before);
    const step = store.move(before, 1);
    await giveUp();
    const [hung, read] = [backend.take(), backend.take()];
    read.resolve({ status: 200, body: before });
    await step;
    clock.now = OPEN_FOR;
    store.take(before, true);
    assert.equal(store.word, 'missed');

    const moved = later(before, { step: 1 });
    hung.resolve({ status: 200, body: moved });
    await backend.answer(503);
    await wait(PAUSES[0]);
    await backend.answer(200, moved);
    assert.deepEqual([heard.at(-1).late, store.word], [true, null]);
});

test('a write after the end of its flight knows whether the page told that end', async () => {
    const before = flight(['a', 'b']);
    const next = flight(['a', 'b'], { id: 'next', startId: 'attempt-1' });
    for (const [first, now, isTold] of [
        [null, null, true],
        [(store) => store.end(before, 'abandon'), null, true],
        [(store) => store.start(ROUTE, before.id), next, false],
    ]) {
        const { store, backend } = await opened(before);
        if (first) {
            void first(store);
            await backend.answer(503);
            await backend.answer(503);
        }
        void store.move(before, 1);
        await backend.answer(503);
        await backend.answer(503);
        const tick = store.tick(before, before.loadingJobs[0], TICK);
        await backend.answer(404, OVER);
        await backend.answer(200, now);
        assert.deepEqual(await tick, { ok: false, reason: 'ended', message: 'over', isTold });
    }
});

test('a pause that ends during another read asks for none beside it', async () => {
    const before = flight(['a', 'b']);
    const { store, backend, timers, wait } = await opened(before);
    void store.move(before, 1);
    await backend.answer(503);
    await backend.answer(503);
    void store.read();
    await settle();
    await wait(PAUSES[0]);
    await backend.answer(503);
    assert.equal(backend.waiting(), 0);
    assert.ok([...timers.values()].some(({ delay }) => delay === PAUSES[1]));
});

test('a lost end and a lost start are told by the flight that runs now', async () => {
    const before = flight(['a', 'b']);
    const end = (store) => store.end(before, 'abandon');
    const start = (store) => store.startShared();
    for (const sends of [
        [end, start],
        [start, end],
    ]) {
        const { store, backend, heard } = await opened(before);
        for (const send of sends) {
            void send(store);
            await backend.answer(503);
            await backend.answer(503);
        }
        void store.read();
        await backend.answer(200, flight(['a', 'b'], { id: 'next', startId: 'theirs' }));
        const { vague, over } = heard.at(-1);
        assert.deepEqual([vague, over], ['flight', true]);
    }
});

test('a flight that is over or hidden is told once for all writes that waited in line', async () => {
    const own = flight(['a', 'b']);
    for (const [before, read, reason] of [
        [own, 503, 'ended'],
        [own, 204, 'ended'],
        [own, 403, 'hidden'],
        [{ ...own, mission: {} }, 503, 'hidden'],
    ]) {
        const { store, backend } = await opened(before);
        const writes = [
            store.tick(before, before.loadingJobs[0], TICK),
            store.move(before, 1),
            store.end(before, 'abandon'),
        ];
        const told = [];
        for (const write of writes.slice(0, 2)) {
            await backend.answer(404, OVER);
            await backend.answer(read);
            told.push(await write);
        }
        assert.deepEqual(
            told.map((outcome) => [outcome.reason, outcome.isTold]),
            [
                [reason, false],
                [reason, true],
            ],
        );
    }
});

test('a start while the last flight is hidden stays unclear without an answer', async () => {
    const { store, backend } = await opened(flight(['a', 'b']));
    void store.read();
    await backend.answer(403);
    const start = store.start(ROUTE, null);
    await backend.answer(503);
    await backend.answer(503);
    assert.equal((await start).reason, 'unknown');
});

test('the minute of a write that waited in line begins when it is sent', async () => {
    const before = flight(['a', 'b']);
    const { store, backend, clock, timers } = await opened(before);
    void store.move(before, 1);
    const tick = store.tick(before, before.loadingJobs[0], TICK);
    await settle();
    clock.now = 20_000;
    await backend.answer(200, later(before, { step: 1 }));
    await backend.answer(503);
    await backend.answer(503);
    assert.equal((await tick).write.sentAt, clock.now);
    assert.ok([...timers.values()].some(({ delay }) => delay === OPEN_FOR));
});

test('a write to a hidden flight that nobody answers does not count', async () => {
    const before = flight(['a', 'b']);
    const { store, backend, heard } = await opened(before);
    const writes = [store.move(before, 1), store.end(before, 'abandon')];
    for (const read of [403, 503]) {
        await backend.answer(503);
        await backend.answer(read);
    }
    const [, end] = await Promise.all(writes);
    assert.deepEqual([end.ok, end.reason, store.hidden], [false, 'hidden', true]);

    void store.read();
    await backend.answer(200, before);
    assert.deepEqual([store.flight?.id, heard.at(-1).foreign], [before.id, false]);
});

test('a page nobody looks at asks for nothing again', async () => {
    const before = flight(['a', 'b']);
    const { store, backend, clock, tab, wait, timers } = await opened(before);
    void store.move(before, 1);
    await settle();
    clock.now = 500;
    await backend.answer(503);
    await backend.answer(503);
    await wait(PAUSES[0]);
    await backend.answer(503);
    tab.visible = false;
    await wait(PAUSES[1]);
    assert.equal(backend.waiting(), 0);
    assert.ok([...timers.values()].every(({ delay }) => !PAUSES.includes(delay)));

    tab.visible = true;
    void store.read();
    await backend.answer(503);
    await wait(PAUSES[0]);
    assert.equal(backend.waiting(), 1, 'the return begins anew');
});

test('a start whose flight is over takes its word along although nobody can read', async () => {
    const before = flight(['a', 'b']);
    const { store, backend } = await opened(before);
    const told = [];
    store.listen(() => told.push(store.word));
    const start = store.start(ROUTE, before.id);
    await backend.answer(503);
    await backend.answer(503);
    assert.equal((await start).reason, 'unknown');
    assert.equal(told.at(-1), 'unknown');
    const again = store.start(ROUTE, before.id);
    await backend.answer(409, { code: 'TRADE_ROUTE_FLIGHT_START_USED' });
    await backend.answer(503);
    assert.equal((await again).reason, 'used');
    assert.deepEqual([store.word, told.at(-1)], [null, null]);
});

test('a start refused for want of a flight says nothing about the one that shows', async () => {
    const before = flight(['a', 'b']);
    const { store, backend } = await opened(before);
    const start = store.startShared();
    await backend.answer(404, OVER);
    await backend.answer(503);
    assert.deepEqual(await start, { ok: false, reason: 'refused', message: 'over' });
    assert.deepEqual([store.flight?.id, store.waits], [before.id, false]);
});

test('a change that shows once the member may see the flight again is not told as another device', async () => {
    const before = flight(['a', 'b']);
    const { store, backend, heard } = await opened(before);
    store.read();
    await backend.answer(403);
    store.read();
    await backend.answer(200, before);
    assert.deepEqual([store.flight?.id, heard.at(-1).foreign], [before.id, false]);
});

test('a flight that was read takes the reason of the earlier failure away', async () => {
    const { store, backend } = await opened(null);
    const refused = store.read();
    await backend.answer(503);
    await refused;
    assert.equal(store.failure?.status, 503);
    const read = store.read();
    await backend.answer(200, flight(['a', 'b']));
    await read;
    assert.equal(store.failure, null);
});
