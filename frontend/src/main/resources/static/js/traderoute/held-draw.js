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

/** Draws an element only while no press on it runs (REQ-FE-038). */

import { pressHolds, pressSettled } from '/js/kernel/krt-press.js';

/**
 * Wraps a drawing so that it waits for a press to end: a control that is replaced under the pointer
 * hears no click. Drawings asked for meanwhile become one.
 *
 * @param {Element} element what is drawn into
 * @param {() => void} draw draws it
 * @returns {() => void} draws at once or after the press
 */
export function heldDraw(element, draw) {
    let waiting = false;
    return () => {
        if (waiting) return;
        if (!pressHolds(element)) {
            draw();
            return;
        }
        waiting = true;
        pressSettled(element).then(() => {
            waiting = false;
            draw();
        });
    };
}
