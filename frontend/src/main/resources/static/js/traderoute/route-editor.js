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

/** Changes the shown route step by step (REQ-TRADE-048 to REQ-TRADE-064). */

import { dropWish, ReadFailure } from '/js/kernel/last-wish.js';
import { showFrontendErrorToast } from '/js/kernel/toast.js';
import { editedStatus, editMarkup } from '/js/traderoute/route-edit-controls.js';
import { RouteHistory } from '/js/traderoute/route-history.js';
import { isEnded, JOB_EXPIRED, RouteJobs } from '/js/traderoute/route-job.js';
import { withMark, withoutMark } from '/js/traderoute/route-marks.js';
import { renewalDeviations, withoutBase } from '/js/traderoute/route-renewal.js';
import { sameDraft } from '/js/traderoute/route-request.js';
import { jobStatus, switchedOffStatus, workingStatus } from '/js/traderoute/route-status.js';
import {
    accepting,
    editStops,
    inserted,
    moved,
    pinSwitched,
    releasing,
    without,
} from '/js/traderoute/route-stops.js';
import { refusedText, routeText } from '/js/traderoute/route-text.js';
import { computedRoute, holdShown, stateOf } from '/js/traderoute/route-work.js';

/** @import { RouteChoices } from '/js/traderoute/route-choices.js' */
/** @import { EditStep } from '/js/traderoute/route-history.js' */
/** @import { JobPorts, JobRefusal, RouteJob } from '/js/traderoute/route-job.js' */
/** @import { RouteDraft } from '/js/traderoute/route-request.js' */
/** @import { TradeAtStop } from '/js/traderoute/route-marks.js' */
/** @import { EditStop } from '/js/traderoute/route-stops.js' */
/** @import { EditMarkup } from '/js/traderoute/route-timeline.js' */
/** @import { RouteWork, ShownState } from '/js/traderoute/route-work.js' */

/** @typedef {ApiDto<'TradeRoute'>} Route */

/** How the cargo of an edit came about by what the re-plan does with it. */
const HOW_OF_MODE = /** @type {const} */ ({
    REPLAN: 'replan',
    ADD: 'replan',
    KEEP: 'keep',
    HOLD: 'hold',
});

/**
 * What an edit asks for.
 *
 * @typedef {object} EditAsk
 * @property {'replan' | 'optimise'} [kind] the kind of job, a re-plan when left out
 * @property {ApiDto<'RouteReplanRequest'>['mode']} [mode] what a re-plan does with the cargo
 * @property {ApiDto<'RouteTakenTrade'>[]} [taken] the alternatives a re-plan adds
 * @property {EditStop[]} [stops] the changed stops
 * @property {RouteDraft} [request] the changed request
 * @property {ApiDto<'RouteMark'>[]} [marks] the changed marks
 * @property {string} what the name of the step's text
 * @property {string} [about] what that text is filled with
 */

/**
 * The route an edit starts from: one a job computed, or the one of a flight.
 *
 * @typedef {{ jobId: string | undefined, routeIndex: number }
 *     | { flightId: string | undefined, routeCounter: number | undefined }} EditBase
 */

/**
 * What the body of an edit names.
 *
 * @typedef {object} EditBody
 * @property {EditBase} [base] the route it starts from
 * @property {RouteDraft} [request] the request, left out for the one of the base
 * @property {EditStop[]} [stops] every stop but a round trip's return, left out for those of the base
 * @property {ApiDto<'RouteMark'>[]} [marks] the marks, left out for those of the base
 * @property {string[]} [removedTerminalIds] what stays off, left out for what the base has
 */

/**
 * A running edit. `before` is the route a re-plan without a base replaces.
 *
 * @typedef {EditAsk & {
 *     edit: EditBody,
 *     tab: number,
 *     asked: RouteDraft | null,
 *     job: RouteJob | null,
 *     before: Route | null,
 *     again: () => void,
 *     done: (stepped: boolean) => void,
 *     ended: Promise<boolean>,
 * }} PendingEdit
 */

