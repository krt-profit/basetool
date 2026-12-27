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

/** A stored route on the starmap: the state its address names, which follows its changes (REQ-TRADE-193). */

import { krtFetch } from '/js/kernel/krt-fetch.js';
import { beginAsk } from '/js/traderoute/latest-ratings.js';
import { lossOf } from '/js/traderoute/lost-answer.js';
import { isRouteAddress, routePageUrl, writeMapRoute } from '/js/traderoute/map-route-address.js';
import { hearRoute } from '/js/traderoute/map-route-live.js';
import { missionRoutesUrl, storedRouteUrl } from '/js/traderoute/route-address.js';
import { age } from '/js/traderoute/route-format.js';
import { routeText } from '/js/traderoute/route-text.js';

/** @import { MapPort } from '/js/starmap/starmap-extensions.js' */
/** @import { ReadNote } from '/js/starmap/starmap-notes.js' */
/** @import { MapRead } from '/js/starmap/starmap-read.js' */
/** @import { StoredRouteAddress } from '/js/traderoute/map-route-address.js' */
/** @import { OpenRoute } from '/js/traderoute/map-route.js' */
/** @import { Route } from '/js/traderoute/map-route-layer.js' */
/** @import { RatingsAge } from '/js/traderoute/latest-ratings.js' */

/**
 * What the lists of saved, unit and mission routes say alike.
 *
 * @typedef {object} RouteSummary
 * @property {string} [name] its name
 * @property {string} [snapshotAt] when its state was stored
 * @property {number} [contentVersion] the counter of that state
 * @property {{ id?: string }} [unit] the unit that keeps it
 */

/**
 * A stored route as the server hands it out.
 *
 * @typedef {object} StoredRoute
 * @property {RouteSummary} summary what its list says about it
 * @property {Route} plan the stored state
 * @property {boolean} [frozen] whether it belongs to a mission that is over, whose routes show no ratings
 */

/** @typedef {{ stored: StoredRoute, asked: number } | { lost: 'map.notFound' | 'map.off' }} RouteAnswer */

/**
 * What hears of a route that is read.
 *
 * @typedef {object} RouteEvents
 * @property {() => void} onState hears of every change
 * @property {() => void} onReady hears that it is there for the first time
 * @property {(text: string | null) => void} onLost hears why there is none, null when the member was told
 * @property {<T>(read: () => Promise<T>) => Promise<T>} whileRead runs the read the member waits for,
 *     during which the list of the route is busy
 */

/**
 * @typedef {RouteEvents & { onChanged: () => void }} StoredRouteEvents what hears of a stored route,
 *     also that others changed it
 */

/** The `data-map-retry` value that reads the route again. */
export const RETRY_ROUTE = 'route';

/** The HTTP status for a route whose address is no id. */
const NO_ID = 400;

/**
 * Tells what a refused read means for the route.
 *
 * @param {unknown} error the refusal
 * @returns {'map.notFound' | 'map.off' | null} the text for a route that is not there, or null for one to try again
 */
export function lostText(error) {
    const loss = lossOf(error);
    if (loss === 'off') return 'map.off';
    const { status } = /** @type {KrtReadError} */ (error);
    return loss !== null || status === NO_ID ? 'map.notFound' : null;
}

/**
 * Reads a stored route.
 *
 * @param {StoredRouteAddress} address the route
 * @returns {Promise<RouteAnswer>} the route, or why there is none
 */
async function readRoute(address) {
    if (!isRouteAddress(address)) return { lost: 'map.notFound' };
    const asked = beginAsk();
    try {
        const stored = await krtFetch.getJson(storedRouteUrl(address.kind, address));
        return { stored, asked };
    } catch (error) {
        const lost = lostText(error);
        if (lost === null) throw error;
        return { lost };
    }
}

/**
 * A stored route the map has open. The routes of a mission can take each other's place.
 *
 * @implements {OpenRoute}
 */
export class StoredOnMap {
    /**
     * @param {StoredRouteAddress} place the route
     * @param {MapPort} map what the map can do
     * @param {string | undefined} ownTopic the member's own room
     * @param {StoredRouteEvents} events what hears of it
     */
    constructor(place, map, ownTopic, events) {
        this.place = place;
        this.map = map;
        this.ownTopic = ownTopic;
        this.events = events;
        /** @type {StoredRoute | null} */
        this.stored = null;
        this.rated = /** @type {RatingsAge | null} */ (null);
        /** @type {(() => void) | null} */
        this.leaveRoom = null;
        this.reading = this.readingOf(place);
        /** The reading of another route of the mission, until its answer is there. */
        this.wanted = /** @type {MapRead<RouteAnswer> | null} */ (null);
        /** The routes of the mission, null for another kind. */
        this.siblings = place.kind === 'mission' ? this.readingOfSiblings(place) : null;
    }

    /** @returns {Route | null} the stored state, or null while it is not there */
    get plan() {
        return this.stored?.plan ?? null;
    }

    /** @returns {string} what the route is called */
    get name() {
        return this.stored?.summary.name ?? '';
    }

    /** @returns {string} how old the state is */
    get note() {
        return routeText('map.snapshot', age(this.stored?.summary.snapshotAt));
    }

    /** @returns {string} the page of the route */
    get page() {
        return routePageUrl(this.place);
    }

    /** @returns {Record<string, string>} the route in the address */
    get address() {
        return writeMapRoute(this.place);
    }

