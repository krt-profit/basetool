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
import { askLast } from '/js/kernel/last-wish.js';
import { flightAt } from '/js/traderoute/browser-flight.js';
import { showMissionEnd } from '/js/traderoute/flight-end.js';
import { openEntry } from '/js/traderoute/flight-entry.js';
import { sayChanges } from '/js/traderoute/flight-following.js';
import { openFlight } from '/js/traderoute/flight-layer.js';
import { flyRoute, sayNotStarted } from '/js/traderoute/flight-start.js';
import { hiddenText, wordText } from '/js/traderoute/flight-text.js';
import { flightTools } from '/js/traderoute/flight-tools.js';
import { memberFlight } from '/js/traderoute/member-flight.js';
import {
    crewedShips,
    endedLine,
    flightNotice,
    runningCard,
} from '/js/traderoute/mission-flight-card.js';
import { CREW, missionRights, ownShip } from '/js/traderoute/mission-flight-part.js';
import { computeRoute } from '/js/traderoute/mission-route-jobs.js';
import { addressPart, FLIGHT_PAGE, storedRouteUrl } from '/js/traderoute/route-address.js';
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
 * @property {() => Promise<RouteChoices>} choices reads what names terminals, commodities and ships
 * @property {() => void} draw draws what shows the flight
 * @property {() => void} onChanged hears that the flight started or ended, which the routes do not tell yet
 */

