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

/** Builds running flights for the node tests of the flight surfaces. */

import { leg, route, stop, trade } from './route-harness.mjs';

/** Builds a loading job. */
export const load = (id, at, side, extra = {}) => ({
    id,
    stop: at,
    ship: 0,
    commodityId: 'gold',
    commodityName: 'Gold',
    side,
    plannedScu: 10,
    plannedPrice: 5,
    actualScu: null,
    actualPrice: null,
    version: 0,
    ...extra,
});

/** Builds a flight that buys at the first of its stops and sells at the last. */
export function flight(ids, extra = {}) {
    const last = ids.length - 1;
    const stops = ids.map((id, index) =>
        stop(id, index === 0 ? [trade('PURCHASE')] : index === last ? [trade('SALE')] : []),
    );
    return {
        id: 'flight-1',
        sourceKind: 'COMPUTED',
        savedRouteId: null,
        startedAt: '2026-01-01T10:00:00Z',
        lastWriteAt: '2026-01-01T10:00:00Z',
        lastClient: null,
        step: 0,
        stepCounter: 0,
        routeCounter: 0,
        request: { objective: 'PROFIT_PER_HOUR', maxStops: ids.length },
        ships: [{ shipTypeId: 'cutlass', plannedScu: 46 }],
        route: route(stops, { legs: stops.slice(1).map(() => leg()) }),
        dataVersion: 'v1',
        pricesChanged: false,
        loadingJobs: [load('buy', 0, 'PURCHASE'), load('sell', last, 'SALE')],
        shipStates: [{ cash: null, aboard: [], gone: false, valuesChanged: false }],
        earned: 0,
        planned: 1000,
        aboardValue: 0,
        undoSteps: 0,
        redoSteps: 0,
        change: null,
        ...extra,
    };
}

/** Builds what enough members say of something. */
export const combined = (value) => ({ value, members: 4, ageDays: 2, distribution: null });

/**
 * Rates the first stop of a flight and what it sells there as the backend sends it. The flight was not
 * written meanwhile: a rating comes and goes without it.
 *
 * @param {object} state the flight
 * @param {object | null} rating the rating, or null below the minimum of members
 * @returns {object} the flight as it is read next
 */
export function ratedFlight(state, rating) {
    const [first, ...others] = state.route.stops;
    const trades = first.trades.map((traded) => ({ ...traded, availability: rating }));
    const stops = [{ ...first, danger: rating, bugs: rating, trades }, ...others];
    return { ...state, route: { ...state.route, stops } };
}

/**
 * Answers the read of all ratings with what enough members say about the first stop of a flight.
 *
 * @param {object} state the flight
 * @param {object | null} rating the rating, or null below the minimum of members
 * @returns {object} the answer, for a stop whose place is `place-` and its id
 */
export function ratingsRead(state, rating) {
    const [{ terminalId, trades }] = state.route.stops;
    const objects = [
        { scale: 'DANGER', placeId: `place-${terminalId}` },
        { scale: 'BUGS', terminalId },
        ...trades.map(({ commodityId, side }) => ({
            scale: 'AVAILABILITY',
            terminalId,
            commodityId,
            side,
        })),
    ];
    return { body: { ratings: rating ? objects.map((object) => ({ ...rating, object })) : [] } };
}

/** Tells a write how it ended the way the requests of the route tool do. One that stores nothing hears of all. */
export function endWrite({ stores = true, onError, onLost, onNetworkError }, status, body) {
    if (stores && (status === 0 || status >= 500)) onLost();
    else if (status === 0) onNetworkError();
    else if (status >= 400) onError(status, body, { headers: new Headers() });
    return { ok: status >= 200 && status < 300, status, body };
}

/** Builds the state after another write, which counts the steps it moved the convoy. */
export const later = (before, extra, minute = 1) => ({
    ...before,
    stepCounter: before.stepCounter + Math.abs((extra.step ?? before.step) - before.step),
    lastWriteAt: `2026-01-01T11:${String(minute).padStart(2, '0')}:00Z`,
    ...extra,
});
