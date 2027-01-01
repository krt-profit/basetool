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
 * The planner: the request box beside the result of its job (REQ-TRADE-072, REQ-TRADE-073). Both work
 * on the one working state of the tab.
 */

import { krtHtml } from '/js/kernel/krt-html.js';
import { askLast, dropWish, ReadFailure } from '/js/kernel/last-wish.js';
import { nextDraft } from '/js/traderoute/flight-next.js';
import { oneAtATime } from '/js/traderoute/one-at-a-time.js';
import { addressPart, missionPageUrl, PLANNER_PAGE } from '/js/traderoute/route-address.js';
import { placeBeside } from '/js/traderoute/route-beside.js';
import { RouteEditor } from '/js/traderoute/route-editor.js';
import { RouteForm } from '/js/traderoute/route-form.js';
import { draftOf, firstGap, freshDraft, sameDraft } from '/js/traderoute/route-request.js';
import {
    missionSource,
    plannerButtons,
    savedSource,
    SOURCE_OF,
    unitSource,
    updateSource,
} from '/js/traderoute/route-source.js';
import { StartScreen } from '/js/traderoute/route-start.js';
import { routeText } from '/js/traderoute/route-text.js';
import { RouteView } from '/js/traderoute/route-view.js';
import { holdShown, isShown, startBuilding, stateOf } from '/js/traderoute/route-work.js';

/** @import { Beside } from '/js/traderoute/route-beside.js' */
/** @import { RouteChoices } from '/js/traderoute/route-choices.js' */
/** @import { RouteJob } from '/js/traderoute/route-job.js' */
/** @import { TradeAtStop } from '/js/traderoute/route-marks.js' */
/** @import { RouteDraft } from '/js/traderoute/route-request.js' */
/** @import { RouteRatingPorts } from '/js/traderoute/route-ratings.js' */
/** @import { ViewParts } from '/js/traderoute/route-view.js' */
/** @import { Conflict } from '/js/traderoute/route-source.js' */
/** @import { ComputedRoute, RouteSource, RouteWork } from '/js/traderoute/route-work.js' */
/** @import { RouteFetch } from '/js/traderoute/route-write.js' */

/** The group of the form each gap of a request belongs to. */
const GROUP_OF_GAP = /** @type {const} */ ({
    ships: 'ships',
    minimumProfit: 'objective',
    locationKinds: 'places',
    loadingModes: 'places',
    terminals: 'terminals',
});

/**
 * Names the page a stored route belongs to.
 *
 * @param {RouteSource} source the stored route
 * @returns {string} its address
 */
function pageOf(source) {
    if (source.kind === 'saved') return '/trade-routes/routes';
    if (source.kind === 'mission') return missionPageUrl(source);
    return `/trade-routes/${source.kind === 'unit' ? `unit/${addressPart(source.id)}` : `code/${addressPart(source.code)}`}`;
}

/**
 * Hears of a new saved route.
 *
 * @typedef {(route: ApiDto<'SavedRouteSummary'>, computed: ComputedRoute) => void} SavedAs
 */

/**
 * Hears of a new unit route.
 *
 * @typedef {(route: ApiDto<'UnitRouteSummary'>, computed: ComputedRoute) => void} AddedToUnit
 */

/**
 * Hears of a new mission route.
 *
 * @typedef {(route: ApiDto<'MissionRouteSummary'>, computed: ComputedRoute) => void} AddedToMission
 */

