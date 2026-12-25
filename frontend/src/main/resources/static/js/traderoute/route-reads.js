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
import { RouteChoices } from '/js/traderoute/route-choices.js';

/** The address of the choices. */
const CHOICES = '/api/proxy/trade-routes/choices';

/**
 * Reads what a route can name and the member's ships.
 *
 * @returns {Promise<RouteChoices>} the choices
 */
export async function readRouteChoices() {
    const [choices, ships] = await Promise.all([
        krtFetch.getJson(CHOICES),
        krtFetch.getJson(`${CHOICES}/ships`),
    ]);
    return new RouteChoices(choices, ships);
}

/**
 * Reads the drives that fit a ship type.
 *
 * @param {string} shipTypeId the ship type
 * @returns {Promise<ApiDto<'MeasuringDrivesDto'>>} the drives
 */
export function readDrives(shipTypeId) {
    return krtFetch.getJson(`${CHOICES}/ship-types/${shipTypeId}/drives`);
}

/**
 * Counts the member's saved routes.
 *
 * @returns {Promise<number>} how many they keep
 */
export async function countSavedRoutes() {
    return (await krtFetch.getJson('/api/proxy/trade-routes/saved')).length;
}
