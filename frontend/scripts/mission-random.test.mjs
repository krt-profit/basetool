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
 * Runs random sequences on the tab of a mission whose flight others fly, end, start and take from the member,
 * over a net that loses answers and reads, and checks that the page neither shows a flight that is over nor
 * leaves a write without a word (REQ-TRADE-156, REQ-TRADE-162). A failure names the seed of its sequence.
 */

import assert from 'node:assert/strict';
import test from 'node:test';
import { dice, Server } from './flight-model.mjs';
import { elapse, stopClock } from './flight-page.mjs';
import { ONE, PLAN, ROUTES, summary, tab, unit } from './mission-page.mjs';
import { job } from './route-harness.mjs';
import { settle } from './route-page.mjs';

const SEQUENCES = 100;
const ACTIONS = 12;

/** How long the buttons that move the convoy rest, in milliseconds. */
const REST = 500;

const FLIGHT = `${ONE}/flight`;
const LAYER = 'flight-layer';
const CREW = 'alpha';

/** The writes to a flight below its address. */
const WRITES = [
    'POST position',
    'PUT loading-jobs/buy',
    'PUT loading-jobs/sell',
    'POST undo',
    'POST redo',
    'POST finish',
    'POST abandon',
];

const LOST = { status: 503 };
const DENIED = { status: 403, body: { code: 'ACCESS_DENIED', detail: 'denied' } };
const OVER = { status: 404, body: { code: 'TRADE_ROUTE_NO_FLIGHT', detail: 'over' } };

/** The refusals that leave it to a read what became of the flight. */
const NEEDS_READ = [OVER.body.code, 'TRADE_ROUTE_FLIGHT_CHANGED'];

const OFF = { status: 404, body: { code: 'TRADE_ROUTES_DISABLED', detail: 'off' } };

/** What the page says while nobody knows what became of a write, and what ends that. */
const UNCLEAR = /flight\.(not|start)\.unknown/;
const RESOLVED =
    /flight\.(late|vague|over)|flight\.not\.(ended|lost|missed|hidden|changed)|flight\.start\.(missed|refused|other|used)|denied|off/;

/** What the member can press in the flight, and on the tab. */
const FLYING = ['on', 'back', 'finish', 'abandon', 'adjust', 'noted', 'again', 'drop']
    .map((act) => `[data-flight-act="${act}"]`)
    .concat(['replan', 'undo', 'redo'].map((edit) => `[data-route-edit="${edit}"]`))
    .concat(['[data-flight-tick]']);
const ON_TAB = ['[data-mission-open]'].concat(
    ['start', 'join', 'watch'].map((act) => `[data-mission-flight="${act}"]`),
);

/** What a member without a part in the flight finds nowhere. */
const FOR_FLIERS = ['on', 'back', 'finish', 'adjust', 'again']
    .map((act) => `[data-flight-act="${act}"]`)
    .concat(['[data-route-edit]', '[data-flight-tick]']);

/** What tells, by the last part of its address, whether a flight is as a write to it wants it. */
const WANTED = {
    position:
        ({ toStep }) =>
        ({ step }) =>
            step === toStep,
    'loading-jobs':
        ({ scu = null }, id) =>
        ({ loadingJobs }) =>
            loadingJobs.find((one) => one.id === id).actualScu === scu,
    undo:
        ({ routeCounter }) =>
        (now) =>
            now.routeCounter !== routeCounter,
};

/** Writes the stops of a route or an edit, and which of them are fixed. */
const stopsOf = ({ stops }) =>
    stops.map(({ terminalId, pinned }) => `${terminalId} ${pinned === true}`).join();

/** The flight of the mission on the server, which the member may lose the right to fly or to see. */
class MissionServer extends Server {
    constructor() {
        super();
        this.flies = true;
        /** Whether the member may no longer see the mission. */
        this.hidden = false;
        /** Whether the route tool is switched off. */
        this.off = false;
        this.ended = [];
        /** How often others changed the flight. */
        this.foreign = 0;
        /** The flights that are over. */
        this.over = new Set();
        this.flight = null;
    }

    get flight() {
        return this.states?.at(-1) ?? null;
    }

