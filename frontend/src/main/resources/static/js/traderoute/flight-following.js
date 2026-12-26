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
 * Follows a flight for a page that holds it, whoever flies it: says what became of the page's writes and what
 * others changed, and reads again once the member is back (REQ-TRADE-144, REQ-TRADE-156).
 */

import { showFrontendErrorToast, showFrontendSuccessToast } from '/js/kernel/toast.js';
import { deviceName } from '/js/traderoute/flight-device.js';
import { flightKey, hiddenText } from '/js/traderoute/flight-text.js';
import { routeText } from '/js/traderoute/route-text.js';

/** @import { FlightStore } from '/js/traderoute/flight-store.js' */

/**
 * Says what the flight tells: that a write of this page counts after all, that the flight is as one wants it,
 * whoever did that, and that a write did not make it before its flight was over. Where the page shows the
 * flight it also says what others changed and that the member may no longer see it, which it says everywhere
 * while a write waits for its end.
 *
 * @param {FlightStore} store holds the flight
 * @param {{ mission?: unknown }} whose tells whether it is the flight of a mission
 * @param {() => boolean} [shows] whether the page shows the flight, so the changes of others are news
 * @returns {() => void} stops saying it
 */
export function sayChanges(store, whose, shows = () => true) {
    return store.listen((flight, { foreign, late, vague, gone, over, waited }) => {
        if (late) showFrontendSuccessToast(routeText('flight.late'));
        if (vague) {
            const key =
                vague === 'over' ? flightKey(whose, 'flight.over') : `flight.vague.${vague}`;
            showFrontendSuccessToast(routeText(key));
        }
        if (gone && !late && !over) {
            showFrontendErrorToast(routeText('flight.not.ended'));
            return;
        }
        if (!foreign || !(waited || shows())) return;
        if (store.hidden) {
            showFrontendErrorToast(hiddenText());
            return;
        }
        const text = flight
            ? routeText(flightKey(whose, 'flight.foreign'), deviceName(flight))
            : routeText(flightKey(whose, 'flight.over'));
        showFrontendSuccessToast(text);
    });
}

/**
 * Reads again after every return to the tab and once the browser has a connection again.
 *
 * @param {() => void} read reads what the page shows
 */
export function readOnReturn(read) {
    document.addEventListener('visibilitychange', () => {
        if (document.visibilityState === 'visible') read();
    });
    window.addEventListener('online', read);
}