/**
 * What the editor works with.
 *
 * @typedef {object} EditorPorts
 * @property {JobPorts['fetch']} fetch the requests
 * @property {JobPorts['later']} later runs something after a delay
 * @property {JobPorts['cancel']} cancel takes that back
 * @property {(work: (draft: RouteDraft) => RouteDraft) => void} changeDraft changes the working
 *     request of the form
 * @property {() => boolean} [isSearching] whether a job is asked for that takes the place of the routes
 * @property {(position: number) => void} onInsert hears that a stop is wanted at a position
 * @property {(trade: TradeAtStop) => void} onMark hears that a trade is to be marked
 * @property {(trade: TradeAtStop) => void} onAlternatives hears that a marked trade needs another
 *     way
 * @property {() => void} onStep hears that another state of the route shows
 * @property {() => void} onWaiting hears that a running edit went on
 * @property {(refusal: JobRefusal, again: () => void) => void} onRefused hears why an edit did not
 *     start and how to ask again
 * @property {(text: string) => void} onFailed hears why an edit found no route
 */

/** Edits the routes of a working state and keeps their steps. */
export class RouteEditor {
    /**
     * @param {RouteWork} work the working state
     * @param {RouteChoices} choices the choices
     * @param {EditorPorts} ports what the editor works with
     */
    constructor(work, choices, ports) {
        this.work = work;
        this.choices = choices;
        this.ports = ports;
        /** The running edit with the tab it belongs to. */
        this.pending = /** @type {PendingEdit | null} */ (null);
        this.jobs = new RouteJobs({
            fetch: ports.fetch,
            later: ports.later,
            cancel: ports.cancel,
            onJob: (job) => this.take(job),
            onRefused: (refusal) => this.refuse(refusal),
            onLost: () => this.fail(routeText('status.ABORTED')),
            onSwitched: () => ports.onWaiting(),
        });
    }

    /**
     * Finds the edit steps of a route.
     *
     * @param {number} [tab] the position of the route, the shown one when left out
     * @returns {RouteHistory} its steps
     */
    history(tab = this.work.shown) {
        this.work.edits[tab] ??= new RouteHistory(this.choices.limits.historySteps);
        return this.work.edits[tab];
    }

    /** @returns {ShownState} what shows, which an edit always has */
    state() {
        return /** @type {ShownState} */ (stateOf(this.work));
    }

    /** @returns {Route} the shown route */
    route() {
        const { job, index } = this.state();
        return /** @type {Route} */ (job.result?.routes?.[index]);
    }

    /** @returns {() => boolean} tells whether the route that shows now still does */
    held() {
        return holdShown(this.work);
    }

    /** @returns {RouteDraft} the request the shown route answers */
    request() {
        return this.state().asked ?? this.work.draft;
    }

    /** @returns {ApiDto<'RouteJobShip'>[]} the ships that fly the shown route */
    ships() {
        return this.state().job.ships ?? [];
    }

    /** @returns {number} the first stop whose cargo can change, which is every one before a flight */
    openStop() {
        return 0;
    }

    /** @returns {Route[]} the plans before the shown one, the newest first */
    earlier() {
        const { shown, job } = this.work;
        const history = this.history();
        const steps = history.steps
            .slice(0, history.at - history.dropped)
            .map((step) => step.job?.result?.routes?.[step.index]);
        const plans = [job?.result?.routes?.[shown], ...steps];
        return plans.reverse().flatMap((plan) => (plan ? [plan] : []));
    }

    /** @returns {number[]} the positions of the edited routes */
    edited() {
        return Object.keys(this.work.edits)
            .map(Number)
            .filter((tab) => this.work.edits[tab].isEdited());
    }

    /** @returns {boolean} whether a search runs, which every edit has to wait for */
    isLocked() {
        const { job } = this.work;
        const isRunning = job !== null && !isEnded(job);
        return (
            isRunning || this.pending?.kind === 'optimise' || this.ports.isSearching?.() === true
        );
    }

    /** @returns {EditMarkup} the controls of the shown route */
    controls() {
        const history = this.history();
        const controls = editMarkup(this.route(), {
            history,
            locked: this.isLocked(),
            searchStops: this.choices.limits.searchStops,
            routeStops: this.choices.limits.routeStops,
            endTerminalId: this.state().asked?.endTerminalId ?? null,
            built: this.work.built !== null,
            nameOf: (id) => this.choices.commodity(id)?.name ?? routeText('chip.gone'),
        });
        controls.previousJob = history.previousJob(this.work.job);
        return controls;
    }

