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

/** A running flight on the starmap: where it is, its steps and its end (REQ-TRADE-194). */

import { krtHtml } from '/js/kernel/krt-html.js';
import { flightHeading } from '/js/traderoute/flight-head.js';
import { outcomeText } from '/js/traderoute/flight-outcome.js';
import { FlightPace } from '/js/traderoute/flight-pace.js';
import { hiddenText, wordText } from '/js/traderoute/flight-text.js';
import { flightSteps, PUT_AWAY, stepNotice, stepsOf } from '/js/traderoute/map-flight-steps.js';
import { isRouteAddress, routePageUrl, writeMapRoute } from '/js/traderoute/map-route-address.js';
import { lostText, RETRY_ROUTE } from '/js/traderoute/map-route-stored.js';
import { routeText } from '/js/traderoute/route-text.js';

/** @import { MapPort } from '/js/starmap/starmap-extensions.js' */
/** @import { ReadNote } from '/js/starmap/starmap-notes.js' */
/** @import { RouteChoice } from '/js/traderoute/map-route-list.js' */
/** @import { MapRead } from '/js/starmap/starmap-read.js' */
/** @import { Flight, FlightRights } from '/js/traderoute/flight-state.js' */
/** @import { FlightPorts, FlightStore } from '/js/traderoute/flight-store.js' */
/** @import { StepAct } from '/js/traderoute/map-flight-steps.js' */
/** @import { FlightAddress } from '/js/traderoute/map-route-address.js' */
/** @import { OpenRoute } from '/js/traderoute/map-route.js' */
/** @import { RouteEvents } from '/js/traderoute/map-route-stored.js' */
/** @import { Route } from '/js/traderoute/map-route-layer.js' */
/** @import { RatingsAge } from '/js/traderoute/latest-ratings.js' */

/**
 * What a flight on the map works with.
 *
 * @typedef {object} MapFlightPorts
 * @property {Pick<FlightStore, 'flight' | 'rated' | 'hidden' | 'failure' | 'word' | 'read' | 'listen' | 'move' | 'note'>} store
 *     holds the flight and hears its changes
 * @property {(flight: Flight) => Pick<FlightRights, 'fly'>} rights tells whether the member may step it
 * @property {Pick<FlightPorts, 'later' | 'cancel'>} timers runs something after a delay
 * @property {boolean} [tellsUnclear] whether the map itself says what became of a write without an answer,
 *     left out where the bar of the page does
 * @property {() => () => void} [hear] follows the changes of others until the returned end of it is called, left
 *     out where the page does
 * @property {() => unknown} view opens the flight view over the map
 */

/**
 * A flight the map has open.
 *
 * @implements {OpenRoute}
 */
export class FlightOnMap {
    /**
     * @param {FlightAddress} place the flight
     * @param {Pick<MapPort, 'reading'>} map what the map can do
     * @param {MapFlightPorts} ports what the flight works with
     * @param {RouteEvents & { onEnded: () => void }} events what hears of it
     */
    constructor(place, map, ports, events) {
        this.place = place;
        this.ports = ports;
        this.events = events;
        /** @type {Flight | null} */
        this.flight = null;
        /** How old the ratings of the state taken last are, which count once the store holds another flight. */
        this.ratedLast = /** @type {RatingsAge} */ ({ asked: 0 });
        /** Whether it is over; its route stays. */
        this.ended = false;
        /** Ends the hearing of others' changes. */
        this.leaveRoom = /** @type {(() => void) | null} */ (null);
        this.choices = /** @type {RouteChoice[]} */ ([]);
        this.chosen = '';
        /** @type {MapRead<string | null>} */
        this.reading = map.reading(
            async () => {
                if (!isRouteAddress(place)) return 'map.notFound';
                if (await ports.store.read()) return null;
                const { failure } = ports.store;
                const lost = failure && lostText(failure);
                if (lost === null) throw failure ?? new Error('The flight was not read in time');
                return lost;
            },
            () => {
                const { state, answer, resting } = this.reading;
                if (resting) return;
                if (state === 'ready') {
                    if (answer === null) this.take(ports.store.flight);
                    else events.onLost(routeText(answer));
                }
                this.events.onState();
            },
        );
        /** @type {FlightPace<StepAct>} */
        this.pace = new FlightPace(ports.timers, () => this.events.onState());
        /** Why the last step does not count. */
        this.notice = /** @type {string | null} */ (null);
        this.unlisten = ports.store.listen((flight) => {
            if (this.flight === null) {
                if (!this.isIt(flight)) return;
                this.reading.rest();
            }
            if (ports.store.hidden && !this.ended) {
                // Only a step of the map that met this is not told elsewhere.
                const isTold = this.pace.sending === null;
                events.onLost(isTold ? null : hiddenText());
            } else this.take(flight);
            this.events.onState();
        });
    }

