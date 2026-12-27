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

import { isConflict } from '/js/kernel/krt-conflict.js';
import { editAim } from '/js/traderoute/flight-aims.js';
import { basisOf } from '/js/traderoute/flight-request.js';
import { SeenRoute } from '/js/traderoute/flight-seen-route.js';
import { isLost } from '/js/traderoute/lost-answer.js';
import { stepText } from '/js/traderoute/route-edit-controls.js';
import { isEnded, RouteJobs } from '/js/traderoute/route-job.js';
import { refusalText } from '/js/traderoute/route-status.js';
import { editStops } from '/js/traderoute/route-stops.js';
import { refusedText, routeText } from '/js/traderoute/route-text.js';

/** @import { Intent } from '/js/traderoute/flight-intents.js' */
/** @import { FlightNews } from '/js/traderoute/flight-news.js' */
/** @import { Flight } from '/js/traderoute/flight-state.js' */
/** @import { FlightOutcome, FlightStore } from '/js/traderoute/flight-store.js' */
/** @import { OpenWrite } from '/js/traderoute/open-writes.js' */
/** @import { RouteChoices } from '/js/traderoute/route-choices.js' */
/** @import { DialogEditor } from '/js/traderoute/route-edit-dialogs.js' */
/** @import { JobPorts, JobRefusal, RouteJob } from '/js/traderoute/route-job.js' */
/** @import { TradeAtStop } from '/js/traderoute/route-marks.js' */

/** The problem code of an edit whose flight changed meanwhile. */
const FLIGHT_CHANGED = 'TRADE_ROUTE_FLIGHT_CHANGED';

/** What the problem codes of the route tool begin with. */
const ROUTE_PROBLEM = 'TRADE_ROUTE_';

/**
 * An edit of a flight.
 *
 * @typedef {object} FlightEdit
 * @property {string} what the text of the step
 * @property {Flight} before the flight as the member saw it
 * @property {(flight: Flight) => unknown} again asks for the same on another state of the flight
 * @property {boolean} [lost] whether nobody knows if it was applied before the flight changed
 */

/** @typedef {FlightEdit & { sent: OpenWrite }} RunningEdit an edit with what tells its end */

/**
 * Names what became of an edit that met a changed flight.
 *
 * @param {FlightEdit} edit the edit
 * @returns {string} that it was not applied, or that nobody knows
 */
