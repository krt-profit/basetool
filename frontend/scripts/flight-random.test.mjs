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
 * Runs random sequences of writes to a flight over a bad net and checks that the page says nothing wrong
 * about them (REQ-TRADE-156). A failure names the seed of its sequence, which fails again with it.
 */

import assert from 'node:assert/strict';
import test from 'node:test';
import { clock, dice, net, SECOND, Server } from './flight-model.mjs';
import { load } from './route-harness.mjs';

const { FlightStore, FlightEditor, StartAttempt, ...intents } = load(
    ['flight-editor', 'flight-store', 'flight-intents', 'start-attempt'],
    [
        'FlightStore',
        'FlightEditor',
        'StartAttempt',
        'inserting',
        'moving',
        'pinning',
        'removing',
        'replanning',
    ],
);

const SEQUENCES = 2_500;
const ACTIONS = 9;

/** The longest a member waits between two actions. */
const PAUSE = 15 * SECOND;

/** How long the page has to find out about everything once the net is good. */
const REST = 700 * SECOND;

const isTicked = (state, id) => state.loadingJobs.find((one) => one.id === id).actualScu !== null;
const marksText = ({ route }) => JSON.stringify(route.marks ?? []);

/**
 * What a member can do, each with `can` for whether the page offers it, `send` that does it, `still`
 * whether the flight still shows it after the server took it, given the flight at that time, and `like`
 * whether a flight is as it was wanted, whoever did it.
 */
const ACTS = {
    tick: ({ store, luck }, seen) => {
        const id = luck.oneOf(['buy', 'sell']);
        const job = seen.loadingJobs.find((one) => one.id === id);
        const tick = isTicked(seen, id)
            ? { ticked: false }
            : { ticked: true, scu: luck.oneOf([7, 10]), price: 5 };
        const version = (state) => state.loadingJobs.find((one) => one.id === id).version;
        return {
            send: () => store.tick(seen, job, tick),
            still: (now, was) => now?.id === was.id && version(now) === version(was),
            like: (now) =>
                now?.id === seen.id &&
                now.loadingJobs.find((one) => one.id === id).actualScu === (tick.scu ?? null),
        };
    },
    step: ({ store, luck }, seen) => {
        const by = luck.chance(0.8) ? 1 : -1;
        const to = seen.step + by;
        const isThere = (now) => now?.id === seen.id && now.step === to;
        return {
            can: to >= 0 && to <= 2 * (seen.route.stops.length - 1),
            send: () => store.move(seen, by),
            still: isThere,
            like: isThere,
        };
    },
    marks: ({ store, editor, luck }, seen) => {
        const mark = { terminalId: 'd', commodityId: 'gold', side: 'SALE' };
        const marks = seen.route.marks?.length
            ? []
            : [{ ...mark, remainingScu: luck.oneOf([0, 3]) }];
        return {
            can: !editor.busy,
            send: () => store.mark(seen, marks),
            still: sameRoute,
            like: (now) => now?.id === seen.id && marksText(now) === JSON.stringify(marks),
        };
    },
    walk: ({ store, editor, luck }, seen) => {
        const way = luck.oneOf(['undo', 'redo']);
        return {
            can: !editor.busy && seen[`${way}Steps`] > 0,
            send: () => store.walk(seen, way),
            still: (now, was) => sameRoute(now, was) && !hasNoSteps(now),
            like: otherRoute(seen),
        };
    },
    abandon: ({ store, luck }, seen) => {
        const isOver = (now) => now?.id !== seen.id;
        return {
            can: luck.chance(0.3),
            send: () => store.end(seen, 'abandon'),
            still: isOver,
            like: isOver,
        };
    },
    edit: ({ editor, luck }, seen) => {
        const at = luck.oneOf([1, 2, 3]);
        const intent = luck.oneOf([
            () => intents.removing(seen, at),
            () => intents.moving(seen, at, 1),
            () => intents.pinning(seen, at),
            () => intents.inserting(seen, at, { id: 'x', name: 'X' }, 'inserted', false),
            () => intents.replanning('replanned'),
        ])();
        return {
            isEdit: true,
            can: !editor.busy && Boolean(seen.route.stops[at]),
            send: () => editor.run(intent, seen).then((ok) => ({ ok })),
            still: sameRoute,
            like: otherRoute(seen),
        };
    },
};

/** Whether the route was not changed since. */
function sameRoute(now, was) {
    return now?.id === was.id && now.routeCounter === was.routeCounter;
}

