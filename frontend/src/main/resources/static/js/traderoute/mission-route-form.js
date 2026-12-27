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

/** The form of an opened mission route: its fleet, its fixed stops and its stop times (REQ-TRADE-099). */

import { krtHtml } from '/js/kernel/krt-html.js';
import { patchHtml } from '/js/kernel/krt-patch.js';
import { showFrontendErrorToast } from '/js/kernel/toast.js';
import {
    fleetTable,
    plannedFleet,
    readFleet,
    readStopTimes,
    stopTimes,
} from '/js/traderoute/mission-fleet-form.js';
import { FormEdits } from '/js/traderoute/mission-form-edits.js';
import { fixedStops, pinnedStops } from '/js/traderoute/mission-pinned-stops.js';
import { routeText } from '/js/traderoute/route-text.js';

/** @import { EditedParts } from '/js/traderoute/mission-form-edits.js' */

/**
 * What the form shows.
 *
 * @typedef {object} FormPorts
 * @property {() => ApiDto<'MissionRouteSummary'>} route the route as last read
 * @property {() => ApiDto<'MissionRoutesResponse'>} mission the mission's routes and units
 * @property {() => ApiDto<'MissionRouteDetail'> | null} detail the route with its stored plan as last
 *     read
 * @property {Map<string, ApiDto<'MeasuringDrivesDto'>>} drives the drives by ship type
 * @property {number} searchStops the most stops a search plans
 */

/** Draws the form and keeps what the manager changed in it until it is stored or discarded. */
export class MissionRouteForm {
    /**
     * @param {HTMLFormElement} element the form
     * @param {FormPorts} ports what it shows
     */
    constructor(element, ports) {
        this.element = element;
        this.ports = ports;
        this.edits = new FormEdits();
        /** The content version of the plan the form is based on. */
        this.version = /** @type {number | undefined} */ (undefined);
        this.shown = { fleet: krtHtml``, pins: krtHtml``, times: krtHtml`` };
        element.addEventListener('input', (event) => {
            const field = /** @type {HTMLElement} */ (event.target);
            this.edits.parts[field.closest('[data-fleet-unit]') ? 'fleet' : 'times'] = {};
        });
        element.addEventListener('click', (event) => {
            const button = /** @type {HTMLElement} */ (event.target).closest('button');
            const { missionPin, fleetDiscard } = button?.dataset ?? {};
            if (missionPin !== undefined) this.togglePin(missionPin);
            if (fleetDiscard !== undefined) this.discard();
        });
    }

    /** @returns {boolean} whether the form is based on another plan than the stored one */
    isOutdated() {
        return this.version !== this.ports.route().contentVersion;
    }

    /**
     * Draws the form. Changes that are based on an older plan stay as they are and say so; of others
     * only the unchanged parts are drawn anew.
     */
    draw() {
        const moved = this.isOutdated();
        const kept = this.edits.any();
        const fresh = moved && !kept;
        if (!moved || !kept) this.renew();
        const { fleet, pins, times } = this.shown;
        patchHtml(
            this.element,
            krtHtml`<h4 class="section-title">${routeText('mission.fleet')}</h4><div class="alert alert-warning route-status" role="alert" data-fleet-outdated${
                moved && kept ? '' : krtHtml` hidden`
            }><span>${routeText(
                'mission.fleet.outdated',
            )}</span><button type="button" class="btn btn-outline" data-fleet-discard>${routeText(
                'mission.fleet.discard',
            )}</button></div>${fleet}${pins}${times}${
                this.isManaged()
                    ? krtHtml`<div class="route-actions"><button type="submit" class="btn btn--cta">${routeText(
                          'mission.action.fleet',
                      )}</button></div>`
                    : ''
            }`,
            { fresh },
        );
        if (fresh) this.element.reset();
    }

    /** Takes the stored plan into every part the manager did not change. */
    renew() {
        const route = this.ports.route();
        const { units = [] } = this.ports.mission();
        const managed = this.isManaged();
        const { parts } = this.edits;
        this.version = route.contentVersion;
        if (!parts.fleet) {
            this.shown.fleet = krtHtml`<p${route.fleetChanged ? '' : krtHtml` hidden`}>${routeText(
                'mission.fleetChanged.hint',
            )}</p><p${route.fleetSelected ? krtHtml` hidden` : ''}>${routeText(
                'mission.noFleet.hint',
            )}</p><div${managed && units.length === 0 ? krtHtml` hidden` : ''}>${
                managed ? fleetTable(units, route, this.ports.drives) : plannedFleet(route)
            }</div>`;
        }
        if (!parts.times) this.shown.times = stopTimes(route.stopTimes, managed);
        this.renewPins();
    }

    /** Takes the stops of the stored plan with the fixed ones the manager chose. */
    renewPins() {
        const detail = this.ports.detail();
        this.shown.pins =
            this.isManaged() && detail
                ? pinnedStops(detail, this.ports.searchStops, this.edits.parts.pins)
                : krtHtml``;
    }

    /** @returns {boolean} whether the member may change the route, which nobody may in a past mission */
    isManaged() {
        const { manageable, frozen } = this.ports.mission();
        return manageable === true && frozen !== true;
    }

    /**
     * Fixes the stops at a terminal or frees them.
     *
     * @param {string} terminalId the terminal
     */
    togglePin(terminalId) {
        const pins = this.pins();
        this.edits.parts.pins = pins.includes(terminalId)
            ? pins.filter((id) => id !== terminalId)
            : [...pins, terminalId];
        this.renewPins();
        this.draw();
    }

    /** Gives up the changes and shows the stored plan. */
    discard() {
        this.edits.clear();
        this.version = undefined;
        this.draw();
    }

    /**
     * Keeps changes from being used that are based on an older plan.
     *
     * @returns {boolean} whether they are, which the manager was told
     */
    refuseOutdated() {
        if (!this.isOutdated()) return false;
        this.draw();
        showFrontendErrorToast(routeText('mission.fleet.outdated'));
        return true;
    }

    /**
     * Takes note that the page itself replaced the plan. What the new plan does not hold stays an
     * unsaved change, now based on the new plan.
     *
     * @param {Partial<EditedParts>} held the changes the new plan holds
     * @param {number | undefined} before the version of the replaced plan
     * @param {number | undefined} after the version of the new one
     */
    stored(held, before, after) {
        this.edits.settle(held);
        if (this.edits.any() && this.version === before) this.version = after;
    }

    /** @returns {ReturnType<typeof readFleet>} the chosen fleet */
    fleet() {
        return readFleet(this.element);
    }

    /** @returns {ReturnType<typeof readStopTimes>} the typed stop times */
    stopTimes() {
        return readStopTimes(this.element);
    }

    /** @returns {string[]} the terminals whose stops keep their position */
    pins() {
        const plan = this.ports.detail()?.plan;
        return plan ? fixedStops(plan, this.ports.searchStops, this.edits.parts.pins) : [];
    }
}
