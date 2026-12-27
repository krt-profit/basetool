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
 * What a member asks for on the route of a flight. It names terminals and not positions, so it means the
 * same on every state of the route (REQ-TRADE-158).
 */

import { changedRequest } from '/js/traderoute/flight-request.js';
import { endAhead, placeOf } from '/js/traderoute/flight-state.js';
import { withMark, withoutMark } from '/js/traderoute/route-marks.js';
import {
    accepting,
    appendPosition,
    canRemove,
    editStops,
    inserted,
    moved,
    pinSwitched,
    releasing,
    without,
} from '/js/traderoute/route-stops.js';

/** @import { Flight } from '/js/traderoute/flight-state.js' */
/** @import { EditAsk } from '/js/traderoute/route-editor.js' */
/** @import { TradeAtStop } from '/js/traderoute/route-marks.js' */
/** @import { EditStop } from '/js/traderoute/route-stops.js' */

/** @typedef {ApiDto<'RouteTakenTrade'>} TakenTrade */

/**
 * An edit whichever state of the flight it meets.
 *
 * @typedef {object} Intent
 * @property {string} what the name of the step's text
 * @property {string} [about] what that text is filled with
 * @property {(flight: Flight) => Omit<EditAsk, 'what' | 'about'> | null} on asks for it on a state of the
 *     flight, or null where it is not possible
 */

/**
 * Finds the terminal of a stop.
 *
 * @param {Flight} flight the flight
 * @param {number} index the position of the stop
 * @returns {{ id?: string, name?: string }} its id and its name
 */
function terminalAt({ route }, index) {
    const { terminalId, terminalName } = route?.stops?.[index] ?? {};
    return { id: terminalId, name: terminalName };
}

/**
 * Finds a terminal on a route.
 *
 * @param {Flight} flight the flight
 * @param {string | undefined} id the terminal
 * @param {number} first the first position to look at
 * @returns {number} its position, -1 where it does not stand
 */
const positionOf = ({ route }, id, first) =>
    (route?.stops ?? []).findIndex(({ terminalId }, index) => index >= first && terminalId === id);

/**
 * Finds the first stop an edit may change (REQ-TRADE-066).
 *
 * @param {Flight} flight the flight
 * @returns {number} the position after the stop the convoy is at or flies to
 */
const firstFree = (flight) => placeOf(flight).target + 1;

/**
 * Changes the stops around one that is still ahead.
 *
 * @param {string | undefined} id the terminal of that stop
 * @param {(stops: EditStop[], index: number, flight: Flight) => Omit<EditAsk, 'what' | 'about'> | null}
 *     change the change
 * @returns {Intent['on']} the edit, impossible once the stop is gone or reached
 */
const atStop = (id, change) => (flight) => {
    const stops = editStops(flight.route ?? {});
    const index = stops.findIndex(({ terminalId }) => terminalId === id);
    return index < firstFree(flight) ? null : change(stops, index, flight);
};

/**
 * Plans the rest anew.
 *
 * @param {string} what the name of the step's text
 * @param {EditAsk['kind']} [kind] the kind of job
 * @returns {Intent} the edit
 */
export const replanning = (what, kind) => ({ what, on: () => ({ kind }) });

/**
 * Fixes a stop or frees it, which leaves the cargo as it is.
 *
 * @param {Flight} seen the flight as the member saw it
 * @param {number} index the position of the stop
 * @returns {Intent} the edit
 */
export function pinning(seen, index) {
    const { id, name } = terminalAt(seen, index);
    const pinned = seen.route?.stops?.[index]?.pinned !== true;
    return {
        what: pinned ? 'pinned' : 'freed',
        about: name,
        on: atStop(id, (stops, at) => ({
            stops: stops[at].pinned === pinned ? stops : pinSwitched(stops, at),
            mode: 'KEEP',
        })),
    };
}

/**
 * Moves a stop and keeps what still works of the cargo.
 *
 * @param {Flight} seen the flight as the member saw it
 * @param {number} index the position of the stop
 * @param {-1 | 1} by the direction
 * @returns {Intent} the edit
 */
export function moving(seen, index, by) {
    const { id, name } = terminalAt(seen, index);
    return {
        what: 'moved',
        about: name,
        on: atStop(id, (stops, at, flight) => {
            const order = at + by < firstFree(flight) ? null : moved(stops, at, by);
            return order && { stops: order, mode: 'KEEP' };
        }),
    };
}

