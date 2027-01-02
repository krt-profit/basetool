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

/** Sums up a working request, one line per group and one for all of it (REQ-TRADE-072, REQ-TRADE-073). */

import { decimal, money } from '/js/traderoute/route-format.js';
import {
    FRESH_MARGIN,
    LOADING_MODES,
    LOCATION_KINDS,
    shipCount,
} from '/js/traderoute/route-request.js';
import { countText, routeText } from '/js/traderoute/route-text.js';

/** @import { RouteChoices } from '/js/traderoute/route-choices.js' */
/** @import { RouteDraft } from '/js/traderoute/route-request.js' */
/** @typedef {ApiDto<'OwnShipChoice'>} SelectedShip */

/** The groups of the request, in the order of the form. */
export const GROUPS = /** @type {const} */ ([
    'ships',
    'route',
    'objective',
    'places',
    'terminals',
    'jumps',
    'commodities',
    'offers',
]);

/** @typedef {typeof GROUPS[number]} RouteGroup */

/** What stands between two parts of a summary. */
const SEPARATOR = ' · ';

/**
 * Joins the parts that say something.
 *
 * @param {(string | false | null | undefined)[]} parts the parts
 * @param {string} otherwise the text when no part says anything
 * @returns {string} the line
 */
function line(parts, otherwise) {
    return parts.filter(Boolean).join(SEPARATOR) || otherwise;
}

/**
 * Sums up the ships.
 *
 * @param {RouteDraft} draft the draft
 * @param {RouteChoices} choices the choices
 * @param {SelectedShip} [selected] the latest detail of the single selected ship
 * @returns {string} the ship's name, or how many ships fly as a convoy
 */
function ships(draft, choices, selected) {
    const count = shipCount(draft);
    if (count === 0) return routeText('summary.ships.none');
    if (count > 1) return routeText('convoy', count);
    return choices.shipName(draft.ships[0], selected) ?? routeText('ship.unknown');
}

/**
 * Sums up the objective with its limit.
 *
 * @param {RouteDraft} draft the draft
 * @returns {string} the line
 */
function objective({ objective: chosen, timeLimitMinutes, minimumProfit }) {
    return line(
        [
            routeText(`objective.${chosen}`),
            timeLimitMinutes !== null && routeText('summary.timeLimit', decimal(timeLimitMinutes)),
            minimumProfit !== null && routeText('summary.minimumProfit', money(minimumProfit)),
        ],
        '',
    );
}

/**
 * Sums up a choice of several that starts with all.
 *
 * @param {string} prefix the prefix of the options' texts
 * @param {string[]} chosen the chosen options
 * @param {string[]} all every option
 * @returns {string | false} the names of the chosen ones, or false for all
 */
function someOf(prefix, chosen, all) {
    return (
        chosen.length < all.length &&
        (chosen.map((option) => routeText(`${prefix}.${option}`)).join(', ') ||
            routeText('summary.nothing'))
    );
}

/**
 * Names a safety margin that is not the one of a fresh form.
 *
 * @param {RouteDraft} draft the draft
 * @returns {string | false} the margin, or false for the usual one
 */
function margin({ safetyMarginPercent }) {
    return safetyMarginPercent !== FRESH_MARGIN && routeText('summary.margin', safetyMarginPercent);
}

/** @type {Record<RouteGroup, (draft: RouteDraft, choices: RouteChoices, selected?: SelectedShip) => string>} */
const LINES = {
    ships,
    route: ({ maxStops, roundTrip, startTerminalId, endTerminalId }, choices) =>
        line(
            [
                routeText('summary.stops', maxStops),
                roundTrip && routeText('roundTrip'),
                startTerminalId &&
                    routeText('summary.start', choices.terminal(startTerminalId)?.name ?? '?'),
                endTerminalId &&
                    routeText('summary.end', choices.terminal(endTerminalId)?.name ?? '?'),
            ],
            '',
        ),
    objective,
    places: ({ places }, choices) =>
        line(
            [
                places.starSystemIds
                    .map((id) => choices.systemsById.get(id)?.name ?? '?')
                    .join(', '),
                someOf('kind', places.locationKinds, LOCATION_KINDS),
                someOf('mode', places.loadingModes, LOADING_MODES),
                places.refuellingOnly && routeText('refuelling'),
                places.armisticeOnly && routeText('armistice'),
                places.monitoring !== 'ANY' && routeText(`monitoring.${places.monitoring}`),
            ],
            routeText('summary.places.all'),
        ),
    terminals: ({ forcedTerminalIds, excludedTerminalIds }) =>
        line(
            [
                forcedTerminalIds.length > 0 &&
                    routeText('summary.forced', forcedTerminalIds.length),
                excludedTerminalIds.length > 0 &&
                    routeText('summary.excluded', excludedTerminalIds.length),
            ],
            routeText('summary.none'),
        ),
    jumps: ({ avoided }) =>
        line(
            [
                avoided.connections.length > 0 &&
                    countText('summary.connections', avoided.connections.length),
                avoided.starSystemIds.length > 0 &&
                    countText('summary.systems', avoided.starSystemIds.length),
            ],
            routeText('summary.jumps.none'),
        ),
    commodities: ({ commodities }) =>
        line(
            [
                commodities.maxDistinctCommodities === 0
                    ? routeText('summary.unlimited')
                    : routeText(
                          'summary.commodityLimit',
                          decimal(commodities.maxDistinctCommodities),
                      ),
                commodities.includedIds.length > 0
                    ? routeText('summary.included', commodities.includedIds.length)
                    : commodities.categoryIds.length > 0 &&
                      countText('summary.categories', commodities.categoryIds.length),
                commodities.excludedIds.length > 0 &&
                    routeText('summary.excluded', commodities.excludedIds.length),
                commodities.illegalAllowed && routeText('summary.illegal'),
                commodities.warningAllowed && routeText('summary.warning'),
            ],
            '',
        ),
    offers: (draft) => {
        const { offers, plannedRuns } = draft;
        return line(
            [
                margin(draft),
                offers.probablyAvailableOnly && routeText('summary.available'),
                offers.maxDanger !== null &&
                    routeText('summary.danger', decimal(offers.maxDanger, 1)),
                offers.maxBugs !== null && routeText('summary.bugs', decimal(offers.maxBugs, 1)),
                offers.minAvailabilityPercent !== null &&
                    routeText('summary.availability', offers.minAvailabilityPercent),
                plannedRuns > 1 && routeText('summary.runs', plannedRuns),
            ],
            routeText('summary.offers.none'),
        );
    },
};

/**
 * Sums up one group.
 *
 * @param {RouteGroup} group the group
 * @param {RouteDraft} draft the draft
 * @param {RouteChoices} choices the choices
 * @param {SelectedShip} [selected] the latest detail of the single selected ship
 * @returns {string} its values in one line
 */
export function groupSummary(group, draft, choices, selected) {
    return LINES[group](draft, choices, selected);
}

/**
 * Sums up the request for the collapsed box.
 *
 * @param {RouteDraft} draft the draft
 * @param {RouteChoices} choices the choices
 * @param {SelectedShip} [selected] the latest detail of the single selected ship
 * @returns {string} ships, stops, objective and an unusual safety margin in one line
 */
export function requestSummary(draft, choices, selected) {
    return line(
        [
            LINES.ships(draft, choices, selected),
            LINES.route(draft, choices),
            LINES.objective(draft, choices),
            margin(draft),
        ],
        '',
    );
}
