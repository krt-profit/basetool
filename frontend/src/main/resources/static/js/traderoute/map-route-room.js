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
     * @param {(before: number) => void} onSize hears of every new size of a list in view, also when it
     *     comes back into view, with how much of it was in view before
     */
    constructor(section, body, onSize) {
        this.section = section;
        this.body = body;
        /** The height of the row in pixels, 0 without one. */
        this.height = 0;
        /** The most of the list that was in view above the row since its last size was told, in pixels. */
        this.free = 0;
        const sizes = new ResizeObserver(() => {
            if (!this.shown) return;
            const before = this.free;
            this.fit();
            this.free = this.room;
            onSize(before);
        });
        sizes.observe(section);
        sizes.observe(body);
    }

    /** @returns {boolean} whether the list is in view, and not behind the details or a lowered sheet */
    get shown() {
        return this.section.clientHeight !== 0;
    }

    /** @returns {number} how much of the list is in view above the row, in pixels */
    get room() {
        return this.section.clientHeight - this.height;
    }

    /**
     * Makes the room as high as the row is. A list out of view keeps the room it had.
     *
     * @returns {boolean} whether the row covers more of the list than before
     */
    fit() {
        if (!this.shown) return false;
        const row = /** @type {HTMLElement | null} */ (
            this.body.querySelector('[data-map-flight-buttons]')
        );
        const before = this.height;
        const height = row?.offsetHeight ?? 0;
        this.height = height;
        this.free = Math.max(this.free, this.room);
        if (height === before) return false;
        if (height > 0) this.section.style.setProperty(ROOM, `${height}px`);
        else this.section.style.removeProperty(ROOM);
        return height > before;
    }
}
