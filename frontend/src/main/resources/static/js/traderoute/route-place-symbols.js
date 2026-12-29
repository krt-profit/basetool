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

/** The map symbols behind the places of the route and rating pages (REQ-TRADE-188, REQ-MAP-034). */

import { showMapSymbols } from '/js/kernel/krt-map-symbols.js';
import { routeText } from '/js/traderoute/route-text.js';

/**
 * Gives the rendered places the symbol that opens their trade on the starmap.
 *
 * @param {Element | null} root the part of the page that names them
 * @returns {Promise<void>} settles once the symbols stand
 */
export function showPlaceSymbols(root) {
    return showMapSymbols(root, { tab: 'trade', label: routeText('map.place') });
}
