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

/** Shows the routes a job computes for a mission (REQ-TRADE-101, REQ-TRADE-112). */

import { openReportDialog } from '/js/traderoute/rating-report.js';
import { readRatings } from '/js/traderoute/route-reads.js';
import { draftOf } from '/js/traderoute/route-request.js';
import { bindStopIndex } from '/js/traderoute/route-stop-index.js';
import { RouteView } from '/js/traderoute/route-view.js';
import { workOf } from '/js/traderoute/route-work.js';
import { routeFetch } from '/js/traderoute/route-write.js';

/** @import { RouteChoices } from '/js/traderoute/route-choices.js' */
/** @import { JobRefusal } from '/js/traderoute/route-job.js' */
/** @import { RouteButton } from '/js/traderoute/route-result.js' */
/** @import { PlannedShip } from '/js/traderoute/route-timeline.js' */
/** @import { FleetSearch, RouteSource, RouteWork } from '/js/traderoute/route-work.js' */

/**
 * What the shown routes offer.
 *
 * @typedef {object} MissionViewPorts
 * @property {(work: RouteWork) => RouteButton[]} buttons names the actions of the shown route
 * @property {(action: string) => void} onAction hears a pressed action
 * @property {() => PlannedShip[]} fleet names the ships of the routes
 * @property {() => string} [pageAddress] names the page the starmap leads back to, left out where the map
 *     shows the stored route
 * @property {() => void} [onDrawn] hears that the routes were drawn
 * @property {(refusal: JobRefusal) => boolean} [onRefused] hears why a job did not start; true when
 *     the page says so itself
 */

/**
 * Builds a view that edits nothing.
 *
 * @param {HTMLElement} status the status line
 * @param {HTMLElement} result the element the routes are drawn in
 * @param {RouteChoices} choices the choices
 * @param {MissionViewPorts} ports what the routes offer
 * @returns {RouteView} the view
 */
export function missionView(status, result, choices, ports) {
    return new RouteView(
        { status, news: document.createElement('div'), result },
        choices,
        workOf(draftOf(null)),
        {
            ...ports,
            fetch: routeFetch,
            keepWork: () => {},
            follow: bindStopIndex(result),
            ratings: { read: readRatings, report: openReportDialog },
        },
    );
}

/**
 * Starts a job and shows its routes. What the job is about becomes part of the working state together
 * with the job, so a refused one leaves the shown routes with what they were computed for.
 *
 * @param {RouteView} view the view
 * @param {string} url where the job starts
 * @param {unknown} payload the body of the request
 * @param {{ source?: RouteSource | null, search?: FleetSearch | null, ships?: PlannedShip[] }} about
 *     the mission route the job starts from, the search it answers and the ships of a stored plan
 * @returns {Promise<boolean>} settles once the job ended or was refused: whether it found a route
 */
export function showComputed(view, url, payload, { source = null, search = null, ships }) {
    return view.open(url, payload, (job) => {
        view.work.source = source;
        view.work.search = search;
        view.work.ships = ships;
        view.work.draft = draftOf(job.request);
        view.work.asked = draftOf(job.request);
        return job;
    });
}
