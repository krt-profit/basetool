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

/** The flight of one mission route: reads it, shows it and opens it by the member's part (REQ-TRADE-162). */

import { krtFetch } from '/js/kernel/krt-fetch.js';
import { krtHtml } from '/js/kernel/krt-html.js';
import { showFrontendErrorToast, showFrontendSuccessToast } from '/js/kernel/toast.js';
import { flightAt } from '/js/traderoute/browser-flight.js';
import { cancelOpening, claimLayer } from '/js/traderoute/flight-claim.js';
import { showMissionEnd } from '/js/traderoute/flight-end.js';
import { openEntry } from '/js/traderoute/flight-entry.js';
import { openFlight } from '/js/traderoute/flight-layer.js';
import { flyRoute, sayNotStarted } from '/js/traderoute/flight-start.js';
import { flightTools } from '/js/traderoute/flight-tools.js';
import {
    crewedShips,
    endedLine,
    flightNotice,
    runningCard,
} from '/js/traderoute/mission-flight-card.js';
import { missionRights, ownShip } from '/js/traderoute/mission-flight-part.js';
import { computeRoute } from '/js/traderoute/mission-route-jobs.js';
import { oneAtATime } from '/js/traderoute/one-at-a-time.js';
import { FLIGHT_PAGE, storedRouteUrl } from '/js/traderoute/route-address.js';
import { routeText } from '/js/traderoute/route-text.js';

/** @import { RouteChoices } from '/js/traderoute/route-choices.js' */

/** @typedef {ApiDto<'MissionRoutesResponse'>} MissionRoutes */
/** @typedef {ApiDto<'FlightHistoryLine'>} EndedLine */

/**
 * What the flight works with.
 *
 * @typedef {object} MissionFlightPorts
 * @property {string} missionId the mission
 * @property {string} missionName what it is called
 * @property {() => MissionRoutes} routes the mission's routes as last read
 * @property {() => Promise<RouteChoices | null>} choices reads what names terminals, commodities and ships
 * @property {() => void} draw draws what shows the flight
 * @property {() => void} onChanged hears that the flight started or ended, which the routes do not tell yet
 */

/**
 * An opening of the flight's view.
 *
 * @typedef {object} Opening
 * @property {() => boolean} isDue whether nothing cancelled it
 * @property {string | undefined} unitId the unit whose card it was asked from, none for the opened plan
 */

/** The flight of a mission route. */
export class MissionFlight {
    /**
     * @param {string} routeId the mission route
     * @param {MissionFlightPorts} ports what the flight works with
     */
    constructor(routeId, ports) {
        this.routeId = routeId;
        this.ports = ports;
        this.url = storedRouteUrl('mission', { id: routeId, missionId: ports.missionId });
        this.store = flightAt(`${this.url}/flight`);
        /** The flight that ended last. */
        this.last = /** @type {EndedLine | null} */ (null);
        /** Whether the flight shows in its layer. */
        this.shown = false;
        this.alone = oneAtATime();
        this.opening = /** @type {Opening | null} */ (null);
        /** Why the last press did nothing, with the unit whose card holds the button. */
        this.notice = /** @type {{ text: string, unitId: string | undefined } | null} */ (null);
        this.store.listen((flight, { foreign, late, vague }) => {
            if (late) showFrontendSuccessToast(routeText('flight.late'));
            if (vague) showFrontendSuccessToast(routeText(`flight.vague.${vague}`));
            if (this.shown && foreign) {
                showFrontendSuccessToast(
                    routeText(flight ? 'mission.flight.foreign' : 'mission.flight.over'),
                );
            }
            ports.draw();
            if ((flight !== null) !== this.route().flown) ports.onChanged();
        });
    }

    /** @returns {ApiDto<'MissionRouteSummary'>} the mission route as last read */
    route() {
        return this.ports.routes().routes?.find(({ id }) => id === this.routeId) ?? {};
    }

    /**
     * Shows why a press did nothing.
     *
     * @param {string | undefined} unitId the unit whose card holds the button, none for the opened plan
     * @returns {import('/js/traderoute/flight-start.js').Tell} takes the reason
     */
    teller(unitId) {
        return (text) => {
            this.notice = text === null ? null : { text, unitId };
            this.ports.draw();
        };
    }