/** Whether the route was changed since. The flight does not name who did it. */
function otherRoute(seen) {
    return (now) => now?.id === seen.id && now.routeCounter !== seen.routeCounter;
}

/** Whether a tick emptied the steps back and forth, which alone tell that an undo counts. */
function hasNoSteps({ undoSteps, redoSteps }) {
    return undoSteps + redoSteps === 0;
}

/**
 * Describes a start, which a member can do with or without a flight. Once it counts, the flight has to be the
 * one of its attempt on its route.
 */
const starting = ({ store, luck, faults }, seen) => {
    const routeIndex = luck.oneOf([0, 1]);
    let startId;
    return {
        send: async () => {
            const start = store.start(
                { jobId: 'job', routeIndex, sourceKind: 'COMPUTED' },
                seen?.id ?? null,
            );
            startId = store.ports.attempt.id;
            const outcome = await start;
            const isOnRoute = store.flight?.startedFrom.routeIndex === routeIndex;
            if (outcome.ok && !isOnRoute)
                faults.push('the flight of another route is taken for the start');
            if (outcome.reason === 'earlier' && (isOnRoute || store.flight?.startId !== startId)) {
                faults.push('the flight that runs did not come of an earlier start');
            }
            return outcome;
        },
        still: (now, was) => now?.id === was.id,
        like: (now) => startId !== undefined && now?.startId === startId,
    };
};

/** Opens the store and the editor of a page on the model. */
function open(seed) {
    const luck = dice(seed);
    const time = clock();
    const server = new Server();
    /** The writes to the flight in the order the store sends them, and the edit whose job starts. */
    const line = [];
    const page = { luck, time, server, line, alone: luck.chance(0.5), asked: [], faults: [] };
    const { fetch, state } = net({
        luck,
        time,
        server,
        owner: (isEdit) => (isEdit ? page.editing : line.shift()),
        applied: (mine, now) => {
            if (mine.denied) page.faults.push(`${mine.name} is applied after the page said no`);
            Object.assign(mine, { applied: true, was: now });
        },
        changed: () => page.signal(),
    });
    page.net = state;
    page.signal = () => {
        if (state.good || luck.chance(0.6)) time.later(() => void page.store.read(), SECOND / 5);
    };
    const { later, cancel } = time;
    let attempts = 0;
    const held = new Map();
    const storage = {
        getItem: (key) => held.get(key) ?? null,
        setItem: (key, value) => held.set(key, value),
    };
    page.store = new FlightStore({
        home: '/api/proxy/trade-routes/flight',
        fetch,
        later,
        cancel,
        online: () => true,
        now: () => time.now,
        attempt: new StartAttempt(
            '',
            () => storage,
            () => `attempt-${(attempts += 1)}`,
        ),
    });
    page.editor = new FlightEditor(
        page.store,
        { limits: { shortSearchStops: 5 } },
        {
            fetch,
            later,
            cancel,
            dialogs: {},
            news: { tell: () => {} },
            draw: () => {},
            settled: ({ ok }) => ok,
            failed: () => {},
        },
    );
    page.store.listen((_flight, { foreign }) => {
        if (foreign && page.alone) page.faults.push('an own change is told as a foreign one');
        if (!foreign && page.expected && page.store.flight?.lastWriteAt === page.expected) {
            page.faults.push('the change of another device is told as none');
        }
        if (page.store.flight?.lastWriteAt === page.expected) page.expected = null;
        page.asked.forEach((act) => hear(page, act));
    });
    return page;
}

/** Takes a state of the flight and checks what the page says about a write once it knows its end. */
function hear(page, act) {
    const { store, faults } = page;
    act.liked ||= act.like(store.flight);
    const { heard, write, name, applied, was, still } = act;
    if (write?.state === 'missed' && store.awaits(write) && applied && still(store.flight, was)) {
        faults.push(`${name} is said to be missed on a flight that shows it`);
    }
    if (heard || !['arrived', 'lost'].includes(write?.state)) return;
    act.heard = true;
    if (write.state === 'arrived') counts(page, act);
    else deny(page, act);
}

/** Checks that a write counts, or that the flight is as it was wanted without it. */
function counts({ faults }, { name, applied, liked }) {
    if (!applied && !liked) faults.push(`${name} does not count although the page says so`);
}