    /** Keeps every state the flight had. */
    set flight(state) {
        (this.states ??= []).push(state);
    }

    /** Starts the flight of the fleet, or finds the one that runs. */
    start({ startId }) {
        if (this.flight) return { status: 200, body: this.flight };
        const answer = super.start({ startId });
        if (answer.status !== 201) return answer;
        const mission = {
            missionId: 'm',
            missionRouteId: 'm1',
            unitIds: [CREW],
            flies: true,
            manages: true,
        };
        return { ...this.store({ sourceKind: 'MISSION', mission }), status: 201 };
    }

    /** Takes a write to the flight. */
    write(url, payload) {
        const [id, what] = url.split('/flight/')[1].split('/');
        if (this.flight?.id !== id) return OVER;
        if (what !== 'finish' && what !== 'abandon') return super.write(url, payload);
        if (this.flight.routeCounter !== payload.routeCounter) {
            return super.write(`/flight/${id}/undo`, payload);
        }
        return { status: 200, body: { historyEntryId: this.end() } };
    }

    /** Ends the flight. */
    end() {
        const { id } = this.flight;
        const line = {
            id: `ended-${id}`,
            title: 'a → b',
            outcome: 'ABANDONED',
            stopReached: 1,
            endedAt: '2026-01-01T12:00:00Z',
            earned: 900,
            planned: 1000,
        };
        this.ended.unshift(line);
        this.over.add(id);
        this.flight = null;
        return line.id;
    }

    /** What a member reads of something. */
    show(body) {
        if (this.off) return OFF;
        if (this.hidden) return DENIED;
        return body === null ? { status: 204 } : { status: 200, body };
    }

    /** Why the member can write nothing, or null. A write to a flight of a hidden mission finds none. */
    refusal({ on }) {
        if (this.off) return OFF;
        if (this.hidden) return on === null ? DENIED : OVER;
        return this.flies ? null : DENIED;
    }

    /** The flight as the member sees it. */
    seen() {
        const { flight, flies } = this;
        return flight && { ...flight, mission: { ...flight.mission, flies, manages: flies } };
    }
}

