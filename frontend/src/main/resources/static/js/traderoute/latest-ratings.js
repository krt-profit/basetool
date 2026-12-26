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
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 */

/**
 * The combined ratings the page read last. Of them and those a route came with the ones asked for last
 * count, a missing rating as much as a shown one (REQ-TRADE-131).
 */

/** @import { OwnReport, RatingAggregate, RatingObject, StopRatings } from '/js/traderoute/rating-objects.js' */

/** @typedef {RatingAggregate | null | undefined} Rating none when too few members reported, undefined while unread */
/** @typedef {{ ratings: StopRatings | null, asked: number }} RatingsRead ratings with the number of their request */

/** How many requests for something with ratings began on this page. */
let begun = 0;

/**
 * Numbers a request for something with ratings, which is about to begin.
 *
 * @returns {number} its number, higher than that of every request before it
 */
export function beginAsk() {
    begun += 1;
    return begun;
}

/** What stands for the ratings of a terminal nobody read. */
const UNREAD = /** @type {RatingsRead} */ ({ ratings: null, asked: 0 });

/** The ratings all views of a page share. */
export class LatestRatings {
    constructor() {
        /** The last read, which holds the danger of every place, the bugs of every terminal and the own reports. */
        this.last = UNREAD;
        /** The last read that holds the availability at each terminal. */
        this.sold = /** @type {Map<string, RatingsRead>} */ (new Map());
    }

    /**
     * Takes an answer. One that was asked for before the ratings it holds were read changes nothing.
     *
     * @param {StopRatings} ratings the answer
     * @param {number} asked the number of its request
     * @param {string[]} terminalIds the terminals whose availability it holds
     */
    take(ratings, asked, terminalIds) {
        const read = { ratings, asked };
        if (asked > this.last.asked) this.last = read;
        for (const id of terminalIds) {
            if (asked > this.soldAt(id).asked) this.sold.set(id, read);
        }
    }

    /**
     * Finds the last read of the availability at a terminal.
     *
     * @param {string | null | undefined} terminalId the terminal
     * @returns {RatingsRead} the read
     */
    soldAt(terminalId) {
        return this.sold.get(terminalId ?? '') ?? UNREAD;
    }

    /**
     * Picks the rating that counts.
     *
     * @param {Rating} came the one a route came with
     * @param {number} routeAsked the number of the request the route answered, 0 for one from before the page
     * @param {RatingObject | null} object what is rated, null for a place nobody knows
     * @returns {Rating} the rating
     */
    pick(came, routeAsked, object) {
        if (object === null) return came;
        const read = object.scale === 'AVAILABILITY' ? this.soldAt(object.terminalId) : this.last;
        if (read.ratings === null) return came;
        return came === undefined || read.asked > routeAsked ? read.ratings.of(object) : came;
    }

    /**
     * Finds the member's newest report on an object.
     *
     * @param {RatingObject} object the object
     * @returns {OwnReport | null} the report, or null without one
     */
    ownOf(object) {
        return this.last.ratings?.ownOf(object) ?? null;
    }
}

/** The ratings of this page. */
export const latestRatings = new LatestRatings();
