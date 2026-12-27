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

/**
 * The ratings a route came with and lost once too few members stood for them, each with the number of the
 * request that told so.
 *
 * @typedef {ReadonlyMap<string, number>} LostRatings
 */

/**
 * How old the ratings are that a route came with.
 *
 * @typedef {object} RatingsAge
 * @property {number} asked the number of the request that brought them, 0 for a route from before the page
 * @property {number} [latest] the number of the last request that brought them again, left out for the first
 * @property {LostRatings} [lost] those the route lost since, left out for a route that keeps them
 * @property {number} [doubted] the number of the request since which a lost one may count again
 */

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

/** The ratings all views of a page share. */
export class LatestRatings {
    constructor() {
        /** What stands for ratings nobody read, with the number up to which no read counts. */
        this.unread = /** @type {RatingsRead} */ ({ ratings: null, asked: 0 });
        /** The number up to which no route counts, as the member was refused the ratings by then. */
        this.refused = 0;
        /** The last read, which holds the danger of every place, the bugs of every terminal and the own reports. */
        this.last = this.unread;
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

    /** @returns {boolean} whether the page holds ratings it read */
    get isRead() {
        return this.last.ratings !== null;
    }

    /**
     * Forgets every read. The answers to reads that began before change nothing either.
     *
     * @param {number} [asked] the number up to which no read counts, that of every read so far when left out
     */
    forget(asked = beginAsk()) {
        this.unread = { ratings: null, asked };
        this.last = this.unread;
        this.sold.clear();
    }

    /**
     * Takes a refusal: forgets every read up to it and the ratings of every route asked for before it came.
     * One that was asked for before the last read changes nothing.
     *
     * @param {number} asked the number of the refused request
     */
    refuse(asked) {
        if (asked < this.last.asked) return;
        this.forget(asked);
        this.refused = beginAsk();
    }

    /**
     * Finds the last read of the availability at a terminal.
     *
     * @param {string | null | undefined} terminalId the terminal
     * @returns {RatingsRead} the read
     */
    soldAt(terminalId) {
        return this.sold.get(terminalId ?? '') ?? this.unread;
    }

    /**
     * Finds the last read that tells about an object.
     *
     * @param {RatingObject} object the object
     * @returns {RatingsRead} the read; that of an availability names its terminal
     */
    readOf(object) {
        return object.scale === 'AVAILABILITY' ? this.soldAt(object.terminalId) : this.last;
    }

    /**
     * Finds the rating of an object no route came with.
     *
     * @param {RatingObject} object the object
     * @returns {Rating} the rating of the last read, undefined where none asked for it
     */
    ratingOf(object) {
        return this.readOf(object).ratings?.of(object);
    }

    /**
     * Picks the rating that counts.
     *
     * @param {Rating} came the one a route came with
     * @param {number} routeAsked the number of the request the route answered, 0 for one from before the page
     * @param {RatingObject | null} object what is rated, null for a place nobody knows
     * @param {number} [latest] the number of the last request that brought the route
     * @returns {Rating} the rating, undefined for a route from before a refusal until the next read
     */
    pick(came, routeAsked, object, latest = routeAsked) {
        if (object === null) return came;
        const { ratings, asked } = this.readOf(object);
        if (ratings === null) return this.refused > latest ? undefined : came;
        return came === undefined || asked > routeAsked ? ratings.of(object) : came;
    }

    /**
     * Finds the member's newest report on an object.
     *
     * @param {RatingObject} object the object
     * @returns {OwnReport | null} the report, or null without one
     */
    ownOf(object) {
        return this.readOf(object).ratings?.ownOf(object) ?? null;
    }
}

/** The ratings of this page. */
export const latestRatings = new LatestRatings();