/** Checks that a write does not count. */
function deny({ server, faults }, act) {
    const { name, applied, was, still } = act;
    if (applied && still(server.flight, was))
        faults.push(`${name} counts although the page says no`);
    act.denied = true;
}

/** Checks that what the page says is about a write to the flight it shows. */
function checkWord({ store, asked, faults }) {
    const { word, flight } = store;
    const isMeant = ({ name, write, on }) =>
        write?.state === word && (on === (flight?.id ?? null) || (name === 'start' && !flight));
    if (word !== null && !asked.some(isMeant))
        faults.push(`"${word}" is about no write to this flight`);
}

/** Lets the member do something. */
function act(page) {
    const { store, editor, luck, line, asked } = page;
    const seen = store.flight;
    if (luck.chance(0.1)) store.note();
    const starts = seen === null || luck.chance(0.05);
    const name = starts ? 'start' : luck.oneOf(Object.keys(ACTS));
    const { can = true, ...wanted } = starts ? starting(page, seen) : ACTS[name](page, seen);
    if (!can) return;
    const mine = { name, on: seen?.id ?? null, ...wanted };
    asked.push(mine);
    page.expected = null;
    if (mine.isEdit) page.editing = mine;
    else line.push(mine);
    void mine.send().then(({ ok, reason, write }) => {
        mine.write ??= write;
        mine.ended = true;
        if (ok) counts(page, mine);
        else if (reason === 'changed' || reason === 'ended') deny(page, mine);
    });
    if (mine.isEdit) mine.write = editor.pending?.sent;
}

/** Checks that a write whose answer got lost ends with a word, unless a later one took its place. */
function checkEnds({ store, asked, faults }) {
    asked.forEach(({ name, on, write }, index) => {
        if (write?.state !== 'unknown' || store.awaits(write)) return;
        const isOver = name !== 'start' && on !== store.flight?.id;
        const isReplaced = asked.slice(index + 1).some((other) => other.name === name);
        if (!isOver && !isReplaced) faults.push(`${name} stays unclear without a word`);
    });
}

/**
 * Lets another device of the member do something. Unless the page writes meanwhile, whose answer shows the
 * change as well, the page has to tell it as such.
 */
function interfere(page) {
    const { server, luck, signal, store, editor, asked } = page;
    const { flight } = server;
    const isQuiet = !store.unsure && !editor.busy && asked.every(({ ended }) => ended);
    const { id, step, stepCounter, routeCounter } = flight ?? {};
    const to = `/flight/${id}`;
    const start = () => server.start({ startId: `other-${server.writes}`, replacesFlightId: id });
    const change = luck.oneOf([
        () =>
            server.write(`${to}/position`, {
                fromStep: step,
                stepCounter,
                toStep: step > 2 ? step - 1 : step + 1,
            }),
        () => server.write(`${to}/marks`, { routeCounter, marks: [] }),
        () =>
            server.write(`${to}/loading-jobs/buy`, { ...flight.loadingJobs[0], scu: 3, price: 5 }),
        () => server.edit({ base: { flightId: id, routeCounter } }),
    ]);
    if (luck.chance(0.1)) start();
    else if (flight) change();
    if (isQuiet && server.flight !== flight) page.expected = server.flight.lastWriteAt;
    signal();
}

/** Runs one sequence. */
async function run(seed) {
    const page = open(seed);
    const { luck, time, store, editor, server, asked, faults, alone } = page;
    page.net.good = true;
    void store.read();
    await time.pass(5 * SECOND);
    page.net.good = false;
    for (let count = 0; count < ACTIONS; count += 1) {
        act(page);
        if (!alone && luck.chance(0.3)) interfere(page);
        await time.pass(luck.upTo(PAUSE));
        checkWord(page);
        checkEnds(page);
    }
    page.net.good = true;
    await time.pass(REST);
    void store.read();
    await time.pass(5 * SECOND);
    assert.deepEqual(store.flight, server.flight);
    assert.equal(store.unsure, false, 'something stays unclear');
    assert.equal(editor.busy, false, 'an edit never ends');
    assert.ok(
        asked.every(({ ended }) => ended),
        'a write never ends',
    );
    assert.deepEqual(faults, []);
}

test('the page says nothing wrong about its writes in random sequences over a bad net', async () => {
    for (let seed = 1; seed <= SEQUENCES; seed += 1) {
        try {
            await run(seed);
        } catch (error) {
            throw new Error(`the sequence with the seed ${seed} fails: ${error.message}`, {
                cause: error,
            });
        }
    }
});
