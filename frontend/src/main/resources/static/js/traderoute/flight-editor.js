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

import { basisOf } from '/js/traderoute/flight-request.js';
import { SeenRoute } from '/js/traderoute/flight-seen-route.js';
import { isLost } from '/js/traderoute/lost-answer.js';
import { stepText } from '/js/traderoute/route-edit-controls.js';
import { isEnded, RouteJobs } from '/js/traderoute/route-job.js';
import { refusalText } from '/js/traderoute/route-status.js';
import { refusedText, routeText } from '/js/traderoute/route-text.js';

/** @import { Intent } from '/js/traderoute/flight-intents.js' */
/** @import { FlightNews } from '/js/traderoute/flight-news.js' */
/** @import { Flight } from '/js/traderoute/flight-state.js' */
/** @import { FlightOutcome, FlightStore } from '/js/traderoute/flight-store.js' */
/** @import { RouteChoices } from '/js/traderoute/route-choices.js' */
/** @import { DialogEditor } from '/js/traderoute/route-edit-dialogs.js' */
/** @import { JobPorts, JobRefusal, RouteJob } from '/js/traderoute/route-job.js' */
/** @import { TradeAtStop } from '/js/traderoute/route-marks.js' */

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
 * @property {Flight} before the flight as the member saw it
 * @property {(flight: Flight) => unknown} again asks for the same on another state of the flight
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
 * @property {() => void} unsure hears that nobody knows whether an edit will count
 */

/** Edits the route of a flight, one edit at a time. */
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
        /** Whether a write of the route is under way. */
        this.writing = false;
        /** The edit that was not applied because the flight changed. */
        this.refused = /** @type {FlightEdit | null} */ (null);
        /** Whether the view of the flight is gone. */
        this.left = false;
        const { fetch, later, cancel } = ports;
        this.jobs = new RouteJobs({
            fetch,
            later,
            cancel,
            onJob: (job) => {
                if (isEnded(job)) void this.end(job);
            },
            onRefused: (refusal) => void this.refuse(refusal),
            onLost: () => void this.lose(),
        });
    }

    /** @returns {boolean} whether something changes the route already, which every other edit waits for */
    get busy() {
        return this.pending !== null || this.writing;
    }

    /**
     * Does what an edit button asks for.
     *
     * @param {Flight} flight the flight as the member saw it
     * @param {string} action the action
     * @param {{ stop?: string, commodity?: string, side?: string }} [about] the trade of an action that
     *     is about one
     */
    act(flight, action, about) {
        new SeenRoute(this, flight).act(action, about);
    }

    /**
     * Runs a write of the route and locks the controls meanwhile.
     *
     * @param {() => Promise<FlightOutcome>} send sends it
     * @returns {Promise<FlightOutcome | null>} how it ended, null when something else changes the route
     */
    async write(send) {
        if (this.busy) return null;
        this.writing = true;
        this.ports.draw();
        try {
            return await send();
        } finally {
            this.writing = false;
        }
    }

    /**
     * Writes the marks of the flight.
     *
     * @param {Intent} intent what changes about them
     * @param {Flight} flight the flight as the member saw it
     * @returns {Promise<Flight | null>} the marked flight, or null when the marks stay
     */
    async mark(intent, flight) {
        const { marks } = this.possible(intent, flight) ?? {};
        if (!marks) return null;
        const outcome = await this.write(() => this.store.mark(flight, marks));
        if (outcome?.reason === 'changed') {
            this.refused = this.editOf(intent, flight, (now) => this.mark(intent, now));
            this.ports.draw();
            return null;
        }
        return outcome && this.ports.settled(outcome) ? this.store.flight : null;
    }

    /**
     * Takes over what the ships can do today, which plans the rest anew (REQ-TRADE-133).
     *
     * @param {Flight} flight the flight as the member saw it
     */
    async takeShips(flight) {
        const outcome = await this.write(() => this.store.takeShips(flight));
        if (!outcome) return;
        this.tell(outcome.body, routeText('flight.ships.taken'), outcome.body?.change);
        this.ports.settled(outcome);
    }

    /**
     * Takes an edit back or repeats it. The server holds the steps for every device
     * (REQ-TRADE-147).
     *
     * @param {'undo' | 'redo'} way which one
     * @param {Flight} flight the flight as the member saw it
     */
    async walk(way, flight) {
        const outcome = await this.write(() => this.store.walk(flight, way));
        if (outcome) this.ports.settled(outcome);
    }

    /**
     * Asks for an edit on a state of the flight and says so where it is not possible there.
     *
     * @param {Intent} intent the edit
     * @param {Flight} flight the state
     * @returns {ReturnType<Intent['on']>} what to ask for, or null
     */
    possible(intent, flight) {
        const ask = intent.on(flight);
        if (!ask) this.ports.failed(routeText('flight.conflict.gone', stepText(intent)));
        return ask;
    }

    /**
     * Describes an edit.
     *
     * @param {Intent} intent the edit
     * @param {Flight} before the flight as the member saw it
     * @param {FlightEdit['again']} again asks for the same on another state of the flight
     * @returns {FlightEdit} the edit
     */
    editOf(intent, before, again) {
        return { what: stepText(intent), before, again };
    }

    /**
     * Runs an edit of the flight. While something changes the route already, no other starts.
     *
     * @param {Intent} intent the edit
     * @param {Flight} flight the flight as the member saw it
     * @returns {Promise<boolean>} settles once it ended: whether it was applied
     */
    run(intent, flight) {
        const ask = this.busy ? null : this.possible(intent, flight);
        if (ask && !this.store.online) this.ports.failed(routeText('flight.not.offline'));
        if (!ask || !this.store.online) return Promise.resolve(false);
        const { kind = 'replan', mode = 'REPLAN', taken = [], request, stops } = ask;
        const basis = basisOf(flight);
        const edit = { ...basis, request: request ?? basis.request, stops };
        /** @type {PromiseWithResolvers<boolean>} */
        const ended = Promise.withResolvers();
        this.done = ended.resolve;
        this.refused = null;
        this.pending = this.editOf(intent, flight, (now) => this.run(intent, now));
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
        if (!route) return this.fail(refusal ? refusedText(refusal) : routeText('status.ABORTED'));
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
        if (isLost(status)) return this.lose();
        return this.fail(refusalText(refusal, this.choices.limits.shortSearchStops));
    }

    /**
     * Keeps the edit that was not applied, so the member can run it again or drop it. Without the view
     * of the flight it only says so.
     */
    conflict() {
        return this.close((edit) => {
            if (this.left) this.ports.failed(routeText('flight.conflict.edit', edit.what));
            else this.refused = edit;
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
     * Ends the running edit without knowing what became of it. The server may still apply it, which then is
     * a change of this page.
     */
    lose() {
        return this.close(({ before }) => {
            const arrived = this.store.flight?.routeCounter !== before.routeCounter;
            this.store.awaited = !arrived;
            if (!arrived) this.ports.unsure();
            return arrived;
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

    /**
     * Runs the edit that was not applied on the flight as the member sees it now. While something changes
     * the route already, the edit stays.
     *
     * @param {Flight} flight the flight
     */
    again(flight) {
        if (this.busy) return;
        const { refused } = this;
        this.drop();
        void refused?.again(flight);
    }

    /** Drops the edit that was not applied. */
    drop() {
        this.refused = null;
        this.ports.draw();
    }

    /**
     * Hears that the view is gone. The server applies the running edit all the same, so its end is still
     * awaited: only then does another change of the route count as one of another device.
     */
    leave() {
        this.left = true;
    }
}