/** What tells the texts of these flights from those of a member's own. */
const OF_MISSION = { mission: true };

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
        /** Whether the running flight shows in its layer, which shows its end afterwards. */
        this.shown = false;
        /** Whether a copy of the plan starts right now as a flight of the member's own. */
        this.isCopying = false;
        /** Why the last press did nothing, with the unit whose card holds the button. */
        this.notice = /** @type {{ text: string, unitId: string | undefined } | null} */ (null);
        sayChanges(this.store, OF_MISSION, () => this.shown);
        this.store.listen(() => {
            ports.draw();
            if (this.isOutdated) ports.onChanged();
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
     * Renders why the last press on a button did nothing, or else what the page has to say about a write to
     * the running flight, whose view may be closed.
     *
     * @param {string} [unitId] the unit whose card holds the button, none for the plan
     * @param {boolean} [tellsWrites] whether this is a place that tells of the writes
     * @returns {KrtHtml | null} the notice, or null without one
     */
    noticeAt(unitId, tellsWrites = true) {
        if (this.notice && this.notice.unitId === unitId) return flightNotice(this.notice.text);
        const text = tellsWrites && this.store.flight && wordText(this.store);
        return text ? flightNotice(text) : null;
    }

    /** @returns {boolean} whether the routes tell that the flight started or ended since it was read */
    get isOutdated() {
        return (this.store.flight !== null) !== (this.route().flown === true);
    }

    /** @returns {boolean} whether the page has to follow the flight although its plan is closed */
    get follows() {
        return this.shown || this.store.waits;
    }

    /**
     * Reads the flight while the page follows it, knows one or one runs, and the one that ended last while
     * none runs.
     */
    async read() {
        const { flown } = this.route();
        if (this.follows || flown || this.store.flight) await this.store.read();
        if (!flown || !this.store.flight) await this.readLast();
    }

    /** Reads the flight that ended last. */
    async readLast() {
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
        const shown =
            flown && flight
                ? runningCard(flight, crewedShips(flight, units, choices), manageable)
                : this.last && endedLine(this.last);
        return krtHtml`${this.noticeAt()}${shown}`;
    }

    /**
     * Does what a button asks for. A second press starts nothing twice.
     *
     * @param {string} action the action
     * @param {string} [unitId] the unit whose share shows first
     * @returns {Promise<void>} settles once it is done
     */
    act(action, unitId) {
        if (action === 'details') return this.showLast();
        if (action === 'copy') return this.copy(unitId);
        return action === 'start' ? this.start(unitId) : this.watch(unitId);
    }

    /**
     * Starts the flight with the whole fleet and opens it.
     *
     * @param {string} [unitId] the unit whose share shows first
     */
    async start(unitId) {
        await this.show(unitId, async (_isDue, tell) => {
            const outcome = await this.store.startShared();
            if (!outcome.ok) sayNotStarted(this.store, outcome, tell, OF_MISSION);
            return outcome.ok;
        });
    }

    /**
     * Opens the running flight.
     *
     * @param {string} [unitId] the unit whose share shows first
     */
    async watch(unitId) {
        await this.show(unitId, async (isDue, tell) => {
            const read = await this.store.read();
            if (read && this.store.flight) return true;
            const over = this.store.hidden ? hiddenText() : routeText('mission.flight.over');
            if (isDue()) tell(read ? over : routeText('mission.flight.lost'));
            if (read) this.ports.onChanged();
            return false;
        });
    }

    /**
     * Opens the layer once the flight runs, unless the page took another press until then. The button
     * pressed last says whose share shows and gets the reason.
     *
     * @param {string | undefined} unitId the unit whose share shows first
     * @param {(isDue: () => boolean, tell: import('/js/traderoute/flight-start.js').Tell) =>
     *     Promise<boolean>} isFlying makes sure that the flight runs, or says why it does not
     */
    async show(unitId, isFlying) {
        const wish = this.wish('flight', unitId);
        const choices = await askLast(wish, async (isDue) => {
            this.notice = null;
            const tell = (/** @type {string | null} */ text) => this.teller(wish.unitId)(text);
            return (await isFlying(isDue, tell)) ? this.ports.choices() : null;
        });
        if (choices) this.open(choices, wish.unitId);
    }

    /**
     * Names what a button waits for.
     *
     * @param {string} what what it opens
     * @param {string | undefined} unitId the unit whose card holds the button, none for the opened plan
     * @returns {import('/js/kernel/last-wish.js').Wish} the wish
     */
    wish(what, unitId) {
        return { what, of: this.routeId, from: unitId && CREW, unitId };
    }

    /**
     * Shows the flight in its layer.
     *
     * @param {RouteChoices} choices the choices, which know the terminals and commodities
     * @param {string} [unitId] the unit whose share shows first
     */
    open(choices, unitId) {
        const { flight } = this.store;
        if (!flight) return;
        const { units = [] } = this.ports.routes();
        openFlight({
            ...flightTools(choices),
            store: this.store,
            rights: missionRights,
            ship: ownShip(flight, units, unitId),
            fleet: crewedShips(flight, units, choices),
            heading: () => routeText('mission.flight.heading', this.ports.missionName),
            showEnd: (host, ended, close) => {
                this.shown = false;
                return showMissionEnd(host, ended, { entries: `${this.url}/flights`, close });
            },
            onClosed: () => {
                this.shown = false;
                void this.read();
            },
        });
        this.shown = true;
    }

    /**
     * Flies the stored plan as a flight of the member's own, unless the page takes another press until it can.
     * A press while that flight starts does nothing.
     *
     * @param {string} [unitId] the unit whose card holds the button
     */
    async copy(unitId) {
        if (this.isCopying) return;
        this.notice = null;
        const wish = this.wish('fly', unitId);
        const found = await askLast(wish, async () => {
            const { route } = await computeRoute(`${this.url}/copy`);
            return { route, isRead: await memberFlight.read() };
        });
        if (!found) return;
        this.isCopying = true;
        try {
            const { route, isRead } = found;
            const isFlying = await flyRoute(route, null, isRead, this.teller(wish.unitId));
            if (isFlying) window.location.assign(FLIGHT_PAGE);
        } finally {
            this.isCopying = false;
        }
    }

    /** Shows what was traded on the last flight. */
    async showLast() {
        if (this.last) await openEntry(`${this.url}/flights/${addressPart(this.last.id)}`, null);
    }
}
