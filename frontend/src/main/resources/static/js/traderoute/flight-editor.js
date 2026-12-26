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
 * Edits the route of a flight. An edit is a job on the flight; the server applies its result unless
 * the flight changed meanwhile (REQ-TRADE-141, REQ-TRADE-145, REQ-TRADE-146).
 */

import { endAhead, placeOf } from '/js/traderoute/flight-state.js';
import { stepText } from '/js/traderoute/route-edit-controls.js';
import { isEnded, RouteJobs } from '/js/traderoute/route-job.js';
import { withMark, withoutMark } from '/js/traderoute/route-marks.js';
import {
    accepting,
    editStops,
    inserted,
    moved,
    pinSwitched,
    releasing,
    without,
} from '/js/traderoute/route-stops.js';
import { draftOf, freshDraft, sameDraft } from '/js/traderoute/route-request.js';
import { refusalText } from '/js/traderoute/route-status.js';
import { routeText } from '/js/traderoute/route-text.js';

/** @import { FlightNews } from '/js/traderoute/flight-news.js' */
/** @import { Flight } from '/js/traderoute/flight-state.js' */
/** @import { FlightOutcome, FlightStore } from '/js/traderoute/flight-store.js' */
/** @import { RouteChoices } from '/js/traderoute/route-choices.js' */
/** @import { DialogEditor } from '/js/traderoute/route-edit-dialogs.js' */
/** @import { EditAsk, EditBody } from '/js/traderoute/route-editor.js' */
/** @import { JobPorts, JobRefusal, RouteJob } from '/js/traderoute/route-job.js' */
/** @import { TradeAtStop } from '/js/traderoute/route-marks.js' */
/** @import { RouteDraft } from '/js/traderoute/route-request.js' */

/** The problem code of an edit whose flight changed meanwhile. */
const FLIGHT_CHANGED = 'TRADE_ROUTE_FLIGHT_CHANGED';

/** What the problem codes of the route tool begin with. */
const ROUTE_PROBLEM = 'TRADE_ROUTE_';

/** The HTTP status of a write on an older state. */
const CONFLICT = 409;

/**
 * An edit of a flight.
 *
 * @typedef {object} FlightEdit
 * @property {string} what the text of the step
 * @property {Flight} before the flight it was asked on
 * @property {() => unknown} again asks for it once more on the flight as it is then
 */

/**
 * What the editor works with.
 *
 * @typedef {object} FlightEditorPorts
 * @property {JobPorts['fetch']} fetch the requests
 * @property {JobPorts['later']} later runs something after a delay
 * @property {JobPorts['cancel']} cancel takes that back
 * @property {{ insertStop: (editor: DialogEditor, position: number) => void,
 *     markTrade: (editor: DialogEditor, trade: TradeAtStop) => void,
 *     otherWay: (editor: DialogEditor, trade: TradeAtStop) => void }} dialogs the dialogs that edit a
 *     route
 * @property {FlightNews} news hears of a new plan
 * @property {() => void} draw draws the flight again
 * @property {(outcome: FlightOutcome) => boolean} settled takes the end of a write and tells whether
 *     it counts
 * @property {(text: string) => void} failed hears why an edit changed nothing
 */

/**
 * Edits the route of a flight.
 *
 * @implements {DialogEditor}
 */
export class FlightEditor {
    /**
     * @param {FlightStore} store holds the flight
     * @param {RouteChoices} choices the choices
     * @param {FlightEditorPorts} ports what the editor works with
     */
    constructor(store, choices, ports) {
        this.store = store;
        this.choices = choices;
        this.ports = ports;
        /** The edit whose job runs. */
        this.pending = /** @type {FlightEdit | null} */ (null);
        /** The edit that was not applied because the flight changed. */
        this.refused = /** @type {FlightEdit | null} */ (null);
        const { fetch, later, cancel } = ports;
        this.jobs = new RouteJobs({
            fetch,
            later,
            cancel,
            onJob: (job) => {
                if (isEnded(job)) void this.end(job);
            },
            onRefused: (refusal) => void this.refuse(refusal),
            onLost: () => void this.fail(routeText('status.ABORTED')),
        });
    }

    /** @returns {Flight} the flight as it shows */
    flight() {
        return this.store.flight ?? {};
    }

    /** @returns {ApiDto<'TradeRoute'>} its route */
    route() {
        return this.flight().route ?? {};
    }

    /** @returns {ApiDto<'TradeRoute'>[]} the plans that tell where a sold commodity was bought */
    earlier() {
        return [this.route()];
    }

