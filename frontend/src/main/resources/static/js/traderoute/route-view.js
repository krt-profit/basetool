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

import { krtHtml } from '/js/kernel/krt-html.js';
import { time } from '/js/traderoute/route-format.js';
import { isEnded, RouteJobs } from '/js/traderoute/route-job.js';
import { routeCard, routeTabs } from '/js/traderoute/route-result.js';
import { jobStatus, openedStatus, refusalStatus } from '/js/traderoute/route-status.js';
import { stopIndex } from '/js/traderoute/route-stop-index.js';
import { routeText } from '/js/traderoute/route-text.js';

/** @import { RouteChoices } from '/js/traderoute/route-choices.js' */
/** @import { JobRefusal, RouteJob } from '/js/traderoute/route-job.js' */
/** @import { RouteButton } from '/js/traderoute/route-result.js' */
/** @import { RouteWork } from '/js/traderoute/route-work.js' */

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
 * What the view works with.
 *
 * @typedef {object} ViewPorts
 * @property {Pick<KrtFetchApi, 'write' | 'getJson'>} fetch the requests
 * @property {(work: RouteWork) => void} keepWork remembers the working state
 * @property {(work: RouteWork) => RouteButton[]} buttons names the actions of the shown route, the
 *     main one first
 * @property {(action: string) => void} onAction hears a pressed action
 * @property {() => void} follow marks the stop at the top of the timeline after a redraw
 * @property {(refusal: JobRefusal) => boolean} [onRefused] hears why a job did not start; true when
 *     it said so itself
 */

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
        /** Asks for the last job once more. */
        this.again = () => {};
        this.ticking = /** @type {number | null} */ (null);
        this.jobs = new RouteJobs({
            fetch: ports.fetch,
            later: (run, delay) => window.setTimeout(run, delay),
            cancel: (handle) => window.clearTimeout(handle),
            onJob: (job) => this.takeJob(job),
            onRefused: (refusal) => this.showRefusal(refusal),
            onLost: () => this.showLost(),
        });
        this.bind();
        this.render();
        if (work.job?.id && !isEnded(work.job)) this.jobs.follow(work.job.id);
    }

    /** Hears the buttons of the status line and the result. */
    bind() {
        const { status, result, news } = this.parts;
        status.addEventListener('click', (event) => {
            const button = /** @type {Element} */ (event.target).closest('button');
            if (button?.hasAttribute('data-route-stop')) this.jobs.stop();
            if (button?.hasAttribute('data-route-retry')) this.again();
        });
        news.addEventListener('click', (event) => {
            if (/** @type {Element} */ (event.target).closest('[data-route-check]')) this.recheck();
        });
        result.addEventListener('click', (event) => {
            const button = /** @type {Element} */ (event.target).closest('button');
            const { routeTab, routeAction } = button?.dataset ?? {};
            if (routeTab !== undefined) this.showTab(Number(routeTab));
            if (routeAction !== undefined) this.ports.onAction(routeAction);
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

    /** @returns {ApiDto<'TradeRoute'>[]} the routes of the shown result */
    routes() {
        return this.work.job?.result?.routes ?? [];
    }

    /** @returns {{ jobId: string, routeIndex: number }} what a stored route is made from */
    shownRoute() {
        return {
            jobId: /** @type {string} */ (this.work.job?.id),
            routeIndex: this.work.shown,
        };
    }

    /** Remembers the working state. */
    keep() {
        this.ports.keepWork(this.work);
    }

    /**
     * Asks for a job.
     *
     * @param {string} kind the kind of job as its address names it
     * @param {unknown} payload the body of the request
     * @returns {Promise<void>} settles once the job runs or was refused
     */
    async ask(kind, payload) {
        this.again = () => this.ask(kind, payload);
        this.showStarting();
        await this.jobs.start(kind, payload);
    }

    /**
     * Opens a stored route: the backend plans its cargo anew.
     *
     * @param {string} url where the route is opened
     * @param {unknown} payload the body of the request
     * @param {(body: any) => RouteJob} read takes the answer and returns its job
     * @returns {Promise<void>} settles once the job runs or was refused
     */
    async open(url, payload, read) {
        this.again = () => this.open(url, payload, read);
        this.showStarting();
        await this.jobs.startAt(url, payload, read);
    }

    /** Plans the cargo of the shown route anew on the current data (REQ-TRADE-008). */
    async recheck() {
        const route = this.routes()[this.work.shown];
        if (!route) return;
        const stops = (route.stops ?? []).slice(0, route.roundTrip ? -1 : undefined);
        await this.ask('replan', {
            edit: {
                base: this.shownRoute(),
                stops: stops.map(({ terminalId, pinned }) => ({ terminalId, pinned })),
                marks: route.marks ?? [],
                removedTerminalIds: route.removedTerminalIds ?? [],
            },
            mode: 'REPLAN',
        });
    }

    /**
     * Takes a state of the job.
     *
     * @param {RouteJob} job the job
     */
    takeJob(job) {
        const { work } = this;
        if (work.job?.id !== job.id) {
            work.saved = [];
            work.shown = 0;
        }
        work.job = job;
        if (work.shown >= this.routes().length) work.shown = 0;
        this.parts.news.hidden = true;
        this.keep();
        this.render();
    }

    /**
     * Shows another route of the result.
     *
     * @param {number} index its position
     */
    showTab(index) {
        this.work.shown = index;
        this.keep();
        this.renderResult();
    }

    /**
     * Notes that a route of the result is saved.
     *
     * @param {number} index its position
     */
    markSaved(index) {
        if (!this.work.saved.includes(index)) this.work.saved.push(index);
        this.keep();
        this.renderResult();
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
        if (!job) return;
        const { tint, markup } =
            source && isEnded(job) && job.result?.deviations
                ? openedStatus(job, source.kind)
                : jobStatus(job, this.choices.limits.shortSearchStops, Date.now());
        this.showStatus(tint, markup);
        if (!isEnded(job)) this.ticking = window.setTimeout(() => this.renderStatus(), TICK);
    }

    /**
     * Shows a status line.
     *
     * @param {'info' | 'success' | 'warning' | 'danger'} tint its tint
     * @param {KrtHtml} markup what it says
     */
    showStatus(tint, markup) {
        const { status } = this.parts;
        status.className = `alert alert-${tint} route-status`;
        status.hidden = false;
        krtHtml.set(status, markup);
    }

    /** Says that a job is asked for. */
    showStarting() {
        this.stopTicking();
        this.showStatus(
            'info',
            krtHtml`<span class="krt-spinner" aria-hidden="true"></span><span>${routeText('status.starting')}</span>`,
        );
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
     * Says why a job did not start.
     *
     * @param {JobRefusal} refusal the refusal
     */
    showRefusal(refusal) {
        if (this.ports.onRefused?.(refusal)) return;
        this.stopTicking();
        this.showStatus('danger', refusalStatus(refusal, this.choices.limits.shortSearchStops));
    }

    /** Says that the followed job is gone. */
    showLost() {
        const { job } = this.work;
        if (job && !isEnded(job)) this.work.job = { ...job, status: 'ABORTED' };
        this.keep();
        this.render();
    }

    /** Says that newer prices are there, once a result shows (REQ-TRADE-008). */
    showNews() {
        const { news } = this.parts;
        const { job } = this.work;
        if (!job || !isEnded(job) || this.routes().length === 0) return;
        news.hidden = false;
        krtHtml.set(
            news,
            krtHtml`<span>${routeText('news', time(job.createdAt))}</span><button type="button" class="btn btn-outline" data-route-check>${routeText(
                'news.check',
            )}</button>`,
        );
    }

    /** Draws the shown route with its tabs, or why there is none. */
    renderResult() {
        const { result } = this.parts;
        const { job, shown } = this.work;
        const routes = this.routes();
        if (!job || routes.length === 0) {
            const text = !job ? 'result.empty' : isEnded(job) ? 'result.none' : 'result.running';
            krtHtml.set(
                result,
                krtHtml`<div class="card route-empty"><p>${routeText(text)}</p></div>`,
            );
            return;
        }
        const route = routes[shown];
        krtHtml.set(
            result,
            krtHtml`${routeTabs(routes, shown)}${stopIndex(route)}${routeCard(
                { route, job, choices: this.choices },
                this.ports.buttons(this.work),
            )}`,
        );
        this.ports.follow();
    }
}
