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

/** The fleet and the stop times of a mission route (REQ-TRADE-099, REQ-TRADE-112). */

import { krtHtml } from '/js/kernel/krt-html.js';
import { localisedName } from '/js/kernel/krt-localised-name.js';
import { decimal, money } from '/js/traderoute/route-format.js';
import { routeText } from '/js/traderoute/route-text.js';

/** @typedef {ApiDto<'MissionFleetUnit'>} FleetUnit */

/**
 * One ship of a fleet as the manager asks for it.
 *
 * @typedef {object} FleetEntry
 * @property {string} unitId the mission unit
 * @property {number | null} startingCapital what it spends, null for no limit
 * @property {number} reservedScu the hold it keeps free
 * @property {string | null} quantumDriveId the drive to plan with, null for its own
 */

/** @typedef {ApiDto<'MissionRouteSummary'>} MissionRoute */
/** @typedef {ApiDto<'MissionRouteShip'>} MissionShip */
/** @typedef {ApiDto<'RouteStopTimes'>} StopTimes */
/** @typedef {ApiDto<'MeasuringDrivesDto'>} Drives */

/** The most units of a fleet. */
export const LARGEST_FLEET = 10;

/** The two lists of minutes with the text of each. */
const MINUTE_LISTS = /** @type {const} */ ({
    stopOverheads: 'mission.times.overhead',
    convoySurcharges: 'mission.times.surcharge',
});

/** The kinds of place with the name of their text. */
const PLACE_KINDS = /** @type {const} */ ({
    spaceStation: 'SPACE_STATION',
    city: 'CITY',
    outpost: 'OUTPOST',
    other: 'OTHER',
});

/**
 * Lists the units a fleet starts with: those of the plan, or every unit that can join.
 *
 * @param {FleetUnit[]} units the units of the mission
 * @param {MissionRoute | null} route the mission route, null for a new one
 * @returns {Set<string>} the ids of the units
 */
export function startingFleet(units, route) {
    const flying = new Set((route?.ships ?? []).map(({ unitId }) => unitId));
    const open = units.filter(({ obstacle }) => !obstacle);
    const chosen = route?.fleetSelected ? open.filter(({ id }) => flying.has(id)) : open;
    return new Set(chosen.slice(0, LARGEST_FLEET).map(({ id }) => /** @type {string} */ (id)));
}

/**
 * Makes the entries of a fleet whose ships fly as they are.
 *
 * @param {FleetUnit[]} units the units of the mission
 * @param {Set<string>} chosen the ids of the units that fly
 * @returns {FleetEntry[]} the entries
 */
export function plainFleet(units, chosen) {
    return units
        .filter(({ id }) => chosen.has(id ?? ''))
        .map(({ id }) => ({
            unitId: /** @type {string} */ (id),
            startingCapital: null,
            reservedScu: 0,
            quantumDriveId: null,
        }));
}

/**
 * Renders the ship of a unit.
 *
 * @param {FleetUnit} unit the unit
 * @returns {KrtHtml} its ship with the owner and the hold, or why it cannot join
 */
function shipOf({ shipTypeName, shipTypeNameDe, owner, countsAsType, scu = 0, obstacle }) {
    const type = shipTypeName ? localisedName(shipTypeName, shipTypeNameDe) : '';
    const details = [
        owner?.effectiveName,
        countsAsType ? routeText('mission.countsAsType') : '',
        obstacle ? routeText(`refusal.${obstacle}`) : `${decimal(scu)} SCU`,
    ].filter(Boolean);
    return krtHtml`${type} <span class="text-muted">${details.join(' · ')}</span>`;
}

/**
 * Renders the choice of a unit's drive.
 *
 * @param {FleetUnit} unit the unit
 * @param {string | null | undefined} chosen the chosen drive
 * @param {Drives | undefined} listed the drives that fit, left out until they are read
 * @returns {KrtHtml} the field; the first option is the ship's own drive
 */
