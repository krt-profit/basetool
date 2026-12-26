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

/** What the starmap works with for the flight of a mission route (REQ-TRADE-194). */

import { krtFetch } from '/js/kernel/krt-fetch.js';
import { showFrontendErrorToast } from '/js/kernel/toast.js';
import { answerWithin } from '/js/traderoute/answer-time.js';
import { flightAt, timers } from '/js/traderoute/browser-flight.js';
import { claimLayer } from '/js/traderoute/flight-claim.js';
import { sayChanges } from '/js/traderoute/flight-following.js';
import { flightHeading } from '/js/traderoute/flight-head.js';
import { openMissionFlight } from '/js/traderoute/mission-flight-layer.js';
import { missionRights } from '/js/traderoute/mission-flight-part.js';
import { missionRoutesUrl, storedRouteUrl } from '/js/traderoute/route-address.js';
import { hearMissionFlight } from '/js/traderoute/route-live.js';
import { readRouteChoices } from '/js/traderoute/route-reads.js';
import { routeText } from '/js/traderoute/route-text.js';

/** @import { FlightStore } from '/js/traderoute/flight-store.js' */
/** @import { MapFlightPorts } from '/js/traderoute/map-flight.js' */
/** @import { FlightAddress } from '/js/traderoute/map-route-address.js' */
/** @import { RouteChoices } from '/js/traderoute/route-choices.js' */

/** @typedef {ApiDto<'MissionRoutesResponse'>} MissionRoutes */

/** What a route can name, once a flight view was opened. */
let read = /** @type {Promise<RouteChoices> | null} */ (null);

/** What tells the texts of these flights from those of a member's own. */
const OF_MISSION = { mission: true };

/** The flight the map shows, null while it shows none of a mission. */
let shown = /** @type {FlightStore | null} */ (null);

/** The flights the map had open since the page was loaded. */
const opened = /** @type {Set<FlightStore>} */ (new Set());

/**
 * Reads the shown flight and every one with a step that still waits for its end, also after its route was
 * closed, as when the member comes back to the page.
 */
export function readFlightsOnReturn() {
    for (const store of opened) if (store === shown || store.waits) void store.read();
}

/**
 * Reads what the flight view needs beside the flight, for a limited time.
 *
 * @param {string} missionId the mission
 * @returns {Promise<[RouteChoices, MissionRoutes] | null>} the choices and the mission's routes, or null when
 *     they are not to be had
 */
async function readTools(missionId) {
    read ??= readRouteChoices();
    const all = Promise.all([read, krtFetch.getJson(missionRoutesUrl(missionId))]);
    const tools = await answerWithin(all, null, timers).catch(() => null);
    if (tools === null) read = null;
    return tools;
}

/**
 * Follows a flight for as long as somebody shows it: the map, the flight view over it, or both.
 *
 * @param {FlightStore} store holds the flight
 * @param {string} missionId the mission
 * @returns {() => () => void} begins to show it and returns what ends that
 */
function following(store, missionId) {
    const showing = new Set();
    let leave = /** @type {(() => void) | null} */ (null);
    return () => {
        const one = {};
        showing.add(one);
        shown = store;
        leave ??= hearMissionFlight(missionId, () => void store.read());
        return () => {
            if (!showing.delete(one) || showing.size > 0) return;
            if (shown === store) shown = null;
            leave?.();
            leave = null;
        };
    };
}

/**
 * Prepares the flight of a mission route for the map.
 *
 * @param {FlightAddress} place the flight
 * @returns {MapFlightPorts} what the map works with, which reads nothing yet
 */
export function missionFlightOnMap(place) {
    const { missionId = '' } = place;
    const url = storedRouteUrl('mission', place);
    const store = flightAt(`${url}/flight`);
    opened.add(store);
    const follow = following(store, missionId);
    sayChanges(store, OF_MISSION, () => shown === store);
    return {
        store,
        rights: missionRights,
        timers,
        tellsUnclear: true,
        hear: follow,
        view: async () => {
            const isDue = claimLayer();
            const tools = await readTools(missionId);
            if (!isDue()) return;
            if (tools === null) {
                showFrontendErrorToast(routeText('mission.flight.lost'));
                return;
            }
            const [choices, { units = [] }] = tools;
            const { flight } = store;
            if (!flight) return;
            const leave = follow();
            openMissionFlight(flight, {
                store,
                url,
                choices,
                units,
                heading: flightHeading,
                onEnded: leave,
                onClosed: leave,
            });
        },
    };
}
