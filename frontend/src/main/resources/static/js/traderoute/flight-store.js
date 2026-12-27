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
 * Holds a flight: the one the member flies or the one of a mission route. Writes go out one after the
 * other, and every read that a write overtook is repeated, so the shown flight never falls back
 * (REQ-TRADE-143, REQ-TRADE-144).
 */

import { isConflict } from '/js/kernel/krt-conflict.js';
import { answerWithin } from '/js/traderoute/answer-time.js';
import {
    endAim,
    marksAim,
    sharedStartAim,
    shipsAim,
    startAim,
    stepAim,
    tickAim,
    walkAim,
} from '/js/traderoute/flight-aims.js';
import { beginAsk } from '/js/traderoute/latest-ratings.js';
import { lossOf, NOT_THERE, SWITCHED_OFF } from '/js/traderoute/lost-answer.js';
import {
    isAbout,
    noNews,
    OPEN_FOR,
    OpenWrites,
    vagueOn,
    verdictOn,
} from '/js/traderoute/open-writes.js';
import { ratingsAt } from '/js/traderoute/rating-objects.js';
import { ReadAgain } from '/js/traderoute/read-again.js';
import { addressPart, FLIGHT_URL } from '/js/traderoute/route-address.js';

/** @import { Aim, Tick } from '/js/traderoute/flight-aims.js' */
/** @import { Flight, LoadingJob } from '/js/traderoute/flight-state.js' */
/** @import { LostRatings } from '/js/traderoute/latest-ratings.js' */
/** @import { OpenWrite, Word, WriteNews } from '/js/traderoute/open-writes.js' */
/** @import { RouteFetch } from '/js/traderoute/route-write.js' */
/** @import { StartAttempt } from '/js/traderoute/start-attempt.js' */

/** The problem code of a write to a flight that is over. */
const NO_FLIGHT = 'TRADE_ROUTE_NO_FLIGHT';

/** The first HTTP status of a request the server did not do. */
const REFUSED = 400;

/** The refusals that share the HTTP status of an older state or of a flight that is over. */
const REFUSALS = [
    SWITCHED_OFF,
    'TRADE_ROUTE_FLIGHT_CARGO_ABOARD',
    'TRADE_ROUTE_BASE_NOT_USABLE',
    'TRADE_ROUTE_FLIGHT_NOT_PLANNABLE',
    'TRADE_ROUTE_MISSION_FINISHED',
];

/** The refusal of a start whose attempt started a flight that is over. */
const START_USED = 'TRADE_ROUTE_FLIGHT_START_USED';

/**
 * Whether an answer of the server says for certain that a write does not count.
 *
 * @param {number} status the HTTP status
 * @param {{ code?: string } | null} problem the problem body
 * @returns {boolean} false where only the flight itself tells: on an older state and for a flight that is
 *     over
 */
function isRefused(status, problem) {
    return (
        REFUSALS.includes(problem?.code ?? '') ||
        (status >= REFUSED && status !== NOT_THERE && !isConflict(status, problem))
    );
}

/**
 * How a write ended.
 *
 * @typedef {object} FlightOutcome
 * @property {boolean} ok whether the flight is as the member wanted it
 * @property {'offline' | 'changed' | 'lost' | 'ended' | 'hidden' | 'refused' | 'earlier' | 'used' | 'unknown'} [reason]
 *     why not: `changed` where the server refused it on an older state, `lost` where the flight changed and
 *     nobody knows whether it counted before, `hidden` where the member may no longer see the flight,
 *     `earlier` for a start whose attempt flies another route already, `used` for one whose attempt started a
 *     flight that is over, `unknown` while it may still count
 * @property {string | null} [message] the localized reason of the server
 * @property {boolean} [isTold] whether the page told already that the flight of the write is over or hidden
 * @property {any} [body] what the server answered
 * @property {OpenWrite} [write] the write whose end is unknown
 */

