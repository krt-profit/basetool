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

/** Tells a refusal from an answer that never came. */

/** The HTTP status for somebody who may not see something. */
const FORBIDDEN = 403;

/** The HTTP status for something that is not there. */
export const NOT_THERE = 404;

/** The refusal of the route tool while its switch is off. */
export const SWITCHED_OFF = 'TRADE_ROUTES_DISABLED';

/** The first HTTP status of a server that failed. */
const FAILED = 500;

/**
 * Whether nobody knows if a request did its work: without a connection, after a failure of the server and
 * for the answer that stands in for a server that restarts.
 *
 * @param {number} status the HTTP status, 0 without an answer
 * @returns {boolean} false for a success and for a refusal
 */
export const isLost = (status) => status === 0 || status >= FAILED;

/**
 * Names what a failed read tells about the thing that was read.
 *
 * @param {unknown} error the failure
 * @returns {'off' | 'hidden' | 'gone' | null} `off` while the route tool is switched off, `hidden` from a member
 *     who may not see it, `gone` when it is not there, null when the answer tells nothing
 */
export function lossOf(error) {
    const { status, problem } = /** @type {KrtReadError} */ (error);
    if (/** @type {{ code?: string } | null} */ (problem)?.code === SWITCHED_OFF) return 'off';
    if (status === FORBIDDEN) return 'hidden';
    return status === NOT_THERE ? 'gone' : null;
}
