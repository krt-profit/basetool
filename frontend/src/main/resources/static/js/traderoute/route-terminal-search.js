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

/** Finds terminals by name and tells what a request holds against them (REQ-TRADE-053). */

import { krtHtml } from '/js/kernel/krt-html.js';
import { label } from '/js/traderoute/route-markers.js';
import { terminalLabel } from '/js/traderoute/route-terminal-label.js';
import { routeText } from '/js/traderoute/route-text.js';

/** @import { RatingAggregate } from '/js/traderoute/rating-objects.js' */
/** @import { RouteChoices, TerminalChoice } from '/js/traderoute/route-choices.js' */
/** @import { RouteDraft } from '/js/traderoute/route-request.js' */

/** The most terminals a search lists. */
const MOST_FOUND = 8;

/**
 * Lists the filters of a request a terminal fails.
 *
 * @param {TerminalChoice} terminal the terminal
 * @param {RouteDraft} request the request
 * @returns {string[]} the names of the filters
 */
export function violationsOf(terminal, { places, offers, excludedTerminalIds, avoided }) {
    const { id = '', starSystemId = '', locationKind, loadingModes = [], danger, bugs } = terminal;
    const above = (
        /** @type {RatingAggregate | null | undefined} */ rating,
        /** @type {number | null} */ most,
    ) => most !== null && (rating?.value ?? 0) > most;
    /** @type {[string, boolean][]} */
    const checks = [
        [
            'STAR_SYSTEM',
            places.starSystemIds.length > 0 && !places.starSystemIds.includes(starSystemId ?? ''),
        ],
        ['LOCATION_KIND', !places.locationKinds.includes(locationKind ?? '')],
        ['LOADING_MODE', !loadingModes.some((mode) => places.loadingModes.includes(mode))],
        ['REFUELLING', places.refuellingOnly && terminal.refuelling !== true],
        ['ARMISTICE', places.armisticeOnly && terminal.armistice !== true],
        [
            'MONITORING',
            places.monitoring !== 'ANY' &&
                terminal.monitored !== (places.monitoring === 'MONITORED'),
        ],
        ['DANGER', above(danger, offers.maxDanger)],
        ['BUGS', above(bugs, offers.maxBugs)],
        ['EXCLUDED', excludedTerminalIds.includes(id)],
        ['AVOIDED', avoided.starSystemIds.includes(starSystemId ?? '')],
    ];
    return checks.filter(([, broken]) => broken).map(([name]) => name);
}

/**
 * Finds terminals by the words of a search.
 *
 * @param {RouteChoices} choices the choices
 * @param {string} query what was typed
 * @returns {TerminalChoice[]} the terminals whose line holds every word, none for an empty search
 */
export function terminalsFor(choices, query) {
    const words = query.toLowerCase().split(/\s+/).filter(Boolean);
    if (words.length === 0) return [];
    return choices.terminals
        .filter((terminal) => {
            const line = [
                terminal.name,
                terminal.placeName,
                terminal.bodyName,
                terminal.starSystemName,
            ]
                .join(' ')
                .toLowerCase();
            return words.every((word) => line.includes(word));
        })
        .slice(0, MOST_FOUND);
}

/**
 * Renders what a search found.
 *
 * @param {TerminalChoice[]} found the terminals
 * @param {RouteDraft} request the working request
 * @param {Set<string>} taken the terminals on the route already
 * @param {string} verb the text of the button that takes a terminal
 * @returns {KrtHtml} the list
 */
export function terminalList(found, request, taken, verb) {
    return krtHtml`<ul class="route-candidates">${found.map((terminal) => {
        const onRoute = taken.has(terminal.id ?? '');
        return krtHtml`<li class="route-candidate"><div class="route-candidate__what"><strong>${terminalLabel(
            terminal,
        )}</strong><div class="route-marks">${violationsOf(terminal, request).map((violation) =>
            label(routeText('marker.violates', routeText(`violation.${violation}`)), 'warning'),
        )}</div></div><button type="button" class="btn btn-outline" data-route-take="${terminal.id}" aria-label="${routeText(onRoute ? 'candidate.taken' : verb)}: ${terminal.name}"${
            onRoute ? krtHtml` disabled` : ''
        }>${routeText(onRoute ? 'candidate.taken' : verb)}</button></li>`;
    })}</ul>`;
}
