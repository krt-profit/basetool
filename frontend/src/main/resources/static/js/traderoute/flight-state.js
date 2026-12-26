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

/** Reads a running flight: where the convoy is and what there is to load (REQ-TRADE-133). */

import { canInsert } from '/js/traderoute/route-stops.js';

/** @import { RouteChoices } from '/js/traderoute/route-choices.js' */
/** @import { RouteRatings } from '/js/traderoute/route-ratings.js' */
/** @import { FlightEdit } from '/js/traderoute/flight-editor.js' */
/** @import { ValuesForm } from '/js/traderoute/flight-ticks.js' */
/** @import { StoreWay } from '/js/traderoute/flight-write-back.js' */
/** @import { PlannedShip, TimelineSource } from '/js/traderoute/route-timeline.js' */

/**
 * The flight of a member, with the kind of device that changed it last.
 *
 * @typedef {ApiDto<'MemberFlight'> & { lastDevice?: 'PHONE' | 'DESKTOP' | null }} Flight
 */
/** @typedef {ApiDto<'FlightLoadingJob'>} LoadingJob */

/**
 * Where a convoy is.
 *
 * @typedef {object} FlightPlace
 * @property {number} stop the position of the stop it is at, or on a leg of the one it left
 * @property {number} target the position of the stop it is at or flies to
 * @property {boolean} onLeg whether it is on the way
 * @property {boolean} last whether it is at the last planned stop
 * @property {number} stops how many stops the route has
 */

/** A stop and the leg after it are a step each. */
const STEPS_PER_STOP = 2;

/**
 * Finds out where a convoy is.
 *
 * @param {Flight} flight the flight
 * @returns {FlightPlace} the place
 */
export function placeOf({ step = 0, route }) {
    const stop = Math.floor(step / STEPS_PER_STOP);
    const onLeg = step % STEPS_PER_STOP === 1;
    const stops = route?.stops?.length ?? 0;
    return {
        stop,
        target: onLeg ? stop + 1 : stop,
        onLeg,
        last: !onLeg && stop === stops - 1,
        stops,
    };
}

/**
 * Finds the end the route was asked for.
 *
 * @param {Flight} flight the flight
 * @returns {string | null} its terminal, or null without one and once the convoy stands at it
 */
export function endAhead(flight) {
    const { last, stop } = placeOf(flight);
    const end = flight.request?.endTerminalId ?? null;
    return last && flight.route?.stops?.[stop]?.terminalId === end ? null : end;
}

/**
 * Finds what keeps a stop from following the last one.
 *
 * @param {Flight} flight the flight, which is at its last planned stop
 * @param {number} limit the most stops of a route, the done ones counted
 * @returns {'round' | 'full' | null} the return of a round trip, the limit, or null for nothing
 */
export function appendBarrier({ route = {} }, limit) {
    if (route.roundTrip) return 'round';
    return canInsert(route, limit) ? null : 'full';
}

/**
 * Lists the loading jobs of a stop.
 *
 * @param {Flight} flight the flight
 * @param {number} stop the position of the stop
 * @param {number | null} ship the ship whose share is asked for, null for the whole convoy
 * @returns {LoadingJob[]} the jobs, sales first
 */
export function jobsAt({ loadingJobs = [] }, stop, ship) {
    const here = loadingJobs.filter(
        (job) => job.stop === stop && (ship === null || job.ship === ship),
    );
    return [
        ...here.filter(({ side }) => side === 'SALE'),
        ...here.filter(({ side }) => side !== 'SALE'),
    ];
}

/**
 * Whether a loading job is done.
 *
 * @param {LoadingJob} job the job
 * @returns {boolean} true once it is ticked
 */
export function isTicked({ actualScu }) {
    return actualScu !== null && actualScu !== undefined;
}

/**
 * Whether something else was traded than planned.
 *
 * @param {LoadingJob} job the job
 * @returns {boolean} true for a ticked job with another quantity or price
 */
export function isDeviating(job) {
    return (
        isTicked(job) &&
        (job.actualScu !== job.plannedScu || Number(job.actualPrice) !== Number(job.plannedPrice))
    );
}

/**
 * Counts the loading jobs of a stop nobody ticked yet.
 *
 * @param {Flight} flight the flight
 * @param {number} stop the position of the stop
 * @returns {number} how many jobs of the whole convoy are open
 */