/**
 * What the planner works with.
 *
 * @typedef {object} PlannerPorts
 * @property {boolean} [openingRoute] whether opening a route takes precedence over the kept draft
 * @property {RouteFetch} fetch the requests
 * @property {(shipTypeId: string) => Promise<ApiDto<'MeasuringDrivesDto'>>} readDrives reads the
 *     drives that fit a ship type
 * @property {() => void} openRequest shows the request where the page collapsed it
 * @property {(draft: RouteDraft) => void} keepForm remembers the last values the member gave the form
 *     for a route of their own
 * @property {(work: RouteWork) => void} keepWork remembers the working state of the tab
 * @property {() => Storage} storage opens the storage of the tab
 * @property {(view: RouteView, onSaved: SavedAs) => Promise<void>} save saves the shown route
 * @property {(conflict: Conflict, holds: () => boolean) => Promise<'reload' | 'save' | null>} conflicted asks what becomes
 *     of an update whose route changed or is gone
 * @property {(view: RouteView) => Promise<void>} share shares the shown route
 * @property {(view: RouteView) => Promise<void>} fly flies the shown route
 * @property {(view: RouteView, onAdded: AddedToUnit) => Promise<void>} toUnit adds the shown route to a unit
 * @property {(view: RouteView, beside: Extract<Beside, { kind: 'mission' }>, onAdded: AddedToMission)
 *     => Promise<void>} toMission adds the shown route to a mission
 * @property {(editor: RouteEditor, position: number) => void} insertStop lets the member choose a
 *     terminal for a further stop
 * @property {(editor: RouteEditor, trade: TradeAtStop) => void} markTrade asks how much of a trade
 *     is left
 * @property {(editor: RouteEditor, trade: TradeAtStop) => void} otherWay offers another way for a
 *     marked trade
 * @property {(title: string, text: string, label: string) => Promise<boolean>} confirm asks the
 *     member
 * @property {RouteRatingPorts} ratings reads and takes the member's reports
 * @property {() => void} follow marks the stop at the top of the timeline after a redraw
 */

/** Lets a member state a request, search and see the result. */
export class RoutePlanner {
    /**
     * @param {ViewParts & { form: HTMLElement, source: HTMLElement, changed: HTMLElement,
     *     begin: HTMLElement }} parts the parts of the page: the request box, the bar that names an
     *     opened route, the bar of a changed request, the start screen and the parts of the result
     * @param {RouteChoices} choices the choices
     * @param {RouteWork} work the working state to start with
     * @param {PlannerPorts} ports what the planner works with
     */
    constructor(parts, choices, work, ports) {
        this.parts = parts;
        this.work = work;
        this.ports = ports;
        this.choices = choices;
        /** Whether the drawn controls are locked. */
        this.locked = false;
        this.alone = oneAtATime();
        this.editor = new RouteEditor(work, choices, {
            fetch: ports.fetch,
            later: (run, delay) => window.setTimeout(run, delay),
            cancel: (handle) => window.clearTimeout(handle),
            changeDraft: (change) => this.changeDraft(change),
            isSearching: () => Boolean(this.view?.asking),
            onInsert: (position) => ports.insertStop(this.editor, position),
            onMark: (trade) => ports.markTrade(this.editor, trade),
            onAlternatives: (trade) => ports.otherWay(this.editor, trade),
            onStep: () => this.view.showStep(),
            onWaiting: () => this.showWaiting(),
            onRefused: (refusal, again) => {
                this.view.renderResult();
                this.view.showRefusal(refusal, again);
            },
            onFailed: (text) => {
                this.view.renderResult();
                this.view.showProblem(text);
            },
        });
        this.view = new RouteView(parts, choices, work, {
            fetch: ports.fetch,
            keepWork: ports.keepWork,
            buttons: (shown) => plannerButtons(shown, choices.limits.searchStops),
            pageAddress: () => PLANNER_PAGE,
            onAction: (action) => this.act(action),
            follow: ports.follow,
            ratings: ports.ratings,
            editor: this.editor,
            restart: () => this.restart(),
            onDrawn: () => {
                this.locked = this.editor.isLocked();
                this.renderChanged();
                this.begin?.render();
            },
        });
        this.form = new RouteForm(parts.form, choices, work.draft, {
            readDrives: ports.readDrives,
            openingRoute: ports.openingRoute,
            onChange: (draft) => this.takeDraft(draft),
            reveal: ports.openRequest,
        });
        this.begin = new StartScreen(parts.begin, this.editor, {
            fetch: ports.fetch,
            later: (run, delay) => window.setTimeout(run, delay),
            cancel: (handle) => window.clearTimeout(handle),
            storage: ports.storage,
        });
        this.begin.render();
        this.renderSource();
        parts.changed.addEventListener('click', (event) => {
            const button = /** @type {Element} */ (event.target).closest('button');
            if (button?.dataset.routeChanged === 'search') this.search();
            if (button?.dataset.routeChanged === 'replan') this.replanRequest();
        });
    }

