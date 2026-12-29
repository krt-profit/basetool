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

/** Leads the way of a layer over the objects it names (REQ-MAP-031). */

/**
 * How a way goes from one point to the next: straight, over the body both stand on, or through a jump
 * tunnel.
 *
 * @typedef {'line' | 'arc' | 'tunnel'} WayKind
 */

/**
 * Tells how the map draws the way over some steps between two objects it has.
 *
 * @param {WayKind[]} kinds how each step goes
 * @returns {WayKind} through a tunnel if one of them is, over the body for a lone arc, else straight
 */
function joinedKind(kinds) {
    if (kinds.includes('tunnel')) return 'tunnel';
    return kinds.length === 1 ? kinds[0] : 'line';
}

/**
 * Leads a way over objects. A point without an object is left out, and the steps beside it become one.
 *
 * @param {(string | null | undefined)[]} objects the object of each point in flying order
 * @param {WayKind[]} kinds how the way goes from each point to the next
 * @returns {{ points: string[], ways: WayKind[] }} the objects and the ways between them
 */
export function courseOver(objects, kinds) {
    /** @type {string[]} */
    const points = [];
    /** @type {WayKind[]} */
    const ways = [];
    let from = 0;
    objects.forEach((id, at) => {
        if (!id) return;
        if (points.length > 0) ways.push(joinedKind(kinds.slice(from, at)));
        points.push(id);
        from = at;
    });
    return { points, ways };
}