export function openAt(flight, stop) {
    return jobsAt(flight, stop, null).filter((job) => !isTicked(job)).length;
}

/**
 * Adds up what is loaded at a stop.
 *
 * @param {Flight} flight the flight
 * @param {number} stop the position of the stop
 * @param {number | null} ship the ship whose share is asked for, null for the whole convoy
 * @returns {{ side: string, name: string, scu: number }[]} the planned SCU of each commodity, sales
 *     first
 */
export function loadsAt(flight, stop, ship) {
    /** @type {Map<string, { side: string, name: string, scu: number }>} */
    const loads = new Map();
    for (const { side = '', commodityId, commodityName, plannedScu = 0 } of jobsAt(
        flight,
        stop,
        ship,
    )) {
        const key = `${side}:${commodityId}`;
        const load = loads.get(key) ?? { side, name: commodityName ?? '', scu: 0 };
        load.scu += plannedScu;
        loads.set(key, load);
    }
    return [...loads.values()];
}

/**
 * Adds up the cargo aboard.
 *
 * @param {Flight} flight the flight
 * @param {number | null} ship the ship that is asked for, null for the whole convoy
 * @returns {number} the SCU
 */
export function scuAboard({ shipStates = [] }, ship) {
    return shipStates
        .filter((_state, index) => ship === null || index === ship)
        .flatMap(({ aboard = [] }) => aboard)
        .reduce((sum, { scu = 0 }) => sum + scu, 0);
}

/**
 * Adds up the cargo nobody takes on the rest of the route: what is aboard and still to be bought,
 * less what is still to be sold.
 *
 * @param {Flight} flight the flight
 * @returns {{ name: string, scu: number }[]} the commodities with more SCU than planned sales
 */
export function unsoldOf(flight) {
    const { stop, target } = placeOf(flight);
    const { shipStates = [], loadingJobs = [] } = flight;
    /** @type {Map<string | undefined, number>} */
    const left = new Map();
    const add = (/** @type {string | undefined} */ id, /** @type {number} */ scu) =>
        left.set(id, (left.get(id) ?? 0) + scu);
    for (const { commodityId, scu = 0 } of shipStates.flatMap(({ aboard = [] }) => aboard)) {
        add(commodityId, scu);
    }
    for (const job of loadingJobs) {
        if (isTicked(job) || (job.stop ?? stop) < target) continue;
        const { side, commodityId, plannedScu = 0 } = job;
        add(commodityId, side === 'SALE' ? -plannedScu : plannedScu);
    }
    return [...left]
        .filter(([, scu]) => scu > 0)
        .map(([id, scu]) => ({
            name: loadingJobs.find(({ commodityId }) => commodityId === id)?.commodityName ?? '',
            scu,
        }));
}

/**
 * What the member may do with a flight.
 *
 * @typedef {object} FlightRights
 * @property {boolean} fly whether they move it, tick its jobs and change its route
 * @property {boolean} abandon whether they give it up
 */

/**
 * What a flight is drawn from.
 *
 * @typedef {object} FlightScene
 * @property {Flight} flight the flight
 * @property {RouteChoices} choices the choices, which know the terminals and commodities
 * @property {Pick<RouteRatings, 'at'>} ratings the ratings of its stops
 * @property {FlightRights} rights what the member may do
 * @property {{ pending: ReadonlyMap<string, boolean>, form: ValuesForm | null }} desk the jobs whose
 *     tick is under way, with the state the member wants, and the open form
 * @property {{ pending: FlightEdit | null, refused: FlightEdit | null }} editing the edit that runs and
 *     the one that was not applied
 * @property {number | null} ship the ship whose share shows, null for the whole convoy
 * @property {boolean} adjusting whether the timeline shows in the place of the step
 * @property {{ ways: StoreWay[], running: boolean }} [stored] the ways to store its route and whether that
 *     is under way, left out where it cannot be stored
 * @property {PlannedShip[]} [fleet] the names of its ships, left out where the choices name them
 */

/**
 * Hands a flight to what draws a route.
 *
 * @param {FlightScene} scene the flight
 * @returns {TimelineSource} its route with its ships
 */
export function routeOf({ flight, choices, ratings, fleet }) {
    return {
        route: flight.route ?? {},
        job: { request: flight.request, ships: flight.ships },
        choices,
        ratings,
        fleet,
    };
}