    /**
     * Renders the status line while an edit runs and for a route with steps.
     *
     * @returns {{ tint: 'info' | 'success' | 'warning' | 'danger', markup: KrtHtml, running: boolean }
     *     | null} the line and whether it counts on, or null for an unedited route
     */
    status() {
        const { pending } = this;
        if (pending) {
            if (this.jobs.isOff) return { ...switchedOffStatus(), running: true };
            const line =
                pending.kind === 'optimise' && pending.job
                    ? jobStatus(pending.job, this.choices.limits.shortSearchStops, Date.now())
                    : workingStatus('edit.running');
            return { ...line, running: true };
        }
        const history = this.history();
        const state = stateOf(this.work);
        if (!state || history.length === 0) return null;
        return { ...editedStatus(history, state), running: false };
    }

    /**
     * Gives up the running edit.
     *
     * @returns {boolean} whether one ran
     */
    leave() {
        const isRunning = this.stop();
        this.jobs.leave();
        this.settle(false);
        return isRunning;
    }

    /**
     * Ends the running edit.
     *
     * @param {boolean} stepped whether it became a step
     */
    settle(stepped) {
        const { pending } = this;
        this.pending = null;
        pending?.done(stepped);
    }

    /**
     * Stops the running edit.
     *
     * @returns {boolean} whether one ran
     */
    stop() {
        if (!this.pending) return false;
        this.jobs.stop();
        return true;
    }

    /**
     * Does what an edit button asks for, in place of what the page waits to open.
     *
     * @param {string} action the action
     * @param {{ stop?: string, commodity?: string, side?: string }} [about] the position of its stop,
     *     and the commodity and what the route does with it, for an action that is about them
     */
    act(action, { stop, commodity, side } = {}) {
        dropWish();
        const index = Number(stop);
        /** @type {TradeAtStop} */
        const trade = {
            stop: index,
            commodityId: commodity ?? '',
            side: side === 'SALE' ? 'SALE' : 'PURCHASE',
        };
        /** @type {Record<string, () => void>} */
        const actions = {
            undo: () => this.walk((history) => history.undo()),
            redo: () => this.walk((history) => history.redo()),
            restore: () =>
                this.walk((history) =>
                    history.add({
                        job: null,
                        index: 0,
                        asked: null,
                        what: 'restored',
                        how: 'none',
                    }),
                ),
            replan: () =>
                this.ask({
                    what: this.route().change?.keptPlan ? 'recomputed' : 'replanned',
                }),
            optimise: () => this.ask({ kind: 'optimise', what: 'optimised' }),
            pin: () => this.pin(index),
            up: () => this.move(index, -1),
            down: () => this.move(index, 1),
            remove: () => this.remove(index),
            insert: () => this.ports.onInsert(index),
            mark: () => this.ports.onMark(trade),
            alternatives: () => this.ports.onAlternatives(trade),
            unmark: () => this.unmark(trade),
        };
        actions[action]?.();
    }

    /**
     * Shows another state of the route.
     *
     * @param {(history: RouteHistory) => void} step changes which one
     */
    walk(step) {
        this.leave();
        step(this.history());
        this.ports.onStep();
    }

    /**
     * Names the terminal of a stop.
     *
     * @param {number} index its position
     * @returns {string} the name
     */
    nameOf(index) {
        return this.route().stops?.[index]?.terminalName ?? '';
    }

    /**
     * Fixes a stop or frees it, which leaves the cargo as it is.
     *
     * @param {number} index its position
     */
    pin(index) {
        const { job, index: position, asked } = this.state();
        const route = this.route();
        const stops = pinSwitched(editStops(route), index);
        const { pinned } = stops[index];
        /** @type {Route} */
        const shown = {
            ...route,
            change: route.change?.keptPlan ? route.change : undefined,
            stops: (route.stops ?? []).map((stop, at) =>
                at === index ? { ...stop, pinned } : stop,
            ),
        };
        this.walk((history) =>
            history.add({
                job: {
                    ...job,
                    result: { ...job.result, routes: this.routesWith(shown) },
                },
                index: position,
                asked,
                what: pinned ? 'pinned' : 'freed',
                about: this.nameOf(index),
                how: 'none',
            }),
        );
    }

    /**
     * Puts a route in the place of the shown one.
     *
     * @param {Route} route the route
     * @returns {Route[]} the routes of the shown job with it
     */
    routesWith(route) {
        const { job, index } = this.state();
        return (job.result?.routes ?? []).with(index, route);
    }

