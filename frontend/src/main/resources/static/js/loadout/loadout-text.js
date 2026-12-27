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

/** Compares typed text with what the backend stored of it (REQ-LOADOUT-032). */

/**
 * Tells whether two texts are the same once stored: the backend cuts the ends and composes the
 * characters (REQ-LOADOUT-025).
 *
 * @param {string} one a text
 * @param {string} other another text
 * @returns {boolean} true when they are
 */
export function isSameText(one, other) {
    return stored(one) === stored(other);
}

/**
 * Brings a text into the form the backend stores.
 *
 * @param {string} text the text
 * @returns {string} what is stored of it
 */
function stored(text) {
    return text.trim().normalize('NFC');
}
