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

/** "Losfliegen": starts a flight on the shown route (REQ-TRADE-134, REQ-TRADE-135). */

import { showKrtConfirm } from '/js/kernel/toast.js';
import { memberFlight } from '/js/traderoute/member-flight.js';
import { routeText } from '/js/traderoute/route-text.js';

/** @import { FlightOutcome } from '/js/traderoute/flight-store.js' */
/** @import { OpenWrite } from '/js/traderoute/open-writes.js' */
/** @import { RouteView } from '/js/traderoute/route-view.js' */
/** @import { RouteSource } from '/js/traderoute/route-work.js' */

/**
 * Names what a flight is started from.
 *
 * @param {RouteSource | null} source the stored route behind the shown one
 * @returns {{ sourceKind: string, savedRouteId?: string | null, unitRouteId?: string | null }} the
 *     kind with the id of a route the flight can be written back to
 */
export function startedFrom(source) {
    if (source?.kind === 'saved') return { sourceKind: 'SAVED', savedRouteId: source.id };
    if (source?.kind === 'unit') return { sourceKind: 'UNIT', unitRouteId: source.id };
    return { sourceKind: source?.kind === 'shared' ? 'SHARED' : 'COMPUTED' };
}

/**
 * Says above the route that nobody knows whether the flight started, and what the flight tells about it
 * later. Each word is said once, so it does not replace that of a later start.
 *
 * @param {RouteView} view the result
 * @param {OpenWrite} start the start
 */
function showUnknown(view, start) {
    view.showProblem(routeText('flight.start.unknown'));
    let told = start.state;
    const stop = memberFlight.listen(() => {
        if (!memberFlight.awaits(start)) stop();
        const { state } = start;
        if (state === told) return;
        if (state === 'arrived') view.renderStatus();
        else if (told === 'unknown') {
            view.showProblem(routeText(`flight.start.${state === 'missed' ? state : 'refused'}`));
        }
        told = state;
    });
}

/**
 * Flies the shown route. The member decides first about a flight that still runs.
 *
 * @param {RouteView} view the result
 * @returns {Promise<boolean>} whether the flight runs
 */
export async function fly(view) {
    view.renderStatus();
    const { route } = (await view.storable()) ?? {};
    if (!route) return false;
    if (!(await memberFlight.read())) {
        view.showProblem(routeText('flight.lost'));
        return false;
    }
    const { flight } = memberFlight;
    const sure =
        !flight ||
        (await showKrtConfirm(
            routeText('flight.replace.title'),
            routeText('flight.replace.text', flight.route?.title ?? ''),
            routeText('flight.replace'),
            routeText('flight.replace.not'),
        ));
    if (!sure) return false;
    const { ok, reason, message, write } = await memberFlight.start(
        { ...route, ...startedFrom(view.work.source) },
        flight?.id ?? null,
    );
    if (ok) return true;
    if (write) {
        showUnknown(view, write);
        return false;
    }
    view.showProblem(notStarted(reason, message));
    return false;
}

/**
 * Names why a flight did not start.
 *
 * @param {FlightOutcome['reason']} reason how the start ended
 * @param {FlightOutcome['message']} message the reason of the server
 * @returns {string} the text
 */
function notStarted(reason, message) {
    if (reason === 'offline' || reason === 'changed' || reason === 'earlier') {
        return routeText(`flight.start.${reason}`);
    }
    return message ?? routeText('flight.start.refused');
}
