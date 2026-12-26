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

/** Reads the keys of the map area (REQ-MAP-027). */

/**
 * What a key does.
 *
 * @typedef {{ does: 'move', direction: [number, number] }
 *     | { does: 'zoom', direction: 'in' | 'out' }
 *     | { does: 'activate' | 'escape' }} KeyAction
 */

/** @type {Record<string, KeyAction>} */
const ACTIONS = {
    ArrowLeft: { does: 'move', direction: [-1, 0] },
    ArrowRight: { does: 'move', direction: [1, 0] },
    ArrowUp: { does: 'move', direction: [0, -1] },
    ArrowDown: { does: 'move', direction: [0, 1] },
    '+': { does: 'zoom', direction: 'in' },
    '-': { does: 'zoom', direction: 'out' },
    Enter: { does: 'activate' },
    Escape: { does: 'escape' },
};

/**
 * Finds what a key does. A key held with Ctrl, Alt or the command key belongs to the browser.
 *
 * @param {Pick<KeyboardEvent, 'key' | 'ctrlKey' | 'altKey' | 'metaKey'>} event the pressed key
 * @returns {KeyAction | null} what it does, or null
 */
export function keyAction({ key, ctrlKey, altKey, metaKey }) {
    if (ctrlKey || altKey || metaKey) return null;
    return Object.hasOwn(ACTIONS, key) ? ACTIONS[key] : null;
}
