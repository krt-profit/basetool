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

/**
 * Marks the entry of the browser's history whose route has begun (REQ-TRADE-192). The mark survives a
 * reload and a step of the history; a new navigation starts without it.
 */

/** The name of the mark in the state of the entry. */
const BEGUN = 'mapRouteBegun';

/** @returns {boolean} whether the route of this entry has begun before */
export function hasBegun() {
    return window.history.state?.[BEGUN] === true;
}

/** Marks that the route of this entry has begun. */
export function markBegun() {
    window.history.replaceState({ ...window.history.state, [BEGUN]: true }, '');
}
