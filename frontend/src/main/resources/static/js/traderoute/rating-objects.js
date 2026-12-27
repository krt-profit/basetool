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

import { addressPart } from '/js/traderoute/route-address.js';

/** What members rate: places, terminals and commodities on one side of a terminal (REQ-TRADE-115). */

/** @typedef {ApiDto<'RatingObject'>} RatingObject */
/** @typedef {ApiDto<'RatingAggregate'>} RatingAggregate */
/** @typedef {ApiDto<'RatingShare'>} RatingShare */
/** @typedef {{ key: string, rating: RatingAggregate | null | undefined }} KeyedRating */
/** @typedef {ApiDto<'OwnLatestRating'>} OwnReport */
/** @typedef {ApiDto<'TerminalChoice'>} TerminalChoice */
/** @typedef {NonNullable<RatingObject['scale']>} RatingScale */
/** @typedef {NonNullable<RatingObject['side']>} TradeSide */

/**
 * A place with its commodity terminals. A terminal without a linked place is one of its own.
 *
 * @typedef {object} RatedPlace
 * @property {string} key the id of the place, or of the terminal without one
 * @property {string | null} placeId the starmap object, or null for an unlinked terminal
 * @property {string} name its name
 * @property {TerminalChoice['locationKind']} kind the kind of place
 * @property {string | null} bodyName its moon or planet
 * @property {string | null} systemId its star system
 * @property {string | null} systemName that system's name
 * @property {boolean | null} armistice whether it is an armistice zone, null when nobody knows
 * @property {boolean | null} monitored whether it is monitored, null when nobody knows
 * @property {TerminalChoice[]} terminals its terminals
 */

/** The values of each scale in their order (REQ-TRADE-115). */
export const STEPS = /** @type {const} */ ({
    DANGER: [1, 2, 3, 4, 5],
    BUGS: [1, 2, 3, 4, 5],
    AVAILABILITY: [100, 50, 0],
});

/**
 * Tells whether a rating is worse than a limit allows.
 *
 * @param {RatingAggregate | null | undefined} rating the mean, none while too few members reported
 * @param {number | null | undefined} most the highest mean that is allowed, none without a limit
 * @returns {boolean} true for a mean above the limit
 */
export function isAbove(rating, most) {
    return (rating?.value ?? 0) > (most ?? Infinity);
}

/**
 * Names the danger of a place.
 *
 * @param {string} placeId the place
 * @returns {RatingObject} the object
 */
export function dangerOf(placeId) {
    return { scale: 'DANGER', placeId };
}

/**
 * Names the bugs of a terminal.
 *
 * @param {string} terminalId the terminal
 * @returns {RatingObject} the object
 */
export function bugsOf(terminalId) {
    return { scale: 'BUGS', terminalId };
}

/**
 * Names the availability of a commodity.
 *
 * @param {string} terminalId the terminal
 * @param {string} commodityId the commodity
 * @param {TradeSide} side the terminal's side
 * @returns {RatingObject} the object
 */
export function availabilityOf(terminalId, commodityId, side) {
    return { scale: 'AVAILABILITY', terminalId, commodityId, side };
}

/**
 * Names an object for a list.
 *
 * @param {Partial<RatingObject>} object the object
 * @returns {string} the name, the same for the same object
 */
export function objectKey({ scale, placeId, terminalId, commodityId, side }) {
    return [scale, placeId, terminalId, commodityId, side].map((part) => part ?? '').join(':');
}

/**
 * Names the danger at a terminal.
 *
 * @param {string} terminalId the terminal
 * @returns {string} the name
 */
export function dangerAtKey(terminalId) {
    return objectKey({ scale: 'DANGER', terminalId });
}

/**
 * Lists the combined ratings a stop carries. A stop does not name its place, so its danger has the name of
 * the terminal.
 *
 * @param {ApiDto<'TradeRouteStop'>} stop the stop
 * @returns {KeyedRating[]} the ratings, each with the name lost ratings have
 */
export function ratingsAt({ terminalId = '', danger, bugs, trades = [] }) {
    return [
        { key: dangerAtKey(terminalId), rating: danger },
        { key: objectKey(bugsOf(terminalId)), rating: bugs },
        ...trades.map(({ commodityId = '', side = 'PURCHASE', availability }) => ({
            key: objectKey(availabilityOf(terminalId, commodityId, side)),
            rating: availability,
        })),
    ];
}

