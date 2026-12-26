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

/** Compares who flies a mission's plan, and how, with what was sent (REQ-TRADE-111). */

/** @import { RouteJob } from '/js/traderoute/route-job.js' */

/** @typedef {ApiDto<'RouteStopTimes'>} StopTimes */
/** @typedef {Pick<ApiDto<'MissionRouteSummary'>, 'ships' | 'stopTimes'>} PlannedFlight */

/**
 * How a ship flies a route.
 *
 * @typedef {object} ShipFlight
 * @property {number | null} startingCapital the aUEC it starts with, null without a limit
 * @property {number} reservedScu the hold that stays empty
 * @property {string | null} chosenDriveId the drive chosen for the route, null for the ship's own one
 * @property {string | null} driveId the drive the plan counts with, null for one the member may not see
 */

/**
 * How a computed route is flown.
 *
 * @typedef {object} RouteFlight
 * @property {ShipFlight[]} ships its ships
 * @property {StopTimes | undefined} stopTimes the minutes it stops
 */

/**
 * Lists the units that fly a mission route.
 *
 * @param {PlannedFlight} route the route
 * @returns {string[]} their ids, none for a route without a fleet
 */
export function unitsOf({ ships = [] }) {
    return ships.flatMap(({ unitId }) => unitId ?? []);
}

/**
 * Reads how the routes of a job are flown.
 *
 * @param {RouteJob} job the job
 * @returns {RouteFlight} the ships with their entries, and the stop times
 */
export function flightOf({ ships = [], request }) {
    const entries = (request?.ships ?? []).flatMap((entry) =>
        Array.from({ length: entry.count ?? 1 }, () => entry),
    );
    return {
        ships: ships.map(({ values }, position) => {
            const { startingCapital, reservedScu, quantumDriveId } = entries[position] ?? {};
            return {
                startingCapital: startingCapital ?? null,
                reservedScu: reservedScu ?? 0,
                chosenDriveId: quantumDriveId ?? null,
                driveId: values?.drive?.itemId ?? null,
            };
        }),
        stopTimes: request?.stopTimes,
    };
}

/**
 * Writes down the minutes of stop times. A minute that is left out is missing here too, so it never
 * equals the default that is stored for it.
 *
 * @param {StopTimes | undefined} times the stop times
 * @returns {string[][]} the minutes by the kind of place
 */
function minutesOf(times) {
    return [times?.stopOverheads, times?.convoySurcharges].map((minutes) =>
        Object.entries(minutes ?? {})
            .filter(([, value]) => value !== null)
            .map(([kind, value]) => `${kind}:${value}`)
            .toSorted(),
    );
}

/**
 * Whether a mission route is flown as a computed one was sent. A plan without a fleet keeps no starting
 * capital, and may keep a chosen drive only as the one it counts with.
 *
 * @param {PlannedFlight} stored the mission route
 * @param {RouteFlight} sent how the computed route is flown
 * @param {(string | undefined)[]} units the units it was sent for, in the order of its ships
 * @returns {boolean} true for the same units, starting capitals, reserves, drives and stop times
 */
export function isFlownAs(stored, { ships, stopTimes }, units) {
    const hasFleet = units.length > 0;
    const written = (/** @type {(ShipFlight & { unitId?: string })[]} */ fleet) =>
        fleet.map(({ unitId, startingCapital, reservedScu, chosenDriveId, driveId }) => [
            unitId ?? null,
            hasFleet ? startingCapital : null,
            reservedScu,
            hasFleet ? chosenDriveId : null,
            driveId,
        ]);
    const today = (stored.ships ?? []).map((ship) => ({
        unitId: ship.unitId,
        startingCapital: ship.startingCapital ?? null,
        reservedScu: ship.reservedScu ?? 0,
        chosenDriveId: ship.quantumDriveId ?? null,
        driveId: ship.drive?.itemId ?? null,
    }));
    const wanted = ships.map((ship, position) => ({ ...ship, unitId: units[position] }));
    return (
        JSON.stringify([written(today), minutesOf(stored.stopTimes)]) ===
        JSON.stringify([written(wanted), minutesOf(stopTimes)])
    );
}
