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

/** Renders a tile that counts places and sets the matching filter (REQ-MAP-019, REQ-MAP-023). */

import { krtHtml } from '/js/kernel/krt-html.js';

/**
 * Renders the tile.
 *
 * @param {object} tile the tile
 * @param {string} tile.name what it counts
 * @param {string} tile.step the step of the filter it takes
 * @param {number} tile.count how many there are
 * @param {boolean} [tile.on] whether the filter is set, missing for a tile that only sets it
 * @returns {KrtHtml} the tile
 */
export function countTile({ name, step, count, on }) {
    return krtHtml`<li><button type="button" class="count-tile"${
        on === undefined ? '' : krtHtml` aria-pressed="${String(on)}"`
    } data-map-filter="${step}"><span>${name}</span><span class="count-tile__count">${count}</span></button></li>`;
}
