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
 * A route on the starmap (REQ-TRADE-188 to REQ-TRADE-193): it opens the stored route the address names,
 * supplies it to the map as a layer and lists it in the panel.
 */

import { krtFetch } from '/js/kernel/krt-fetch.js';
import {
    isRouteAddress,
    readMapRoute,
    routePageUrl,
    writeMapRoute,
} from '/js/traderoute/map-route-address.js';
import { routeLayer, spotsOf } from '/js/traderoute/map-route-layer.js';
import { renderMapRoute } from '/js/traderoute/map-route-list.js';
import { hearRoute } from '/js/traderoute/map-route-live.js';
import { storedRouteUrl } from '/js/traderoute/route-address.js';
import { age } from '/js/traderoute/route-format.js';
import { keep, readKept } from '/js/traderoute/route-storage.js';
import { routeText } from '/js/traderoute/route-text.js';

/** @import { MapExtension, MapPort } from '/js/starmap/starmap-extensions.js' */
/** @import { ReadNote } from '/js/starmap/starmap-notes.js' */
/** @import { MapRead } from '/js/starmap/starmap-read.js' */
/** @import { MapRouteAddress } from '/js/traderoute/map-route-address.js' */
/** @import { Route } from '/js/traderoute/map-route-layer.js' */

/**
 * A stored route as the server hands it out.
 *
 * @typedef {object} StoredRoute
 * @property {RouteSummary} summary what its list says about it
 * @property {Route} plan the stored state
 */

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
 * The route the address names.
 *
 * @typedef {object} WantedRoute
 * @property {MapRouteAddress} address the route
 * @property {MapRead<RouteAnswer>} reading its state
 * @property {boolean} fresh whether this tab did not have it open before
 * @property {boolean} placed whether the address names an object, which decides the level
 * @property {number | undefined} version the counter of the state on screen
 * @property {(() => void) | null} leave ends hearing of its changes, or null before it is there
 */

/** @typedef {{ stored: StoredRoute } | { lost: 'map.notFound' | 'map.off' }} RouteAnswer */

/** The layer of a route; a measurement lies above it. */
const LAYER = { id: 'route', order: 50 };

/** The `data-map-retry` value that reads the route again. */
const RETRY_ROUTE = 'route';

/** The key of the route this tab has open. */
const OPEN_KEY = 'starmap_route';

/** The refusal of the route tool while its switch is off. */
const SWITCHED_OFF = 'TRADE_ROUTES_DISABLED';

/** The answers to a route that is no id, that the member may not read and that does not exist. */
const LOST = [400, 403, 404];

/** Opens the storage of the tab. */
const tab = () => window.sessionStorage;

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
 * The route the map shows.
 *
 * @implements {MapExtension}
 */
export class MapRoute {
    /**
     * @param {{ section: HTMLElement, title: HTMLElement, body: HTMLElement }} parts the elements
     * @param {MapPort} map what the map can do
     */
    constructor(parts, map) {
        this.parts = parts;
        this.map = map;
        /** @type {WantedRoute | null} */
        this.wanted = null;
        /** Whether the map still has to go to the level the route opens on. */
        this.entering = false;
        map.addLayer({
            id: LAYER.id,
            name: routeText('map.title'),
            order: LAYER.order,
            on: true,
            fixed: true,
            supply: (model) =>
                this.stored ? routeLayer(this.stored.plan, model, map.measuring()) : {},
        });
        parts.body.addEventListener('click', (event) => this.act(event));
    }

    /** @returns {StoredRoute | null} the open route, or null while none is there */
    get stored() {
        const answer = this.wanted?.reading.answer ?? null;
        return answer !== null && 'stored' in answer ? answer.stored : null;
    }

    /** @returns {Record<string, string>} the route in the address */
    get address() {
        return writeMapRoute(this.wanted?.address ?? null);
    }

    /** @returns {string | null} the route in one line, for the grip of the sheet */
    get heading() {
        return this.stored ? `${routeText('map.title')} · ${this.stored.summary.name}` : null;
    }

    /** @returns {ReadNote[]} what the map says while the route is read */
    get notes() {
        const state = this.wanted?.reading.news ?? null;
        return state === null ? [] : [{ name: routeText('map.route'), retry: RETRY_ROUTE, state }];
    }