/**
 * What the store works with.
 *
 * @typedef {object} FlightPorts
 * @property {string} home where the flight is read and started
 * @property {RouteFetch} fetch the requests; a read without a body says
 *     that nobody flies
 * @property {() => boolean} online whether the browser has a connection
 * @property {() => boolean} visible whether somebody can see the page
 * @property {(run: () => void, delay: number) => number} later runs something after a delay
 * @property {(handle: number) => void} cancel takes that back
 * @property {() => number} now tells the time in milliseconds
 * @property {StartAttempt} attempt what names the member's attempt to start the flight
 */

/**
 * What a listener hears.
 *
 * @callback FlightListener
 * @param {Flight | null} flight the flight, or null when nobody flies
 * @param {WriteNews & { foreign: boolean, waited?: boolean }} change whether another device changed it, what
 *     it tells about the writes of this page that were unknown until now, and whether one of them loses its
 *     end with a flight that is hidden
 * @returns {void}
 */

/**
 * A write on its way.
 *
 * @typedef {OpenWrite & { refused: boolean, used: boolean, isOver: boolean, message: string | null,
 *     hidesTold: number }} SentWrite with whether the server refused it for a reason of its own, as a start
 *     whose flight is over or as a write to a flight that is over, that reason, and how often the page had
 *     told that a flight is hidden
 */

/**
 * What a read of the flight brought.
 *
 * @typedef {object} Reading
 * @property {Flight | null | undefined} flight the flight, null when none runs for the member, undefined
 *     when nobody answers
 * @property {boolean} hidden whether the member may not see it
 */

/**
 * Whether two states of the flight show the same.
 *
 * @param {Flight | null} one a state
 * @param {Flight | null} other another one
 * @returns {boolean} true when only the report of a single write differs
 */
function alike(one, other) {
    const seen = (/** @type {Flight | null} */ flight) =>
        JSON.stringify(flight && { ...flight, change: null });
    return seen(one) === seen(other);
}

/**
 * Lists what a flight carries combined ratings of.
 *
 * @param {Flight} flight the flight
 * @returns {Map<string, boolean>} whether enough members stand for each of them
 */
function ratingsOf({ route }) {
    const ratings = (route?.stops ?? []).flatMap((stop) => ratingsAt(stop));
    return new Map(ratings.map(({ key, rating }) => [key, Boolean(rating)]));
}

/**
 * The ratings a flight was planned with.
 *
 * @typedef {object} FlightRatings
 * @property {Flight} flight the last state of the flight
 * @property {Map<string, boolean>} seen whether enough members stood for each rating when a state last
 *     carried it, that of a stop off the route included
 * @property {number} asked the number of the request that brought its first state
 * @property {number} latest the number of the request that brought its last state
 * @property {LostRatings} lost those it lost since
 * @property {number} doubted the number of the request that last told of a loss together with another
 *     plan, 0 for none. That plan may have been stored without the rating although enough members stand
 *     for it by now.
 */

/**
 * Goes on from what was known about the ratings of a flight.
 *
 * @param {FlightRatings} rated what was known before this state
 * @param {Flight} flight the state
 * @param {Map<string, boolean>} ratings the ratings of the state
 * @param {number} asked the number of its request
 * @returns {FlightRatings} what is known with it
 */
function ratedNext(rated, flight, ratings, asked) {
    const lost = new Map(rated.lost);
    let { doubted } = rated;
    const isReplanned = flight.routeCounter !== rated.flight.routeCounter;
    for (const [key, isRated] of ratings) {
        if (isRated) lost.delete(key);
        else if (rated.seen.get(key)) {
            lost.set(key, asked);
            if (isReplanned) doubted = asked;
        }
    }
    const seen = new Map([...rated.seen, ...ratings]);
    return { flight, seen, asked: rated.asked, latest: asked, lost, doubted };
}

