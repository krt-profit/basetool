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
 * Keeps the newest point of a measurement in view on a low page, where the buttons scroll with the
 * points (REQ-MAP-032).
 */

/** What the style sheet sets to `newest` where the buttons are not fixed below the points. */
const SHOWS = '--measure-shows';

/** Shows the newest point once it is listed. */
export class NewestPoint {
    /** @param {HTMLElement} section the element that scrolls */
    constructor(section) {
        this.section = section;
        this.wanted = false;
        for (const type of ['wheel', 'pointerdown']) {
            section.addEventListener(type, () => (this.wanted = false), { passive: true });
        }
    }

    /** Wants the newest point shown until its values are there, unless the member scrolls before. */
    want() {
        this.wanted = true;
    }

    /**
     * Shows the newest point and the total below it. Without room for both the point stands on top.
     *
     * @param {boolean} isDue whether a value is still to come, which changes the height of the list
     */
    show(isDue) {
        if (!this.wanted) return;
        this.wanted = isDue;
        const { section } = this;
        const shows = window.getComputedStyle(section).getPropertyValue(SHOWS).trim();
        const newest = section.querySelector('.route-list > li:last-child');
        if (shows !== 'newest' || !newest) return;
        const last = section.querySelector('.measure__total') ?? newest;
        const { top } = section.getBoundingClientRect();
        section.scrollTop += Math.min(
            newest.getBoundingClientRect().top - top,
            last.getBoundingClientRect().bottom - top - section.clientHeight,
        );
    }
}