/** Opens the tab on the model. */
async function open(luck, met) {
    const server = new MissionServer();
    const net = { good: true, listOut: false };
    /**
     * The flight as the page knows it, null for none and while that is unsure, what it was told about the
     * flight since, the starts of the member whose answer got lost, every edit and every write that got no answer
     * or came after the end of its flight, and how many the server refused.
     */
    const held = { known: null, told: [], lostStarts: new Set(), lostWrites: [], refusals: 0 };
    const bad = (share) => !net.good && luck.chance(share);
    /** The writes that are still under way although their answer got lost. */
    const late = [];
    /** Sends a write, whose answer or which itself may get lost, or which arrives later. */
    const send = (run, about) => {
        const lost = { ...about, since: server.states.length - 1, arrived: false };
        const allowed = () => {
            const answer = server.refusal(about) ?? run();
            lost.arrived = answer.status < 300;
            const isUnclear = about.isEdit || NEEDS_READ.includes(answer.body?.code);
            if (isUnclear && !held.lostWrites.includes(lost)) held.lostWrites.push(lost);
            if (answer.status >= 300) held.refusals += 1;
            return answer;
        };
        if (!bad(0.5)) {
            const answer = allowed();
            if (answer.body?.mission) held.told.push(answer);
            return answer;
        }
        const fate = luck.oneOf(['lost there', 'lost back', 'late']);
        if (fate === 'lost back') allowed();
        if (fate === 'late') late.push(allowed);
        if (!held.lostWrites.includes(lost)) held.lostWrites.push(lost);
        return LOST;
    };
    const read = (body) => (bad(0.3) ? LOST : server.show(body()));
    const list = () => ({
        routesVersion: 1,
        limit: 10,
        manageable: false,
        units: [unit(CREW, { aboard: true })],
        chains: [{ unitId: CREW, links: [{ routeId: 'm1', ship: 0 }], transfers: [], seconds: 1 }],
        routes: [{ ...summary(3), flies: server.flies, flown: server.flight !== null }],
    });
    const { page, answers } = await tab({
        answers: {
            [`GET ${ROUTES}`]: () => {
                const answer = net.listOut && !net.good ? LOST : read(list);
                if (answer === LOST && server.flight) met.add('the list could not be read');
                return answer;
            },
            [`GET ${FLIGHT}`]: () => {
                const answer = read(() => server.seen());
                held.told.push(answer);
                return answer;
            },
            [`GET ${FLIGHT}s`]: () => read(() => server.ended),
            [`POST ${FLIGHT}`]: (payload) => {
                const known = held.known;
                const answer = send(() => server.start(payload), { on: null });
                if (answer === LOST) held.lostStarts.add(payload.startId);
                if (answer === LOST && known) met.add('a start was lost on a flight that is over');
                return answer;
            },
            'POST /api/proxy/trade-routes/jobs/replan': ({ edit }) => {
                const { flightId, routeCounter } = edit.base;
                const seen = server.states.find(
                    (now) => now?.id === flightId && now.routeCounter === routeCounter,
                );
                const isVague = !edit.stops || stopsOf(edit) === stopsOf(seen.route);
                return send(
                    () => {
                        const { status, body } = server.edit(edit);
                        if (status !== 200) return { status, body };
                        return { status: 200, body: job([body.route]) };
                    },
                    { on: flightId, wanted: WANTED.undo(edit.base), isVague, isEdit: true },
                );
            },
        },
    });
    const register = () => {
        const { flight, ended } = server;
        if (flight) {
            for (const write of WRITES) {
                const [method, what] = write.split(' ');
                const url = `/api/proxy/trade-routes/flight/${flight.id}/${what}`;
                const [kind, id] = what.split('/');
                answers[`${method} ${url}`] ??= (payload) =>
                    send(() => server.write(url, payload), {
                        on: flight.id,
                        wanted: (WANTED[kind] ?? WANTED.undo)(payload, id),
                        ends: kind === 'finish' || kind === 'abandon',
                    });
            }
        }
        for (const line of ended) {
            answers[`GET ${FLIGHT}s/${line.id}`] ??= () => read(() => ({ line, route: PLAN }));
        }
    };
    const said = { over: 0, foreign: 0, hidden: false };
    const at = { luck, met, server, net, late, held, page, register, said, faults: [] };
    return { ...at, closed: 0, opened: 0 };
}

/** Waits until the page did what it can, closing the layer like a browser. */
async function rest(at) {
    const { page, register } = at;
    const { did, document } = page;
    const count = (list) => list.filter((id) => id === LAYER).length;
    await settle();
    register();
    if (count(did.closed) > at.closed) {
        at.closed = count(did.closed);
        document.getElementById(LAYER).fire('close');
        at.shown = false;
        await settle();
    }
    if (count(did.opened) > at.opened) {
        at.opened = count(did.opened);
        at.shown = true;
        at.held.lostStarts.clear();
        if (at.server.flight === null) at.faults.push('a flight that is over is opened');
    }
    register();
}

/** Lets a time pass on the page. */
async function pass(at, span) {
    await elapse(at.page, span);
    await rest(at);
}

/** Everything the page says in its notices. */
function notices({ page: { document } }) {
    return document
        .querySelectorAll('[role="alert"]')
        .map(({ textContent }) => textContent)
        .join(' ');
}

/** Whether the flight was as a write wants it since that was sent, whoever did it. */
const isAsWanted = ({ states }, { on, wanted, since }) =>
    states.slice(since).some((now) => now?.id === on && wanted(now));

/** The toasts about a write, each with whether it is true of one. */
const ABOUT_WRITES = {
    'flight.late': (server, write) =>
        !write.ends &&
        (write.arrived || (write.on !== null && !write.isVague && isAsWanted(server, write))),
    'flight.vague.route': (server, write) => write.isVague === true && isAsWanted(server, write),
    'flight.vague.flight': (server, { on }) => on === null,
    'flight.not.ended': (server, { on, ends }) => !ends && server.over.has(on),
};