    /**
     * Renders why the last press on a button did nothing.
     *
     * @param {string} [unitId] the unit whose card holds the button, none for the opened plan
     * @returns {KrtHtml | null} the reason, or null where another button or none was pressed
     */
    noticeAt(unitId) {
        return this.notice && this.notice.unitId === unitId ? flightNotice(this.notice.text) : null;
    }

    /** Reads the flight while one runs, shows or may have started, and otherwise the one that ended last. */
    async read() {
        if (this.shown || this.route().flown || this.store.unsure) {
            await this.store.read();
            return;
        }
        try {
            /** @type {EndedLine[]} */
            const ended = await krtFetch.getJson(`${this.url}/flights`);
            this.last = ended[0] ?? null;
        } catch (_ignored) {
            return;
        }
        this.ports.draw();
    }

    /**
     * Renders the flight for the opened plan of its route.
     *
     * @param {RouteChoices} choices the choices, which know the ship types
     * @returns {KrtHtml} why the last press did nothing, and the running flight or the last one
     */
    markup(choices) {
        const { flown } = this.route();
        const { units = [], manageable = false } = this.ports.routes();
        const { flight } = this.store;
        const running =
            flight && runningCard(flight, crewedShips(flight, units, choices), manageable);
        const last = this.last && endedLine(this.last);
        return krtHtml`${this.noticeAt()}${flown ? running : last}`;
    }

    /**
     * Does what a button asks for. A second press waits for nothing and does nothing, unless the opening
     * it would wait for was cancelled.
     *
     * @param {string} action the action
     * @param {string} [unitId] the unit whose share shows first
     * @returns {Promise<void>} settles once it is done
     */
    act(action, unitId) {
        if (this.opening && !this.opening.isDue()) this.alone = oneAtATime();
        return this.alone(() => {
            this.opening = null;
            if (action === 'details') return this.showLast();
            this.notice = null;
            if (action === 'copy') return this.copy(unitId);
            const opening = { isDue: claimLayer(), unitId };
            this.opening = opening;
            return action === 'start' ? this.start(opening) : this.watch(opening);
        });
    }

    /** Cancels the opening that was asked for from the opened plan, which the member closes. */
    leavePlan() {
        if (this.opening?.isDue() && this.opening.unitId === undefined) cancelOpening();
    }

    /**
     * Starts the flight with the whole fleet and opens it. It stays started when the opening is cancelled.
     *
     * @param {Opening} opening the opening
     */
    async start(opening) {
        const outcome = await this.store.startShared();
        if (outcome.ok) await this.open(opening);
        else sayNotStarted(this.store, outcome, this.teller(opening.unitId));
    }

    /**
     * Opens the running flight.
     *
     * @param {Opening} opening the opening
     */
    async watch(opening) {
        const read = await this.store.read();
        if (!opening.isDue()) return;
        if (read && this.store.flight) {
            await this.open(opening);
            return;
        }
        this.teller(opening.unitId)(
            routeText(read ? 'mission.flight.over' : 'mission.flight.lost'),
        );
        if (read) this.ports.onChanged();
    }

    /**
     * Shows the flight in its layer, first with the share of the unit whose card asked for it.
     *
     * @param {Opening} opening the opening
     */
    async open({ isDue, unitId }) {
        const choices = await this.ports.choices();
        const { flight } = this.store;
        if (!isDue()) return;
        if (choices === null) {
            showFrontendErrorToast(routeText('mission.failed'));
            return;
        }
        if (!flight) return;
        const { units = [] } = this.ports.routes();
        openFlight({
            ...flightTools(choices),
            store: this.store,
            rights: missionRights,
            ship: ownShip(flight, units, unitId),
            fleet: crewedShips(flight, units, choices),
            heading: () => routeText('mission.flight.heading', this.ports.missionName),
            showEnd: (host, ended, close) =>
                showMissionEnd(host, ended, { entries: `${this.url}/flights`, close }),
            onClosed: () => {
                this.shown = false;
            },
        });
        this.shown = true;
    }

    /**
     * Flies the stored plan as a flight of the member's own.
     *
     * @param {string} [unitId] the unit whose card holds the button
     */
    async copy(unitId) {
        const found = await computeRoute(`${this.url}/copy`);
        if (found && (await flyRoute(found.route, null, this.teller(unitId)))) {
            window.location.assign(FLIGHT_PAGE);
        }
    }

    /** Shows what was traded on the last flight. */
    async showLast() {
        if (this.last) await openEntry(`${this.url}/flights/${this.last.id}`, null);
    }
}
