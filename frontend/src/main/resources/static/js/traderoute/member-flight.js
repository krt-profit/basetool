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

/** The flight of the signed-in member, one per page, kept up to date with every device (REQ-TRADE-144). */

import { showFrontendErrorToast, showFrontendSuccessToast } from '/js/kernel/toast.js';
import { deviceName } from '/js/traderoute/flight-device.js';
import { flightFetch } from '/js/traderoute/flight-fetch.js';
import { FlightStore } from '/js/traderoute/flight-store.js';
import { hearRoutes } from '/js/traderoute/route-live.js';
import { routeText } from '/js/traderoute/route-text.js';

/** The section of the member's room that announces a change of the flight. */
export const FLIGHT_SECTION = 'flight';

/** The flight. */
export const memberFlight = new FlightStore({
    fetch: flightFetch,
    online: () => window.navigator.onLine,
    later: (run, delay) => window.setTimeout(run, delay),
    cancel: (handle) => window.clearTimeout(handle),
    now: () => Date.now(),
});

/**
 * Reads the flight and again after every return to the tab and every reconnect. While one runs, it
 * hears the member's room, reads after every signal and says when another device changed it or a write
 * of this page counts after all. What does not count stands in the bar and the view, or in a toast once
 * no flight runs.
 *
 * @param {string | undefined} topic the member's live-sync room
 */
export function followMemberFlight(topic) {
    const read = () => {
        void memberFlight.read();
    };
    const hear = () =>
        hearRoutes(topic, {
            onOwn: (sections) => {
                if (sections.includes(FLIGHT_SECTION)) read();
            },
            onResync: read,
            onData: read,
            onJoined: read,
        });
    /** @type {(() => void) | null} */
    let leave = null;
    memberFlight.listen((flight, { foreign, late, lost, over }) => {
        if (flight) {
            leave ??= hear();
        } else {
            leave?.();
            leave = null;
        }
        if (late) showFrontendSuccessToast(routeText('flight.late'));
        if (lost && !flight && !over) {
            showFrontendErrorToast(routeText('flight.not.ended'));
            return;
        }
        if (!foreign) return;
        showFrontendSuccessToast(
            flight ? routeText('flight.foreign', deviceName(flight)) : routeText('flight.over'),
        );
    });
    document.addEventListener('visibilitychange', () => {
        if (document.visibilityState === 'visible') read();
    });
    window.addEventListener('online', read);
    read();
}