/** The toasts about the flight or the page, each with whether it is news. */
const ABOUT_FLIGHT = {
    'mission.flight.over': ({ server, said }) => {
        const isNews = server.over.size > said.over;
        said.over = server.over.size;
        return isNews;
    },
    'mission.flight.foreign': ({ server, said }) => {
        const isNews = server.foreign > said.foreign;
        said.foreign = server.foreign;
        return isNews;
    },
    'flight.not.hidden': ({ server, said }) => {
        const isNews = (server.hidden && !said.hidden) || server.over.size > said.over;
        said.over = server.over.size;
        said.hidden = true;
        return isNews;
    },
};

/** What the server gave as the reason of a refusal, and what the page says of one without a reason. */
const REASONS = ['denied', 'off', 'over', 'flight.not.changed'];

/**
 * Checks that every toast is true and that nothing is told twice, first those that say that a write counts. They
 * mean an edit that others may have made only where no other write counts. A start that another flight overtook
 * may still start one of its own, which is told as well.
 */
function checkToasts(at, toasts) {
    const { server, held, said, faults } = at;
    if (!server.hidden) said.hidden = false;
    for (const toast of toasts) {
        const text = toast.replace(/<.*/s, '');
        let isTrue = false;
        if (text in ABOUT_WRITES) {
            const mark = text === 'flight.vague.flight' ? 'overtaken' : 'told';
            const meant = held.lostWrites.filter(
                (write) => !write[mark] && ABOUT_WRITES[text](server, write),
            );
            const sure = meant.filter(({ isVague }) => !isVague);
            for (const write of sure.length > 0 ? sure : meant) write[mark] = true;
            isTrue = meant.length > 0;
        } else if (text in ABOUT_FLIGHT) isTrue = ABOUT_FLIGHT[text](at);
        else if (REASONS.includes(text)) {
            isTrue = held.refusals > 0;
            held.refusals = 0;
        }
        if (!isTrue) faults.push(`"${text}" is not true or told twice`);
    }
}

/**
 * Notes what the page says now, and checks what it offers. What the member does themselves may put a word away,
 * everything else has to replace it by another one.
 */
function look(at, isOwn = false) {
    const { page, held, shown, faults } = at;
    const { did, document } = page;
    checkToasts(at, [...did.successes, ...did.errors]);
    const toasts = [...did.errors, ...did.successes].join(' ');
    did.errors.length = 0;
    did.successes.length = 0;
    const said = `${toasts} ${notices(at)}`;
    const isUnclear = UNCLEAR.test(notices(at));
    if (at.unclear && !isUnclear && !isOwn && !RESOLVED.test(said)) {
        faults.push('a write stops being unclear without a word');
    }
    at.unclear = isUnclear;
    if (RESOLVED.test(toasts)) held.lostStarts.clear();
    const view = document.getElementById(`${LAYER}-content`);
    const told = held.told.splice(0);
    if (told.length > 0) held.known = told.includes(LOST) ? null : (told.at(-1).body ?? null);
    const isFlier = held.known?.mission?.flies !== false;
    const offered = FOR_FLIERS.filter(
        (selector) => view.querySelectorAll(selector).filter((one) => !one.disabled).length > 0,
    );
    if (shown && !isFlier && offered.length > 0) {
        faults.push(`who may not fly is offered ${offered}`);
    }
}

/** Tells the page that the flight changed. */
async function signal({ page }, sections) {
    page.document.dispatchEvent({ type: 'krt:mission-changed', detail: { sections } });
    await settle();
}

/** Lets the member press something that is on the page. */
async function act(at) {
    const { luck, page, shown, met } = at;
    const { document } = page;
    const unclear = UNCLEAR.test(notices(at));
    if (shown && luck.chance(0.2)) {
        page.did.closed.push(LAYER);
        await rest(at);
        if (unclear) met.add('the flight was closed on an open write');
        return;
    }
    const all = (shown ? FLYING : ON_TAB)
        .map((selector) => document.querySelectorAll(selector).filter((one) => !one.disabled))
        .filter((found) => found.length > 0);
    if (all.length === 0) return;
    const element = luck.oneOf(luck.oneOf(all));
    if (element.hasAttribute('data-mission-open') && unclear) {
        met.add('the plan was toggled on an open write');
    }
    if (element.hasAttribute('data-flight-tick')) {
        element.checked = !element.checked;
        element.fire('change');
    } else element.click();
    await rest(at);
}

