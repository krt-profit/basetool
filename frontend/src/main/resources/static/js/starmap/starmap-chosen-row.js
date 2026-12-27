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
 * Keeps the row of a newly chosen object in the visible part of the place list (REQ-MAP-013). The page
 * itself never scrolls.
 */

/**
 * Scrolls a box as little as needed to show a row.
 *
 * @param {HTMLElement} box the scrolling box
 * @param {Element} row the row
 */
function showWithin(box, row) {
    const [seen, at] = [box.getBoundingClientRect(), row.getBoundingClientRect()];
    const top = seen.top + (parseFloat(window.getComputedStyle(box).scrollPaddingTop) || 0);
    if (at.top < top) box.scrollTop += at.top - top;
    else if (at.bottom > seen.bottom) box.scrollTop += at.bottom - seen.bottom;
}

/** Shows the row of the chosen object once it is listed. */
export class ChosenRow {
    /**
     * @param {HTMLElement} list the list with the rows
     * @param {HTMLElement} panel the panel around it, which scrolls instead on a small screen
     */
    constructor(list, panel) {
        this.list = list;
        this.panel = panel;
        this.wanted = false;
        for (const type of ['wheel', 'pointerdown']) {
            panel.addEventListener(type, () => (this.wanted = false), { passive: true });
        }
    }

    /** Wants the row shown now and after the map came to rest, unless the member scrolls before. */
    want() {
        this.wanted = true;
        this.show();
    }

    /** Shows the row while the list still lists what the moving map shows. */
    show() {
        const row = this.list.querySelector('[aria-current]');
        if (!this.wanted || !row) return;
        showWithin(this.list, row);
        showWithin(this.panel, row);
    }

    /** Shows the row for the last time. */
    settle() {
        this.show();
        this.wanted = false;
    }
}
