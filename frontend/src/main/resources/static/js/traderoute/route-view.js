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
 * The result half of a route page: it follows a job, reports its state and shows its routes
 * (REQ-TRADE-074 to REQ-TRADE-078).
 */

import { applyWidths } from '/js/kernel/inline-style-apply.js';
import { krtHtml } from '/js/kernel/krt-html.js';
import { patchHtml } from '/js/kernel/krt-patch.js';
import { revealTab } from '/js/kernel/krt-tab-strips.js';
import { askLast, dropWish, ReadFailure, tellFailure } from '/js/kernel/last-wish.js';
import { showFrontendErrorToast } from '/js/kernel/toast.js';
import { heldDraw } from '/js/traderoute/held-draw.js';
import { mapUrl } from '/js/traderoute/map-route-address.js';
import { openOnMap } from '/js/traderoute/map-route-tab.js';
import { contentOf } from '/js/traderoute/route-content.js';
import { keepFocus } from '/js/traderoute/route-focus.js';
import { time } from '/js/traderoute/route-format.js';
import { askedFor, isEnded, isHeld, jobsUrl, RouteJobs } from '/js/traderoute/route-job.js';
import { RouteMaps } from '/js/traderoute/route-maps.js';
import { showPlaceSymbols } from '/js/traderoute/route-place-symbols.js';
import { RouteRatings } from '/js/traderoute/route-ratings.js';
import { marginOf } from '/js/traderoute/route-request.js';
import { routeCard, routeTabs, tabName } from '/js/traderoute/route-result.js';
import {
    jobStatus,
    openedStatus,
    refusalStatus,
    refusalText,
    switchedOffStatus,
    workingStatus,
} from '/js/traderoute/route-status.js';
import { stopIndex } from '/js/traderoute/route-stop-index.js';
import { routeText } from '/js/traderoute/route-text.js';
import { computedRoute, isShown, keyOf, stateOf } from '/js/traderoute/route-work.js';

/** @import { Wish } from '/js/kernel/last-wish.js' */
/** @import { StorableRoute } from '/js/traderoute/route-content.js' */
/** @import { RouteChoices } from '/js/traderoute/route-choices.js' */
/** @import { JobRefusal, RouteJob } from '/js/traderoute/route-job.js' */
/** @import { RouteRatingPorts } from '/js/traderoute/route-ratings.js' */
/** @import { RouteButton } from '/js/traderoute/route-result.js' */
/** @import { RouteEditor } from '/js/traderoute/route-editor.js' */
/** @import { PlannedShip } from '/js/traderoute/route-timeline.js' */
/** @import { ComputedRoute, RouteSource, RouteWork, ShownState } from '/js/traderoute/route-work.js' */
/** @import { RouteFetch } from '/js/traderoute/route-write.js' */

/** How often the status line counts on, in milliseconds. */
const TICK = 1_000;

/**
 * The parts of the page the result uses.
 *
 * @typedef {object} ViewParts
 * @property {HTMLElement} status the status line
 * @property {HTMLElement} news the line about newer prices
 * @property {HTMLElement} result the result
 */

/**
 * What showed when a press came.
 *
 * @typedef {object} Pressed
 * @property {StorableRoute} shown the route with what it holds
 * @property {string | undefined} jobId the job of the result
 * @property {number} tab the position of the route in the result
 * @property {string} stops the terminals of the route in flying order
 * @property {PromiseWithResolvers<boolean>} ended the end of the job that was asked for last
 */

/**
 * What a dialog calls a route.
 *
 * @typedef {object} NamedRoute
 * @property {string} title its stop sequence
 * @property {RouteSource | null} source the stored route it came from
 */

/**
 * Planning the cargo of a route anew whose job expired.
 *
 * @typedef {object} Renewal
 * @property {string} key the name of that route
 * @property {Promise<boolean>} found whether a newly planned one shows
 */

