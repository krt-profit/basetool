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

/** The card with a crew's own part of a mission's routes (REQ-TRADE-113). */

import { krtHtml } from '/js/kernel/krt-html.js';
import { localisedName } from '/js/kernel/krt-localised-name.js';
import { flightActions, flightButton } from '/js/traderoute/mission-flight-part.js';
import { decimal, distance, estimatedDuration } from '/js/traderoute/route-format.js';
import { routeText } from '/js/traderoute/route-text.js';

/** @typedef {ApiDto<'MissionRoutesResponse'>} MissionRoutes */
/** @typedef {ApiDto<'TradeRoute'>} Plan */
/** @typedef {ApiDto<'RouteChain'>} Chain */

/**
 * Lists the chains of the units the member flies with.
 *
 * @param {MissionRoutes} routes the mission's routes
 * @returns {Chain[]} the chains
 */
export function ownChains({ units = [], chains = [] }) {
    const aboard = new Set(units.filter((unit) => unit.aboard).map(({ id }) => id));
    return chains.filter(({ unitId }) => aboard.has(unitId));
}

/**
 * Names the unit of a chain and its ship: as the crew board does today, or as the plan did once the
 * mission is over.
 *
 * @param {MissionRoutes} routes the mission's routes
 * @param {Chain} chain the chain
 * @returns {{ name: string, type: string }} the unit and the type of its ship
 */
function flownBy({ units = [], routes = [], frozen }, { unitId, links = [] }) {
    const [{ routeId = '', ship = 0 } = {}] = links;
    const planned = frozen && routes.find(({ id }) => id === routeId)?.ships?.[ship];
    const unit = units.find(({ id }) => id === unitId);
    const { shipTypeName, shipTypeNameDe } = planned || unit || {};
    return {
        name: (planned ? planned.unitName : unit?.name) ?? '',
        type: shipTypeName ? localisedName(shipTypeName, shipTypeNameDe) : '',
    };
}

/**
 * Renders what a ship trades along a route.
 *
 * @param {Plan | undefined} plan the stored plan, left out until it is read
 * @param {number} ship the position of the ship in the plan
 * @param {boolean} lost whether the plan could not be read
 * @returns {KrtHtml} a row per stop the ship trades at
 */
function crewTrades(plan, ship, lost) {
    if (lost) {
        return krtHtml`<div class="alert alert-danger route-status" role="alert"><span>${routeText(
            'mission.crew.failed',
        )}</span><button type="button" class="btn btn-outline" data-mission-crew-retry>${routeText(
            'retry',
        )}</button></div>`;
    }
    if (!plan) return krtHtml`<p class="form-hint">${routeText('mission.crew.loading')}</p>`;
    const rows = (plan.stops ?? []).flatMap(({ terminalName, trades: all = [] }) => {
        const own = all.filter(({ scuPerShip = [] }) => (scuPerShip[ship] ?? 0) > 0);
        if (own.length === 0) return [];
        const cargo = own.map(
            ({ side, commodityName, scuPerShip = [] }) =>
                `${routeText(`side.${side}`)} ${commodityName} ${decimal(scuPerShip[ship])} SCU`,
        );
        return [krtHtml`<li><strong>${terminalName}</strong> ${cargo.join(', ')}</li>`];
    });
    return krtHtml`<ul class="mission-crew__stops">${rows}</ul>`;
}

/**
 * Renders the empty flight to the next route.
 *
 * @param {ApiDto<'Transfer'> | undefined} transfer the flight, left out after the last route
 * @returns {KrtHtml | string} the line, or nothing without a flight
 */
function transferLine(transfer) {
    if (!transfer) return '';
    const { fromTerminalName = '', toTerminalName = '', seconds, metres } = transfer;
    const way = routeText('mission.crew.transfer', fromTerminalName, toTerminalName);
    return krtHtml`<li class="mission-crew__transfer text-muted">${[
        way,
        estimatedDuration(seconds),
        typeof metres === 'number' ? distance(metres) : '',
    ]
        .filter(Boolean)
        .join(' · ')}</li>`;
}

/**
 * Renders the card of each unit the member flies with.
 *
 * @param {MissionRoutes} routes the mission's routes
 * @param {Map<string, Plan>} plans the plans that are read, by their route
 * @param {Set<string>} [lost] the routes whose plan could not be read
 * @param {(routeId: string, unitId: string | undefined) => KrtHtml | null} [noticeAt] renders why the last
 *     press on the button of a route did nothing
 * @returns {KrtHtml[]} the cards
 */
export function crewCards(routes, plans, lost = new Set(), noticeAt = () => null) {
    return ownChains(routes).map((chain) => {
        const { unitId, links = [], transfers = [], seconds } = chain;
        const { name, type } = flownBy(routes, chain);
        return krtHtml`<section class="card mission-crew" data-mission-crew="${unitId}">
            <h3 class="card-title">${routeText('mission.crew.title', name, type)}</h3>
            <ol class="mission-crew__routes">${links.map(({ routeId = '', ship = 0 }, index) => {
                const route = routes.routes?.find(({ id }) => id === routeId);
                const [action] = flightActions(route ?? {}, routes.frozen === true);
                return krtHtml`<li><strong>${route?.name}</strong>${crewTrades(plans.get(routeId), ship, lost.has(routeId))}${
                    route && flightButton(action, route, 'btn-outline')
                }${noticeAt(routeId, unitId)}</li>${transferLine(transfers[index])}`;
            })}</ol>
            <p>${routeText('mission.crew.total', estimatedDuration(seconds))}</p>
            <p class="form-hint">${routeText('mission.crew.hint')}</p>
        </section>`;
    });
}
