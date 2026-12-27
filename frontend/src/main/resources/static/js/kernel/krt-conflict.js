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

/** Tells a write refused because its data changed from one another write kept waiting too long. */

/**
 * Tells whether a refused write only ran into an entry another write held: that request saved
 * nothing, and the same press may work a moment later.
 *
 * @param {any} problem the parsed problem body, or null
 * @returns {boolean} true for a `PESSIMISTIC_LOCK`
 */
export function isLockHeld(problem) {
    return problem?.code === 'PESSIMISTIC_LOCK';
}

/**
 * Tells whether a write was refused because what the page shows no longer holds.
 *
 * @param {number} status the response status
 * @param {any} problem the parsed problem body, or null
 * @returns {boolean} true for a 409, unless the entry was only held
 */
export function isConflict(status, problem) {
    return status === 409 && !isLockHeld(problem);
}