    /** Hears the signal that some job of the member changed. */
    signalled() {
        this.view.jobs.signalled();
        this.editor.jobs.signalled();
    }

    /** Shows that an edit runs, and the controls it locks. */
    showWaiting() {
        if (this.editor.isLocked() !== this.locked) this.view.renderResult();
        this.view.renderStatus();
    }

    /** Shows the bar about a changed request while the form differs from it (REQ-TRADE-062). */
    renderChanged() {
        const { asked } = stateOf(this.work) ?? {};
        const shown = this.view?.routes().length > 0 && !this.editor.isLocked();
        const { changed } = this.parts;
        const hadFocus = changed.contains(document.activeElement);
        changed.hidden = !shown || !asked || sameDraft(this.work.draft, asked);
        if (hadFocus && changed.hidden) this.parts.status.focus();
    }

    /**
     * Changes what the form asks for.
     *
     * @param {(draft: RouteDraft) => RouteDraft} change the change
     */
    changeDraft(change) {
        const draft = change(this.work.draft);
        this.form.update(draft);
        this.takeDraft(draft);
    }

    /** Plans the cargo of the shown stops anew for the request of the form (REQ-TRADE-062). */
    replanRequest() {
        dropWish();
        if (this.showGap()) return;
        this.editor.ask({
            request: structuredClone(this.work.draft),
            what: 'request',
        });
    }

    /**
     * Opens the group of the form that keeps the request from being sent.
     *
     * @param {string[]} [allowed] the gaps that do not matter
     * @returns {boolean} whether one does
     */
    showGap(allowed = []) {
        if (this.form.focusInvalidNumber()) return true;
        const gap = firstGap(this.work.draft);
        if (!gap || allowed.includes(gap)) return false;
        this.form.openGroup(GROUP_OF_GAP[gap]);
        this.view.showProblem(routeText(`missing.${gap}`));
        return true;
    }

    /**
     * Asks before a new route discards edits or shortens the shown one (REQ-TRADE-048,
     * REQ-TRADE-064).
     *
     * @param {boolean} [building] whether the new one is built, which no number of stops limits
     * @returns {Promise<boolean>} whether the new one may take its place
     */
    async mayDiscard(building = false) {
        const { maxStops } = this.work.draft;
        const stops = this.view.routes()[this.work.shown]?.stops?.length ?? 0;
        const reasons = [
            this.editor.edited().length > 0 && routeText('discard.edits'),
            !building && stops > maxStops && routeText('discard.stops', stops, maxStops),
        ].filter(Boolean);
        if (reasons.length === 0) return true;
        return this.ports.confirm(
            routeText('discard.title'),
            reasons.join(' '),
            routeText('discard'),
        );
    }

    /**
     * Does what a button of the result asks for.
     *
     * @param {string} action the action
     */
    act(action) {
        if (action === 'save') this.save();
        if (action === 'update') void this.alone(() => this.update());
        if (action === 'share') this.ports.share(this.view);
        if (action === 'fly') this.ports.fly(this.view);
        if (action === 'unit') this.toUnit();
        if (action === 'search') this.search();
        if (action === 'optimise') this.editor.act(action);
    }

    /**
     * Saves the shown route as a new one. Of two saved routes, the new one is the source from then
     * on.
     */
    save() {
        this.ports.save(this.view, (route, computed) => {
            if (this.work.source?.kind === 'saved') {
                this.becomeSource(savedSource(route, computed), computed);
            }
            this.view.markSaved(computed);
        });
    }

    /**
     * Makes a stored copy the source of the shown route, unless another route shows by now.
     *
     * @param {RouteSource} source the stored copy
     * @param {ComputedRoute} computed the route it was made from
     */
    becomeSource(source, computed) {
        if (!isShown(this.work, computed)) return;
        this.work.source = source;
        this.renderSource();
        this.view.keep();
        this.view.renderResult();
    }

    /**
     * Adds the shown route to a unit. Of two unit routes, the new one is the source from then on.
     */
    toUnit() {
        this.ports.toUnit(this.view, (route, computed) => {
            if (this.work.source?.kind === 'unit') {
                this.becomeSource(unitSource(route, computed), computed);
            }
        });
    }

