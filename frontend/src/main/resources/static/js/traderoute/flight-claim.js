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
 * Tells which opening of a flight the layer is for (REQ-TRADE-155): the newest one, unless the member
 * closed what they opened it from.
 */

/** The opening the layer is for, null while none is under way. */
let newest = /** @type {object | null} */ (null);

/**
 * Claims the layer for an opening, which takes it from an earlier one.
 *
 * @returns {() => boolean} tells whether the layer is still for it
 */
export function claimLayer() {
    const claim = {};
    newest = claim;
    return () => newest === claim;
}

/** Cancels the opening that is under way; an open layer stays. */
export function cancelOpening() {
    newest = null;
}