/** A flight as the page knows it. */
export class FlightStore {
    /** @param {FlightPorts} ports what the store works with */
    constructor(ports) {
        this.ports = ports;
        this.flight = /** @type {Flight | null} */ (null);
        /** Why the last read was refused, null for one that was not or got no answer in time. */
        this.failure = /** @type {KrtReadError | null} */ (null);
        /** The number of the request each state of the flight answered. */
        this.asked = /** @type {WeakMap<Flight, number>} */ (new WeakMap());
        /** The ratings of the last flight. */
        this.rated = /** @type {FlightRatings | null} */ (null);
        /** Whether the flight was read once. */
        this.known = false;
        /** Whether the server keeps the flight from the member, as when they may not see its mission. */
        this.hidden = false;
        /** @type {Set<FlightListener>} */
        this.listeners = new Set();
        /** Settles once every write asked for so far was answered. */
        this.line = /** @type {Promise<unknown>} */ (Promise.resolve());
        /** The read under way. */
        this.reading = /** @type {Promise<boolean> | null} */ (null);
        /** Whether the read under way may miss a change. */
        this.overtaken = false;
        /** The writes whose end nobody told yet. */
        this.open = new OpenWrites();
        /** What the listeners know about them. */
        this.said = /** @type {Word | null} */ (null);
        /** Writes confirmed after their time was up, which count at the next read that begins then. */
        this.confirmed = /** @type {Set<OpenWrite>} */ (new Set());
        /** How often the page told that the flight of a write is over. */
        this.endsTold = 0;
        /** How often it told that the flight of a write is hidden. */
        this.hidesTold = 0;
        /** How often it told what came about, whoever did it. */
        this.vaguesTold = 0;
        /** Whether nobody read yet what runs after a flight that is over. */
        this.unseen = false;
        this.again = new ReadAgain(ports, () => {
            if (!this.reading) void this.read();
        });
    }

    /** @returns {boolean} whether nobody knows yet what became of a write */
    get unsure() {
        return this.open.unknown;
    }

    /** @returns {boolean} whether a write of the page may still count */
    get waits() {
        return this.open.waits;
    }

    /** @returns {Word | null} what the page has to say about its writes */
    get word() {
        return this.open.wordOn(this.flight);
    }

    /** @returns {boolean} whether the browser has a connection */
    get online() {
        return this.ports.online();
    }

    /**
     * Hears every change of the flight.
     *
     * @param {FlightListener} listener the listener
     * @returns {() => void} stops hearing
     */
    listen(listener) {
        this.listeners.add(listener);
        return () => this.listeners.delete(listener);
    }

    /**
     * Dates the ratings a flight carries. They were stored when it was planned, so a later state repeats
     * them and is no newer; only what it lost is news.
     *
     * @param {Flight} flight the state of the flight
     */
    dateRatings(flight) {
        const { rated } = this;
        const asked = this.asked.get(flight) ?? 0;
        const ratings = ratingsOf(flight);
        const isKnown = rated !== null && rated.flight.id === flight.id;
        this.rated = isKnown
            ? ratedNext(rated, flight, ratings, asked)
            : { flight, seen: ratings, asked, latest: asked, lost: new Map(), doubted: 0 };
    }

    /**
     * Takes a state of the flight.
     *
     * @param {Flight | null} flight the state
     * @param {boolean} foreign whether it may hold the change of another device
     * @param {boolean} [hidden] whether the member may not see the flight
     * @param {boolean} [waited] whether a write to a hidden flight could still count
     */
    take(flight, foreign, hidden = false, waited = false) {
        const before = this.flight;
        const first = !this.known;
        const isBack = this.hidden && !hidden;
        const editing = this.open.running;
        if (flight) this.dateRatings(flight);
        this.flight = flight;
        this.known = true;
        this.hidden = hidden;
        const news = this.open.meet(flight, this.ports.now());
        const started = this.ports.attempt.meet(flight?.startId);
        news.late ||= started && foreign && !first;
        const own = news.late || news.vague !== null;
        const told = own || news.lost || news.missed || news.gone;
        const isSame = !isBack && alike(before, flight);
        if (!first && !told && this.word === this.said && isSame) return;
        const changed = before?.id !== flight?.id || before?.lastWriteAt !== flight?.lastWriteAt;
        const edited = editing && before?.routeCounter !== flight?.routeCounter;
        const isNews = foreign && !first && !isBack && changed;
        this.tell({ ...news, waited, foreign: isNews && !own && !edited });
    }

