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

/** The page of a unit route or of a route opened by its share code (REQ-TRADE-091, REQ-TRADE-108). */

import { bindCodeForm } from '/js/traderoute/route-code.js';
import { busyWhile } from '/js/kernel/krt-busy.js';
import { krtHtml } from '/js/kernel/krt-html.js';
import { NOT_FOUND } from '/js/kernel/krt-share-code.js';
import { dropWish } from '/js/kernel/last-wish.js';
import { openReportDialog } from '/js/traderoute/rating-report.js';
import {
    openSaveDialog,
    openShareDialog,
    openUnitDialog,
    readUnits,
} from '/js/traderoute/route-dialogs.js';
import { fly, goToFlight } from '/js/traderoute/flight-start.js';
import { FLIGHT_SECTION, memberFlight } from '/js/traderoute/member-flight.js';
import { factList, sharedFacts, unitFacts } from '/js/traderoute/route-facts.js';
import { addressPart, PLANNER_PAGE } from '/js/traderoute/route-address.js';
import { isEnded } from '/js/traderoute/route-job.js';
import { hearRoutes } from '/js/traderoute/route-live.js';
import { readRatings, readRouteChoices } from '/js/traderoute/route-reads.js';
import { draftOf } from '/js/traderoute/route-request.js';
import { pageButtons, sharedSource, unitSource } from '/js/traderoute/route-source.js';
import { bindStopIndex } from '/js/traderoute/route-stop-index.js';
import { GROUPS, groupSummary } from '/js/traderoute/route-summary.js';
import { routeText } from '/js/traderoute/route-text.js';
import { RouteView } from '/js/traderoute/route-view.js';
import { storeWork, workOf } from '/js/traderoute/route-work.js';
import { routeFetch } from '/js/traderoute/route-write.js';

/** @import { RouteJob } from '/js/traderoute/route-job.js' */
/** @import { RouteSource } from '/js/traderoute/route-work.js' */

/**
 * What the backend answers when the page opens its route.
 *
 * @typedef {object} Opened
 * @property {RouteJob} job the job that plans the cargo anew
 * @property {RouteSource} source where the route comes from
 * @property {[string, string][]} facts what the page says about the route
 */

/**
 * How the page opens its route.
 *
 * @typedef {object} RouteAccess
 * @property {string} url where the route is opened
 * @property {unknown} payload the body of the request
 * @property {(body: any) => Opened} read reads the answer
 */

/** The address of the stored routes. */
const ROUTES = '/api/proxy/trade-routes';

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
 * Finds out how the page opens its route.
 *
 * @param {DOMStringMap} data the data of the page
 * @returns {RouteAccess} the access to its unit route or to the route behind its code
 */
function accessOf({ unitRoute, code }) {
    const held = (/** @type {RouteJob} */ job) => ({
        jobId: /** @type {string} */ (job.id),
        routeIndex: 0,
    });
    return unitRoute
        ? {
              url: `${ROUTES}/unit/${addressPart(unitRoute)}/open`,
              payload: undefined,
              read: ({ job, route }) => ({
                  job,
                  source: unitSource(route, held(job)),
                  facts: unitFacts(route),
              }),
          }
        : {
              url: `${ROUTES}/shared/open`,
              payload: { code },
              read: ({ job, ...route }) => ({
                  job,
                  source: sharedSource(route, held(job)),
                  facts: sharedFacts(route),
              }),
          };
}

/** Shows that the route is gone or that the code opens nothing. */
function showUnknown() {
    part('route-stored').hidden = true;
    part('route-unknown').hidden = false;
    if (!document.getElementById('route-other-form')) return;
    bindCodeForm('route-other');
    part('route-other-code').focus();
}

/** Opens the route of the page. */
async function start() {
    const { liveSyncTopic, ...data } = part('route-stored').dataset;
    const access = accessOf(data);
    const loading = part('route-loading');
    const lost = part('route-lost');
    loading.hidden = false;
    lost.hidden = true;
    const result = part('route-result');
    /** @type {Awaited<ReturnType<typeof readRouteChoices>>} */
    let choices;
    try {
        choices = await busyWhile(result, readRouteChoices);
    } catch (_ignored) {
        loading.hidden = true;
        lost.hidden = false;
        return;
    }
    loading.hidden = true;
    part('route-content').hidden = false;
    const work = workOf(draftOf(null));
    const toPlanner = (/** @type {string} */ address) => {
        dropWish();
        storeWork(() => window.sessionStorage, work);
        window.location.assign(address);
    };
    const name = () => work.source?.name ?? '';
    /** @type {Record<string, () => void>} */
    const actions = {
        save: async () => {
            const storable = await view.storable({ what: 'save' });
            if (!storable) return;
            openSaveDialog(storable, name(), choices.limits.savedRoutes, () =>
                view.markSaved(storable.route),
            );
        },
        fly: () => fly(view, goToFlight),
        edit: () => toPlanner(PLANNER_PAGE),
        ship: () => toPlanner(`${PLANNER_PAGE}#ships`),
        share: async () => {
            const storable = await view.storable({ what: 'share' });
            if (storable) openShareDialog({ source: storable.route }, name(), storable.content);
        },
        unit: async () => {
            const storable = await view.storable({ what: 'unit' }, readUnits);
            if (storable) openUnitDialog(storable, name(), { targets: storable.more }, () => {});
        },
    };
    let opened = false;
    let asked = window.location.hash.slice(1);
    const view = new RouteView(
        { status: part('route-status'), news: part('route-news'), result },
        choices,
        work,
        {
            fetch: routeFetch,
            keepWork: () => {},
            buttons: pageButtons,
            pageAddress: () => window.location.pathname,
            onAction: (action) => actions[action]?.(),
            follow: bindStopIndex(result),
            ratings: { read: readRatings, report: openReportDialog },
            onDrawn: () => {
                if (!work.job || !isEnded(work.job)) return;
                const wanted = pageButtons(work).find(
                    ({ id, disabled }) => id === asked && !disabled,
                );
                asked = '';
                if (wanted) actions[wanted.id]?.();
            },
            onRefused: ({ code }) => {
                if (opened || code !== NOT_FOUND) return false;
                showUnknown();
                return true;
            },
        },
    );
    hearRoutes(liveSyncTopic, {
        onOwn: (sections) => {
            if (sections.includes('jobs')) view.jobs.signalled();
            if (sections.includes('reports')) view.ratings.refresh();
            if (sections.includes(FLIGHT_SECTION)) void memberFlight.read();
        },
        onResync: () => {
            view.jobs.signalled();
            view.ratings.refresh();
            void memberFlight.read();
        },
        onData: () => view.showNews(),
    });
    await view.open(access.url, access.payload, (body) => {
        const { job, source, facts } = access.read(body);
        opened = true;
        work.source = source;
        work.draft = draftOf(job.request);
        work.asked = draftOf(job.request);
        part('route-title').textContent = source.name;
        krtHtml.set(part('route-facts'), factList(facts));
        krtHtml.set(
            part('route-facts-request'),
            factList(
                GROUPS.map((group) => [
                    routeText(`group.${group}`),
                    groupSummary(group, work.draft, choices),
                ]),
            ),
        );
        return job;
    });
}

part('route-lost-retry').addEventListener('click', start);
start();
