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
        /** Whether a value is still to come, which changes the height of the list. */
        this.isDue = false;
        for (const type of ['wheel', 'pointerdown', 'keydown']) {
            section.addEventListener(type, () => this.leave(), { passive: true });
        }
        section.addEventListener('focusin', ({ relatedTarget }) => {
            // A redraw that gives the focus back takes it from no other element.
            if (relatedTarget !== null) this.leave();
        });
        new ResizeObserver(() => this.follow()).observe(section);
    }

    /** Leaves the list where the member puts it. */
    leave() {
        this.wanted = false;
    }

    /** Wants the newest point shown until its values are there, unless the member scrolls before. */
    want() {
        this.wanted = true;
    }

    /**
     * Shows the newest point of a list that was just drawn.
     *
     * @param {boolean} isDue whether a value is still to come
     */
    show(isDue) {
        this.isDue = isDue;
        this.follow();
    }

    /**
     * Shows the newest point and the total below it. Without room for both the point stands on top. A
     * section out of view, under a lowered sheet or a search, follows once it is back.
     */
    follow() {
        const { section } = this;
        if (!this.wanted || section.clientHeight === 0) return;
        this.wanted = this.isDue;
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
