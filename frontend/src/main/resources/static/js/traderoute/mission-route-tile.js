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

/** The tiles of a mission's routes and the ships of their plans (REQ-TRADE-112). */

import { krtHtml } from '/js/kernel/krt-html.js';
import { localisedName } from '/js/kernel/krt-localised-name.js';
import { mapUrl } from '/js/traderoute/map-route-address.js';
import { besideExpected } from '/js/traderoute/route-cautious.js';
import {
    decimal,
    estimatedDuration,
    estimatedRate,
    money,
    signed,
} from '/js/traderoute/route-format.js';
import { label } from '/js/traderoute/route-markers.js';
import { routeText } from '/js/traderoute/route-text.js';

/** @import { PlannedShip } from '/js/traderoute/route-timeline.js' */

/** @typedef {ApiDto<'MissionRouteSummary'>} MissionRoute */
/** @typedef {ApiDto<'MissionRouteShip'>} MissionShip */

/**
 * Names a ship of a plan by its mission unit.
 *
 * @param {MissionShip} ship the ship
 * @returns {string} the unit with its ship type, the type alone without a unit
 */
function unitShipName({ unitName, shipTypeName, shipTypeNameDe }) {
    const type = shipTypeName ? localisedName(shipTypeName, shipTypeNameDe) : '';
    return [unitName, type].filter(Boolean).join(' · ') || routeText('ship.unknown');
}

/**
 * Names the ships of a plan for its figures and its timeline.
 *
 * @param {MissionRoute} route the mission route
 * @returns {PlannedShip[]} the ships in the order of the plan
 */
export function plannedShips({ ships = [] }) {
    return ships.map((ship) => ({ name: unitShipName(ship), own: ship.aboard === true }));
}

/**
 * Renders what became of a route since its plan was stored.
 *
 * @param {MissionRoute} route the mission route
 * @returns {KrtHtml[]} the markers
 */
function tileMarks({ flown, priceChangePercent, fleetSelected, fleetChanged }) {
    return [
        flown === true && label(routeText('mission.flight.running'), 'info'),
        typeof priceChangePercent === 'number' &&
            label(
                routeText(
                    'mission.priceChanged',
                    signed(priceChangePercent, (value) => decimal(value, 1)),
                ),
                'warning',
            ),
        fleetChanged === true && label(routeText('mission.fleetChanged'), 'warning'),
        !fleetSelected && label(routeText('mission.noFleet'), 'info'),
    ].filter((mark) => mark !== false);
}

/**
 * Renders a button that moves a route by one place.
 *
 * @param {'up' | 'down'} way where to
 * @param {string} icon the symbol of the way
 * @param {MissionRoute} route the mission route
 * @param {boolean} possible whether there is a place
 * @returns {KrtHtml} the button
 */
function mover(way, icon, { name }, possible) {
    return krtHtml`<button type="button" class="btn btn-icon btn-ghost" data-mission-move="${way}"${
        possible ? '' : krtHtml` disabled`
    } aria-label="${routeText(`mission.${way}`, name ?? '')}"><svg class="krt-icon" aria-hidden="true"><use href="${icon}"/></svg></button>`;
}

/**
 * Renders the content of a mission route's tile.
 *
 * @param {MissionRoute} route the mission route
 * @param {{ index: number, count: number, manageable: boolean, open: boolean, missionId: string, notice?: KrtHtml | null }} place
 *     its position among the routes, whether the member may move it, whether its plan shows, its mission and
 *     what the page has to say about its flight
 * @returns {KrtHtml} the content with an empty place for its plan
 */
export function routeTile(route, { index, count, manageable, open, missionId, notice = null }) {
    const { id, name, note, title, ships = [], profit, cautiousProfit } = route;
    const { seconds, profitPerHour } = route;
    return krtHtml`<div class="mission-route__head"><span class="trade-stop__number">${index + 1}</span>
        <div class="mission-route__what"><h3 class="card-title">${name}</h3><p>${title}</p>${
            note ? krtHtml`<p class="text-muted">${note}</p>` : ''
        }</div>${
            manageable
                ? krtHtml`<div class="route-bar">${mover('up', '#krt-icon-chevron-up', route, index > 0)}${mover('down', '#krt-icon-chevron-down', route, index < count - 1)}</div>`
                : ''
        }</div>
        <ul class="route-marks" aria-label="${routeText('mission.fleet')}">${ships.map(
            (ship) =>
                krtHtml`<li class="chip${ship.aboard ? ' chip--data' : ''}">${unitShipName(ship)}</li>`,
        )}</ul>
        <div class="route-marks">${tileMarks(route)}</div>${notice}
        <div class="route-bar"><strong>${money(profit)}</strong>${besideExpected(profit, cautiousProfit)}<span>${estimatedDuration(seconds)}</span><span>${estimatedRate(
            profitPerHour,
        )}</span><button type="button" class="btn btn-outline mission-route__open" data-mission-open aria-expanded="${open}">${routeText(
            open ? 'mission.close' : 'mission.open',
        )}</button><a class="btn btn-ghost" href="${mapUrl({
            kind: 'mission',
            id: id ?? '',
            missionId,
        })}">${routeText('map.open')}</a></div>
        <div data-mission-plan${open ? '' : krtHtml` hidden`}></div>`;
}