/**
 * What the view works with.
 *
 * @typedef {object} ViewPorts
 * @property {RouteFetch} fetch the requests
 * @property {(work: RouteWork) => void} keepWork remembers the working state
 * @property {(work: RouteWork) => RouteButton[]} buttons names the actions of the shown route, the
 *     main one first
 * @property {(action: string) => void} onAction hears a pressed action
 * @property {() => void} follow marks the stop at the top of the timeline after a redraw
 * @property {RouteRatingPorts} ratings reads and takes the member's reports
 * @property {RouteEditor} [editor] edits the routes, left out where nobody does
 * @property {() => Promise<unknown>} [restart] asks for the job of a kept working state once more
 * @property {() => PlannedShip[]} [fleet] names the ships of the shown route, left out where the
 *     choices name them
 * @property {() => void} [onDrawn] hears that the result was drawn
 * @property {() => string} [pageAddress] names the page the starmap leads back to, left out where the map
 *     shows the stored route
 * @property {(refusal: JobRefusal) => boolean} [onRefused] hears why a job did not start; true when
 *     it said so itself
 */

/** The action that shows the routes on the starmap. */
const MAP_ACTION = 'map';

/** Follows the job of a working state and draws what it finds. */
export class RouteView {
    /**
     * @param {ViewParts} parts the parts of the page
     * @param {RouteChoices} choices the choices
     * @param {RouteWork} work the working state
     * @param {ViewPorts} ports what the view works with
     */
    constructor(parts, choices, work, ports) {
        this.parts = parts;
        this.choices = choices;
        this.work = work;
        this.ports = ports;
        /** Asks once more for the job whose routes show. */
        this.repeat = /** @type {() => unknown} */ (() => ports.restart?.());
        /** Asks once more for the job that was asked for last. */
        this.latest = this.repeat;
        /** Does once more what the status line is about. */
        this.again = this.repeat;
        /** Settles once the job that was asked for last ended: whether it found a route. */
        this.ended = /** @type {PromiseWithResolvers<boolean>} */ (Promise.withResolvers());
        this.renewal = /** @type {Renewal | null} */ (null);
        /** The request for a job that takes the place of the routes, while it has no answer. */
        this.asking = /** @type {symbol | null} */ (null);
        /**
         * Draws the result, after a press on it ended: a control that is replaced under the pointer
         * hears no click (REQ-FE-038).
         */
        this.renderResult = heldDraw(parts.result, () => this.drawResult());
        this.ticking = /** @type {number | null} */ (null);
        /** The tab that was brought into view last, so that a redraw leaves the strip where it is. */
        this.revealed = /** @type {string | null} */ (null);
        this.ratings = new RouteRatings(parts.result, choices, ports.ratings, () =>
            this.renderResult(),
        );
        this.maps = ports.pageAddress
            ? new RouteMaps(parts.result, {
                  href: (system) => mapUrl(null, system),
                  open: (system) => this.openMap(system),
              })
            : null;
        this.jobs = new RouteJobs({
            fetch: ports.fetch,
            later: (run, delay) => window.setTimeout(run, delay),
            cancel: (handle) => window.clearTimeout(handle),
            onJob: (job) => this.takeJob(job),
            onRefused: (refusal) => this.showRefusal(refusal, this.latest),
            onLost: () => this.showLost(),
            onSwitched: () => this.renderStatus(),
        });
        this.bind();
        this.render();
        if (work.job?.id && !isEnded(work.job)) this.jobs.follow(work.job.id);
        else this.hintAtNewerData();
    }

