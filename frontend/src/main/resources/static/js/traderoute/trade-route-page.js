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

/** The page of a route opened by its share code (REQ-TRADE-091, REQ-TRADE-108). */

import { krtFetch } from '/js/kernel/krt-fetch.js';
import { krtHtml } from '/js/kernel/krt-html.js';
import { groupedCode } from '/js/kernel/krt-share-code.js';
import { bindCodeForm, openSaveDialog } from '/js/traderoute/route-dialogs.js';
import { isEnded } from '/js/traderoute/route-job.js';
import { hearRoutes } from '/js/traderoute/route-live.js';
import { openReportDialog } from '/js/traderoute/rating-report.js';
import { countSavedRoutes, readRatings, readRouteChoices } from '/js/traderoute/route-reads.js';
import { draftOf } from '/js/traderoute/route-request.js';
import { sharedSource } from '/js/traderoute/route-source.js';
import { bindStopIndex } from '/js/traderoute/route-stop-index.js';
import { GROUPS, groupSummary } from '/js/traderoute/route-summary.js';
import { routeText } from '/js/traderoute/route-text.js';
import { RouteView } from '/js/traderoute/route-view.js';
import { isStored, storeWork, workOf } from '/js/traderoute/route-work.js';

/** @import { RouteButton } from '/js/traderoute/route-result.js' */
/** @import { RouteWork } from '/js/traderoute/route-work.js' */

/** The page of the planner. */
const PLANNER = '/trade-routes';

/** The status of a code that opens nothing. */
const NOT_FOUND = 404;

/**
 * Finds a part of the page.
 *
 * @param {string} id its id
 * @returns {HTMLElement} the part, which the page's template provides
 */
function part(id) {
    return /** @type {HTMLElement} */ (document.getElementById(id));
}

/**
 * Names the actions of a shared route (REQ-TRADE-110).
 *
 * @param {RouteWork} work the working state
 * @returns {RouteButton[]} the actions, the main one first
 */
export function sharedButtons(work) {
    const { job } = work;
    const stored = isStored(work);
    const running = !job || !isEnded(job);
    return [
        {
            id: 'save',
            key: stored ? 'action.saved' : 'action.saveOwn',
            kind: 'btn--cta',
            disabled: stored || running,
        },
        { id: 'edit', key: 'action.edit', kind: 'btn-ghost', disabled: running },
        { id: 'ship', key: 'action.ownShip', kind: 'btn-ghost', disabled: running },
    ];
}

/** Shows that the code opens nothing. */
function showUnknown() {
    part('route-shared').hidden = true;
    part('route-unknown').hidden = false;
    bindCodeForm('route-other');
    part('route-other-code').focus();
}

/** Opens the route behind the page's code. */
async function start() {
    const page = part('route-shared');
    const { code = '', liveSyncTopic } = page.dataset;
    const loading = part('route-loading');
    const lost = part('route-lost');
    loading.hidden = false;
    lost.hidden = true;
    /** @type {Awaited<ReturnType<typeof readRouteChoices>>} */
    let choices;
    try {
        choices = await readRouteChoices();
    } catch (_ignored) {
        loading.hidden = true;
        lost.hidden = false;
        return;
    }
    loading.hidden = true;
    part('route-content').hidden = false;
    const work = workOf(draftOf(null));
    const result = part('route-result');
    const toPlanner = (/** @type {string} */ address) => {
        storeWork(() => window.sessionStorage, work);
        window.location.assign(address);
    };
    const save = async () => {
        const route = view.shownRoute();
        openSaveDialog(
            route,
            work.source?.name ?? '',
            { saved: await countSavedRoutes(), limit: choices.limits.savedRoutes },
            () => view.markSaved(route),
        );
    };
    const view = new RouteView(
        { status: part('route-status'), news: part('route-news'), result },
        choices,
        work,
        {
            fetch: krtFetch,
            keepWork: () => {},
            buttons: sharedButtons,
            onAction: (action) => {
                if (action === 'save') save();
                if (action === 'edit') toPlanner(PLANNER);
                if (action === 'ship') toPlanner(`${PLANNER}#ships`);
            },
            follow: bindStopIndex(result),
            ratings: { read: readRatings, report: openReportDialog },
            onRefused: ({ status }) => {
                if (status !== NOT_FOUND) return false;
                showUnknown();
                return true;
            },
        },
    );
    hearRoutes(liveSyncTopic, {
        onOwn: (sections) => {
            if (sections.includes('jobs')) view.jobs.signalled();
            if (sections.includes('reports')) view.ratings.refresh();
        },
        onResync: () => view.jobs.signalled(),
        onData: () => view.showNews(),
    });
    await view.open('/api/proxy/trade-routes/shared/open', { code }, (body) => {
        work.source = sharedSource(body);
        work.draft = draftOf(body.job.request);
        work.asked = draftOf(body.job.request);
        part('route-title').textContent = body.name;
        part('route-facts-code').textContent = groupedCode(body.code);
        krtHtml.set(
            part('route-facts-request'),
            krtHtml`${GROUPS.map(
                (group) =>
                    krtHtml`<dt>${routeText(`group.${group}`)}</dt><dd>${groupSummary(group, work.draft, choices)}</dd>`,
            )}`,
        );
        return body.job;
    });
}

part('route-lost-retry').addEventListener('click', start);
start();