/**
 * Takes a stop off and plans the rest anew.
 *
 * @param {Flight} seen the flight as the member saw it
 * @param {number} index the position of the stop
 * @returns {Intent} the edit
 */
export function removing(seen, index) {
    const { id = '', name } = terminalAt(seen, index);
    return {
        what: 'removed',
        about: name,
        on: atStop(id, (stops, at, flight) =>
            canRemove(flight.route ?? {})
                ? {
                      stops: without(stops, at),
                      request: changedRequest(flight, (request) => releasing(request, id)),
                  }
                : null,
        ),
    };
}

/**
 * Adds a stop and plans the rest anew. An inserted one follows the terminal it was chosen behind, or
 * precedes the next one when that is gone; an appended one follows the last stop.
 *
 * @param {Flight} seen the flight as the member saw it
 * @param {number} position where it goes
 * @param {{ id: string, name: string }} terminal its terminal
 * @param {'inserted' | 'appended'} what whether it follows the last stop
 * @param {boolean} hold whether the earlier cargo stays
 * @returns {Intent} the edit
 */
export function inserting(seen, position, { id, name }, what, hold) {
    const before = terminalAt(seen, position - 1);
    const after = terminalAt(seen, position);
    const placeOn = (/** @type {Flight} */ flight, /** @type {EditStop[]} */ stops) => {
        if (what === 'appended') return appendPosition(flight.route ?? {}, endAhead(flight));
        const behind = stops.findIndex(({ terminalId }) => terminalId === before.id);
        return behind < 0
            ? stops.findIndex(({ terminalId }) => terminalId === after.id)
            : behind + 1;
    };
    return {
        what,
        about: name,
        on: (flight) => {
            const stops = editStops(flight.route ?? {});
            const at = placeOn(flight, stops);
            const taken = stops.some(({ terminalId }) => terminalId === id);
            if (taken || at < firstFree(flight)) return null;
            return {
                stops: inserted(stops, at, id),
                request: changedRequest(flight, (request) => accepting(request, id)),
                mode: hold ? 'HOLD' : 'REPLAN',
            };
        },
    };
}

/**
 * Adds alternatives to the plan.
 *
 * @param {Flight} seen the flight they were found for
 * @param {TakenTrade[]} taken the alternatives
 * @param {string} about the names of their commodities
 * @returns {Intent} the edit
 */
export function taking(seen, taken, about) {
    const trades = taken.map(({ buyStop = 0, sellStop = 0, ...trade }) => ({
        trade,
        from: terminalAt(seen, buyStop).id,
        to: terminalAt(seen, sellStop).id,
    }));
    return {
        what: 'taken',
        about,
        on: (flight) => {
            const found = trades.map(({ trade, from, to }) => {
                const buyStop = positionOf(flight, from, placeOf(flight).target);
                return { ...trade, buyStop, sellStop: positionOf(flight, to, buyStop + 1) };
            });
            return found.some(({ buyStop, sellStop }) => buyStop < 0 || sellStop < 0)
                ? null
                : { mode: 'ADD', taken: found };
        },
    };
}

/**
 * Changes the marks around a trade that is still ahead.
 *
 * @param {Flight} seen the flight as the member saw it
 * @param {TradeAtStop} trade the trade
 * @param {string} what the name of the step's text
 * @param {typeof withoutMark} change the marks after it
 * @returns {Intent} the edit
 */
function marksAround(seen, trade, what, change) {
    const { id, name } = terminalAt(seen, trade.stop);
    return {
        what,
        about: name,
        on: (flight) => {
            const stop = positionOf(flight, id, placeOf(flight).target);
            return stop < 0 ? null : { marks: change(flight.route ?? {}, { ...trade, stop }) };
        },
    };
}

/**
 * Marks what a terminal has no more of or does not want any more.
 *
 * @param {Flight} seen the flight as the member saw it
 * @param {TradeAtStop} trade the trade
 * @param {number} remainingScu how much is left for all ships together
 * @returns {Intent} the edit
 */
export const marking = (seen, trade, remainingScu) =>
    marksAround(seen, trade, 'marked', (route, there) => withMark(route, there, remainingScu));

/**
 * Takes a mark back.
 *
 * @param {Flight} seen the flight as the member saw it
 * @param {TradeAtStop} trade the marked trade
 * @returns {Intent} the edit
 */
export const unmarking = (seen, trade) => marksAround(seen, trade, 'unmarked', withoutMark);