    /**
     * Moves a stop and shows what still works of the cargo (REQ-TRADE-057).
     *
     * @param {number} index its position
     * @param {-1 | 1} by the direction
     */
    move(index, by) {
        const stops = moved(editStops(this.route()), index, by);
        if (stops)
            this.ask({
                stops,
                mode: 'KEEP',
                what: 'moved',
                about: this.nameOf(index),
            });
    }

    /**
     * Takes a stop off and plans the cargo anew (REQ-TRADE-052).
     *
     * @param {number} index its position
     */
    remove(index) {
        const stops = editStops(this.route());
        const { terminalId } = stops[index];
        this.changeRequest((draft) => releasing(draft, terminalId), {
            stops: without(stops, index),
            what: 'removed',
            about: this.nameOf(index),
        });
    }

    /**
     * Adds a stop and plans the cargo anew (REQ-TRADE-053, REQ-TRADE-056).
     *
     * @param {number} position where it goes
     * @param {{ id: string, name: string }} terminal its terminal
     * @param {'inserted' | 'appended'} what whether it follows the last stop
     * @param {boolean} hold whether the earlier cargo stays
     */
    insert(position, { id, name }, what, hold) {
        this.changeRequest((draft) => accepting(draft, id), {
            stops: inserted(editStops(this.route()), position, id),
            mode: hold ? 'HOLD' : 'REPLAN',
            what,
            about: name,
        });
    }

    /**
     * Adds alternatives to the plan (REQ-TRADE-060).
     *
     * @param {ApiDto<'RouteTakenTrade'>[]} taken the alternatives
     * @param {string} about the names of their commodities
     */
    addTrades(taken, about) {
        this.ask({ mode: 'ADD', taken, what: 'taken', about });
    }

    /**
     * Makes the first route of a build from its start and a second stop (REQ-TRADE-069).
     *
     * @param {{ id: string, name: string }} terminal the second stop
     */
    begin({ id, name }) {
        const { built } = this.work;
        const start = built?.startTerminalId;
        if (!built || !start) return;
        const change = (/** @type {RouteDraft} */ draft) => accepting(draft, id);
        this.ports.changeDraft(change);
        this.ask({
            request: change(built),
            stops: [start, id].map((terminalId) => ({ terminalId, pinned: true })),
            what: 'appended',
            about: name,
        });
    }

    /**
     * Marks what a terminal has no more of or does not want any more (REQ-TRADE-059).
     *
     * @param {TradeAtStop} trade the trade
     * @param {number} remainingScu how much is left for all ships together
     * @returns {Promise<boolean>} whether the plan followed
     */
    mark(trade, remainingScu) {
        const route = this.route();
        return this.ask({
            marks: withMark(route, trade, remainingScu),
            mode: 'KEEP',
            what: 'marked',
            about: this.nameOf(trade.stop),
        });
    }

    /**
     * Takes a mark back and plans the cargo anew.
     *
     * @param {TradeAtStop} trade the marked trade
     */
    unmark(trade) {
        this.ask({
            marks: withoutMark(this.route(), trade),
            what: 'unmarked',
            about: this.nameOf(trade.stop),
        });
    }

    /**
     * Names the shown route for a job that starts from it.
     *
     * @returns {{ edit: EditBody, renewed: EditBody }} the route with its base, and without it for a
     *     base that expired
     */
    basis() {
        const state = this.state();
        return {
            edit: { base: computedRoute(state), stops: editStops(this.route()) },
            renewed: withoutBase(state),
        };
    }

    /**
     * Asks for an edit that also changes what the working request says.
     *
     * @param {(draft: RouteDraft) => RouteDraft} change the change
     * @param {EditAsk} ask the edit
     */
    changeRequest(change, ask) {
        const { asked } = this.state();
        this.ports.changeDraft(change);
        const request = asked && change(asked);
        this.ask(request && !sameDraft(request, asked) ? { ...ask, request } : ask);
    }

    /**
     * Asks for an edit of the shown route.
     *
     * @param {EditAsk} ask the edit
     * @returns {Promise<boolean>} settles once it ended: whether it became a step
     */
    ask(ask) {
        const state = stateOf(this.work);
        const { request, stops, marks } = ask;
        return this.run(
            ask,
            {
                base: state ? computedRoute(state) : undefined,
                request,
                stops: stops ?? editStops(this.route()),
                marks,
            },
            { before: null, again: () => this.ask(ask) },
        );
    }

