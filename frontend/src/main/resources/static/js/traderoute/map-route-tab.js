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
 * The computed routes a browser tab opens on the starmap (REQ-TRADE-188, REQ-TRADE-193). They live in the
 * tab, survive a reload and have no address.
 */

import { keep, readKept } from '/js/traderoute/kept-value.js';
import { mapUrl } from '/js/traderoute/map-route-address.js';
import { dangerOf } from '/js/traderoute/rating-objects.js';
import { readRatings } from '/js/traderoute/route-reads.js';
import { routeText } from '/js/traderoute/route-text.js';
import { withoutRatings } from '/js/traderoute/route-work.js';

/** @import { ReadNote } from '/js/starmap/starmap-notes.js' */
/** @import { OpenRoute } from '/js/traderoute/map-route.js' */
/** @import { Route } from '/js/traderoute/map-route-layer.js' */
/** @import { StopRatings } from '/js/traderoute/rating-objects.js' */

/**
 * The routes of a page as it shows them.
 *
 * @typedef {object} TabRoutes
 * @property {Route[]} routes the routes, edited ones as edited
 * @property {string[]} names what the page calls each of them
 * @property {number} shown the position of the shown one
 * @property {string | null} name what the stored route is called, or null for a computed one
 * @property {string} page the address of the page
 * @property {boolean} [asked] whether the member just asked for them, so that the map opens on them
 */

/** The key of the routes. */
const ROUTES_KEY = 'starmap_tab_routes';

/** Opens the storage of the tab. */
const tab = () => window.sessionStorage;

/**
 * Reads the routes of the tab.
 *
 * @returns {TabRoutes | null} the routes, or null when it has none
 */
export function readTabRoutes() {
    const kept = readKept(tab, ROUTES_KEY);
    return Array.isArray(kept?.routes) && kept.routes[kept.shown] ? kept : null;
}

/**
 * Remembers the routes of the tab, without their combined ratings (REQ-TRADE-125).
 *
 * @param {TabRoutes | null} routes the routes, or null to forget them
 */
export function keepTabRoutes(routes) {
    keep(tab, ROUTES_KEY, routes, withoutRatings);
}

/**
 * Opens routes on the map.
 *
 * @param {TabRoutes} routes the routes
 * @param {string | null} system the star system to open, or null for where the route opens by itself
 * @returns {boolean} false when the browser keeps nothing, so the map would not know them
 */
export function openOnMap(routes, system) {
    keepTabRoutes(null);
    keepTabRoutes({ ...routes, asked: true });
    if (readTabRoutes() === null) return false;
    window.location.assign(mapUrl(null, system));
    return true;
}

/**
 * Adds the danger of today to the stops of a route, all the map says of the ratings along it.
 *
 * @param {Route} route the route
 * @param {StopRatings} ratings the combined ratings
 * @returns {Route} the route
 */
function withDanger(route, ratings) {
    return {
        ...route,
        stops: route.stops?.map((stop) => ({
            ...stop,
            danger: stop.placeId ? (ratings.of(dangerOf(stop.placeId)) ?? undefined) : undefined,
        })),
    };
}

/**
 * The routes of the tab on the map.
 *
 * @implements {OpenRoute}
 */
export class TabOnMap {
    /**
     * @param {TabRoutes} kept the routes, which nobody asks for a second time
     * @param {() => void} onState hears of every change
     */
    constructor(kept, onState) {
        this.kept = { ...kept, asked: false };
        keepTabRoutes(this.kept);
        this.onState = onState;
        this.address = {};
        this.notes = /** @type {ReadNote[]} */ ([]);
        /** The combined ratings of today, null until they are read. */
        this.ratings = /** @type {StopRatings | null} */ (null);
        this.left = false;
    }

    /** @returns {Route} the shown route */
    get plan() {
        const route = this.kept.routes[this.kept.shown];
        return this.ratings ? withDanger(route, this.ratings) : route;
    }

    /** @returns {string} what it is called */
    get name() {
        return this.kept.name ?? this.plan.title ?? '';
    }

    /** @returns {string} which state it is */
    get note() {
        return routeText('map.fromPage');
    }

    /** @returns {string} the page it comes from */
    get page() {
        return this.kept.page;
    }

    /** @returns {string[]} the names of the routes */
    get choices() {
        return this.kept.names;
    }

    /** @returns {number} the position of the shown one */
    get chosen() {
        return this.kept.shown;
    }

    /**
     * Shows another route.
     *
     * @param {number} index its position
     */
    choose(index) {
        if (!this.kept.routes[index]) return;
        this.kept = { ...this.kept, shown: index };
        keepTabRoutes(this.kept);
        this.onState();
    }

    /** Reads the combined ratings of today. Without an answer the map warns of no danger. */
    async load() {
        const ratings = await readRatings().catch(() => null);
        if (ratings === null || this.left) return;
        this.ratings = ratings;
        this.onState();
    }

    /** Takes no answer any more. */
    leave() {
        this.left = true;
    }
}