    /**
     * Opens the route of an address. One this tab already had open leaves level and measurement alone.
     *
     * @param {URLSearchParams} params the query
     */
    arrive(params) {
        const address = readMapRoute(params);
        const name = JSON.stringify(writeMapRoute(address));
        if (address !== null && name === JSON.stringify(this.address)) return;
        this.drop();
        if (address === null) {
            keep(tab, OPEN_KEY, null);
            return;
        }
        /** @type {MapRead<RouteAnswer>} */
        const reading = this.map.reading(
            () => readRoute(address),
            () => {
                if (this.wanted?.reading !== reading) return;
                if (reading.state === 'ready') this.take(this.wanted);
                this.map.render();
            },
        );
        this.wanted = {
            address,
            reading,
            fresh: readKept(tab, OPEN_KEY) !== name,
            placed: params.has('object'),
            version: undefined,
            leave: null,
        };
        reading.load();
    }

    /**
     * Takes an answer over. The first one opens the route, a later one follows a change.
     *
     * @param {WantedRoute} wanted the route
     */
    take(wanted) {
        const { answer } = wanted.reading;
        if (answer === null) return;
        if ('lost' in answer) {
            this.forget();
            this.map.show(routeText(answer.lost));
            return;
        }
        const { contentVersion, unit } = answer.stored.summary;
        const before = wanted.version;
        wanted.version = contentVersion;
        if (wanted.leave !== null) {
            if (before !== contentVersion) this.map.say(routeText('map.changed'));
            return;
        }
        wanted.leave = hearRoute(
            this.map.join,
            wanted.address,
            unit?.id ?? '',
            this.parts.section.dataset.liveSyncTopic,
            () => wanted.reading.again(),
        );
        keep(tab, OPEN_KEY, JSON.stringify(this.address));
        this.entering = wanted.fresh && !wanted.placed;
        if (wanted.fresh && this.map.measuring()) this.map.endMeasuring();
    }

    /** Takes the route off the map. */
    drop() {
        this.wanted?.reading.rest();
        this.wanted?.leave?.();
        this.wanted = null;
        this.entering = false;
    }

    /** Takes the route off the map and forgets that the tab had it open. */
    forget() {
        this.drop();
        keep(tab, OPEN_KEY, null);
    }

    /** Closes the route; level, selection, filters and layers stay. */
    close() {
        this.forget();
        this.map.render();
        this.map.focus();
        this.map.say(routeText('map.closed'));
    }

    /**
     * Reads the route again after a failure.
     *
     * @param {string} what the `data-map-retry` value
     * @returns {boolean} whether it is the one of the route
     */
    retry(what) {
        if (what !== RETRY_ROUTE) return false;
        this.wanted?.reading.load();
        return true;
    }

    /** Leaves the member where they went by themselves. */
    moved() {
        this.entering = false;
    }

    /** Goes to the star system of the route, or to the overview when it crosses systems. */
    enter() {
        if (!this.entering || !this.stored) return;
        const { plan } = this.stored;
        const { model } = this.map;
        const spots = spotsOf(plan, model);
        if (spots.includes(null) && !this.map.complete()) return;
        this.entering = false;
        const systems = new Set(
            spots.flatMap((spot) => (spot ? [model.objects.get(spot.on)?.systemId] : [])),
        );
        const names = new Set((plan.stops ?? []).map(({ starSystemName }) => starSystemName));
        const [only = null] = systems;
        this.map.enter(systems.size === 1 && names.size === 1 ? only : null);
    }

    /** Renders the route, which gives way to a measurement. */
    render() {
        const { section, title, body } = this.parts;
        const { stored, wanted } = this;
        section.hidden = !stored || this.map.measuring();
        if (!stored || !wanted) return;
        title.textContent = `${routeText('map.title')} · ${stored.summary.name}`;
        this.map.write(
            body,
            renderMapRoute({
                route: stored.plan,
                spots: spotsOf(stored.plan, this.map.model),
                complete: this.map.complete(),
                age: routeText('map.snapshot', age(stored.summary.snapshotAt)),
                page: routePageUrl(wanted.address),
            }),
        );
        this.enter();
    }

    /**
     * Does what a tapped control of the list says.
     *
     * @param {Event} event the click
     */
    act(event) {
        const control = /** @type {Element} */ (event.target).closest('button');
        if (!control || !this.stored) return;
        const { mapRouteStop, mapRouteClose } = control.dataset;
        if (mapRouteClose !== undefined) {
            this.close();
            return;
        }
        const spot = spotsOf(this.stored.plan, this.map.model)[Number(mapRouteStop)];
        if (spot?.exact) this.map.open(spot.on);
        else if (spot) this.map.look(spot.on);
    }
}