    /**
     * Writes the shown route back to its source (REQ-TRADE-067, REQ-TRADE-106). A route that had to be
     * planned anew only shows, so that the member sees its deviations before they replace the source.
     */
    async update() {
        const { source } = this.work;
        const holds = holdShown(this.work);
        const storable = await this.view.writable();
        if (!storable || !source) return;
        await updateSource(this.work, source, storable, {
            fetch: this.ports.fetch,
            onStored: () => {
                this.renderSource();
                this.view.keep();
                this.view.renderResult();
            },
            onConflict: (conflict) => this.settle(conflict, source, holds),
        });
    }

    /**
     * Lets the member choose what becomes of an update that met another content or none.
     *
     * @param {Conflict} conflict what the update met
     * @param {RouteSource} source the stored route it was for
     * @param {() => boolean} holds whether the updated route still shows
     */
    async settle(conflict, source, holds) {
        const way = await this.ports.conflicted(conflict, holds);
        if (way === 'save') {
            const beside = await askLast({ what: 'beside' }, async () => {
                const place = await placeBeside(source, this.ports.fetch);
                if (!holds()) throw new ReadFailure(routeText('route.changed'));
                return place;
            });
            if (beside) this.saveBeside(beside);
        }
        if (way === 'reload' && source.kind !== 'shared') {
            if (source.kind === 'mission') window.location.assign(missionPageUrl(source));
            else if (source.id) await this.openStored(source.kind, source.id);
        }
    }

    /**
     * Saves the shown route as a new one beside its source.
     *
     * @param {Beside} beside the list that takes it
     */
    saveBeside(beside) {
        if (beside.kind === 'saved') this.save();
        if (beside.kind === 'unit') this.toUnit();
        if (beside.kind === 'mission') {
            this.ports.toMission(this.view, beside, (route, computed) =>
                this.becomeSource(missionSource(beside.missionId, route, computed), computed),
            );
        }
    }

    /**
     * Opens an own saved route or a unit route.
     *
     * @param {'saved' | 'unit'} kind the kind of route
     * @param {string} id the route
     * @param {() => void} [onOpened] hears that the backend opened it
     */
    async openStored(kind, id, onOpened) {
        await this.open(
            `/api/proxy/trade-routes/${kind}/${addressPart(id)}/open`,
            undefined,
            ({ job, route }) => {
                onOpened?.();
                return {
                    job,
                    source: SOURCE_OF[kind](route, { jobId: job.id, routeIndex: 0 }),
                };
            },
        );
    }

    /**
     * Plans the cargo of an ended flight's stops on today's data. No flight starts (REQ-TRADE-151).
     *
     * @param {string} entryId the entry of the flight
     * @param {() => void} onOpened hears that the job started
     */
    async openFlown(entryId, onOpened) {
        await this.open(
            `/api/proxy/trade-routes/flight-history/${addressPart(entryId)}/replan`,
            undefined,
            (job) => {
                onOpened();
                return { job, source: null };
            },
        );
    }

    /**
     * Takes a change of the form. The request of an opened route does not become the one the member
     * starts their next route with.
     *
     * @param {RouteDraft} draft the changed draft
     */
    takeDraft(draft) {
        this.work.draft = draft;
        if (this.work.source === null) this.ports.keepForm(draft);
        this.view.keep();
        this.renderChanged();
    }

    /** Gives the form the values of a fresh one. */
    reset() {
        const draft = freshDraft();
        this.form.show(draft);
        this.takeDraft(draft);
    }

    /**
     * Searches routes for the request of the form.
     *
     * @returns {Promise<boolean>} whether the search runs
     */
    async search() {
        dropWish();
        if (this.showGap() || !(await this.mayDiscard())) return false;
        return this.find(structuredClone(this.work.draft));
    }

    /**
     * Searches routes. What they answer is no stored route any more.
     *
     * @param {RouteDraft} asked the request
     * @returns {Promise<boolean>} whether the search runs
     */
    async find(asked) {
        return this.view.ask('search', asked, () => {
            this.work.asked = asked;
            this.work.source = null;
            this.renderSource();
        });
    }

