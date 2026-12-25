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
 * Where a part of the app says what it adds to the map page (ADR-0483). It stands between the two, so
 * that neither imports the other.
 */

/** @import { MapExtension, MapPort } from '/js/starmap/starmap-extensions.js' */

/** @type {((map: MapPort) => MapExtension)[]} */
const starters = [];

/**
 * Adds an extension to the page, which has to happen before the page starts.
 *
 * @param {(map: MapPort) => MapExtension} start starts it
 */
export function extendMap(start) {
    starters.push(start);
}

/** @returns {((map: MapPort) => MapExtension)[]} what starts each extension of the page */
export function mapStarters() {
    return starters;
}
