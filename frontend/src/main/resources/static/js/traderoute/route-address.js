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

/** The addresses of the stored routes, which belong to a member, a unit or a mission. */

/**
 * The stored routes a name, a note and versions belong to.
 *
 * @typedef {'saved' | 'unit' | 'mission'} LabelledKind
 */

/** The page of the planner. */
export const PLANNER_PAGE = '/trade-routes';

/**
 * Names the address of a mission's routes.
 *
 * @param {string} missionId the mission
 * @returns {string} the address
 */
export function missionRoutesUrl(missionId) {
    return `/api/proxy/missions/${missionId}/trade-routes`;
}

/**
 * Names the page of a mission's routes.
 *
 * @param {{ missionId?: string }} route a route of the mission
 * @returns {string} the address
 */
export function missionPageUrl({ missionId = '' }) {
    return `/missions/${missionId}?tab=routes`;
}

/**
 * Names the address of a stored route.
 *
 * @param {LabelledKind} kind the kind of route
 * @param {{ id?: string | null, missionId?: string }} route the route, with its mission when it
 *     belongs to one
 * @returns {string} the address
 */
export function storedRouteUrl(kind, { id, missionId = '' }) {
    return kind === 'mission'
        ? `${missionRoutesUrl(missionId)}/${id}`
        : `/api/proxy/trade-routes/${kind}/${id}`;
}
