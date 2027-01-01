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
 * The working request of the planner: what a fresh form holds, how a stored one is read back and what
 * a change does to it (REQ-TRADE-017 to REQ-TRADE-027).
 */

/** @typedef {ApiDto<'RouteRequest'>} RouteRequest */
/** @typedef {ApiDto<'RouteShipEntry'>} ShipEntry */

/**
 * A working request, with every filter filled in.
 *
 * @typedef {object} RouteDraft
 * @property {ShipEntry[]} ships the ships that fly
 * @property {number} maxStops the most stops
 * @property {boolean} roundTrip whether the route ends at its first stop
 * @property {string | null} startTerminalId the first stop
 * @property {string | null} endTerminalId the last stop
 * @property {Objective} objective what the search optimises
 * @property {number | null} timeLimitMinutes the longest duration
 * @property {number | null} minimumProfit the least profit
 * @property {{ starSystemIds: string[], locationKinds: string[], loadingModes: string[],
 *     refuellingOnly: boolean, armisticeOnly: boolean, monitoring: string }} places where stops lie
 * @property {string[]} forcedTerminalIds the terminals that must be stops
 * @property {string[]} excludedTerminalIds the terminals that are never stops
 * @property {{ categoryIds: string[], includedIds: string[], excludedIds: string[],
 *     illegalAllowed: boolean, warningAllowed: boolean, maxDistinctCommodities: number }} commodities
 *     what may be traded and how many types each ship may carry at once
 * @property {{ probablyAvailableOnly: boolean, maxDanger: number | null, maxBugs: number | null,
 *     minAvailabilityPercent: number | null }} offers how good data and ratings must be
 * @property {{ connections: { gatewayOrbitId: string, otherGatewayOrbitId: string }[],
 *     starSystemIds: string[] }} avoided what the route must not take
 * @property {number} plannedRuns how often the route is to be flown
 * @property {number} safetyMarginPercent how much dearer a purchase and cheaper a sale is planned
 */

/** @typedef {'PROFIT_PER_HOUR' | 'MAX_PROFIT' | 'FASTEST'} Objective */

/** The kinds of place a stop can lie at, in the order of the form. */
export const LOCATION_KINDS = ['SPACE_STATION', 'CITY', 'OUTPOST', 'OTHER'];

/** The ways to load, in the order of the form. */
export const LOADING_MODES = ['AUTO_LOAD', 'LOADING_DOCK', 'FREIGHT_ELEVATOR'];

/** The objectives, in the order of the form. */
export const OBJECTIVES = /** @type {Objective[]} */ (['PROFIT_PER_HOUR', 'MAX_PROFIT', 'FASTEST']);

/** The stop count of a fresh form. */
const FRESH_STOPS = 3;

/** How many different commodities each ship may carry at once in a fresh form. */
const FRESH_COMMODITY_LIMIT = 3;

/** The safety margin of a fresh form, in percent. */
export const FRESH_MARGIN = 5;

/** The fewest stops of a route. */
export const LEAST_STOPS = 2;

/** @returns {RouteDraft} the request of a fresh form */
export function freshDraft() {
    return {
        ships: [],
        maxStops: FRESH_STOPS,
        roundTrip: false,
        startTerminalId: null,
        endTerminalId: null,
        objective: 'PROFIT_PER_HOUR',
        timeLimitMinutes: null,
        minimumProfit: null,
        places: {
            starSystemIds: [],
            locationKinds: [...LOCATION_KINDS],
            loadingModes: [...LOADING_MODES],
            refuellingOnly: false,
            armisticeOnly: false,
            monitoring: 'ANY',
        },
        forcedTerminalIds: [],
        excludedTerminalIds: [],
        commodities: {
            categoryIds: [],
            includedIds: [],
            excludedIds: [],
            illegalAllowed: false,
            warningAllowed: false,
            maxDistinctCommodities: FRESH_COMMODITY_LIMIT,
        },
        offers: {
            probablyAvailableOnly: false,
            maxDanger: null,
            maxBugs: null,
            minAvailabilityPercent: null,
        },
        avoided: { connections: [], starSystemIds: [] },
        plannedRuns: 1,
        safetyMarginPercent: FRESH_MARGIN,
    };
}

/**
 * Lays given values over a fresh form's, group by group; a value of another kind is left out.
 *
 * @template {Record<string, any>} T
 * @param {T} fresh the fresh values
 * @param {any} given the given ones
 * @returns {T} the values
 */
function over(fresh, given) {
    const merged = /** @type {Record<string, any>} */ ({ ...fresh });
    for (const [key, value] of Object.entries(fresh)) {
        const own = given?.[key];
        if (own === undefined || own === null) continue;
        if (Array.isArray(value)) {
            if (Array.isArray(own)) merged[key] = [...own];
        } else if (value !== null && typeof value === 'object') {
            merged[key] = over(value, own);
        } else if (value === null || typeof own === typeof value) {
            merged[key] = own;
        }
    }
    return /** @type {T} */ (merged);
}

