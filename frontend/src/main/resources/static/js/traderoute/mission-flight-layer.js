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

/** Opens the flight of a mission route in the full-screen layer and tells its news (REQ-TRADE-155, REQ-TRADE-162). */

import { showFrontendSuccessToast } from '/js/kernel/toast.js';
import { showMissionEnd } from '/js/traderoute/flight-end.js';
import { openFlight } from '/js/traderoute/flight-layer.js';
import { flightTools } from '/js/traderoute/flight-tools.js';
import { crewedShips } from '/js/traderoute/mission-flight-card.js';
import { missionRights, ownShip } from '/js/traderoute/mission-flight-part.js';
import { routeText } from '/js/traderoute/route-text.js';

/** @import { Flight } from '/js/traderoute/flight-state.js' */
/** @import { FlightStore } from '/js/traderoute/flight-store.js' */
/** @import { FlightViewPorts } from '/js/traderoute/flight-view.js' */
/** @import { FleetUnit } from '/js/traderoute/mission-flight-part.js' */
/** @import { RouteChoices } from '/js/traderoute/route-choices.js' */

/**
 * What the layer shows the flight of a mission route with.
 *
 * @typedef {object} MissionFlightView
 * @property {FlightStore} store holds the flight
 * @property {string} url the address of the mission route
 * @property {RouteChoices} choices the choices, which know the terminals, commodities and ship types
 * @property {FleetUnit[]} units the units of the mission
 * @property {string} [unitId] the unit whose share shows first, the member's own one when left out
 * @property {(flight: Flight) => string} heading names the flight
 * @property {FlightViewPorts['onMap']} [onMap] names the starmap with the flight, left out over the map
 * @property {() => void} [onClosed] hears that the layer closed
 */

/**
 * Opens a running flight.
 *
 * @param {Flight} flight the flight as it is now
 * @param {MissionFlightView} view what it shows with
 */
export function openMissionFlight(
    flight,
    { store, url, choices, units, unitId, heading, onMap, onClosed },
) {
    openFlight({
        ...flightTools(choices),
        store,
        onMap,
        rights: missionRights,
        ship: ownShip(flight, units, unitId),
        fleet: crewedShips(flight, units, choices),
        heading,
        showEnd: (host, ended, close) =>
            showMissionEnd(host, ended, { entries: `${url}/flights`, close }),
        onClosed,
    });
}

/**
 * Tells what becomes of a write nobody confirmed, and that others changed the flight.
 *
 * @param {FlightStore} store holds the flight
 * @param {() => boolean} isShown whether the member watches it, else a change of others is no news
 */
export function tellMissionFlight(store, isShown) {
    store.listen((flight, { foreign, late, vague }) => {
        if (late) showFrontendSuccessToast(routeText('flight.late'));
        if (vague) showFrontendSuccessToast(routeText(`flight.vague.${vague}`));
        if (foreign && isShown()) {
            showFrontendSuccessToast(
                routeText(flight ? 'mission.flight.foreign' : 'mission.flight.over'),
            );
        }
    });
}
