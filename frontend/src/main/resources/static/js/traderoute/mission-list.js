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

/** The list of a mission's routes as a dialog stores into it, with the order it builds on (REQ-TRADE-111). */

import { krtFetch } from '/js/kernel/krt-fetch.js';
import { missionRoutesUrl, storedRouteUrl } from '/js/traderoute/route-address.js';
import { cargoOf, figuresOf } from '/js/traderoute/route-content.js';
import { readMissionRoutes } from '/js/traderoute/route-reads.js';

/** @import { RouteList } from '/js/traderoute/known-routes.js' */

/** @typedef {ApiDto<'MissionRoutesResponse'>} MissionRoutes */
/** @typedef {ApiDto<'MissionRouteSummary'>} MissionRoute */

/**
 * The list with the state it was read in last.
 *
 * @typedef {RouteList<MissionRoute> & { today: () => MissionRoutes }} MissionList
 */

/**
 * Describes the routes of a mission as a list whose requests name the version of its order.
 *
 * @param {string} missionId the mission
 * @param {MissionRoutes} shown the routes as the member sees them
 * @param {(routes: MissionRoutes) => void} [onRead] hears of every later state
 * @returns {MissionList} the list
 */
export function missionList(missionId, shown, onRead) {
    const url = missionRoutesUrl(missionId);
    let today = shown;
    return {
        today: () => today,
        version: () => today.routesVersion,
        read: async () => {
            today = await readMissionRoutes(missionId);
            onRead?.(today);
            return today.routes ?? [];
        },
        holds: async (line, { figures, cargo }) => {
            if (figuresOf(line) !== figures) return false;
            if (cargo === null) return true;
            const stored = storedRouteUrl('mission', { id: line.id, missionId });
            /** @type {ApiDto<'MissionRouteDetail'> | null} */
            const detail = await krtFetch.getJson(stored).catch(() => null);
            return cargoOf(detail?.plan?.stops, line.ships) === cargo;
        },
    };
}
