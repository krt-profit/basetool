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
import { RouteForm } from '/js/traderoute/route-form.js';
import { isEnded } from '/js/traderoute/route-job.js';
import { draftOf, firstGap, freshDraft } from '/js/traderoute/route-request.js';
import { routeText } from '/js/traderoute/route-text.js';
import { RouteView } from '/js/traderoute/route-view.js';

/** @import { RouteChoices } from '/js/traderoute/route-choices.js' */
/** @import { RouteJob } from '/js/traderoute/route-job.js' */
/** @import { RouteDraft } from '/js/traderoute/route-request.js' */
/** @import { RouteButton } from '/js/traderoute/route-result.js' */
/** @import { ViewParts } from '/js/traderoute/route-view.js' */
/** @import { RouteSource, RouteWork } from '/js/traderoute/route-work.js' */

/** The group of the form each gap of a request belongs to. */
const GROUP_OF_GAP = /** @type {const} */ ({
    ships: 'ships',
    minimumProfit: 'objective',
    locationKinds: 'places',
    loadingModes: 'places',
    terminals: 'terminals',
});

/**
 * What the planner works with.
 *
 * @typedef {object} PlannerPorts
 * @property {Pick<KrtFetchApi, 'write' | 'getJson'>} fetch the requests
 * @property {(shipTypeId: string) => Promise<ApiDto<'MeasuringDrivesDto'>>} readDrives reads the
 *     drives that fit a ship type
 * @property {(draft: RouteDraft) => void} keepForm remembers the form's last values
 * @property {(work: RouteWork) => void} keepWork remembers the working state of the tab
 * @property {(view: RouteView) => void} save saves the shown route
 * @property {(view: RouteView) => void} share shares the shown route
 * @property {() => void} follow marks the stop at the top of the timeline after a redraw
 */

/**
 * Names the actions of the planner's result (REQ-TRADE-075, REQ-TRADE-110).
 *
 * @param {RouteWork} work the working state
 * @returns {RouteButton[]} the actions, the main one first
 */
export function plannerButtons({ job, shown, saved, source }) {
    const running = !job || !isEnded(job);
    const opened = source !== null && Boolean(job?.result?.deviations);
    const stored = saved.includes(shown) || (opened && source?.kind === 'saved');
    return [
        {
            id: 'save',
            key: stored ? 'action.saved' : 'action.save',
            kind: 'btn--cta',
            disabled: stored || running,
        },
        { id: 'share', key: 'action.share', kind: 'btn-ghost', disabled: running },
        ...(opened
            ? [
                  {
                      id: 'search',
                      key: 'action.searchAgain',
                      kind: /** @type {const} */ ('btn-ghost'),
                  },
              ]
            : []),
    ];
}

/** Lets a member state a request, search and see the result. */
export class RoutePlanner {
    /**
     * @param {ViewParts & { form: HTMLElement, source: HTMLElement }} parts the parts of the page: the
     *     request box, the bar that names an opened route and the parts of the result
     * @param {RouteChoices} choices the choices
     * @param {RouteWork} work the working state to start with
     * @param {PlannerPorts} ports what the planner works with
     */
    constructor(parts, choices, work, ports) {
        this.parts = parts;
        this.work = work;
        this.ports = ports;
        this.view = new RouteView(parts, choices, work, {
            fetch: ports.fetch,
            keepWork: ports.keepWork,
            buttons: plannerButtons,
            onAction: (action) => this.act(action),
            follow: ports.follow,
        });
        this.form = new RouteForm(parts.form, choices, work.draft, {
            readDrives: ports.readDrives,
            onChange: (draft) => this.takeDraft(draft),
        });
        this.renderSource();
    }

    /**
     * Does what a button of the result asks for.
     *
     * @param {string} action the action
     */
    act(action) {
        if (action === 'save') this.ports.save(this.view);
        if (action === 'share') this.ports.share(this.view);
        if (action === 'search') this.search();
    }

    /**
     * Takes a change of the form.
     *
     * @param {RouteDraft} draft the changed draft
     */
    takeDraft(draft) {
        this.work.draft = draft;
        this.ports.keepForm(draft);
        this.view.keep();
    }

    /** Gives the form the values of a fresh one. */
    reset() {
        const draft = freshDraft();
        this.form.show(draft);
        this.takeDraft(draft);
    }

    /** Searches routes for the request of the form. */
    async search() {
        const gap = firstGap(this.work.draft);
        if (gap) {
            this.form.openGroup(GROUP_OF_GAP[gap]);
            this.view.showProblem(routeText(`missing.${gap}`));
            return;
        }
        await this.view.ask('search', this.work.draft);
    }

    /**
     * Opens a stored route and shows its request in the form.
     *
     * @param {string} url where the route is opened
     * @param {unknown} payload the body of the request
     * @param {(body: any) => { job: RouteJob, source: RouteSource }} read reads the answer
     */
    async open(url, payload, read) {
        await this.view.open(url, payload, (body) => {
            const { job, source } = read(body);
            this.work.source = source;
            this.work.draft = draftOf(job.request);
            this.form.show(this.work.draft);
            this.renderSource();
            return job;
        });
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
            }${
                source.kind === 'saved'
                    ? krtHtml`<a class="btn btn-ghost" href="/trade-routes/routes">${routeText('source.all')}</a>`
                    : krtHtml`<a class="btn btn-ghost" href="/trade-routes/code/${source.code}">${routeText('source.page')}</a>`
            }`,
        );
    }
}