    /**
     * Takes what a read brought. A flight the member may not see tells nothing about the writes to it, so
     * the page no longer waits for their end.
     *
     * @param {Reading} reading the read, which got an answer
     * @param {boolean} foreign whether it may hold the change of another device
     */
    takeRead({ flight = null, hidden }, foreign) {
        const waited = hidden && this.waits;
        if (hidden) this.open.forget(() => true);
        this.take(flight, foreign, hidden, waited);
    }

    /**
     * Tells the listeners.
     *
     * @param {Parameters<FlightListener>[1]} change what is new about the flight
     */
    tell(change) {
        this.said = this.word;
        const { gone, late, over, vague } = change;
        if (vague === 'over' || (gone && !late && !over)) this.endsTold += 1;
        if (vague) this.vaguesTold += 1;
        for (const listener of [...this.listeners]) listener(this.flight, change);
    }

    /**
     * Tells what came about where the flight is as a write wants it but does not tell whose write it was.
     *
     * @param {OpenWrite} write the write
     */
    tellVague(write) {
        const vague = vagueOn(write, this.flight);
        if (vague) this.tell({ ...noNews(), vague, foreign: false });
    }

    /** Puts away what the page says about its writes. */
    note() {
        this.open.note();
        this.tell({ ...noNews(), foreign: false });
    }

    /**
     * Takes the state a write brought about.
     *
     * @param {OpenWrite} write the write
     * @param {Flight | null} flight the state
     */
    confirm(write, flight) {
        this.open.confirm(write, flight);
        this.take(flight, false);
    }

    /**
     * Takes what the flight tells about a write once its answer is known or lost. One that may still count
     * stays open. A flight that is over never comes back, so another one the page knows already tells as
     * much as a read about a write to it. About a start only a read tells, as the known flight may be over.
     *
     * @param {OpenWrite} write the write
     * @param {Flight | null | undefined} read the flight as it was read, undefined where it could not be
     *     read
     * @returns {ReturnType<typeof verdictOn>} whether it counts
     */
    conclude(write, read) {
        const isKnown = !write.aim.starts && !isAbout(write, this.flight);
        const flight = read === undefined && isKnown ? this.flight : read;
        const verdict = verdictOn(write, flight);
        const shown = flight === undefined ? this.flight : flight;
        if (verdict === 'counts') {
            this.confirm(write, shown);
            return verdict;
        }
        this.open.forget((other) => other === write);
        if (flight !== undefined) this.take(flight, false);
        if (verdict === 'open') {
            this.leaveOpen(write);
            if (read === undefined) this.askAgain();
        }
        return verdict;
    }

    /**
     * Describes a write the member asks for, which is about to be sent or waits for the ones before it.
     *
     * @param {Aim} aim what tells its end
     * @param {string | null} url its address, null for the job of an edit
     * @returns {SentWrite} the write
     */
    sending(aim, url) {
        return {
            aim,
            url,
            sentAt: this.ports.now(),
            status: 0,
            told: null,
            state: 'running',
            noted: false,
            replaced: false,
            endsTold: this.endsTold,
            hidesTold: this.hidesTold,
            vaguesTold: this.vaguesTold,
            refused: false,
            used: false,
            isOver: false,
            message: null,
        };
    }

    /**
     * Ends a write whose flight is over. The page tells that once for all writes the member made before.
     *
     * @param {OpenWrite} write the write
     * @param {string | null} [message] the reason of the server
     * @returns {FlightOutcome} says that the flight is over, and whether the page told that already
     */
    endedFor({ endsTold }, message = null) {
        const isTold = this.endsTold > endsTold;
        if (!isTold) this.endsTold += 1;
        return { ok: false, reason: 'ended', message, isTold };
    }

    /**
     * Ends a write to a flight that is hidden, which the page tells once like an end.
     *
     * @param {SentWrite} write the write
     * @returns {FlightOutcome} says that the member no longer sees the flight, and whether the page told
     *     that already
     */
    hiddenFor({ hidesTold }) {
        const isTold = this.hidesTold > hidesTold;
        if (!isTold) this.hidesTold += 1;
        return { ok: false, reason: 'hidden', isTold };
    }

