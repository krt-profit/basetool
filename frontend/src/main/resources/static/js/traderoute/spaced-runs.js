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

/** Spaces the runs of something that many signals ask for. */

/**
 * Runs something at once and then at most once per gap, for all who asked meanwhile.
 *
 * @param {() => void} run what runs
 * @param {number} gap the time between two runs in milliseconds
 * @returns {() => void} asks for a run
 */
export function spaced(run, gap) {
    let resting = false;
    let asked = false;
    const ask = () => {
        asked = resting;
        if (resting) return;
        resting = true;
        window.setTimeout(() => {
            resting = false;
            if (asked) ask();
        }, gap);
        run();
    };
    return ask;
}