    /** @returns {RouteDraft} the request the flight was planned for */
    planned() {
        const { request } = this.flight();
        return request ? draftOf(request) : freshDraft();
    }

    /** @returns {RouteDraft} the request for what follows, without an end the convoy has reached */
    request() {
        return { ...this.planned(), endTerminalId: endAhead(this.flight()) };
    }

    /** @returns {ApiDto<'RouteJobShip'>[]} its ships */
    ships() {
        return this.flight().ships ?? [];
    }

    /** @returns {number} the first stop whose cargo can still change */
    openStop() {
        return placeOf(this.flight()).target;
    }

    /**
     * Names the terminal of a stop.
     *
     * @param {number} stop its position
     * @returns {string} the name
     */
    nameOf(stop) {
        return this.route().stops?.[stop]?.terminalName ?? '';
    }

    /** @returns {{ edit: EditBody }} the flight as a base */
    basis() {
        const { id, routeCounter } = this.flight();
        return { edit: { base: { flightId: id, routeCounter }, request: this.changed() } };
    }

    /**
     * Does what an edit button asks for.
     *
     * @param {string} action the action
     * @param {{ stop?: string, commodity?: string, side?: string }} [about] the trade of an action that
     *     is about one
     */
    act(action, { stop, commodity = '', side } = {}) {
        /** @type {TradeAtStop} */
        const trade = {
            stop: Number(stop),
            commodityId: commodity,
            side: side === 'SALE' ? 'SALE' : 'PURCHASE',
        };
        const { dialogs } = this.ports;
        /** @type {Record<string, () => unknown>} */
        const actions = {
            replan: () => this.ask({ what: 'replanned' }),
            check: () => this.ask({ what: 'checked' }),
            optimise: () => this.ask({ kind: 'optimise', what: 'optimised' }),
            undo: () => this.walk('undo'),
            redo: () => this.walk('redo'),
            pin: () => this.pin(trade.stop),
            up: () => this.move(trade.stop, -1),
            down: () => this.move(trade.stop, 1),
            remove: () => this.remove(trade.stop),
            insert: () => dialogs.insertStop(this, trade.stop),
            ships: () => this.takeShips(),
            mark: () => dialogs.markTrade(this, trade),
            alternatives: () => dialogs.otherWay(this, trade),
            unmark: () => this.write(withoutMark(this.route(), trade)),
        };
        actions[action]?.();
    }

    /**
     * Marks what a terminal has no more of or does not want any more. The plan stays until the member
     * asks for another one.
     *
     * @param {TradeAtStop} trade the trade
     * @param {number} remainingScu how much is left for all ships together
     * @returns {Promise<boolean>} whether the mark counts
     */
    mark(trade, remainingScu) {
        return this.write(withMark(this.route(), trade, remainingScu));
    }

    /**
     * Writes the marks of the flight.
     *
     * @param {ApiDto<'RouteMark'>[]} marks every mark
     * @returns {Promise<boolean>} whether they count
     */
    async write(marks) {
        return this.ports.settled(await this.store.writeRoute('PUT', 'marks', { marks }));
    }

    /** Takes over what the ships can do today, which plans the rest anew (REQ-TRADE-133). */
    async takeShips() {
        const outcome = await this.store.writeRoute('POST', 'ships');
        this.tell(outcome.body, routeText('flight.ships.taken'), outcome.body?.change);
        this.ports.settled(outcome);
    }

    /**
     * Takes an edit back or repeats it. The server holds the steps for every device
     * (REQ-TRADE-147).
     *
     * @param {'undo' | 'redo'} way which one
     */
    async walk(way) {
        this.ports.settled(await this.store.writeRoute('POST', way));
    }

    /**
     * Fixes a stop or frees it, which leaves the cargo as it is.
     *
     * @param {number} index its position
     */
    pin(index) {
        const stops = pinSwitched(editStops(this.route()), index);
        const what = stops[index].pinned ? 'pinned' : 'freed';
        return this.ask({ stops, mode: 'KEEP', what, about: this.nameOf(index) });
    }

    /**
     * Moves a stop and keeps what still works of the cargo.
     *
     * @param {number} index its position
     * @param {-1 | 1} by the direction
     */
    move(index, by) {
        const stops = moved(editStops(this.route()), index, by);
        if (!stops) return;
        void this.ask({ stops, mode: 'KEEP', what: 'moved', about: this.nameOf(index) });
    }

    /**
     * Takes a stop off and plans the rest anew.
     *
     * @param {number} index its position
     */
    remove(index) {
        const stops = editStops(this.route());
        return this.ask({
            request: this.changed((request) => releasing(request, stops[index].terminalId)),
            stops: without(stops, index),
            what: 'removed',
            about: this.nameOf(index),
        });
    }

