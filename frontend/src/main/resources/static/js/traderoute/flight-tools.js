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

/** What every surface that shows a flight hands to its view. */

import { timers } from '/js/traderoute/browser-flight.js';
import { flightFetch } from '/js/traderoute/flight-fetch.js';
import { askLast } from '/js/traderoute/last-wish.js';
import { openReportDialog } from '/js/traderoute/rating-report.js';
import { openSaveDialog, openUnitDialog, readUnits } from '/js/traderoute/route-dialogs.js';
import { editDialogs } from '/js/traderoute/route-edit-dialogs.js';
import { readRatings } from '/js/traderoute/route-reads.js';
import { routeFetch } from '/js/traderoute/route-write.js';

/** @import { FlightViewPorts } from '/js/traderoute/flight-view.js' */
/** @import { RouteChoices } from '/js/traderoute/route-choices.js' */

/**
 * Collects what a flight's view works with, whoever flies it.
 *
 * @param {RouteChoices} choices the choices, which know the terminals and commodities
 * @returns {Pick<FlightViewPorts, 'choices' | 'ratings' | 'edit' | 'stored'>} the ports
 */
export function flightTools(choices) {
    return {
        choices,
        ratings: { read: readRatings, report: openReportDialog },
        edit: { fetch: flightFetch, ...timers, dialogs: editDialogs },
        stored: {
            fetch: routeFetch,
            save: (route, title) =>
                openSaveDialog(
                    { route, content: null },
                    title,
                    choices.limits.savedRoutes,
                    () => {},
                ),
            toUnit: async (route, title, unitId) => {
                const targets = await askLast({ what: 'unit' }, readUnits);
                if (!targets) return;
                openUnitDialog({ route, content: null }, title, { targets, unitId }, () => {});
            },
        },
    };
}