function driveField({ name }, chosen, listed) {
    const drives = listed?.drives ?? [];
    const kept = chosen && !drives.some(({ id }) => id === chosen);
    return krtHtml`<select data-fleet-drive aria-label="${routeText('mission.of', routeText('ship.drive'), name ?? '')}"><option value="">${routeText(
        'drive.own',
    )}</option>${kept ? krtHtml`<option value="${chosen}" selected>${routeText('drive.chosen')}</option>` : ''}${drives.map(
        (drive) =>
            krtHtml`<option value="${drive.id}"${drive.id === chosen ? krtHtml` selected` : ''}>${localisedName(drive.name, drive.nameDe)}</option>`,
    )}</select>`;
}

/**
 * Renders a field that takes a whole number.
 *
 * @param {string} attribute the attribute the form finds it by
 * @param {string} name what it asks for
 * @param {number | null | undefined} value its value
 * @param {string} [placeholder] what an empty field stands for
 * @returns {KrtHtml} the field
 */
function numberField(attribute, name, value, placeholder = '') {
    return krtHtml`<input type="text" data-number-input inputmode="numeric" min="0" step="1" data-fleet-field="${attribute}" aria-label="${name}" placeholder="${placeholder}" value="${value ?? ''}">`;
}

/**
 * Renders the fleet as a table of all units, and nothing for a mission without units.
 *
 * @param {FleetUnit[]} units the units of the mission
 * @param {MissionRoute | null} route the mission route, null for a new one
 * @param {Map<string, Drives>} drives the drives by ship type
 * @returns {KrtHtml} the table with a field per choice of the manager
 */
export function fleetTable(units, route, drives) {
    if (units.length === 0) return krtHtml``;
    const chosen = startingFleet(units, route);
    const flying = new Map((route?.ships ?? []).map((ship) => [ship.unitId, ship]));
    const columns = ['unit', 'ship', 'capital', 'reserve', 'drive'].map((key) =>
        routeText(`mission.column.${key}`),
    );
    const cell = (/** @type {number} */ column, /** @type {KrtHtml} */ content) =>
        krtHtml`<td data-label="${columns[column]}">${content}</td>`;
    return krtHtml`<table class="data-table data-table--stack"><caption class="visually-hidden">${routeText(
        'mission.fleet',
    )}</caption><thead><tr>${columns.map((name) => krtHtml`<th scope="col">${name}</th>`)}</tr></thead><tbody>${units.map(
        (unit) => {
            const { id = '', name = '', obstacle } = unit;
            const entry = flying.get(id);
            const of = (/** @type {string} */ key) =>
                routeText('mission.of', routeText(`mission.column.${key}`), name);
            return krtHtml`<tr data-fleet-unit="${id}"${obstacle ? krtHtml` class="mission-fleet--closed"` : ''}><td><label><input type="checkbox" data-fleet-flies${
                chosen.has(id) ? krtHtml` checked` : ''
            }${obstacle ? krtHtml` disabled` : ''}> ${name}</label></td>${cell(1, shipOf(unit))}${
                obstacle
                    ? krtHtml`<td colspan="3"></td>`
                    : krtHtml`${cell(2, numberField('startingCapital', of('capital'), entry?.startingCapital, routeText('ship.unlimited')))}${cell(
                          3,
                          numberField('reservedScu', of('reserve'), entry?.reservedScu ?? 0),
                      )}${cell(4, driveField(unit, entry?.quantumDriveId, drives.get(unit.shipTypeId ?? '')))}`
            }</tr>`;
        },
    )}</tbody></table>`;
}

/**
 * Renders the ships of the plan for those who change nothing.
 *
 * @param {MissionRoute} route the mission route
 * @returns {KrtHtml} the table
 */
