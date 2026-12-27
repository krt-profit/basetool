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
 * The bar that opens all values of a loadout in a narrow window (REQ-LOADOUT-028). The server
 * renders the panel closed, so what the reader opened is put back after each rendering.
 */

import { krtEvents } from '/js/kernel/event-delegation.js';

/**
 * Wires the bar of the page's one values panel.
 *
 * @param {(apply: () => void) => void} [onReplaced] takes what puts the panel back after a rendering,
 *     for a page that gives the focus back after that; every swap of the page when left out
 */
export function initValuesBar(
    onReplaced = (apply) => document.addEventListener('krt:swapped', apply),
) {
    let open = false;

    /** Shows the panel as the reader left it. */
    function apply() {
        const button = document.querySelector('[data-trigger="loadout-values-toggle"]');
        button?.setAttribute('aria-expanded', String(open));
        button?.closest('aside')?.classList.toggle('is-open', open);
    }

    krtEvents.on('click', 'loadout-values-toggle', () => {
        open = !open;
        apply();
    });
    onReplaced(apply);
}
