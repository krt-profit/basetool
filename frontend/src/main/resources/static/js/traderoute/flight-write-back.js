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

/** Stores the route of a flight, in its source or as a new one, by the member's right (REQ-TRADE-148). */

import { showFrontendErrorToast, showKrtConfirm } from '/js/kernel/toast.js';
import { flightKey } from '/js/traderoute/flight-text.js';
import { storedRouteUrl, storedRoutesUrl } from '/js/traderoute/route-address.js';
import { writeBack } from '/js/traderoute/route-source.js';
import { routeText } from '/js/traderoute/route-text.js';

/** @import { FlightNotices } from '/js/traderoute/flight-notices.js' */
/** @import { Flight } from '/js/traderoute/flight-state.js' */
/** @import { FlightStore } from '/js/traderoute/flight-store.js' */
/** @import { LiveRoute } from '/js/traderoute/live-route.js' */
/** @import { LabelledKind } from '/js/traderoute/route-address.js' */
/** @import { Conflict } from '/js/traderoute/route-source.js' */
/** @import { FlownRoute } from '/js/traderoute/route-work.js' */
/** @import { RouteFetch } from '/js/traderoute/route-write.js' */

/**
 * A stored route a flight was started from.
 *
 * @typedef {Pick<ApiDto<'SavedRouteSummary'>, 'id' | 'name' | 'contentVersion'>
 *     & Pick<ApiDto<'UnitRouteSummary'>, 'unit' | 'manageable'>} StoredSource
 */

/**
 * A way to store the route.
 *
 * @typedef {{ way: 'update' | 'unit' | 'save', key: string }} StoreWay
 */

/**
 * What storing works with.
 *
 * @typedef {object} FlightWriteBackPorts
 * @property {RouteFetch} fetch the requests
 * @property {(route: LiveRoute, title: string) => unknown} save asks for a name and saves the route as
 *     the member's own
 * @property {(route: LiveRoute, title: string, unitId: string | null) => unknown} toUnit asks for a
 *     unit and adds the route to it
 */

/**
 * The stored route a flight was started from.
 *
 * @typedef {{ kind: LabelledKind, id: string, missionId?: string }} StoredFrom
 */

/**
 * Names the stored route a flight was started from.
 *
 * @param {Flight} flight the flight
 * @returns {StoredFrom | null} the route, or null for any other source
 */
function storedFrom({ sourceKind, savedRouteId, unitRouteId, mission }) {
    if (sourceKind === 'SAVED' && savedRouteId) return { kind: 'saved', id: savedRouteId };
    if (sourceKind === 'UNIT' && unitRouteId) return { kind: 'unit', id: unitRouteId };
    if (sourceKind === 'MISSION' && mission) {
        const { missionRouteId: id = '', missionId } = mission;
        return { kind: 'mission', id, missionId };
    }
    return null;
}

/**
 * Reads the stored route a flight was started from.
 *
 * @param {Pick<KrtFetchApi, 'getJson'>} fetch the requests
 * @param {StoredFrom} from the route
 * @returns {Promise<StoredSource | null>} the route as it is now, or null when it is gone
 */
async function readSource(fetch, from) {
    if (from.kind === 'mission') {
        return (await fetch.getJson(storedRouteUrl('mission', from))).summary;
    }
    /** @type {StoredSource[]} */
    const routes = await fetch.getJson(storedRoutesUrl(from.kind));
    return routes.find((route) => route.id === from.id) ?? null;
}

/** The texts of replacing the source, by its kind. */
const UPDATE_KEYS = /** @type {const} */ ({
    saved: 'action.update',
    unit: 'action.updateUnit',
    mission: 'action.updateMission',
});

/**
 * Names the route of a flight for a request.
 *
 * @param {Flight} flight the flight
 * @returns {FlownRoute} its id with the counter of the route
 */
const flown = ({ id = '', routeCounter = 0 }) => ({ flightId: id, routeCounter });

/** The text of saving the route as an own one, by the source of the flight. */
const SAVE_KEYS = /** @type {Record<string, string>} */ ({
    SAVED: 'flight.store.new',
    SHARED: 'action.saveOwn',
    UNIT: 'action.saveOwn',
    MISSION: 'action.saveOwn',
});

