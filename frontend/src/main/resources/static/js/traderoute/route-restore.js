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

/** Restores the edit histories of the tab's routes. */

import { RouteHistory } from '/js/traderoute/route-history.js';
import { readTab } from '/js/traderoute/route-work.js';

/** @import { RouteWork } from '/js/traderoute/route-work.js' */

/**
 * Restores the edits of a tab for the editor.
 *
 * @param {NonNullable<ReturnType<typeof readTab>>} tab the saved state
 * @param {number} steps the most edit steps of a route
 * @returns {RouteWork} the working state including undo and redo
 */
export function resumeWork({ work, edits }, steps) {
    return {
        ...work,
        edits: Object.fromEntries(
            Object.entries(edits).map(([tab, kept]) => [tab, RouteHistory.from(kept, steps)]),
        ),
    };
}

/**
 * Reads the working state of the tab.
 *
 * @param {() => Pick<Storage, 'getItem'>} storage opens the tab's storage
 * @param {number} steps the most edit steps of a route
 * @returns {RouteWork | null} the state, or null when the tab has none
 */
export function readWork(storage, steps) {
    const tab = readTab(storage);
    return tab && resumeWork(tab, steps);
}
