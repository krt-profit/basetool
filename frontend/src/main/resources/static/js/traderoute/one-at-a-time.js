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

/** Keeps a second click from starting what still runs. */

/**
 * Builds a gate that lets one task through at a time and drops any other meanwhile.
 *
 * @returns {(task: () => Promise<unknown>) => Promise<void>} runs a task unless one still runs
 */
export function oneAtATime() {
    let busy = false;
    return async (task) => {
        if (busy) return;
        busy = true;
        try {
            await task();
        } finally {
            busy = false;
        }
    };
}
