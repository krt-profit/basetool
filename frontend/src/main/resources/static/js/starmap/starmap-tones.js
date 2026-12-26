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

/** Gives the drawn planets and moons their tones (REQ-MAP-029). */

/**
 * Sets the tone of every element that names one in `data-map-tone`. The page's policy allows no
 * style attribute in markup.
 *
 * @param {ParentNode} parent where to look
 */
export function applyTones(parent) {
    for (const el of parent.querySelectorAll('[data-map-tone]')) {
        const toned = /** @type {SVGElement} */ (el);
        toned.style.setProperty('--map-tone', `var(--krt-planet-${toned.dataset.mapTone}-stripe)`);
    }
}