export const conflictText = ({ what, lost }) =>
    routeText(`flight.conflict.${lost ? 'lost' : 'edit'}`, what);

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
 * @property {() => void} started hears that something changes the route from now on
 * @property {() => void} draw draws the flight again
 * @property {(outcome: FlightOutcome) => boolean} settled takes the end of a write and tells whether
 *     it counts
 * @property {(text: string) => void} failed hears why an edit changed nothing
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
        this.pending = /** @type {RunningEdit | null} */ (null);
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
            onLost: (_id, gone) => void this.settle(gone ? false : null),
            onSwitched: () => ports.draw(),
        });
    }

    /** @returns {boolean} whether the route tool was switched off when the running edit was last read */
    get isOff() {
        return this.jobs.isOff;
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
        this.ports.started();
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
        const { marks } = (this.busy ? null : this.possible(intent, flight)) ?? {};
        if (!marks || !this.isOnline()) return null;
        this.refused = null;
        const outcome = await this.write(() => this.store.mark(flight, marks));
        if (outcome?.reason === 'changed' || outcome?.reason === 'lost') {
            this.refused = {
                ...this.editOf(intent, flight, (now) => this.mark(intent, now)),
                lost: outcome.reason === 'lost',
            };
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

    /** @returns {boolean} whether an edit can be sent; the view says so where it cannot */
    isOnline() {
        const { online } = this.store;
        if (!online) this.ports.failed(routeText('flight.not.offline'));
        return online;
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
        if (!ask || !this.isOnline()) return Promise.resolve(false);
        const { kind = 'replan', mode = 'REPLAN', taken = [], request, stops } = ask;
        const basis = basisOf(flight);
        const edit = { ...basis, request: request ?? basis.request, stops };
        /** @type {PromiseWithResolvers<boolean>} */
        const ended = Promise.withResolvers();
        this.done = ended.resolve;
        this.refused = null;
        const wanted = kind === 'replan' ? (stops ?? editStops(flight.route ?? {})) : null;
        this.pending = {
            ...this.editOf(intent, flight, (now) => this.run(intent, now)),
            sent: this.store.follow(editAim(flight, wanted)),
        };
        this.ports.started();
        void this.jobs.start(kind, kind === 'replan' ? { edit, mode, taken } : { edit });
        return ended.promise;
    }

    /**
     * Ends the running edit and shows the flight as it is.
     *
     * @param {(edit: RunningEdit, flight: Flight | null | undefined) => boolean} work takes the edit and the
     *     flight, undefined where it could not be read, and tells whether the edit was applied
     */
    async close(work) {
        const current = await this.store.read();
        const { pending } = this;
        this.pending = null;
        const isTold = pending !== null && !this.store.hidden;
        const applied = isTold && work(pending, current ? this.store.flight : undefined);
        this.ports.draw();
        this.done?.(applied);
    }

    /**
     * Ends the running edit by what the flight tells about it.
     *
     * @param {boolean | null} told whether the server said that it applied the edit, null while it said
     *     neither. An edit whose job is gone cannot be applied any more
     * @param {ApiDto<'TradeRouteChange'> | null} [change] what the plan changed
     */
    settle(told, change) {
        return this.close((edit, flight) => {
            edit.sent.told = told;
            const verdict = this.store.conclude(edit.sent, flight);
            if (verdict === 'counts') {
                const { flight: now, vaguesTold } = this.store;
                const isSame = now?.id === edit.before.id;
                const isTold = vaguesTold > edit.sent.vaguesTold;
                this.tell(isSame ? now : null, edit.what, change);
                if (isSame && !isTold) this.store.tellVague(edit.sent);
                return true;
            }
            if (verdict === 'open') return false;
            if (!edit.sent.aim.arrives(this.store.flight)) {
                return this.keep({ ...edit, lost: true });
            }
            this.ports.failed(routeText('status.ABORTED'));
            return false;
        });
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
        return this.settle(true, route.change);
    }

    /**
     * Takes the refusal of a job that did not start.
     *
     * @param {JobRefusal} refusal the refusal
     */
    refuse(refusal) {
        const { status, code } = refusal;
        const isNamed = code?.startsWith(ROUTE_PROBLEM) ?? false;
        const stale = isConflict(status, refusal) && !isNamed;
        if (stale || code === FLIGHT_CHANGED) return this.conflict();
        if (isLost(status) && !isNamed) return this.settle(null);
        return this.fail(refusalText(refusal, this.choices.limits.shortSearchStops));
    }

    /**
     * Says why an edit was not applied, or that its flight is over.
     *
     * @param {RunningEdit} edit the edit
     * @param {() => void} say says why
     * @returns {false} as it was not applied
     */
    deny(edit, say) {
        if (this.store.flight?.id === edit.before.id) say();
        else this.ports.settled(this.store.endedFor(edit.sent));
        return false;
    }

    /**
     * Keeps an edit that met a changed flight, so the member can run it again or drop it. Without the view
     * of the flight it only says so.
     *
     * @param {RunningEdit} edit the edit
     * @returns {false} as it was not applied
     */
    keep(edit) {
        return this.deny(edit, () => {
            if (this.left) this.ports.failed(conflictText(edit));
            else this.refused = edit;
        });
    }

    /** Ends the running edit, which met a flight that changed. */
    conflict() {
        return this.close((edit) => {
            this.store.unfollow(edit.sent);
            return this.keep(edit);
        });
    }

    /**
     * Ends the running edit without a change.
     *
     * @param {string} text why
     */
    fail(text) {
        return this.close((edit) => {
            this.store.unfollow(edit.sent);
            return this.deny(edit, () => this.ports.failed(text));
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
     * the route already, or without a connection, the edit stays.
     *
     * @param {Flight} flight the flight
     */
    again(flight) {
        const { refused } = this;
        if (this.busy || !refused || !this.isOnline()) return;
        this.drop();
        void refused.again(flight);
    }

    /** Drops the edit that was not applied. */
    drop() {
        this.refused = null;
        this.ports.draw();
    }

    /** Hears that the view is gone. The server applies the running edit all the same. */
    leave() {
        this.left = true;
    }
}