    /**
     * Asks once more for the job of the kept working state, which came to nothing. A request for more
     * stops than a search plans today is lowered to them (REQ-TRADE-058).
     */
    async restart() {
        const { source, built, asked, job } = this.work;
        if ((source?.kind === 'saved' || source?.kind === 'unit') && source.id) {
            await this.openStored(source.kind, source.id);
        } else if (built) await this.connect(built);
        else {
            const request = asked ?? draftOf(job?.request);
            const maxStops = Math.min(request.maxStops, this.choices.limits.searchStops);
            await this.find({ ...request, maxStops });
        }
    }

    /**
     * Starts a route the member builds stop by stop (REQ-TRADE-068). With an end terminal the start
     * and the end are the first route.
     *
     * @returns {Promise<boolean>} whether the route is started
     */
    async build() {
        dropWish();
        const { work } = this;
        const { startTerminalId } = work.draft;
        if (!startTerminalId) {
            this.form.askForStart(routeText('missing.start'));
            return false;
        }
        if (this.showGap(['terminals']) || !(await this.mayDiscard(true))) return false;
        const built = structuredClone(work.draft);
        if (built.endTerminalId) {
            return this.connect(built);
        }
        this.startAt(built);
        return true;
    }

    /**
     * Shows the start screen of a build.
     *
     * @param {RouteDraft} built the request with its start terminal
     */
    startAt(built) {
        this.view.leave();
        this.editor.leave();
        startBuilding(this.work, built);
        this.showBuilt();
        this.begin.focus();
    }

    /**
     * Starts a build at the terminal a flight ended at, with its ships and its request. The terminals the
     * flight had to visit and its end are done (REQ-TRADE-071).
     *
     * @param {ApiDto<'RouteRequest'> | undefined} request the request of the flight
     * @param {string} terminalId the terminal
     * @returns {Promise<boolean>} whether the shown route may go
     */
    async buildOn(request, terminalId) {
        if (!(await this.mayDiscard(true))) return false;
        const draft = nextDraft(request, terminalId);
        this.work.draft = draft;
        this.form.show(draft);
        this.startAt(structuredClone(draft));
        return true;
    }

    /**
     * Makes the first route of a build from its start and its end.
     *
     * @param {RouteDraft} built the request with both terminals
     * @returns {Promise<boolean>} whether its job runs
     */
    async connect(built) {
        const { startTerminalId, endTerminalId } = built;
        const stops = [startTerminalId, endTerminalId].map((terminalId) => ({
            terminalId,
            pinned: true,
        }));
        const edit = { request: built, stops };
        return this.view.ask('replan', { edit, mode: 'REPLAN', taken: [] }, () => {
            Object.assign(this.work, { asked: built, built, source: null });
            this.renderSource();
        });
    }

    /** Shows the working state of a route the member builds. */
    showBuilt() {
        this.renderSource();
        this.view.keep();
        this.view.render();
    }

    /**
     * Opens a stored route and shows its request in the form.
     *
     * @param {string} url where the route is opened
     * @param {unknown} payload the body of the request
     * @param {(body: any) => { job: RouteJob, source: RouteSource | null }} read reads the answer
     */
    async open(url, payload, read) {
        try {
            await this.view.open(url, payload, (body) => {
                const { job, source } = read(body);
                this.work.source = source;
                this.work.draft = draftOf(job.request);
                this.work.asked = draftOf(job.request);
                this.form.show(this.work.draft);
                this.renderSource();
                return job;
            });
        } finally {
            this.form.resumeShipReads();
        }
    }

    /** Names the stored route the working state was opened from (REQ-TRADE-108). */
    renderSource() {
        const { source: bar } = this.parts;
        const { source } = this.work;
        bar.hidden = source === null;
        if (source === null) return;
        krtHtml.set(
            bar,
            krtHtml`<span class="chip chip--data">${routeText(`source.${source.kind}`)}</span><strong>${source.name}</strong>${
                source.note ? krtHtml`<span class="text-muted">${source.note}</span>` : ''
            }<a class="btn btn-ghost" href="${pageOf(source)}">${routeText(
                source.kind === 'saved' ? 'source.all' : 'source.page',
            )}</a>`,
        );
    }
}