    /** @returns {MapRead<RouteAnswer>} the reading the member waits for: that of the chosen route, else the open one */
    get awaited() {
        return this.wanted ?? this.reading;
    }

    /** @returns {ReadNote[]} what the map says while the route is read */
    get notes() {
        const state = this.awaited.news;
        return state === null ? [] : [{ name: routeText('map.route'), retry: RETRY_ROUTE, state }];
    }

    /** @returns {ApiDto<'MissionRouteSummary'>[]} the routes of the mission, none for another kind */
    get routes() {
        return this.siblings?.answer?.routes ?? [];
    }

    /** @returns {string[]} the names of the mission's routes */
    get choices() {
        return this.routes.map(({ name = '' }) => name);
    }

    /** @returns {number} the position of the open one among them */
    get chosen() {
        return this.routes.findIndex(({ id }) => id === this.place.id);
    }

    /** @returns {'map.notFound' | 'map.off' | null} why the open route is gone, or null while it is there */
    get lost() {
        const { answer } = this.reading;
        return answer && 'lost' in answer ? answer.lost : null;
    }

    /**
     * Makes the reading of a route. The answer of one that rests is dropped.
     *
     * @param {StoredRouteAddress} place the route
     * @returns {MapRead<RouteAnswer>} its reading
     */
    readingOf(place) {
        const read = () => readRoute(place);
        /** @type {MapRead<RouteAnswer>} */
        const reading = this.map.reading(
            () => (reading === this.awaited ? this.events.whileRead(read) : read()),
            () => {
                if (reading.resting) return;
                if (reading.state === 'ready' && reading.answer) {
                    if (reading === this.wanted) this.replace(place, reading, reading.answer);
                    else this.take(reading.answer);
                }
                this.events.onState();
            },
        );
        return reading;
    }

    /**
     * Makes the reading of the routes of a mission; without them the open one stands alone.
     *
     * @param {StoredRouteAddress} place a route of the mission
     * @returns {MapRead<ApiDto<'MissionRoutesResponse'>>} their reading
     */
    readingOfSiblings({ missionId = '' }) {
        /** @type {MapRead<ApiDto<'MissionRoutesResponse'>>} */
        const reading = this.map.reading(
            () => krtFetch.getJson(missionRoutesUrl(missionId)),
            () => {
                if (!reading.resting && reading.state === 'ready') this.events.onState();
            },
        );
        return reading;
    }

    /** Reads the route, or the chosen one that is still missing, also again after a failure. */
    load() {
        this.awaited.load();
    }

    /**
     * Takes an answer about the open route over. While another one is chosen, that one decides what
     * follows the loss of the open one.
     *
     * @param {RouteAnswer} answer the answer
     */
    take(answer) {
        if ('lost' in answer) {
            if (this.wanted === null) this.events.onLost(routeText(answer.lost));
            return;
        }
        const before = this.stored;
        this.show(answer);
        if (before === null) {
            this.leaveRoom = hearRoute(
                this.map.join,
                this.place,
                answer.stored.summary.unit?.id ?? '',
                this.ownTopic,
                () => this.refresh(),
            );
            this.siblings?.load();
            this.events.onReady();
        } else if (before.summary.contentVersion !== answer.stored.summary.contentVersion) {
            this.events.onChanged();
        }
    }

    /**
     * Follows the reading of the open route and that of the chosen one. A reading that is neither rests,
     * so no answer of it is taken for one about another route.
     *
     * @param {MapRead<RouteAnswer>} open the open one
     * @param {MapRead<RouteAnswer> | null} chosen the chosen one, or null for none
     */
    follow(open, chosen) {
        for (const reading of [this.reading, this.wanted]) {
            if (reading !== open && reading !== chosen) reading?.rest();
        }
        this.reading = open;
        this.wanted = chosen;
    }

    /** Reads everything again because it may have changed. */
    refresh() {
        this.reading.again();
        this.wanted?.again();
        this.siblings?.again();
    }

    /**
     * Opens another route of the mission. The open one stays until the other is there, and gives the
     * other one up when it is chosen again.
     *
     * @param {number} index its position
     */
    choose(index) {
        const id = this.routes[index]?.id;
        if (!id) return;
        const isOpen = id === this.place.id;
        this.follow(this.reading, isOpen ? null : this.readingOf({ ...this.place, id }));
        if (this.wanted) this.load();
        else if (this.lost) this.events.onLost(routeText(this.lost));
        this.events.onState();
    }

    /**
     * Lets the chosen route take the place of the open one, which stays when only the other is gone.
     *
     * @param {StoredRouteAddress} place the chosen route
     * @param {MapRead<RouteAnswer>} reading its reading
     * @param {RouteAnswer} answer the answer
     */
    replace(place, reading, answer) {
        if ('lost' in answer) {
            this.follow(this.reading, null);
            if (this.lost) {
                this.events.onLost(routeText(this.lost));
                return;
            }
            this.map.show(routeText(answer.lost));
            this.siblings?.again();
            return;
        }
        this.follow(reading, null);
        this.place = place;
        this.show(answer);
    }

    /**
     * Shows a state of the route.
     *
     * @param {{ stored: StoredRoute, asked: number }} answer the state with the number of its request
     */
    show({ stored, asked }) {
        this.stored = stored;
        this.rated = stored.frozen ? null : { asked };
    }

    /** Stops following the route. */
    leave() {
        this.reading.rest();
        this.wanted?.rest();
        this.siblings?.rest();
        this.leaveRoom?.();
    }
}
