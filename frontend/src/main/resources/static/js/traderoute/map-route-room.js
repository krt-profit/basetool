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
 * Keeps the entries of the route on the starmap clear of the buttons of a flight, which stand over the
 * end of the list (REQ-TRADE-194).
 */

/** What tells the style sheet how high the row of buttons is. */
const ROOM = '--map-actions-height';

/** The room at the end of the list. */
export class ActionsRoom {
    /**
     * @param {HTMLElement} section the element that scrolls
     * @param {HTMLElement} body the list with the buttons
     */
    constructor(section, body) {
        this.section = section;
        this.body = body;
        /** The height of the row in pixels, 0 without one. */
        this.height = 0;
        new ResizeObserver(() => this.fit()).observe(body);
    }

    /**
     * Makes the room as high as the row is.
     *
     * @returns {boolean} whether the row covers more of the list than before
     */
    fit() {
        const row = /** @type {HTMLElement | null} */ (
            this.body.querySelector('[data-map-flight-buttons]')
        );
        const height = row?.offsetHeight ?? 0;
        const before = this.height;
        if (height === before) return false;
        this.height = height;
        if (height > 0) this.section.style.setProperty(ROOM, `${height}px`);
        else this.section.style.removeProperty(ROOM);
        return height > before;
    }
}