/**
 * Reads a request back, one of a job or one the browser kept.
 *
 * @param {RouteRequest | RouteDraft | null | undefined} request a request or a saved draft
 * @param {{form?: boolean}} [options] whether this is an unsubmitted form
 * @returns {RouteDraft} the draft, preserving unlimited cargo on plans without an explicit limit
 */
export function draftOf(request, { form = false } = {}) {
    const draft = over(freshDraft(), request);
    if (!form && request?.commodities && request.commodities.maxDistinctCommodities == null) {
        draft.commodities.maxDistinctCommodities = 0;
    }
    return draft;
}

/**
 * Reads the safety margin a route was planned with.
 *
 * @param {RouteRequest | null | undefined} request its request
 * @returns {number} the margin in percent, a fresh form's when the request names none
 */
export function marginOf(request) {
    return request?.safetyMarginPercent ?? FRESH_MARGIN;
}

/**
 * Whether two drafts ask for the same.
 *
 * @param {RouteDraft} one a draft
 * @param {RouteDraft} other another one
 * @returns {boolean} true when nothing differs, whatever the order inside a list of ids
 */
export function sameDraft(one, other) {
    return canonical(one) === canonical(other);
}

/**
 * Writes a draft so that equal ones read the same.
 *
 * @param {RouteDraft} draft the draft
 * @returns {string} its text
 */
function canonical(draft) {
    /** @type {(value: any) => any} */
    const plain = (value) => {
        if (Array.isArray(value)) {
            const parts = value.map(plain);
            return value.some((part) => typeof part === 'object') ? parts : parts.sort();
        }
        if (value === null || typeof value !== 'object') return value;
        return Object.fromEntries(
            Object.keys(value)
                .sort()
                .filter((key) => value[key] !== null && value[key] !== undefined)
                .map((key) => [key, plain(value[key])]),
        );
    };
    return JSON.stringify({
        ...plain(draft),
        ships: draft.ships.map((ship) => plain({ ...ship, count: ship.count ?? 1 })),
    });
}

/**
 * Counts the ships of a draft.
 *
 * @param {RouteDraft} draft the draft
 * @returns {number} the ships, each one of a type counted
 */
export function shipCount(draft) {
    return draft.ships.reduce((sum, ship) => sum + (ship.count ?? 1), 0);
}

/**
 * Chooses an objective and drops the limit of another one.
 *
 * @param {RouteDraft} draft the draft, changed in place
 * @param {Objective} objective the objective
 */
export function chooseObjective(draft, objective) {
    draft.objective = objective;
    if (objective !== 'MAX_PROFIT') draft.timeLimitMinutes = null;
    if (objective !== 'FASTEST') draft.minimumProfit = null;
}

/**
 * Switches the round trip, which leaves no end of its own.
 *
 * @param {RouteDraft} draft the draft, changed in place
 * @param {boolean} on whether the route ends at its first stop
 */
export function chooseRoundTrip(draft, on) {
    draft.roundTrip = on;
    if (on) draft.endTerminalId = null;
}

/**
 * Adds an id to a list or takes it out.
 *
 * @param {string[]} ids the list, changed in place
 * @param {string} id the id
 * @param {boolean} on whether the list holds it afterwards
 */
export function keep(ids, id, on) {
    const at = ids.indexOf(id);
    if (on && at < 0) ids.push(id);
    else if (!on && at >= 0) ids.splice(at, 1);
}

/**
 * Whether two jump connections are the same, whichever end comes first.
 *
 * @param {{ gatewayOrbitId: string, otherGatewayOrbitId: string }} one a connection
 * @param {{ gatewayOrbitId: string, otherGatewayOrbitId: string }} other another one
 * @returns {boolean} true for the same two gateways
 */
export function sameConnection(one, other) {
    return (
        (one.gatewayOrbitId === other.gatewayOrbitId &&
            one.otherGatewayOrbitId === other.otherGatewayOrbitId) ||
        (one.gatewayOrbitId === other.otherGatewayOrbitId &&
            one.otherGatewayOrbitId === other.gatewayOrbitId)
    );
}

/**
 * Finds what keeps a draft from being sent; the backend checks everything else.
 *
 * @param {RouteDraft} draft the draft
 * @returns {'ships' | 'minimumProfit' | 'locationKinds' | 'loadingModes' | 'terminals' | null} the
 *     first gap, or null for none
 */
export function firstGap(draft) {
    if (draft.ships.length === 0) return 'ships';
    if (draft.objective === 'FASTEST' && draft.minimumProfit === null) return 'minimumProfit';
    if (draft.places.locationKinds.length === 0) return 'locationKinds';
    if (draft.places.loadingModes.length === 0) return 'loadingModes';
    const named = new Set(
        [...draft.forcedTerminalIds, draft.startTerminalId, draft.endTerminalId].filter(
            (id) => id !== null && !draft.excludedTerminalIds.includes(id),
        ),
    );
    return named.size > draft.maxStops ? 'terminals' : null;
}