/** The aggregates of one data version beside the member's own newest reports. */
export class StopRatings {
    /** @param {ApiDto<'StopRatings'>} ratings what the backend shows */
    constructor({
        ratings = [],
        own = [],
        reportable = [],
        places = [],
        rules = [],
        terminals = [],
        minimumMembers = 0,
        distributionMembers = 0,
    }) {
        this.aggregates = ratings;
        this.byKey = new Map(ratings.map((rating) => [objectKey(rating.object ?? {}), rating]));
        this.ownByKey = /** @type {Map<string, OwnReport>} */ (new Map());
        for (const report of own) {
            const key = objectKey(report.object ?? {});
            if (!this.ownByKey.has(key)) this.ownByKey.set(key, report);
        }
        this.reportable = reportable;
        this.places = new Set(places);
        this.terminals = new Set(terminals);
        this.rules = rules;
        this.minimumMembers = minimumMembers;
        this.distributionMembers = distributionMembers;
    }

    /**
     * Finds what all members say about an object.
     *
     * @param {RatingObject} object the object
     * @returns {RatingAggregate | null} the aggregate, or null below the minimum of members, which
     *     holds for no report at all as well (REQ-TRADE-125)
     */
    of(object) {
        return this.byKey.get(objectKey(object)) ?? null;
    }

    /**
     * Finds the member's newest report on an object.
     *
     * @param {RatingObject} object the object
     * @returns {OwnReport | null} the report, or null without one
     */
    ownOf(object) {
        return this.ownByKey.get(objectKey(object)) ?? null;
    }

    /**
     * Whether members can rate the danger of an object of the starmap (REQ-TRADE-116).
     *
     * @param {string} id the object
     * @returns {boolean} true for the place of a terminal
     */
    isPlace(id) {
        return this.places.has(id);
    }

    /**
     * Whether members can rate a terminal these ratings were read for.
     *
     * @param {string} id the terminal
     * @returns {boolean} true for one the route tool knows
     */
    isTerminal(id) {
        return this.terminals.has(id);
    }

    /**
     * Lists what members can report as available at a terminal.
     *
     * @param {string | undefined} terminalId the terminal
     * @returns {RatingObject[]} the commodity sides it trades
     */
    tradedAt(terminalId) {
        return this.reportable.filter((object) => object.terminalId === terminalId);
    }
}

/**
 * Groups terminals by their place (REQ-TRADE-116, REQ-TRADE-129).
 *
 * @param {TerminalChoice[]} terminals the terminals
 * @returns {RatedPlace[]} the places in the order of their first terminal
 */
export function placesOf(terminals) {
    /** @type {Map<string, RatedPlace>} */
    const places = new Map();
    for (const terminal of terminals) {
        const key = placeKey(terminal);
        const place = places.get(key);
        if (place) {
            place.terminals.push(terminal);
            continue;
        }
        places.set(key, {
            key,
            placeId: terminal.placeId ?? null,
            name: terminal.placeName ?? terminal.name ?? '',
            kind: terminal.locationKind,
            bodyName: terminal.bodyName ?? null,
            systemId: terminal.starSystemId ?? null,
            systemName: terminal.starSystemName ?? null,
            armistice: terminal.armistice ?? null,
            monitored: terminal.monitored ?? null,
            terminals: [terminal],
        });
    }
    return [...places.values()];
}

/**
 * Names the page of a terminal's place.
 *
 * @param {Pick<TerminalChoice, 'id' | 'placeId'>} terminal the terminal
 * @returns {string} the id of the place, or of the terminal without one
 */
function placeKey({ id, placeId }) {
    return placeId ?? /** @type {string} */ (id);
}

/**
 * Finds the page of a terminal's place.
 *
 * @param {Pick<TerminalChoice, 'id' | 'placeId'>} terminal the terminal
 * @returns {string} its address
 */
export function placeAddress(terminal) {
    return `/trade-routes/ratings/places/${addressPart(placeKey(terminal))}`;
}

/**
 * Finds what a place is sorted by.
 *
 * @param {RatedPlace} place the place
 * @param {string} column the column
 * @param {StopRatings} ratings the aggregates
 * @returns {string | number | null} the name, the danger or the worst bug rating of its terminals;
 *     null where too few members reported, or nobody
 */
export function sortValue({ name, placeId, terminals }, column, ratings) {
    if (column === 'danger') {
        return (placeId && ratings.of(dangerOf(placeId))?.value) || null;
    }
    if (column === 'bugs') {
        const values = terminals.map(({ id = '' }) => ratings.of(bugsOf(id))?.value ?? 0);
        return Math.max(...values) || null;
    }
    return name;
}

/**
 * Picks the places a member wants to see.
 *
 * @param {RatedPlace[]} places the places
 * @param {{ systems: Set<string>, kinds: Set<string> }} wanted the star systems and kinds, each
 *     empty for all
 * @returns {RatedPlace[]} the places
 */
export function shownPlaces(places, { systems, kinds }) {
    return places.filter(
        ({ systemId, kind }) =>
            (systems.size === 0 || systems.has(systemId ?? '')) &&
            (kinds.size === 0 || kinds.has(kind ?? '')),
    );
}