/** Lets others change the flight or what the member may do with it. */
async function interfere(at) {
    const { luck, server, late, net, met, page } = at;
    const { flight } = server;
    const { id, step, stepCounter, routeCounter } = flight ?? {};
    const to = `/flight/${id}`;
    const fly = [
        () =>
            server.write(`${to}/position`, {
                fromStep: step,
                stepCounter,
                toStep: step > 2 ? step - 1 : step + 1,
            }),
        () => server.edit({ base: { flightId: id, routeCounter } }),
        () => server.end(),
        () => server.end(),
    ];
    const others = [
        () => late.shift()?.(),
        () => {
            server.flies = !server.flies;
            const isAdjusting = page.document.getElementById('flight-adjust') !== null;
            if (!server.flies && isAdjusting) met.add('the right was lost while adjusting');
        },
        () => {
            server.hidden = luck.chance(0.3);
        },
        () => {
            server.off = luck.chance(0.3);
        },
        () => {
            net.listOut = !net.listOut;
        },
        () => server.start({ startId: `other-${server.writes}` }),
    ];
    luck.oneOf(flight ? [...fly, ...others] : others)();
    if (server.flight !== flight) server.foreign += 1;
    await rest(at);
    const isNews = server.flight?.id !== id;
    if (luck.chance(0.7)) await signal(at, isNews ? ['routes', 'flight'] : ['flight']);
    await rest(at);
}

/** Checks the page once everything arrived and could be read. */
function checkEnd(at) {
    const { server, page, held, shown, faults } = at;
    const { document } = page;
    if (UNCLEAR.test(notices(at))) faults.push('something stays unclear');
    const isEnd = document.getElementById(`${LAYER}-title`).textContent.startsWith('entry.title');
    if (shown && !isEnd && (!server.flight || server.hidden)) {
        faults.push('a flight that is over still shows');
    }
    if (server.hidden) return;
    if (held.lostStarts.has(server.flight?.startId)) {
        faults.push('a start that arrived after all is not told');
    }
    const card = document.querySelector('[data-panel-flight]').textContent;
    const wanted = server.flight ? 'mission.flight.running' : 'mission.flight.last';
    if (!card.includes(wanted) && (server.flight || server.ended.length > 0)) {
        faults.push(`the plan does not show ${wanted}`);
    }
}

/** Runs one sequence. */
async function run(seed, timeIsUp, met) {
    const luck = dice(seed);
    const at = await open(luck, met);
    const { net, server, late, page } = at;
    if (luck.chance(0.7)) server.start({ startId: 'others' });
    await signal(at, ['routes']);
    await page.press('[data-mission-open]');
    await rest(at);
    net.good = false;
    for (let count = 0; count < ACTIONS; count += 1) {
        await act(at);
        look(at, true);
        await pass(at, REST);
        look(at);
        if (luck.chance(0.5)) await interfere(at);
        look(at);
        if (luck.chance(0.15)) await timeIsUp({ elapse: (span) => pass(at, span) });
        look(at);
    }
    net.good = true;
    server.off = false;
    while (late.length > 0) late.shift()();
    await rest(at);
    await signal(at, ['routes', 'flight']);
    await rest(at);
    look(at);
    if (page.document.querySelector('[data-panel-flight]') === null && !server.hidden) {
        await page.press('[data-mission-open]');
    }
    await timeIsUp({ elapse: (span) => pass(at, span) });
    look(at);
    checkEnd(at);
    assert.deepEqual(at.faults, []);
}

test('the tab of a mission says nothing wrong about its flight in random sequences', async (context) => {
    const timeIsUp = stopClock(context);
    const met = new Set();
    for (let seed = 1; seed <= SEQUENCES; seed += 1) {
        try {
            await run(seed, timeIsUp, met);
        } catch (error) {
            throw new Error(`the sequence with the seed ${seed} fails: ${error.message}`, {
                cause: error,
            });
        }
    }
    assert.deepEqual([...met].sort(), [
        'a start was lost on a flight that is over',
        'the flight was closed on an open write',
        'the list could not be read',
        'the plan was toggled on an open write',
        'the right was lost while adjusting',
    ]);
});