    /**
     * Changes what the flight asks for.
     *
     * @param {(request: RouteDraft) => RouteDraft} [change] the change
     * @returns {RouteDraft | undefined} the request, or nothing when it stays the same
     */
    changed(change = (request) => request) {
        const request = change(this.request());
        return sameDraft(request, this.planned()) ? undefined : request;
    }

    /**
     * Adds a stop and plans the rest anew.
     *
     * @param {number} position where it goes
     * @param {{ id: string, name: string }} terminal its terminal
     * @param {'inserted' | 'appended'} what whether it follows the last stop
     * @param {boolean} hold whether the earlier cargo stays
     * @returns {Promise<boolean>} settles once the edit ended: whether it was applied
     */
    insert(position, { id, name }, what, hold) {
        return this.ask({
            request: this.changed((request) => accepting(request, id)),
            stops: inserted(editStops(this.route()), position, id),
            mode: hold ? 'HOLD' : 'REPLAN',
            what,
            about: name,
        });
    }

    /**
     * Runs an edit of the flight. While one runs, no other starts.
     *
     * @param {EditAsk} ask the edit
     * @param {() => unknown} [again] asks for it once more, the same way when left out
     * @returns {Promise<boolean>} settles once it ended: whether it was applied
     */
    ask(ask, again = () => this.ask(ask)) {
        if (this.pending || !this.store.flight) return Promise.resolve(false);
        const { kind = 'replan', mode = 'REPLAN', taken = [], request, stops, marks } = ask;
        const { edit: basis } = this.basis();
        const edit = { ...basis, request: request ?? basis.request, stops, marks };
        /** @type {PromiseWithResolvers<boolean>} */
        const ended = Promise.withResolvers();
        this.done = ended.resolve;
        this.refused = null;
        this.pending = {
            what: stepText(ask),
            before: this.flight(),
            again,
        };
        this.store.awaited = true;
        this.ports.draw();
        void this.jobs.start(kind, kind === 'replan' ? { edit, mode, taken } : { edit });
        return ended.promise;
    }

    /**
     * Ends the running edit and shows the flight as it is.
     *
     * @param {(edit: FlightEdit) => boolean} work takes the edit and tells whether it was applied
     */
    async close(work) {
        await this.store.read();
        this.store.awaited = false;
        const { pending } = this;
        this.pending = null;
        const applied = pending !== null && work(pending);
        this.ports.draw();
        this.done?.(applied);
    }

    /**
     * Takes the end of the job.
     *
     * @param {RouteJob} job the job
     */
    async end({ result }) {
        const { refusal } = result ?? {};
        if (refusal === FLIGHT_CHANGED) return this.conflict();
        const [route] = result?.routes ?? [];
        if (!route) return this.fail(routeText(refusal ? `refused.${refusal}` : 'status.ABORTED'));
        return this.close(({ what }) => {
            this.tell(this.store.flight, what, route.change);
            return true;
        });
    }

    /**
     * Takes the refusal of a job that did not start.
     *
     * @param {JobRefusal} refusal the refusal
     */
    refuse(refusal) {
        const { status, code } = refusal;
        const stale = status === CONFLICT && !code?.startsWith(ROUTE_PROBLEM);
        if (stale || code === FLIGHT_CHANGED) return this.conflict();
        return this.fail(refusalText(refusal, this.choices.limits.shortSearchStops));
    }

    /** Keeps the edit that was not applied, so the member can run it again or drop it. */
    conflict() {
        return this.close((edit) => {
            this.refused = edit;
            return false;
        });
    }

    /**
     * Ends the running edit without a change.
     *
     * @param {string} text why
     */
    fail(text) {
        return this.close(() => {
            this.ports.failed(text);
            return false;
        });
    }

    /**
     * Tells of a new plan.
     *
     * @param {Flight | null | undefined} flight the flight with the plan
     * @param {string} what what the member did
     * @param {ApiDto<'TradeRouteChange'> | null | undefined} change what the plan changed
     */
    tell(flight, what, change) {
        this.ports.news.tell(flight && change ? { flight, what, change } : null);
    }

    /** Runs the edit that was not applied on the flight as it is. */
    again() {
        const { refused } = this;
        this.drop();
        void refused?.again();
    }

    /** Drops the edit that was not applied. */
    drop() {
        this.refused = null;
        this.ports.draw();
    }

    /** Stops following the running edit, whose result the server applies all the same. */
    leave() {
        this.jobs.leave();
    }
}
