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
 * A route on the starmap (REQ-TRADE-188 to REQ-TRADE-193): it opens the stored route the address names or
 * the computed ones of the tab, supplies the shown one to the map as a layer and lists it in the panel.
 */

import { FlightOnMap } from '/js/traderoute/map-flight.js';
import { isFlight, readMapRoute, writeMapRoute } from '/js/traderoute/map-route-address.js';
import { hasBegun, markBegun } from '/js/traderoute/map-route-entry.js';
import { routeLayer, spotsOf } from '/js/traderoute/map-route-layer.js';
import { renderMapRoute } from '/js/traderoute/map-route-list.js';
import { ActionsRoom } from '/js/traderoute/map-route-room.js';
import { RETRY_ROUTE, StoredOnMap } from '/js/traderoute/map-route-stored.js';
import { keepTabRoutes, readTabRoutes, TabOnMap } from '/js/traderoute/map-route-tab.js';
import { routeText } from '/js/traderoute/route-text.js';

/** @import { MapExtension, MapPort } from '/js/starmap/starmap-extensions.js' */
/** @import { ReadNote } from '/js/starmap/starmap-notes.js' */
/** @import { RouteChoice } from '/js/traderoute/map-route-list.js' */
/** @import { Flight } from '/js/traderoute/flight-state.js' */
/** @import { MapFlightPorts } from '/js/traderoute/map-flight.js' */
/** @import { StoredRouteEvents } from '/js/traderoute/map-route-stored.js' */
/** @import { FlightAddress, StoredRouteAddress } from '/js/traderoute/map-route-address.js' */
/** @import { Route } from '/js/traderoute/map-route-layer.js' */
/** @import { RatingsAge } from '/js/traderoute/latest-ratings.js' */
/** @import { RatingsOfToday } from '/js/traderoute/ratings-of-today.js' */

/**
 * A route the map has open, wherever it comes from.
 *
 * @typedef {object} OpenRoute
 * @property {Route | null} plan the shown state, or null while it is not there
 * @property {RatingsAge | null} rated how old the ratings are that it came with, null for one that shows
 *     none (REQ-TRADE-197)
 * @property {string} name what it is called
 * @property {string} note which state it is
 * @property {string | null} page the page it leads back to, null for a flight that is over
 * @property {Record<string, string>} address what stands for it in the address
 * @property {boolean} isBusy whether the member waits for an answer about it
 * @property {ReadNote[]} notes what the map says while it is read
 * @property {RouteChoice[]} choices the routes that can take its place, itself among them
 * @property {string} chosen its key among them
 * @property {(key: string) => void} choose shows another of them
 * @property {number | null} [step] the step of a running flight, left out for a route nobody flies
 * @property {KrtHtml | null} [controls] the buttons that step the flight and what there is to say about
 *     the last step, null without either
 * @property {Flight | null} [flight] the running flight, left out for a route nobody flies
 * @property {(what: string, seen: Flight) => unknown} [act] does what such a button says about the
 *     flight it was drawn for
 * @property {() => void} load reads it, also again
 * @property {() => void} leave stops following it
 */

/**
 * The flights the map can open.
 *
 * @typedef {object} MapFlights
 * @property {(place: FlightAddress) => MapFlightPorts} of prepares what one works with
 * @property {() => void} cancelView cancels an opening of a flight view that is under way
 * @property {() => void} closeView closes the flight view, also one that is opening
 */

/** The layer of a route; a measurement lies above it. */
const LAYER = { id: 'route', order: 50 };

/**
 * The route the map shows.
 *
 * @implements {MapExtension}
 */