    /** Hears the buttons of the status line and the result. */
    bind() {
        const { status, result, news } = this.parts;
        status.addEventListener('click', (event) => {
            const button = /** @type {Element} */ (event.target).closest('button');
            if (button?.hasAttribute('data-route-stop') && !this.ports.editor?.stop())
                this.jobs.stop();
            if (button?.hasAttribute('data-route-retry')) this.again();
        });
        news.addEventListener('click', (event) => {
            if (/** @type {Element} */ (event.target).closest('[data-route-check]')) this.recheck();
        });
        result.addEventListener('click', (event) => {
            const button = /** @type {Element} */ (event.target).closest('button');
            const { routeTab, routeAction, routeEdit } = button?.dataset ?? {};
            if (routeTab !== undefined) this.showTab(Number(routeTab));
            if (routeAction === MAP_ACTION) this.openMap(null);
            else if (routeAction !== undefined) this.ports.onAction(routeAction);
            if (routeEdit !== undefined) this.ports.editor?.act(routeEdit, button?.dataset);
        });
        result.addEventListener('keydown', (event) => this.moveTab(event));
    }

    /**
     * Moves between the tabs with the arrow keys.
     *
     * @param {KeyboardEvent} event the key press
     */
    moveTab(event) {
        const step = { ArrowRight: 1, ArrowLeft: -1 }[event.key];
        const tab = /** @type {Element} */ (event.target).closest('[data-route-tab]');
        const count = this.routes().length;
        if (!step || !tab || count === 0) return;
        event.preventDefault();
        this.showTab((this.work.shown + step + count) % count);
        const shown = /** @type {HTMLElement | null} */ (
            this.parts.result.querySelector('[data-route-tab][aria-selected="true"]')
        );
        shown?.focus();
    }

    /** @returns {ApiDto<'TradeRoute'>[]} the route of each tab, an edited one as edited */
    routes() {
        const { work } = this;
        const shownAt = (/** @type {number} */ tab) => {
            const state = stateOf(work, tab);
            return state?.job.result?.routes?.[state.index];
        };
        const computed = work.job?.result?.routes;
        if (computed) return computed.map((route, tab) => shownAt(tab) ?? route);
        const built = work.built && shownAt(0);
        return built ? [built] : [];
    }

    /** @returns {RouteButton[]} the actions of the shown route, the main one first */
    buttons() {
        const { job } = stateOf(this.work) ?? {};
        return [
            ...this.ports.buttons(this.work),
            ...(this.ports.pageAddress
                ? [
                      {
                          id: MAP_ACTION,
                          key: 'map.open',
                          kind: /** @type {const} */ ('btn-ghost'),
                          disabled: !job || !isEnded(job),
                      },
                  ]
                : []),
        ];
    }

    /**
     * Shows the routes on the starmap as they are here, edits included (REQ-TRADE-188).
     *
     * @param {string | null} system the star system to open, or null for where the route opens by itself
     */
    openMap(system) {
        const { work } = this;
        const routes = this.routes();
        const shown = openOnMap(
            {
                routes,
                names: routes.map((_route, index) => tabName(index, work.built !== null)),
                shown: work.shown,
                name: work.source?.name ?? null,
                page: this.ports.pageAddress?.() ?? '',
            },
            system,
        );
        if (!shown) showFrontendErrorToast(routeText('map.unkept'));
    }

    /** @returns {string} the stop sequence of the shown route */
    title() {
        return this.routes()[this.work.shown]?.title ?? '';
    }

    /** @returns {ComputedRoute} what a stored route is made from */
    shownRoute() {
        return computedRoute(/** @type {ShownState} */ (stateOf(this.work)));
    }

    /** Remembers the working state. */
    keep() {
        this.ports.keepWork(this.work);
    }

    /**
     * Asks for a job. Asking once more does the whole of it, `onStarted` included.
     *
     * @param {string} kind the kind of job as its address names it
     * @param {unknown} payload the body of the request
     * @param {() => void} [onStarted] hears that it runs, on an emptied working state and before its
     *     result shows
     * @returns {Promise<boolean>} whether it runs
     */
    async ask(kind, payload, onStarted) {
        this.latest = () => this.ask(kind, payload, onStarted);
        this.showStarting();
        this.expectEnd();
        return this.start(jobsUrl(kind), payload, (job) => {
            onStarted?.();
            return job;
        });
    }

