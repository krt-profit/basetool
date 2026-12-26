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
 * Says above the route that nobody knows whether the flight started, until the flight tells.
 *
 * @param {RouteView} view the result
 */
function showUnknown(view) {
    view.showProblem(routeText('flight.start.unknown'));
    const stop = memberFlight.listen((_flight, { lost, missed }) => {
        if (memberFlight.unsure) return;
        stop();
        if (lost) view.showProblem(routeText('flight.start.changed'));
        else if (missed) view.showProblem(routeText('flight.start.missed'));
        else view.renderStatus();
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
    const { ok, reason, message } = await memberFlight.start(
        { ...route, ...startedFrom(view.work.source) },
        flight?.id ?? null,
    );
    if (ok) return true;
    if (reason === 'unknown') {
        showUnknown(view);
        return false;
    }
    const own = reason === 'offline' || reason === 'changed';
    view.showProblem(
        (!own && message) || routeText(own ? `flight.start.${reason}` : 'flight.start.refused'),
    );
    return false;
}