/** Stores the route of a flight. */
export class FlightWriteBack {
    /**
     * @param {FlightStore} store holds the flight
     * @param {FlightWriteBackPorts} ports what storing works with
     * @param {FlightNotices} notices takes what the view has to say about it
     * @param {() => void} draw draws the flight again
     */
    constructor(store, ports, notices, draw) {
        this.store = store;
        this.ports = ports;
        this.notices = notices;
        this.draw = draw;
        /** The source as it was last read, null when it is gone or unknown. */
        this.source = /** @type {StoredSource | null} */ (null);
        /** Whether the source is being replaced. */
        this.storing = false;
    }

    /**
     * Reads the source with the member's right on it.
     *
     * @param {Flight} flight the flight
     */
    async find(flight) {
        const from = storedFrom(flight);
        if (!from) return;
        try {
            this.source = await readSource(this.ports.fetch, from);
        } catch (_ignored) {
            this.source = null;
        }
        this.draw();
    }

    /**
     * Names the source of a flight.
     *
     * @param {Flight} flight the flight
     * @returns {StoredSource | null} the source as it was last read, null when it is gone, unknown or the
     *     one of another flight
     */
    sourceOf(flight) {
        return this.source?.id === storedFrom(flight)?.id ? this.source : null;
    }

    /**
     * Names the ways the member's right allows.
     *
     * @param {Flight} flight the flight
     * @returns {StoreWay[]} the ways, the source first
     */
    ways(flight) {
        const { sourceKind, mission } = flight;
        const source = this.sourceOf(flight);
        const kind = storedFrom(flight)?.kind;
        const allowed =
            kind === 'saved' || mission?.manages === true || source?.manageable === true;
        /** @type {StoreWay[]} */
        const ways = [{ way: 'save', key: SAVE_KEYS[sourceKind ?? ''] ?? 'action.save' }];
        if (kind === 'unit') ways.unshift({ way: 'unit', key: 'action.unitNew' });
        if (kind && source && allowed) ways.unshift({ way: 'update', key: UPDATE_KEYS[kind] });
        return ways;
    }

    /**
     * Stores the route. A dialog keeps to the state the member saw, until it was refused and showed why.
     *
     * @param {Flight} flight the flight as the member saw it
     * @param {string} way the way
     */
    act(flight, way) {
        let seen = flight;
        /** @type {LiveRoute} */
        const live = {
            current: () => flown(seen),
            renew: async () => {
                await this.store.read();
                seen = this.store.flight ?? seen;
                return routeText(flightKey(seen, 'flight.store.changed'));
            },
        };
        const source = this.sourceOf(flight);
        const title = source?.name ?? flight.route?.title ?? '';
        if (way === 'save') this.ports.save(live, title);
        if (way === 'unit') this.ports.toUnit(live, title, source?.unit?.id ?? null);
        if (way === 'update') return this.update(flight);
        return undefined;
    }

    /**
     * Replaces the content of the source once the member confirms it.
     *
     * @param {Flight} flight the flight as the member saw it
     */
    async update(flight) {
        const from = storedFrom(flight);
        const source = this.sourceOf(flight);
        if (!from || !source) return;
        const sure = await showKrtConfirm(
            routeText('flight.store.title'),
            routeText(flightKey(flight, 'flight.store.text'), source.name ?? ''),
            routeText('flight.store.replace'),
        );
        if (!sure || this.storing) return;
        this.storing = true;
        this.notices.forget('store');
        this.draw();
        await writeBack(
            storedRouteUrl(from.kind, from),
            { source: flown(flight), contentVersion: source.contentVersion },
            {
                fetch: this.ports.fetch,
                onStored: (route) => {
                    this.source = from.kind === 'mission' ? route.summary : route;
                },
                onConflict: (conflict) => void this.settle(flight, conflict),
            },
            { onLost: () => this.notices.tell('store', routeText('store.unknown')) },
        );
        this.storing = false;
        this.draw();
    }

    /**
     * Says why the source kept its content and reads both sides again.
     *
     * @param {Flight} flight the flight as the member saw it
     * @param {Conflict} conflict what the update met
     */
    async settle(flight, conflict) {
        showFrontendErrorToast(
            routeText(
                conflict === 'deleted'
                    ? 'conflict.deleted'
                    : flightKey(flight, 'flight.store.changed'),
            ),
        );
        await this.store.read();
        if (this.store.flight) await this.find(this.store.flight);
    }
}