    /**
     * Starts a job that takes the place of the routes, which nobody can edit meanwhile.
     *
     * @param {string} url the address
     * @param {unknown} payload the body of the request
     * @param {(body: any) => RouteJob} read takes the answer and returns its job
     * @returns {Promise<boolean>} whether it runs
     */
    async start(url, payload, read) {
        const asking = Symbol(url);
        const { latest } = this;
        this.asking = asking;
        this.renderResult();
        const isRunning = await this.jobs.startAt(url, payload, (body) => {
            this.repeat = latest;
            this.startOver();
            return read(body);
        });
        if (this.asking === asking) {
            this.asking = null;
            this.renderResult();
        }
        return isRunning;
    }

    /** Gives up the edits of the routes another job takes the place of. */
    startOver() {
        const { work } = this;
        const isDropped = this.ports.editor?.leave() === true;
        if (isDropped && !this.renewal) showFrontendErrorToast(routeText('route.changed'));
        work.edits = {};
        work.built = null;
        work.shown = 0;
    }

    /** Follows no job any more. */
    leave() {
        this.asking = null;
        this.jobs.leave();
    }

    /**
     * Opens a stored route: the backend plans its cargo anew.
     *
     * @param {string} url where the route is opened
     * @param {unknown} payload the body of the request
     * @param {(body: any) => RouteJob} read takes the answer and returns its job
     * @returns {Promise<boolean>} settles once the job ended or was refused: whether it found a
     *     route
     */
    async open(url, payload, read) {
        this.latest = () => this.open(url, payload, read);
        this.showStarting();
        const { promise } = this.expectEnd();
        await this.start(url, payload, read);
        return promise;
    }

    /**
     * Waits for the end of the job that is asked for now. Whoever waits for an earlier one hears that
     * it found nothing.
     *
     * @returns {PromiseWithResolvers<boolean>} the end
     */
    expectEnd() {
        this.ended.resolve(false);
        this.ended = Promise.withResolvers();
        return this.ended;
    }

    /** Plans the cargo of the shown route anew on the current data (REQ-TRADE-008). */
    recheck() {
        if (this.routes().length === 0) return;
        dropWish();
        if (this.ports.editor) this.ports.editor.ask({ what: 'checked' });
        else this.repeat();
    }

    /** @returns {StorableRoute} the shown route with what it holds */
    shownContent() {
        const { job, index } = /** @type {ShownState} */ (stateOf(this.work));
        return { route: this.shownRoute(), content: contentOf(job, index) };
    }

    /** @returns {string} the terminals of the shown route in flying order */
    shownStops() {
        const { stops = [] } = this.routes()[this.work.shown] ?? {};
        return stops.map(({ terminalId }) => terminalId).join();
    }

    /** @returns {Pressed} what shows for a press that comes now */
    pressed() {
        const { job, shown: tab } = this.work;
        return {
            shown: this.shownContent(),
            jobId: job?.id,
            tab,
            stops: this.shownStops(),
            ended: this.ended,
        };
    }

    /**
     * Whether another route took the place of a pressed one. A page without an editor only plans the
     * same route anew.
     *
     * @param {Pressed} pressed what showed
     * @returns {boolean} true for another result, for another route of the same one and for other stops
     */
    isReplaced({ jobId, tab, stops }) {
        const { job, shown } = this.work;
        const isSame = job?.id === jobId && shown === tab && this.shownStops() === stops;
        return Boolean(this.ports.editor) && !isSame;
    }

