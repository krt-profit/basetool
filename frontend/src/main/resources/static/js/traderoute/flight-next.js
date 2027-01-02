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

/** Goes on where a flight ended: a new build with its ships and its request (REQ-TRADE-071). */

import { showFrontendErrorToast, showKrtConfirm } from '/js/kernel/toast.js';
import { PLANNER_PAGE } from '/js/traderoute/route-address.js';
import { draftOf } from '/js/traderoute/route-request.js';
import { readWork } from '/js/traderoute/route-restore.js';
import { accepting } from '/js/traderoute/route-stops.js';
import { routeText } from '/js/traderoute/route-text.js';
import { startBuilding, storeWork, workOf } from '/js/traderoute/route-work.js';

/** @import { RouteDraft } from '/js/traderoute/route-request.js' */

/** Opens the storage of the tab. */
const tabStore = () => window.sessionStorage;

/**
 * Makes the request of the next route. The terminals the flight had to visit and its end are done.
 *
 * @param {ApiDto<'RouteRequest'> | undefined} request the request of the flight
 * @param {string} terminalId the terminal the flight ended at
 * @returns {RouteDraft} the request that starts there
 */
export function nextDraft(request, terminalId) {
    return {
        ...accepting(draftOf(request), terminalId),
        startTerminalId: terminalId,
        endTerminalId: null,
        forcedTerminalIds: [],
    };
}

/**
 * Starts the next route on the page of the planner, once the member gives up the edits this tab has there.
 *
 * @param {ApiDto<'RouteRequest'> | undefined} request the request of the flight
 * @param {string} terminalId the terminal the flight ended at
 * @param {number} steps the most edit steps of a route
 * @returns {Promise<boolean>} whether the planner opens
 */
export async function buildInPlanner(request, terminalId, steps) {
    const kept = readWork(tabStore, steps);
    const isEdited = Object.values(kept?.edits ?? {}).some((history) => history.isEdited());
    if (
        isEdited &&
        !(await showKrtConfirm(
            routeText('discard.title'),
            routeText('discard.edits'),
            routeText('discard'),
        ))
    ) {
        return false;
    }
    const work = workOf(nextDraft(request, terminalId));
    startBuilding(work, structuredClone(work.draft));
    storeWork(tabStore, work);
    if (readWork(tabStore, steps)?.built?.startTerminalId !== terminalId) {
        showFrontendErrorToast(routeText('flight.on.unkept'));
        return false;
    }
    window.location.assign(PLANNER_PAGE);
    return true;
}
