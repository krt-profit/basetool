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
 * Lets the page answer only the last of the presses that wait for a read, and that one once. A press
 * that opens or closes something at once takes the waiting one back.
 */

import { showFrontendErrorToast } from '/js/kernel/toast.js';

/**
 * What a press waits for. The same wish does not wait twice; a repeated one takes over where it is asked
 * from.
 *
 * @typedef {object} Wish
 * @property {string} what what it opens
 * @property {string} [of] what it belongs to, where that can leave the page
 * @property {string} [from] the part of the page it was asked from, where another part shows the same
 * @property {string} [unitId] the unit whose share it shows first
 * @property {() => void} [onDropped] hears at once that nothing comes of it: the page took it back or took
 *     another one, or its read failed. A repeated wish hears nothing
 */

/** Why a read failed, in the words the member reads. */
export class ReadFailure extends Error {}

/** The press of this page that waits. */
let waiting = /** @type {Wish | null} */ (null);

/**
 * Tells the member why a read failed.
 *
 * @param {unknown} error the failure
 * @returns {null} nothing was read
 * @throws an error that is no {@link ReadFailure}
 */
export function tellFailure(error) {
    if (!(error instanceof ReadFailure)) throw error;
    showFrontendErrorToast(error.message);
    return null;
}

/**
 * Reads what a wish needs and tells the member when that fails.
 *
 * @template T
 * @param {Wish} wish the wish
 * @param {(isDue: () => boolean) => Promise<T>} read reads it and can ask whether the page still waits
 * @returns {Promise<T | null>} null when the read failed, when the page took another press meanwhile,
 *     or when the same wish waits already
 */
export async function askLast(wish, read) {
    if (waiting?.what === wish.what && waiting.of === wish.of) {
        waiting.from = wish.from;
        waiting.unitId = wish.unitId;
        return null;
    }
    dropWish();
    waiting = wish;
    const isDue = () => waiting === wish;
    try {
        const found = await read(isDue);
        return isDue() ? found : null;
    } catch (error) {
        const isMuted = !isDue() && error instanceof ReadFailure;
        if (isDue()) dropWish();
        return isMuted ? null : tellFailure(error);
    } finally {
        if (isDue()) waiting = null;
    }
}

/**
 * Tells whether a wish still waits.
 *
 * @param {Wish} wish the wish
 * @returns {boolean} false once it is answered or the page took another press
 */
export function isAwaited(wish) {
    return waiting === wish;
}

/**
 * Takes the waiting wish back.
 *
 * @param {(wish: Wish) => boolean} [isMeant] whether that is the one; every one when left out
 * @returns {boolean} whether a pending wish was taken back
 */
export function dropWish(isMeant = () => true) {
    if (!waiting || !isMeant(waiting)) return false;
    const { onDropped } = waiting;
    waiting = null;
    onDropped?.();
    return true;
}