export class MapRoute {
    /**
     * @param {{ section: HTMLElement, title: HTMLElement, body: HTMLElement }} parts the elements
     * @param {MapPort} map what the map can do
     * @param {MapFlights} flights the flights it can open
     * @param {RatingsOfToday} ratings the ratings of today
     */
    constructor(parts, map, flights, ratings) {
        this.parts = parts;
        this.map = map;
        this.flights = flights;
        this.ratings = ratings;
        this.room = new ActionsRoom(parts.section, parts.body, (before) => this.keep(before));
        /** @type {OpenRoute | null} */
        this.opened = null;
        /** The step the list was last in view with, null for a route nobody flies. */
        this.step = /** @type {number | null} */ (null);
        /** The flight as the list shows it, which its buttons are about. */
        this.drawn = /** @type {Flight | null} */ (null);
        /** Whether the map reads the ratings of today for the route. */
        this.isRated = false;
        /** Whether the map still has to go to the level the route opens on. */
        this.entering = false;
        /** Whether the opening of the route ends the measurement that runs. */
        this.ending = false;
        map.addLayer({
            id: LAYER.id,
            name: routeText('map.title'),
            order: LAYER.order,
            on: true,
            fixed: true,
            supply: (model) =>
                this.plan ? routeLayer(this.plan, model, map.measuring(), this.opened?.step) : {},
        });
        parts.body.addEventListener('click', (event) => this.act(event));
    }

    /**
     * @returns {Route | null} the shown route with the danger of today where it shows ratings, or null
     *     while none is there
     */
    get plan() {
        const { plan = null, rated = null } = this.opened ?? {};
        return plan && rated ? this.ratings.along(plan, rated) : plan;
    }

    /** @returns {Record<string, string>} the route in the address */
    get address() {
        return this.opened?.address ?? {};
    }

    /** @returns {string | null} the route in one line, for the grip of the sheet */
    get heading() {
        return this.plan ? `${routeText('map.title')} · ${this.opened?.name}` : null;
    }

    /** @returns {ReadNote[]} what the map says while the route is read */
    get notes() {
        return this.opened?.notes ?? [];
    }

    /**
     * Opens the route of an address, else the routes of the tab.
     *
     * @param {URLSearchParams} params the query
     * @param {boolean} returning whether the member goes back or forward, which leaves level and
     *     measurement alone
     */
    arrive(params, returning) {
        const address = readMapRoute(params);
        const placed = params.has('object');
        if (address === null) {
            this.arriveInTab(placed);
            return;
        }
        if (JSON.stringify(writeMapRoute(address)) === JSON.stringify(this.address)) return;
        this.drop();
        keepTabRoutes(null);
        const fresh = !returning && !hasBegun();
        this.entering = fresh && !placed;
        this.ending = fresh;
        /** @type {StoredRouteEvents & { onEnded: () => void }} */
        const events = {
            onState: () => this.map.render(),
            onReady: () => this.begin(),
            onLost: (text) => {
                this.forget();
                if (text !== null) this.map.show(text);
            },
            onChanged: () => this.map.say(routeText('map.changed')),
            onEnded: () => this.map.say(routeText('map.flight.ended')),
        };
        const { liveSyncTopic } = this.parts.section.dataset;
        const opened = isFlight(address)
            ? new FlightOnMap(address, this.map, this.flights.of(address), events)
            : new StoredOnMap(
                  /** @type {StoredRouteAddress} */ (address),
                  this.map,
                  liveSyncTopic,
                  events,
              );
        this.opened = opened;
        opened.load();
    }

    /**
     * Opens the computed routes of the tab, or none.
     *
     * @param {boolean} placed whether the address names an object, which decides the level
     */
    arriveInTab(placed) {
        const kept = readTabRoutes();
        if (kept === null) {
            this.forget();
            return;
        }
        if (this.opened instanceof TabOnMap) return;
        this.drop();
        const fresh = kept.asked === true;
        this.opened = new TabOnMap(kept, () => this.map.render());
        this.entering = fresh && !placed;
        this.ending = fresh;
        // The page goes on with the measurement of the tab only after it has read its address.
        window.queueMicrotask(() => this.begin());
    }

    /** Begins with a route that is there. */
    begin() {
        markBegun();
        if (this.ending && this.map.measuring()) this.map.endMeasuring();
    }

    /** Takes the route off the map, and the flight view that is open or opening for it. */
    drop() {
        this.flights.closeView();
        this.opened?.leave();
        this.opened = null;
        this.rate();
        this.step = null;
        this.drawn = null;
        this.entering = false;
        this.ending = false;
    }

