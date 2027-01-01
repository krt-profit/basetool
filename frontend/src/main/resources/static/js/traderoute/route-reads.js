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

/** Reads what the pages of the route tool share: the choices, the ships and their drives. */

import { krtFetch } from '/js/kernel/krt-fetch.js';
import { StopRatings } from '/js/traderoute/rating-objects.js';
import { addressPart, missionRoutesUrl } from '/js/traderoute/route-address.js';
import { RouteChoices } from '/js/traderoute/route-choices.js';

/** @typedef {ApiDto<'OwnStopRating'>} OwnStopRating */

/** The address of the stop ratings. */
export const RATINGS = '/api/proxy/trade-routes/ratings';

/** The address of the choices. */
const CHOICES = '/api/proxy/trade-routes/choices';

/**
 * Reads the switch even while the route tool is off.
 *
 * @returns {Promise<boolean>} whether the tool is on
 */
export async function readRouteSwitch() {
    return (await krtFetch.getJson('/api/proxy/trade-routes/state')) === true;
}

/**
 * Reads what a route can name and the member's ships.
 *
 * @returns {Promise<RouteChoices>} the choices
 */
export async function readRouteChoices() {
    const [choices, ships] = await Promise.all([
        krtFetch.getJson(CHOICES),
        krtFetch.getJson(`${CHOICES}/ships?summary=true`),
    ]);
    return new RouteChoices(choices, ships);
}

/**
 * Reads a selected hangar ship with its current outfits.
 *
 * @param {string} shipId the ship
 * @param {AbortSignal} signal cancelled when the ship leaves the draft
 * @returns {Promise<ApiDto<'OwnShipChoice'>>} the complete choice
 */
export async function readShip(shipId, signal) {
    /** @type {ApiDto<'OwnShipChoice'> | null} */
    const ship = await krtFetch.getJson(`${CHOICES}/ships/${addressPart(shipId)}`, { signal });
    if (ship?.id !== shipId || ship.loadoutSummary || !Array.isArray(ship.loadouts)) {
        throw new Error('Incomplete ship choice');
    }
    return ship;
}

/**
 * Reads what a route can name without the member's ships.
 *
 * @returns {Promise<RouteChoices>} the choices
 */
export async function readPlaceChoices() {
    return new RouteChoices(await krtFetch.getJson(CHOICES), {});
}

/**
 * Reads the aggregates of all places and terminals and the member's own newest reports.
 *
 * @param {string[]} [terminalIds] the terminals whose availability is read as well
 * @returns {Promise<StopRatings>} the ratings
 */
export async function readRatings(terminalIds = []) {
    const query = new URLSearchParams(terminalIds.map((id) => ['terminalId', id]));
    const url = terminalIds.length > 0 ? `${RATINGS}?${query}` : RATINGS;
    return new StopRatings(await krtFetch.getJson(url));
}

/**
 * Reads the member's own counting reports.
 *
 * @returns {Promise<OwnStopRating[]>} the reports, the newest first
 */
export function readOwnReports() {
    return krtFetch.getJson(`${RATINGS}/mine`);
}

/**
 * Reads the units a member can add a route to.
 *
 * @param {Pick<KrtFetchApi, 'getJson'>} fetch the requests
 * @returns {Promise<Required<ApiDto<'UnitRouteTarget'>>[]>} the units with their taken places
 */
export function readUnitTargets(fetch) {
    return fetch.getJson('/api/proxy/trade-routes/unit/targets');
}

/**
 * Reads the drives that fit a ship type.
 *
 * @param {string} shipTypeId the ship type
 * @returns {Promise<ApiDto<'MeasuringDrivesDto'>>} the drives
 */
export function readDrives(shipTypeId) {
    return krtFetch.getJson(`${CHOICES}/ship-types/${addressPart(shipTypeId)}/drives`);
}

/**
 * Reads the member's saved routes.
 *
 * @returns {Promise<ApiDto<'SavedRouteSummary'>[]>} the routes, last opened first
 */
export function readSavedRoutes() {
    return krtFetch.getJson('/api/proxy/trade-routes/saved');
}

/**
 * Reads the routes of a unit.
 *
 * @param {string} unitId the unit
 * @returns {Promise<ApiDto<'UnitRouteSummary'>[]>} the routes by name
 */
export function readUnitRoutes(unitId) {
    return krtFetch.getJson(
        `/api/proxy/trade-routes/unit?${new URLSearchParams({ orgUnitId: unitId })}`,
    );
}

/**
 * Reads the routes the member shares.
 *
 * @returns {Promise<ApiDto<'SharedRouteSummary'>[]>} the shares with their codes
 */
export function readSharedRoutes() {
    return krtFetch.getJson('/api/proxy/trade-routes/shared');
}

/**
 * Reads the routes of a mission with the version of their order.
 *
 * @param {string} missionId the mission
 * @returns {Promise<ApiDto<'MissionRoutesResponse'>>} the routes
 */
export function readMissionRoutes(missionId) {
    return krtFetch.getJson(missionRoutesUrl(missionId));
}