    /**
     * Plans the cargo of the shown stops anew without the job of the route, which cannot be read any
     * more (REQ-TRADE-050). A running edit of the shown route does that itself, and one of another
     * route is not given up for it.
     *
     * @returns {Promise<boolean>} settles once it ended: whether it became a step
     * @throws {ReadFailure} while another route is edited
     */
    async renew() {
        const { pending } = this;
        if (pending?.tab === this.work.shown) return pending.ended;
        if (pending) throw new ReadFailure(routeText('edit.otherRoute'));
        return this.run({ what: 'renewed' }, withoutBase(this.state()), {
            before: this.route(),
            again: () => this.renew(),
        });
    }

    /**
     * Runs an edit. A running one of an earlier press is given up.
     *
     * @param {EditAsk} ask the edit
     * @param {EditBody} edit what its body names
     * @param {Pick<PendingEdit, 'before' | 'again'>} about what it replaces and how to ask again
     * @returns {Promise<boolean>} settles once it ended: whether it became a step
     */
    run(ask, edit, about) {
        this.leave();
        /** @type {PromiseWithResolvers<boolean>} */
        const ended = Promise.withResolvers();
        const { kind = 'replan', mode = 'REPLAN', taken = [] } = ask;
        const holds = this.held();
        this.pending = {
            ...ask,
            before: about.before,
            again: () => {
                if (holds()) about.again();
                else showFrontendErrorToast(routeText('route.changed'));
            },
            kind,
            edit,
            tab: this.work.shown,
            asked: edit.request ?? stateOf(this.work)?.asked ?? null,
            job: null,
            done: ended.resolve,
            ended: ended.promise,
        };
        this.ports.onWaiting();
        this.jobs.start(kind, kind === 'replan' ? { edit, mode, taken } : { edit });
        return ended.promise;
    }

    /**
     * Takes the refusal of an edit. One whose base expired is asked for once more without it, which
     * plans the cargo of its stops anew (REQ-TRADE-050).
     *
     * @param {JobRefusal} refusal the refusal
     */
    refuse(refusal) {
        const { pending } = this;
        if (!pending) return;
        const { edit } = pending;
        const state = stateOf(this.work, pending.tab);
        if (refusal.code === JOB_EXPIRED && edit.base && state) {
            pending.edit = withoutBase(state, edit);
            pending.asked = pending.edit.request ?? null;
            pending.before = state.job.result?.routes?.[state.index] ?? null;
            pending.kind = 'replan';
            pending.mode = 'REPLAN';
            pending.what = 'renewed';
            this.jobs.start('replan', { edit: pending.edit });
            return;
        }
        this.settle(false);
        this.ports.onRefused(refusal, pending.again);
    }

    /**
     * Takes a state of the running edit's job.
     *
     * @param {RouteJob} job the job
     */
    take(job) {
        const { pending } = this;
        if (!pending) return;
        pending.job = job;
        if (!isEnded(job)) {
            this.ports.onWaiting();
            return;
        }
        const [route] = job.result?.routes ?? [];
        if (!route) {
            const refusal = job.result?.refusal;
            this.fail(refusal ? refusedText(refusal) : routeText('status.ABORTED'));
            return;
        }
        this.history(pending.tab).add({
            job: pending.before
                ? {
                      ...job,
                      result: {
                          ...job.result,
                          deviations: renewalDeviations(pending.before, route),
                      },
                  }
                : job,
            index: 0,
            asked: pending.asked,
            what: this.nameOfStep(pending, route),
            about: pending.about,
            how: HOW_OF_MODE[pending.mode ?? 'REPLAN'],
        });
        this.pending = null;
        this.ports.onStep();
        pending.done(true);
    }

    /**
     * Names what an edit did, which a search for better stops only knows at its end.
     *
     * @param {EditAsk & { tab: number }} pending the edit
     * @param {Route} route what it found
     * @returns {string} the name of the step's text
     */
    nameOfStep({ kind, what, tab }, route) {
        if (kind !== 'optimise') return what;
        const state = stateOf(this.work, tab);
        const before = state?.job.result?.routes?.[state.index];
        const order = (/** @type {Route | undefined} */ of) =>
            (of?.stops ?? []).map(({ terminalId }) => terminalId).join();
        return order(before) === order(route) ? 'optimisedSame' : what;
    }

    /**
     * Ends the running edit without a step.
     *
     * @param {string} text why
     */
    fail(text) {
        this.settle(false);
        this.ports.onFailed(text);
    }
}