export function plannedFleet({ ships = [] }) {
    const columns = ['unit', 'ship', 'capital', 'reserve'].map((key) =>
        routeText(`mission.column.${key}`),
    );
    return krtHtml`<table class="data-table data-table--stack"><caption class="visually-hidden">${routeText(
        'mission.fleet',
    )}</caption><thead><tr>${columns.map((name) => krtHtml`<th scope="col">${name}</th>`)}</tr></thead><tbody>${ships.map(
        (ship) =>
            krtHtml`<tr><td>${ship.unitName ?? '–'}</td><td data-label="${columns[1]}">${localisedName(
                ship.shipTypeName,
                ship.shipTypeNameDe,
            )} <span class="text-muted">${(ship.changes ?? [])
                .map((change) => routeText(`mission.change.${change}`))
                .join(' · ')}</span></td><td data-label="${columns[2]}">${
                typeof ship.startingCapital === 'number'
                    ? money(ship.startingCapital)
                    : routeText('ship.unlimited')
            }</td><td data-label="${columns[3]}">${`${decimal(ship.reservedScu ?? 0)} SCU`}</td></tr>`,
    )}</tbody></table>`;
}

/**
 * Renders the stop times of a route.
 *
 * @param {StopTimes | undefined} times the minutes
 * @param {boolean} editable whether the member may change them
 * @returns {KrtHtml} the table, folded
 */
export function stopTimes(times, editable) {
    const lists = /** @type {(keyof typeof MINUTE_LISTS)[]} */ (Object.keys(MINUTE_LISTS));
    const kinds = /** @type {(keyof typeof PLACE_KINDS)[]} */ (Object.keys(PLACE_KINDS));
    return krtHtml`<details class="route-group"><summary><span class="route-group__name">${routeText(
        'mission.times',
    )}</span></summary><table class="data-table data-table--stack"><thead><tr><th scope="col">${routeText(
        'mission.times.place',
    )}</th>${lists.map((list) => krtHtml`<th scope="col">${routeText(MINUTE_LISTS[list])}</th>`)}</tr></thead><tbody>${kinds.map(
        (kind) => {
            const place = routeText(`kind.${PLACE_KINDS[kind]}`);
            return krtHtml`<tr><td>${place}</td>${lists.map((list) => {
                const name = routeText(MINUTE_LISTS[list]);
                const minutes = times?.[list]?.[kind];
                return krtHtml`<td data-label="${name}">${
                    editable
                        ? numberField(
                              `${list}.${kind}`,
                              routeText('mission.of', name, place),
                              minutes,
                          )
                        : minutes
                }</td>`;
            })}</tr>`;
        },
    )}</tbody></table>${editable ? krtHtml`<p class="form-hint">${routeText('mission.times.hint')}</p>` : ''}</details>`;
}

/**
 * Reads a number field.
 *
 * @param {ParentNode} from the part of the form that holds it
 * @param {string} attribute the attribute it is found by
 * @returns {number | null} its number, null for an empty field
 */
function numberOf(from, attribute) {
    const field = /** @type {HTMLInputElement | null} */ (
        from.querySelector(`[data-fleet-field="${attribute}"]`)
    );
    return field && field.value.trim() !== '' ? Number(field.value) : null;
}

/**
 * Reads the fleet the manager chose.
 *
 * @param {ParentNode} form the form
 * @returns {FleetEntry[]} the entries in the order of the table
 */
export function readFleet(form) {
    return [...form.querySelectorAll('[data-fleet-unit]')]
        .filter(
            (row) =>
                /** @type {HTMLInputElement} */ (row.querySelector('[data-fleet-flies]')).checked,
        )
        .map((row) => ({
            unitId: /** @type {string} */ (row.getAttribute('data-fleet-unit')),
            startingCapital: numberOf(row, 'startingCapital'),
            reservedScu: numberOf(row, 'reservedScu') ?? 0,
            quantumDriveId:
                /** @type {HTMLSelectElement} */ (row.querySelector('[data-fleet-drive]')).value ||
                null,
        }));
}

/**
 * Reads the stop times the manager typed.
 *
 * @param {ParentNode} form the form
 * @returns {StopTimes} the minutes; an empty field is left out and takes its default
 */
export function readStopTimes(form) {
    const minutes = (/** @type {keyof typeof MINUTE_LISTS} */ list) =>
        Object.fromEntries(
            Object.keys(PLACE_KINDS)
                .map((kind) => [kind, numberOf(form, `${list}.${kind}`)])
                .filter(([, value]) => value !== null),
        );
    return {
        stopOverheads: minutes('stopOverheads'),
        convoySurcharges: minutes('convoySurcharges'),
    };
}
