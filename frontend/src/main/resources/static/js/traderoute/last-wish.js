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

/** Keeps a press that a later one replaced from opening anything. */

/**
 * Lets a page answer only the last of several presses that wait for a read, and that one once.
 *
 * @typedef {object} LastWish
 * @property {<T>(wish: unknown, read: () => Promise<T>) => Promise<T | null>} ask reads what a wish
 *     needs; null when a later wish came meanwhile, or when the same one waits already
 * @property {(isGone: (wish: unknown) => boolean) => void} drop takes the waiting wish back when it
 *     cannot be answered any more
 */

/** @returns {LastWish} a gate without a wish */
export function lastWish() {
    let waiting = /** @type {{ wish: unknown } | null} */ (null);
    return {
        ask: async (wish, read) => {
            if (waiting?.wish === wish) return null;
            const own = { wish };
            waiting = own;
            try {
                const found = await read();
                return waiting === own ? found : null;
            } finally {
                if (waiting === own) waiting = null;
            }
        },
        drop: (isGone) => {
            if (waiting && isGone(waiting.wish)) waiting = null;
        },
    };
}