    /** @returns {Route | null} the route, or null while the flight is not there */
    get plan() {
        return this.flight?.route ?? null;
    }

    /**
     * How old the ratings of the flight are. The store dates them with each state, also with an equal one it
     * tells nobody about.
     *
     * @returns {RatingsAge} the age
     */
    get rated() {
        const { rated } = this.ports.store;
        return rated && rated.flight.id === this.flight?.id ? rated : this.ratedLast;
    }

    /** @returns {number | null} the step of the flight, null once it is over */
    get step() {
        return this.flight === null || this.ended ? null : (this.flight.step ?? 0);
    }

    /** @returns {string} what the route is called */
    get name() {
        return this.plan?.title ?? '';
    }

    /** @returns {string} what is flown since when, or that it is over */
    get note() {
        if (this.ended) return routeText('map.flight.ended');
        return this.flight ? flightHeading(this.flight) : '';
    }

    /** @returns {string | null} the page of the flight, null once it is over */
    get page() {
        return this.ended ? null : routePageUrl(this.place);
    }

    /** @returns {Record<string, string>} the flight in the address */
    get address() {
        return writeMapRoute(this.place);
    }

    /** @returns {ReadNote[]} what the map says while the flight is read */
    get notes() {
        const state = this.flight ? null : this.reading.news;
        return state === null ? [] : [{ name: routeText('map.flight'), retry: RETRY_ROUTE, state }];
    }

    /** @returns {boolean} whether the member waits for the flight */
    get isBusy() {
        return this.reading.isRunning;
    }

    /** @returns {boolean} whether the member may step the flight */
    get steps() {
        return this.flight !== null && !this.ended && this.ports.rights(this.flight).fly;
    }

    /** @returns {KrtHtml[]} what became of a write without an answer, and why the last step does not count */
    get news() {
        const { store, tellsUnclear } = this.ports;
        const unsure = tellsUnclear ? wordText(store) : null;
        return [
            ...(unsure === null ? [] : [stepNotice(unsure, true)]),
            ...(this.notice === null ? [] : [stepNotice(this.notice, false)]),
        ];
    }

    /**
     * The buttons that step the flight, after what there is to say about the last writes. That stays also for
     * a member who may not step it any more.
     *
     * @returns {KrtHtml | null} both, or null for a reader without news and at the end of the flight
     */
    get controls() {
        const { flight, news, steps } = this;
        if (flight === null || this.ended || (news.length === 0 && !steps)) return null;
        return krtHtml`${news}${steps ? flightSteps(flight, this.pace) : null}`;
    }

    /** Reads the flight, also again after a failure. */
    load() {
        this.reading.load();
    }

    /**
     * Whether a flight is the open one. The address of a mission route names whichever it is flown on, so
     * the first one read is it.
     *
     * @param {Flight | null} flight the flight
     * @returns {boolean} false for another one or none
     */
    isIt(flight) {
        const { place } = this;
        const id = this.flight?.id ?? (place.kind === 'flight' ? place.id : flight?.id);
        return flight !== null && flight.id === id;
    }

    /**
     * Takes a state of the flight over. Another flight, or none, ends the open one.
     *
     * @param {Flight | null} flight the state
     */
    take(flight) {
        if (this.ended) return;
        const before = this.flight;
        if (flight && this.isIt(flight)) {
            if (before?.step !== flight.step) this.notice = null;
            this.flight = flight;
            this.ratedLast = this.rated;
            if (this.steps) this.pace.follow(flight, stepsOf(flight));
            if (before === null) {
                this.leaveRoom = this.ports.hear?.() ?? null;
                this.events.onReady();
            }
        } else if (before === null) {
            this.events.onLost(routeText('map.notFound'));
        } else {
            this.ended = true;
            this.stopHearing();
            this.events.onEnded();
        }
    }

    /** Has no other route to show. */
    choose() {}

    /**
     * Does what a button of the flight says.
     *
     * @param {string} what the `data-map-flight` value
     * @param {Flight} seen the flight as the button was drawn for it
     */
    async act(what, seen) {
        if (what === PUT_AWAY) {
            this.ports.store.note();
            return;
        }
        if (this.pace.locked) return;
        if (what === 'view') {
            this.ports.view();
            return;
        }
        const back = what === 'back';
        const outcome = await this.pace.send(back ? 'back' : 'on', () =>
            this.ports.store.move(seen, back ? -1 : 1),
        );
        const isTold = outcome === null || outcome.ok || outcome.reason === 'unknown';
        this.notice = isTold ? null : outcomeText(outcome);
        this.events.onState();
    }

    /** Hears the changes of others no longer. */
    stopHearing() {
        this.leaveRoom?.();
        this.leaveRoom = null;
    }

    /** Stops following the flight. */
    leave() {
        this.reading.rest();
        this.unlisten();
        this.stopHearing();
        this.pace.leave();
    }
}