    /**
     * Follows an edit, whose job writes to the flight.
     *
     * @param {Aim} aim what tells its end
     * @returns {OpenWrite} the edit
     */
    follow(aim) {
        const edit = this.sending(aim, null);
        this.open.follow(edit, 'running');
        return edit;
    }

    /**
     * Whether a write may still count.
     *
     * @param {OpenWrite} write the write
     * @returns {boolean} false once its end is known or a later write took its place
     */
    awaits(write) {
        return this.open.awaits(write);
    }

    /**
     * Stops following an edit the server refused.
     *
     * @param {OpenWrite} edit the edit
     */
    unfollow(edit) {
        this.open.forget((write) => write === edit);
    }

    /**
     * Leaves a write open until a state of the flight tells its end, and asks for one when its time is up.
     *
     * @param {OpenWrite} write the write
     */
    leaveOpen(write) {
        this.open.follow(write, 'unknown');
        const left = write.sentAt + OPEN_FOR - this.ports.now();
        this.ports.later(
            () => {
                if (write.state === 'unknown') void this.read();
            },
            Math.max(0, left),
        );
        this.tell({ ...noNews(), foreign: false });
    }

    /** Reads later once more while the page needs a read and nobody answers. */
    askAgain() {
        if (this.unsure || this.unseen || this.confirmed.size > 0) this.again.ask();
    }

    /**
     * Reads the flight, and once more when something changed meanwhile.
     *
     * @returns {Promise<boolean>} whether the shown flight is the current one
     */
    read() {
        this.overtaken = true;
        this.reading ??= this.readCurrent().finally(() => {
            this.reading = null;
        });
        return this.reading;
    }

    /** @returns {Promise<boolean>} whether the current flight was read */
    async readCurrent() {
        await this.line;
        this.overtaken = false;
        const reading = await this.ask();
        if (this.overtaken) return this.readCurrent();
        if (reading.flight === undefined) {
            this.askAgain();
            return false;
        }
        for (const write of this.confirmed) write.told = true;
        this.confirmed.clear();
        this.takeRead(reading, true);
        return true;
    }

    /** @returns {Promise<Reading>} what the server says about the flight */
    async ask() {
        const reading = await this.request();
        if (reading.flight !== undefined) {
            this.unseen = false;
            this.again.rest();
        }
        return reading;
    }

    /** @returns {Promise<Reading>} the answer to one request for the flight */
    async request() {
        const { fetch, home } = this.ports;
        const asked = beginAsk();
        try {
            const flight = await answerWithin(fetch.getJson(home), undefined, this.ports);
            this.failure = null;
            if (flight) this.asked.set(flight, asked);
            return { flight, hidden: false };
        } catch (error) {
            this.failure = /** @type {KrtReadError} */ (error);
            const loss = lossOf(error);
            const isNone = loss === 'gone' || loss === 'hidden';
            return { flight: isNone ? null : undefined, hidden: loss === 'hidden' };
        }
    }

