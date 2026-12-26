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
import { dangerOf } from '/js/traderoute/rating-objects.js';
import { ReadAgain } from '/js/traderoute/read-again.js';
import { DATA_TOPIC } from '/js/traderoute/route-live.js';
import { readRatings } from '/js/traderoute/route-reads.js';

/** @import { MapPort } from '/js/starmap/starmap-extensions.js' */
/** @import { AnswerTimers } from '/js/traderoute/answer-time.js' */
/** @import { Route } from '/js/traderoute/map-route-layer.js' */
/** @import { StopRatings } from '/js/traderoute/rating-objects.js' */

/** The answers to a member who may not use the route tool and while its switch is off. */
const REFUSED = [403, 404];

/** What stands for the ratings of a refused member. */
const REFUSAL = 'refused';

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
        const { status } = /** @type {KrtReadError} */ (error);
        return REFUSED.includes(status) ? REFUSAL : null;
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
        /** The ratings, null before they are read and for a refused member. After a failure they stay. */
        this.current = /** @type {StopRatings | null} */ (null);
        this.refused = false;
        /** Whether an answer stands behind that, even one that refused the member. */
        this.isAnswered = false;
        /** The terminals each part of the map shows ratings of. */
        this.shown = /** @type {Map<object, string[]>} */ (new Map());
        /** The terminals of the read under way, null while none is. */
        this.reading = /** @type {Set<string> | null} */ (null);
        /** Counts the reads, so that an older answer cannot replace a newer one. */
        this.turn = 0;
        const visible = () => document.visibilityState !== 'hidden';
        this.again = new ReadAgain({ ...timers, visible }, () => void this.read());
        if (ownTopic) map.join(ownTopic, { reports: () => this.refresh() });
        map.join(DATA_TOPIC, {
            data: () => {
                this.refused = false;
                this.refresh();
            },
        });
        readOnReturn(() => this.refresh());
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

    /** Reads the ratings again. While nothing shows them they are dropped, as they may be outdated. */
    refresh() {
        if (this.shown.size > 0) {
            void this.read();
            return;
        }
        this.turn += 1;
        this.reading = null;
        this.current = null;
        this.isAnswered = false;
    }

    /** Reads the ratings for all that shows them. */
    async read() {
        if (this.refused || this.shown.size === 0) return;
        this.turn += 1;
        const { turn } = this;
        const asked = new Set([...this.shown.values()].flat());
        this.reading = asked;
        const answer = await answerWithin(ask([...asked]), null, this.timers);
        if (turn !== this.turn) return;
        this.reading = null;
        if (answer === null) {
            this.again.ask();
            return;
        }
        this.again.rest();
        this.isAnswered = true;
        this.refused = answer === REFUSAL;
        this.current = answer === REFUSAL ? null : answer;
        this.map.render();
    }

    /**
     * Rates the danger of the stops of a route, all the map says of the ratings along it.
     *
     * @param {Route} route the route
     * @returns {Route} the route with the danger of today, none for a refused member, or as it came before
     *     anybody answered
     */
    along(route) {
        const { current } = this;
        if (!this.isAnswered) return route;
        const dangerAt = (/** @type {string | null | undefined} */ placeId) =>
            (placeId && current?.of(dangerOf(placeId))) || undefined;
        return {
            ...route,
            stops: route.stops?.map((stop) => ({ ...stop, danger: dangerAt(stop.placeId) })),
        };
    }
}
