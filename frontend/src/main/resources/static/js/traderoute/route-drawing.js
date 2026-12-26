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

/** Draws again what a member may be pressing on. */

import { pressHolds, pressSettled } from '/js/kernel/krt-press.js';

/**
 * Lets a drawing wait until a press on it ended: a control that is replaced under the pointer hears
 * no click (REQ-FE-038).
 *
 * @param {Element} host the element that is drawn
 * @param {() => void} draw draws it
 * @returns {() => void} draws it now, or once after the press
 */
export function afterPress(host, draw) {
    let held = false;
    return () => {
        if (!pressHolds(host)) {
            draw();
            return;
        }
        if (held) return;
        held = true;
        pressSettled(host).then(() => {
            held = false;
            draw();
        });
    };
}
