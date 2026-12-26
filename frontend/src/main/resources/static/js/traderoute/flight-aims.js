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
 * What tells whether a write to a flight counts when its answer does not: the flight as it is read
 * afterwards (REQ-TRADE-156).
 */

import { placeOf } from '/js/traderoute/flight-state.js';
import { isLost } from '/js/traderoute/lost-answer.js';
import { editStops } from '/js/traderoute/route-stops.js';

/** @import { Flight, LoadingJob } from '/js/traderoute/flight-state.js' */
/** @import { EditStop } from '/js/traderoute/route-stops.js' */

/** The HTTP status of a write on an older state. */
export const CONFLICT = 409;

/**
 * What a tick states.
 *
 * @typedef {{ ticked: true, scu: number, price: number } | { ticked: false }} Tick
 */

/**
 * What came about, whoever did it: the route changed, a flight runs or the flight is over.
 *
 * @typedef {'route' | 'flight' | 'over'} Vague
 */

/**
 * What tells the end of a write.
 *
 * @typedef {object} Aim
 * @property {string | null} flightId the flight the write is about, for a start the one it replaces
 * @property {(flight: Flight | null, status: number) => boolean} reached whether a flight is as the write
 *     wants it, given the HTTP status of the write, 0 without an answer
 * @property {(flight: Flight | null) => boolean} arrives whether the server would still take the write on a
 *     flight, as it is about the state that flight has
 * @property {boolean} [starts] whether the write starts a flight
 * @property {boolean} [ends] whether the write ends the flight
 * @property {(flight: Flight | null) => Vague | null} [vague] what came about on a flight that is
 *     as the write wants it but does not tell whose write it was, null where it does
 */

/**
 * Describes a write to one flight, whose end no other flight can show.
 *
 * @param {Flight} seen the flight the write is about
 * @param {(flight: Flight) => unknown} lock finds the version the write is checked against
 * @param {(flight: Flight, status: number) => boolean} as whether that flight is as the write wants it
 * @returns {Aim} what tells its end
 */
const aimAt = (seen, lock, as) => ({
    flightId: seen.id ?? null,
    reached: (flight, status) => flight !== null && flight.id === seen.id && as(flight, status),
    arrives: (flight) => flight !== null && flight.id === seen.id && lock(flight) === lock(seen),
});

/**
 * Finds a loading job.
 *
 * @param {Flight} flight the flight
 * @param {string | undefined} id the job
 * @returns {LoadingJob | undefined} the job
 */
const jobIn = ({ loadingJobs }, id) => loadingJobs?.find((job) => job.id === id);

/**
 * Finds the version of the route.
 *
 * @param {Flight} flight the flight
 * @returns {number | undefined} the counter of its route
 */
const routeOf = ({ routeCounter }) => routeCounter;

/**
 * Whether a loading job is as a tick states it.
 *
 * @param {LoadingJob | undefined} job the job
 * @param {Tick} tick the tick
 * @returns {boolean} true for the same state with the same values
 */
function isAs(job, tick) {
    if (!job) return false;
    return tick.ticked
        ? job.actualScu === tick.scu && Number(job.actualPrice) === tick.price
        : (job.actualScu ?? null) === null;
}

/**
 * Writes marks so that two lists of the same ones are equal.
 *
 * @param {ApiDto<'RouteMark'>[]} [marks] the marks
 * @returns {string} what they are about and what is left, in one order
 */
const marksText = (marks = []) =>
    marks
        .map(({ terminalId, commodityId, side, remainingScu }) =>
            [terminalId, commodityId, side, remainingScu].join(' '),
        )
        .toSorted()
        .join();

/**
 * Writes the stops of a route.
 *
 * @param {EditStop[]} stops the stops
 * @param {number} ahead the first position the member can fix; the server fixes the stop before it itself
 * @returns {string} their terminals in flying order and which of them are fixed
 */
const stopsText = (stops, ahead) =>
    stops
        .map(({ terminalId, pinned }, index) => `${terminalId} ${pinned && index >= ahead}`)
        .join();

/**
 * Whether the route of a flight has given stops, fixed or not as given.
 *
 * @param {Flight} flight the flight
 * @param {EditStop[]} stops the stops
 * @returns {boolean} true where all of them are the same
 */
const hasStops = ({ route = {} }, stops) => stopsText(editStops(route), 0) === stopsText(stops, 0);

