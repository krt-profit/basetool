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

/** Keeps a second press from starting what the first one still does. */

/**
 * The runs that are not done, by what they do.
 *
 * @type {Map<string, Promise<any>>}
 */
const runs = new Map();

/**
 * Runs a task unless the same one is still under way, whose outcome the caller gets then.
 *
 * @template T
 * @param {string} what names what the task does and to which thing
 * @param {() => Promise<T>} task the task, which ends when the page shows its outcome
 * @returns {Promise<T>} the outcome
 */
export async function runOnce(what, task) {
    const running = runs.get(what);
    if (running) return running;
    const run = task();
    runs.set(what, run);
    try {
        return await run;
    } finally {
        runs.delete(what);
    }
}
