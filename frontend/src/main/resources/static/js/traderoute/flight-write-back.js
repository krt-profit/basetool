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
import { storedRouteUrl, storedRoutesUrl } from '/js/traderoute/route-address.js';
import { writeBack } from '/js/traderoute/route-source.js';
import { routeText } from '/js/traderoute/route-text.js';

/** @import { Flight } from '/js/traderoute/flight-state.js' */
/** @import { FlightStore } from '/js/traderoute/flight-store.js' */
/** @import { Conflict } from '/js/traderoute/route-source.js' */
/** @import { LiveRoute } from '/js/traderoute/route-storing.js' */
/** @import { FlownRoute } from '/js/traderoute/route-work.js' */

/**
 * A stored route a flight was started from.
 *
 * @typedef {ApiDto<'SavedRouteSummary'> & Pick<ApiDto<'UnitRouteSummary'>, 'unit' | 'manageable'>} StoredSource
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
 * @property {Pick<KrtFetchApi, 'write' | 'getJson'>} fetch the requests
 * @property {(route: LiveRoute, title: string) => unknown} save asks for a name and saves the route as
 *     the member's own
 * @property {(route: LiveRoute, title: string, unitId: string | null) => unknown} toUnit asks for a
 *     unit and adds the route to it
 */

/**
 * Names the stored route a flight was started from.
 *
 * @param {Flight} flight the flight
 * @returns {{ kind: 'saved' | 'unit', id: string } | null} its kind and id, or null for any other source
 */
function storedFrom({ sourceKind, savedRouteId, unitRouteId }) {
    if (sourceKind === 'SAVED' && savedRouteId) return { kind: 'saved', id: savedRouteId };
    if (sourceKind === 'UNIT' && unitRouteId) return { kind: 'unit', id: unitRouteId };
    return null;
}

/** The text of saving the route as an own one, by the source of the flight. */
const SAVE_KEYS = /** @type {Record<string, string>} */ ({
    SAVED: 'flight.store.new',
    SHARED: 'action.saveOwn',
    UNIT: 'action.saveOwn',
});

/** Stores the route of a flight. */
export class FlightWriteBack {
    /**
     * @param {FlightStore} store holds the flight
     * @param {FlightWriteBackPorts} ports what storing works with
     * @param {() => void} draw draws the flight again
     */
    constructor(store, ports, draw) {
        this.store = store;
        this.ports = ports;
        this.draw = draw;
        /** The source as it was last read, null when it is gone or unknown. */
        this.source = /** @type {StoredSource | null} */ (null);
        /** Whether the source is being replaced. */
        this.storing = false;
    }

    /** @returns {Flight} the flight */
    flight() {
        return this.store.flight ?? {};
    }

    /** @returns {FlownRoute} the route as the page shows it */
    flown() {
        const { id = '', routeCounter = 0 } = this.flight();
        return { flightId: id, routeCounter };
    }

    /** Reads the source with the member's right on it. */
    async find() {
        const from = storedFrom(this.flight());
        if (!from) return;
        try {
            /** @type {StoredSource[]} */
            const routes = await this.ports.fetch.getJson(storedRoutesUrl(from.kind));
            this.source = routes.find(({ id }) => id === from.id) ?? null;
        } catch (_ignored) {
            this.source = null;
        }
        this.draw();
    }

    /**
     * Names the ways the member's right allows.
     *
     * @returns {StoreWay[]} the ways, the source first
     */
    ways() {
        const { sourceKind = '' } = this.flight();
        const unit = sourceKind === 'UNIT';
        /** @type {StoreWay[]} */
        const ways = [{ way: 'save', key: SAVE_KEYS[sourceKind] ?? 'action.save' }];
        if (unit) ways.unshift({ way: 'unit', key: 'action.unitNew' });
        if (this.source && (!unit || this.source.manageable === true)) {
            ways.unshift({ way: 'update', key: unit ? 'action.updateUnit' : 'action.update' });
        }
        return ways;
    }

    /**
     * Stores the route as it is now.
     *
     * @param {string} way the way
     */
    act(way) {
        /** @type {LiveRoute} */
        const live = { current: () => this.flown(), refresh: () => this.store.read() };
        const title = this.source?.name ?? this.flight().route?.title ?? '';
        if (way === 'save') this.ports.save(live, title);
        if (way === 'unit') this.ports.toUnit(live, title, this.source?.unit?.id ?? null);
        if (way === 'update') return this.update();
        return undefined;
    }

    /** Replaces the content of the source once the member confirms it. */
    async update() {
        const from = storedFrom(this.flight());
        const { source } = this;
        if (!from || !source) return;
        const sure = await showKrtConfirm(
            routeText('flight.store.title'),
            routeText('flight.store.text', source.name ?? ''),
            routeText('flight.store.replace'),
        );
        if (!sure || this.storing) return;
        this.storing = true;
        this.draw();
        await writeBack(
            storedRouteUrl(from.kind, from),
            { source: this.flown(), contentVersion: source.contentVersion },
            {
                fetch: this.ports.fetch,
                onStored: (route) => {
                    this.source = route;
                },
                onConflict: (conflict) => this.settle(conflict),
            },
        );
        this.storing = false;
        this.draw();
    }

    /**
     * Says why the source kept its content and reads both sides again.
     *
     * @param {Conflict} conflict what the update met
     */
    settle(conflict) {
        showFrontendErrorToast(
            routeText(conflict === 'deleted' ? 'conflict.deleted' : 'flight.store.changed'),
        );
        void this.store.read();
        void this.find();
    }
}
