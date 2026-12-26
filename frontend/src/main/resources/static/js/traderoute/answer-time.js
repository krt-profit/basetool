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

/** Waits for an answer for a limited time, so that a page never waits silently for good. */

/**
 * How long the page waits for an answer in milliseconds. The frontend gives a write up sooner, so its
 * own answer comes first; a read it repeats may take longer.
 */
const ANSWER_WITHIN = 10_000;

/**
 * Runs something after a delay.
 *
 * @typedef {object} AnswerTimers
 * @property {(run: () => void, delay: number) => number} later runs it, delay in milliseconds
 * @property {(handle: number) => void} cancel gives it up
 */

/**
 * Waits for an answer for a limited time.
 *
 * @template T, L
 * @param {T | Promise<T>} answer the answer
 * @param {L} late what stands for it once the time is up
 * @param {AnswerTimers} timers what measures the time
 * @returns {Promise<T | L>} the answer or its stand-in
 */
export async function answerWithin(answer, late, { later, cancel }) {
    /** @type {PromiseWithResolvers<L>} */
    const { promise, resolve } = Promise.withResolvers();
    const timer = later(() => resolve(late), ANSWER_WITHIN);
    try {
        return await Promise.race([answer, promise]);
    } finally {
        cancel(timer);
    }
}
