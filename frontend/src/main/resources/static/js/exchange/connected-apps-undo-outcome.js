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

const NO_RESPONSE = 0;
const BAD_GATEWAY = 502;
const GATEWAY_TIMEOUT = 504;

/**
 * Tells whether an undo can have happened although its answer is an error (REQ-XCH-022).
 *
 * @param {number} status the answer's HTTP status, or 0 when none arrived
 * @returns {boolean} true when the outcome is open
 */
export function undoOutcomeUnknown(status) {
    return status === NO_RESPONSE || status === BAD_GATEWAY || status === GATEWAY_TIMEOUT;
}
