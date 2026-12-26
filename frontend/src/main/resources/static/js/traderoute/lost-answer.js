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
