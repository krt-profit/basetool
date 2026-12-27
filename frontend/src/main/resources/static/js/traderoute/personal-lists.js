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

/** The member's saved routes, their shares and their routes in a unit as lists a dialog stores into (REQ-TRADE-111). */

import { figuresOf } from '/js/traderoute/route-content.js';
import { readSavedRoutes, readSharedRoutes, readUnitRoutes } from '/js/traderoute/route-reads.js';

/** @import { RouteList } from '/js/traderoute/known-routes.js' */
/** @import { ListedContent, SentContent } from '/js/traderoute/route-content.js' */

/**
 * Whether a listed route shows the figures of a content. Nobody but the member adds to these lists.
 *
 * @param {ListedContent} line the route
 * @param {SentContent} content the content
 * @returns {boolean} true for the same stop sequence and figures
 */
const holds = (line, { figures }) => figuresOf(line) === figures;

/**
 * Describes the member's saved routes.
 *
 * @param {(held: number) => void} onRead hears how many there are
 * @returns {RouteList<ApiDto<'SavedRouteSummary'>>} the list
 */
export function savedList(onRead) {
    return {
        read: async () => {
            const routes = await readSavedRoutes();
            onRead(routes.length);
            return routes;
        },
        holds,
    };
}

/**
 * Describes the routes the member added to a unit.
 *
 * @param {string} unitId the unit
 * @returns {RouteList<ApiDto<'UnitRouteSummary'>>} the list
 */
export function unitList(unitId) {
    return {
        read: async () => (await readUnitRoutes(unitId)).filter(({ own }) => own),
        holds,
    };
}

/**
 * Describes the member's shares.
 *
 * @returns {RouteList<ApiDto<'SharedRouteSummary'>>} the list
 */
export function sharedList() {
    return { read: readSharedRoutes, holds };
}
