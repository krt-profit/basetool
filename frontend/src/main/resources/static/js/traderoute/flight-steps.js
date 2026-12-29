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

/** Counts the steps of a flight: each stop and the leg after it are one (REQ-TRADE-138). */

/** How many steps a stop and the leg after it are. */
const STEPS_PER_STOP = 2;

/**
 * Names the step of a stop.
 *
 * @param {number} index the position of the stop
 * @returns {number} its step
 */
export function stepOfStop(index) {
    return index * STEPS_PER_STOP;
}

/**
 * Names the step of a leg.
 *
 * @param {number} index the position of the stop it leaves
 * @returns {number} its step
 */
export function stepOfLeg(index) {
    return stepOfStop(index) + 1;
}

/**
 * Finds what a step is.
 *
 * @param {number} step the step
 * @returns {{ stop: number, onLeg: boolean }} the position of the stop, and whether it is the leg after it
 */
export function placeAt(step) {
    return { stop: Math.floor(step / STEPS_PER_STOP), onLeg: step % STEPS_PER_STOP === 1 };
}