/**
 * Describes a start.
 *
 * @param {string | null} replacesFlightId the flight that ends for it, null for none
 * @param {string} startId the id of the attempt
 * @returns {Aim} the flight of the attempt runs. While another one does, the server refuses the start, but
 *     takes one that arrives after its end
 */
export const startAim = (replacesFlightId, startId) => ({
    flightId: replacesFlightId,
    reached: (flight) => flight?.startId === startId,
    arrives: () => true,
    starts: true,
});

/**
 * Describes the start of a flight that several members share.
 *
 * @param {string | null} knownFlightId the flight the page knows, which may be over, null for none
 * @param {string} startId the id of the attempt
 * @returns {Aim} a flight runs, whoever started it
 */
export const sharedStartAim = (knownFlightId, startId) => ({
    flightId: knownFlightId,
    reached: (flight) => flight !== null,
    arrives: () => true,
    starts: true,
    vague: (flight) => (flight?.startId === startId ? null : 'flight'),
});

/**
 * Describes a step of the convoy.
 *
 * @param {Flight} seen the flight as the member saw it
 * @param {number} toStep the step it goes to
 * @returns {Aim} the flight is at that step
 */
export const stepAim = (seen, toStep) =>
    aimAt(
        seen,
        ({ stepCounter }) => stepCounter,
        ({ step }) => step === toStep,
    );

/**
 * Describes a tick.
 *
 * @param {Flight} seen the flight as the member saw it
 * @param {string | undefined} id the loading job
 * @param {Tick} tick the tick
 * @returns {Aim} the job is as the tick states it
 */
export const tickAim = (seen, id, tick) =>
    aimAt(
        seen,
        (flight) => jobIn(flight, id)?.version,
        (flight) => isAs(jobIn(flight, id), tick),
    );

/**
 * Describes new marks.
 *
 * @param {Flight} seen the flight as the member saw it
 * @param {ApiDto<'RouteMark'>[]} marks all marks
 * @returns {Aim} the route has them
 */
export const marksAim = (seen, marks) =>
    aimAt(seen, routeOf, ({ route }) => marksText(route?.marks) === marksText(marks));

/**
 * Describes taking over what the ships can do today.
 *
 * @param {Flight} seen the flight as the member saw it
 * @returns {Aim} no ship has newer values; after a conflict somebody else took them over
 */
export const shipsAim = (seen) =>
    aimAt(
        seen,
        routeOf,
        ({ shipStates }, status) =>
            status !== CONFLICT && !shipStates?.some(({ valuesChanged }) => valuesChanged),
    );

/**
 * Describes an undo or a redo.
 *
 * @param {Flight} seen the flight as the member saw it
 * @param {'undo' | 'redo'} way which one
 * @returns {Aim} one step went from one side to the other
 */
export function walkAim(seen, way) {
    const { undoSteps = 0, redoSteps = 0 } = seen;
    const by = way === 'undo' ? 1 : -1;
    return aimAt(
        seen,
        routeOf,
        (flight) => flight.undoSteps === undoSteps - by && flight.redoSteps === redoSteps + by,
    );
}

/**
 * Describes the end of a flight.
 *
 * @param {Flight} seen the flight as the member saw it
 * @returns {Aim} no flight runs; after a lost answer another one tells the same, as an ended flight never
 *     comes back
 */
export const endAim = (seen) => ({
    ...aimAt(seen, routeOf, () => false),
    reached: (flight, status) => flight === null || (isLost(status) && flight.id !== seen.id),
    ends: true,
    vague: () => 'over',
});

/**
 * Describes an edit of the route, which keeps the marks of the terminals that stay.
 *
 * @param {Flight} seen the flight as the member saw it
 * @param {EditStop[] | null} stops the stops it asks for, null where the server chooses them
 * @returns {Aim} the route changed and has these stops and marks. Every change that leaves the stops looks
 *     like an edit that asks for no other ones
 */
export const editAim = (seen, stops) => ({
    ...aimAt(seen, routeOf, (flight) => {
        const { route = {}, routeCounter } = flight;
        const now = editStops(route);
        const ahead = Math.max(placeOf(seen).target, placeOf(flight).target) + 1;
        const stays = new Set(now.map(({ terminalId }) => terminalId));
        const kept = seen.route?.marks?.filter(({ terminalId = '' }) => stays.has(terminalId));
        return (
            routeCounter !== seen.routeCounter &&
            (stops === null || stopsText(now, ahead) === stopsText(stops, ahead)) &&
            marksText(route.marks) === marksText(kept)
        );
    }),
    vague: () => (stops === null || hasStops(seen, stops) ? 'route' : null),
});