    /**
     * Makes sure that the shown route can be stored or shared by the dialog a press opens. The cargo
     * of one whose job expired is planned anew first, which shows its deviations (REQ-TRADE-050).
     *
     * @template [T=undefined]
     * @param {Wish} wish what the press opens, which belongs to the shown route unless it says
     *     otherwise
     * @param {() => Promise<T>} [readMore] reads what the dialog needs besides the route
     * @returns {Promise<(StorableRoute & NamedRoute & { renewed: boolean, more: T }) | null>} the route,
     *     whether it was planned anew and what the dialog needs, or null when that failed, which the
     *     member was told, or when the page took another press meanwhile
     */
    async storable(wish, readMore) {
        const pressed = this.pressed();
        const { shown } = pressed;
        /** @type {NamedRoute} */
        const named = { title: this.title(), source: this.work.source };
        const ofRoute = { of: keyOf(shown.route), ...wish };
        const read = await askLast(ofRoute, () =>
            Promise.all([isHeld(this.ports.fetch, shown.route.jobId), readMore?.()]),
        );
        if (!read) return null;
        const more = /** @type {T} */ (read[1]);
        if (read[0]) return { ...shown, ...named, renewed: false, more };
        const isFresh = await askLast(ofRoute, () => this.renewed(pressed));
        return isFresh ? { ...this.shownContent(), ...named, renewed: true, more } : null;
    }

    /**
     * Makes sure that the shown route can replace a stored one. One that had to be planned anew only
     * shows, so that the member sees its deviations before it replaces anything.
     *
     * @param {() => boolean} [isWanted] whether the page still shows where the route came from
     * @returns {Promise<StorableRoute | null>} the route, or null when nothing is to be written
     */
    async writable(isWanted = () => true) {
        const pressed = this.pressed();
        const { shown } = pressed;
        const held = await isHeld(this.ports.fetch, shown.route.jobId);
        if (!isWanted()) return null;
        if (held) return shown;
        if (this.isRenewable(shown.route)) await this.renewed(pressed).catch(tellFailure);
        else tellFailure(new ReadFailure(routeText('route.changed')));
        return null;
    }

    /**
     * Whether a route shows or is being planned anew.
     *
     * @param {ComputedRoute} route the route
     * @returns {boolean} false once another plan took its place
     */
    isRenewable(route) {
        return this.renewal?.key === keyOf(route) || isShown(this.work, route);
    }

    /**
     * Plans the cargo of a pressed route anew whose job expired. Every press on the route shares its
     * renewal, and one that a newer plan took the place of meanwhile needs none.
     *
     * @param {Pressed} pressed what showed
     * @returns {Promise<boolean>} whether the route shows as it was planned since the press
     * @throws {ReadFailure} when another route shows or is asked for, or while another one is edited
     */
    async renewed(pressed) {
        const { route } = pressed.shown;
        const key = keyOf(route);
        let isFound = true;
        if (this.renewal?.key !== key && isShown(this.work, route)) {
            if (this.ended !== pressed.ended) throw new ReadFailure(routeText('route.changed'));
            this.renew(key);
        }
        if (this.renewal?.key === key) isFound = await this.renewal.found;
        if (this.isReplaced(pressed)) throw new ReadFailure(routeText('route.changed'));
        return isFound && this.routes().length > 0;
    }

    /**
     * Starts the renewal of the shown route.
     *
     * @param {string} key the name of the route
     */
    renew(key) {
        const { editor } = this.ports;
        const plan = async () => {
            try {
                return (await (editor ? editor.renew() : this.repeat())) === true;
            } finally {
                if (this.renewal === renewal) this.renewal = null;
            }
        };
        /** @type {Renewal} */
        const renewal = { key, found: plan() };
        this.renewal = renewal;
    }

    /**
     * Takes a state of the job.
     *
     * @param {RouteJob} job the job
     */
    takeJob(job) {
        const { work } = this;
        if (work.job?.id !== job.id) work.saved = [];
        work.job = job;
        if (work.shown >= this.routes().length) work.shown = 0;
        this.parts.news.hidden = true;
        this.keep();
        this.render();
        if (isEnded(job)) this.ended.resolve(this.routes().length > 0);
    }