    /**
     * Takes the route off the map and forgets the routes of the tab. A focus in its list, where a closed
     * flight view returns it to, moves to the map.
     */
    forget() {
        this.drop();
        keepTabRoutes(null);
        if (this.parts.section.contains(document.activeElement)) this.map.focus();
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
        this.opened?.load();
        return true;
    }

    /** Leaves the member where they went by themselves, also when this entry is loaded again. */
    moved() {
        this.entering = false;
        if (this.opened) markBegun();
    }

    /** Leaves the member the measurement they start, which hides the route. */
    measured() {
        this.flights.cancelView();
        this.ending = false;
    }

    /** Reads the ratings of today as long as the route is there and shows some (REQ-TRADE-196). */
    rate() {
        const isRated = Boolean(this.opened?.plan && this.opened.rated);
        if (isRated === this.isRated) return;
        this.isRated = isRated;
        if (isRated) this.ratings.show(this, [], true);
        else this.ratings.hide(this);
    }

    /** Goes to the star system of the route, or to the overview when it crosses systems. */
    enter() {
        const { plan } = this;
        if (!this.entering || !plan) return;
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
        this.rate();
        const { opened, plan } = this;
        section.hidden = !plan || this.map.measuring();
        body.setAttribute('aria-busy', String(opened?.isBusy ?? false));
        if (!plan || !opened) return;
        if (opened.rated) this.ratings.settle(opened.rated);
        title.textContent = `${routeText('map.title')} · ${opened.name}`;
        const { choices, chosen, note, page, step = null, controls = null } = opened;
        this.map.write(
            body,
            renderMapRoute({
                route: plan,
                spots: spotsOf(plan, this.map.model),
                complete: this.map.complete(),
                choices,
                chosen,
                note,
                page,
                step,
                convoy: Boolean(opened.flight?.mission),
                controls,
            }),
            {
                nameHeir: () => body.querySelector('[data-map-flight-buttons]'),
                onShown: () => {
                    this.room.fit();
                    this.follow();
                    this.drawn = opened.flight ?? null;
                },
            },
        );
        this.enter();
    }

    /**
     * Brings the entry of the step into view after a step. While the list is out of view, that waits.
     *
     * @returns {boolean} whether it moved the list
     */
    follow() {
        if (!this.room.shown) return false;
        const step = this.opened?.step ?? null;
        const moves = step !== null && step !== this.step;
        this.step = step;
        const entry = this.parts.body.querySelector('.is-current');
        if (moves && entry) this.room.show(entry);
        return moves;
    }

    /**
     * Keeps the entry of the step in view when the list has another size. One the member scrolled out of
     * view stays there.
     *
     * @param {number} before how much of the list was in view, in pixels
     */
    keep(before) {
        if (this.follow() || this.room.free >= before) return;
        const { section, body } = this.parts;
        const entry = body.querySelector('.is-current');
        if (!entry) return;
        const { top, bottom } = entry.getBoundingClientRect();
        const start = section.getBoundingClientRect().top;
        const wasInView = Math.ceil(top - start) >= 0 && Math.floor(bottom - start) <= before;
        if (wasInView) this.room.show(entry);
    }

    /**
     * Does what a tapped control of the list says.
     *
     * @param {Event} event the click
     */
    act(event) {
        const control = /** @type {Element} */ (event.target).closest('button');
        const { opened, plan } = this;
        if (!control || !opened || !plan) return;
        const { mapRouteStop, mapRouteChoice, mapRouteClose } = control.dataset;
        const { mapFlight } = control.dataset;
        if (mapFlight !== undefined && this.drawn) opened.act?.(mapFlight, this.drawn);
        if (mapRouteClose !== undefined) this.close();
        if (mapRouteChoice !== undefined) opened.choose(mapRouteChoice);
        if (mapRouteStop === undefined) return;
        const at = (plan.stops ?? []).findIndex(({ terminalId }) => terminalId === mapRouteStop);
        const spot = spotsOf(plan, this.map.model)[at];
        if (spot?.exact) this.map.open(spot.on);
        else if (spot) this.map.look(spot.on);
    }
}
