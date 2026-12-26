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
import { isRouteAddress, routePageUrl, writeMapRoute } from '/js/traderoute/map-route-address.js';
import { hearRoute } from '/js/traderoute/map-route-live.js';
import { missionRoutesUrl, storedRouteUrl } from '/js/traderoute/route-address.js';
import { age } from '/js/traderoute/route-format.js';
import { routeText } from '/js/traderoute/route-text.js';

/** @import { MapPort } from '/js/starmap/starmap-extensions.js' */
/** @import { ReadNote } from '/js/starmap/starmap-notes.js' */
/** @import { MapRead } from '/js/starmap/starmap-read.js' */
/** @import { MapRouteAddress } from '/js/traderoute/map-route-address.js' */
/** @import { OpenRoute } from '/js/traderoute/map-route.js' */
/** @import { Route } from '/js/traderoute/map-route-layer.js' */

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
 */

/** @typedef {{ stored: StoredRoute } | { lost: 'map.notFound' | 'map.off' }} RouteAnswer */

/**
 * What hears of the route.
 *
 * @typedef {object} StoredRouteEvents
 * @property {() => void} onState hears of every change
 * @property {() => void} onReady hears that it is there for the first time
 * @property {(text: string) => void} onLost hears why there is none
 * @property {() => void} onChanged hears that others changed it
 */

/** The `data-map-retry` value that reads the route again. */
export const RETRY_ROUTE = 'route';

/** The refusal of the route tool while its switch is off. */
const SWITCHED_OFF = 'TRADE_ROUTES_DISABLED';

/** The answers to a route that is no id, that the member may not read and that does not exist. */
const LOST = [400, 403, 404];

/**
 * Reads a stored route.
 *
 * @param {MapRouteAddress} address the route
 * @returns {Promise<RouteAnswer>} the route, or why there is none
 */
async function readRoute(address) {
    if (!isRouteAddress(address)) return { lost: 'map.notFound' };
    try {
        return { stored: await krtFetch.getJson(storedRouteUrl(address.kind, address)) };
    } catch (error) {
        const { status, problem } = /** @type {KrtReadError} */ (error);
        const code = /** @type {{ code?: string } | null} */ (problem)?.code;
        if (code === SWITCHED_OFF) return { lost: 'map.off' };
        if (LOST.includes(status)) return { lost: 'map.notFound' };
        throw error;
    }
}

/**
 * A stored route the map has open. The routes of a mission can take each other's place.
 *
 * @implements {OpenRoute}
 */
export class StoredOnMap {
    /**
     * @param {MapRouteAddress} place the route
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
        /** The id of the route in `stored`. */
        this.shownId = '';
        /** The routes of the mission, empty for another kind. */
        this.siblings = /** @type {ApiDto<'MissionRouteSummary'>[]} */ ([]);
        /** @type {(() => void) | null} */
        this.leaveRoom = null;
        this.reading = this.readingOf(place);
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

    /** @returns {ReadNote[]} what the map says while the route is read */
    get notes() {
        const state = this.reading.news;
        return state === null ? [] : [{ name: routeText('map.route'), retry: RETRY_ROUTE, state }];
    }

    /** @returns {string[]} the names of the mission's routes */
    get choices() {
        return this.siblings.map(({ name = '' }) => name);
    }

    /** @returns {number} the position of the open one among them */
    get chosen() {
        return this.siblings.findIndex(({ id }) => id === this.place.id);
    }

    /**
     * Makes the reading of a route.
     *
     * @param {MapRouteAddress} place the route
     * @returns {MapRead<RouteAnswer>} its reading
     */
    readingOf(place) {
        /** @type {MapRead<RouteAnswer>} */
        const reading = this.map.reading(
            () => readRoute(place),
            () => {
                if (this.reading !== reading) return;
                if (reading.state === 'ready' && reading.answer) this.take(reading.answer);
                this.events.onState();
            },
        );
        return reading;
    }

    /** Reads the route, also again after a failure. */
    load() {
        this.reading.load();
    }

    /**
     * Takes an answer over.
     *
     * @param {RouteAnswer} answer the answer
     */
    take(answer) {
        if ('lost' in answer) {
            this.events.onLost(routeText(answer.lost));
            return;
        }
        const before = this.stored;
        const same = this.shownId === this.place.id;
        this.stored = answer.stored;
        this.shownId = this.place.id;
        if (before === null) {
            this.leaveRoom = hearRoute(
                this.map.join,
                this.place,
                answer.stored.summary.unit?.id ?? '',
                this.ownTopic,
                () => this.refresh(),
            );
            void this.readSiblings();
            this.events.onReady();
        } else if (same && before.summary.contentVersion !== answer.stored.summary.contentVersion) {
            this.events.onChanged();
        }
    }

    /** Reads everything again because it may have changed. */
    refresh() {
        this.reading.again();
        void this.readSiblings();
    }

    /** Reads the routes of the mission; without them the open one stands alone. */
    async readSiblings() {
        const { kind, missionId = '' } = this.place;
        if (kind !== 'mission') return;
        try {
            const { routes = [] } = await krtFetch.getJson(missionRoutesUrl(missionId));
            this.siblings = routes;
        } catch (_ignored) {
            return;
        }
        this.events.onState();
    }

    /**
     * Opens another route of the mission. The open one stays until the other is there.
     *
     * @param {number} index its position
     */
    choose(index) {
        const id = this.siblings[index]?.id;
        if (!id || id === this.place.id) return;
        this.reading.rest();
        this.place = { ...this.place, id };
        this.reading = this.readingOf(this.place);
        this.load();
    }

    /** Stops following the route. */
    leave() {
        this.reading.rest();
        this.leaveRoom?.();
    }
}