    /** Follows no job any more, shows none and asks for the last one no more. */
    forget() {
        const { work } = this;
        const nothing = async () => false;
        this.leave();
        this.repeat = nothing;
        this.latest = nothing;
        this.again = nothing;
        this.startOver();
        work.saved = [];
        work.job = null;
        work.search = null;
        this.keep();
        this.render();
        this.ended.resolve(false);
    }

    /**
     * Shows another route of the result, for which a waiting press was not meant.
     *
     * @param {number} index its position
     */
    showTab(index) {
        dropWish();
        this.work.shown = index;
        this.keep();
        this.render();
    }

    /**
     * Notes that a route is stored.
     *
     * @param {ComputedRoute} route the route
     */
    markSaved(route) {
        this.work.saved.push(keyOf(route));
        this.keep();
        this.renderResult();
    }

    /** Draws another state of the shown route. */
    showStep() {
        this.parts.news.hidden = true;
        this.keep();
        this.render();
    }

    /** Draws the status line and the result. */
    render() {
        this.renderStatus();
        this.renderResult();
    }

    /** Draws the status line and lets it count while the job runs. */
    renderStatus() {
        this.stopTicking();
        const { job, source } = this.work;
        const edited = !job || isEnded(job) ? this.ports.editor?.status() : null;
        if (edited) {
            this.showStatus(edited.tint, edited.markup);
            if (edited.running) this.tick();
            return;
        }
        if (!job) {
            this.parts.status.hidden = true;
            return;
        }
        if (this.jobs.isOff) {
            const { tint, markup } = switchedOffStatus();
            this.showStatus(tint, markup);
            return;
        }
        const { tint, markup } =
            source && isEnded(job) && job.result?.deviations
                ? openedStatus(job, source.kind)
                : jobStatus(job, this.choices.limits.shortSearchStops, Date.now());
        this.showStatus(tint, markup);
        if (!isEnded(job)) this.tick();
    }

    /** Draws the status line again a little later. */
    tick() {
        this.ticking = window.setTimeout(() => this.renderStatus(), TICK);
    }

    /**
     * Shows a status line.
     *
     * @param {'info' | 'success' | 'warning' | 'danger'} tint its tint
     * @param {KrtHtml} markup what it says
     * @param {() => unknown} [again] does once more what it is about, the shown job when left out
     */
    showStatus(tint, markup, again = this.repeat) {
        const { status } = this.parts;
        this.again = again;
        status.className = `alert alert-${tint} route-status`;
        status.hidden = false;
        patchHtml(status, markup);
        applyWidths(status);
    }

    /** Says that a job is asked for. */
    showStarting() {
        this.stopTicking();
        const { tint, markup } = workingStatus('status.starting');
        this.showStatus(tint, markup);
    }

    /** Ends the counting of the status line. */
    stopTicking() {
        if (this.ticking !== null) window.clearTimeout(this.ticking);
        this.ticking = null;
    }

    /**
     * Says why nothing was asked for.
     *
     * @param {string} text the reason
     */
    showProblem(text) {
        this.stopTicking();
        this.showStatus('danger', krtHtml`<span role="alert">${text}</span>`);
    }

    /**
     * Says why a job did not start. The status line stays with a job that still runs.
     *
     * @param {JobRefusal} refusal the refusal
     * @param {() => unknown} again asks once more
     */
    showRefusal(refusal, again) {
        this.ended.resolve(false);
        if (this.ports.onRefused?.(refusal)) return;
        const { shortSearchStops } = this.choices.limits;
        const { job } = this.work;
        if (job && !isEnded(job)) {
            showFrontendErrorToast(refusalText(refusal, shortSearchStops));
            this.renderStatus();
            return;
        }
        this.stopTicking();
        this.showStatus('danger', refusalStatus(refusal, shortSearchStops), again);
    }

    /** Says that the followed job is gone. */
    showLost() {
        const { job } = this.work;
        if (job && !isEnded(job)) this.work.job = { ...job, status: 'ABORTED' };
        this.keep();
        this.render();
        this.ended.resolve(false);
    }

