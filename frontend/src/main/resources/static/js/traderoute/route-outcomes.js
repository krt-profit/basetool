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

/** Reads whether what a write sent holds by now, for a write whose answer is lost (REQ-TRADE-111). */

import { objectKey } from '/js/traderoute/rating-objects.js';
import { missionList } from '/js/traderoute/mission-list.js';
import { isFlownAs } from '/js/traderoute/mission-plan.js';
import { figuresOf } from '/js/traderoute/route-content.js';
import {
    readMissionRoutes,
    readOwnReports,
    readSavedRoutes,
    readSharedRoutes,
    readUnitRoutes,
} from '/js/traderoute/route-reads.js';

/** @import { StoredLine } from '/js/traderoute/known-routes.js' */
/** @import { MissionRoute } from '/js/traderoute/mission-list.js' */
/** @import { StopReport } from '/js/traderoute/rating-report.js' */
/** @import { LabelledKind } from '/js/traderoute/route-address.js' */
/** @import { ListedContent, SentContent } from '/js/traderoute/route-content.js' */

/**
 * Which stored route is meant.
 *
 * @typedef {object} StoredAt
 * @property {string | null} [id] its id
 * @property {string} [unitId] the unit of a unit route
 * @property {string} [missionId] the mission of a mission route
 */

/** @typedef {StoredLine & ListedContent & { contentVersion?: number }} ListedRoute */

/** Reads the list a stored route stands in, by the kind of route. */
const LINES_OF = /** @type {const} */ ({
    saved: () => readSavedRoutes(),
    shared: () => readSharedRoutes(),
    unit: (/** @type {StoredAt} */ { unitId = '' }) => readUnitRoutes(unitId),
    mission: async (/** @type {StoredAt} */ { missionId = '' }) =>
        (await readMissionRoutes(missionId)).routes ?? [],
});

/**
 * Finds a stored route in its list.
 *
 * @param {LabelledKind | 'shared'} kind the kind of route
 * @param {StoredAt} route the route
 * @returns {Promise<ListedRoute | null>} the route, or null when it is gone
 */
async function listed(kind, route) {
    /** @type {ListedRoute[]} */
    const lines = await LINES_OF[kind](route);
    return lines.find(({ id }) => id === route.id) ?? null;
}

/**
 * Reads whether a stored route is gone.
 *
 * @param {LabelledKind | 'shared'} kind the kind of route
 * @param {StoredAt} route the route
 * @returns {Promise<{} | null>} an empty answer once it is gone
 */
export async function goneRoute(kind, route) {
    return (await listed(kind, route)) ? null : {};
}

/**
 * Reads whether a stored route has a name and a note.
 *
 * @param {LabelledKind} kind the kind of route
 * @param {StoredAt} route the route
 * @param {{ name: string, note: string | null }} label the name and the note
 * @returns {Promise<ListedRoute | null>} the route once it has them
 */
export async function renamedRoute(kind, route, { name, note }) {
    const line = await listed(kind, route);
    return line?.name === name && (line.note ?? null) === note ? line : null;
}

/**
 * The route a write of its content replaces.
 *
 * @typedef {StoredAt & { contentVersion?: number | null, units?: (string | undefined)[] | null }} Replaced
 *     with the version the write names and, for a mission route, the units it is sent for, null when
 *     the page does not know them
 */

/**
 * Reads whether a stored route got a content since a version. Every write of a content makes a new
 * version, so a route of the old one was not written, whatever it holds. Several members may change a
 * unit route, and its list tells neither who did nor what is traded, so it never counts as written.
 *
 * @param {LabelledKind} kind the kind of route
 * @param {Replaced} route the route
 * @param {SentContent | null} content the content, null when the page does not know it
 * @returns {Promise<ListedRoute | { summary: ListedRoute } | null>} what replacing its content answers
 *     with, once it holds the content
 */
export async function replacedRoute(kind, route, content) {
    const { contentVersion, units } = route;
    if (!content || kind === 'unit' || typeof contentVersion !== 'number') return null;
    const line = await listed(kind, route);
    if (!line || (line.contentVersion ?? 0) <= contentVersion) return null;
    if (kind === 'saved') return figuresOf(line) === content.figures ? line : null;
    const stored = /** @type {MissionRoute} */ (line);
    if (!units || !content.flight || !isFlownAs(stored, content.flight, units)) return null;
    const isHeld = await missionList(route.missionId ?? '', {}).holds(stored, content);
    return isHeld ? { summary: line } : null;
}

/**
 * Reads whether a report of the member counts today. A second report on the same UTC day replaces the
 * first one (REQ-TRADE-117), so one with the same value is as good as the sent one.
 *
 * @param {StopReport} report the report
 * @returns {Promise<{} | null>} the stored report
 */
export async function countedReport({ object, value }) {
    const today = new Date().toISOString().slice(0, 'yyyy-mm-dd'.length);
    const key = objectKey(object);
    const own = await readOwnReports();
    return (
        own.find(
            (report) =>
                objectKey(report.object ?? {}) === key &&
                report.value === value &&
                report.reportedAt?.startsWith(today),
        ) ?? null
    );
}