    /**
     * Sends a write after the ones before it. When it is not confirmed, the flight is read and compared.
     * Nothing is sent twice. A write that may still arrive stays open until a state of the flight tells
     * its end.
     *
     * @param {'POST' | 'PUT'} method how
     * @param {string} url where
     * @param {unknown} payload the body
     * @param {Aim} aim what tells its end
     * @param {(body: any) => Flight | null} [flightOf] finds the flight in the answer
     * @returns {Promise<FlightOutcome>} how it ended
     */
    write(method, url, payload, aim, flightOf = (body) => body) {
        const sent = this.sending(aim, url);
        /** @returns {Promise<FlightOutcome>} */
        const run = async () => {
            if (!this.online) {
                return { ok: false, reason: 'offline' };
            }
            this.overtaken = true;
            sent.sentAt = this.ports.now();
            const asked = beginAsk();
            const answer = this.ports.fetch.write({
                method,
                url,
                payload,
                toast: false,
                submitter: false,
                onError: (status, problem) => {
                    sent.status = status;
                    sent.message = problem?.detail ?? null;
                    sent.refused = isRefused(status, problem);
                    sent.used = problem?.code === START_USED;
                    sent.isOver = problem?.code === NO_FLIGHT;
                    sent.told = false;
                    return true;
                },
                onLost: () => {},
            });
            const none = { ok: false, status: 0, body: null };
            const settled = await answerWithin(answer, none, this.ports);
            if (settled === none) {
                void answer.then(({ ok }) => {
                    if (ok) this.confirmed.add(sent);
                    return this.read();
                });
            }
            const { ok, body } = settled;
            this.overtaken = true;
            if (ok) {
                const flight = flightOf(body);
                if (flight) this.asked.set(flight, asked);
                this.confirm(sent, flight);
                return { ok, body };
            }
            return this.settle(sent);
        };
        const outcome = this.line.then(run);
        this.line = outcome.catch(() => {});
        return outcome;
    }

    /**
     * Shows the flight as it is after a write that was not confirmed, and finds out what became of it.
     *
     * @param {SentWrite} sent the write
     * @returns {Promise<FlightOutcome>} how it ended
     */
    async settle(sent) {
        const reading = await this.ask();
        const { flight, hidden } = reading;
        const { message, refused, used, isOver } = sent;
        /** @type {FlightOutcome} */
        const refusal = { ok: false, reason: 'refused', message };
        if (hidden) {
            this.takeRead(reading, false);
            return refused ? refusal : this.hiddenFor(sent);
        }
        const isDenied = refused || (isOver && sent.aim.starts === true);
        if (isDenied && flight === undefined) return refusal;
        if (used && flight === undefined) return this.dropStarts();
        const isUnseen = flight === undefined && isOver && isAbout(sent, this.flight);
        const isHidden = flight === undefined && this.hidden && !sent.aim.starts;
        if (isHidden || (isUnseen && this.flight?.mission)) return this.loseSight(sent);
        const verdict = this.conclude(sent, isUnseen ? null : flight);
        if (isUnseen) {
            this.unseen = true;
            this.askAgain();
        }
        if (verdict === 'counts') return { ok: true };
        if (used) return this.dropStarts();
        if (isDenied) return refusal;
        if (verdict === 'open') return { ok: false, reason: 'unknown', write: sent };
        if (!sent.aim.starts && !isAbout(sent, this.flight)) {
            return this.endedFor(sent, message);
        }
        return { ok: false, reason: sent.told === false ? 'changed' : 'lost', message };
    }

    /**
     * Takes that the flight of a write is hidden from the member, or over, which the server answers alike
     * for a mission flight, and reads which of them holds.
     *
     * @param {SentWrite} sent the write
     * @returns {FlightOutcome} says that the member no longer sees it
     */
    loseSight(sent) {
        this.takeRead({ flight: null, hidden: true }, false);
        this.unseen = true;
        this.askAgain();
        return this.hiddenFor(sent);
    }

    /**
     * Puts the starts of an attempt away whose flight is over, with what the page says about them.
     *
     * @returns {FlightOutcome} says that the flight is over
     */
    dropStarts() {
        this.open.forget(({ aim }) => aim.starts === true);
        if (this.word !== this.said) this.tell({ ...noNews(), foreign: false });
        return { ok: false, reason: 'used' };
    }

    /**
     * Starts a flight. A repeat of an unanswered start is the same attempt, whose flight may run already.
     *
     * @param {{ jobId: string, routeIndex: number, sourceKind: string, savedRouteId?: string | null,
     *     unitRouteId?: string | null }} request the computed route and what it was opened from
     * @param {string | null} replacesFlightId the flight that ends as abandoned for it, null for none
     * @returns {Promise<FlightOutcome>} how it ended
     */
    async start(request, replacesFlightId) {
        const outcome = await this.launch({ ...request, replacesFlightId }, (startId) =>
            startAim(replacesFlightId, startId),
        );
        const { startedFrom } = this.flight ?? {};
        const isOther =
            startedFrom &&
            (startedFrom.jobId !== request.jobId || startedFrom.routeIndex !== request.routeIndex);
        return outcome.ok && isOther ? { ok: false, reason: 'earlier' } : outcome;
    }

