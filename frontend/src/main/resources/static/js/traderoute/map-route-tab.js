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

import { mapUrl } from '/js/traderoute/map-route-address.js';
import { keep, readKept } from '/js/traderoute/route-storage.js';
import { routeText } from '/js/traderoute/route-text.js';

/** @import { ReadNote } from '/js/starmap/starmap-notes.js' */
/** @import { OpenRoute } from '/js/traderoute/map-route.js' */
/** @import { Route } from '/js/traderoute/map-route-layer.js' */

/**
 * The routes of a page as it shows them.
 *
 * @typedef {object} TabRoutes
 * @property {Route[]} routes the routes, edited ones as edited
 * @property {string[]} names what the page calls each of them
 * @property {number} shown the position of the shown one
 * @property {string | null} name what the stored route is called, or null for a computed one
 * @property {string} page the address of the page
 */

/** The key of the routes. */
const ROUTES_KEY = 'starmap_tab_routes';

/** The key of what this tab has open on the map, which decides whether an opening is a new one. */
const OPEN_KEY = 'starmap_route';

/** Opens the storage of the tab. */
const tab = () => window.sessionStorage;

/**
 * Remembers what the tab has open.
 *
 * @param {string | null} name its name, or null for nothing
 * @returns {boolean} whether the tab had something else open before
 */
export function noteOpen(name) {
    const before = readKept(tab, OPEN_KEY);
    if (before !== name) keep(tab, OPEN_KEY, name);
    return before !== name;
}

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
 * Remembers the routes of the tab.
 *
 * @param {TabRoutes | null} routes the routes, or null to forget them
 */
export function keepTabRoutes(routes) {
    keep(tab, ROUTES_KEY, routes);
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
    keepTabRoutes(routes);
    if (readTabRoutes() === null) return false;
    noteOpen(null);
    window.location.assign(mapUrl(null, system));
    return true;
}

/**
 * The routes of the tab on the map.
 *
 * @implements {OpenRoute}
 */
export class TabOnMap {
    /**
     * @param {TabRoutes} kept the routes
     * @param {() => void} onState hears of every change
     */
    constructor(kept, onState) {
        this.kept = kept;
        this.onState = onState;
        this.address = {};
        this.notes = /** @type {ReadNote[]} */ ([]);
    }

    /** @returns {Route} the shown route */
    get plan() {
        return this.kept.routes[this.kept.shown];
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

    /** Has nothing to read. */
    load() {}

    /** Has nothing to leave. */
    leave() {}
}