    /** Says that newer prices are there when a kept result comes from other data. */
    hintAtNewerData() {
        const { job } = stateOf(this.work) ?? {};
        const version = job?.result?.dataVersion;
        if (version && version !== this.choices.dataVersion) this.showNews();
    }

    /** Says that newer prices are there, once a result shows (REQ-TRADE-008). */
    showNews() {
        const { news } = this.parts;
        const { job } = stateOf(this.work) ?? {};
        if (!job || !isEnded(job) || this.routes().length === 0) return;
        const { dataAt } = job.result ?? {};
        news.hidden = false;
        krtHtml.set(
            news,
            krtHtml`<span>${dataAt ? routeText('news', time(dataAt)) : routeText('news.undated')}</span><button type="button" class="btn btn-outline" data-route-check>${routeText(
                'news.check',
            )}</button>`,
        );
        this.lockNews();
    }

    /** Locks the button about newer prices like the controls that edit the route. */
    lockNews() {
        const button = this.parts.news.querySelector('button');
        if (!button) return;
        const isLocked = this.ports.editor?.isLocked() === true;
        button.disabled = isLocked;
        if (isLocked) button.setAttribute('title', routeText('edit.locked'));
        else button.removeAttribute('title');
    }

    /** Brings the shown tab into view once it is another one or its strip is new. */
    revealShown() {
        const { shown } = this.work;
        const tab = /** @type {HTMLElement | null} */ (
            this.parts.result.querySelector(`[data-route-tab="${shown}"]`)
        );
        const at = tab && `${stateOf(this.work)?.job?.id}:${shown}`;
        if (at === this.revealed) return;
        this.revealed = at;
        if (tab) revealTab(tab);
    }

    /** Brings the shown tab into view after the result was put into the page, which resets its strip. */
    attached() {
        this.revealed = null;
        this.revealShown();
    }

    /** Draws the shown route with its tabs, or why there is none. */
    drawResult() {
        this.lockNews();
        const { result } = this.parts;
        const { shown } = this.work;
        const { job } = stateOf(this.work) ?? {};
        const routes = this.routes();
        result.hidden = this.work.built !== null && routes.length === 0;
        const isAwaited = Boolean(job && !isEnded(job)) && routes.length === 0;
        result.setAttribute('aria-busy', String(this.asking !== null || isAwaited));
        if (!job || routes.length === 0) {
            const text = !job ? 'result.empty' : isEnded(job) ? 'result.none' : 'result.running';
            patchHtml(
                result,
                krtHtml`<div class="card route-empty"><p>${routeText(text)}</p>${
                    text === 'result.none' && marginOf(job?.request) > 0
                        ? krtHtml`<p>${routeText('result.margin', marginOf(job?.request))}</p>`
                        : ''
                }</div>`,
            );
            this.revealShown();
            this.ports.onDrawn?.();
            return;
        }
        this.ratings.follow(routes[shown].stops ?? [], { asked: askedFor(job) });
        const route = this.ratings.complete(routes[shown], job.request?.offers ?? {});
        const { editor } = this.ports;
        const tabs = routeTabs(routes, shown, editor?.edited(), this.work.built !== null);
        keepFocus(
            result,
            () =>
                patchHtml(
                    result,
                    krtHtml`${tabs}${stopIndex(route)}${routeCard(
                        {
                            route,
                            job,
                            choices: this.choices,
                            ratings: this.ratings,
                            editing: editor?.controls(),
                            fleet: this.ports.fleet?.(),
                            mapped: this.maps !== null,
                        },
                        this.buttons(),
                        tabs && shown,
                    )}`,
                ),
            '#route-card',
        );
        this.revealShown();
        this.maps?.show(route);
        showPlaceSymbols(result);
        this.ports.follow();
        this.ports.onDrawn?.();
    }
}