    /**
     * Sends a start under the id of the member's attempt, which ends once the server answered it.
     *
     * @param {object} request what to start
     * @param {(startId: string) => Aim} aimOf finds what tells its end
     * @returns {Promise<FlightOutcome>} how it ended
     */
    async launch(request, aimOf) {
        const { attempt, home } = this.ports;
        const startId = attempt.begin();
        const outcome = await this.write('POST', home, { ...request, startId }, aimOf(startId));
        if (outcome.body || outcome.reason === 'used') attempt.end();
        return outcome;
    }

    /**
     * Starts the flight of a mission route, or takes the one that runs already (REQ-TRADE-136).
     *
     * @returns {Promise<FlightOutcome>} how it ended
     */
    startShared() {
        const known = this.flight?.id ?? null;
        return this.launch({}, (startId) => sharedStartAim(known, startId));
    }

    /**
     * Moves the convoy one step.
     *
     * @param {Flight} seen the flight as the member saw it
     * @param {1 | -1} by on, or back from a leg
     * @returns {Promise<FlightOutcome>} how it ended
     */
    move(seen, by) {
        const { id, step: fromStep = 0, stepCounter } = seen;
        const toStep = fromStep + by;
        return this.write(
            'POST',
            `${FLIGHT_URL}/${addressPart(id)}/position`,
            { fromStep, toStep, stepCounter },
            stepAim(seen, toStep),
        );
    }

    /**
     * Ticks or unticks a loading job.
     *
     * @param {Flight} seen the flight as the member saw it
     * @param {LoadingJob} job the job as they saw it
     * @param {Tick} tick what was traded
     * @returns {Promise<FlightOutcome>} how it ended
     */
    tick(seen, { id, version }, tick) {
        return this.write(
            'PUT',
            `${FLIGHT_URL}/${addressPart(seen.id)}/loading-jobs/${addressPart(id)}`,
            { ...tick, version },
            tickAim(seen, id, tick),
        );
    }

    /**
     * Writes the marks of the route.
     *
     * @param {Flight} seen the flight as the member saw it
     * @param {ApiDto<'RouteMark'>[]} marks all of its marks
     * @returns {Promise<FlightOutcome>} how it ended
     */
    mark(seen, marks) {
        return this.write(
            'PUT',
            `${FLIGHT_URL}/${addressPart(seen.id)}/marks`,
            { marks, routeCounter: seen.routeCounter },
            marksAim(seen, marks),
        );
    }

    /**
     * Takes over what the ships can do today.
     *
     * @param {Flight} seen the flight as the member saw it
     * @returns {Promise<FlightOutcome>} how it ended
     */
    takeShips(seen) {
        return this.write(
            'POST',
            `${FLIGHT_URL}/${addressPart(seen.id)}/ships`,
            { routeCounter: seen.routeCounter },
            shipsAim(seen),
        );
    }

    /**
     * Takes an edit back or repeats it.
     *
     * @param {Flight} seen the flight as the member saw it
     * @param {'undo' | 'redo'} way which one
     * @returns {Promise<FlightOutcome>} how it ended
     */
    walk(seen, way) {
        const { id, routeCounter } = seen;
        return this.write(
            'POST',
            `${FLIGHT_URL}/${addressPart(id)}/${way}`,
            { routeCounter },
            walkAim(seen, way),
        );
    }

    /**
     * Ends a flight.
     *
     * @param {Flight} seen the flight as the member saw it
     * @param {'finish' | 'abandon'} how at its last stop, or before
     * @returns {Promise<FlightOutcome>} how it ended
     */
    end(seen, how) {
        return this.write(
            'POST',
            `${FLIGHT_URL}/${addressPart(seen.id)}/${how}`,
            { routeCounter: seen.routeCounter },
            endAim(seen),
            () => null,
        );
    }
}
