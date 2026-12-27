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

/** "Losfliegen": starts a flight on the shown route (REQ-TRADE-134, REQ-TRADE-135). */

import { showKrtConfirm } from '/js/kernel/toast.js';
import { flightKey, hiddenText } from '/js/traderoute/flight-text.js';
import { memberFlight } from '/js/traderoute/member-flight.js';
import { FLIGHT_PAGE } from '/js/traderoute/route-address.js';
import { routeText } from '/js/traderoute/route-text.js';

/** @import { FlightOutcome, FlightStore } from '/js/traderoute/flight-store.js' */
/** @import { RouteView } from '/js/traderoute/route-view.js' */
/** @import { ComputedRoute, RouteSource } from '/js/traderoute/route-work.js' */

/** Why a flight did not start where the page has a text of its own. */
const OWN_WORDS = ['offline', 'changed', 'earlier', 'used'];

/** The start of each flight whose word shows, as only the last one may change it. */
const lastStarts = /** @type {WeakMap<FlightStore, FlightOutcome>} */ (new WeakMap());

/**
 * Names what a flight is started from.
 *
 * @param {RouteSource | null} source the stored route behind the shown one
 * @returns {{ sourceKind: string, savedRouteId?: string | null, unitRouteId?: string | null }} the
 *     kind with the id of a route the flight can be written back to
 */
export function startedFrom(source) {
    if (source?.kind === 'saved') return { sourceKind: 'SAVED', savedRouteId: source.id };
    if (source?.kind === 'unit') return { sourceKind: 'UNIT', unitRouteId: source.id };
    return { sourceKind: source?.kind === 'shared' ? 'SHARED' : 'COMPUTED' };
}

/**
 * Shows a reason in the page, or takes it away without one.
 *
 * @callback Tell
 * @param {string | null} text the reason
 * @returns {void}
 */

/**
 * Says why a flight did not start, and what the flight tells later about a start nobody confirmed. The
 * word of a later start stays until one of them arrives.
 *
 * @param {FlightStore} store holds the flight
 * @param {FlightOutcome} outcome how the start ended
 * @param {Tell} tell shows it
 * @param {{ mission?: unknown }} [whose] tells whether it is the flight of a mission
 */
export function sayNotStarted(store, outcome, tell, whose = {}) {
    lastStarts.set(store, outcome);
    const { write: start } = outcome;
    if (!start) {
        tell(notStarted(outcome, whose));
        return;
    }
    let told = standing(store, start);
    tell(routeText(`flight.start.${told}`));
    const stop = store.listen(() => {
        if (!store.awaits(start)) stop();
        if (store.hidden) {
            if (lastStarts.get(store) === outcome) tell(hiddenText());
            return;
        }
        const now = standing(store, start);
        if (now === told) return;
        told = now;
        if (now === 'arrived') tell(null);
        else if (lastStarts.get(store) === outcome) tell(routeText(`flight.start.${now}`));
    });
}

/**
 * Names how a start without an answer stands.
 *
 * @param {FlightStore} store holds the flight
 * @param {import('/js/traderoute/open-writes.js').OpenWrite} start the start
 * @returns {string} its state, `refused` once it can no longer count and `other` while a flight runs that
 *     came of another start
 */
function standing({ flight }, { state, aim }) {
    if (state === 'arrived') return state;
    if (state === 'lost') return 'refused';
    return flight !== null && flight.id !== aim.flightId ? 'other' : state;
}

/**
 * Names why a flight did not start.
 *
 * @param {FlightOutcome} outcome how the start ended
 * @param {{ mission?: unknown }} whose tells whether it is the flight of a mission
 * @returns {string} the reason of the server, or what the page knows itself
 */
function notStarted({ reason, message }, whose) {
    if (reason === 'hidden') return hiddenText();
    const isOwn = OWN_WORDS.includes(reason ?? '');
    return isOwn
        ? routeText(flightKey(whose, `flight.start.${reason}`))
        : (message ?? routeText('flight.start.refused'));
}

/**
 * What a flight of the member's own starts from.
 *
 * @typedef {object} Departure
 * @property {ComputedRoute} route the route
 * @property {RouteSource | null} source the stored route behind it
 * @property {boolean} isRead whether the flight that runs now could be read
 * @property {Tell} tell shows why it does not fly
 */

/** How long a change to another page may take, in milliseconds, before this one counts as staying. */
const LEAVES_WITHIN = 10_000;

/** Whether a flight of the member's own starts from this page. */
let isStarting = false;

/**
 * Flies the shown route, from the source it has at the press, unless the page took another press until it
 * can fly.
 *
 * @param {RouteView} view the result
 * @param {() => unknown} show shows the flight that runs
 */
export async function fly(view, show) {
    await takeOff(async () => {
        view.renderStatus();
        const storable = await view.storable({ what: 'fly' }, () => memberFlight.read());
        if (!storable) return null;
        const { route, source, more: isRead } = storable;
        const tell = (/** @type {string | null} */ text) =>
            text === null ? view.renderStatus() : view.showProblem(text);
        return { route, source, isRead, tell };
    }, show);
}

/**
 * Starts a flight of the member's own and shows it. A press until it shows does nothing, so nobody is asked
 * about the flight that starts.
 *
 * @param {() => Promise<Departure | null>} find finds what to fly, null when the page took another press
 * @param {() => unknown} show shows the flight that runs, with a promise that ends once it does
 */
export async function takeOff(find, show) {
    if (isStarting) return;
    const departure = await find();
    if (!departure) return;
    isStarting = true;
    try {
        if (await flyRoute(departure)) await show();
    } finally {
        isStarting = false;
    }
}

/**
 * Goes to the page that shows the flight. This page stands until that one loads, and the kernel loads it
 * anew when the browser brings it back.
 *
 * @returns {Promise<void>} ends once the change should have happened
 */
export function goToFlight() {
    window.location.assign(FLIGHT_PAGE);
    return new Promise((resolve) => {
        window.setTimeout(resolve, LEAVES_WITHIN);
    });
}

/**
 * Flies a computed route. The member decides first about a flight that still runs.
 *
 * @param {Departure} departure what to fly
 * @returns {Promise<boolean>} whether the flight runs
 */
async function flyRoute({ route, source, isRead, tell }) {
    if (!isRead) {
        tell(routeText('flight.lost'));
        return false;
    }
    const { flight } = memberFlight;
    const sure =
        !flight ||
        (await showKrtConfirm(
            routeText('flight.replace.title'),
            routeText('flight.replace.text', flight.route?.title ?? ''),
            routeText('flight.replace'),
            routeText('flight.replace.not'),
        ));
    if (!sure) return false;
    const outcome = await memberFlight.start(
        { ...route, ...startedFrom(source) },
        flight?.id ?? null,
    );
    if (!outcome.ok) sayNotStarted(memberFlight, outcome, tell);
    return outcome.ok;
}
