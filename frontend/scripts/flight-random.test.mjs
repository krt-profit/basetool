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

/** Notes the toasts of the page in the order they come. */
const TOASTS = ['Error', 'Success']
    .map(
        (kind) =>
            `export function showFrontend${kind}Toast(text) { globalThis.toasts.push(text); }`,
    )
    .join('\n');

const { FlightStore, FlightEditor, StartAttempt, sayChanges, ...intents } = load(
    ['flight-editor', 'flight-following', 'flight-store', 'flight-intents', 'start-attempt'],
    [
        'FlightStore',
        'FlightEditor',
        'StartAttempt',
        'sayChanges',
        'inserting',
        'moving',
        'pinning',
        'removing',
        'replanning',
    ],
    { '/js/kernel/toast.js': TOASTS },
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
    const page = {
        luck,
        time,
        server,
        line,
        alone: luck.chance(0.5),
        asked: [],
        faults: [],
        /** When others changed the flight, as it names its last write. */
        others: new Set(),
        /** Whether the page has to find a flight that runs although it was told that another one is over. */
        hasToFind: false,
    };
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
        told: (status, body) => {
            if (body?.code === 'TRADE_ROUTE_NO_FLIGHT') page.hasToFind = server.flight !== null;
            else if (status === 200) page.hasToFind = false;
        },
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
        visible: () => true,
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
            started: () => {},
            draw: () => {},
            settled: ({ ok }) => ok,
            failed: () => {},
        },
    );
    page.said = globalThis.toasts = [];
    sayChanges(page.store, {});
    page.store.listen((_flight, { foreign }) => {
        checkToasts(page, page.said.splice(0));
        checkDrop(page);
        if (!foreign && page.expected && page.store.flight?.lastWriteAt === page.expected) {
            page.faults.push('the change of another device is told as none');
        }
        if (page.store.flight?.lastWriteAt === page.expected) page.expected = null;
        page.asked.forEach((act) => hear(page, act));
        const { flight, hidden } = page.store;
        page.seen = { flight, hidden };
    });
    page.seen = { flight: null, hidden: false };
    return page;
}

/**
 * Checks that the page only drops a flight that is over or hidden. The writes to a hidden one are forgotten, so
 * nothing the page says later is about them, and it comes back without a word about what others changed.
 */
function checkDrop(page) {
    const { store, server, asked, seen, faults } = page;
    const { flight, hidden } = store;
    if (hidden) {
        page.expected = null;
        asked.forEach((act) => Object.assign(act, { forgotten: true, heard: true }));
    } else if (flight === null && seen.flight && server.runs(seen.flight.id)) {
        faults.push('a flight that runs is dropped');
    }
}

/** Whether the flight shows a write or the flight of its start. */
const isArrived = ({ write, name, like }, { flight }) =>
    write?.state === 'arrived' || (name === 'start' && like(flight));

/** Whether the change of others would look like a write of which the server told nothing. */
const isVague = ({ write }, { flight }) => !write?.told && Boolean(write?.aim.vague?.(flight));

/** Whether a flight that was hidden while an edit ran shows its change. */
const isBackAgain = ({ forgotten, isEdit, like }, { flight }) =>
    forgotten && isEdit === true && like(flight);

/** The writes a toast can be about, by its text. */
const MEANT = {
    'flight.late': (act, { store }) => isArrived(act, store) && !isVague(act, store),
    'flight.vague.route': (act, { store }) =>
        (isArrived(act, store) && isVague(act, store)) || isBackAgain(act, store),
    'flight.not.ended': ({ write, name, on }, { server }) =>
        write?.state === 'lost' && name !== 'start' && !server.runs(on),
};

/** Checks that every toast of one state of the flight is true and that no write gets a second one. */
function checkToasts(page, toasts) {
    const { store, server, asked, seen, others, alone, faults } = page;
    for (const toast of toasts) {
        const text = toast.replace(/<.*/, '');
        if (text in MEANT) {
            const meant = asked.filter((act) => !act.isTold && MEANT[text](act, page));
            if (meant.length === 0) faults.push(`"${text}" is about no write or told twice`);
            meant.forEach((act) => Object.assign(act, { isTold: true }));
        } else if (text === 'flight.foreign') {
            const isNew = (at) =>
                at > (seen.flight?.lastWriteAt ?? '') && at <= store.flight.lastWriteAt;
            const isOwn = asked.some(
                ({ forgotten, was }) => forgotten && was && isNew(was.lastWriteAt),
            );
            if (alone && !isOwn) faults.push('an own change is told as a foreign one');
            if (![...others].some(isNew) && !isOwn) faults.push('nobody else changed the flight');
        } else if (text === 'flight.over') {
            if (server.runs(seen.flight?.id ?? null))
                faults.push('a flight that runs is told as over');
        } else if (text === 'flight.not.hidden') {
            if (!store.hidden || seen.hidden)
                faults.push('a flight is not hidden or told so twice');
        } else faults.push(`nobody knows "${text}"`);
    }
}

/** Takes a state of the flight and checks what the page says about a write once it knows its end. */
function hear(page, act) {
    const { store, faults } = page;
    if (act.forgotten) return;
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
    const { store, server, editor, luck, line, asked } = page;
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
        if (ok) counts(page, { ...mine, liked: mine.liked || mine.like(server.flight) });
        else if (mine.forgotten) return;
        else if (['changed', 'ended', 'refused'].includes(reason)) deny(page, mine);
    });
    if (mine.isEdit) mine.write = editor.pending?.sent;
}

/** Checks that a write whose answer got lost ends with a word, unless a later one took its place. */
function checkEnds({ store, asked, faults }) {
    asked.forEach(({ name, on, write, forgotten }, index) => {
        if (forgotten || write?.state !== 'unknown' || store.awaits(write)) return;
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
    if (server.flight !== flight) page.others.add(server.flight.lastWriteAt);
    const isShown = server.access === 'open' && !store.hidden;
    if (isQuiet && isShown && server.flight !== flight) {
        page.expected = server.flight.lastWriteAt;
    }
    signal();
}

/** Takes the flight or the whole tool from the member for a while, or gives it back. */
function bar({ luck, server }) {
    if (server.access !== 'open') {
        if (luck.chance(0.5)) server.access = 'open';
    } else if (luck.chance(0.1)) server.access = luck.oneOf(['hidden', 'off']);
}

/** Runs one sequence. */
async function run(seed) {
    const page = open(seed);
    const { luck, time, store, editor, server, asked, faults, alone } = page;
    page.net.good = true;
    void store.read();
    await time.pass(5 * SECOND);
    page.net.good = false;
    const isBarred = luck.chance(0.3);
    for (let count = 0; count < ACTIONS; count += 1) {
        if (isBarred) bar(page);
        act(page);
        if (!alone && luck.chance(0.3)) interfere(page);
        await time.pass(luck.upTo(PAUSE));
        checkWord(page);
        checkEnds(page);
    }
    page.net.good = true;
    server.access = 'open';
    await time.pass(REST);
    assert.equal(store.unsure, false, 'something stays unclear');
    if (page.hasToFind && server.flight !== null)
        assert.ok(store.flight || store.hidden, 'the page finds no flight that runs');
    void store.read();
    await time.pass(5 * SECOND);
    assert.deepEqual(store.flight, server.flight);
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
