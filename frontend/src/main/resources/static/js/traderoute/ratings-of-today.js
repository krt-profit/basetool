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
 * The ratings of today for all the starmap shows, so that a route and the place beside it say the same
 * (REQ-TRADE-193, REQ-TRADE-196).
 */

import { answerWithin } from '/js/traderoute/answer-time.js';
import { readOnReturn } from '/js/traderoute/flight-following.js';
import { drawOpenFlight, rateOpenFlight } from '/js/traderoute/flight-layer.js';
import { beginAsk, latestRatings } from '/js/traderoute/latest-ratings.js';
import { dangerAtKey, dangerOf } from '/js/traderoute/rating-objects.js';
import { lossOf } from '/js/traderoute/lost-answer.js';
import { ReadAgain } from '/js/traderoute/read-again.js';
import { DATA_TOPIC } from '/js/traderoute/route-live.js';
import { readRatings } from '/js/traderoute/route-reads.js';

/** @import { MapPort } from '/js/starmap/starmap-extensions.js' */
/** @import { AnswerTimers } from '/js/traderoute/answer-time.js' */
/** @import { LostRatings } from '/js/traderoute/latest-ratings.js' */
/** @import { Route } from '/js/traderoute/map-route-layer.js' */
/** @import { StopRatings } from '/js/traderoute/rating-objects.js' */

/** @typedef {NonNullable<Route['stops']>[number]} Stop */

/** What stands for the ratings of a member who may not use the route tool and while its switch is off. */
const REFUSAL = 'refused';

/**
 * How old the ratings are that a route came with.
 *
 * @typedef {object} RatingsAge
 * @property {number} asked the number of the request that brought them
 * @property {LostRatings} [lost] those the route lost since, left out for a route that keeps them
 * @property {number} [doubted] the number of the request since which a lost one may count again
 */

/**
 * Asks for the ratings.
 *
 * @param {string[]} terminalIds the terminals whose availability is read as well
 * @returns {Promise<StopRatings | typeof REFUSAL | null>} the ratings, or null without an answer
 */
async function ask(terminalIds) {
    try {
        return await readRatings(terminalIds);
    } catch (error) {
        return lossOf(error) === null ? null : REFUSAL;
    }
}

/**
 * Holds the ratings while something on the map shows them, and reads them again with new data, with a
 * report of the member, on the return to the page and while nobody answers.
 */
export class RatingsOfToday {
    /**
     * @param {MapPort} map what the map can do
     * @param {string | undefined} ownTopic the member's own room
     * @param {AnswerTimers} timers what measures the time
     */
    constructor(map, ownTopic, timers) {
        this.map = map;
        this.timers = timers;
        /**
         * The last answer, which tells what can be rated. Null before there is one and for a refused member.
         * After a failure it stays.
         */
        this.current = /** @type {StopRatings | null} */ (null);
        /** Whether the last answer refused the member and nothing happened since that could end that. */
        this.resting = false;
        /** The terminals each part of the map shows ratings of. */
        this.shown = /** @type {Map<object, string[]>} */ (new Map());
        /** The terminals of the read under way, null while none is. */
        this.reading = /** @type {Set<string> | null} */ (null);
        /** The number of the last request, so that an older answer cannot replace a newer one. */
        this.asked = 0;
        const visible = () => document.visibilityState !== 'hidden';
        this.again = new ReadAgain({ ...timers, visible }, () => void this.read());
        if (ownTopic) map.join(ownTopic, { reports: () => this.refresh() });
        const wake = () => {
            this.resting = false;
            this.refresh();
        };
        map.join(DATA_TOPIC, { data: wake });
        readOnReturn(wake);
    }

    /**
     * Begins to show ratings, or other ones than before, and reads them, unless the read under way has them.
     * What is held shows until then.
     *
     * @param {object} part the part of the map that shows them
     * @param {string[]} terminalIds the terminals whose availability it shows as well
     */
    show(part, terminalIds) {
        this.shown.set(part, terminalIds);
        const { reading } = this;
        if (reading === null || terminalIds.some((id) => !reading.has(id))) void this.read();
    }

    /**
     * Ends to show ratings.
     *
     * @param {object} part the part of the map that showed them
     */
    hide(part) {
        this.shown.delete(part);
    }

    /**
     * Reads the ratings again, and those of a flight view over the map. While neither shows them they are
     * dropped, as they may be outdated.
     */
    refresh() {
        const isFlightOpen = rateOpenFlight();
        if (this.shown.size > 0) {
            void this.read();
            return;
        }
        this.asked = 0;
        this.reading = null;
        this.current = null;
        if (!isFlightOpen) latestRatings.forget();
    }

    /**
     * Reads the ratings once more when a shown flight may have lost one that counts.
     *
     * @param {RatingsAge} age how old its ratings are
     */
    settle({ doubted = 0 }) {
        if (doubted > this.asked) void this.read();
    }

    /** Reads the ratings for all that shows them. */
    async read() {
        if (this.resting || this.shown.size === 0) return;
        const asked = beginAsk();
        this.asked = asked;
        this.reading = new Set([...this.shown.values()].flat());
        const terminalIds = [...this.reading];
        const answer = await answerWithin(ask(terminalIds), null, this.timers);
        if (asked !== this.asked) return;
        this.reading = null;
        if (answer === null) {
            this.again.ask();
            return;
        }
        this.again.rest();
        this.resting = answer === REFUSAL;
        if (answer === REFUSAL) {
            this.current = null;
            latestRatings.refuse(asked);
        } else {
            this.current = answer;
            latestRatings.take(answer, asked, terminalIds);
        }
        this.map.render();
        drawOpenFlight();
    }

    /**
     * Rates the danger of the stops of a route, all the map says of the ratings along it.
     *
     * @param {Route} route the route
     * @param {RatingsAge} age how old the ratings are that it came with
     * @returns {Route} the route with the danger that counts (REQ-TRADE-131)
     */
    along(route, { asked, lost }) {
        const dangerAt = (/** @type {Stop} */ { danger, placeId, terminalId = '' }) =>
            latestRatings.pick(
                danger,
                lost?.get(dangerAtKey(terminalId)) ?? asked,
                placeId ? dangerOf(placeId) : null,
            );
        return {
            ...route,
            stops: route.stops?.map((stop) => ({
                ...stop,
                danger: dangerAt(stop) || undefined,
            })),
        };
    }
}
